import { concreteInitial } from '../workbenchApi'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import { LocalFilmRepository, type Film } from '../workbenchHistory'
import { SessionNotation } from '../session-notation/SessionNotation'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { setLocale, locales } from '../../../shared/i18n/i18n'
import { CurrencyPriceContext } from './context'
import {
  CurrencyTicker,
  CurrencyPriceFooter,
  CraftingCostLine,
} from './CurrencyPrices'
import { useCurrencyPrices } from './useCurrencyPrices'
import type { PriceView } from './api'
import { priceMessages } from './messages'
import { MaterialDescription } from '../MaterialTooltip'

const view: PriceView = {
  snapshot: {
    league: 'Current League',
    updatedAt: '2026-11-09T06:00:00Z',
    exaltedPerDivine: 500,
    prices: {
      'Exalted Orb': { name: 'Exalted Orb', divine: 0.002, exalted: 1 },
    },
  },
  nextRefreshAllowedAt: '2099-11-09T06:05:00Z',
  unavailable: false,
  stale: false,
}
afterEach(() => {
  setLocale('en')
  vi.unstubAllGlobals()
})
it.each(locales)(
  'shows currency images and local collection time, keeping league in the tooltip with accessible translated controls in %s',
  (locale) => {
    setLocale(locale)
    const refresh = vi.fn()
    const page = render(
      <CurrencyPriceContext.Provider
        value={{
          data: view,
          pending: false,
          refreshing: false,
          error: false,
          refresh,
        }}
      >
        <CurrencyTicker />
        <CurrencyPriceFooter materialId="Exalted_Orb" />
      </CurrencyPriceContext.Provider>,
    )
    const ticker = screen.getByRole('region', {
      name: priceMessages[locale].market,
    })
    expect(ticker.querySelectorAll('img')).toHaveLength(2)
    expect(ticker.querySelector('time')).toHaveAttribute(
      'datetime',
      view.snapshot!.updatedAt,
    )
    expect(within(ticker).getByText('500')).toBeVisible()
    expect(within(ticker).queryByText('Current League')).toBeNull()
    expect(within(ticker).queryByText('1', { exact: true })).toBeNull()
    expect(ticker).toHaveAttribute(
      'aria-description',
      expect.stringContaining('Current League'),
    )
    const button = screen.getByRole('button', {
      name: priceMessages[locale].refresh,
    })
    expect(button).toBeEnabled()
    fireEvent.click(button)
    expect(refresh).toHaveBeenCalledTimes(1)
    expect(
      page.container.querySelectorAll('.currency-price-footer img'),
    ).toHaveLength(2)
  },
)
it('keeps the price at the bottom after description and priority hints', () => {
  const page = render(
    <CurrencyPriceContext.Provider
      value={{
        data: view,
        pending: false,
        refreshing: false,
        error: false,
        refresh: () => {},
      }}
    >
      <MaterialDescription materialId="Exalted_Orb">
        <p>Priority hint</p>
      </MaterialDescription>
    </CurrencyPriceContext.Provider>,
  )
  const description = page.container.querySelector('.material-description')!
  expect(description.lastElementChild).toHaveClass('currency-price-footer')
  const scroll = description.querySelector('.material-description__scroll')!
  expect(scroll).toHaveAttribute('tabindex', '0')
  expect(scroll).not.toContainElement(
    description.lastElementChild as HTMLElement,
  )
  expect(
    description.lastElementChild?.previousElementSibling,
  ).toHaveTextContent('Priority hint')
})
it('manual refresh replaces the shared query result, including a cache-hit response inside the cooldown', async () => {
  const latest = {
    ...view,
    snapshot: { ...view.snapshot!, exaltedPerDivine: 600 },
  }
  const fetch = vi.fn(
    async (_url: string, init: RequestInit) =>
      new Response(JSON.stringify(init.method === 'POST' ? latest : view)),
  )
  vi.stubGlobal('fetch', fetch)
  function Harness() {
    const market = useCurrencyPrices()
    return (
      <CurrencyPriceContext.Provider value={market}>
        <CurrencyTicker />
        <CraftingCostLine film={undefined} cursor={0} />
      </CurrencyPriceContext.Provider>
    )
  }
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const page = render(
    <QueryClientProvider client={client}>
      <Harness />
    </QueryClientProvider>,
  )
  await screen.findByText('500')
  fireEvent.click(screen.getByRole('button', { name: 'Refresh prices' }))
  await screen.findByText('600')
  expect(
    fetch.mock.calls.filter(([, init]) => init.method === 'POST'),
  ).toHaveLength(1)
  expect(client.getQueryData(['economy', 'prices'])).toEqual(latest)
  page.unmount()
  client.clear()
})
it('keeps unavailable prices distinct from zero and disables refresh while pending', async () => {
  const page = render(
    <CurrencyPriceContext.Provider
      value={{
        data: { ...view, snapshot: null, unavailable: true },
        pending: false,
        refreshing: true,
        error: true,
        refresh: () => {},
      }}
    >
      <CurrencyTicker />
      <CurrencyPriceFooter materialId="Exalted_Orb" />
    </CurrencyPriceContext.Provider>,
  )
  expect(screen.getByText('Prices unavailable')).toBeVisible()
  expect(screen.getByText('No price')).toBeVisible()
  expect(screen.getByRole('button', { name: 'Refresh prices' })).toBeDisabled()
  expect(page.container.textContent).not.toContain('500')
  await waitFor(() => expect(screen.getByText('—')).toBeVisible())
})

