import { crc32 } from 'node:zlib'
import { createHash } from 'node:crypto'
import { scopedStorage } from '../../account/storageScope'
import { IDBFactory } from 'fake-indexeddb'
import { afterEach, expect, it, vi } from 'vitest'
import { start } from '../session-notation/fixtures.test-support'
import * as auth from '../../account/auth'
import { decodeDocument, documentFor } from '../session-history/transfer'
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
  exportRecoverySession(film, auth.accountScope())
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
  localStorage.clear()
  const decoded = await readSessionFile(fileFor(raw), auth.accountScope())
  expect(decoded.recovery).toBe(true)
  const tampered = raw.replace('TRANSMUTATION', 'TRANSMUTATIOX')
  await expect(
    readSessionFile(fileFor(tampered), auth.accountScope()),
  ).rejects.toThrow()
  return decoded.document.film
}

it('reopens a 35-day-old guest session without reading account sessions', async () => {
  const factory = new IDBFactory()
  const old = start()
  old.films[0]!.createdAt = new Date(Date.now() - 35 * 86400000).toISOString()
  const guest = new IndexedFilmRepository(localStorage, factory)
  const account = new IndexedFilmRepository(
    localStorage,
    factory,
    'private-account',
  )
  await guest.load()
  await account.load()
  await guest.save(old)
  const privateFilm = {
    ...old.films[0]!,
    id: 'private',
    title: 'Private session',
  }
  await account.save({ ...old, active: privateFilm.id, films: [privateFilm] })
  await guest.close()
  await account.close()
  const returningGuest = new IndexedFilmRepository(localStorage, factory)
  try {
    expect((await returningGuest.load()).films).toEqual(old.films)
  } finally {
    await returningGuest.close()
  }
})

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

it('exports a portable backup even when local storage is full', async () => {
  vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
    throw Error('quota')
  })
  vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:recovery')
  const download = vi
    .spyOn(HTMLAnchorElement.prototype, 'click')
    .mockImplementation(() => {})
  exportRecoverySession(start().films[0]!, auth.accountScope())
  expect(download).toHaveBeenCalledOnce()
})

function legacyDownload(film: Film) {
  const raw = JSON.stringify(documentFor(film))
  const bytes = new TextEncoder().encode(raw)
  const key = 'hephaistos.session-recovery.v1:' + bytes.length
  const storage = scopedStorage(localStorage, auth.accountScope())
  storage.setItem(key, '1')
  storage.setItem(
    key + ':' + createHash('sha256').update(bytes).digest('hex'),
    '1',
  )
  return fileFor(raw)
}

it('only recognizes a legacy recovery receipt in its issuing account and browser storage', async () => {
  const owner = vi.spyOn(auth, 'accountScope').mockReturnValue('a')
  const recovery = {
    ...start().films[0]!,
    sourceDocument: 'x'.repeat(2_000_001),
  }
  const file = legacyDownload(recovery)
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
    const file = legacyDownload(start().films[0]!)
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

it('checks the backup structure even when the file carries a matching checksum', async () => {
  const document = documentFor(start().films[0]!)
  const invalid = {
    ...document,
    film: { ...document.film, frames: [{ action: 'EXALTED', state: {} }] },
  }
  const raw = JSON.stringify({
    ...invalid,
    format: 'exile-session-backup',
    crc32: crc32(JSON.stringify(invalid)).toString(16).padStart(8, '0'),
  })
  await expect(
    readSessionFile(fileFor(raw), auth.accountScope()),
  ).rejects.toThrow('invalid')
})

it.each(['bytes', 'nodes'] as const)(
  'restores a backup beyond the old %s budget into empty storage',
  async (limit) => {
    const film = start().films[0]!
    const last = {
      ...film.frames[0]!,
      action: 'TRANSMUTATION',
      state: { ...film.frames[0]!.state, rarity: 'MAGIC' as const },
    }
    const source = {
      ...film,
      frames: [film.frames[0]!, last],
      ...(limit === 'bytes'
        ? { sourceDocument: '한'.repeat(23_000_000) }
        : { opaque: Array.from({ length: 2_000_001 }, (_, i) => i % 17) }),
    }
    const create = vi
      .spyOn(URL, 'createObjectURL')
      .mockReturnValue('blob:large')
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    exportRecoverySession(source, auth.accountScope())
    const file = new File(
      [create.mock.calls[0]![0] as Blob],
      'session.ehbackup',
    )
    if (limit === 'bytes') expect(file.size).toBeGreaterThan(64 * 1024 * 1024)
    else expect(file.size).toBeLessThan(64 * 1024 * 1024)
    localStorage.clear()
    vi.stubGlobal('indexedDB', new IDBFactory())
    const whole = vi.spyOn(file, 'text')
    const parsed = await readSessionFile(file, auth.accountScope())
    expect(whole).not.toHaveBeenCalled()
    expect(parsed.recovery).toBe(true)
    await restoreRecoverySession(parsed.document.film, null)
    const repo = new IndexedFilmRepository()
    try {
      const saved = (await repo.load()).films[0]! as typeof source
      expect(saved.frames.at(-1)).toEqual(last)
      if ('opaque' in saved) {
        expect(saved.opaque).toHaveLength(2_000_001)
        expect(saved.opaque.every((n, i) => n === i % 17)).toBe(true)
      } else expect(saved.sourceDocument === source.sourceDocument).toBe(true)
    } finally {
      await repo.close()
    }
  },
  30000,
)

it('rejects a missing final block and trailing bytes', async () => {
  const base = start().films[0]!
  const raw = await download({
    ...base,
    frames: Array(2001).fill(base.frames[0]),
  })
  for (const damaged of [raw.slice(0, -18), raw + 'x']) {
    await expect(
      readSessionFile(fileFor(damaged), auth.accountScope()),
    ).rejects.toThrow('incomplete')
  }
})
