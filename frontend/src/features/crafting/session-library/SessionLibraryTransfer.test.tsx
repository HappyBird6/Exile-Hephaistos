import { fireEvent, render, screen } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { concreteInitial } from '../workbenchApi'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import {
  emptyFilms,
  startFilm,
  updateFilmMetadata,
  historyStorageKey,
  LocalFilmRepository,
} from '../workbenchHistory'
import * as auth from '../../account/auth'
import {
  publishDeviceOnly,
  useDeviceOnlySessions,
} from '../../account/deviceOnlySessions'
import { SessionLibrary } from './SessionLibrary'

it('exports the selected row rather than the active session, including when storage writes are disabled', async () => {
  const state = concreteInitial(initialFixture)
  const history = updateFilmMetadata(
    startFilm(
      startFilm(emptyFilms(), state, 'one', 'fixture-ruleset'),
      state,
      'two',
      'fixture-ruleset',
    ),
    'one',
    { title: 'First' },
  )
  const first = {
    ...history.films[0]!,
    sourceDocument: 'Original\r\ntext',
    future: { kept: true },
  }
  history.films[0] = first
  new LocalFilmRepository(localStorage).save(history)
  const saved = localStorage.getItem(historyStorageKey)
  const select = vi.fn()
  function Example() {
    return (
      <>
        <SessionLibrary
          disabled
          history={history}
          onSelect={select}
          onFavoriteChange={vi.fn()}
          onDelete={vi.fn()}
        />
      </>
    )
  }
  render(<Example />)
  const button = screen.getByRole('button', { name: 'Export session: First' })
  expect(button).toBeEnabled()
  const create = vi
    .spyOn(URL, 'createObjectURL')
    .mockReturnValue('blob:session')
  const download = vi
    .spyOn(HTMLAnchorElement.prototype, 'click')
    .mockImplementation(() => {})
  fireEvent.click(button)
  expect(create).toHaveBeenCalledExactlyOnceWith(expect.any(Blob))
  expect(download.mock.contexts[0]).toHaveProperty('download', 'session.json')
  const blob = create.mock.calls[0]![0] as Blob
  create.mockRestore()
  download.mockRestore()
  const raw = await new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result))
    reader.onerror = reject
    reader.readAsText(blob)
  })
  expect(JSON.parse(raw).film).toEqual(first)
  expect(history.active).toBe('two')
  expect(select).not.toHaveBeenCalled()
  expect(localStorage.getItem(historyStorageKey)).toBe(saved)
})

it('lets the owner retry an unclassified upload rejection from the session row', () => {
  const scope = vi.spyOn(auth, 'accountScope').mockReturnValue('owner')
  const state = concreteInitial(initialFixture)
  const saved = useDeviceOnlySessions.getState()
  const listener = vi.fn()
  window.addEventListener('account-library-changed', listener)
  try {
    publishDeviceOnly('owner', [{ id: 'one' }], undefined)
    const { unmount } = render(
      <SessionLibrary
        history={startFilm(emptyFilms(), state, 'one', 'fixture-ruleset')}
        onSelect={vi.fn()}
        onFavoriteChange={vi.fn()}
        onDelete={vi.fn()}
      />,
    )
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }))
    expect(listener).toHaveBeenCalledExactlyOnceWith(
      expect.objectContaining({
        detail: { owner: 'owner', retrySessionId: 'one' },
      }),
    )
    unmount()
  } finally {
    scope.mockRestore()
    useDeviceOnlySessions.setState(saved)
    window.removeEventListener('account-library-changed', listener)
  }
})
