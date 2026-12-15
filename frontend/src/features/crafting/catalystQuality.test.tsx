import absentCatalog from '../../../../backend/src/main/resources/catalog/absent-amulet/catalog.json'
import solarCatalog from '../../../../backend/src/main/resources/catalog/solar-amulet/catalog.json'
import { localizedModifierText } from './localizedModifiers'
import { modifierClipboardText } from './item-text/modifierClipboardText'
import { outerMaterialTab } from '../../shared/test/workbenchQueries'
import { afterEach, expect, it, vi } from 'vitest'
import { render, screen, fireEvent, waitFor } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  catalystProjection,
  catalystTypes,
  verifiedCatalystQuality,
} from './catalystQuality'
import {
  initialFixture,
  fixtureFetch,
} from '../../shared/test/craftingFixtures'
import { applyCurrency, concreteInitial } from './workbenchApi'
import {
  LocalFilmRepository,
  startFilm,
  emptyFilms,
  verifiedHistoryState,
  currentFrame,
  historyStorageKey,
} from './workbenchHistory'
import { CraftingPage } from './CraftingPage'
import { useItemDraft } from './draft'
import ringCapture from '../../shared/test/ring-essence-responses.json'
import type { Definition, Initial } from './craftingApi'

const reviewedInitial: Initial = {
  ...initialFixture,
  state: {
    ...initialFixture.state,
    baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
  },
}
async function reviewedFetch(input: RequestInfo | URL, init?: RequestInit) {
  if (String(input).includes('/initial'))
    return new Response(JSON.stringify(reviewedInitial), {
      headers: { 'X-Crafting-Ruleset': 'fixture-ruleset' },
      status: 200,
    })
  return fixtureFetch(input, init)
}

it(
  'selects a typed Ring film from an active Solar film without losing either root',
  { timeout: 15000 },
  async () => {
    localStorage.clear()
    useItemDraft.getState().setBase()
    const ringInitial = {
      ...ringCapture.initial,
      qualityLimit: { ruleVersion: 'quality-limit-v1', maximumQuality: 20 },
    }
    const ring = {
      ...concreteInitial(ringInitial as unknown as Initial),
      catalystQuality: { type: 'REAVER' as const, amount: 40 },
    }
    const repo = new LocalFilmRepository(localStorage)
    repo.save(
      startFilm(
        startFilm(emptyFilms(), ring, 'typed-ring', 'fixture-ruleset'),
        root,
        'solar',
        'fixture-ruleset',
      ),
    )
    vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) =>
      String(input).includes('base=ring')
        ? Promise.resolve(
            new Response(JSON.stringify(ringInitial), {
              headers: { 'X-Crafting-Ruleset': 'fixture-ruleset' },
              status: 200,
            }),
          )
        : reviewedFetch(input, init),
    )
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    const view = render(
      <QueryClientProvider client={client}>
        <CraftingPage />
      </QueryClientProvider>,
    )
    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Select base' })).toBeEnabled(),
    )
    fireEvent.click(screen.getByRole('tab', { name: 'History' }))
    fireEvent.click(
      await screen.findByRole(
        'button',
        { name: /Select session:.*Iron Ring/ },
        { timeout: 10000 },
      ),
    )
    fireEvent.click(
      screen.getByRole('button', { name: 'Continue in simulation' }),
    )
    await screen.findByText('Quality (Reaver): +40%')
    expect(repo.load().active).toBe('typed-ring')
    expect(repo.load().films[0]!.frames[0]!.state).toEqual(ring)
    expect(repo.load().films[1]!.frames[0]!.state).toEqual(root)
    view.unmount()
    client.clear()
  },
)

