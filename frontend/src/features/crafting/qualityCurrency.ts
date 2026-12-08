import type { ConcreteItem, WorkbenchAction, AppliedItem } from './workbenchApi'
import { equivalent, sameRolls } from './sanctification/equivalence'
import { sameObservations } from './itemObservations'
import { maximumQuality } from './qualityLimit'
import { equipmentQualityTarget } from './baseRegistry'
import type { Definition } from './craftingApi'

export const equipmentQualityPolicy =
  'user-selected-equipment-quality-maximum-v2'

export function isEquipmentQualityAction(action: WorkbenchAction) {
  return (
    action === 'ARMOURERS_SCRAP' ||
    action === 'BLACKSMITHS_WHETSTONE' ||
    action === 'ARCANISTS_ETCHER'
  )
}

export function equipmentQualityRefusal(
  state: ConcreteItem,
  action: WorkbenchAction,
  definitions: Record<string, Definition> = {},
): string | null {
  if (!isEquipmentQualityAction(action)) return 'action'
  if (state.conditions.length) return 'condition'
  const target = equipmentQualityTarget(state.baseItemId)
  if (
    (action === 'ARMOURERS_SCRAP' && target !== 'Armour') ||
    (action === 'BLACKSMITHS_WHETSTONE' && target !== 'Martial Weapon') ||
    (action === 'ARCANISTS_ETCHER' && target !== 'Caster Weapon')
  )
    return 'class'
  if (state.equipmentQuality == null) return 'unknown'
  const maximum = maximumQuality(state, definitions)
  if (maximum === null) return 'class'
  return state.equipmentQuality >= maximum ? 'maximum' : null
}

export function qualityTransitionMatches(
  state: ConcreteItem,
  result: AppliedItem,
  action: WorkbenchAction,
  definitions: Record<string, Definition> = {},
): boolean {
  const next = result.state
  if (!isEquipmentQualityAction(action) || !result.applied)
    return (next.equipmentQuality ?? null) === (state.equipmentQuality ?? null)
  return (
    equipmentQualityRefusal(state, action, definitions) === null &&
    next.equipmentQuality === maximumQuality(state, definitions) &&
    next.snapshotId === state.snapshotId &&
    next.baseItemId === state.baseItemId &&
    next.itemLevel === state.itemLevel &&
    next.rarity === state.rarity &&
    sameRolls(next.implicits, state.implicits) &&
    sameRolls(next.explicits, state.explicits) &&
    equivalent(next.conditions, state.conditions) &&
    equivalent(next.desecrated ?? [], state.desecrated ?? []) &&
    equivalent(next.catalystQuality ?? null, state.catalystQuality ?? null) &&
    equivalent(next.sanctification ?? null, state.sanctification ?? null) &&
    sameObservations(next.observations, state.observations) &&
    (next.augmentSockets ?? null) === (state.augmentSockets ?? null) &&
    result.events.length === 0 &&
    result.consumedOmens.length === 0 &&
    result.assumptions.length === 1 &&
    result.assumptions[0]?.id === equipmentQualityPolicy &&
    result.assumptions[0]?.n === 1 &&
    result.assumptions[0]?.candidateUnit ===
      'equipment quality target percentage' &&
    result.assumptions[0]?.candidates.length === 0 &&
    result.assumptions[0]?.min === next.equipmentQuality &&
    result.assumptions[0]?.max === next.equipmentQuality
  )
}
