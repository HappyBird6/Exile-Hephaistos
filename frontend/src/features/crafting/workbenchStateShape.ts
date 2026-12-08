import { augmentShape } from './socketAugments'
import { sanctificationShape } from './sanctification/sanctification'
import { observationsShape } from './itemObservations'
import { basePolicy, baseRarityAllowed } from './baseRegistry'
// Preserve future/unsupported item data instead of accepting a lossy affix-only projection.
import { catalystBase, qualityShape } from './catalystQuality'
import { qualityHardCap } from './qualityLimit'
const itemFields = new Set([
  'snapshotId',
  'baseItemId',
  'itemLevel',
  'rarity',
  'implicits',
  'explicits',
  'conditions',
  'modifierIds',
  'augmentSockets',
  'installedAugments',
  'catalystQuality',
  'desecrated',
  'equipmentQuality',
  'qualityInfused',
  'observations',
  'sanctification',
])
const modifierFields = new Set(['modifierId', 'values', 'fractured', 'crafted'])
export function hasModifierValues(instance: unknown): boolean {
  if (!instance || typeof instance !== 'object') return false
  const { modifierId, values } = instance as Record<string, unknown>
  return (
    typeof modifierId === 'string' &&
    !!modifierId &&
    values !== null &&
    typeof values === 'object' &&
    !Array.isArray(values) &&
    Object.values(values).every(
      (value) => typeof value === 'number' && Number.isFinite(value),
    )
  )
}

export function supportsConcreteStateShape(value: unknown): boolean {
  if (
    !value ||
    typeof value !== 'object' ||
    Array.isArray(value) ||
    !Object.keys(value).every((key) => itemFields.has(key))
  )
    return false
  const item = value as Record<string, unknown>
  if (
    item.qualityInfused !== undefined &&
    typeof item.qualityInfused !== 'boolean'
  )
    return false
  if (
    typeof item.baseItemId === 'string' &&
    !baseRarityAllowed(item.baseItemId, String(item.rarity))
  )
    return false
  if (!augmentShape(item)) return false
  if (!observationsShape(item.observations) || !sanctificationShape(item))
    return false
  if (
    item.equipmentQuality != null &&
    (!Number.isInteger(item.equipmentQuality) ||
      Number(item.equipmentQuality) < 0 ||
      Number(item.equipmentQuality) > qualityHardCap ||
      typeof item.baseItemId !== 'string' ||
      !basePolicy(item.baseItemId)?.qualityLimit ||
      catalystBase(item.baseItemId))
  )
    return false
  if (
    item.desecrated !== undefined &&
    (!Array.isArray(item.desecrated) ||
      item.desecrated.length > 7 ||
      !item.desecrated.every((slot: unknown) => {
        if (!slot || typeof slot !== 'object' || Array.isArray(slot))
          return false
        const s = slot as Record<string, unknown>
        return (
          Object.keys(s).every((key) =>
            [
              'id',
              'side',
              'modifierId',
              'minimumModifierLevel',
              'revealPool',
            ].includes(key),
          ) &&
          (s.minimumModifierLevel == null || s.minimumModifierLevel === 40) &&
          (s.revealPool == null ||
            ['ALTERED', 'AMANAMU', 'KURGAL', 'ULAMAN'].includes(
              String(s.revealPool),
            )) &&
          typeof s.id === 'string' &&
          s.id.length > 0 &&
          (s.side === 'PREFIX' || s.side === 'SUFFIX') &&
          (s.modifierId === null || typeof s.modifierId === 'string')
        )
      }) ||
      new Set(item.desecrated.map((s: { id: string }) => s.id)).size !==
        item.desecrated.length)
  )
    return false
  if (
    !qualityShape(item.catalystQuality) ||
    (item.catalystQuality != null &&
      (typeof item.baseItemId !== 'string' || !catalystBase(item.baseItemId)))
  )
    return false
  if (
    item.augmentSockets !== undefined &&
    item.augmentSockets !== null &&
    (typeof item.baseItemId !== 'string' ||
      basePolicy(item.baseItemId)?.socketExecutionMaximum == null ||
      !Number.isInteger(item.augmentSockets) ||
      Number(item.augmentSockets) < 0 ||
      Number(item.augmentSockets) >
        basePolicy(item.baseItemId)!.socketExecutionMaximum!)
  )
    return false
  for (const layer of ['implicits', 'explicits'] as const) {
    if (!(layer in item)) return false
    const instances = item[layer]
    if (
      !Array.isArray(instances) ||
      !instances.every(
        (instance) =>
          hasModifierValues(instance) &&
          Object.keys(instance).every((key) => modifierFields.has(key)),
      )
    )
      return false
  }
  return true
}
