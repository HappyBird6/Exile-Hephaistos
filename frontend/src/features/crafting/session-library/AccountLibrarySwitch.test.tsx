import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render, screen, within } from '@testing-library/react'
import { IDBFactory } from 'fake-indexeddb'
import { beforeAll, expect, it, vi } from 'vitest'
import { App } from '../../../app/App'
import { navigate } from '../../../shared/navigation/navigation'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import { concreteInitial } from '../workbenchApi'
import { startFilm } from '../workbenchHistory'
import { IndexedFilmRepository } from './IndexedFilmRepository'
import {
  releaseRecovery,
  retainRecovery,
  useRecoveryFilms,
} from './recoveryFilms'

beforeAll(async () => {
  // Load the real route chunks before timing assertions about account changes.
  await Promise.all([
    import('../CraftingPage'),
    import('./SessionHistoryWorkspace'),
    import('../session-history/SessionOverviewPage'),
  ])
})

it('ignores an existing account session and opens only guest records', async () => {
  vi.stubGlobal('indexedDB', new IDBFactory())
  const fetch = globalThis.fetch
  const requests = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
    if (String(input) === '/api/account/me')
      return Promise.resolve(
        Response.json({
          enabled: true,
          user: { id: 'account-a', displayName: 'Player A' },
          csrf: 'previous-cookie',
        }),
      )
    return fetch(input, init)
  })
  vi.stubGlobal('fetch', requests)
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  for (const owner of ['account-a', null]) {
    const repo = new IndexedFilmRepository(localStorage, indexedDB, owner)
    const history = startFilm(
      await repo.load(),
      concreteInitial(initialFixture),
      'same-id',
      initialFixture.rulesetIdentity,
    )
    const film = history.films[0]!
    film.title = owner ? 'Private account record' : 'Guest record'
    if (owner) {
      retainRecovery(owner, film)
      client.setQueryData(['session-overview', owner, film.id], film)
    }
    await repo.save(history)
    await repo.close()
  }
  window.history.replaceState({}, '', '/?workbench=history')
  const view = render(
    <QueryClientProvider client={client}>
      <App />
    </QueryClientProvider>,
  )
  try {
    const panel = await screen.findByRole('tabpanel', { name: 'History' })
    expect(
      await within(panel).findByRole('button', {
        name: 'Select session: Guest record',
      }),
    ).toBeVisible()
    expect(
      screen.queryByRole('button', {
        name: /Private account record|Log out|Log in/,
      }),
    ).toBeNull()
    expect(
      requests.mock.calls.some(([input]) =>
        String(input).startsWith('/api/account/'),
      ),
    ).toBe(false)
    act(() => navigate('/history/same-id'))
    expect(
      await screen.findByRole('heading', { name: 'Guest record' }),
    ).toBeVisible()
    expect(screen.queryByText('Private account record')).toBeNull()
  } finally {
    view.unmount()
    client.clear()
    useRecoveryFilms.getState().forEach(releaseRecovery)
    vi.unstubAllGlobals()
    window.history.replaceState({}, '', '/')
  }
}, 15000)
