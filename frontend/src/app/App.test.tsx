import { navigate } from '../shared/navigation/navigation'
import { IDBFactory } from 'fake-indexeddb'
import { initialFixture } from '../shared/test/craftingFixtures'
import { concreteInitial } from '../features/crafting/workbenchApi'
import { IndexedFilmRepository } from '../features/crafting/session-library/IndexedFilmRepository'
import { startFilm } from '../features/crafting/workbenchHistory'
import { transferAcquisitionRoute } from '../features/crafting/method-search/transferAcquisitionRoute'
import { StrictMode } from 'react'
import { currencyButton } from '../shared/test/workbenchQueries'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { App } from './App'
import { useItemDraft } from '../features/crafting/draft'
import { locales, setLocale } from '../shared/i18n/i18n'

const client = new QueryClient({
  defaultOptions: { mutations: { retry: false } },
})
async function show() {
  const result = render(
    <QueryClientProvider client={client}>
      <App />
    </QueryClientProvider>,
  )
  // The first route loads its code and locale chunks asynchronously.
  await screen.findByRole(
    'tab',
    { name: 'Crafting Workbench' },
    { timeout: 4000 },
  )
  return result
}
afterEach(() => {
  client.clear()
  vi.unstubAllGlobals()
})

describe('Admin page', async () => {
  it.each(['/admin', '/admin/crawling'])(
    'opens %s without credentials or a server request',
    async (path) => {
      const fetch = vi.fn()
      vi.stubGlobal('fetch', fetch)
      window.history.replaceState({}, '', path)
      render(
        <QueryClientProvider client={client}>
          <App />
        </QueryClientProvider>,
      )
      expect(
        await screen.findByRole('heading', { name: 'Dashboard' }),
      ).toBeVisible()
      expect(
        screen.getByRole('link', { name: 'EXILE HEPHAISTOS' }),
      ).toHaveAttribute('href', '/')
      expect(screen.getByLabelText('Password')).toHaveAttribute(
        'type',
        'password',
      )
      expect(window.location.pathname).toBe('/admin')
      expect(fetch).not.toHaveBeenCalled()
    },
  )
})

