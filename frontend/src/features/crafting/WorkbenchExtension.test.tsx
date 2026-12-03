import { parsedTextFixture } from './item-editor/fixtures.test-support'
import {
  currencyButton,
  outerMaterialTab,
} from '../../shared/test/workbenchQueries'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CraftingPage } from './CraftingPage'
import { useItemDraft } from './draft'
import { abyssFromConcrete } from './crafting-state/craftingState'
import {
  fixtureFetch,
  initialFixture,
  jsonResponse,
} from '../../shared/test/craftingFixtures'
import { concreteInitial, mapSolarText } from './workbenchApi'
import type { AppliedItem, ConcreteItem, WorkbenchAction } from './workbenchApi'
import type { Item } from './itemModels'
import {
  emptyFilms,
  startFilm,
  recordAbyss,
  LocalFilmRepository,
  currentFrame,
} from './workbenchHistory'
import { topBase } from './topBases'
import { HistoryCard } from './session-history/HistoryCard'

let client: QueryClient
beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  useItemDraft.getState().setBase()
})
afterEach(() => client.clear())
function show() {
  return render(
    <QueryClientProvider client={client}>
      <CraftingPage />
    </QueryClientProvider>,
  )
}
const useCurrency = (name: string) => {
  fireEvent.click(currencyButton(name))
  fireEvent.click(
    screen.getByRole('button', {
      name: 'Use selected currency on the central item',
    }),
  )
}
function favoriteOmen(name: string, slot: number) {
  fireEvent.click(outerMaterialTab('Omen'))
  fireEvent.click(currencyButton(name))
  fireEvent.click(
    screen.getByRole('button', { name: `Favorite slot ${slot}: empty` }),
  )
  const button = screen.getByRole('button', {
    name: `Favorite slot ${slot}: ${name}`,
  })
  fireEvent.contextMenu(button)
  fireEvent.click(outerMaterialTab('Currency'))
  return button
}
describe('Workbench extensions', () => {
  it('activates the reviewed Whittling pair and updates all local candidates without hover requests', async () => {
    const definitions = {
      ...initialFixture.modifiers,
      p: { ...initialFixture.modifiers.p!, requiredItemLevel: 20 },
      p2: {
        ...initialFixture.modifiers.p!,
        id: 'p2',
        familyIds: ['p2'],
        requiredItemLevel: 20,
      },
      s: { ...initialFixture.modifiers.s!, requiredItemLevel: 1 },
    }
    const state: ConcreteItem = {
      ...concreteInitial(initialFixture),
      rarity: 'RARE',
      explicits: [
        { modifierId: 'p', values: { life: 10 } },
        { modifierId: 'p2', values: { life: 10 } },
        { modifierId: 's', values: { strength: 5 } },
      ],
    }
    new LocalFilmRepository(window.localStorage).save(
      startFilm(emptyFilms(), state, 'preview', 'fixture-ruleset'),
    )
    client.setQueryData(['crafting', 'initial', 'solar', 82, 'manual'], {
      ...initialFixture,
      modifiers: definitions,
    })
    const fetch = vi.fn(fixtureFetch)
    vi.stubGlobal('fetch', fetch)
    show()
    const whittling = favoriteOmen('Omen of Whittling', 1)
    expect(
      screen.getByRole('article').querySelectorAll('[data-removal-candidate]'),
    ).toHaveLength(1)
    const sinistral = favoriteOmen('Omen of Sinistral Erasure', 2)
    expect(whittling).toHaveClass('is-active-omen')
    expect(sinistral).toHaveClass('is-active-omen')
    expect(
      screen.getByRole('article').querySelectorAll('[data-removal-candidate]'),
    ).toHaveLength(2)
    const requests = fetch.mock.calls.length
    const candidate = screen
      .getByRole('article')
      .querySelector<HTMLElement>('[data-removal-candidate]')!
    expect(candidate).not.toHaveAttribute('title')
    fireEvent.focusIn(candidate)
    expect(screen.getByRole('tooltip')).toHaveTextContent(
      'Eligible Whittling removal candidate',
    )
    expect(
      document.querySelector('.workbench-feedback-region'),
    ).toContainElement(screen.getByRole('tooltip'))
    fireEvent.keyDown(document, { key: 'Escape' })
    fireEvent.pointerMove(screen.getByRole('article'), {
      clientX: 30,
      clientY: 40,
    })
    fireEvent.pointerMove(screen.getByRole('article'), {
      clientX: 50,
      clientY: 60,
    })
    expect(fetch.mock.calls).toHaveLength(requests)
    fireEvent.contextMenu(sinistral)
    expect(
      screen.getByRole('article').querySelectorAll('[data-removal-candidate]'),
    ).toHaveLength(1)
    fireEvent.contextMenu(whittling)
    expect(
      screen.getByRole('article').querySelectorAll('[data-removal-candidate]'),
    ).toHaveLength(0)
  })
  it('highlights tied unrevealed slots on a restored item with the same slot and modifier ID', async () => {
    const initial = {
      ...initialFixture,
      modifiers: {
        ...initialFixture.modifiers,
        p: { ...initialFixture.modifiers.p!, requiredItemLevel: 20 },
        s: { ...initialFixture.modifiers.s!, requiredItemLevel: 1 },
      },
    }
    const state: ConcreteItem = {
      ...concreteInitial(initial),
      rarity: 'RARE',
      explicits: [
        { modifierId: 'p', values: { life: 10 } },
        { modifierId: 's', values: { strength: 5 } },
      ],
      desecrated: [
        { id: 'p', side: 'SUFFIX', modifierId: null },
        {
          id: 'hidden-b',
          side: 'SUFFIX',
          modifierId: null,
          minimumModifierLevel: 40,
        },
      ],
    }
    new LocalFilmRepository(window.localStorage).save(
      startFilm(emptyFilms(), state, 'preview', initial.rulesetIdentity),
    )
    client.setQueryData(['crafting', 'initial', 'solar', 82, 'manual'], initial)
    client.setQueryData(
      ['abyss-v1', initial.rulesetIdentity, JSON.stringify(state), false],
      abyssFromConcrete(state, initial),
    )
    vi.stubGlobal('fetch', fixtureFetch)
    useItemDraft.getState().setActiveOmens(['Omen_of_Whittling'])
    show()
    const card = await screen.findByRole('article')
    const highlighted = () =>
      Array.from(
        card.querySelectorAll<HTMLElement>('[data-removal-candidate]'),
        (row) => row.dataset.removalCandidate,
      ).sort()
    expect(highlighted()).toEqual(['hidden-b', 'p', 's'])
    expect(
      card.querySelector('[data-removal-candidate="p"] [role="img"]'),
    ).toBeInTheDocument()
    act(() =>
      useItemDraft
        .getState()
        .setActiveOmens(['Omen_of_Whittling', 'Omen_of_Sinistral_Erasure']),
    )
    expect(highlighted()).toEqual(['p'])
    expect(
      card.querySelector('[data-removal-candidate="p"] [role="img"]'),
    ).toBeNull()
  })
  it('marks just the changed slot or modifier when their IDs match in the workbench and saved history', async () => {
    const initial = {
      ...initialFixture,
      state: {
        ...initialFixture.state,
        baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
      },
    }
    const before: ConcreteItem = {
      ...concreteInitial(initial),
      rarity: 'RARE',
      explicits: [{ modifierId: 'p', values: { life: 10 } }],
    }
    const hidden: ConcreteItem = {
      ...before,
      desecrated: [{ id: 'p', side: 'SUFFIX', modifierId: null }],
    }
    const rerolled = {
      ...hidden,
      explicits: [{ modifierId: 'p', values: { life: 19 } }],
    }
    const { rulesetIdentity } = initial
    let history = startFilm(
      emptyFilms(),
      before,
      'colliding-ids',
      rulesetIdentity,
    )
    history = recordAbyss(
      history,
      before,
      abyssFromConcrete(hidden, initial),
      'Preserved_Collarbone',
      'unused',
      rulesetIdentity,
    )
    history = recordAbyss(
      history,
      hidden,
      abyssFromConcrete(rerolled, initial),
      'DIVINE',
      'unused',
      rulesetIdentity,
    )
    new LocalFilmRepository(window.localStorage).save(history)
    const film = history.films[0]!
    client.setQueryData(['crafting', 'initial', 'solar', 82, 'manual'], initial)
    for (const { abyss } of film.frames.slice(1))
      client.setQueryData(
        ['abyss-v1', rulesetIdentity, JSON.stringify(abyss), false],
        abyss,
      )
    vi.stubGlobal('fetch', fixtureFetch)
    const bench = show()
    const liveCard = await within(bench.container).findByRole('article')
    const savedView = (position: number) => (
      <QueryClientProvider client={client}>
        <HistoryCard film={film} frame={film.frames[position]!} />
      </QueryClientProvider>
    )
    const saved = render(savedView(2))
    function markedRows() {
      return [liveCard, within(saved.container).getByRole('article')].map(
        (card) => {
          const rows = card.querySelectorAll('[data-last-currency-affected]')
          expect(rows).toHaveLength(1)
          return rows[0]!
        },
      )
    }
    for (const row of markedRows())
      expect(row).toHaveTextContent('+19 to maximum Life')
    await act(async () => {
      fireEvent.click(
        within(bench.container).getByRole('button', {
          name: 'Previous crafting step',
        }),
      )
    })
    saved.rerender(savedView(1))
    await waitFor(() => {
      for (const row of markedRows())
        expect(row.querySelector('.abyss-unrevealed-rune')).not.toBeNull()
    })
  })
  it('prevents unverified matching omen combinations and removes activation when the last favorite is replaced', async () => {
    vi.stubGlobal('fetch', fixtureFetch)
    show()
    await waitFor(() =>
      expect(
        client.getQueryData(['crafting', 'initial', 'solar', 82, 'manual']),
      ).toBeDefined(),
    )
    const sinistral = favoriteOmen('Omen of Sinistral Exaltation', 1)
    const dextral = favoriteOmen('Omen of Dextral Exaltation', 2)
    expect(sinistral).toHaveClass('is-active-omen')
    expect(dextral).not.toHaveClass('is-active-omen')
    expect(
      document.querySelector('.craft-page > .sr-only[role="status"]'),
    ).toHaveTextContent('combination has not been verified')
    fireEvent.contextMenu(sinistral)
    fireEvent.contextMenu(dextral)
    expect(dextral).toHaveClass('is-active-omen')
    fireEvent.click(outerMaterialTab('Omen'))
    fireEvent.click(screen.getByRole('button', { name: 'Omen of the Blessed' }))
    fireEvent.click(dextral)
    expect(useItemDraft.getState().activeOmens).toEqual([])
    expect(
      screen.queryByRole('checkbox', { name: /^Omen of / }),
    ).not.toBeInTheDocument()
    expect(
      screen.queryByRole('checkbox', { name: 'Show legacy Omens' }),
    ).not.toBeInTheDocument()
  })
  it('consumes the matching affix omen and preserves the unrelated Blessed omen until Divine', async () => {
    const bodies: {
      state: ConcreteItem
      action: WorkbenchAction
      activeOmens: string[]
    }[] = []
    vi.stubGlobal('fetch', (url: RequestInfo | URL, init?: RequestInit) => {
      if (!String(url).endsWith('/workbench/apply'))
        return fixtureFetch(url, init)
      const b = JSON.parse(String(init?.body)) as (typeof bodies)[number]
      bodies.push(b)
      const divine = b.action === 'DIVINE'
      const consumed = divine
        ? 'Omen_of_the_Blessed'
        : 'Omen_of_Sinistral_Exaltation'
      return Promise.resolve(
        jsonResponse({
          rulesetIdentity: 'fixture-ruleset',
          ruleVersion: 'solar-workbench-affix-v2',
          ledgerVersion: 'solar-uniform-assumptions-v1',
          snapshotId: b.state.snapshotId,
          action: b.action,
          applied: true,
          reason: '',
          assumptions: [],
          consumedOmens: [consumed],
          remainingOmens: b.activeOmens.filter((id) => id !== consumed),
          state: {
            ...b.state,
            explicits: divine
              ? b.state.explicits
              : [{ modifierId: 'p', values: { life: 17 } }],
            implicits: divine
              ? [
                  {
                    modifierId: 'implicit',
                    values: { base_spirit_from_equipment: 10 },
                  },
                ]
              : b.state.implicits,
          },
          events: divine
            ? [
                {
                  kind: 'REROLL_IMPLICIT',
                  modifierId: 'implicit',
                  values: { base_spirit_from_equipment: 10 },
                  selectionProbability: 1,
                },
              ]
            : [
                {
                  kind: 'ADD',
                  modifierId: 'p',
                  values: { life: 17 },
                  selectionProbability: 0.6,
                },
              ],
        }),
      )
    })
    show()
    await waitFor(() =>
      expect(
        client.getQueryData(['crafting', 'initial', 'solar', 82, 'manual']),
      ).toBeDefined(),
    )
    act(() =>
      client.setQueryData(
        ['crafting', 'workbench', useItemDraft.getState().baseRevision],
        {
          rulesetIdentity: 'fixture-ruleset',
          ruleVersion: 'solar-workbench-affix-v2',
          ledgerVersion: 'solar-uniform-assumptions-v1',
          snapshotId: 'fixture-v1',
          state: { ...concreteInitial(initialFixture), rarity: 'RARE' },
          action: 'REGAL',
          applied: true,
          reason: '',
          events: [],
          assumptions: [],
          consumedOmens: [],
          remainingOmens: [],
        } satisfies AppliedItem,
      ),
    )
    const exaltation = favoriteOmen('Omen of Sinistral Exaltation', 1)
    const blessed = favoriteOmen('Omen of the Blessed', 2)
    useCurrency('Exalted Orb')
    await waitFor(() =>
      expect(exaltation).toHaveAttribute('aria-pressed', 'false'),
    )
    expect(blessed).toHaveClass('is-active-omen')
    expect(screen.getByRole('article')).toHaveTextContent('+17 to maximum Life')
    useCurrency('Divine Orb')
    await waitFor(() =>
      expect(blessed).toHaveAttribute('aria-pressed', 'false'),
    )
    expect(screen.getByRole('article')).toHaveTextContent('+10 to Spirit')
    expect(screen.getByRole('article')).toHaveTextContent('+17 to maximum Life')
    expect(bodies[0]!.activeOmens).toHaveLength(2)
    expect(bodies[1]!.activeOmens).toEqual(['Omen_of_the_Blessed'])
    expect(
      screen.getByRole('tab', { name: 'Crafting Workbench' }),
    ).toHaveAttribute('aria-selected', 'true')
  })

  it.each([
    ['solar', 'Solar Amulet', 'Amulets', 'solar'],
    [
      'soldier',
      'Soldier Cuirass',
      'Body Armours',
      'Metadata/Items/Armours/BodyArmours/FourBodyStr3Endgame',
    ],
  ])(
    'imports %s into its own catalog and preserves text and saved state',
    async (key, baseName, itemClass, baseId) => {
      const original = `Item Class: ${itemClass}\nRarity: Rare\nImported Item\n${baseName}\n--------\nItem Level: 82\n--------\n+17 to maximum Life`
      const initial = {
        ...initialFixture,
        state: {
          ...initialFixture.state,
          baseItemId: baseId,
          implicits: key === 'solar' ? initialFixture.state.implicits : [],
        },
      }
      client.setQueryData(['crafting', 'initial', key, 82, 'manual'], initial)
      const parsed: Item = {
        text: { originalText: original, lines: [] },
        locale: 'en',
        itemClass,
        rarity: 'RARE',
        rarityText: 'Rare',
        nameLines: [],
        displayName: 'Imported Solar',
        displayBase: baseName,
        itemLevel: 82,
        properties: [],
        requirements: [],
        markedModifiers: [],
        modifiers: [],
        flags: [],
        unparsedLines: [],
        warnings: [],
      }
      client.setQueryData(['workbench', 'current-item'], parsed)
      useItemDraft.getState().setBase(82, key as 'solar' | 'soldier')
      vi.stubGlobal('fetch', (url: RequestInfo | URL, init?: RequestInit) =>
        String(url).endsWith('/prepare-text')
          ? Promise.resolve(
              jsonResponse({
                parsed: { ...parsed, text: parsedTextFixture(original).text },
                mapping: {
                  mapped: true,
                  state: {
                    ...concreteInitial(initial),
                    ...(key === 'soldier' ? { equipmentQuality: 20 } : {}),
                    desecrated: [],
                    rarity: 'RARE',
                    explicits: [{ modifierId: 'p', values: { life: 17 } }],
                  },
                  issues: [],
                },
              }),
            )
          : fixtureFetch(url, init),
      )
      show()
      await waitFor(() =>
        expect(screen.getByRole('button', { name: 'Edit item' })).toBeEnabled(),
      )
      fireEvent.click(screen.getByRole('button', { name: 'Edit item' }))
      fireEvent.change(
        screen.getByRole('textbox', { name: 'Item text copied from the game' }),
        { target: { value: original } },
      )
      fireEvent.click(screen.getByRole('button', { name: 'Apply' }))
      await waitFor(() =>
        expect(screen.getByRole('article')).toHaveTextContent(
          '+17 to maximum Life',
        ),
      )
      expect(document.getElementById('item-input-panel')).not.toHaveAttribute(
        'open',
      )
      const saved = new LocalFilmRepository(window.localStorage).load()
      expect(saved.films.at(-1)?.sourceDocument).toBe(original)
      expect(saved.films.at(-1)?.frames[0]?.state.baseItemId).toBe(baseId)
      expect(saved.films.at(-1)?.frames[0]?.state.explicits).toEqual([
        { modifierId: 'p', values: { life: 17 } },
      ])
      if (key === 'soldier') {
        expect(saved.films.at(-1)?.frames[0]?.state.equipmentQuality).toBe(20)
        expect(screen.getByRole('article')).toHaveTextContent('Quality: +20%')
      }
      const whittling = favoriteOmen('Omen of Whittling', 1)
      expect(whittling).toHaveClass('is-active-omen')
    },
  )

  it('rejects an unknown mapped modifier instead of rendering it as a validated item', async () => {
    vi.stubGlobal('fetch', () =>
      Promise.resolve(
        jsonResponse({
          mapped: true,
          state: {
            ...concreteInitial(initialFixture),
            explicits: [{ modifierId: 'unknown', values: { life: 17 } }],
          },
          issues: [],
        }),
      ),
    )
    await expect(
      mapSolarText(
        'text',
        new AbortController().signal,
        initialFixture.modifiers,
        'fixture-ruleset',
      ),
    ).rejects.toThrow('verify')
  })
})

