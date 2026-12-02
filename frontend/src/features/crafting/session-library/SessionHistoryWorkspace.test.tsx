import { navigate } from '../../../shared/navigation/navigation'
import { act } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { CurrencyPriceContext } from '../currency-prices/context'
import {
  fireEvent,
  render as renderUI,
  screen,
  within,
  waitFor,
} from '@testing-library/react'
import { useState } from 'react'
import { afterEach, expect, it, vi } from 'vitest'
import { setLocale } from '../../../shared/i18n/i18n'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import { concreteInitial } from '../workbenchApi'
import { appendDocument, documentFor } from '../session-history/transfer'
import {
  deleteFilm,
  emptyFilms,
  startFilm,
  undoFilmDeletion,
  updateFilmMetadata,
} from '../workbenchHistory'
import type { Film, FilmDeletion, Frame } from '../workbenchHistory'
import { SessionHistoryWorkspace } from './SessionHistoryWorkspace'
import { sessionLibraryMessages } from './sessionLibraryMessages'

const clients: QueryClient[] = []
afterEach(() => {
  clients.forEach((c) => c.clear())
  clients.length = 0
})
function render(ui: ReactNode) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  clients.push(client)
  return renderUI(ui, {
    wrapper: ({ children }) => (
      <QueryClientProvider client={client}>{children}</QueryClientProvider>
    ),
  })
}

