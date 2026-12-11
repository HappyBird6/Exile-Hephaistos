import { act } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { CraftingPage } from './CraftingPage'
import { useItemDraft } from './draft'
import {
  fixtureFetch,
  initialFixture,
} from '../../shared/test/craftingFixtures'
import { currencyButton } from '../../shared/test/workbenchQueries'
import { concreteInitial } from './workbenchApi'
import {
  emptyFilms,
  historyStorageKey,
  LocalFilmRepository,
  startFilm,
} from './workbenchHistory'

let client: QueryClient
beforeEach(() => {
  localStorage.clear()
  useItemDraft.getState().setBase()
  vi.stubGlobal('fetch', fixtureFetch)
})
afterEach(() => {
  client?.clear()
  localStorage.clear()
  vi.unstubAllGlobals()
})
function show() {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  client.setQueryData(
    ['crafting', 'initial', 'solar', 82, 'manual'],
    initialFixture,
  )
  return render(
    <QueryClientProvider client={client}>
      <CraftingPage />
    </QueryClientProvider>,
  )
}
const notation = () =>
  document.querySelector<HTMLElement>('.wb-session-notation')!
function useCurrency(name: string) {
  fireEvent.click(currencyButton(name))
  fireEvent.click(
    screen.getByRole('button', {
      name: 'Use selected currency on the central item',
    }),
  )
}

it('shows a saved route success chance alongside the selected step chance', async () => {
  const item = concreteInitial(initialFixture)
  const history = startFilm(
    emptyFilms(),
    item,
    'projected-route',
    initialFixture.rulesetIdentity,
  )
  const film = history.films[0]!
  film.projectedRouteChance = { probability: 0.25 }
  film.frames.push({
    state: item,
    action: 'SESSION_PLAN',
    rulesetIdentity: initialFixture.rulesetIdentity,
    projectedCurrencies: [{ currencyId: 'Orb_of_Transmutation', omenIds: [] }],
    projectedChance: { probability: 0.5 },
  })
  history.cursor = 1
  new LocalFilmRepository(localStorage).save(history)
  show()

  expect(await screen.findByText('Route success chance · 25%')).toBeVisible()
  expect(screen.getByText('Step chance 50%')).toBeVisible()
})

it('places notation below the stash with cost and feedback and prioritizes the selected currency until Escape', async () => {
  show()
  useCurrency('Orb of Transmutation')
  const icon = await within(notation()).findByRole('img', {
    name: 'Orb of Transmutation',
  })
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(1)
  const before = localStorage.getItem(historyStorageKey)
  vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) =>
    String(input).endsWith('/workbench/apply')
      ? Promise.reject(new Error('offline'))
      : fixtureFetch(input, init),
  )
  useCurrency('Exalted Orb')
  await waitFor(() =>
    expect(document.querySelector('.workbench-feedback-panel')).toHaveAttribute(
      'role',
      'alert',
    ),
  )
  const panel = document.querySelector('.workbench-feedback-panel')!
  expect(panel.parentElement).toHaveClass('workbench-feedback-region')
  expect(notation().previousElementSibling).toHaveClass('workbench-stash-frame')
  expect(notation()).toContainElement(
    document.querySelector<HTMLElement>(
      '.wb-session-notation .crafting-cost-line',
    ),
  )
  expect(notation().nextElementSibling).toBe(panel.parentElement)
  expect(panel.parentElement?.nextElementSibling).toBeNull()
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(1)
  fireEvent.mouseOver(icon.querySelector('img') ?? icon)
  const augmentation = currencyButton('Orb of Augmentation')
  act(() => augmentation.focus())
  expect(await screen.findByRole('tooltip')).toHaveTextContent('Exalted Orb')
  expect(document.querySelector('.workbench-craft-help')).toContainElement(
    screen.getByRole('tooltip'),
  )
  expect(panel).toHaveAttribute('role', 'alert')
  fireEvent.keyDown(document, { key: 'Escape' })
  expect(screen.queryByRole('tooltip')).toBeNull()
  expect(screen.queryByRole('checkbox', { name: 'Show tooltips' })).toBeNull()
  expect(document.querySelector('.workbench-feedback-panel')).toBeNull()
  act(() => within(notation()).getByRole('button', { name: 'Step 1' }).focus())
  expect(screen.queryByRole('tooltip')).toBeNull()
  act(() => augmentation.focus())
  expect(await screen.findByRole('tooltip')).toHaveTextContent(
    'Orb of Augmentation',
  )
})

