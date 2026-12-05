import { routeKeys } from './routeIdentity'
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import type { ConcreteItem, DesecratedSlot } from '../workbenchApi'
import { setLocale } from '../../../shared/i18n/i18n'
import type { Initial } from '../craftingApi'
import { CurrencyPriceContext } from '../currency-prices/context'
import { requestFixture } from '../path-tree/fixtures.test-support'
import { rulesetHeader } from '../rulesetIdentity'
import { acquisitionGroupKey } from './acquisitionRouteGroups'
import { AcquisitionRouteResults } from './AcquisitionRouteResults'
import { IDBFactory } from 'fake-indexeddb'
import { webcrypto } from 'node:crypto'
import { IndexedFilmRepository } from '../session-library/IndexedFilmRepository'
import { fractureSessions } from './fractureStrategy'
import { routeBranches } from './routeBranches'
import { fixedRouteQuery } from './fixedRouteGrades'
import {
  loadAcquisitionRoutes,
  type AcquisitionResult,
  type AcquisitionRoute,
} from './acquisitionRouteApi'

afterEach(() => vi.unstubAllGlobals())

const baseId = 'Metadata/Items/Amulets/FourAmulet9'
const request = requestFixture()
request.start.item = {
  ...request.start.item,
  baseItemId: baseId,
  snapshotId: initialFixture.state.snapshotId,
  explicits: [],
  implicits: initialFixture.state.implicits.map((m) => ({
    ...m,
    fractured: false,
  })),
}
request.goal.general.baseItemId = baseId
request.start.provenance.rulesetIdentity = initialFixture.rulesetIdentity

const breach = 'amulet:prefix:essence-maximum-quality'
const qualityStat = 'local_maximum_quality_+'
const definitions: Initial['modifiers'] = {
  [breach]: {
    id: breach,
    name: 'of the Breach',
    text: '+20% to Maximum Quality',
    tier: 1,
    affixType: 'PREFIX',
    familyIds: ['LocalMaximumQuality'],
    stats: [{ id: qualityStat, min: 20, max: 20 }],
  },
  life: {
    id: 'life',
    name: 'Life',
    text: '+(10—20) to maximum Life',
    stats: [{ id: 'life', min: 10, max: 20 }],
    tier: 1,
    affixType: 'PREFIX',
    familyIds: [],
  },
  spirit: {
    id: 'spirit',
    name: 'Spirit',
    text: '+(40—49) to Spirit',
    stats: [{ id: 'spirit', min: 40, max: 49 }],
    tier: 1,
    affixType: 'PREFIX',
    familyIds: [],
  },
  'life-t2': {
    id: 'life-t2',
    name: 'Life',
    text: '+(5—9) to maximum Life',
    stats: [{ id: 'life', min: 5, max: 9 }],
    tier: 2,
    affixType: 'PREFIX',
    familyIds: [],
  },
  mana: {
    id: 'mana',
    name: 'Mana',
    text: '+(45—55) to maximum Mana',
    stats: [{ id: 'mana', min: 45, max: 55 }],
    tier: 1,
    affixType: 'PREFIX',
    familyIds: [],
  },
  cold: {
    id: 'cold',
    name: 'Cold',
    text: '+(5—12)% to Cold Resistance',
    stats: [{ id: 'cold', min: 5, max: 12 }],
    tier: 1,
    affixType: 'SUFFIX',
    familyIds: [],
  },
}

const market = {
  data: {
    snapshot: {
      league: 'Test',
      updatedAt: '2026-11-09T00:00:00Z',
      exaltedPerDivine: 500,
      prices: {
        'Flesh Catalyst': { name: 'Flesh Catalyst', exalted: 2, divine: 0.004 },
        'Exalted Orb': { name: 'Exalted Orb', exalted: 1, divine: 0.002 },
        'Essence of the Breach': {
          name: 'Essence of the Breach',
          exalted: 8,
          divine: 0.016,
        },
        'Fracturing Orb': { name: 'Fracturing Orb', exalted: 10, divine: 0.02 },
        'Preserved Collarbone': {
          name: 'Preserved Collarbone',
          exalted: 8,
          divine: 0.016,
        },
        'Chaos Orb': { name: 'Chaos Orb', exalted: 2, divine: 0.004 },
        'Omen of Whittling': {
          name: 'Omen of Whittling',
          exalted: 3,
          divine: 0.006,
        },
        'Perfect Exalted Orb': {
          name: 'Perfect Exalted Orb',
          exalted: 5,
          divine: 0.01,
        },
      },
    },
    nextRefreshAllowedAt: '2026-11-09T01:00:00Z',
    stale: false,
    unavailable: false,
  },
  pending: false,
  refreshing: false,
  error: false,
  refresh: vi.fn(),
}

function observed(life: number | null, cold: number | null): ConcreteItem {
  return {
    ...request.start.item,
    rarity: 'RARE',
    catalystQuality: null,
    explicits: [
      ...(life == null ? [] : [{ modifierId: 'life', values: { life } }]),
      ...(cold == null ? [] : [{ modifierId: 'cold', values: { cold } }]),
    ],
  }
}

function serve(result: AcquisitionResult) {
  const fetch = vi.fn().mockImplementation(
    async () =>
      new Response(JSON.stringify(result), {
        headers: {
          [rulesetHeader]: request.start.provenance.rulesetIdentity,
        },
      }),
  )
  vi.stubGlobal('fetch', fetch)
  return fetch
}
function show(
  start = request,
  onRulesChanged = () => {},
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } }),
) {
  client.setQueryData(['crafting', 'initial', 'solar', 82, 'manual'], {
    ...initialFixture,
    state: { ...initialFixture.state, baseItemId: baseId },
    modifiers: { ...initialFixture.modifiers, ...definitions },
  })
  return render(
    <QueryClientProvider client={client}>
      <CurrencyPriceContext.Provider value={market}>
        <AcquisitionRouteResults
          onRulesChanged={onRulesChanged}
          request={start}
          definitions={definitions}
          baseName="Solar Amulet"
          active
        />
      </CurrencyPriceContext.Provider>
    </QueryClientProvider>,
  )
}

async function showTwoRoutes() {
  await setLocale('en')
  const step = { action: 'EXALTED', omens: [], acquired: [], lost: [] }
  const fetch = serve({
    states: [
      observed(17, null),
      observed(null, 9),
      observed(17, 7),
      observed(16, 9),
      observed(13, null),
    ],
    cards: [
      {
        options: [
          { number: 1, modifierIds: ['life'] },
          { number: 2, modifierIds: ['cold'] },
        ],
      },
    ],
    routes: [
      {
        cardIndex: 0,
        order: [1, 2],
        stateIndices: [0, 2],
        probability: 0.27,
        steps: [
          {
            ...step,
            action: 'PERFECT_ESSENCE_ENHANCEMENT',
            omens: ['Omen_of_Sinistral_Crystallisation'],
            acquired: [1],
          },
          { ...step, action: 'Preserved_Collarbone', acquired: [2] },
        ],
      },
      {
        cardIndex: 0,
        order: [1, 2, 1],
        stateIndices: [4, 1, 3],
        probability: null,
        steps: [
          { ...step, acquired: [1] },
          { ...step, acquired: [2], lost: [1] },
          { ...step, acquired: [1] },
        ],
      },
    ],
    complete: false,
  })
  show()
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  const first = within(list).getByRole('button', { pressed: true })
  const second = within(list).getByRole('button', { pressed: false })
  return { fetch, first, second }
}

it('requests the current item and goal, and describes the materials, gains and losses', async () => {
  const { fetch, second } = await showTwoRoutes()
  const [path, options] = fetch.mock.calls[0]!
  expect(path).toBe('/api/v1/crafting/support/goal-filters/routes')
  expect(options.method).toBe('POST')
  expect(JSON.parse(options.body)).toEqual({
    item: request.start.item,
    goal: request.goal,
  })
  expect(options.signal).toBeInstanceOf(AbortSignal)
  expect(screen.queryByText('Modifier acquisition order')).toBeNull()
  expect(screen.getByRole('region', { name: 'History' })).toBeVisible()
  fireEvent.click(second)
  expect(screen.getByRole('article', { name: 'Item card' })).toHaveTextContent(
    'maximum Life',
  )
})

it('previews the selected final item and navigates its returned states and cumulative costs', async () => {
  const { first, second } = await showTwoRoutes()
  expect(first).toHaveAccessibleName(/maximum Life → .*Cold Resistance.*27%/)
  const card = () => screen.getByRole('article', { name: 'Item card' })
  const previous = screen.getByRole('button', {
    name: 'Previous crafting step',
  })
  const next = screen.getByRole('button', { name: 'Next crafting step' })
  expect(card()).toHaveTextContent('+17 to maximum Life')
  expect(card()).toHaveTextContent('+7% to Cold Resistance')
  expect(next).toBeDisabled()
  const history = screen.getByRole('region', { name: 'History' })
  expect(
    within(history).getByRole('img', {
      name: /Perfect Essence of Enhancement/,
    }),
  ).toBeInTheDocument()
  expect(
    within(history).getByRole('img', {
      name: /Omen of Sinistral Crystallisation/,
    }),
  ).toBeInTheDocument()
  fireEvent.click(previous)
  expect(card()).toHaveTextContent('+17 to maximum Life')
  expect(card()).not.toHaveTextContent('Cold Resistance')
  fireEvent.click(previous)
  expect(previous).toBeDisabled()
  expect(card()).not.toHaveTextContent('maximum Life')
  fireEvent.click(next)
  expect(card()).toHaveTextContent('+17 to maximum Life')
  expect(
    within(history).getByRole('link', { name: 'Session overview' }),
  ).toHaveAttribute(
    'href',
    expect.stringMatching(
      new RegExp(
        '^/support/overview\\?request=' +
          encodeURIComponent(request.clientRequestId) +
          '&route=0&routeKey=[^&]+$',
      ),
    ),
  )
  expect(second).toHaveAccessibleName(
    /maximum Life → .*Cold Resistance → .*maximum Life.*0\.01 Divine Orb · 0% – 100%/,
  )
  fireEvent.click(second)
  expect(screen.getByLabelText('3 Exalted Orb')).toBeVisible()
  expect(card()).toHaveTextContent('+16 to maximum Life')
  expect(card()).toHaveTextContent('+9% to Cold Resistance')
  expect(
    screen.getByRole('button', { name: 'Next crafting step' }),
  ).toBeDisabled()
  const secondHistory = screen.getByRole('region', { name: 'History' })
  expect(
    within(secondHistory).getByRole('link', { name: 'Session overview' }),
  ).toHaveAttribute(
    'href',
    expect.stringMatching(
      new RegExp(
        '^/support/overview\\?request=' +
          encodeURIComponent(request.clientRequestId) +
          '&route=1&routeKey=[^&]+$',
      ),
    ),
  )
  fireEvent.click(
    screen.getByRole('button', { name: 'Previous crafting step' }),
  )
  expect(card()).toHaveTextContent('+9% to Cold Resistance')
  expect(card()).not.toHaveTextContent('maximum Life')
  expect(screen.getByLabelText('2 Exalted Orb')).toBeVisible()
  fireEvent.click(within(secondHistory).getByRole('button', { name: 'Step 1' }))
  expect(card()).toHaveTextContent('+13 to maximum Life')
  expect(card()).not.toHaveTextContent('Cold Resistance')
  expect(second).toHaveAttribute('aria-pressed', 'true')
})

it('shows already-complete and incomplete empty results distinctly', async () => {
  await setLocale('en')
  serve({
    cards: [{ options: [] }],
    states: [],
    routes: [
      { cardIndex: 0, steps: [], order: [], probability: 1, stateIndices: [] },
    ],
    complete: true,
  })
  const first = show()
  expect(
    await screen.findByRole('button', { name: /Goal already reached.*100%/ }),
  ).toBeInTheDocument()
  expect(
    screen.getByRole('button', { name: 'Previous crafting step' }),
  ).toBeDisabled()
  expect(
    screen.getByRole('button', { name: 'Next crafting step' }),
  ).toBeDisabled()
  first.unmount()
  serve({
    cards: [],
    routes: [],
    states: [],
    complete: true,
    coverageComplete: false,
  })
  show()
  expect(await screen.findByText('Not fully calculated')).toBeInTheDocument()
  expect(
    screen.queryByText('No matching crafting route found.'),
  ).not.toBeInTheDocument()
})

