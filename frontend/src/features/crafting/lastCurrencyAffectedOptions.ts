import type { Initial } from './craftingApi'
import { workbenchActionNames } from './workbenchApi'
import type { Film } from './workbenchHistory'
import {
  storedAbyssItem,
  verifiedFrameEvidence,
  verifiedHistoryState,
} from './workbenchHistory'
import { isBone } from './desecrationCurrency'
import { validAbyssResponse } from './abyssResponse'
import { sameItemState } from './crafting-state/itemIdentity'
import { displayedModifierValues } from './sanctification/preciseModifierProjection'

function sameValues(a: Record<string, number>, b: Record<string, number>) {
  return (
    Object.keys(a).length === Object.keys(b).length &&
    Object.entries(a).every(([key, value]) => value === b[key])
  )
}

/** Derive display marks from the selected history; never persist or edit item data. */
export function lastCurrencyAffectedOptions(
  film: Film | undefined,
  cursor: number,
  initial: Initial,
): { modifiers: ReadonlySet<string>; hiddenSlots: ReadonlySet<string> } {
  const visible = {
    modifiers: new Set<string>(),
    hiddenSlots: new Set<string>(),
  }
  if (!film || cursor < 1 || !film.frames[cursor]) return visible
  let index = cursor
  while (index > 0) {
    const action = film.frames[index]!.action
    if (
      action &&
      (Object.hasOwn(workbenchActionNames, action) || isBone(action))
    )
      break
    index--
  }
  if (index === 0) return visible
  const step = film.frames[index]!
  const before = film.frames[index - 1]!.state
  const after = step.state
  const current = film.frames[cursor]!.state
  if (
    ![before, after, current].every((state) =>
      verifiedHistoryState(state, initial),
    )
  )
    return visible
  const evidence = verifiedFrameEvidence(step, initial, before)
  const manualCurrency =
    step.manual?.action === step.action &&
    step.manual.rulesetIdentity === initial.rulesetIdentity &&
    step.rulesetIdentity === initial.rulesetIdentity &&
    step.abyss &&
    validAbyssResponse('validate', step.abyss, step.abyss.item, initial) &&
    sameItemState(storedAbyssItem(step.abyss), after)
  if (!evidence && !manualCurrency) return visible
  const affectedModifiers = new Set(
    evidence?.events
      .filter((event) => event.kind !== 'REMOVE')
      .map((event) => event.modifierId),
  )
  for (const layer of ['implicits', 'explicits'] as const) {
    for (const modifier of after[layer]) {
      const previous = before[layer].find(
        (entry) => entry.modifierId === modifier.modifierId,
      )
      const definition = initial.modifiers[modifier.modifierId]!
      if (
        !previous ||
        Boolean(previous.fractured) !== Boolean(modifier.fractured) ||
        !sameValues(previous.values, modifier.values) ||
        !sameValues(
          displayedModifierValues(before, definition, previous, layer),
          displayedModifierValues(after, definition, modifier, layer),
        )
      ) {
        affectedModifiers.add(modifier.modifierId)
      }
    }
  }
  const affectedSlots = new Set<string>()
  for (const slot of after.desecrated ?? []) {
    const previous = before.desecrated?.find((entry) => entry.id === slot.id)
    if (
      !previous ||
      previous.modifierId !== slot.modifierId ||
      previous.side !== slot.side ||
      (previous.revealPool ?? null) !== (slot.revealPool ?? null) ||
      (previous.minimumModifierLevel ?? null) !==
        (slot.minimumModifierLevel ?? null)
    ) {
      affectedSlots.add(slot.id)
      if (slot.modifierId !== null) affectedModifiers.add(slot.modifierId)
    }
    if (slot.modifierId !== null && affectedModifiers.has(slot.modifierId))
      affectedSlots.add(slot.id)
  }
  for (const modifier of [...current.implicits, ...current.explicits])
    if (affectedModifiers.has(modifier.modifierId))
      visible.modifiers.add(modifier.modifierId)
  for (const slot of current.desecrated ?? []) {
    if (!affectedSlots.has(slot.id)) continue
    if (slot.modifierId === null) visible.hiddenSlots.add(slot.id)
    else visible.modifiers.add(slot.modifierId)
  }
  return visible
}
