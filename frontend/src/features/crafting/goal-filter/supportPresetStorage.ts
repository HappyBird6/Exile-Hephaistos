import { augmentEffect } from '../socketAugments'
import type { ConcreteItem } from '../workbenchApi'
import { supportsConcreteStateShape } from '../workbenchStateShape'
import { baseIdForKey, basePolicy } from '../baseRegistry'
import { assertShape } from '../path-tree/validation'
import { isFlatRouteGoal, isOrdinaryCatalyst } from './testRouteGoal'
import type { Catalog, GoalFilter } from './types'
import type { Locale } from '../../../shared/i18n/i18n'
import { compatibilityIssues } from './catalogCompatibility'
import { presentGoalStat } from './statPresentation'
import { presentNumericStats } from './numericApi'

export type PresetStart = {
  base: string
  item: ConcreteItem
  rulesetIdentity: string
  text: string
  levelEdited: boolean
  testQualityChoice: string | null
}
export type SupportPreset = { start: PresetStart; goal: GoalFilter }
export type PresetEditor = {
  footer: HTMLElement | null
  start: PresetStart | null
  restore: (
    preset: SupportPreset,
    applyGoal: (goal: GoalFilter) => void,
  ) => Promise<void>
}

export const presetStorageName = 'hephaistos.support-presets.v1'
const namespace = (owner: string | null) =>
  presetStorageName +
  ':' +
  (owner === null ? 'guest:' : 'account:' + encodeURIComponent(owner) + ':')

export class PresetStorageUnavailable extends Error {}

function presetRequest<T>(
  mode: IDBTransactionMode,
  operation: (store: IDBObjectStore) => IDBRequest<T>,
): Promise<T> {
  if (!globalThis.indexedDB)
    return Promise.reject(new PresetStorageUnavailable())
  return new Promise((resolve, reject) => {
    const opening = indexedDB.open(presetStorageName, 1)
    opening.onupgradeneeded = () => opening.result.createObjectStore('presets')
    opening.onerror = () => reject(opening.error)
    opening.onsuccess = () => {
      const db = opening.result
      try {
        const tx = db.transaction('presets', mode)
        const request = operation(tx.objectStore('presets'))
        tx.oncomplete = () => {
          db.close()
          resolve(request.result)
        }
        tx.onabort = () => {
          db.close()
          reject(tx.error ?? request.error)
        }
      } catch (error) {
        db.close()
        reject(error)
      }
    }
  })
}

export async function listPresets(owner: string | null) {
  const scopes = owner === null ? [null] : [owner, null]
  const entries = new Map<
    string,
    { key: string; name: string; guest: boolean }
  >()
  function include(key: string) {
    for (const scope of scopes) {
      const start = namespace(scope)
      if (key.startsWith(start)) {
        entries.set(key, {
          key,
          name: key.slice(start.length),
          guest: scope === null,
        })
        break
      }
    }
  }
  for (let i = 0; i < localStorage.length; i++) {
    const key = localStorage.key(i)
    if (key) include(key)
  }
  if (globalThis.indexedDB) {
    try {
      const keys = await presetRequest('readonly', (store) =>
        store.getAllKeys(),
      )
      for (const key of keys) if (typeof key === 'string') include(key)
    } catch (error) {
      if (!entries.size) throw error
    }
  }
  return [...entries.values()].sort((a, b) => a.name.localeCompare(b.name))
}

export async function savePreset(
  owner: string | null,
  name: string,
  preset: SupportPreset,
  catalog: Catalog,
  locale: Locale,
) {
  const key = namespace(owner) + name.trim()
  if (!name.trim()) throw new Error('Unnamed preset')
  validatePreset(preset)
  const goal = currentPresetGoal(preset, catalog, locale)
  const value = JSON.stringify({ ...preset, goal })
  if (localStorage.getItem(key) !== null) return null
  try {
    await presetRequest('readwrite', (store) => store.add(value, key))
    return key
  } catch (error) {
    if (error instanceof DOMException && error.name === 'ConstraintError')
      return null
    throw error
  }
}

export async function loadPreset(
  owner: string | null,
  key: string,
): Promise<SupportPreset> {
  if (!key.startsWith(namespace(owner)) && !key.startsWith(namespace(null)))
    throw new Error('Unavailable preset')
  const legacy = localStorage.getItem(key)
  const raw: unknown =
    legacy ?? (await presetRequest('readonly', (store) => store.get(key)))
  if (typeof raw !== 'string') throw new Error('Missing preset')
  const preset = JSON.parse(raw) as SupportPreset
  validatePreset(preset)
  return preset
}

function validatePreset({ start, goal }: SupportPreset) {
  assertShape('goal', goal)
  if (
    !isFlatRouteGoal(goal) ||
    !supportsConcreteStateShape(start.item) ||
    !Array.isArray(start.item.conditions) ||
    !['NORMAL', 'MAGIC', 'RARE'].includes(start.item.rarity) ||
    typeof start.text !== 'string' ||
    typeof start.levelEdited !== 'boolean' ||
    typeof start.rulesetIdentity !== 'string' ||
    !start.rulesetIdentity ||
    typeof start.base !== 'string' ||
    typeof start.item.baseItemId !== 'string' ||
    baseIdForKey(start.base) !== start.item.baseItemId ||
    start.item.baseItemId !== goal.general.baseItemId ||
    (start.testQualityChoice !== null &&
      ((!basePolicy(start.item.baseItemId)?.maximumQualityBreach &&
        !(
          start.testQualityChoice === '' &&
          augmentEffect('Legacy_of_Serles_Grit', start.item.baseItemId)
        )) ||
        (start.testQualityChoice !== '' &&
          !isOrdinaryCatalyst(start.testQualityChoice))))
  )
    throw new Error('Invalid preset')
}

export class UnavailablePresetRows extends Error {
  constructor(readonly rows: string[]) {
    super('Unavailable goal rows')
  }
}

export function currentPresetGoal(
  { goal, start }: SupportPreset,
  catalog: Catalog,
  locale: Locale,
): GoalFilter {
  const item = start.item
  if (
    catalog.context.snapshotId !== item.snapshotId ||
    catalog.context.baseItemId !== item.baseItemId ||
    catalog.context.itemLevel !== item.itemLevel
  )
    throw new Error('Incompatible goal catalog')
  const issues =
    goal.catalogVersion === catalog.catalogVersion
      ? []
      : compatibilityIssues(goal, catalog)
  const incompatible = new Set(issues.map((issue) => issue.path))
  const present = presentNumericStats(item, catalog)
  const rows: string[] = []
  goal.groups.forEach((group, index) => {
    group.entries.forEach((entry, i) => {
      const stat = catalog.stats.find((s) => s.statId === entry.statId)
      if (
        !stat ||
        stat.kind !== 'EXPLICIT' ||
        stat.unit !== entry.unit ||
        stat.support.evaluation !== 'SUPPORTED' ||
        (!stat.eligible && !present.has(entry.statId)) ||
        incompatible.has(`/goal/groups/${index}/entries/${i}`)
      )
        rows.push(
          `${i + 1} · ${stat ? presentGoalStat(stat, catalog, locale).label : entry.statId}`,
        )
    })
  })
  if (rows.length) throw new UnavailablePresetRows(rows)
  if (issues.length) throw new Error('Incompatible goal')
  return { ...goal, catalogVersion: catalog.catalogVersion }
}
