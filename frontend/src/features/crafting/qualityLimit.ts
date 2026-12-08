import { augmentQualityMaximum } from './augmentRules'
import { basePolicy } from './baseRegistry'
import type { Definition } from './craftingApi'
import type { ConcreteItem } from './workbenchApi'

export type QualityLimit = {
  ruleVersion: 'quality-limit-v1'
  maximumQuality: number
}
export const maximumQualityModifierId = 'amulet:prefix:essence-maximum-quality'
export const qualityHardCap = 50
const stat = 'local_maximum_quality_+'

// Source-reviewed cap only. This does not imply an applied quality amount or scaled stats.
export function maximumQuality(
  state: ConcreteItem,
  definitions: Record<string, Definition>,
): number | null {
  const policy = basePolicy(state.baseItemId)
  if (!policy?.qualityLimit) return null
  let maximum = augmentQualityMaximum(state) + (state.qualityInfused ? 10 : 0)
  const counted = new Set<string>()
  for (const instance of [...state.implicits, ...state.explicits]) {
    if (!Object.hasOwn(instance.values, stat)) continue
    if (counted.has(instance.modifierId)) return null
    if (
      instance.modifierId === maximumQualityModifierId &&
      !policy.maximumQualityBreach
    )
      return null
    counted.add(instance.modifierId)
    const definition = definitions[instance.modifierId]
    const range = definition?.stats?.find((entry) => entry.id === stat)
    const value = instance.values[stat]!
    if (
      !range ||
      !Number.isInteger(value) ||
      value < range.min ||
      value > range.max
    )
      return null
    maximum += value
  }
  return Math.min(qualityHardCap, Math.max(0, maximum))
}

export function qualityLimitMatches(
  value: unknown,
  state: ConcreteItem,
  definitions: Record<string, Definition>,
): boolean {
  try {
    const expected = maximumQuality(state, definitions)
    return (
      expected !== null &&
      value !== null &&
      typeof value === 'object' &&
      'ruleVersion' in value &&
      value.ruleVersion === 'quality-limit-v1' &&
      'maximumQuality' in value &&
      value.maximumQuality === expected
    )
  } catch {
    return false
  }
}
