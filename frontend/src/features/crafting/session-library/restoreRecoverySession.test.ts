import { IDBFactory } from 'fake-indexeddb'
import { afterEach, expect, it, vi } from 'vitest'
import { start } from '../session-notation/fixtures.test-support'
import * as auth from '../../account/auth'
import { decodeDocument } from '../session-history/transfer'
import {
  readSessionFile,
  exportRecoverySession,
} from '../session-history/recoveryTransfer'
import type { Film } from '../workbenchHistory'
import { IndexedFilmRepository } from './IndexedFilmRepository'
import { restoreRecoverySession } from './restoreRecoverySession'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

function fileFor(raw: string) {
  const file = new File([raw], 'renamed.json')
  return Object.assign(file, {
    text: async () => raw,
    arrayBuffer: async () => new TextEncoder().encode(raw).buffer,
  })
}

async function download(film: Film) {
  const create = vi
    .spyOn(URL, 'createObjectURL')
    .mockReturnValue('blob:recovery')
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
  expect(await exportRecoverySession(film, auth.accountScope())).toBe(true)
  return new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result))
    reader.onerror = reject
    reader.readAsText(create.mock.calls[0]![0] as Blob)
  })
}

async function downloadedFilm(film: Film) {
  const raw = await download(film)
  expect(() => decodeDocument(raw)).toThrow()
  const decoded = await readSessionFile(fileFor(raw), auth.accountScope())
  expect(decoded.recovery).toBe(true)
  const tampered = raw.replace('TRANSMUTATION', 'TRANSMUTATIOX')
  await expect(
    readSessionFile(fileFor(tampered), auth.accountScope()),
  ).rejects.toThrow()
  return decoded.document.film
}

it.each(['frames', 'bytes', 'nodes'] as const)(
  'exports and restores a conflicting film that exceeds the portable %s limit',
  async (limit) => {
    vi.stubGlobal('indexedDB', new IDBFactory())
    const original = start()
    const base = original.films[0]!
    const first = base.frames[0]!
    const last = { ...first, action: 'TRANSMUTATION' }
    const recovery: Film = {
      ...base,
      frames: [...Array(limit === 'frames' ? 2000 : 1).fill(first), last],
      ...(limit === 'bytes' ? { sourceDocument: 'x'.repeat(2_000_001) } : {}),
      ...(limit === 'nodes' ? { opaque: Array(100_001).fill(0) } : {}),
    }
    const repository = new IndexedFilmRepository()
    const other = new IndexedFilmRepository()
    try {
      await repository.load()
      await repository.save(original)
      const otherBase = await other.load()
      await other.save(
        {
          ...otherBase,
          films: [{ ...otherBase.films[0]!, title: 'Other tab' }],
        },
        otherBase,
      )
      await expect(
        repository.save({ ...original, films: [recovery] }, original),
      ).rejects.toThrow()

      expect(await downloadedFilm(recovery)).toEqual(recovery)
      const id = await restoreRecoverySession(recovery, null)
      expect(id).not.toBe(base.id)
      expect(await restoreRecoverySession(recovery, null)).toBe(id)

      const saved = await other.load()
      expect(saved.active).toBe(base.id)
      expect(saved.films).toHaveLength(2)
      expect(saved.films[0]?.title).toBe('Other tab')
      expect(saved.films[1]).toEqual({ ...recovery, id })
      expect(saved.films[1]?.frames.at(-1)).toEqual(last)
    } finally {
      await repository.close()
      await other.close()
    }
  },
)

it('rejects restoration into a different account before opening storage', async () => {
  const load = vi.spyOn(IndexedFilmRepository.prototype, 'load')
  await expect(
    restoreRecoverySession(start().films[0]!, 'previous-owner'),
  ).rejects.toThrow('ACCOUNT_CHANGED')
  expect(load).not.toHaveBeenCalled()
})

it('rejects unknown oversized files before reading their bytes', async () => {
  const file = fileFor(' '.repeat(2_000_000 + 11))
  const read = vi.spyOn(file, 'arrayBuffer')
  const text = vi.spyOn(file, 'text')
  await expect(readSessionFile(file, null)).rejects.toThrow('size')
  expect(read).not.toHaveBeenCalled()
  expect(text).not.toHaveBeenCalled()
})

it('still offers the full JSON if receipts cannot be saved', async () => {
  vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
    throw Error('quota')
  })
  vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:recovery')
  const download = vi
    .spyOn(HTMLAnchorElement.prototype, 'click')
    .mockImplementation(() => {})
  expect(
    await exportRecoverySession(start().films[0]!, auth.accountScope()),
  ).toBe(false)
  expect(download).toHaveBeenCalledOnce()
})

it('only recognizes the recovery receipt in its issuing account and browser storage', async () => {
  const owner = vi.spyOn(auth, 'accountScope').mockReturnValue('a')
  const recovery = {
    ...start().films[0]!,
    sourceDocument: 'x'.repeat(2_000_001),
  }
  const file = fileFor(await download(recovery))
  const read = vi.spyOn(file, 'arrayBuffer')
  owner.mockReturnValue('b')
  await expect(readSessionFile(file, 'b')).rejects.toThrow('size')
  expect(read).not.toHaveBeenCalled()
  owner.mockReturnValue('a')
  expect((await readSessionFile(file, 'a')).recovery).toBe(true)
  localStorage.clear()
  await expect(readSessionFile(file, 'a')).rejects.toThrow('size')
  expect(read).toHaveBeenCalledOnce()
})

it.each(['crypto', 'storage'])(
  'falls back to portable import on a %s receipt lookup failure',
  async (failure) => {
    const file = fileFor(await download(start().films[0]!))
    if (failure === 'crypto')
      vi.spyOn(crypto.subtle, 'digest').mockRejectedValue(Error('unavailable'))
    else
      vi.spyOn(Storage.prototype, 'getItem')
        .mockReturnValueOnce('1')
        .mockImplementationOnce(() => {
          throw Error('unavailable')
        })
    const parsed = await readSessionFile(file, auth.accountScope())
    expect(parsed.recovery).toBe(false)
    expect(parsed.document.film.id).toBe(start().films[0]!.id)
  },
)