it('uses only the lower-bound sign for partial totals without an extra marker', () => {
  const root = { ...concreteInitial(initialFixture), rarity: 'RARE' as const }
  const film = {
    id: 'partial',
    createdAt: '2026-11-10',
    frames: [
      { state: root, action: null },
      {
        state: {
          ...root,
          explicits: [{ modifierId: 'p', values: { life: 15 } }],
        },
        action: 'EXALTED',
        manual: {
          action: 'EXALTED',
          rulesetIdentity: 'fixture-ruleset',
          consumedOmens: ['Omen_of_Sinistral_Exaltation'],
        },
      },
    ],
  } as Film
  const page = render(
    <CurrencyPriceContext.Provider
      value={{
        data: view,
        pending: false,
        refreshing: false,
        error: false,
        refresh: () => {},
      }}
    >
      <CraftingCostLine film={film} cursor={1} />
    </CurrencyPriceContext.Provider>,
  )
  expect(page.container.textContent).toContain('≥ 1·≥ 0.01')
  expect(
    page.container.querySelector('.crafting-cost-line__partial'),
  ).toBeNull()
  expect(page.container.textContent).not.toContain('*')
})

it('displays the selected action chance immediately before cost and clears it for preparation or legacy frames', () => {
  const state = concreteInitial(initialFixture)
  const rulesetIdentity = 'test-rules'
  const frame = {
    state,
    action: 'SESSION_PLAN',
    rulesetIdentity,
    projectedCurrencies: [{ currencyId: 'Exalted_Orb', omenIds: [] }],
  }
  const film: Film = {
    id: 'chance',
    createdAt: '',
    rulesetIdentity,
    frames: [
      { state, action: null, rulesetIdentity },
      frame,
      { ...frame, projectedChance: { probability: 0.125 } },
      { ...frame, projectedChance: { probability: null } },
    ],
  }
  const ui = (cursor: number) => (
    <CraftingCostLine film={film} cursor={cursor} />
  )
  const page = render(ui(2))
  const chance = screen.getByText('Step chance 12.5%')
  expect(chance.nextElementSibling).toHaveClass('coin-amount')
  page.rerender(ui(3))
  expect(screen.getByText('Step chance 0% – 100%')).toBeInTheDocument()
  page.rerender(ui(1))
  expect(screen.queryByText(/Step chance/)).toBeNull()
  page.rerender(ui(0))
  expect(screen.queryByText(/Step chance/)).toBeNull()
})