it.each([
  { complete: true, limited: true, showNotice: true },
  { complete: true, limited: false, showNotice: false },
  { complete: true, limited: undefined, showNotice: false },
  { complete: false, limited: true, showNotice: false },
  { complete: true, limited: undefined, partial: true, showNotice: true },
  { complete: true, limited: true, partial: true, showNotice: true },
])(
  'reports omitted sub-session examples once (coverage $complete, limited $limited, partial $partial)',
  async ({ complete, limited, partial, showNotice }) => {
    await setLocale('en')
    serve({
      complete: true,
      coverageComplete: complete,
      cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
      states: [observed(15, null)],
      routes: [
        {
          cardIndex: 0,
          order: [1],
          stateIndices: [0],
          steps: [{ action: 'EXALTED', omens: [], acquired: [1], lost: [] }],
          probability: 0.5,
          lucky: true,
        },
      ],
      ...(partial
        ? {
            branchPoints: [
              { routeIndex: 0, stepIndex: 0, partial, outcomes: [] },
            ],
          }
        : {}),
      ...(limited === undefined
        ? {}
        : {
            diagnostics: {
              stage: 'ROUTES_FOUND',
              outcomeBudget: 100000,
              search: null,
              branchExamples: {
                budget: 2,
                used: 2,
                inputsEvaluated: 1,
                outcomesEnumerated: 2,
                budgetLimited: limited,
              },
            },
          }),
    })
    show()
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    const notice =
      'Some sub-session examples were omitted because the calculation limit was reached.'
    const partialNotice = /Partial calculation/
    expect(within(list).queryAllByRole('listitem')).toHaveLength(0)
    expect(screen.queryAllByText(notice)).toHaveLength(showNotice ? 1 : 0)
    expect(screen.queryAllByText(partialNotice)).toHaveLength(complete ? 0 : 1)
    fireEvent.click(screen.getByRole('switch', { name: 'Chance routes' }))
    expect(within(list).getAllByRole('listitem')).toHaveLength(1)
    expect(screen.queryAllByText(notice)).toHaveLength(showNotice ? 1 : 0)
    expect(screen.queryAllByText(partialNotice)).toHaveLength(complete ? 0 : 1)
  },
)

it('keeps a zero success chance distinct from an unknown chance', async () => {
  await setLocale('en')
  const route = {
    cardIndex: 0,
    order: [1],
    stateIndices: [0],
    steps: [{ action: 'EXALTED', omens: [], acquired: [1], lost: [] }],
  }
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    routes: [
      { ...route, probability: 0 },
      { ...route, probability: null },
    ],
    states: [observed(15, null)],
    complete: false,
  })
  show()
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  expect(
    within(list).getByRole('button', {
      name: /0\.00 Divine Orb · Less than 1%$/,
    }),
  ).toBeInTheDocument()
  expect(
    within(list).getByRole('button', { name: /0\.00 Divine Orb · 0% – 100%/ }),
  ).toBeInTheDocument()
})

it('uses certified bounds independently for the full recipe and the currently selected step', async () => {
  await setLocale('en')
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(17, null)],
    routes: [
      {
        cardIndex: 0,
        order: [1],
        stateIndices: [0],
        probability: null,
        probabilityBounds: { lower: 0.25, upper: 1 },
        steps: [
          {
            action: 'EXALTED',
            omens: [],
            acquired: [1],
            lost: [],
            chance: {
              probability: null,
              probabilityBounds: { lower: 0, upper: 0.0734567 },
            },
          },
        ],
      },
    ],
    complete: false,
  })
  show()
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  expect(
    within(list).getByRole('button', { pressed: true }),
  ).toHaveAccessibleName(/0\.00 Divine Orb · ≥ 25%/)
  expect(screen.getByText('Route success chance · ≥ 25%')).toBeVisible()
  expect(screen.getByText('Step chance ≤ 7.346%')).toBeVisible()
  fireEvent.click(
    screen.getByRole('button', { name: 'Previous crafting step' }),
  )
  expect(screen.getByText('Route success chance · ≥ 25%')).toBeVisible()
  expect(screen.queryByText(/^Step chance/)).toBeNull()
})

it.each([
  ['CHAOS', ['Omen_of_Whittling']],
  ['GREATER_CHAOS', ['Omen_of_Sinistral_Erasure', 'Omen_of_Whittling']],
  ['PERFECT_CHAOS', ['Omen_of_Whittling', 'Omen_of_Dextral_Erasure']],
] as const)(
  'separates the selected %s omen outcomes from the full recipe chance',
  async (action, omens) => {
    await setLocale('en')
    serve({
      cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
      states: [observed(17, null)],
      routes: [
        {
          cardIndex: 0,
          order: [1],
          stateIndices: [0],
          probability: 0.12,
          steps: [
            {
              action,
              omens: [...omens],
              acquired: [1],
              lost: [],
              chance: { probability: 0.2 },
              omenOutcomes: {
                success: { probability: 0.2 },
                recoverable: {
                  probability: null,
                  probabilityBounds: { lower: 0.5, upper: 0.6 },
                },
                failure: {
                  probability: null,
                  probabilityBounds: { lower: 0.2, upper: 0.3 },
                },
              },
            },
          ],
        },
      ],
      complete: false,
    })
    show()
    expect(await screen.findByText('Route success chance · 12%')).toBeVisible()
    const group = screen.getByRole('group', { name: 'Step chance' })
    expect(within(group).getByText('Success 20%')).toBeVisible()
    expect(within(group).getByText('Recoverable 50% – 60%')).toBeVisible()
    expect(within(group).getByText('Failure 20% – 30%')).toBeVisible()
    expect(screen.queryByText('Step chance 20%')).toBeNull()
    fireEvent.click(
      screen.getByRole('button', { name: 'Previous crafting step' }),
    )
    expect(screen.queryByRole('group', { name: 'Step chance' })).toBeNull()
  },
)

it.each([
  { split: false, probability: 0.5, percent: '50%' },
  { split: true, probability: 1, percent: '100%' },
])(
  'prices a single bone and qualifies the eligible reveal assumption (separate reveal: $split)',
  async ({ split, probability, percent }) => {
    await setLocale('en')
    const slot = { id: 'd', side: 'PREFIX' as const, modifierId: null }
    const hidden = { ...observed(null, null), desecrated: [slot] }
    const revealed = {
      ...observed(17, null),
      desecrated: [{ ...slot, modifierId: 'life' }],
    }
    const target = {
      acquired: [1],
      lost: [],
      omens: [],
      chance: { probability },
    }
    const bone = 'Preserved_Collarbone'
    serve({
      cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
      states: [hidden, revealed],
      routes: [
        {
          cardIndex: 0,
          order: [1],
          probability: 0.5,
          stateIndices: split ? [0, 1] : [1],
          steps: split
            ? [
                {
                  action: bone,
                  omens: [],
                  acquired: [],
                  lost: [],
                  chance: { probability: 0.5 },
                },
                { ...target, action: 'REVEAL' },
              ]
            : [{ ...target, action: bone }],
        },
      ],
      complete: true,
    })
    show()
    const assumption = 'assumes an eligible desecration target is revealed'
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    expect(
      within(list).getByRole('button', { pressed: true }),
    ).toHaveTextContent('0.02 · 50%')
    expect(screen.getByText(assumption)).toBeInTheDocument()
    expect(screen.getByText(`Route success chance · 50%`)).toBeVisible()
    expect(screen.getByText(`Step chance ${percent}`)).toBeVisible()
    const history = screen.getByRole('region', { name: 'History' })
    expect(
      within(history).getAllByRole('img', { name: /Preserved Collarbone/ }),
    ).toHaveLength(1)
    expect(
      within(history).queryByRole('img', { name: /Omen of Light/ }),
    ).toBeNull()
    expect(history).not.toHaveTextContent('1000')
    if (split) {
      fireEvent.click(
        screen.getByRole('button', { name: 'Previous crafting step' }),
      )
      expect(screen.getByText('Step chance 50%')).toBeVisible()
      expect(
        screen.getByRole('img', { name: 'Unrevealed desecrated modifier' }),
      ).toBeVisible()
      expect(screen.queryByText(/^Added /)).toBeNull()
      expect(
        within(
          screen.getByRole('group', {
            name: 'Crafting cost through this step',
          }),
        ).getByLabelText('8 Exalted Orb'),
      ).toBeVisible()
    }
  },
)

it('retains the reported probability when an example state is unavailable', async () => {
  await setLocale('en')
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [],
    routes: [
      {
        cardIndex: 0,
        order: [1],
        probability: 0.5,
        stateIndices: [0],
        steps: [{ action: 'EXALTED', omens: [], acquired: [1], lost: [] }],
      },
    ],
    complete: true,
  })
  show()
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  expect(
    within(list).getByRole('button', { name: /0\.00 Divine Orb · 50%/ }),
  ).toBeVisible()
  expect(
    screen.queryByRole('article', { name: 'Item card' }),
  ).not.toBeInTheDocument()
  expect(screen.getByRole('status')).toHaveTextContent('Not fully calculated')
})

it('reevaluates only the selected grades on the original method and keeps the choice in its overview URL', async () => {
  await setLocale('en')
  const step = {
    action: 'EXALTED',
    omens: [],
    acquired: [1],
    lost: [],
    chance: { probability: 0.4 },
  }
  const last = { ...step, acquired: [2] }
  const route = {
    cardIndex: 0,
    order: [1, 2],
    steps: [step, last],
    stateIndices: [0, 1],
    probability: 0.2,
  }
  const base = {
    cards: [
      {
        options: [
          { number: 1, modifierIds: ['life'] },
          { number: 2, modifierIds: ['cold'] },
        ],
      },
    ],
    states: [observed(10, null), observed(10, 5)],
    routes: [route],
    complete: false,
  }
  const upgraded = {
    ...base,
    states: [observed(19, null), observed(19, 11)],
    routes: [
      {
        ...route,
        steps: [
          { ...step, action: 'PERFECT_EXALTED', expectedUses: 2 },
          { ...last },
        ],
        probability: 0.6,
      },
    ],
  }
  const response = (body: AcquisitionResult) =>
    new Response(JSON.stringify(body), {
      headers: { [rulesetHeader]: request.start.provenance.rulesetIdentity },
    })
  let finish: ((result: Response) => void) | undefined
  const post = vi.fn(async (input: RequestInfo | URL) =>
    String(input).endsWith('/grade')
      ? new Promise<Response>((resolve) => {
          finish = resolve
        })
      : response(base),
  )
  vi.stubGlobal('fetch', post)
  window.history.replaceState(null, '', '/?workbench=support')
  try {
    show()
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(1)
    const method = within(list).getByRole('button', { pressed: true })
    expect(method).toHaveAccessibleName(/0\.00 Divine Orb · 20%/)
    const history = screen.getByRole('region', { name: 'History' })
    fireEvent.click(within(history).getByRole('button', { name: 'Step 1' }))
    const trigger = within(history).getByRole('button', {
      name: 'Step 1 · Exalted Orb',
    })
    expect(trigger.parentElement?.closest('button')).toBeNull()
    fireEvent.keyDown(trigger, { key: 'ArrowDown' })
    expect(
      within(history).getByRole('button', { name: 'Exalted Orb' }),
    ).toHaveFocus()
    fireEvent.keyDown(trigger, { key: 'Escape' })
    expect(trigger).toHaveFocus()
    fireEvent.click(trigger)
    const perfect = within(history).getByRole('button', {
      name: 'Perfect Exalted Orb',
    })
    expect(perfect.querySelector('svg')).toBeInTheDocument()
    fireEvent.click(perfect)
    await waitFor(() => expect(post).toHaveBeenCalledTimes(2))
    const [path, init] = (
      post.mock.calls as unknown as [string, RequestInit][]
    )[1]!
    expect(path).toBe('/api/v1/crafting/support/goal-filters/routes/grade')
    expect(JSON.parse(String(init.body))).toEqual({
      item: request.start.item,
      goal: request.goal,
      cardIndex: 0,
      steps: [
        {
          action: 'PERFECT_EXALTED',
          originalAction: 'EXALTED',
          omens: [],
          acquired: [1],
          lost: [],
        },
        { action: 'EXALTED', omens: [], acquired: [2], lost: [] },
      ],
    })
    expect(screen.queryByRole('article', { name: 'Item card' })).toBeNull()
    expect(screen.queryByText(/Route success chance · 20%/)).toBeNull()
    expect(method).toHaveAccessibleName(/20%/)
    expect(new URLSearchParams(location.search).get('route')).toBe('0')
    expect(new URLSearchParams(location.search).has('grades')).toBe(false)
    finish!(response(upgraded))
    const card = await screen.findByRole('article', { name: 'Item card' })
    expect(card).toHaveTextContent('+19 to maximum Life')
    expect(card).not.toHaveTextContent('Cold Resistance')
    expect(
      screen.getByRole('group', { name: 'Crafting cost through this step' }),
    ).toHaveTextContent('Step chance 40%')
    expect(method).toHaveAccessibleName(/20%/)
    expect(screen.getByRole('heading', { name: /60%/ })).toBeVisible()
    fireEvent.click(within(history).getByRole('button', { name: 'Step 2' }))
    expect(card).toHaveTextContent('+11% to Cold Resistance')
    expect(
      within(history).getByRole('link', { name: 'Session overview' }),
    ).toHaveAttribute(
      'href',
      expect.stringMatching(
        new RegExp(
          '^/support/overview\\?request=' +
            encodeURIComponent(request.clientRequestId) +
            '&route=0&routeKey=[^&]+&grades=3.1$',
        ),
      ),
    )
    fireEvent.click(
      within(history).getByRole('button', {
        name: 'Step 1 · Perfect Exalted Orb',
      }),
    )
    fireEvent.click(
      within(history).getByRole('button', { name: 'Exalted Orb' }),
    )
    expect(method).toHaveAccessibleName(/0\.00 Divine Orb · 20%/)
    expect(card).toHaveTextContent('+5% to Cold Resistance')
    expect(new URLSearchParams(location.search).has('grades')).toBe(false)
    expect(post).toHaveBeenCalledTimes(2)
  } finally {
    window.history.replaceState(null, '', '/')
  }
})