describe('Crafting workbench', async () => {
  beforeEach(() => {
    useItemDraft.getState().setBase()
    window.history.replaceState({}, '', '/')
  })
  it('falls back from a saved explorer workspace without mounting or requesting it', async () => {
    const fetch = vi.fn(globalThis.fetch)
    vi.stubGlobal('fetch', fetch)
    localStorage.setItem(
      'hephaistos.support.v1:workspace',
      JSON.stringify({
        version: 1,
        savedAt: Date.now(),
        data: 'explorer',
      }),
    )
    await show()
    expect(
      screen.getByRole('tab', { name: 'Crafting Workbench' }),
    ).toHaveAttribute('aria-selected', 'true')
    expect(screen.queryByRole('tab', { name: 'State explorer' })).toBeNull()
    expect(document.getElementById('panel-explorer')).toBeNull()
    expect(
      vi
        .mocked(fetch)
        .mock.calls.some(([url]) =>
          /\/(explore|transitions)$/.test(String(url)),
        ),
    ).toBe(false)
  })
  it('keeps the newly transferred session when favoriting the previous active session without remounting', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory())
    const repo = new IndexedFilmRepository()
    const active = startFilm(
      await repo.load(),
      concreteInitial(initialFixture),
      'A',
      initialFixture.rulesetIdentity,
    )
    active.films[0]!.title = 'Active craft'
    await repo.save(active)
    await show()
    fireEvent.click(screen.getByRole('tab', { name: 'History' }))
    await screen.findByRole('button', { name: 'Select session: Active craft' })
    const link = await transferAcquisitionRoute(
      { ...active.films[0]!, id: 'B', title: 'Support craft' },
      0,
      'library',
      initialFixture,
      null,
      new AbortController().signal,
    )
    await act(async () => {
      await client.refetchQueries({ queryKey: ['workbench-history-bootstrap'] })
    })
    await screen.findByRole('button', { name: 'Select session: Support craft' })
    fireEvent.click(
      screen.getByRole('button', { name: /favorite: Active craft/i }),
    )
    await screen.findByRole('button', { name: 'Remove favorite: Active craft' })
    const reopened = await new IndexedFilmRepository().load()
    expect(reopened.active).toBe('A')
    expect(reopened.cursor).toBe(active.cursor)
    expect(reopened.films.find((f) => f.id === 'A')?.favorite).toBe(true)
    expect(
      reopened.films.some(
        (f) =>
          f.id === new URL(link, location.origin).searchParams.get('session'),
      ),
    ).toBe(true)
  })
  it.each([false, true])(
    'keeps the conflicting craft exportable when a transfer reloads the workspace (late failure %s)',
    async (late) => {
      vi.stubGlobal('indexedDB', new IDBFactory())
      const other = new IndexedFilmRepository()
      const a = startFilm(
        await other.load(),
        concreteInitial(initialFixture),
        'A',
        initialFixture.rulesetIdentity,
      )
      a.films[0]!.title = 'Original A'
      await other.save(a)
      await show()
      await screen.findByRole('button', {
        name: 'Use selected currency on the central item',
      })
      await other.save({
        ...a,
        films: [{ ...a.films[0]!, title: 'Other tab A' }],
      })
      const save = IndexedFilmRepository.prototype.save
      let release!: () => void
      const hold = new Promise<void>((r) => {
        release = r
      })
      let conflict = false
      const spy = vi
        .spyOn(IndexedFilmRepository.prototype, 'save')
        .mockImplementationOnce(async function (
          this: IndexedFilmRepository,
          ...args: Parameters<typeof save>
        ) {
          try {
            await save.apply(this, args)
          } catch (error) {
            conflict = true
            if (late) await hold
            throw error
          }
        })
      try {
        fireEvent.contextMenu(currencyButton('Orb of Transmutation'))
        fireEvent.click(
          screen.getByRole('button', {
            name: 'Use selected currency on the central item',
          }),
        )
        await waitFor(() => expect(conflict).toBe(true))
        const link = await transferAcquisitionRoute(
          { ...a.films[0]!, id: 'B', title: 'Support B' },
          0,
          'library',
          initialFixture,
          null,
          new AbortController().signal,
        )
        if (late) {
          const checkpoint = await other.load()
          await other.save({
            ...checkpoint,
            active: checkpoint.films.find((f) => f.title === 'Support B')!.id,
          })
        }
        await act(async () => {
          navigate(link)
          await client.refetchQueries({
            queryKey: ['workbench-history-bootstrap'],
          })
          release()
        })
        const button = await screen.findByRole('button', {
          name: /Export session · Original A/,
        })
        let blob: Blob | undefined
        const previous = URL.createObjectURL
        URL.createObjectURL = (b) => {
          blob = b as Blob
          return 'blob:recovered'
        }
        try {
          fireEvent.click(button)
        } finally {
          URL.createObjectURL = previous
        }
        const json = await new Promise<string>((resolve) => {
          const reader = new FileReader()
          reader.onload = () => resolve(String(reader.result))
          reader.readAsText(blob!)
        })
        expect(JSON.parse(json).film.frames.at(-1)).toMatchObject({
          action: 'TRANSMUTATION',
          state: { rarity: 'MAGIC' },
        })
        const db = await other.load()
        expect(db.films.find((f) => f.id === 'A')).toMatchObject({
          title: 'Other tab A',
          frames: [expect.anything()],
        })
        expect(db.films.some((f) => f.title === 'Support B')).toBe(true)
      } finally {
        release()
        spy.mockRestore()
        await other.close()
      }
    },
  )
  it('shows the reduced Currency tab', async () => {
    await show()
    expect(document.querySelector('.craft-header .workspace-nav')).toBe(
      document.querySelector('.workspace-nav'),
    )
    expect(document.querySelector('.craft-page > .workspace-nav')).toBeNull()
    expect(document.querySelector('.craft-title')).toBeNull()
    expect(document.querySelector('.workbench-tabs')).toBeNull()
    expect(
      screen.queryByRole('checkbox', { name: 'Show tooltips' }),
    ).not.toBeInTheDocument()
    fireEvent.pointerOver(currencyButton('Chaos Orb'))
    expect(screen.queryByRole('tooltip')).toBeNull()
    fireEvent.focusIn(currencyButton('Chaos Orb'))
    expect(
      document.querySelector('.workbench-feedback-region'),
    ).toContainElement(screen.getByRole('tooltip'))
    expect(screen.getByRole('tooltip')).toHaveTextContent('Chaos Orb')
    expect(
      screen.queryByRole('button', { name: 'Scroll of Wisdom' }),
    ).not.toBeInTheDocument()
    expect(screen.getAllByRole('tab')).toHaveLength(11)
    expect(
      screen.getByRole('tab', { name: 'Crafting Workbench' }),
    ).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('tab', { name: 'History' })).toHaveAttribute(
      'aria-selected',
      'false',
    )
    expect(
      screen.getByRole('tab', { name: 'Crafting Workbench' }),
    ).toHaveAttribute('aria-selected', 'true')
    expect(
      screen.queryByRole('heading', { name: 'Current state' }),
    ).not.toBeInTheDocument()
  })
  it('navigates top-level workspaces and closes the picker while preserving simulation input', async () => {
    await show()
    const nav = document.querySelector('.workspace-nav')!
    const tabs = [...nav.querySelectorAll<HTMLButtonElement>('[role="tab"]')]
    expect(tabs.map((tab) => tab.textContent)).toEqual([
      'Crafting Workbench',
      'Craft Support',
      'History',
      'Session board',
    ])
    const base = screen.getByRole('button', { name: 'Select base' })
    await act(async () => {
      fireEvent.click(base)
    })
    await act(async () => {
      fireEvent.click(tabs[2]!)
    })
    tabs[2]!.focus()
    expect(tabs[2]).toHaveFocus()
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(document.getElementById('workbench-panel-history')).toBeVisible()
    fireEvent.keyDown(tabs[2]!, { key: 'Home' })
    expect(tabs[0]).toHaveFocus()
    expect(base).toBeVisible()
    fireEvent.keyDown(tabs[0]!, { key: 'ArrowRight' })
    expect(tabs[1]).toHaveFocus()
    fireEvent.keyDown(tabs[1]!, { key: 'Home' })
    expect(tabs[0]).toHaveFocus()
    expect(useItemDraft.getState().baseItemLevel).toBe(82)
  })
  it('preserves the item after a use request and clears selection with Escape', async () => {
    await show()
    const currency = currencyButton('Orb of Transmutation')
    fireEvent.contextMenu(currency, { clientX: 30, clientY: 40 })
    expect(currency).toHaveAttribute('aria-pressed', 'true')
    await act(async () => {
      fireEvent.click(
        screen.getByRole('button', {
          name: 'Use selected currency on the central item',
        }),
      )
    })
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )

    expect(useItemDraft.getState().source).toBe('base')
    fireEvent.keyDown(window, { key: 'Escape' })
    expect(currency).toHaveAttribute('aria-pressed', 'false')
    await act(async () => {
      fireEvent.click(screen.getByRole('tab', { name: 'Crafting Workbench' }))
    })
    await act(async () => {
      fireEvent.click(
        screen.getByRole('button', {
          name: 'Use selected currency on the central item',
        }),
      )
    })
    expect(
      document.querySelector('.craft-page > .sr-only[role="status"]'),
    ).toHaveTextContent('Select a currency from the stash first')
  })
  it('renders currency images and toggles selection', async () => {
    await show()
    const currency = currencyButton("Hinekora's Lock")
    await act(async () => {
      fireEvent.click(currency)
    })
    expect(currency).toHaveAttribute('aria-pressed', 'true')
    expect(currency.querySelector('img')).toHaveAttribute(
      'src',
      '/assets/currency/HinekorasLock.webp',
    )
    expect(currency.querySelector('img')).toHaveAttribute(
      'src',
      '/assets/currency/HinekorasLock.webp',
    )
    fireEvent.keyDown(window, { key: 'Escape' })
    expect(currency).toHaveAttribute('aria-pressed', 'false')
  })
  it('shows fallback for failed slot and cursor images', async () => {
    await show()
    const currency = currencyButton("Hinekora's Lock")
    fireEvent.contextMenu(currency, { clientX: 30, clientY: 40 })
    const slotImage = currency.querySelector('img')
    const cursorImage = document.querySelector('.currency-cursor img')
    expect(slotImage).not.toBeNull()
    expect(cursorImage).not.toBeNull()
    if (!slotImage || !cursorImage)
      throw new Error('Expected slot and cursor images')
    fireEvent.error(slotImage)
    fireEvent.error(cursorImage)
    expect(currency.querySelector('img')).toBeNull()
    expect(currency).toHaveTextContent('Image unavailable')
    expect(document.querySelector('.currency-cursor')).toHaveTextContent(
      'Image unavailable',
    )
  })
})

it.each(locales)(
  'sets the document language on a direct overview load in %s',
  (locale) => {
    const previous = location.pathname + location.search
    setLocale(locale)
    document.documentElement.lang = 'ko'
    window.history.replaceState({}, '', '/history/missing?from=simulation')
    const view = render(
      <QueryClientProvider client={client}>
        <App />
      </QueryClientProvider>,
    )
    expect(document.documentElement.lang).toBe(locale)
    expect(
      screen.queryByRole('button', { name: /English|한국어|Español/ }),
    ).toBeNull()
    view.unmount()
    window.history.replaceState({}, '', previous)
  },
)

it('preserves the old overview destination through StrictMode effects', async () => {
  history.replaceState(null, '', '/support-test/overview?route=2&grades=3#item')
  render(
    <StrictMode>
      <QueryClientProvider client={client}>
        <App />
      </QueryClientProvider>
    </StrictMode>,
  )
  await waitFor(() =>
    expect(location.pathname + location.search + location.hash).toBe(
      '/support/overview?route=2&grades=3#item',
    ),
  )
})
