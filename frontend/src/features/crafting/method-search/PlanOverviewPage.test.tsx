import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { setLocale } from '../../../shared/i18n/i18n'
import { automaticApi } from './automaticApi'
import type { Selection } from './supportStorage'
import { PlanOverviewPage } from './PlanOverviewPage'

vi.mock('./automaticApi', () => ({ automaticApi: { get: vi.fn() } }))
vi.mock('../currency-prices/useCurrencyPrices', () => ({
  useCurrencyPrices: () => ({}),
}))
vi.mock('./RankedCraftingSessions', () => ({
  SessionSteps: ({
    route,
    allowStart,
  }: {
    route: Selection[]
    allowStart: boolean
  }) => (
    <p>
      {route.map(({ method, target }) => method + ':' + target).join(', ')}{' '}
      {allowStart ? 'editable' : 'read-only'}
    </p>
  ),
}))

afterEach(() => window.history.replaceState(null, '', '/'))

it('opens a bookmarked archived policy with a fresh query cache', async () => {
  await setLocale('en')
  const plan = '232230e9-ac8e-36e3-aa7b-4eeba99e6e7d'
  const params = new URLSearchParams({
    rules: 'archived-rules',
    plan,
    path: JSON.stringify([
      ['CHECKPOINT', 2],
      ['GOAL', 4],
    ]),
  })
  window.history.replaceState(null, '', '/support/overview/job?' + params)
  const get = vi.mocked(automaticApi.get)
  get.mockResolvedValue({
    reason: 'LEGACY_READ_ONLY',
    methods: [
      { id: 'start', source: 0 },
      { id: 'finish', source: 2 },
    ],
    candidates: [
      { id: 'other', cycles: 100, decisions: [{ node: 0, method: 'start' }] },
      {
        id: plan,
        cycles: 100,
        decisions: [
          { node: 0, method: 'start' },
          { node: 2, method: 'finish' },
        ],
      },
    ],
  } as Awaited<ReturnType<typeof automaticApi.get>>)
  render(
    <QueryClientProvider client={new QueryClient()}>
      <PlanOverviewPage id="job" />
    </QueryClientProvider>,
  )
  expect(await screen.findByText('start:2, finish:4 read-only')).toBeVisible()
  expect(get).toHaveBeenCalledWith(
    'job',
    'archived-rules',
    expect.any(AbortSignal),
  )
})