it.each([true, false])(
  'keeps an unavailable grade editable when the evaluation is complete=%s',
  async (complete) => {
    await setLocale('en')
    const step = { action: 'EXALTED', omens: [], acquired: [1], lost: [] }
    const base = {
      cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
      states: [observed(15, null)],
      routes: [
        {
          cardIndex: 0,
          order: [1],
          steps: [step],
          stateIndices: [0],
          probability: 0.5,
        },
      ],
      complete: true,
    }
    vi.stubGlobal(
      'fetch',
      vi.fn(
        async (input: RequestInfo | URL) =>
          new Response(
            JSON.stringify(
              String(input).endsWith('/grade')
                ? { ...base, routes: [], states: [], complete }
                : base,
            ),
            {
              headers: {
                [rulesetHeader]: request.start.provenance.rulesetIdentity,
              },
            },
          ),
      ),
    )
    show()
    const history = await screen.findByRole('region', { name: 'History' })
    fireEvent.click(
      within(history).getByRole('button', { name: 'Step 1 · Exalted Orb' }),
    )
    fireEvent.click(
      within(history).getByRole('button', { name: 'Greater Exalted Orb' }),
    )
    const banner = await screen.findByRole('status')
    await waitFor(() =>
      expect(banner).toHaveTextContent(
        complete ? 'No matching crafting route found.' : 'Not fully calculated',
      ),
    )
    expect(screen.queryByRole('article', { name: 'Item card' })).toBeNull()
    fireEvent.click(
      within(history).getByRole('button', {
        name: 'Step 1 · Greater Exalted Orb',
      }),
    )
    fireEvent.click(
      within(history).getByRole('button', { name: 'Exalted Orb' }),
    )
    expect(
      screen.getByRole('article', { name: 'Item card' }),
    ).toHaveTextContent('+15 to maximum Life')
  },
)
it('can downgrade a scarce target’s default Perfect Exalted step, retain repeated Chaos, and restore the original', async () => {
  await setLocale('en')
  const exalt = {
    action: 'PERFECT_EXALTED',
    omens: [],
    acquired: [1],
    lost: [],
  }
  const chaos = {
    action: 'CHAOS',
    omens: ['Omen_of_Whittling'],
    acquired: [2],
    lost: [],
    maxUses: 1000,
    expectedUses: 2,
  }
  const route = {
    cardIndex: 0,
    order: [1, 2],
    steps: [exalt, chaos],
    stateIndices: [0, 1],
    probability: 0.7,
  }
  const base = {
    cards: [
      {
        options: [
          { number: 1, modifierIds: ['life'] },
          { number: 2, modifierIds: ['cold'] },
        ],
      },
    ],
    states: [observed(19, null), observed(19, 11)],
    routes: [route],
    complete: true,
  }
  const lower = {
    ...base,
    routes: [
      {
        ...route,
        steps: [
          { ...exalt, action: 'EXALTED' },
          { ...chaos, expectedUses: 3 },
        ],
        probability: 0.4,
      },
    ],
  }
  const post = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
    if (String(url).endsWith('/grade')) {
      const submitted = JSON.parse(String(init?.body))
      expect(submitted.steps).toEqual([
        { ...exalt, action: 'EXALTED', originalAction: 'PERFECT_EXALTED' },
        {
          action: 'CHAOS',
          omens: ['Omen_of_Whittling'],
          acquired: [2],
          lost: [],
          maxUses: 1000,
        },
      ])
    }
    return new Response(
      JSON.stringify(String(url).endsWith('/grade') ? lower : base),
      {
        headers: { [rulesetHeader]: request.start.provenance.rulesetIdentity },
      },
    )
  })
  vi.stubGlobal('fetch', post)
  window.history.replaceState(null, '', '/?workbench=support')
  try {
    show()
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    const selected = within(list).getByRole('button', { pressed: true })
    expect(selected).toHaveAccessibleName(/0\.03 Divine Orb · 70%/)
    const history = screen.getByRole('region', { name: 'History' })
    const clickGrade = (from: string, to: string) => {
      fireEvent.click(
        within(history).getByRole('button', { name: 'Step 1 · ' + from }),
      )
      fireEvent.click(within(history).getByRole('button', { name: to }))
    }
    clickGrade('Perfect Exalted Orb', 'Exalted Orb')
    expect(await screen.findByRole('heading', { name: /40%/ })).toBeVisible()
    expect(new URLSearchParams(location.search).has('grades')).toBe(false)
    expect(
      within(history)
        .getByRole('link', { name: 'Session overview' })
        .getAttribute('href'),
    ).toMatch(/&grades=1\.1$/)
    expect(
      screen.getByRole('group', { name: 'Crafting cost through this step' }),
    ).toHaveTextContent('16')
    clickGrade('Exalted Orb', 'Perfect Exalted Orb')
    expect(selected).toHaveAccessibleName(/0\.03 Divine Orb · 70%/)
    expect(new URLSearchParams(location.search).has('grades')).toBe(false)
    clickGrade('Perfect Exalted Orb', 'Exalted Orb')
    expect(selected).toHaveAccessibleName(/70%/)
    expect(
      post.mock.calls.filter(([url]) => String(url).endsWith('/grade')),
    ).toHaveLength(1)
  } finally {
    window.history.replaceState(null, '', '/')
  }
})

it('caches grade II separately for the ordinary and scarce methods that acquire the same option number', async () => {
  const step = { action: 'EXALTED', omens: [], acquired: [1], lost: [] }
  const route = {
    cardIndex: 0,
    order: [1],
    steps: [step],
    stateIndices: [0],
    probability: 0.5,
  }
  const base: AcquisitionResult = {
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(15, null)],
    complete: true,
    routes: [
      route,
      { ...route, steps: [{ ...step, action: 'PERFECT_EXALTED' }] },
    ],
  }
  const originalActions: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (_url: RequestInfo | URL, init?: RequestInit) => {
      const [selected] = JSON.parse(String(init?.body)).steps
      originalActions.push(selected.originalAction)
      const replay = {
        ...route,
        steps: [{ ...step, action: 'GREATER_EXALTED' }],
        probability: selected.originalAction === 'PERFECT_EXALTED' ? 0.03 : 0.4,
      }
      return new Response(JSON.stringify({ ...base, routes: [replay] }), {
        headers: { [rulesetHeader]: request.start.provenance.rulesetIdentity },
      })
    }),
  )
  const client = new QueryClient()
  const ordinary = fixedRouteQuery(request, base, 0, [2])
  const scarce = fixedRouteQuery(request, base, 1, [2])
  expect((await client.fetchQuery(ordinary)).routes[0]!.probability).toBe(0.4)
  expect((await client.fetchQuery(scarce)).routes[0]!.probability).toBe(0.03)
  expect((await client.fetchQuery(ordinary)).routes[0]!.probability).toBe(0.4)
  expect(originalActions).toEqual(['EXALTED', 'PERFECT_EXALTED'])
})

it('retains the method and permits retry when the replay reports a different later action', async () => {
  await setLocale('en')
  const step = { action: 'EXALTED', omens: [], acquired: [1], lost: [] }
  const tail = { ...step, acquired: [2] }
  const route = {
    cardIndex: 0,
    order: [1, 2],
    steps: [step, tail],
    stateIndices: [0, 1],
    probability: 0.5,
  }
  const base = {
    cards: [{ options: [] }],
    states: [observed(15, null), observed(15, 7)],
    routes: [route],
    complete: true,
  }
  let attempts = 0
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: RequestInfo | URL) => {
      const replay = String(input).endsWith('/grade')
      if (replay) attempts++
      const value = replay
        ? {
            ...base,
            routes: [
              {
                ...route,
                steps: [
                  { ...step, action: 'GREATER_EXALTED' },
                  { ...tail, action: attempts === 1 ? 'CHAOS' : 'EXALTED' },
                ],
              },
            ],
          }
        : base
      return new Response(JSON.stringify(value), {
        headers: { [rulesetHeader]: request.start.provenance.rulesetIdentity },
      })
    }),
  )
  show()
  const history = await screen.findByRole('region', { name: 'History' })
  fireEvent.click(
    within(history).getByRole('button', { name: 'Step 1 · Exalted Orb' }),
  )
  fireEvent.click(
    within(history).getByRole('button', { name: 'Greater Exalted Orb' }),
  )
  const error = await screen.findByRole('alert')
  expect(screen.queryByRole('article', { name: 'Item card' })).toBeNull()
  fireEvent.click(within(error).getByRole('button', { name: 'Retry' }))
  expect(
    await screen.findByRole('article', { name: 'Item card' }),
  ).toHaveTextContent('+7% to Cold Resistance')
  expect(attempts).toBe(2)
})

it('labels both socket replacement choices with the localized material and one-based socket number', async () => {
  await setLocale('ko')
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(null, null), observed(15, null)],
    routes: [0, 1].map((socketIndex) => ({
      stateIndices: [0, 1],
      cardIndex: 0,
      order: [1],
      probability: null,
      steps: [
        {
          action: 'Astrids_Creativity',
          socketIndex,
          omens: [],
          acquired: [],
          lost: [],
        },
        { action: 'EXALTED', omens: [], acquired: [1], lost: [] },
      ],
    })),
    complete: true,
  })
  show()
  const routes = await screen.findByRole('list', { name: '제작 방법' })
  const [first, second] = within(routes).getAllByRole('button')
  expect(first).toHaveTextContent('아스트리드의 창의성 (소켓 1)')
  expect(second).toHaveTextContent('아스트리드의 창의성 (소켓 2)')
  fireEvent.click(second!)
  expect(screen.queryByText('옵션 획득 순서')).toBeNull()
  expect(document.querySelector('.wb-history-preview')).toBeVisible()
})

it.each([200, 422])(
  'recovers a ruleset mismatch without resending the obsolete request (%i)',
  async (status) => {
    await setLocale('en')
    const fetch = vi.fn(
      async () =>
        new Response(JSON.stringify({ code: 'RULESET_IDENTITY_MISMATCH' }), {
          status,
          headers: { [rulesetHeader]: 'new-rules' },
        }),
    )
    vi.stubGlobal('fetch', fetch)
    const recover = vi.fn()
    show(request, recover)
    fireEvent.click(
      await screen.findByRole('button', { name: 'Refresh catalog' }),
    )
    expect(recover).toHaveBeenCalledOnce()
    expect(fetch).toHaveBeenCalledTimes(1)
  },
)

it.each([undefined, 'Flesh_Catalyst'])(
  'retries a temporary server failure with the same request (catalyst: %s)',
  async (catalyst) => {
    await setLocale('en')
    const fetch = vi
      .fn<typeof globalThis.fetch>()
      .mockImplementation(
        async () => new Response('Unavailable', { status: 503 }),
      )
    vi.stubGlobal('fetch', fetch)
    const recover = vi.fn()
    const retryRequest = structuredClone(request)
    if (catalyst) {
      retryRequest.goal.general.quality = 40
      retryRequest.qualityCatalyst = catalyst
    }
    show(retryRequest, recover)
    fireEvent.click(await screen.findByRole('button', { name: 'Retry' }))
    await waitFor(() => expect(fetch).toHaveBeenCalledTimes(2))
    for (const [url, init] of fetch.mock.calls) {
      expect(url).toBe('/api/v1/crafting/support/goal-filters/routes')
      expect(init?.method).toBe('POST')
      expect(new Headers(init?.headers).get(rulesetHeader)).toBe(
        retryRequest.start.provenance.rulesetIdentity,
      )
      expect(JSON.parse(String(init?.body))).toEqual({
        item: retryRequest.start.item,
        goal: retryRequest.goal,
        ...(catalyst ? { qualityCatalyst: catalyst } : {}),
      })
    }
    expect(recover).not.toHaveBeenCalled()
  },
)

it('rejects a response from another ruleset', async () => {
  vi.stubGlobal(
    'fetch',
    vi.fn(
      async () => new Response('{}', { headers: { [rulesetHeader]: 'other' } }),
    ),
  )
  await expect(
    loadAcquisitionRoutes(request, new AbortController().signal),
  ).rejects.toThrow()
})

it('keeps the default tenth-group cutoff and ties without user thresholds', async () => {
  await setLocale('en')
  const step = { action: 'EXALTED', acquired: [1], lost: [], omens: [] }
  const ordinary = {
    cardIndex: 0,
    order: [1],
    stateIndices: [0],
    steps: [step],
  }
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(17, null)],
    complete: true,
    routes: [
      { ...ordinary, probability: 1, lucky: true },
      ...Array.from({ length: 9 }, (_, i) => ({
        ...ordinary,
        probability: (90 - i) / 100,
        ...(i === 1
          ? {
              stateIndices: [0, 0],
              steps: [step, { ...step, action: 'DIVINE' }],
            }
          : {}),
      })),
      { ...ordinary, probability: 0.4 },
      {
        ...ordinary,
        probability: null,
        probabilityBounds: { lower: 0.4, upper: 0.99 },
      },
      { ...ordinary, probability: 0.1 },
    ],
  })
  show()
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  const lucky = screen.getByRole('switch', { name: 'Chance routes' })
  expect(lucky).not.toBeChecked()
  expect(
    screen.queryByRole('spinbutton', { name: 'Minimum success chance (%)' }),
  ).toBeNull()
  expect(
    screen.queryByRole('spinbutton', { name: 'Maximum cost (ex)' }),
  ).toBeNull()
  expect(within(list).getAllByRole('listitem')).toHaveLength(11)
  expect(within(list).queryByRole('button', { name: /100%$/ })).toBeNull()
  fireEvent.click(lucky)
  expect(within(list).getAllByRole('listitem')).toHaveLength(10)
  expect(within(list).getByRole('button', { name: /100%$/ })).toBeVisible()
})