vi.mock('../session-history/HistoryCard', () => ({
  HistoryCard: ({ film, frame }: { film: Film; frame: Frame }) => (
    <output aria-label="previewed frame">
      {film.id}:{film.frames.indexOf(frame)}
    </output>
  ),
}))
function fixtureHistory() {
  const state = concreteInitial(initialFixture)
  const history = updateFilmMetadata(
    startFilm(
      startFilm(
        startFilm(emptyFilms(), state, 'one', 'fixture'),
        state,
        'two',
        'fixture',
      ),
      state,
      'three',
      'fixture',
    ),
    'two',
    { title: 'Loved', favorite: true },
  )
  history.films[1]!.frames.push({
    ...history.films[1]!.frames[0]!,
    state: { ...state, rarity: 'RARE' },
  })
  return {
    ...history,
    films: history.films.map((film) => {
      const legacy = { ...film }
      delete legacy.sessionNumber
      return legacy
    }),
  }
}
function Example({ conditional = false }: { conditional?: boolean } = {}) {
  const [history, setHistory] = useState(() => {
    const initial = fixtureHistory()
    if (conditional)
      initial.films[1]!.projectedRouteChance = {
        probability: 0.4,
        assumesEligibleReveal: true,
      }
    return initial
  })
  const [expiresAt] = useState(() => Date.now() + 60000)
  const [deletion, setDeletion] = useState<FilmDeletion | null>(null)
  return (
    <>
      <output aria-label="active session">
        {history.active}:{history.cursor}
      </output>
      <SessionHistoryWorkspace
        history={history}
        onContinue={(id) =>
          setHistory({
            ...history,
            active: id,
            cursor: history.films.find((f) => f.id === id)!.frames.length - 1,
          })
        }
        onImport={(document) => {
          const added = appendDocument(history, document)
          setHistory(added.history)
          return added.id
        }}
        onRename={(id, title) => {
          setHistory(updateFilmMetadata(history, id, { title }))
          return true
        }}
        onFavoriteChange={(id, favorite) =>
          setHistory(updateFilmMetadata(history, id, { favorite }))
        }
        onDelete={(id) => {
          const result = deleteFilm(history, id)
          if (result) {
            setHistory(result.history)
            setDeletion(result.deletion)
          }
        }}
        {...(deletion
          ? {
              undo: {
                title: deletion.film.title ?? '',
                expiresAt,
                onUndo: () => {
                  setHistory(undoFilmDeletion(history, deletion))
                  setDeletion(null)
                },
              },
            }
          : {})}
      />
    </>
  )
}
it('previews the final frame without changing the active session until Continue', () => {
  setLocale('en')
  render(<Example />)
  const before = localStorage.getItem('hephaistos.workbench.films.v1')
  fireEvent.click(screen.getByRole('button', { name: 'Select session: Loved' }))
  expect(screen.getByLabelText('previewed frame')).toHaveTextContent('two:1')
  expect(screen.getByLabelText('active session')).toHaveTextContent('three:0')
  expect(localStorage.getItem('hephaistos.workbench.films.v1')).toBe(before)
  fireEvent.click(
    screen.getByRole('button', { name: 'Continue in simulation' }),
  )
  expect(screen.getByLabelText('active session')).toHaveTextContent('two:1')
})
it('filters favorites with legacy numbers and preserves rename, delete and Undo', () => {
  setLocale('en')
  render(<Example />)
  const nav = within(
    screen.getByRole('navigation', {
      name: sessionLibraryMessages.en.navigation,
    }),
  )
  fireEvent.click(nav.getByRole('button', { name: 'Favorites' }))
  expect(screen.getAllByRole('article')).toHaveLength(1)
  fireEvent.click(screen.getByRole('button', { name: 'Rename: Loved' }))
  const editor = screen.getByRole('textbox')
  editor.textContent = 'Renamed'
  fireEvent.keyDown(editor, { key: 'Enter' })
  fireEvent.click(screen.getByRole('button', { name: 'Delete: Renamed' }))
  expect(screen.getByText('No favorite crafting sessions yet.')).toBeVisible()
  expect(document.querySelector('.wb-history-preview')).toBeNull()
  fireEvent.click(
    screen.getByRole('button', { name: 'Undo deletion: Renamed' }),
  )
  expect(screen.getByRole('article', { name: 'Renamed' })).toBeVisible()
  expect(document.querySelector('.wb-history-preview')).toBeVisible()
  expect(screen.getByLabelText('active session')).toHaveTextContent('three:0')
  fireEvent.click(
    screen.getByRole('button', { name: 'Remove favorite: Renamed' }),
  )
  expect(screen.queryByRole('article')).not.toBeInTheDocument()
  expect(document.querySelector('.wb-history-preview')).toBeNull()
  fireEvent.click(nav.getByRole('button', { name: 'Sessions' }))
  expect(screen.getAllByRole('article')).toHaveLength(3)
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
})
it('imports into the library preview while retaining the active simulation', async () => {
  setLocale('en')
  render(<Example />)
  const film = {
    ...fixtureHistory().films[0]!,
    id: 'imported',
    title: 'Imported',
  }
  const raw = JSON.stringify(documentFor(film))
  const file = new File([raw], 'session.json', { type: 'application/json' })
  Object.defineProperty(file, 'text', { value: async () => raw })
  fireEvent.change(screen.getByLabelText('Import session'), {
    target: { files: [file] },
  })
  fireEvent.click(
    await screen.findByRole('button', { name: 'Add this session' }),
  )
  await waitFor(() =>
    expect(screen.getByLabelText('previewed frame')).toHaveTextContent(
      'imported:0',
    ),
  )
  expect(screen.getByLabelText('active session')).toHaveTextContent('three:0')
})
it.each(Object.entries(sessionLibraryMessages))(
  'shows emoji and visible navigation labels in %s',
  (locale, messages) => {
    setLocale(locale as keyof typeof sessionLibraryMessages)
    render(<Example />)
    const nav = within(
      screen.getByRole('navigation', { name: messages.navigation }),
    )
    expect(
      nav.getByRole('button', { name: messages.library }),
    ).toHaveTextContent('🕘')
    expect(
      nav.getByRole('button', { name: messages.favorites }),
    ).toHaveTextContent('⭐')
    fireEvent.click(nav.getByRole('button', { name: messages.favorites }))
    expect(
      nav.getByRole('button', { name: messages.favorites }),
    ).toHaveAttribute('aria-current', 'page')
    expect(screen.getAllByRole('article')).toHaveLength(1)
  },
)

it('previews the selected session total independently from the active simulation cursor', () => {
  const history = fixtureHistory()
  history.active = 'one'
  history.cursor = 0
  const selected = history.films.find((film) => film.id === 'two')!
  selected.frames = [
    selected.frames[0]!,
    ...['EXALTED', 'EXALTED'].map((action) => ({
      state: selected.frames[0]!.state,
      action,
      manual: { rulesetIdentity: 'fixture', action, consumedOmens: [] },
    })),
  ]
  const market = {
    data: {
      snapshot: {
        league: 'Current League',
        updatedAt: '2026-11-09T06:00:00Z',
        exaltedPerDivine: 500,
        prices: {
          'Exalted Orb': { name: 'Exalted Orb', divine: 0.002, exalted: 1 },
        },
      },
      nextRefreshAllowedAt: '2026-11-09T06:05:00Z',
      unavailable: false,
      stale: false,
    },
    pending: false,
    refreshing: false,
    error: false,
    refresh: () => {},
  }
  render(
    <CurrencyPriceContext.Provider value={market}>
      <SessionHistoryWorkspace
        history={history}
        onContinue={vi.fn()}
        onImport={vi.fn()}
        onRename={vi.fn()}
        onFavoriteChange={vi.fn()}
        onDelete={vi.fn()}
      />
    </CurrencyPriceContext.Provider>,
  )
  fireEvent.click(screen.getByRole('button', { name: 'Select session: Loved' }))
  const cost = document.querySelector(
    '.wb-history-preview .crafting-cost-line',
  )!
  expect(
    within(cost as HTMLElement).getByLabelText('2 Exalted Orb'),
  ).toBeVisible()
  expect(history.active).toBe('one')
  expect(history.cursor).toBe(0)
})

