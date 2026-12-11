import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { CraftingPage } from './CraftingPage'
import { useItemDraft } from './draft'
import {
  fixtureFetch,
  initialFixture,
  jsonResponse,
} from '../../shared/test/craftingFixtures'
import {
  currencyButton,
  openWorkbenchPanel,
  outerMaterialTab,
} from '../../shared/test/workbenchQueries'
import { concreteInitial } from './workbenchApi'
import type { ConcreteItem } from './workbenchApi'
import {
  sanctificationTargets,
  sanctificationPolicy,
  sanctificationAssumption,
} from './sanctification/sanctification'
import {
  startFilm,
  emptyFilms,
  LocalFilmRepository,
  currentFrame,
} from './workbenchHistory'
import type { AbyssState } from './crafting-state/types'

const initial = {
  ...initialFixture,
  compatibilityId: 'current-item-key',
  state: {
    ...initialFixture.state,
    baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
  },
}
let client: QueryClient
function show() {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  client.setQueryData(['crafting', 'initial', 'solar', 82, 'manual'], initial)
  return render(
    <QueryClientProvider client={client}>
      <CraftingPage />
    </QueryClientProvider>,
  )
}
afterEach(() => {
  client?.clear()
  vi.unstubAllGlobals()
  localStorage.clear()
})
it.each([false, true])(
  'restores Sanctification history while protecting fractured=%s',
  async (fractured) => {
    localStorage.clear()
    useItemDraft.getState().setBase()
    const state: ConcreteItem = {
      ...concreteInitial(initial),
      rarity: 'RARE',
      explicits: [{ modifierId: 'p', values: { life: 17 }, fractured }],
    }
    const sanctification = {
      policy: sanctificationPolicy,
      implicits: {},
      explicits: {},
    } as NonNullable<ConcreteItem['sanctification']>
    for (const layer of ['explicits'] as const)
      for (const modifier of state[layer]) {
        const targets = sanctificationTargets(
          initialFixture.modifiers[modifier.modifierId]!,
          modifier,
        )
        if (targets.length)
          sanctification[layer][modifier.modifierId] = Object.fromEntries(
            targets.map((id) => [id, 79]),
          )
      }
    const next: ConcreteItem = {
      ...state,
      conditions: ['SANCTIFIED'],
      sanctification,
    }
    new LocalFilmRepository(localStorage).save(
      startFilm(
        emptyFilms(),
        state,
        'sanctification-wire',
        initialFixture.rulesetIdentity,
      ),
    )
    vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) => {
      if (String(input).includes('/initial?'))
        return Promise.resolve(jsonResponse(initial))
      if (String(input).endsWith('/workbench/apply')) {
        const request = JSON.parse(String(init?.body))
        expect(request.activeOmens).toEqual(['Omen_of_Sanctification'])
        expect(request.state.explicits).toEqual(state.explicits)
        return Promise.resolve(
          jsonResponse({
            rulesetIdentity: initialFixture.rulesetIdentity,
            ruleVersion: 'sanctification-test',
            ledgerVersion: 'test',
            snapshotId: state.snapshotId,
            action: 'DIVINE',
            applied: true,
            reason: '',
            state: next,
            consumedOmens: ['Omen_of_Sanctification'],
            remainingOmens: [],
            events: [],
            assumptions: [
              {
                id: sanctificationAssumption,
                candidateUnit: 'numeric modifier stat',
                n: 45,
                candidates: [],
                min: 78,
                max: 122,
                sourceUrl: 'https://poe2db.tw/us/Sanctified_Items',
                reason: 'Simulator policy',
              },
            ],
          }),
        )
      }
      return fixtureFetch(input, init)
    })
    const mounted = show()
    await screen.findByText(/17.*maximum Life/)
    fireEvent.click(outerMaterialTab('Omen'))
    fireEvent.contextMenu(currencyButton('Omen of Sanctification'))
    fireEvent.click(outerMaterialTab('Currency'))
    fireEvent.click(currencyButton('Divine Orb'))
    fireEvent.click(
      screen.getByRole('button', {
        name: 'Use selected currency on the central item',
      }),
    )
    await waitFor(() => expect(screen.getByText('Sanctified')).toBeVisible())
    expect(
      screen.getByText(fractured ? /17.*maximum Life/ : /13.*maximum Life/),
    ).toBeVisible()
    const recorded = currentFrame(
      new LocalFilmRepository(localStorage).load(),
    )!.state
    expect(recorded.explicits).toEqual(state.explicits)
    expect(recorded.sanctification).toEqual(sanctification)
    expect(useItemDraft.getState().activeOmens).toEqual([])
    mounted.unmount()
    client.clear()
    show()
    expect(screen.getByText('Sanctified')).toBeVisible()
    expect(
      screen.getByText(fractured ? /17.*maximum Life/ : /13.*maximum Life/),
    ).toBeVisible()
  },
)