it('hides an opened lucky route without retaining its cutoff or reopening it on reload', async () => {
  await setLocale('en')
  const ordinary = {
    cardIndex: 0,
    order: [1],
    stateIndices: [0],
    steps: [{ action: 'EXALTED', acquired: [1], lost: [], omens: [] }],
  }
  const result = {
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(17, null)],
    complete: true,
    routes: [
      { ...ordinary, probability: 0.01, lucky: true },
      ...Array.from({ length: 11 }, (_, i) => ({
        ...ordinary,
        probability: (95 - i) / 100,
      })),
    ],
  }
  serve(result)
  const params = new URLSearchParams({
    request: request.clientRequestId,
    route: '0',
    routeKey: (await routeKeys(result))[0]!,
  })
  window.history.replaceState(null, '', '/?workbench=support&' + params)
  try {
    const first = show()
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    const toggle = screen.getByRole('switch', { name: 'Chance routes' })
    expect(toggle).toBeChecked()
    expect(
      within(list).getByRole('button', { pressed: true }),
    ).toHaveAccessibleName(/1%$/)
    fireEvent.click(toggle)
    expect(within(list).getAllByRole('listitem')).toHaveLength(10)
    expect(
      within(list).getByRole('button', { pressed: true }),
    ).toHaveAccessibleName(/95%$/)
    fireEvent.click(toggle)
    expect(within(list).getAllByRole('listitem')).toHaveLength(10)
    fireEvent.click(toggle)
    first.unmount()
    show()
    const reopened = await screen.findByRole('list', {
      name: 'Crafting methods',
    })
    expect(
      screen.getByRole('switch', { name: 'Chance routes' }),
    ).not.toBeChecked()
    expect(
      within(reopened).getByRole('button', { pressed: true }),
    ).toHaveAccessibleName(/95%$/)
  } finally {
    window.history.replaceState(null, '', '/')
  }
})

it('links the highest chance regular route when chance routes are switched off', async () => {
  const { result, input } = fractureExample()
  for (const route of result.routes) {
    delete route.fractureStrategy
    route.steps = [route.steps[1]!]
    route.stateIndices = [route.stateIndices[1]!]
  }
  const lucky = result.routes[0]!
  lucky.lucky = true
  lucky.probability = 0.9
  result.routes = [lucky, result.routes[3]!, result.routes[1]!]
  serve(result)
  const keys = await routeKeys(result)
  const params = new URLSearchParams({
    workbench: 'support',
    request: input.clientRequestId,
    route: '0',
    routeKey: keys[0]!,
  })
  window.history.replaceState(null, '', '/?' + params)
  try {
    const first = show(input)
    const toggle = await screen.findByRole('switch', { name: 'Chance routes' })
    fireEvent.click(toggle)
    expect(screen.getByRole('heading', { name: /25%/ })).toBeVisible()
    expect(new URLSearchParams(location.search).get('routeKey')).toBe(keys[1])
    first.unmount()
    show(input)
    expect(await screen.findByRole('heading', { name: /25%/ })).toBeVisible()
  } finally {
    window.history.replaceState(null, '', '/')
  }
})

it('clears an ambiguous fallback link when the chance toggle hides a previously selected route', async () => {
  const { result, input } = fractureExample()
  for (const route of result.routes) {
    delete route.fractureStrategy
    route.steps = [route.steps[1]!]
    route.stateIndices = [route.stateIndices[1]!]
  }
  result.routes = [
    result.routes[3]!,
    result.routes[1]!,
    structuredClone(result.routes[1]!),
  ]
  result.routes[0]!.lucky = true
  serve(result)
  const keys = await routeKeys(result)
  expect(keys[1]).toBe(keys[2])
  window.history.replaceState(
    null,
    '',
    '/?' +
      new URLSearchParams({
        workbench: 'support',
        request: input.clientRequestId,
        route: '0',
        routeKey: keys[0]!,
      }),
  )
  try {
    const first = show(input)
    fireEvent.click(
      await screen.findByRole('switch', { name: 'Chance routes' }),
    )
    expect(screen.getByRole('heading', { name: /15%/ })).toBeVisible()
    expect(new URLSearchParams(location.search).has('routeKey')).toBe(false)
    expect(
      screen.queryAllByRole('link', { name: /Session overview/ }),
    ).toHaveLength(0)
    first.unmount()
    show(input)
    expect(
      await screen.findByRole('list', { name: 'Crafting methods' }),
    ).toBeVisible()
    expect(screen.queryByText('Not available')).toBeNull()
  } finally {
    window.history.replaceState(null, '', '/')
  }
})

it('shows only the expected Divine Orb count for the final adjustment', async () => {
  await setLocale('ko')
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(12, null), observed(15, null)],
    complete: true,
    routes: [
      {
        cardIndex: 0,
        order: [1],
        stateIndices: [0, 1],
        probability: 1,
        steps: [
          { action: 'REGAL', omens: [], acquired: [1], lost: [] },
          {
            action: 'DIVINE',
            omens: [],
            acquired: [],
            lost: [],
            maxUses: 1000,
            expectedUses: 4,
            chance: { probability: 0.25 },
          },
        ],
      },
    ],
  })
  show()
  const expected = await screen.findByText('기대 4개')
  expect(expected.closest('li')).not.toHaveTextContent('×1–1000')
})

it('shows the rounded icon multiplier and full cost for unlimited Chaos, and locks the verified 100% dummy independently of the route chance', async () => {
  await setLocale('en')
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(null, 8), observed(17, null)],
    complete: true,
    routes: [
      {
        cardIndex: 0,
        order: [1],
        stateIndices: [0, 1],
        probability: 1,
        steps: [
          {
            action: 'EXALTED',
            dummy: true,
            omens: [],
            acquired: [],
            lost: [],
            chance: { probability: 1 },
          },
          {
            action: 'CHAOS',
            omens: [],
            acquired: [1],
            lost: [],
            repeatUntilHit: true,
            expectedUses: 382.74,
            chance: { probability: 1 },
          },
        ],
      },
    ],
  })
  show()
  const history = await screen.findByRole('region', { name: 'History' })
  const chaos = within(history).getByRole('button', { name: 'Step 2' })
  expect(chaos).toHaveTextContent('×383')
  expect(chaos).toHaveAccessibleDescription('Expected 383')
  expect(history).not.toHaveTextContent('1–1000')
  const list = screen.getByRole('list', { name: 'Crafting methods' })
  expect(
    within(list).getByRole('button', { pressed: true }),
  ).toHaveAccessibleName(/1\.53 Divine Orb · 100%$/)
  const stepChance = screen.getByText('Step chance 100%')
  const costGroup = stepChance.closest('[role="group"]')!
  expect(costGroup).not.toHaveTextContent('Route success chance')
  fireEvent.click(within(history).getByRole('button', { name: 'Step 1' }))
  expect(costGroup).toHaveTextContent('Step chance 100%')
  expect(
    within(history).queryByRole('button', { name: 'Step 1 · Exalted Orb' }),
  ).toBeNull()
  expect(
    within(history).getByRole('button', { name: 'Step 2 · Chaos Orb' }),
  ).toBeVisible()
  expect(screen.getByText('Route success chance · 100%')).toBeVisible()
})

it('keeps the lucky hit grade editable on a route that also contains a locked dummy of the same currency', async () => {
  await setLocale('en')
  const exalt = { action: 'EXALTED', omens: [], acquired: [], lost: [] }
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(null, 7), observed(12, 7)],
    complete: true,
    routes: [
      {
        cardIndex: 0,
        order: [1],
        stateIndices: [0, 1],
        probability: 0.07,
        lucky: true,
        steps: [
          { ...exalt, dummy: true, chance: { probability: 1 } },
          { ...exalt, acquired: [1], chance: { probability: 0.07 } },
        ],
      },
    ],
  })
  show()
  const showLucky = await screen.findByRole('switch', {
    name: 'Chance routes',
  })
  expect(showLucky).not.toBeChecked()
  expect(screen.getByRole('status')).toHaveTextContent(
    'No routes match these filters.',
  )
  expect(screen.queryByRole('region', { name: 'History' })).toBeNull()
  fireEvent.click(showLucky)
  const history = await screen.findByRole('region', { name: 'History' })
  expect(
    within(history).queryByRole('button', { name: 'Step 1 · Exalted Orb' }),
  ).toBeNull()
  fireEvent.click(
    within(history).getByRole('button', { name: 'Step 2 · Exalted Orb' }),
  )
  expect(
    within(history).getByRole('button', { name: 'Perfect Exalted Orb' }),
  ).toBeVisible()
  expect(screen.getByText('Step chance 7%')).toBeVisible()
  fireEvent.click(within(history).getByRole('button', { name: 'Step 1' }))
  expect(screen.getByText('One replaceable modifier')).toBeVisible()
  expect(screen.getByText('Step chance 100%')).toBeVisible()
  expect(screen.getByText('Route success chance · 7%')).toBeVisible()
})

it.each([true, false])(
  'displays the exact catalyst quantity and charge or untyped work (specified: %s)',
  async (specified) => {
    await setLocale('en')
    const action = specified ? 'CATALYST_FLESH' : 'QUALITY_40'
    const end = observed(15, null)
    if (specified) end.catalystQuality = { type: 'FLESH', amount: 40 }
    serve({
      cards: [{ options: [] }],
      states: [end],
      complete: true,
      routes: [
        {
          cardIndex: 0,
          order: [],
          stateIndices: [0],
          probability: 1,
          steps: [
            {
              action,
              omens: [],
              acquired: [],
              lost: [],
              expectedUses: specified ? 40 : null,
            },
          ],
        },
      ],
    })
    show()
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    const history = screen.getByRole('region', { name: 'History' })
    if (specified) {
      expect(
        within(list).getByRole('button', { pressed: true }),
      ).toHaveAccessibleName(/0\.16 Divine Orb/)
      expect(within(history).getByText('×40')).toBeVisible()
      expect(screen.getByText('Quality (Flesh): +40%')).toBeVisible()
    } else {
      expect(within(history).getByText('Work to 40 quality')).toBeVisible()
      expect(within(history).queryByText('×40')).toBeNull()
      expect(screen.getByText(/40 quality work completed/)).toBeVisible()
    }
  },
)

it('groups equal goal orders at their original chance and opens each original session', async () => {
  await setLocale('en')
  const cold = definitions.cold!
  const life = definitions.life!
  const states = [observed(17, null), observed(null, 6), observed(17, 6)]
  const step = (n: number) => ({
    action: 'EXALTED',
    acquired: [n],
    lost: [],
    omens: [],
    chance: { probability: 0.5 },
  })
  const routes = [
    [1, 2],
    [2, 1],
  ].map((order, i) => ({
    cardIndex: 0,
    order,
    steps: order.map(step),
    stateIndices: [i, 2],
    probability: 0.25,
  }))
  const result = {
    cards: [
      {
        options: [
          { number: 1, modifierIds: [life.id] },
          { number: 2, modifierIds: [cold.id] },
        ],
      },
    ],
    states,
    complete: true,
    routes,
  }
  // Two same-side affixes can trade places. Different sides must stay distinct.
  const key = (r: AcquisitionRoute, defs = definitions) =>
    acquisitionGroupKey(result, r, request.start.item, defs)
  expect(key(routes[0]!)).not.toEqual(key(routes[1]!))
  const sameSide = {
    ...definitions,
    cold: { ...cold, affixType: 'PREFIX' as const },
  }
  expect(key(routes[0]!, sameSide)).toEqual(key(routes[1]!, sameSide))
  expect(key({ ...routes[0]!, probability: 0.250001 }, sameSide)).not.toEqual(
    key(routes[1]!, sameSide),
  )
  serve(result)
  window.history.replaceState(null, '', '/?workbench=support')
  const client = new QueryClient()
  render(
    <QueryClientProvider client={client}>
      <AcquisitionRouteResults
        request={request}
        definitions={sameSide}
        baseName="Test"
        active
      />
    </QueryClientProvider>,
  )
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  expect(within(list).getAllByRole('listitem')).toHaveLength(1)
  const versions = within(list).getByRole('group', { name: 'Version' })
  fireEvent.click(within(versions).getByRole('button', { name: 'Version II' }))
  expect(
    within(versions).getByRole('button', { name: 'Version II', pressed: true }),
  ).toBeVisible()
  expect(new URLSearchParams(location.search).get('route')).toBe('1')
  expect(
    within(list).getByRole('button', {
      pressed: true,
      name: /Cold Resistance/,
    }),
  ).toHaveAccessibleName(/Cold Resistance → .*maximum Life.*25%$/)
  expect(within(list).getByRole('link').getAttribute('href')).toContain(
    'route=1',
  )
  window.history.replaceState(null, '', '/')
})