it('uses the recorded modifier-selection odds of a verified single workbench event and hides a mismatched receipt', async () => {
  const { twoSteps } = await import('../session-notation/fixtures.test-support')
  const { history } = await twoSteps()
  const film = history.films[0]!
  const baseId = 'Metadata/Items/Amulets/FourAmulet9'
  for (const frame of film.frames)
    frame.state = { ...frame.state, baseItemId: baseId }
  const receipt = film.frames[2]!.evidence!
  receipt.events[0]!.selectionProbability = 0.25
  const initial = {
    ...initialFixture,
    state: { ...initialFixture.state, baseItemId: baseId },
  }
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  client.setQueryData(
    ['crafting', 'initial', 'solar', film.frames[2]!.state.itemLevel, 'manual'],
    initial,
  )
  const ui = () => (
    <QueryClientProvider client={client}>
      <CraftingCostLine film={film} cursor={2} />
    </QueryClientProvider>
  )
  const page = render(ui())
  expect(await screen.findByText('Step chance 25%')).toBeInTheDocument()
  receipt.rulesetIdentity = 'unverified'
  page.rerender(ui())
  expect(screen.queryByText(/Step chance/)).toBeNull()
})

it('shows saved Custom Chaos odds in both views only when the added values match the item', async () => {
  const initial = {
    ...initialFixture,
    state: {
      ...initialFixture.state,
      baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
    },
  }
  const base = { ...concreteInitial(initial), rarity: 'RARE' as const }
  const { rulesetIdentity } = initial
  const film: Film = {
    id: 'saved-chaos',
    createdAt: '2026-11-09T06:00:00Z',
    rulesetIdentity,
    frames: [
      {
        state: {
          ...base,
          explicits: [{ modifierId: 'p', values: { life: 15 } }],
        },
        action: null,
        rulesetIdentity,
      },
      {
        state: {
          ...base,
          explicits: [{ modifierId: 's', values: { strength: 6 } }],
        },
        action: 'CHAOS',
        rulesetIdentity,
        evidence: {
          action: 'CHAOS',
          rulesetIdentity,
          snapshotId: base.snapshotId,
          ruleVersion: 'test',
          ledgerVersion: 'test',
          consumedOmens: [],
          assumptions: [],
          events: [
            {
              kind: 'REMOVE',
              modifierId: 'p',
              values: {},
              selectionProbability: 0.25,
            },
            {
              kind: 'ADD',
              modifierId: 's',
              values: { strength: 6 },
              selectionProbability: 0.08,
            },
          ],
        },
        customChaos: {
          removedSlotId: 'prefix-0',
          removed: initial.modifiers.p!,
          added: initial.modifiers.s!,
          probability: 0.9,
        },
      },
    ],
  }
  const client = new QueryClient()
  client.setQueryData(
    ['crafting', 'initial', 'solar', base.itemLevel, 'manual'],
    initial,
  )
  const storage = new Map<string, string>()
  const repository = new LocalFilmRepository({
    getItem: (key) => storage.get(key) ?? null,
    setItem: (key, value) => {
      storage.set(key, value)
    },
  })
  function savedViews() {
    repository.save({ version: 1, films: [film], active: film.id, cursor: 1 })
    const { films, cursor } = repository.load()
    const saved = films[0]!
    return (
      <QueryClientProvider client={client}>
        <SessionNotation film={saved} cursor={cursor} resources={[]} />
        <CraftingCostLine film={saved} cursor={cursor} />
      </QueryClientProvider>
    )
  }
  const page = render(savedViews())
  expect(await screen.findByText('Step chance 2%')).toBeVisible()
  expect(screen.getByLabelText('Natural chance')).toHaveTextContent('2%')
  expect(screen.queryByText('Step chance 90%')).toBeNull()

  film.frames[1]!.evidence!.events[1]!.values = { strength: 7 }
  page.rerender(savedViews())
  expect(screen.getByRole('listitem')).toBeVisible()
  expect(screen.queryByText(/Step chance/)).toBeNull()
  expect(screen.queryByLabelText('Natural chance')).toBeNull()
})