it('sanctifies a restored hidden slot item with unresolved Augment text and preserves its checkpoint', () =>
  sanctifyCheckpoint('current'))
it.each(['legacy flat', 'legacy slots'] as const)(
  'continues a %s checkpoint from the library and sanctifies it under current rules',
  sanctifyCheckpoint,
  15000,
)

async function sanctifyCheckpoint(
  source: 'current' | 'legacy flat' | 'legacy slots',
) {
  useItemDraft.getState().setBase()
  const sanctify = 'Omen_of_Sanctification'
  const whittling = 'Omen_of_Whittling'
  const hidden = {
    id: 'explicit-0',
    side: 'SUFFIX',
    minimumModifierLevel: 40,
    revealPool: 'ALTERED',
  } as const
  const modifier = { modifierId: 'p', values: { life: 17 } }
  const observations = {
    socketCount: null,
    augmentEffects: ['Unknown installed modifier effect'],
    grantedSkills: [],
  }
  const state: ConcreteItem = {
    ...concreteInitial(initial),
    rarity: 'RARE',
    observations,
    explicits: [modifier],
    desecrated: [{ ...hidden, modifierId: null }],
  }
  const slots: AbyssState['slots'] = [
    { id: 'explicit-1', side: 'PREFIX', desecrated: false, modifier },
    { ...hidden, modifier: null, desecrated: true },
  ]
  const sanctification = {
    policy: sanctificationPolicy,
    implicits: {},
    explicits: { p: { life: 79 } },
  }
  const checkpoint = {
    item: {
      ...state,
      explicits: [],
      desecrated: [],
      conditions: ['SANCTIFIED'],
      sanctification,
    },
    slots,
    offer: null,
  }
  const repo = new LocalFilmRepository(localStorage)
  const legacy = source !== 'current'
  const originalState = legacy
    ? { ...state, snapshotId: 'previous-snapshot' }
    : state
  const original = startFilm(
    emptyFilms(),
    originalState,
    'hidden',
    legacy ? 'previous-rules' : initial.rulesetIdentity,
    undefined,
    legacy ? 'previous-key' : undefined,
  )
  const originalFilm = original.films[0]!
  originalFilm.title = 'Hidden slot'
  const before = {
    item: { ...state, explicits: [], desecrated: [] },
    slots,
    offer: null,
  }
  if (source === 'legacy slots')
    originalFilm.frames[0]!.abyss = {
      ...before,
      item: { ...before.item, snapshotId: originalState.snapshotId },
    }
  repo.save(
    legacy
      ? startFilm(
          original,
          concreteInitial(initial),
          'active',
          initial.rulesetIdentity,
        )
      : original,
  )
  const fetch = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input)
    if (url.includes('/initial?')) return Promise.resolve(jsonResponse(initial))
    if (url.endsWith('/session-compatibility'))
      return Promise.resolve(
        jsonResponse({
          compatible: true,
          sameRules: false,
          compatibilityId: initial.compatibilityId,
          state,
          abyss: before,
          reasons: [],
        }),
      )
    if (url.endsWith('/abyss/import'))
      return Promise.resolve(jsonResponse({}, 422))
    if (url.endsWith('/abyss/validate'))
      return Promise.resolve(jsonResponse(JSON.parse(String(init?.body)).state))
    if (url.endsWith('/abyss/currency'))
      return Promise.resolve(
        jsonResponse({
          state: checkpoint,
          action: 'DIVINE',
          applied: true,
          reason: '',
          consumedOmens: [sanctify],
          remainingOmens: [whittling],
        }),
      )
    return fixtureFetch(input, init)
  })
  vi.stubGlobal('fetch', fetch)
  const mounted = show()
  if (legacy) {
    await openWorkbenchPanel(screen.getByRole('tab', { name: 'History' }))
    fireEvent.click(
      await screen.findByRole('button', {
        name: 'Select session: Hidden slot',
      }),
    )
    const launch = await screen.findByRole('button', {
      name: 'Continue in simulation',
    })
    await act(async () => fireEvent.click(launch))
    const continueButton = await screen.findByRole(
      'button',
      {
        name: 'Continue in a new session',
      },
      { timeout: 4000 },
    )
    await waitFor(() => expect(continueButton).toBeEnabled())
    fireEvent.click(continueButton)
    await waitFor(() => expect(repo.load().films).toHaveLength(3))
    const checked = fetch.mock.calls.filter(([url]) =>
      String(url).endsWith('/session-compatibility'),
    )
    expect(checked).toHaveLength(1)
    expect(JSON.parse(String(checked[0]![1]!.body))).toEqual({
      state: originalState,
      abyss: originalFilm.frames[0]!.abyss,
      compatibilityId: 'previous-key',
    })
    const history = repo.load()
    expect(
      history.films.find((film) => film.id === history.active),
    ).toMatchObject({
      rulesetIdentity: initial.rulesetIdentity,
      compatibilityId: initial.compatibilityId,
      continuationOf: {
        sessionId: originalFilm.id,
        frameIndex: 0,
        rulesetIdentity: 'previous-rules',
      },
      frames: [{ state, abyss: before }],
    })
  }
  await screen.findByText(/17.*maximum Life/)
  await waitFor(() => expect(outerMaterialTab('Omen')).toBeEnabled())
  fireEvent.click(outerMaterialTab('Omen'))
  fireEvent.contextMenu(currencyButton('Omen of Whittling'))
  fireEvent.contextMenu(currencyButton('Omen of Sanctification'))
  fireEvent.click(outerMaterialTab('Currency'))
  fireEvent.click(currencyButton('Divine Orb'))
  const apply = screen.getByRole('button', {
    name: 'Use selected currency on the central item',
  })
  await waitFor(() => expect(apply).toBeEnabled())
  fireEvent.click(apply)
  expect(await screen.findByText('Sanctified')).toBeVisible()
  expect(screen.getByText(/13.*maximum Life/)).toBeVisible()
  const calls = fetch.mock.calls.filter(([url]) =>
    String(url).endsWith('/abyss/currency'),
  )
  expect(calls).toHaveLength(1)
  const request = calls[0]![1]!
  expect(request.method).toBe('POST')
  expect(new Headers(request.headers).get('X-Crafting-Ruleset')).toBe(
    initial.rulesetIdentity,
  )
  expect(JSON.parse(String(request.body))).toMatchObject({
    state: {
      item: { rarity: 'RARE', observations, explicits: [] },
      slots,
      offer: null,
    },
    action: 'DIVINE',
    activeOmens: [whittling, sanctify],
  })
  expect(useItemDraft.getState().activeOmens).toEqual([whittling])
  expect(currentFrame(repo.load())).toMatchObject({
    state: { ...state, conditions: ['SANCTIFIED'], sanctification },
    abyss: checkpoint,
    manual: { action: 'DIVINE', consumedOmens: [sanctify] },
  })
  if (legacy)
    expect(
      repo.load().films.find((film) => film.id === originalFilm.id),
    ).toEqual(originalFilm)
  mounted.unmount()
  client.clear()
  fetch.mockClear()
  show()
  expect(await screen.findByText('Sanctified')).toBeVisible()
  expect(screen.getByText(/13.*maximum Life/)).toBeVisible()
  fireEvent.click(screen.getByRole('button', { name: 'Desecrated Reveal' }))
  fireEvent.click(
    screen.getByRole('button', {
      name: 'Use selected currency on the central item',
    }),
  )
  const dialog = await screen.findByRole('dialog', {
    name: 'Desecrated Reveal',
  })
  await waitFor(() => {
    const validation = fetch.mock.calls.find(([url]) =>
      String(url).endsWith('/abyss/validate'),
    )
    expect(JSON.parse(String(validation?.[1]?.body ?? '{}'))).toEqual({
      state: checkpoint,
    })
  })
  expect(
    await within(dialog).findByRole('button', {
      name: 'Apply chosen modifier',
    }),
  ).toBeDisabled()
  expect(
    fetch.mock.calls.some(([url]) => String(url).endsWith('/abyss/eligible')),
  ).toBe(false)
}