it('commutes a verified empty-slot reservation only when the Exalt keeps the same available sides', () => {
  const start = { ...observed(null, null), desecrated: [] }
  const slot = { id: 'hidden', side: 'PREFIX' as const, modifierId: null }
  const bone = {
    action: 'Preserved_Collarbone',
    acquired: [],
    lost: [],
    omens: ['Omen_of_Sinistral_Necromancy'],
    chance: { probability: 1 },
  }
  const exalt = {
    action: 'PERFECT_EXALTED',
    acquired: [1],
    lost: [],
    omens: [],
    chance: { probability: 0.2 },
  }
  const hit = { ...observed(17, null), desecrated: [] }
  const states = [
    hit,
    { ...start, desecrated: [slot] },
    { ...hit, desecrated: [slot] },
  ]
  const routes = [
    [exalt, bone],
    [bone, exalt],
  ].map((steps, i) => ({
    cardIndex: 0,
    order: [1],
    steps: steps.map((step, index) => ({
      ...step,
      reachChance: { probability: index === 0 ? step.chance.probability : 0.2 },
    })),
    probability: 0.2,
    stateIndices: [i, 2],
  }))
  const result = {
    routes,
    states,
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    complete: true,
  }
  const keys = (commute: boolean) =>
    routes.map((r) =>
      acquisitionGroupKey(result, r, start, definitions, commute),
    )
  expect(new Set(keys(false)).size).toBe(2)
  expect(new Set(keys(true)).size).toBe(1)
  const filler = { modifierId: 'other', values: { life: 10 } }
  states[1] = { ...states[1]!, explicits: [filler] }
  expect(new Set(keys(true)).size).toBe(2)
})

function fractureExample() {
  const input = structuredClone(request)
  const explicitIds = ['life', 'cold', 'p', 's']
  input.start.item = {
    ...input.start.item,
    rarity: 'RARE',
    explicits: explicitIds.map((id, i) => ({
      modifierId: id,
      values: { [id]: 11 + i },
      fractured: false,
    })),
  }
  const states = input.start.item.explicits.map(({ modifierId }) => ({
    ...input.start.item,
    catalystQuality: null,
    rarity: 'RARE' as const,
    explicits: input.start.item.explicits.map((m) => ({
      ...m,
      fractured: m.modifierId === modifierId,
    })),
  }))
  const result: AcquisitionResult = {
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states,
    complete: true,
    routes: explicitIds.map((id, i) => ({
      cardIndex: 0,
      order: [1],
      stateIndices: [i, i],
      probability: [0.1, 0.15, 0.2, 0.25][i]!,
      fractureStrategy: {
        decisionId: 'decision-1',
        stepIndex: 0,
        successChance: { probability: 0.7 },
        baselineChance: { probability: 0.4 },
        conditionalChance: { probability: [0.4, 0.6, 0.8, 1][i]! },
      },
      steps: [
        {
          action: 'FRACTURING',
          fracturedModifierId: id,
          omens: [],
          acquired: [],
          lost: [],
          chance: { probability: 0.25 },
        },
        {
          action: i < 2 ? 'EXALTED' : 'CHAOS',
          omens: [],
          acquired: [1],
          lost: [],
        },
      ],
    })),
  }
  return { result, input }
}
it('shows one fracture strategy, filters by its weighted cost and overall chance, and opens the chosen actual history', async () => {
  const { result, input } = fractureExample()
  serve(result)
  show(input)
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  expect(within(list).getAllByRole('listitem')).toHaveLength(1)
  expect(
    within(list).getByRole('button', { pressed: true }),
  ).toHaveAccessibleName(/0\.02 Divine Orb · 10% · Fracture/)
  const select = screen.getByRole('combobox', { name: 'Fractured modifier' })
  expect(select).toHaveValue('0')
  expect(within(select).getAllByRole('option')).toHaveLength(4)
  expect(screen.getByText('Without fracturing · 40%')).toBeVisible()
  expect(screen.getByText('Chance of this fracture · 1/4 · 25%')).toBeVisible()
  expect(screen.getByText('Completion after this fracture · 40%')).toBeVisible()
  expect(screen.getByText('Fracture strategy · 12 ex · 70%')).toBeVisible()
  fireEvent.change(select, { target: { value: '3' } })
  expect(
    screen.getByText('Completion after this fracture · 100%'),
  ).toBeVisible()
  expect(
    screen.getByRole('heading', { name: '0.02 Divine Orb · 25% · Fracture' }),
  ).toBeVisible()
  expect(within(list).getByRole('link')).toHaveAttribute(
    'href',
    expect.stringMatching(
      new RegExp(
        '^/support/overview\\?request=' +
          encodeURIComponent(request.clientRequestId) +
          '&route=3&routeKey=[^&]+$',
      ),
    ),
  )
  expect(within(list).getAllByRole('listitem')).toHaveLength(1)
})
it('keeps the lock witness on grade replay and rejects a reply that fractures another modifier', async () => {
  const { result, input } = fractureExample()
  const bad = structuredClone(result.routes[1]!)
  bad.steps[1]!.action = 'PERFECT_EXALTED'
  const fetch = serve({ ...result, routes: [bad] })
  const query = fixedRouteQuery(input, result, 0, [1, 3])
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  await expect(client.fetchQuery(query)).rejects.toThrow('another method')
  expect(
    JSON.parse(fetch.mock.calls[0]![1].body).steps[0].fracturedModifierId,
  ).toBe('life')
})

it('shows a regraded fracture outcome independently and restores the aggregate when the grade is reset', async () => {
  const { result, input } = fractureExample()
  const { fractureStrategy: original, ...branch } = result.routes[0]!
  expect(original).toBeDefined()
  const response = (data: AcquisitionResult) =>
    new Response(JSON.stringify(data), {
      headers: { [rulesetHeader]: input.start.provenance.rulesetIdentity },
    })
  const fetch = vi.fn(async (url: RequestInfo | URL) =>
    String(url).endsWith('/grade')
      ? response({
          ...result,
          routes: [
            {
              ...branch,
              probability: 0.12,
              steps: [
                branch.steps[0]!,
                { ...branch.steps[1]!, action: 'PERFECT_EXALTED' },
              ],
            },
          ],
        })
      : response(result),
  )
  vi.stubGlobal('fetch', fetch)
  const client = new QueryClient()
  show(input, undefined, client)
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  const history = () => within(screen.getByRole('region', { name: 'History' }))
  const choose = (current: string, target: string) => {
    fireEvent.click(
      history().getByRole('button', { name: 'Step 2 · ' + current }),
    )
    fireEvent.click(history().getByRole('button', { name: target }))
  }
  const rowsBefore = within(list)
    .getAllByRole('article')
    .map((row) => row.getAttribute('aria-label'))
  choose('Exalted Orb', 'Perfect Exalted Orb')
  expect(
    await screen.findByRole('heading', { name: /12% · Fracture/ }),
  ).toBeVisible()
  expect(screen.queryByText(/Fracture strategy.*70%/)).toBeNull()
  expect(
    within(list)
      .getAllByRole('article')
      .map((row) => row.getAttribute('aria-label')),
  ).toEqual(rowsBefore)
  const root = within(list).getByRole('button', { pressed: true })
  fireEvent.click(within(list).getByRole('button', { name: /Sub-sessions/ }))
  fireEvent.click(
    within(list).getByRole('button', {
      name: /Fracturing Orb.*Cold Resistance/i,
    }),
  )
  fireEvent.click(root)
  expect(
    history().getByRole('button', { name: 'Step 2 · Exalted Orb' }),
  ).toBeVisible()
  expect(screen.getByRole('heading', { name: /10% · Fracture/ })).toBeVisible()
  expect(screen.getByText('Completion after this fracture · 40%')).toBeVisible()
})
it('filters the entire strategy when one possible continuation is unpriced or lucky', async () => {
  const { result, input } = fractureExample()
  result.routes[3]!.steps[1]!.action = 'DIVINE'
  result.routes[3]!.lucky = true
  serve(result)
  show(input)
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  expect(within(list).queryAllByRole('listitem')).toHaveLength(1)
  fireEvent.click(screen.getByRole('switch', { name: 'Chance routes' }))
  expect(within(list).getAllByRole('listitem')).toHaveLength(1)
  expect(
    within(
      screen.getByRole('combobox', { name: 'Fractured modifier' }),
    ).getAllByRole('option'),
  ).toHaveLength(4)
})

function fractureRemovalExample() {
  const { input, result } = fractureExample()
  result.cards[0]!.options.push({ number: 2, modifierIds: ['cold'] })
  const hidden = {
    id: 'hidden-suffix',
    side: 'SUFFIX' as const,
    modifierId: null,
  }
  const values: Record<string, Record<string, number>> = {
    life: { life: 11 },
    cold: { cold: 9 },
    p: { life: 18 },
    s: { strength: 6 },
  }
  input.start.item.explicits.forEach((m) => {
    m.values = values[m.modifierId]!
  })
  input.start.item.desecrated = [hidden]
  for (const state of result.states) {
    state.desecrated = [hidden]
    state.explicits.forEach((m) => {
      m.values = values[m.modifierId]!
    })
  }
  const lock = result.states[0]!
  const added = { modifierId: breach, values: { [qualityStat]: 20 } }
  const removedCold =
    result.states.push({
      ...lock,
      explicits: [
        ...lock.explicits.filter((m) => m.modifierId !== 'cold'),
        added,
      ],
    }) - 1
  const removedSlot =
    result.states.push({
      ...lock,
      explicits: [...lock.explicits, added],
      desecrated: [],
    }) - 1
  const recovered =
    result.states.push({
      ...result.states[removedCold]!,
      explicits: [
        ...result.states[removedCold]!.explicits,
        lock.explicits.find((m) => m.modifierId === 'cold')!,
      ],
    }) - 1
  const rerolled =
    result.states.push({
      ...result.states[removedSlot]!,
      explicits: result.states[removedSlot]!.explicits.map((m) =>
        m.modifierId === 's' ? { ...m, values: { strength: 7 } } : m,
      ),
    }) - 1
  const branch = result.routes[0]!
  const essence = {
    action: 'ESSENCE_BREACH',
    omens: [],
    acquired: [],
    lost: [],
    chance: { probability: 0.5 },
    reachChance: { probability: 0.125 },
  }
  const first = {
    ...branch,
    probability: 0.05,
    stateIndices: [0, removedCold, recovered],
    steps: [
      branch.steps[0]!,
      { ...essence, lost: [2] },
      { ...branch.steps[1]!, action: 'EXALTED' },
    ],
  }
  const second = {
    ...branch,
    probability: 0.05,
    stateIndices: [0, removedSlot, rerolled],
    steps: [
      branch.steps[0]!,
      { ...essence, consumedDesecratedSlot: true },
      { ...branch.steps[1]!, action: 'CHAOS' },
    ],
  }
  result.routes[0] = first
  result.routes.push(second)
  return { input, result }
}
it('uses each fracture once and prices each reached removal continuation, then saves the selected witnessed leaf', async () => {
  vi.stubGlobal('indexedDB', new IDBFactory())
  vi.stubGlobal('crypto', webcrypto)
  const { input, result } = fractureRemovalExample()
  serve(result)
  show(input)
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  expect(within(list).getAllByRole('listitem')).toHaveLength(1)
  const locks = screen.getByRole('combobox', { name: 'Fractured modifier' })
  expect(within(locks).getAllByRole('option')).toHaveLength(4)
  const removals = screen.getByRole('combobox', { name: 'Observed removal' })
  expect(
    within(removals).getByRole('option', {
      name: /Essence of the Breach · Removed target 2/i,
    }),
  ).toHaveValue('0')
  expect(
    within(removals).getByRole('option', {
      name: /Essence of the Breach · Consumed unrevealed desecrated slot/i,
    }),
  ).toHaveValue('4')
  expect(screen.getByText('Chance of this fracture · 1/4 · 25%')).toBeVisible()
  expect(screen.getByText('Completion after this fracture · 40%')).toBeVisible()
  // 10 + (8 + 0.5 × 1 + 0.5 × 2)/4 + (1 + 2 + 2)/4.
  expect(screen.getByText(/Fracture strategy · 14 ex/)).toBeVisible()
  fireEvent.change(removals, { target: { value: '4' } })
  expect(locks).toHaveValue('0')
  expect(
    screen.getByRole('heading', { name: '0.04 Divine Orb · 5% · Fracture' }),
  ).toBeVisible()
  expect(within(list).getByRole('link').getAttribute('href')).toMatch(
    /&route=4&routeKey=/,
  )
  fireEvent.click(
    screen.getByRole('button', { name: 'Save to session library' }),
  )
  await waitFor(() =>
    expect(new URL(location.href).searchParams.has('session')).toBe(true),
  )
  const library = new IndexedFilmRepository()
  try {
    const id = new URL(location.href).searchParams.get('session')
    const saved = (await library.load()).films.find((film) => film.id === id)!
    expect(saved.projectedRouteChance?.probability).toBe(0.05)
    expect(saved.frames[1]?.state.desecrated).toHaveLength(1)
    expect(saved.frames[2]?.state.desecrated ?? []).toHaveLength(0)
    expect(
      saved.frames[2]?.state.explicits.some((m) => m.modifierId === 'cold'),
    ).toBe(true)
    expect(saved.frames.at(-1)?.projectedCurrencies?.[0]?.currencyId).toBe(
      'Chaos_Orb',
    )
  } finally {
    await library.close()
  }
})
it('replays only the chosen essence removal observation when grading a fracture leaf', async () => {
  const { input, result } = fractureRemovalExample()
  const leaf = result.routes[4]!
  const returned = structuredClone(leaf)
  returned.steps[2]!.action = 'GREATER_CHAOS'
  delete returned.steps[1]!.consumedDesecratedSlot
  const post = serve({ ...result, routes: [returned] })
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  await expect(
    client.fetchQuery(fixedRouteQuery(input, result, 4, [1, 1, 2])),
  ).rejects.toThrow('another method')
  const steps = JSON.parse(String(post.mock.calls[0]![1].body)).steps
  expect(steps[1].consumedDesecratedSlot).toBe(true)
  expect(steps[0].fracturedModifierId).toBe('life')
})

