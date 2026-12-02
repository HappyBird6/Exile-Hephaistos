import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen } from '@testing-library/react'
import { IDBFactory } from 'fake-indexeddb'
import { beforeAll, expect, it, vi } from 'vitest'
import { App } from '../../../app/App'
import { navigate } from '../../../shared/navigation/navigation'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import { concreteInitial } from '../workbenchApi'
import { useItemDraft } from '../draft'
import { startFilm } from '../workbenchHistory'
import { IndexedFilmRepository } from './IndexedFilmRepository'
import {
  releaseRecovery,
  retainRecovery,
  useRecoveryFilms,
} from './recoveryFilms'

vi.mock('../../account/librarySync', () => ({
  syncLibrary: async () => false,
  browserMergeStatus: async () => ({
    needed: false,
    history: { films: [] },
    bases: [],
  }),
}))

beforeAll(async () => {
  // Load the real route chunks before timing assertions about account changes.
  await Promise.all([
    import('../CraftingPage'),
    import('./SessionHistoryWorkspace'),
    import('../session-history/SessionOverviewPage'),
  ])
})

it.each(['logout', 'other tab'])(
  'isolates the open library and recovery after %s when the page stays open',
  async (change) => {
    vi.stubGlobal('indexedDB', new IDBFactory())
    let signedIn = true
    const fetch = globalThis.fetch
    vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) => {
      if (String(input) === '/api/account/me')
        return Promise.resolve(
          Response.json({
            enabled: true,
            user: signedIn
              ? { id: 'account-a', displayName: 'Player A' }
              : null,
            csrf: 'cookie',
          }),
        )
      if (String(input) === '/api/account/logout') {
        signedIn = false
        return Promise.resolve(new Response(null, { status: 204 }))
      }
      return fetch(input, init)
    })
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
      expect(
        await screen.findByRole(
          'button',
          {
            name: 'Select session: Private account record',
          },
          { timeout: 4000 },
        ),
      ).toBeVisible()
      expect(
        screen.getByRole('button', {
          name: /^Export session · Private account record$/,
        }),
      ).toBeVisible()
      expect(
        window.dispatchEvent(new Event('beforeunload', { cancelable: true })),
      ).toBe(false)
      const signedInDraft = useItemDraft.getState()
      act(() => signedInDraft.setText('Account-only clipboard text'))
      if (change === 'logout')
        fireEvent.click(screen.getByRole('button', { name: 'Log out' }))
      else {
        signedIn = false
        fireEvent(
          window,
          new StorageEvent('storage', { key: 'hephaistos.account.changed' }),
        )
      }
      expect(
        await screen.findByRole('button', {
          name: 'Select session: Guest record',
        }),
      ).toBeVisible()
      expect(
        screen.queryByRole('button', { name: /Private account record/ }),
      ).toBeNull()
      expect(useItemDraft.getState().text).not.toContain(
        'Account-only clipboard text',
      )
      act(() =>
        signedInDraft.setActiveOmens(
          ['private omen'],
          signedInDraft.baseRevision,
        ),
      )
      expect(useItemDraft.getState().activeOmens).toEqual([])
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
  },
)