it('paginates both lists in groups of ten and clamps the page after deletion', () => {
  setLocale('en')
  const source = fixtureHistory().films[0]!
  const films = Array.from({ length: 21 }, (_, i) => ({
    ...source,
    id: `page-${i}`,
    title: `Session ${i}`,
    favorite: true,
  }))
  const props = {
    history: { ...emptyFilms(), films },
    onContinue: vi.fn(),
    onImport: vi.fn(),
    onRename: vi.fn(),
    onFavoriteChange: vi.fn(),
    onDelete: vi.fn(),
  }
  const { rerender } = render(<SessionHistoryWorkspace {...props} />)
  expect(screen.getAllByRole('article')).toHaveLength(10)
  fireEvent.click(screen.getByRole('button', { name: '3' }))
  expect(screen.getAllByRole('article')).toHaveLength(1)
  rerender(
    <SessionHistoryWorkspace
      {...props}
      history={{ ...props.history, films: films.slice(0, 20) }}
    />,
  )
  expect(screen.getByRole('button', { name: '2' })).toHaveAttribute(
    'aria-current',
    'page',
  )
  expect(screen.getAllByRole('article')).toHaveLength(10)
  fireEvent.click(screen.getByRole('button', { name: 'Favorites' }))
  expect(screen.getByRole('button', { name: '1' })).toHaveAttribute(
    'aria-current',
    'page',
  )
  fireEvent.click(screen.getByRole('button', { name: 'Next page' }))
  expect(screen.getAllByRole('article')).toHaveLength(10)
  expect(
    document.querySelector('.wb-session-card__actions')?.textContent,
  ).not.toContain('Save base favorite')
})

it('explains the eligible reveal condition only in the saved conditional session', () => {
  setLocale('en')
  render(<Example conditional />)
  expect(screen.queryByText('Calculation rules')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Select session: Loved' }))
  fireEvent.click(screen.getByText('Calculation rules'))
  expect(
    screen.getByText('assumes an eligible desecration target is revealed'),
  ).toBeVisible()
})

it('follows a pending session link to its sorted page after the transfer arrives', () => {
  setLocale('en')
  const h = fixtureHistory()
  const films = Array.from({ length: 21 }, (_, i) => ({
    ...h.films[0]!,
    id: String(i),
    sessionNumber: i + 1,
    title: 'Session ' + i,
    favorite: i === 20,
  }))
  const resume = vi.fn()
  const props = {
    history: { ...h, films: films.slice(1) },
    onContinue: resume,
    onImport: vi.fn(),
    onRename: vi.fn(),
    onDelete: vi.fn(),
    onFavoriteChange: vi.fn(),
  }
  const { rerender } = render(<SessionHistoryWorkspace {...props} />)
  fireEvent.click(screen.getByRole('button', { name: 'Favorites' }))
  act(() => navigate('/?workbench=history&session=0'))
  expect(
    screen.queryByRole('button', { name: 'Continue in simulation' }),
  ).toBeNull()
  rerender(<SessionHistoryWorkspace {...props} history={{ ...h, films }} />)
  expect(screen.getByRole('button', { name: '3' })).toHaveAttribute(
    'aria-current',
    'page',
  )
  fireEvent.click(
    screen.getByRole('button', { name: 'Continue in simulation' }),
  )
  expect(resume).toHaveBeenCalledWith('0')
  fireEvent.click(screen.getByRole('button', { name: '1' }))
  expect(screen.getByRole('button', { name: '1' })).toHaveAttribute(
    'aria-current',
    'page',
  )
})
