import type { ConcreteItem } from '../workbenchApi'
import type { CreateRequest } from '../path-tree'
import { assertShape } from '../path-tree/validation'
import { hasImplicitGoal, readSupport } from '../method-search/supportStorage'
import { hasActiveTotalGoal } from './types'
import { qualityShape } from '../catalystQuality'
import { baseIdForKey } from '../baseRegistry'
import { isFlatRouteGoal, isOrdinaryCatalyst } from './testRouteGoal'
import { observationsShape } from '../itemObservations'
export type SavedStart = {
  testQualityChoice?: string | null
  base: string
  text: string
  item: ConcreteItem | null
  rulesetIdentity: string | null
  textEditSource?: {
    item: ConcreteItem
    rulesetIdentity: string
    reviewRuneText?: true
  } | null
  abstractQuality40: boolean
  abstractQuality?: number
  editing: boolean
  started: boolean
  levelEdited: boolean
  searchRequest: CreateRequest | null
}
function validateSavedItem(source: ConcreteItem) {
  const { observations, ...item } = source
  if (!qualityShape(item.catalystQuality) || !observationsShape(observations))
    return false
  const modifier = (m: ConcreteItem['explicits'][number]) => ({
    ...m,
    fractured: m.fractured ?? false,
  })
  assertShape('item', {
    ...item,
    implicits: item.implicits.map(modifier),
    explicits: item.explicits.map(modifier),
    augmentSockets: item.augmentSockets ?? null,
    catalystQuality: item.catalystQuality ?? null,
  })
  return true
}
export function loadStart(key = 'start') {
  return readSupport<SavedStart>(key, (raw): raw is SavedStart => {
    try {
      const v = raw as SavedStart
      if (
        !v ||
        typeof v.base !== 'string' ||
        typeof v.text !== 'string' ||
        v.text.length > 16384 ||
        !(
          v.rulesetIdentity === null || typeof v.rulesetIdentity === 'string'
        ) ||
        !['abstractQuality40', 'editing', 'started', 'levelEdited'].every(
          (k) => typeof v[k as keyof SavedStart] === 'boolean',
        )
      )
        return false
      if (
        v.abstractQuality !== undefined &&
        (!Number.isInteger(v.abstractQuality) ||
          v.abstractQuality < 0 ||
          v.abstractQuality > 50)
      )
        return false
      if (
        key === 'support-test-start' &&
        v.testQualityChoice != null &&
        v.testQualityChoice !== '' &&
        !isOrdinaryCatalyst(v.testQualityChoice)
      )
        return false
      if (v.item !== null && !validateSavedItem(v.item)) return false
      const source = v.textEditSource
      if (
        source != null &&
        (v.item !== null ||
          v.rulesetIdentity !== null ||
          typeof source.rulesetIdentity !== 'string' ||
          !source.rulesetIdentity ||
          (source.reviewRuneText !== undefined &&
            source.reviewRuneText !== true) ||
          !validateSavedItem(source.item))
      )
        return false
      if (v.searchRequest !== null) {
        if (key === 'support-test-start') {
          const { qualityCatalyst, ...request } = v.searchRequest
          if (
            qualityCatalyst !== undefined &&
            (!isOrdinaryCatalyst(qualityCatalyst) ||
              ![40, 50].includes(request.goal.general.quality ?? 0))
          )
            return false
          assertShape('craftingRequest', request)
        } else assertShape('craftingRequest', v.searchRequest)
      }
      return true
    } catch {
      return false
    }
  })
}
export function restoredStart(key = 'start'): Partial<SavedStart> {
  const stored = loadStart(key)
  if (!stored && key === 'support-test-start') {
    const legacy = loadStart('start')
    if (legacy)
      return {
        ...legacy,
        editing: true,
        started: false,
        searchRequest: null,
        testQualityChoice: null,
        abstractQuality:
          legacy.abstractQuality ?? (legacy.abstractQuality40 ? 40 : 0),
      }
  }
  const saved = stored
    ? {
        ...stored,
        ...(key === 'support-test-start'
          ? {
              testQualityChoice:
                stored.testQualityChoice !== undefined
                  ? stored.testQualityChoice
                  : (stored.searchRequest?.goal.general.quality ?? 0) >= 40
                    ? (stored.searchRequest?.qualityCatalyst ?? '')
                    : null,
            }
          : {}),
        abstractQuality:
          stored.abstractQuality ?? (stored.abstractQuality40 ? 40 : 0),
      }
    : null
  if (!saved) return {}
  if (
    key === 'support-test-start' &&
    saved.searchRequest &&
    (!isFlatRouteGoal(saved.searchRequest.goal) ||
      saved.searchRequest.start.item.baseItemId !== saved.item?.baseItemId ||
      saved.searchRequest.goal.general.baseItemId !== saved.item?.baseItemId ||
      ((saved.searchRequest.goal.general.quality ?? 0) >= 40 &&
        baseIdForKey(saved.base) !== saved.item?.baseItemId))
  )
    return {
      ...saved,
      searchRequest: null,
      editing: true,
      testQualityChoice: null,
    }
  if (saved.searchRequest && hasActiveTotalGoal(saved.searchRequest.goal))
    return { ...saved, editing: true }
  return saved.searchRequest && hasImplicitGoal(saved.searchRequest.goal)
    ? { ...saved, searchRequest: null, editing: true }
    : saved
}
