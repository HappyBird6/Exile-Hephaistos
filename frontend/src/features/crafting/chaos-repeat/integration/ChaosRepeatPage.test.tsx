import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { CraftingPage } from '../../CraftingPage'
import { useItemDraft } from '../../draft'
import { historyStorageKey } from '../../workbenchHistory'
import {
  fixtureFetch,
  initialFixture,
} from '../../../../shared/test/craftingFixtures'
import { currencyButton } from '../../../../shared/test/workbenchQueries'
import { setLocale } from '../../../../shared/i18n/i18n'

let client: QueryClient
let fetchMock: ReturnType<typeof vi.fn<typeof fixtureFetch>>
beforeEach(() => {
  localStorage.clear()
  setLocale('en')
  useItemDraft.getState().setBase()
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  client.setQueryData(
    ['crafting', 'initial', 'solar', 82, 'manual'],
    initialFixture,
  )
  fetchMock = vi.fn(fixtureFetch)
  vi.stubGlobal('fetch', fetchMock)
})
afterEach(() => {
  client.clear()
  vi.unstubAllGlobals()
})
function show() {
  return render(
    <QueryClientProvider client={client}>
      <CraftingPage />
    </QueryClientProvider>,
  )
}
const controls = () => screen.getByRole('dialog', { name: 'Chaos repeat mode' })
const toggle = () => screen.getByRole('button', { name: 'Chaos Orb x1000' })
const slot = () =>
  screen.getByRole('button', {
    name: 'Use selected currency on the central item',
  })
const craftingCalls = () =>
  fetchMock.mock.calls.filter(
    ([url]) =>
      String(url).includes('/workbench/') &&
      !String(url).includes('/modifier-pools'),
  )

it('opens from the item, cancels without applying and restores item focus', async () => {
  show()
  const before = localStorage.getItem(historyStorageKey)
  expect(toggle()).toHaveTextContent('x1000')
  fireEvent.click(toggle())
  expect(toggle()).toHaveAttribute('aria-pressed', 'true')
  expect(screen.queryByRole('dialog')).toBeNull()
  const item = slot()
  act(() => item.focus())
  fireEvent.click(item)
  expect(
    within(controls()).getByRole('button', { name: 'Chaos Orb' }),
  ).toHaveAttribute('aria-pressed', 'true')
  fireEvent.click(
    within(controls()).getByRole('button', { name: 'Greater Chaos Orb' }),
  )
  expect(within(controls()).getByRole('button', { name: 'Use' })).toBeDisabled()
  fireEvent.change(
    within(controls()).getByRole('textbox', { name: 'Pattern' }),
    {
      target: { value: '^.+Life$' },
    },
  )
  fireEvent.click(within(controls()).getByRole('button', { name: 'Cancel' }))
  await waitFor(() => expect(item).toHaveFocus())
  expect(screen.queryByRole('dialog')).toBeNull()
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
  expect(craftingCalls()).toHaveLength(0)
  fireEvent.click(item)
  expect(
    within(controls()).getByRole('button', { name: 'Greater Chaos Orb' }),
  ).toHaveAttribute('aria-pressed', 'true')
  expect(
    within(controls()).getByRole('textbox', { name: 'Pattern' }),
  ).toHaveValue('^.+Life$')
})

it('replaces the repeat selection and sends ordinary Chaos through single crafting', async () => {
  show()
  fireEvent.click(toggle())
  fireEvent.click(currencyButton('Chaos Orb'))
  expect(toggle()).toHaveAttribute('aria-pressed', 'false')
  fireEvent.click(slot())
  await waitFor(() => expect(craftingCalls()).toHaveLength(1))
  expect(String(craftingCalls()[0]![0])).toMatch(/\/workbench\/apply$/)
  expect(screen.queryByRole('dialog')).toBeNull()
})

it('shows the reveal modal without a confirm action when the item has no hidden options', () => {
  show()
  fireEvent.click(screen.getByRole('button', { name: 'Desecrated Reveal' }))
  fireEvent.click(slot())
  const dialog = screen.getByRole('dialog', { name: 'Desecrated Reveal' })
  expect(dialog).toHaveTextContent('There are no modifiers to reveal.')
  expect(within(dialog).getAllByRole('button')).toHaveLength(1)
  fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }))
  expect(craftingCalls()).toHaveLength(0)
})
