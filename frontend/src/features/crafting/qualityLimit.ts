import { augmentQualityMaximum } from './augmentRules'
import { basePolicy } from './baseRegistry'
import type { Definition } from './craftingApi'
import type { ConcreteItem } from './workbenchApi'

export type QualityLimit = {
  ruleVersion: 'quality-limit-v1'
  maximumQuality: number
}
export const maximumQualityModifierId = 'amulet:prefix:essence-maximum-quality'
const stat = 'local_maximum_quality_+'

// Source-reviewed cap only. This does not imply an applied quality amount or scaled stats.
export function maximumQuality(
  state: ConcreteItem,
  definitions: Record<string, Definition>,
): number | null {
  const policy = basePolicy(state.baseItemId)
  if (!policy?.qualityLimit) return null
  const baseMaximum = policy.baseCatalystQualityMaximum ?? 20
  let maximum = Math.max(baseMaximum, augmentQualityMaximum(state))
  for (const instance of state.explicits) {
    if (!Object.hasOwn(instance.values, stat)) continue
    const d = definitions[instance.modifierId]
    if (
      basePolicy(state.baseItemId)?.maximumQualityBreach !== true ||
      instance.modifierId !== maximumQualityModifierId ||
      d?.affixType !== 'PREFIX' ||
      d.familyIds.length !== 1 ||
      d.familyIds[0] !== 'LocalMaximumQuality' ||
      d.stats?.length !== 1 ||
      d.stats[0]?.id !== stat ||
      d.stats[0].min !== 20 ||
      d.stats[0].max !== 20 ||
      Object.keys(instance.values).length !== 1 ||
      instance.values[stat] !== 20
    )
      return null
    maximum = Math.max(maximum, baseMaximum + 20)
  }
  return maximum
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
