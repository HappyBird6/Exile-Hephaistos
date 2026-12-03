import { hasModifierValues } from '../workbenchStateShape'
import {
  validateFilms,
  validPlannedSteps,
  validStepChance,
  validStoredFilm,
  projectedWhittlingOutcomes,
} from '../workbenchHistory'
import type { Film, Films } from '../workbenchHistory'

export const transferLimit = 2_000_000
export type SessionDocument = {
  format: 'exile-session'
  version: 1
  exportedAt: string
  film: Film
}
export function documentFor(film: Film): SessionDocument {
  return {
    format: 'exile-session',
    version: 1,
    exportedAt: new Date().toISOString(),
    film: structuredClone(film),
  }
}
export const backupLimit = 64 * 1024 * 1024
export const backupFormat = 'exile-session-backup'
export function decodeDocument(raw: string): SessionDocument {
  return parseDocument(raw, false).document
}

export function parseDocument(raw: string, backup: boolean) {
  if (
    new TextEncoder().encode(raw).length >
    (backup ? backupLimit : transferLimit)
  )
    throw Error('size')
  const value: unknown = JSON.parse(raw)
  let nodes = 0
  function safe(v: unknown, depth: number) {
    if (++nodes > (backup ? 2_000_000 : 100_000) || depth > 32)
      throw Error('size')
    if (Array.isArray(v)) {
      for (const child of v) safe(child, depth + 1)
    } else if (v && typeof v === 'object')
      for (const [key, child] of Object.entries(v)) {
        if (['__proto__', 'prototype', 'constructor'].includes(key))
          throw Error('unsafe')
        safe(child, depth + 1)
      }
  }
  safe(value, 0)
  const d = value as Omit<SessionDocument, 'format'> & {
    format: string
    crc32?: string
  }
  if (!backup && Array.isArray(d?.film?.frames) && d.film.frames.length > 2000)
    throw Error('size')
  validateDocument(value, backup ? backupFormat : 'exile-session')
  if (
    backup &&
    (!validStoredFilm(d.film) ||
      typeof d.crc32 !== 'string' ||
      !/^[0-9a-f]{8}$/.test(d.crc32))
  )
    throw Error('invalid')
  if (!backup) return { document: value as SessionDocument, digest: undefined }
  const { crc32, ...payload } = d
  const document: SessionDocument = { ...payload, format: 'exile-session' }
  return { document, digest: crc32 }
}
export function validateDocument<F extends string>(
  value: unknown,
  format: F,
): asserts value is Omit<SessionDocument, 'format'> & { format: F } {
  const d = value as SessionDocument
  if (
    !d ||
    d.format !== format ||
    d.version !== 1 ||
    typeof d.exportedAt !== 'string' ||
    !d.film ||
    typeof d.film.id !== 'string' ||
    !d.film.id ||
    !validPlannedSteps(d.film.plannedSteps) ||
    (d.film.projectedRouteChance !== undefined &&
      !validStepChance(d.film.projectedRouteChance)) ||
    d.film.id.length > 256 ||
    (d.film.title !== undefined && typeof d.film.title !== 'string') ||
    (d.film.rulesetIdentity !== undefined &&
      typeof d.film.rulesetIdentity !== 'string') ||
    typeof d.film.createdAt !== 'string' ||
    !Array.isArray(d.film.frames) ||
    !d.film.frames.length ||
    (d.film.sourceDocument !== undefined &&
      typeof d.film.sourceDocument !== 'string') ||
    !d.film.frames.every(
      (f) =>
        f &&
        (f.compatibilityId === undefined ||
          (typeof f.compatibilityId === 'string' &&
            f.compatibilityId.length > 0)) &&
        (f.projectedChance === undefined ||
          validStepChance(f.projectedChance)) &&
        (f.projectedOmenOutcomes === undefined ||
          projectedWhittlingOutcomes(f) !== undefined) &&
        (f.action === null || typeof f.action === 'string') &&
        f.state &&
        typeof f.state.baseItemId === 'string' &&
        ['NORMAL', 'MAGIC', 'RARE', 'UNIQUE'].includes(f.state.rarity) &&
        Number.isInteger(f.state.itemLevel) &&
        Array.isArray(f.state.implicits) &&
        f.state.implicits.every(hasModifierValues) &&
        Array.isArray(f.state.explicits) &&
        f.state.explicits.every(hasModifierValues) &&
        Array.isArray(f.state.conditions) &&
        f.state.conditions.every((c) => typeof c === 'string'),
    )
  )
    throw Error('invalid')
}

export function appendDocument(
  history: Films,
  d: SessionDocument,
  id: () => string = () => crypto.randomUUID(),
): { history: Films; id: string } {
  const added = appendFilm(history, d.film, id)
  if (added.history !== history) validateFilms(added.history)
  return added
}

// Shared identity and collision rules for imported documents and in-memory recovery.
export function appendFilm(
  history: Films,
  incoming: Film,
  id: () => string = () => crypto.randomUUID(),
): { history: Films; id: string } {
  const same = history.films.find((f) => f.id === incoming.id)
  if (same && JSON.stringify(same) === JSON.stringify(incoming))
    return { history, id: same.id }
  const previousImport = history.films.find(
    (f) =>
      history.importSources?.[f.id] === incoming.id &&
      JSON.stringify({ ...f, id: incoming.id }) === JSON.stringify(incoming),
  )
  if (previousImport) return { history, id: previousImport.id }
  const film = structuredClone(incoming)
  if (same) {
    const originalId = film.id
    do {
      film.id = id()
    } while (history.films.some((f) => f.id === film.id))
    if (
      history.importSources &&
      (typeof history.importSources !== 'object' ||
        Array.isArray(history.importSources) ||
        !Object.values(history.importSources).every(
          (v) => typeof v === 'string',
        ))
    )
      throw Error('invalid')
    const next = {
      ...history,
      importSources: { ...history.importSources, [film.id]: originalId },
      films: [...history.films, film],
    }
    return { history: next, id: film.id }
  }
  const next = { ...history, films: [...history.films, film] }
  return { history: next, id: film.id }
}
// Stop before creating a single JSON string or structured clone of a large history.
export function fitsInlineExport(film: Film) {
  let nodes = 0
  let units = 0
  function fits(value: unknown, depth: number): boolean {
    if (++nodes > 100_000 || depth > 32) return false
    if (typeof value === 'string') units += value.length
    if (units > transferLimit) return false
    if (Array.isArray(value))
      return value.every((child) => fits(child, depth + 1))
    if (value && typeof value === 'object') {
      for (const key in value) {
        if (!Object.hasOwn(value, key)) continue
        units += key.length
        if (!fits((value as Record<string, unknown>)[key], depth + 1))
          return false
      }
    }
    return true
  }
  return film.frames.length <= 2000 && fits(film, 1)
}

export function exportPortableSession(film: Film): boolean {
  if (!fitsInlineExport(film)) return false
  const raw = JSON.stringify(documentFor(film), null, 2)
  try {
    decodeDocument(raw)
  } catch (e) {
    if (e instanceof Error && e.message === 'size') return false
    throw e
  }
  saveBlob(new Blob([raw], { type: 'application/json' }), 'session.json')
  return true
}

export function saveBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
export type OverviewOrigin = 'simulation' | 'history'
export function localHistoryUrl(
  id: string,
  from: OverviewOrigin = 'history',
  section: 'library' | 'favorites' = 'library',
) {
  const query = new URLSearchParams({ from })
  if (from === 'history' && section === 'favorites')
    query.set('section', section)
  return `/history/${encodeURIComponent(id)}?${query}`
}