it('labels every lost target and groups non-target removals without naming a representative modifier', async () => {
  await setLocale('ko')
  const { input, result } = fractureRemovalExample()
  const targetLoss = result.routes[0]!
  // One removed modifier can contribute to more than one target.
  result.cards[0]!.options.push({ number: 3, modifierIds: ['cold'] })
  targetLoss.steps[1]!.lost = [2, 3]
  const nonTarget = structuredClone(targetLoss)
  nonTarget.steps[1]!.lost = []
  const before = result.states[nonTarget.stateIndices[0]!]!
  const after = result.states[nonTarget.stateIndices[1]!]!
  nonTarget.stateIndices[1] =
    result.states.push({
      ...after,
      explicits: [
        ...before.explicits.filter((m) => m.modifierId !== 's'),
        after.explicits.find((m) => m.modifierId === breach)!,
      ],
    }) - 1
  result.routes.push(nonTarget)
  serve(result)
  show(input)
  const removals = await screen.findByRole('combobox', {
    name: '제거된 옵션',
  })
  expect(
    within(removals)
      .getAllByRole('option')
      .map((o) => o.textContent),
  ).toEqual([
    '단계 2 · 균열의 에센스 · 목표 2 제거 · 목표 3 제거',
    '단계 2 · 균열의 에센스 · 미공개 훼손 슬롯 소모',
    '단계 2 · 균열의 에센스 · 비목표 옵션 제거',
  ])
})

it('charges the shared preparation and uses cumulative entry mass for later actions, including bounded reach', () => {
  const { result } = fractureRemovalExample()
  for (const route of result.routes) {
    const fracture = route.steps[0]!
    fracture.reachChance = { probability: 0.125 }
    for (const step of route.steps.slice(1)) {
      if (step.reachChance?.probability != null)
        step.reachChance = { probability: step.reachChance.probability / 2 }
    }
    route.fractureStrategy!.stepIndex = 1
    route.steps.unshift({
      action: 'EXALTED',
      acquired: [],
      lost: [],
      omens: [],
      reachChance: { probability: 0.5 },
    })
  }
  const strategy = () => fractureSessions(result, market.data.snapshot).get(0)!
  expect(strategy().cost).toMatchObject({ exalted: 7.8125, incomplete: false })
  for (const route of result.routes)
    route.steps[0]!.reachChance = {
      probability: null,
      probabilityBounds: { lower: 0.4, upper: 0.6 },
    }
  expect(strategy().cost).toMatchObject({ exalted: 6.8125, incomplete: true })
})

it('identifies a fracture leaf by its removal observation across reordering and repricing', async () => {
  const { result } = fractureRemovalExample()
  const before = await routeKeys(result)
  const reordered = {
    ...result,
    routes: result.routes
      .map((route) => ({ ...route, probability: 0.1 }))
      .reverse(),
  }
  expect(await routeKeys(reordered)).toEqual([...before].reverse())
  expect(new Set(before).size).toBe(before.length)
})

it.each([
  [true, false, false],
  [false, false, false],
  [false, true, false],
  [false, true, true],
])(
  'opens nested outcomes at their absolute history step and stops at the observed item (coverage %s, blocked %s, consumed slot %s)',
  async (complete, blocked, consumedSlot) => {
    const { input, result } = fractureRemovalExample()
    result.coverageComplete = complete
    // Main session fractures cold. The alternate life fracture branches again at the essence.
    const cold = result.routes[1]!
    result.routes[1] = result.routes[0]!
    result.routes[0] = cold
    const before =
      result.states.push({
        ...result.states[0]!,
        explicits: input.start.item.explicits,
      }) - 1
    const prep = { action: 'EXALTED', acquired: [], lost: [], omens: [] }
    for (const route of result.routes) {
      route.steps.unshift(prep)
      route.stateIndices.unshift(before)
      route.fractureStrategy!.stepIndex = 1
      route.steps.splice(2, 0, prep)
      route.stateIndices.splice(2, 0, route.stateIndices[1]!)
    }
    // The main session has a second, independent split at step five.
    cold.steps.push({ action: 'ANNULMENT', acquired: [], lost: [], omens: [] })
    cold.stateIndices.push(cold.stateIndices.at(-1)!)
    const beforeRemoval = result.states[cold.stateIndices.at(-1)!]!
    const end =
      result.states.push({
        ...beforeRemoval,
        ...(consumedSlot
          ? { desecrated: [] }
          : {
              explicits: beforeRemoval.explicits.filter(
                (m) => m.modifierId !== 'life',
              ),
            }),
      }) - 1
    result.branchPoints = [
      {
        routeIndex: 0,
        stepIndex: 4,
        outcomes: [
          {
            stateIndex: end,
            blocked,
            lost: consumedSlot ? [] : [1],
            acquired: [],
            consumedDesecratedSlot: consumedSlot,
          },
        ],
      },
    ]
    serve(result)
    show(input)
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    const expand = within(list).getByRole('button', { name: /Sub-sessions/ })
    fireEvent.click(expand)
    expect(within(list).getByLabelText('Step 2')).toBeVisible()
    expect(within(list).getByLabelText('Step 5')).toBeVisible()
    expect(within(list).queryByLabelText('Step 4')).toBeNull()
    const life = within(list).getByRole('button', {
      name: /Fracturing Orb.*maximum Life/i,
    })
    fireEvent.click(life)
    expect(screen.getByText('Step 2 / 5')).toBeVisible()
    fireEvent.click(
      within(life.closest('li')!).getByRole('button', { name: /Sub-sessions/ }),
    )
    expect(within(list).getByLabelText('Step 4')).toBeVisible()
    fireEvent.click(
      within(list).getByRole('button', {
        name: /Essence.*Consumed unrevealed/i,
      }),
    )
    expect(screen.getByText('Step 4 / 5')).toBeVisible()
    fireEvent.click(
      within(list).getByRole('button', {
        name: consumedSlot
          ? /Annulment.*Consumed unrevealed/i
          : /Annulment.*Removed/i,
      }),
    )
    const notation = screen.getByRole('region', { name: 'History' })
    expect(within(notation).getAllByRole('listitem')).toHaveLength(6)
    expect(
      complete || blocked
        ? within(notation).getByRole('img', { name: 'Unreachable' })
        : within(notation).getByText('6. Not fully calculated'),
    ).toBeVisible()
    expect(within(notation).queryByRole('link')).toBeNull()
    fireEvent.click(expand)
    expect(within(list).queryByLabelText('Step 5')).toBeNull()
  },
)

it('keeps different omens, prior item states and repeat targets outside the observed outcome group', () => {
  const { input, result } = fractureRemovalExample()
  const current = result.routes[0]!
  const alternate = result.routes[4]!
  const hasRemovalSplit = () =>
    routeBranches(result, input)(0, 1).some((group) => group.step === 2)
  expect(hasRemovalSplit()).toBe(true)
  alternate.steps[1] = { ...alternate.steps[1]!, omens: ['another-omen'] }
  expect(hasRemovalSplit()).toBe(false)
  alternate.steps[1]!.omens = []
  alternate.stateIndices[0] = result.routes[1]!.stateIndices[0]!
  expect(hasRemovalSplit()).toBe(false)
  alternate.stateIndices[0] = current.stateIndices[0]!
  for (const route of [current, alternate]) {
    route.steps[1] = {
      ...route.steps[1]!,
      action: 'CHAOS',
      repeatUntilHit: true,
      repeatTarget: route === current ? 1 : 2,
    }
  }
  expect(hasRemovalSplit()).toBe(false)
})

it('opens either prefix removal during quality cleanup and identifies the temporary cap at the first step', async () => {
  const input = structuredClone(request)
  input.goal.general.quality = 40
  input.qualityCatalyst = 'Flesh_Catalyst'
  const catalystQuality = { type: 'FLESH' as const, amount: 40 }
  const cap = {
    modifierId: breach,
    values: { [qualityStat]: 20 },
    fractured: false,
  }
  const filler = { modifierId: 'life', values: { life: 11 }, fractured: false }
  const cold = { modifierId: 'cold', values: { cold: 9 }, fractured: false }
  input.start.item = {
    ...input.start.item,
    rarity: 'RARE',
    explicits: [cap, filler, cold],
    catalystQuality,
  }
  const item = {
    ...input.start.item,
    rarity: 'RARE' as const,
    catalystQuality,
  }
  const annul = {
    action: 'ANNULMENT',
    acquired: [],
    lost: [],
    omens: ['Omen_of_Sinistral_Annulment'],
  }
  const cleanup: AcquisitionRoute = {
    cardIndex: 0,
    order: [],
    probability: 0.5,
    steps: [annul],
    stateIndices: [0],
  }
  const result: AcquisitionResult = {
    cards: [{ options: [{ number: 1, modifierIds: ['cold'] }] }],
    states: [
      { ...item, explicits: [filler, cold] },
      { ...item, explicits: [cap, cold] },
      { ...item, explicits: [cold] },
    ],
    routes: [
      cleanup,
      { ...cleanup, steps: [annul, annul], stateIndices: [1, 2] },
    ],
    branchPoints: [
      {
        routeIndex: 0,
        stepIndex: 0,
        outcomes: [0, 1].map((stateIndex) => ({
          stateIndex,
          acquired: [],
          lost: [],
          consumedDesecratedSlot: false,
        })),
      },
    ],
    complete: true,
  }
  const children = routeBranches(result, input)
  expect(children(0, 0)[0]?.branches).toMatchObject([
    { route: 1, stateIndex: 1, terminal: false, removedQualityCap: false },
  ])
  expect(children(1, 0)[0]?.branches).toMatchObject([
    { route: 0, stateIndex: 0, terminal: false, removedQualityCap: true },
  ])
  input.goal.general.quality = null
  expect(routeBranches(result, input)(0, 0)).toEqual([])
  input.goal.general.quality = 40
  await setLocale('en')
  serve(result)
  show(input)
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  for (const toggle of within(list).getAllByRole('button', {
    name: /Sub-sessions/,
  }))
    fireEvent.click(toggle)
  fireEvent.click(
    within(list).getByRole('button', {
      name: /Removed temporary maximum quality modifier/,
    }),
  )
  expect(screen.getByText('Step 1 / 1')).toBeVisible()
  expect(screen.getByText('Quality (Flesh): +40%')).toBeVisible()
  fireEvent.click(
    within(list).getByRole('button', { name: /Removed a non-target modifier/ }),
  )
  expect(screen.getByText('Step 1 / 2')).toBeVisible()
  expect(screen.getByText('Quality (Flesh): +40%')).toBeVisible()
  // The alternate outcome can also be an example without a verified continuation.
  const exampleOnly = structuredClone(result)
  exampleOnly.routes.shift()
  expect(routeBranches(exampleOnly, input)(0, 0)[0]?.branches).toMatchObject([
    { terminal: true, removedQualityCap: true, stateIndex: 0 },
  ])
  // When the cap itself is a goal, losing it is an ordinary target loss.
  exampleOnly.cards[0]!.options.push({ number: 2, modifierIds: [breach] })
  exampleOnly.branchPoints![0]!.outcomes[0]!.lost = [2]
  expect(routeBranches(exampleOnly, input)(0, 0)[0]?.branches).toMatchObject([
    { removedQualityCap: false, event: { lost: [2] } },
  ])
})