it('shows the last currency marker on the selected history step and preserves it after failure', async () => {
  const mounted = show()
  useCurrency('Orb of Transmutation')
  await waitFor(() =>
    expect(
      document.querySelector('[data-last-currency-affected="p"]'),
    ).toBeInTheDocument(),
  )
  const bytes = localStorage.getItem(historyStorageKey)
  vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) =>
    String(input).endsWith('/workbench/apply')
      ? Promise.reject(new Error('offline'))
      : fixtureFetch(input, init),
  )
  useCurrency('Exalted Orb')
  await waitFor(() =>
    expect(document.querySelector('.workbench-feedback-panel')).toHaveAttribute(
      'role',
      'alert',
    ),
  )
  expect(
    document.querySelectorAll('.item-card__last-currency-mark'),
  ).toHaveLength(1)
  expect(localStorage.getItem(historyStorageKey)).toBe(bytes)
  await act(async () => {
    fireEvent.click(
      screen.getByRole('button', { name: 'Previous crafting step' }),
    )
  })
  expect(document.querySelector('.item-card__last-currency-mark')).toBeNull()
  await act(async () => {
    fireEvent.click(screen.getByRole('button', { name: 'Next crafting step' }))
  })
  expect(
    document.querySelector('[data-last-currency-affected="p"]'),
  ).toBeInTheDocument()
  mounted.unmount()
  client.clear()
  show()
  expect(
    await screen.findByRole('img', {
      name: 'Affected by the last currency application',
    }),
  ).toBeInTheDocument()
})
it('uses the active cursor and branch on undo and restores notation without editing the original film', async () => {
  const mounted = show()
  useCurrency('Orb of Transmutation')
  await within(notation()).findByRole('img', { name: 'Orb of Transmutation' })
  const first = JSON.parse(localStorage.getItem(historyStorageKey)!)
  await act(async () => {
    fireEvent.click(
      screen.getByRole('button', { name: 'Previous crafting step' }),
    )
  })
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(1)
  expect(notation().querySelector('li[aria-current]')).toBeNull()
  await act(async () => {
    fireEvent.click(screen.getByRole('button', { name: 'Next crafting step' }))
  })
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(1)
  await act(async () => {
    fireEvent.click(
      screen.getByRole('button', { name: 'Previous crafting step' }),
    )
  })
  useCurrency('Orb of Transmutation')
  await waitFor(() =>
    expect(
      JSON.parse(localStorage.getItem(historyStorageKey)!).films,
    ).toHaveLength(2),
  )
  const branched = JSON.parse(localStorage.getItem(historyStorageKey)!)
  expect(branched.films[0]).toEqual(first.films[0])
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(1)
  mounted.unmount()
  client.clear()
  show()
  await within(notation()).findByRole('img', { name: 'Orb of Transmutation' })
  expect(JSON.parse(localStorage.getItem(historyStorageKey)!)).toEqual(branched)
})

it('jumps directly backward and forward without dropping future records, including keyboard-style activation', async () => {
  const { twoSteps } = await import('./session-notation/fixtures.test-support')
  const { LocalFilmRepository } = await import('./workbenchHistory')
  const { history } = await twoSteps()
  new LocalFilmRepository(localStorage).save(history)
  const mounted = show()
  const second = await within(notation()).findByRole('button', {
    name: 'Step 2',
  })
  const originalFilms = JSON.parse(
    localStorage.getItem(historyStorageKey)!,
  ).films
  await act(async () => {
    fireEvent.click(within(notation()).getByRole('button', { name: 'Step 1' }))
  })
  expect(JSON.parse(localStorage.getItem(historyStorageKey)!).cursor).toBe(1)
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(2)
  expect(
    within(notation()).getByRole('listitem', { name: 'Step 1' }),
  ).toHaveAttribute('aria-current', 'step')
  act(() => second.focus())
  expect(second).toHaveFocus()
  expect(screen.queryByRole('tooltip')).toBeNull()
  await act(async () => {
    fireEvent.click(second, { detail: 0 })
  })
  expect(screen.queryByRole('tooltip')).toBeNull()
  expect(JSON.parse(localStorage.getItem(historyStorageKey)!).cursor).toBe(2)
  expect(
    within(notation()).getByRole('listitem', { name: 'Step 2' }),
  ).toHaveAttribute('aria-current', 'step')
  expect(JSON.parse(localStorage.getItem(historyStorageKey)!).films).toEqual(
    originalFilms,
  )
  await act(async () => {
    fireEvent.click(
      screen.getByRole('button', { name: 'Previous crafting step' }),
    )
  })
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(2)
  expect(
    within(notation()).getByRole('listitem', { name: 'Step 1' }),
  ).toHaveAttribute('aria-current', 'step')
  mounted.unmount()
  client.clear()
  show()
  expect(
    await within(notation()).findByRole('listitem', { name: 'Step 1' }),
  ).toHaveAttribute('aria-current', 'step')
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(2)
  await act(async () => {
    fireEvent.click(screen.getByRole('button', { name: 'Next crafting step' }))
  })
  expect(
    within(notation()).getByRole('listitem', { name: 'Step 2' }),
  ).toHaveAttribute('aria-current', 'step')
  expect(JSON.parse(localStorage.getItem(historyStorageKey)!).films).toEqual(
    originalFilms,
  )
})
