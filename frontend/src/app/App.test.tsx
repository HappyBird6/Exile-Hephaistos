import { webcrypto } from 'node:crypto'
import { navigate } from '../shared/navigation/navigation'
import { IDBFactory } from 'fake-indexeddb'
import { initialFixture } from '../shared/test/craftingFixtures'
import { concreteInitial } from '../features/crafting/workbenchApi'
import { IndexedFilmRepository } from '../features/crafting/session-library/IndexedFilmRepository'
import { emptyFilms, startFilm } from '../features/crafting/workbenchHistory'
import {
  releaseRecovery,
  retainRecovery,
  useRecoveryFilms,
} from '../features/crafting/session-library/recoveryFilms'
import { transferAcquisitionRoute } from '../features/crafting/method-search/transferAcquisitionRoute'
import { StrictMode } from 'react'
import {
  currencyButton,
  openWorkbenchPanel,
} from '../shared/test/workbenchQueries'
import {
  onlineManager,
  QueryClient,
  QueryClientProvider,
} from '@tanstack/react-query'
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import {
  afterEach,
  beforeAll,
  beforeEach,
  describe,
  expect,
  it,
  vi,
} from 'vitest'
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
  await act(() => vi.dynamicImportSettled())
  await screen.findByRole(
    'tab',
    { name: 'Crafting Workbench' },
    { timeout: 4000 },
  )
  return result
}
afterEach(() => {
  for (const entry of useRecoveryFilms.getState()) releaseRecovery(entry)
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
  // Resolve the workbench bundle once. The route itself still mounts through App and Suspense.
  beforeAll(async () => {
    await import('../features/crafting/CraftingPage')
  })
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
  it(
    'keeps the newly transferred session when favoriting the previous active session without remounting',
    { timeout: 15000 },
    async () => {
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
      await openWorkbenchPanel(screen.getByRole('tab', { name: 'History' }))
      await screen.findByRole(
        'button',
        { name: 'Select session: Active craft' },
        { timeout: 4000 },
      )
      const link = await transferAcquisitionRoute(
        { ...active.films[0]!, id: 'B', title: 'Support craft' },
        0,
        'library',
        initialFixture,
        null,
        new AbortController().signal,
      )
      await act(async () => {
        await client.refetchQueries({
          queryKey: ['workbench-history-bootstrap'],
        })
      })
      await screen.findByRole('button', {
        name: 'Select session: Support craft',
      })
      fireEvent.click(
        screen.getByRole('button', { name: /favorite: Active craft/i }),
      )
      await screen.findByRole('button', {
        name: 'Remove favorite: Active craft',
      })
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
    },
  )
  it.each([false, true])(
    'keeps the conflicting craft exportable when a transfer reloads the workspace (late failure %s)',
    async (late) => {
      vi.stubGlobal('crypto', webcrypto)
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
        const blobs: Blob[] = []
        const create = vi
          .spyOn(URL, 'createObjectURL')
          .mockImplementation((b) => {
            blobs.push(b as Blob)
            return 'blob:recovered'
          })
        const download = vi
          .spyOn(HTMLAnchorElement.prototype, 'click')
          .mockImplementation(() => {})
        const confirm = vi
          .spyOn(window, 'confirm')
          .mockReturnValueOnce(false)
          .mockReturnValueOnce(true)
        try {
          fireEvent.click(button)
          await waitFor(() => {
            expect(download).toHaveBeenCalledTimes(1)
            expect(button).toBeEnabled()
          })
          expect(
            window.dispatchEvent(
              new Event('beforeunload', { cancelable: true }),
            ),
          ).toBe(false)
          const discard = screen.getByRole('button', {
            name: 'Discard recovery copy · Original A',
          })
          fireEvent.click(discard)
          expect(confirm.mock.calls[0]?.[0]).toContain('Original A')
          fireEvent.click(
            screen.getByRole('button', { name: /Export session · Original A/ }),
          )
          await waitFor(() => expect(download).toHaveBeenCalledTimes(2))
          const read = (blob: Blob) =>
            new Promise<string>((resolve, reject) => {
              const reader = new FileReader()
              reader.onload = () => resolve(String(reader.result))
              reader.onerror = reject
              reader.readAsText(blob)
            })
          const [first, second] = await Promise.all(blobs.map(read))
          expect(JSON.parse(second!).film).toEqual(JSON.parse(first!).film)
          expect(JSON.parse(second!).film.frames.at(-1)).toMatchObject({
            action: 'TRANSMUTATION',
            state: { rarity: 'MAGIC' },
          })
          const restore = screen.getByRole('button', {
            name: 'Restore to library · Original A',
          })
          await waitFor(() => expect(restore).toBeEnabled())
          await act(async () => fireEvent.click(restore))
          await screen.findByRole(
            'button',
            {
              name: 'Select session: Original A',
            },
            { timeout: 4000 },
          )
          expect(button).toBeEnabled()
          await waitFor(() => expect(discard).toBeEnabled())
          fireEvent.click(discard)
          expect(button).not.toBeInTheDocument()
          expect(
            window.dispatchEvent(
              new Event('beforeunload', { cancelable: true }),
            ),
          ).toBe(true)
        } finally {
          create.mockRestore()
          download.mockRestore()
          confirm.mockRestore()
        }
        const db = await other.load()
        expect(db.films.find((f) => f.id === 'A')).toMatchObject({
          title: 'Other tab A',
          frames: [expect.anything()],
        })
        expect(db.films.some((f) => f.title === 'Support B')).toBe(true)
        expect(
          db.films.find((f) => f.title === 'Original A')?.frames.at(-1)?.action,
        ).toBe('TRANSMUTATION')
      } finally {
        release()
        spy.mockRestore()
        await other.close()
      }
    },
    15000,
  )
  it('exports the recovery copy while the library loads and after the read fails', async () => {
    vi.stubGlobal('indexedDB', new IDBFactory())
    const history = startFilm(
      emptyFilms(),
      concreteInitial(initialFixture),
      'recovery',
      initialFixture.rulesetIdentity,
    )
    const film = { ...history.films[0]!, title: 'Unsaved ring' }
    retainRecovery(null, film)
    let fail!: () => void
    const load = vi
      .spyOn(IndexedFilmRepository.prototype, 'load')
      .mockImplementation(
        () =>
          new Promise((_, reject) => {
            fail = () => reject(new Error('storage unavailable'))
          }),
      )
    const create = vi
      .spyOn(URL, 'createObjectURL')
      .mockReturnValue('blob:recovered')
    const download = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => {})
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
    try {
      render(
        <QueryClientProvider client={client}>
          <App />
        </QueryClientProvider>,
      )
      const button = await screen.findByRole('button', {
        name: 'Export session · Unsaved ring',
      })
      expect(screen.getByRole('status')).toHaveAttribute('aria-busy', 'true')
      fireEvent.click(button)
      await waitFor(() => {
        expect(download).toHaveBeenCalledTimes(1)
        expect(button).toBeEnabled()
      })
      await act(async () => fail())
      await screen.findByRole('button', { name: '↻' })
      act(() => onlineManager.setOnline(false))
      fireEvent.click(
        screen.getByRole('button', { name: 'Export session · Unsaved ring' }),
      )
      await waitFor(() => expect(download).toHaveBeenCalledTimes(2))
      expect(create).toHaveBeenCalledWith(expect.any(Blob))
      fireEvent.click(
        screen.getByRole('button', {
          name: 'Discard recovery copy · Unsaved ring',
        }),
      )
      expect(button).not.toBeInTheDocument()
    } finally {
      act(() => onlineManager.setOnline(true))
      load.mockRestore()
      create.mockRestore()
      download.mockRestore()
      confirm.mockRestore()
    }
  })
  it(
    'reimports the confirmed last state of a 2001-frame recovery file after the memory copy is discarded',
    { timeout: 20000 },
    async () => {
      vi.stubGlobal('crypto', webcrypto)
      vi.stubGlobal('indexedDB', new IDBFactory())
      const snapshot = startFilm(
        emptyFilms(),
        concreteInitial(initialFixture),
        'long',
        initialFixture.rulesetIdentity,
      ).films[0]!
      const first = snapshot.frames[0]!
      const last = {
        ...first,
        action: 'TRANSMUTATION',
        state: { ...first.state, rarity: 'MAGIC' as const },
      }
      const film = {
        ...snapshot,
        title: 'Long recovery',
        frames: [...Array(2000).fill(first), last],
      }
      retainRecovery(null, film)
      const create = vi
        .spyOn(URL, 'createObjectURL')
        .mockReturnValue('blob:long')
      const click = vi
        .spyOn(HTMLAnchorElement.prototype, 'click')
        .mockImplementation(() => {})
      const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
      let repo = new IndexedFilmRepository()
      try {
        const originalView = await show()
        fireEvent.click(
          screen.getByRole('button', {
            name: 'Export session · Long recovery',
          }),
        )
        await waitFor(() => expect(click).toHaveBeenCalledOnce())
        const discard = screen.getByRole('button', {
          name: 'Discard recovery copy · Long recovery',
        })
        await waitFor(() => expect(discard).toBeEnabled())
        fireEvent.click(discard)
        expect(
          screen.queryByRole('button', {
            name: 'Export session · Long recovery',
          }),
        ).toBeNull()
        const file = new File(
          [create.mock.calls[0]![0] as Blob],
          'session.json',
          { type: 'application/json' },
        )
        await openWorkbenchPanel(screen.getByRole('tab', { name: 'History' }))
        fireEvent.change(
          await screen.findByLabelText('Import session', {}, { timeout: 4000 }),
          {
            target: { files: [file] },
          },
        )
        const add = await screen.findByRole('button', {
          name: 'Add this session',
        })
        expect(
          screen.getByRole('slider', { name: 'Step 2001 / 2001' }),
        ).toHaveValue('2000')
        expect((await repo.load()).films).toHaveLength(0)
        fireEvent.click(add)
        await screen.findByRole('button', {
          name: 'Select session: Long recovery',
        })
        const stored = (await repo.load()).films[0]!
        expect(stored.frames).toHaveLength(2001)
        expect(stored.frames.at(-1)).toEqual(last)
        fireEvent.click(
          screen.getByRole('button', { name: 'Export session: Long recovery' }),
        )
        await waitFor(() => expect(click).toHaveBeenCalledTimes(2))
        const backup = new File(
          [create.mock.calls[1]![0] as Blob],
          'again.json',
        )
        const upload = async (file: File) => {
          fireEvent.change(screen.getByLabelText('Import session'), {
            target: { files: [file] },
          })
          fireEvent.click(
            await screen.findByRole(
              'button',
              { name: 'Add this session' },
              { timeout: 4000 },
            ),
          )
          await waitFor(() =>
            expect(
              screen.queryByRole('button', { name: 'Add this session' }),
            ).toBeNull(),
          )
        }

        originalView.unmount()
        await repo.close()
        client.clear()
        localStorage.clear()
        vi.stubGlobal('indexedDB', new IDBFactory())
        repo = new IndexedFilmRepository()
        expect((await repo.load()).films).toHaveLength(0)
        window.history.replaceState({}, '', '/?workbench=history')
        await show()
        await upload(backup)
        await upload(
          new File(
            [
              JSON.stringify({
                format: 'exile-session',
                version: 1,
                exportedAt: snapshot.createdAt,
                film: { ...snapshot, id: 'small' },
              }),
            ],
            'small.json',
          ),
        )
        expect(
          (await repo.load()).films.map((f) => [f.id, f.frames.length]),
        ).toEqual([
          ['long', 2001],
          ['small', 1],
        ])
      } finally {
        create.mockRestore()
        click.mockRestore()
        confirm.mockRestore()
        await repo.close()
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
    expect(screen.getAllByRole('tab')).toHaveLength(10)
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

it.each([
  '/support-test',
  '/support-test/overview',
  '/community',
  '/community/new',
  '/community/post/a1',
  '/community/post/a1/overview',
])(
  'opens the default workspace at the retired path %s',
  async (path) => {
    history.replaceState(null, '', path)
    render(
      <StrictMode>
        <QueryClientProvider client={client}>
          <App />
        </QueryClientProvider>
      </StrictMode>,
    )
    expect(
      await screen.findByRole(
        'tab',
        { name: 'Crafting Workbench' },
        { timeout: 12000 },
      ),
    ).toBeVisible()
    expect(location.pathname).toBe(path)
    expect(screen.queryByRole('tab', { name: 'Session board' })).toBeNull()
    expect(screen.queryByRole('button', { name: /log in|sign in/i })).toBeNull()
  },
  15000,
)
