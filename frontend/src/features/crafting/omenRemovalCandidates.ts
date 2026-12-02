import type { Definition } from './craftingApi'
import type { ConcreteItem } from './workbenchApi'
import { chaosLockedJewelSides } from './jewelChaos'

/** Each unrevealed slot has removal level one, independently of its reveal constraints. */
export function whittlingCandidates(
  state: ConcreteItem,
  definitions: Record<string, Definition>,
  activeOmens: readonly string[],
): { modifiers: string[]; hiddenSlots: string[] } {
  const empty = { modifiers: [], hiddenSlots: [] }
  const prefix = activeOmens.includes('Omen_of_Sinistral_Erasure')
  const suffix = activeOmens.includes('Omen_of_Dextral_Erasure')
  if (
    !activeOmens.includes('Omen_of_Whittling') ||
    state.rarity !== 'RARE' ||
    state.conditions.length > 0 ||
    (prefix && suffix)
  )
    return empty
  let eligible = state.explicits.filter((m) => !m.fractured)
  // Unknown affix metadata must not silently remove a possible candidate.
  if (eligible.some((m) => !definitions[m.modifierId])) return empty
  const locked = chaosLockedJewelSides(state, definitions)
  const allowed = (side: string) =>
    !locked.includes(side) &&
    (!prefix || side === 'PREFIX') &&
    (!suffix || side === 'SUFFIX')
  eligible = eligible.filter((m) =>
    allowed(definitions[m.modifierId]!.affixType),
  )
  const hidden = (state.desecrated ?? []).filter(
    (slot) => slot.modifierId === null && allowed(slot.side),
  )
  if (
    eligible.some((m) => {
      const level = definitions[m.modifierId]!.requiredItemLevel
      return (
        level == null || !Number.isInteger(level) || level < 1 || level > 100
      )
    })
  )
    return empty
  const lowest = Math.min(
    hidden.length > 0 ? 1 : Infinity,
    ...eligible.map((m) => definitions[m.modifierId]!.requiredItemLevel!),
  )
  return {
    modifiers: eligible
      .filter((m) => definitions[m.modifierId]!.requiredItemLevel === lowest)
      .map((m) => m.modifierId),
    hiddenSlots: hidden.map((slot) => slot.id),
  }
}