it('opens verified essence outcomes both ways before a later fracture and keeps different fracture decisions separate', async () => {
  const { input, result } = fractureRemovalExample()
  const [fracturing, direct] = [result.routes[0]!, result.routes[4]!]
  // Both routes need the essence modifier. Losing cold requires another craft.
  result.cards[0]!.options.push({ number: 3, modifierIds: [breach] })
  function setFracture(index: number, lock: string | null) {
    const state = result.states[index]!
    return (
      result.states.push({
        ...state,
        explicits: state.explicits.map((m) => ({
          ...m,
          fractured: m.modifierId === lock,
        })),
      }) - 1
    )
  }
  const essence = { ...fracturing.steps[1]!, acquired: [3] }
  const afterEssence = fracturing.stateIndices[1]!
  const full = fracturing.stateIndices[2]!
  const beforeFracture = setFracture(afterEssence, null)
  const strategy = { ...fracturing.fractureStrategy!, stepIndex: 1 }
  const recover = { ...fracturing.steps[2]!, acquired: [2] }
  const laterFracture = {
    ...fracturing,
    fractureStrategy: strategy,
    steps: [essence, fracturing.steps[0]!, recover],
    stateIndices: [beforeFracture, afterEssence, full],
  }
  const noFracture = {
    cardIndex: 0,
    order: [3],
    probability: 0.5,
    steps: [{ ...direct.steps[1]!, acquired: [3] }],
    stateIndices: [setFracture(direct.stateIndices[1]!, null)],
  }
  // Even when two policies fracture the same modifier, later observations stay in their own policy.
  const missed =
    result.states.push({
      ...result.states[afterEssence]!,
      explicits: [
        ...result.states[afterEssence]!.explicits,
        { modifierId: 'other', values: {} },
      ],
    }) - 1
  result.routes = [
    laterFracture,
    noFracture,
    {
      ...laterFracture,
      fractureStrategy: { ...strategy, decisionId: 'different-policy' },
      steps: [
        essence,
        { ...fracturing.steps[0]!, fracturedModifierId: 'p' },
        recover,
      ],
      stateIndices: [
        beforeFracture,
        setFracture(afterEssence, 'p'),
        setFracture(full, 'p'),
      ],
    },
    {
      ...laterFracture,
      fractureStrategy: { ...strategy, decisionId: 'another-policy' },
      steps: [
        essence,
        laterFracture.steps[1]!,
        { ...recover, acquired: [] },
        { action: 'ANNULMENT', omens: [], acquired: [], lost: [] },
        recover,
      ],
      stateIndices: [beforeFracture, afterEssence, missed, afterEssence, full],
    },
  ]
  result.branchPoints = [
    {
      routeIndex: 0,
      stepIndex: 0,
      outcomes: result.routes.slice(0, 2).map((route) => ({
        stateIndex: route.stateIndices[0]!,
        acquired: route.steps[0]!.acquired,
        lost: route.steps[0]!.lost,
        consumedDesecratedSlot: !!route.steps[0]!.consumedDesecratedSlot,
      })),
    },
  ]
  const children = routeBranches(result, input)
  expect(children(0, 0)).toMatchObject([
    { step: 1, branches: [{ route: 1, terminal: false }] },
  ])
  expect(children(1, 0)).toMatchObject([
    { step: 1, branches: [{ route: 0, terminal: false }] },
  ])
  await setLocale('en')
  serve({ ...result, routes: [laterFracture, noFracture] })
  show(input)
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  for (const toggle of within(list).getAllByRole('button', {
    name: /Sub-sessions/,
  }))
    fireEvent.click(toggle)
  fireEvent.click(
    within(list).getByRole('button', { name: /Essence.*Consumed unrevealed/i }),
  )
  expect(screen.getByText('Step 1 / 1')).toBeVisible()
  fireEvent.click(
    within(list).getByRole('button', { name: /Essence.*Removed/i }),
  )
  expect(screen.getByText('Step 1 / 3')).toBeVisible()
})

it('matches a verified annulment to its example when one of two unrevealed slots is consumed', () => {
  const { input, result } = fractureRemovalExample()
  const suffix = input.start.item.desecrated![0]!
  const prefix = { ...suffix, id: 'hidden-prefix', side: 'PREFIX' as const }
  input.start.item.desecrated = [suffix, prefix]
  const before = {
    ...input.start.item,
    rarity: 'RARE' as const,
    catalystQuality: null,
  }
  result.states = [
    {
      ...before,
      explicits: before.explicits.filter((m) => m.modifierId !== 'p'),
    },
    { ...before, desecrated: [suffix] },
  ]
  const step = {
    action: 'ANNULMENT',
    omens: ['Omen_of_Sinistral_Annulment'],
    acquired: [],
    lost: [],
  }
  result.routes = [0, 1].map((stateIndex) => ({
    cardIndex: 0,
    steps: [step],
    order: [],
    probability: 0.5,
    stateIndices: [stateIndex],
  }))
  result.branchPoints = [
    {
      routeIndex: 0,
      stepIndex: 0,
      outcomes: [0, 1].map((stateIndex) => ({
        stateIndex,
        acquired: [],
        lost: [],
        consumedDesecratedSlot: stateIndex === 1,
      })),
    },
  ]
  result.coverageComplete = false
  const children = routeBranches(result, input)
  expect(children(0, 0)[0]?.branches).toMatchObject([
    { route: 1, consumedSlot: true, terminal: false },
  ])
  expect(children(1, 0)[0]?.branches).toMatchObject([
    { route: 0, consumedSlot: false, terminal: false },
  ])
})

function unrevealedRemovals(slots: DesecratedSlot[]) {
  const input = structuredClone(request)
  const item = observed(15, 9)
  input.start.item = {
    ...input.start.item,
    rarity: 'RARE',
    explicits: item.explicits.map((m) => ({ ...m, fractured: false })),
    desecrated: slots,
  }
  const annul = { action: 'ANNULMENT', omens: [], lost: [], acquired: [] }
  const states = [
    { ...observed(null, 9), desecrated: slots },
    ...slots.map((removed) => ({
      ...item,
      desecrated: slots.filter((slot) => slot !== removed),
    })),
  ]
  const result: AcquisitionResult = {
    cards: [{ options: [{ number: 1, modifierIds: ['cold'] }] }],
    routes: [
      {
        cardIndex: 0,
        order: [],
        steps: [annul],
        stateIndices: [0],
        probability: 1 / (slots.length + item.explicits.length),
      },
    ],
    states,
    complete: true,
    branchPoints: [
      {
        routeIndex: 0,
        stepIndex: 0,
        outcomes: states.map((_, stateIndex) => ({
          stateIndex,
          acquired: [],
          lost: [],
          consumedDesecratedSlot: stateIndex !== 0,
        })),
      },
    ],
  }
  return { input, result, item }
}

it.each([
  { name: 'minimum level', condition: { minimumModifierLevel: 40 as const } },
  { name: 'reveal pool', condition: { revealPool: 'ULAMAN' } },
])(
  'distinguishes same-side hidden slots differing only in $name',
  ({ condition }) => {
    const a = { id: 'a', side: 'PREFIX' as const, modifierId: null }
    const { result, input } = unrevealedRemovals([
      a,
      { ...a, id: 'b', ...condition },
      { ...a, id: 'c', side: 'SUFFIX' },
    ])
    expect(
      routeBranches(result, input)(0, 0)[0]?.branches.map((b) => b.stateIndex),
    ).toEqual([1, 2, 3])
  },
)

it('preserves the multiplicity of equivalent unrevealed slots', () => {
  const prefix = { id: 'p1', side: 'PREFIX' as const, modifierId: null }
  const suffix = { ...prefix, id: 's1', side: 'SUFFIX' as const }
  const { result, input } = unrevealedRemovals([
    prefix,
    { ...prefix, id: 'p2' },
    suffix,
    { ...suffix, id: 's2' },
  ])
  // Both outcomes leave prefixes and suffixes. One has two suffixes, the other two prefixes.
  expect(
    routeBranches(result, input)(0, 0)[0]?.branches.map((b) => b.stateIndex),
  ).toEqual([1, 3])
})

it('opens distinct annulment outcomes for the full set of remaining unrevealed slots', async () => {
  const a = { id: 'a', side: 'PREFIX' as const, modifierId: null }
  const b = {
    ...a,
    id: 'b',
    minimumModifierLevel: 40 as const,
    revealPool: 'ALTERED',
  }
  const c = { ...a, id: 'c', side: 'SUFFIX' as const }
  const { result, input, item } = unrevealedRemovals([a, b, c])
  const children = () => routeBranches(result, input)(0, 0)[0]?.branches
  expect(children()?.map((branch) => branch.stateIndex)).toEqual([1, 2, 3])
  // The same slot shapes from a verified continuation can have different IDs and order.
  // A null wire default must also match its omitted form.
  const equivalent = {
    ...item,
    desecrated: [
      { ...c, id: 'new-c', minimumModifierLevel: null, revealPool: null },
      { ...b, id: 'new-b' },
    ],
  }
  const verifiedState = result.states.push(equivalent) - 1
  const verified = {
    ...result.routes[0]!,
    stateIndices: [verifiedState],
  }
  result.routes.push(verified)
  expect(children()).toMatchObject([
    { route: 1, stateIndex: verifiedState, terminal: false },
    { stateIndex: 2, terminal: true },
    { stateIndex: 3, terminal: true },
  ])
  result.routes.pop()
  await setLocale('en')
  serve(result)
  show(input)
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  fireEvent.click(within(list).getByRole('button', { name: /Sub-sessions/ }))
  for (const [remaining, expectedSides] of [
    ['P (Level ≥ 40, Altered Collarbone), S', ['Prefix', 'Suffix']],
    ['P, S', ['Prefix', 'Suffix']],
    ['P, P (Level ≥ 40, Altered Collarbone)', ['Prefix', 'Prefix']],
  ] as const) {
    const button = within(list).getByRole('button', {
      name: (name) =>
        name.includes('Consumed unrevealed') && name.endsWith(remaining),
    })
    fireEvent.click(button)
    expect(button).toHaveAttribute('aria-pressed', 'true')
    const detail = screen.getByRole('region', { name: 'Final item' })
    const runes = within(detail).getAllByRole('img', {
      name: 'Unrevealed desecrated modifier',
    })
    expect(
      runes.map(
        (rune) =>
          rune.closest('.item-card__line')?.querySelector('.sr-only')
            ?.textContent,
      ),
    ).toEqual(expectedSides)
    expect(
      within(detail).getByRole('img', { name: 'Unreachable' }),
    ).toBeVisible()
  }
})

it.each([false, true])(
  'keeps the reachable fracture outcomes selectable regardless of input order (%s)',
  async (reverse) => {
    const { input, result } = fractureExample()
    if (reverse) result.routes.reverse()
    serve(result)
    show(input)
    const select = await screen.findByRole('combobox', {
      name: 'Fractured modifier',
    })
    expect(within(select).getAllByRole('option')).toHaveLength(4)
  },
)

it.each([true, false])(
  'shows calculation progress until the final response (success=%s)',
  async (success) => {
    const { input, result } = fractureExample()
    let finish!: (response: Response) => void
    const fetch = vi.fn(
      () =>
        new Promise<Response>((resolve) => {
          finish = resolve
        }),
    )
    vi.stubGlobal('fetch', fetch)
    show(input)
    expect(await screen.findByRole('progressbar')).toBeVisible()
    expect(fetch).toHaveBeenCalledTimes(1)
    finish(
      new Response(JSON.stringify(result), {
        status: success ? 200 : 503,
        headers: { [rulesetHeader]: input.start.provenance.rulesetIdentity },
      }),
    )
    await waitFor(() => expect(screen.queryByRole('progressbar')).toBeNull())
    if (!success) expect(screen.getByRole('alert')).toBeVisible()
    expect(fetch).toHaveBeenCalledTimes(1)
  },
)

it('finds another eligible continuation for the same fracture without classifying filtered completions as failures', () => {
  const { result, input } = fractureRemovalExample()
  const example = result.routes[0]!
  result.branchPoints = [
    {
      routeIndex: 1,
      stepIndex: 0,
      outcomes: [
        {
          stateIndex: example.stateIndices[0]!,
          acquired: [],
          lost: [],
          blocked: false,
          consumedDesecratedSlot: false,
        },
      ],
    },
  ]
  const branches = (allowed: number[]) =>
    routeBranches(result, input)(1, 0, new Set(allowed)).flatMap(
      (group) => group.branches,
    )
  expect(branches([1, 4])).toEqual([
    expect.objectContaining({ route: 4, terminal: false }),
  ])
  expect(branches([1])).toEqual([])
})

it.each([true, false])(
  'returns from a hidden parent’s terminal result to the visible main session (blocked=%s)',
  async (blocked) => {
    const { input, result } = fractureExample()
    const root = result.routes[3]!
    result.routes[3] = result.routes[0]!
    result.routes[0] = root
    const parent = result.routes[3]!
    parent.steps.push({
      action: 'ANNULMENT',
      omens: [],
      lost: [],
      acquired: [],
    })
    parent.stateIndices.push(parent.stateIndices.at(-1)!)
    const after =
      result.states.push({
        ...result.states[parent.stateIndices[1]!]!,
        explicits: [],
      }) - 1
    result.coverageComplete = false
    result.branchPoints = [
      {
        routeIndex: 3,
        stepIndex: 2,
        outcomes: [
          {
            stateIndex: after,
            acquired: [],
            lost: [1],
            blocked,
            consumedDesecratedSlot: false,
          },
        ],
      },
    ]
    serve(result)
    show(input)
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    fireEvent.click(within(list).getByRole('button', { name: /Sub-sessions/ }))
    const life = within(list).getByRole('button', {
      name: /Fracturing Orb.*maximum Life/i,
    })
    fireEvent.click(
      within(life.closest('li')!).getByRole('button', { name: /Sub-sessions/ }),
    )
    fireEvent.click(
      within(list).getByRole('button', { name: /Annulment.*Removed/i }),
    )
    const terminal = blocked
      ? screen.getByRole('img', { name: 'Unreachable' })
      : screen.getByText(/Not fully calculated/)
    expect(terminal).toBeVisible()
    fireEvent.click(
      within(list).getByRole('button', { name: /25% · Fracture$/ }),
    )
    expect(terminal).not.toBeInTheDocument()
  },
)