afterEach(() => vi.unstubAllGlobals())
const root = concreteInitial(reviewedInitial)
const d: Definition = {
  id: 'life',
  name: 'Healthy',
  text: '+(20–29) to maximum Life',
  tier: 8,
  affixType: 'PREFIX',
  familyIds: ['Life'],
  stats: [{ id: 'base_maximum_life', min: 20, max: 29 }],
  tags: ['life'],
  weight: 1000,
}
it('derives once with provisional rounding and retains the source roll and bounds', () => {
  const values = { base_maximum_life: 29 }
  expect(catalystProjection(d, values, { type: 'FLESH', amount: 20 })).toEqual({
    values: { base_maximum_life: 34 },
    status: 'SCALED_INTEGER',
  })
  expect(values).toEqual({ base_maximum_life: 29 })
  expect(d.stats![0]!.max).toBe(29)
  expect(
    catalystProjection(d, values, { type: 'NEURAL', amount: 20 }).status,
  ).toBe('NO_MATCH')
  expect(Object.keys(catalystTypes)).toHaveLength(13)
  const defence = {
    ...d,
    tags: ['armour', 'defences', 'energyshield'],
    stats: [{ id: 'base_maximum_energy_shield', min: 20, max: 29 }],
  }
  expect(
    catalystProjection(
      defence,
      { base_maximum_energy_shield: 29 },
      { type: 'CARAPACE', amount: 20 },
    ).values,
  ).toEqual({ base_maximum_energy_shield: 34 })
})
it.each([
  { ...d, tags: ['life', 'unscalable'] },
  { ...d, tags: [] },
  {
    ...d,
    stats: [{ id: 'base_life_regeneration_rate_per_minute', min: 20, max: 29 }],
  },
  { ...d, stats: [{ id: 'base_maximum_life', min: -1, max: 29 }] },
  {
    ...d,
    stats: [
      { id: 'base_maximum_life', min: 20, max: 29 },
      { id: 'other', min: 0, max: 1 },
    ],
  },
])(
  'keeps unscalable, missing-tag and unreviewed numeric cases unchanged',
  (definition) => {
    const values = { base_maximum_life: 29 }
    expect(
      catalystProjection(definition, values, { type: 'FLESH', amount: 20 })
        .values,
    ).toBe(values)
  },
)
it('preserves typed and legacy frames without rewriting storage and sends supported typed-quality currency use', async () => {
  const state = {
    ...root,
    catalystQuality: { type: 'FLESH' as const, amount: 20 },
  }
  const repo = new LocalFilmRepository(localStorage)
  const legacy = startFilm(emptyFilms(), root, 'legacy', 'fixture-ruleset')
  repo.save(startFilm(legacy, state, 'typed', 'fixture-ruleset'))
  const bytes = localStorage.getItem(historyStorageKey)
  const restored = repo.load()
  expect(currentFrame(restored)!.state).toEqual(state)
  expect(verifiedHistoryState(state, reviewedInitial)).toBe(true)
  expect(
    verifiedHistoryState(restored.films[0]!.frames[0]!.state, reviewedInitial),
  ).toBe(true)
  expect(localStorage.getItem(historyStorageKey)).toBe(bytes)
  const fetch = vi.fn().mockRejectedValue(new Error('Request reached server'))
  vi.stubGlobal('fetch', fetch)
  await expect(
    applyCurrency(
      state,
      'TRANSMUTATION',
      reviewedInitial.modifiers,
      new AbortController().signal,
      [],
      'fixture-ruleset',
    ),
  ).rejects.toThrow('Request reached server')
  expect(fetch).toHaveBeenCalledOnce()
  expect(
    verifiedCatalystQuality(
      { ...state, catalystQuality: { type: 'FLESH', amount: 51 } },
      reviewedInitial.modifiers,
    ),
  ).toBe(false)
  expect(
    verifiedHistoryState(
      { ...state, catalystQuality: { type: 'FLESH', amount: 1.5 } },
      reviewedInitial,
    ),
  ).toBe(false)
})
it('applies a selected catalyst currency and restores its recorded quality on reload', async () => {
  localStorage.clear()
  useItemDraft.getState().setBase()
  vi.stubGlobal(
    'fetch',
    async (input: RequestInfo | URL, init?: RequestInit) => {
      if (String(input).endsWith('/workbench/apply')) {
        const response = await fixtureFetch(input, init)
        const data = await response.json()
        const request = JSON.parse(String(init?.body))
        expect(request.action).toBe('CATALYST_FLESH')
        return new Response(
          JSON.stringify({
            ...data,
            applied: true,
            reason: '',
            state: {
              ...request.state,
              catalystQuality: { type: 'FLESH', amount: 20 },
            },
          }),
          { status: 200, headers: { 'X-Crafting-Ruleset': 'fixture-ruleset' } },
        )
      }
      return reviewedFetch(input, init)
    },
  )
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const show = () =>
    render(
      <QueryClientProvider client={client}>
        <CraftingPage />
      </QueryClientProvider>,
    )
  const view = show()
  await waitFor(() =>
    expect(
      client.getQueryData(['crafting', 'initial', 'solar', 82, 'manual']),
    ).toBeDefined(),
  )
  fireEvent.click(outerMaterialTab('Catalysts'))
  fireEvent.contextMenu(screen.getByRole('button', { name: 'Flesh Catalyst' }))
  fireEvent.click(
    screen.getByRole('button', {
      name: 'Use selected currency on the central item',
    }),
  )
  await screen.findByText('Quality (Flesh): +20%')
  await waitFor(() =>
    expect(localStorage.getItem(historyStorageKey)).toContain(
      'catalystQuality',
    ),
  )
  const bytes = localStorage.getItem(historyStorageKey)
  view.unmount()
  const reload = show()
  await screen.findByText('Quality (Flesh): +20%')
  expect(localStorage.getItem(historyStorageKey)).toBe(bytes)
  reload.unmount()
  client.clear()
})

it('projects fixed minion skill levels through catalyst quality into localized and game clipboard text', () => {
  const definition = solarCatalog.modifiers.find(
    (d) => d.id === 'amulet:suffix:of-the-overseer',
  )! as Definition
  const values = { 'minion_skill_gem_level_+': 3 }
  const projected = catalystProjection(definition, values, {
    type: 'NECROTIC',
    amount: 40,
  })
  expect(projected.values).toEqual({ 'minion_skill_gem_level_+': 4 })
  expect(localizedModifierText(definition, projected.values, 'en')).toBe(
    '+4 to Level of all Minion Skills',
  )
  expect(localizedModifierText(definition, projected.values, 'ko')).toContain(
    '4',
  )
  expect(modifierClipboardText(definition, projected.values)).toBe(
    '+4 to Level of all Minion Skills',
  )
  expect(values).toEqual({ 'minion_skill_gem_level_+': 3 })
})

it.each([
  ['of-the-mage', 1, 40, 1],
  ['of-the-enchanter', 2, 40, 2],
  ['of-the-sorcerer', 3, 33, 3],
  ['of-the-sorcerer', 3, 34, 4],
  ['of-the-sorcerer', 3, 40, 4],
])(
  'projects a fixed spell level on Absent Amulet (%s, +%i, Q%i)',
  (name, raw, quality, displayed) => {
    const definition = absentCatalog.modifiers.find(
      (d) => d.id === `amulet:suffix:${name}`,
    )! as Definition
    const original = { 'spell_skill_gem_level_+': raw }
    const projected = catalystProjection(definition, original, {
      type: 'SIBILANT',
      amount: quality,
    })
    expect(projected.status).toBe('SCALED_INTEGER')
    expect(localizedModifierText(definition, projected.values, 'ko')).toBe(
      `모든 주문 스킬 레벨 +${displayed}`,
    )
    expect(original).toEqual({ 'spell_skill_gem_level_+': raw })
  },
)