it('uses scrap on restored ordinary slots while keeping their IDs and unresolved Augment observations', async () => {
  const catalog = {
    ...initialFixture,
    state: {
      ...initialFixture.state,
      baseItemId: topBase('soldier')!.id,
      implicits: [],
    },
    equipmentQuality: 0,
  }
  const state: ConcreteItem = {
    ...concreteInitial(catalog),
    rarity: 'RARE',
    desecrated: [],
    explicits: [{ modifierId: 'p', values: { life: 17 } }],
    observations: {
      socketCount: null,
      augmentEffects: ['Unknown installed modifier effect'],
      grantedSkills: [],
    },
  }
  const abyss = abyssFromConcrete(state, catalog)
  abyss.slots[0]!.id = 'remaining-slot-7'
  const improved = { ...abyss, item: { ...abyss.item, equipmentQuality: 20 } }
  const history = startFilm(
    emptyFilms(),
    state,
    'armour',
    catalog.rulesetIdentity,
  )
  currentFrame(history)!.abyss = abyss
  const repo = new LocalFilmRepository(localStorage)
  repo.save(history)
  client.setQueryData(['crafting', 'initial', 'soldier', 82, 'manual'], catalog)
  const apply = vi.fn<(body: unknown) => Response>(() =>
    jsonResponse({
      state: improved,
      action: 'ARMOURERS_SCRAP',
      applied: true,
      reason: '',
      consumedOmens: [],
      remainingOmens: [],
    }),
  )
  vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) => {
    if (String(input).includes('/initial?'))
      return Promise.resolve(jsonResponse(catalog))
    if (String(input).endsWith('/abyss/currency'))
      return Promise.resolve(apply(JSON.parse(String(init?.body))))
    return fixtureFetch(input, init)
  })
  const mounted = show()
  await screen.findByText(/17.*maximum Life/)
  await waitFor(() => expect(currencyButton("Armourer's Scrap")).toBeEnabled())
  fireEvent.contextMenu(currencyButton("Armourer's Scrap"))
  fireEvent.click(
    screen.getByRole('button', {
      name: 'Use selected currency on the central item',
    }),
  )
  await waitFor(() => expect(repo.load().cursor).toBe(1))
  expect(apply.mock.calls).toEqual([
    [{ state: abyss, action: 'ARMOURERS_SCRAP', activeOmens: [] }],
  ])
  const expected = {
    state: { ...state, equipmentQuality: 20 },
    abyss: improved,
  }
  expect(currentFrame(repo.load())).toMatchObject(expected)
  mounted.unmount()
  client.clear()
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  client.setQueryData(['crafting', 'initial', 'soldier', 82, 'manual'], catalog)
  show()
  await waitFor(() =>
    expect(screen.getByRole('article')).toHaveTextContent('Quality: +20%'),
  )
  expect(currentFrame(repo.load())).toMatchObject(expected)
})