it('restores the visible main session when a filter removes a completed sub-session', async () => {
  const { result, input } = fractureExample()
  result.routes[0]!.lucky = true
  const keys = await routeKeys(result)
  const params = new URLSearchParams({
    workbench: 'support',
    request: input.clientRequestId,
    route: '3',
    routeKey: keys[3]!,
  })
  window.history.replaceState(null, '', '/?' + params)
  try {
    serve(result)
    const first = show(input)
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    const toggle = screen.getByRole('switch', { name: 'Chance routes' })
    if (
      toggle.getAttribute('aria-checked') !== 'true' &&
      !(toggle as HTMLInputElement).checked
    )
      fireEvent.click(toggle)
    fireEvent.click(within(list).getByRole('button', { name: /Sub-sessions/ }))
    fireEvent.click(
      within(list).getByRole('button', {
        name: /Fracturing Orb.*maximum Life/i,
      }),
    )
    expect(new URLSearchParams(location.search).get('routeKey')).toBe(keys[0])
    fireEvent.click(toggle)
    expect(
      screen.getByRole('heading', { name: '0.02 Divine Orb · 25% · Fracture' }),
    ).toBeVisible()
    expect(new URLSearchParams(location.search).get('routeKey')).toBe(keys[3])
    expect(new URLSearchParams(location.search).get('route')).toBe('3')

    first.unmount()
    show(input)
    expect(
      await screen.findByRole('heading', {
        name: '0.02 Divine Orb · 25% · Fracture',
      }),
    ).toBeVisible()
  } finally {
    window.history.replaceState(null, '', '/')
  }
})

it('shows the actual acquired Exalt modifier and both playable miss policies with separate conditional odds', async () => {
  await setLocale('en')
  const exalt = { action: 'EXALTED', omens: [], acquired: [2], lost: [] }
  const life = { ...exalt, acquired: [1] }
  const donor = {
    ...observed(null, null),
    explicits: [{ modifierId: 'mana', values: { mana: 50 } }],
  }
  const withDonor = (state: ConcreteItem) => ({
    ...state,
    explicits: [...state.explicits, ...donor.explicits],
  })
  const states = [
    observed(null, 8),
    observed(17, null),
    donor,
    observed(17, 8),
    {
      ...observed(null, null),
      explicits: [{ modifierId: 'accuracy', values: { accuracy: 27 } }],
    },
    withDonor(observed(17, null)),
    withDonor(observed(17, 8)),
    observed(null, null),
    {
      ...observed(null, null),
      explicits: [{ modifierId: 'life-t2', values: { life: 9 } }],
    },
  ]
  const suffix = (
    steps: AcquisitionRoute['steps'],
    stateIndices: number[],
    probability: number,
  ) => ({
    cardIndex: 0,
    order: steps.flatMap((step) => step.acquired),
    steps,
    stateIndices,
    probability,
  })
  serve({
    complete: true,
    coverageComplete: true,
    states,
    cards: [
      {
        options: [
          { number: 1, modifierIds: ['life', 'life-t2'] },
          { number: 2, modifierIds: ['cold'] },
        ],
      },
    ],
    routes: [
      {
        cardIndex: 0,
        order: [2, 1],
        steps: [exalt, life],
        stateIndices: [0, 3],
        probability: 0.04,
      },
    ],
    branchPoints: [
      {
        routeIndex: 0,
        stepIndex: 0,
        outcomes: [
          {
            exaltRecovery: true,
            stateIndex: 1,
            acquired: [1],
            lost: [],
            consumedDesecratedSlot: false,
            outcomeProbability: 0.03,
            continuations: [
              { policy: 'ACQUIRE', route: suffix([exalt], [3], 0.2) },
            ],
          },
          {
            exaltRecovery: true,
            stateIndex: 8,
            acquired: [1],
            lost: [],
            consumedDesecratedSlot: false,
            outcomeProbability: 0.05,
          },
          {
            exaltRecovery: true,
            stateIndex: 2,
            acquired: [],
            lost: [],
            consumedDesecratedSlot: false,
            outcomeProbability: 0.1,
            continuations: [
              {
                policy: 'KEEP',
                route: { ...suffix([life, exalt], [5, 6], 0.4), lucky: true },
              },
              {
                policy: 'CONSUME',
                route: suffix(
                  [{ ...life, action: 'ANNULMENT', acquired: [] }, life, exalt],
                  [7, 1, 3],
                  0.6,
                ),
              },
            ],
          },
          {
            exaltRecovery: true,
            stateIndex: 4,
            acquired: [],
            lost: [],
            consumedDesecratedSlot: false,
          },
        ],
      },
    ],
  })
  show()
  const list = await screen.findByRole('list', { name: 'Crafting methods' })
  fireEvent.click(within(list).getByRole('button', { name: /Sub-sessions/ }))
  expect(
    within(list).queryByRole('button', { name: /Gained .*9.*maximum Life/i }),
  ).toBeNull()
  const lucky = screen.getByRole('switch', { name: 'Chance routes' })
  fireEvent.click(lucky)
  const acquire = within(list).getByRole('button', {
    name: /Gained .*17.*maximum Life/i,
  })
  fireEvent.click(acquire)
  expect(screen.getByText(/Example roll · .*17.*maximum Life/i)).toBeVisible()
  expect(screen.getByText(/Chance of this branch · 3%/)).toBeVisible()
  expect(
    screen.getByText(/Completion chance after this outcome · 20%/),
  ).toBeVisible()
  expect(screen.getByText('Step 1 / 2')).toBeVisible()
  fireEvent.click(screen.getByRole('button', { name: /next crafting step/i }))
  expect(screen.getByText('Step 2 / 2')).toBeVisible()
  const keep = () =>
    within(list).queryByRole('button', { name: /Keep the modifier/ })
  expect(keep()).toBeVisible()
  fireEvent.click(lucky)
  expect(keep()).toBeNull()
  fireEvent.click(lucky)
  fireEvent.click(
    within(list).getByRole('button', {
      name: /No target modifier gained.*Keep the modifier.*50.*maximum Mana/i,
    }),
  )
  expect(screen.getByText(/Chance to roll this tier · 10%/)).toBeVisible()
  expect(
    screen.getByText(/Completion chance after this outcome · 40%/),
  ).toBeVisible()
  fireEvent.click(
    within(list).getByRole('button', {
      name: /No target modifier gained.*Use as a dummy modifier.*50.*maximum Mana/i,
    }),
  )
  expect(
    screen.getByText(/Completion chance after this outcome · 60%/),
  ).toBeVisible()
  expect(
    within(list).queryByRole('button', { name: /accuracy.*27/i }),
  ).toBeNull()
})

it.each([
  [0.00999, 'Less than 1%', '0.999%'],
  [0.01, '1%', '1%'],
] as const)(
  'shows Divine title cost and keeps the exact route probability below the item (%s)',
  async (probability, title, exact) => {
    await setLocale('en')
    const step = {
      action: 'EXALTED',
      acquired: [1],
      lost: [],
      omens: [],
      expectedUses: 250,
    }
    serve({
      cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
      states: [observed(17, null)],
      complete: true,
      routes: [
        {
          cardIndex: 0,
          order: [1],
          steps: [step],
          stateIndices: [0],
          probability,
        },
      ],
    })
    show()
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    expect(
      within(list).getByRole('button', { pressed: true }),
    ).toHaveAccessibleName(
      expect.stringContaining('0.50 Divine Orb · ' + title),
    )
    expect(
      screen.getByRole('heading', { name: '0.50 Divine Orb · ' + title }),
    ).toBeVisible()
    const card = screen
      .getByRole('article', { name: 'Item card' })
      .closest('.session-detail__card')
    expect(card?.nextElementSibling).toHaveTextContent(
      'Route success chance · ' + exact,
    )
  },
)

it('omits exact 100% steps, preserves step numbers, and chooses cost units before rounding', async () => {
  await setLocale('en')
  const step = { action: 'EXALTED', acquired: [1], lost: [], omens: [] }
  serve({
    cards: [{ options: [{ number: 1, modifierIds: ['life'] }] }],
    states: [observed(17, null)],
    complete: true,
    routes: [
      {
        cardIndex: 0,
        order: [1],
        probability: 0.25,
        stateIndices: [0, 0, 0],
        steps: [
          {
            ...step,
            chance: { probability: 0.5 },
            reachChance: { probability: 0.5 },
            expectedUses: 499,
          },
          {
            ...step,
            chance: { probability: 1 },
            reachChance: { probability: 0.5 },
            expectedUses: 500,
          },
          {
            ...step,
            chance: { probability: 0.5 },
            reachChance: { probability: 0.25 },
          },
        ],
      },
    ],
  })
  show()
  await screen.findByRole('list', { name: 'Crafting methods' })
  const chance = screen.getByRole('heading', { name: 'Route success chance' })
  const rows = within(chance.nextElementSibling as HTMLElement).getAllByRole(
    'listitem',
  )
  expect(rows.map((row) => row.getAttribute('value'))).toEqual(['1', '3'])
  expect(rows[0]).toHaveTextContent('× 50% = 50%')
  expect(rows[1]).toHaveTextContent('× 50% = 25%')
  const preview = document.querySelector<HTMLElement>('.wb-history-preview')!
  const exalts = within(preview).getByLabelText('499 Exalted Orb')
  const divine = within(preview).getByLabelText('1.00 Divine Orb')
  expect(exalts.closest('li')).toBeTruthy()
  expect(divine.closest('li')).toBeTruthy()
})

it.each([false, true])(
  'keeps the dummy Exalt → Essence route and gates the Spirit 47 sub-session (%s)',
  async (goalMatched) => {
    await setLocale('en')
    const incident = observed(goalMatched ? 17 : null, null)
    incident.explicits.push({ modifierId: 'spirit', values: { spirit: 47 } })
    serve({
      cards: [
        {
          options: [
            { number: 1, modifierIds: ['life'] },
            { number: 2, modifierIds: ['spirit'] },
          ],
        },
      ],
      states: [observed(null, 9), observed(17, null), incident],
      complete: true,
      routes: [
        {
          cardIndex: 0,
          order: [1],
          probability: 0.5,
          stateIndices: [0, 1],
          steps: [
            {
              action: 'EXALTED',
              acquired: [],
              lost: [],
              omens: [],
              dummy: true,
            },
            { action: 'ESSENCE_BREACH', acquired: [1], lost: [], omens: [] },
          ],
        },
      ],
      branchPoints: [
        {
          routeIndex: 0,
          stepIndex: 0,
          outcomes: [
            {
              stateIndex: 2,
              acquired: [2],
              lost: [],
              consumedDesecratedSlot: false,
              exaltRecovery: true,
              outcomeProbability: 0.025,
              goalMatched,
            },
          ],
        },
      ],
    })
    show()
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    const main = within(list).getByRole('button', { pressed: true })
    const roll = () =>
      within(list).queryByRole('button', { name: /47 to Spirit/ })
    expect(roll()).toBeNull()
    expect(
      within(screen.getByRole('region', { name: 'History' })).getByRole('img', {
        name: 'Essence of the Breach',
      }),
    ).toBeVisible()
    fireEvent.click(screen.getByRole('switch', { name: 'Chance routes' }))
    const branch = within(list).queryByRole('button', { name: /Sub-sessions/ })
    if (goalMatched) {
      expect(branch).not.toBeNull()
      fireEvent.click(branch!)
      expect(roll()).toBeVisible()
    } else expect(branch).toBeNull()
    expect(main).toBeVisible()
  },
)

it.each([false, true])(
  'shows a partial Spirit 49 observation while the continuation is uncalculated (bound: %s)',
  async (bounded) => {
    await setLocale('en')
    const planned = observed(17, null)
    const rolled = observed(null, null)
    rolled.explicits.push({ modifierId: 'spirit', values: { spirit: 49 } })
    if (bounded)
      rolled.explicits.push({ modifierId: 'mana', values: { mana: 51 } })
    serve({
      cards: [
        {
          options: [
            { number: 1, modifierIds: ['life'] },
            { number: 2, modifierIds: ['spirit'] },
          ],
        },
      ],
      states: [planned, rolled],
      complete: true,
      routes: [
        {
          cardIndex: 0,
          order: [1],
          probability: 0.5,
          stateIndices: [0],
          steps: [
            {
              action: bounded ? 'PERFECT_EXALTED' : 'EXALTED',
              acquired: [1],
              lost: [],
              omens: bounded ? ['Omen_of_Greater_Exaltation'] : [],
            },
          ],
        },
      ],
      branchPoints: [
        {
          routeIndex: 0,
          stepIndex: 0,
          partial: true,
          outcomes: [
            {
              stateIndex: 1,
              acquired: [2],
              lost: [],
              consumedDesecratedSlot: false,
              exaltRecovery: true,
              ...(bounded
                ? { outcomeProbabilityBounds: { lower: 0.025, upper: 1 } }
                : { outcomeProbability: 0.025 }),
            },
          ],
        },
      ],
    })
    show()
    const list = await screen.findByRole('list', { name: 'Crafting methods' })
    fireEvent.click(screen.getByRole('switch', { name: 'Chance routes' }))
    fireEvent.click(within(list).getByRole('button', { name: /Sub-sessions/ }))
    fireEvent.click(within(list).getByRole('button', { name: /49 to Spirit/ }))
    expect(await screen.findByText(/Continuation not calculated/)).toBeVisible()
    expect(
      screen.getByText(
        bounded
          ? 'Chance of this branch · ≥ 2.5%'
          : 'Chance of this branch · 2.5%',
      ),
    ).toBeVisible()
    if (bounded)
      expect(
        screen.getByText(/Example roll.*49 to Spirit.*51 to maximum Mana/),
      ).toBeVisible()
    expect(screen.queryByRole('img', { name: 'Unreachable' })).toBeNull()
  },
)