it.each(locales)(
  'shows three recorded Whittling outcomes with success first in %s',
  (locale) => {
    setLocale(locale)
    const text = priceMessages[locale]
    const state = {
      ...concreteInitial(initialFixture),
      rarity: 'RARE' as const,
    }
    const rulesetIdentity = initialFixture.rulesetIdentity
    const film: Film = {
      id: 'omen-choice',
      createdAt: '',
      rulesetIdentity,
      frames: [
        { state, action: null, rulesetIdentity },
        {
          state,
          action: 'SESSION_PLAN',
          rulesetIdentity,
          projectedCurrencies: [
            {
              currencyId: 'Greater_Chaos_Orb',
              omenIds: ['Omen_of_Whittling', 'Omen_of_Sinistral_Erasure'],
            },
          ],
          projectedOmenOutcomes: {
            success: { probability: 0.4 },
            recoverable: { probability: 0.6 },
            failure: { probability: 0 },
          },
        },
      ],
    }
    const page = render(<CraftingCostLine film={film} cursor={1} />)
    const group = screen.getByRole('group', { name: text.actionChance })
    const percent = new Intl.NumberFormat(locale, { style: 'percent' })
    expect(Array.from(group.children, (child) => child.textContent)).toEqual([
      `${text.success} ${percent.format(0.4)}`,
      `${text.recoverable} ${percent.format(0.6)}`,
      `${text.failure} ${percent.format(0)}`,
    ])
    expect(group.firstElementChild?.tagName).toBe('STRONG')
    page.rerender(<CraftingCostLine film={film} cursor={0} />)
    expect(screen.queryByRole('group', { name: text.actionChance })).toBeNull()
  },
)

it('keeps historical Whittling records at their recorded step chance', () => {
  const state = concreteInitial(initialFixture)
  const rulesetIdentity = initialFixture.rulesetIdentity
  const film: Film = {
    id: 'legacy-whittling',
    createdAt: '',
    rulesetIdentity,
    frames: [
      { state, action: null, rulesetIdentity },
      {
        state,
        action: 'SESSION_PLAN',
        rulesetIdentity,
        projectedCurrencies: [
          { currencyId: 'Chaos_Orb', omenIds: ['Omen_of_Whittling'] },
        ],
        projectedChance: { probability: 0.25 },
      },
    ],
  }
  render(<CraftingCostLine film={film} cursor={1} />)
  expect(screen.getByText('Step chance 25%')).toBeInTheDocument()
  expect(screen.queryByRole('group', { name: 'Step chance' })).toBeNull()
})

it('shows retry materials and unresolved uses for a bounded Light reveal without charging a second currency on reveal', () => {
  const root = { ...concreteInitial(initialFixture), rarity: 'RARE' as const }
  const slot = { id: 'hidden', side: 'PREFIX' as const, modifierId: null }
  const identity = initialFixture.rulesetIdentity
  const film: Film = {
    id: 'light-retry',
    createdAt: '',
    rulesetIdentity: identity,
    frames: [
      {
        state: { ...root, desecrated: [slot] },
        action: null,
        rulesetIdentity: identity,
      },
      {
        state: {
          ...root,
          desecrated: [{ ...slot, modifierId: 'p' }],
          explicits: [{ modifierId: 'p', values: { life: 15 } }],
        },
        action: 'DESECRATION_REVEAL',
        rulesetIdentity: identity,
        manual: {
          action: 'DESECRATION_REVEAL',
          rulesetIdentity: identity,
          consumedOmens: [],
        },
        projectedChance: { probability: null },
        projectedRevealLimit: 1000,
      },
    ],
  }
  const page = render(<CraftingCostLine film={film} cursor={1} />)
  expect(screen.getByText(/Expected number of uses unknown/)).toHaveTextContent(
    'Omen of Light ×1 + Orb of Annulment ×1 + desecration bone ×1',
  )
  expect(page.container.querySelector('.coin-amount')).toBeNull()
  expect(screen.getByText('Step chance 0% – 100%')).toBeInTheDocument()
})
