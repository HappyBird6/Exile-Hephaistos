import { baseAffixCapacity } from '../baseRegistry'
import { isBone, necromancySide } from '../desecrationCurrency'
import type { Initial } from '../craftingApi'
import type { ConcreteItem } from '../workbenchApi'
import type { Item } from '../path-tree/types'
import { canonical } from '../path-tree/validation'
import type {
  AcquisitionResult,
  AcquisitionRoute,
  AcquisitionStep,
} from './acquisitionRouteApi'

type StartingState = Item | ConcreteItem
type Definitions = Initial['modifiers']

// Only commute an adjacent, verified slot reservation and a single additive Exalt.
// The reserved side must still have room to roll from the same sides in either order.
function independentPair(
  a: AcquisitionStep,
  b: AcquisitionStep,
  before: StartingState,
  mid: ConcreteItem,
  end: ConcreteItem,
  defs: Definitions,
) {
  const boneFirst = isBone(a.action)
  const bone = boneFirst ? a : b
  const exalt = boneFirst ? b : a
  if (
    !isBone(bone.action) ||
    !['EXALTED', 'PERFECT_EXALTED', 'GREATER_EXALTED'].includes(exalt.action) ||
    exalt.acquired.length !== 1 ||
    exalt.dummy ||
    exalt.omens.some(
      (omen) =>
        ![
          'Omen_of_Sinistral_Exaltation',
          'Omen_of_Dextral_Exaltation',
        ].includes(omen),
    ) ||
    exalt.chance?.probability == null ||
    bone.chance?.probability !== 1 ||
    bone.acquired.length ||
    before.desecrated?.length
  )
    return false
  const side = necromancySide(bone.omens)
  if (!side || before.explicits.some((m) => !defs[m.modifierId])) return false
  const capacity = baseAffixCapacity(
    before.baseItemId,
    before.rarity,
    'installedAugments' in before ? before.installedAugments : undefined,
  )
  const occupied = before.explicits.filter(
    (m) => defs[m.modifierId]?.affixType === side,
  ).length
  if (
    (side === 'PREFIX' ? capacity.prefixes : capacity.suffixes) - occupied <
    2
  )
    return false
  const hidden = end.desecrated
  if (
    hidden?.length !== 1 ||
    hidden[0]?.side !== side ||
    hidden[0].modifierId !== null
  )
    return false
  const withSlot = (state: StartingState) => ({ ...state, desecrated: hidden })
  const exalted = boneFirst ? end : mid
  const added = exalted.explicits.filter(
    (m) => !before.explicits.some((old) => old.modifierId === m.modifierId),
  )
  if (added.length !== 1) return false
  const withoutAddition = {
    ...exalted,
    explicits: exalted.explicits.filter((m) => m !== added[0]),
  }
  return boneFirst
    ? canonical(withSlot(before)) === canonical(mid) &&
        canonical(withoutAddition) === canonical(mid)
    : canonical(withoutAddition) === canonical(before) &&
        canonical(withSlot(mid)) === canonical(end)
}

// This is a display key. Navigation, probability, cost and replay retain the original route index.
export function acquisitionGroupKey(
  result: AcquisitionResult,
  route: AcquisitionRoute,
  start: StartingState,
  defs: Definitions,
  commute = true,
): string | null {
  const card = result.cards[route.cardIndex]
  if (
    !card ||
    route.fractureStrategy ||
    route.probabilityBounds ||
    route.probability == null ||
    !route.steps.length ||
    route.steps.some(
      (s) => s.lost.length || s.omenOutcomes || s.chance?.probabilityBounds,
    ) ||
    route.stateIndices.length !== route.steps.length ||
    new Set(route.order).size !== route.order.length
  )
    return null
  const states = route.stateIndices.map((i) => result.states[i])
  const final = states.at(-1)
  if (!final || states.some((s) => !s)) return null
  const positions = new Map(route.order.map((n, i) => [n, i]))
  const targets = new Map<string, number>()
  for (const option of card.options) {
    const position = positions.get(option.number)
    if (position === undefined) continue
    for (const id of option.modifierIds) {
      if (targets.has(id)) return null
      targets.set(id, position)
    }
  }
  const finalRolls = new Map(
    final.explicits.map((m) => [m.modifierId, canonical(m.values)]),
  )
  function stateKey(state: ConcreteItem) {
    return {
      ...state,
      explicits: state.explicits
        .map((m) => {
          const position = targets.get(m.modifierId)
          const d = defs[m.modifierId]
          return position == null || !d
            ? canonical(m)
            : canonical([
                position,
                d.affixType,
                d.tier,
                // A later Divine can change the observed roll within this tier.
                finalRolls.get(m.modifierId) === canonical(m.values)
                  ? null
                  : m.values,
                m.fractured ?? false,
                m.crafted ?? false,
              ])
        })
        .sort(),
      desecrated: state.desecrated?.map((s) => ({
        ...s,
        modifierId: targets.get(s.modifierId ?? '') ?? s.modifierId,
      })),
    }
  }
  function stepKey(s: AcquisitionStep) {
    return {
      // Group by the action itself; cumulative reach belongs to the ordered graph prefix.
      action: s.action,
      omens: s.omens,
      socketIndex: s.socketIndex,
      fracturedModifierId: s.fracturedModifierId,
      consumedDesecratedSlot: s.consumedDesecratedSlot === true,
      lost: s.lost,
      chance: s.chance,
      expectedUses: s.expectedUses,
      maxUses: s.maxUses,
      dummy: s.dummy,
      lucky: s.lucky ?? false,
      repeatUntilHit: s.repeatUntilHit,
      acquired: s.acquired.map((n) => positions.get(n)),
      repeatTarget: positions.get(s.repeatTarget ?? -1),
    }
  }
  const sequence = []
  for (let i = 0; i < route.steps.length; i++) {
    const a = route.steps[i]!
    const b = route.steps[i + 1]
    if (
      commute &&
      b &&
      independentPair(
        a,
        b,
        i ? states[i - 1]! : start,
        states[i]!,
        states[i + 1]!,
        defs,
      )
    ) {
      sequence.push([
        [stepKey(isBone(a.action) ? a : b), stepKey(isBone(a.action) ? b : a)],
        stateKey(states[++i]!),
      ])
    } else sequence.push([stepKey(a), stateKey(states[i]!)])
  }
  return canonical([
    route.cardIndex,
    route.lucky ?? false,
    route.probability,
    final.explicits.map(canonical).sort(),
    sequence,
  ])
}

// Treat each explicit as a separate part of the item. Two verified actions can
// move together or apart without changing the other action's modifier.
function itemParts(item: StartingState) {
  const { explicits, ...fields } = item
  const parts = new Map<string, string>()
  for (const [field, value] of Object.entries(fields)) {
    if (value != null) parts.set(field, canonical(value))
  }
  for (const mod of explicits)
    parts.set('explicit/' + mod.modifierId, canonical(mod))
  return parts
}

function availableSides(item: StartingState, defs: Definitions) {
  const limits = baseAffixCapacity(
    item.baseItemId,
    item.rarity,
    'installedAugments' in item ? item.installedAugments : undefined,
  )
  const sides = item.explicits.map((m) => defs[m.modifierId]?.affixType)
  if (sides.includes(undefined)) return null
  for (const slot of item.desecrated ?? [])
    if (slot.modifierId === null) sides.push(slot.side)
  return [
    sides.filter((s) => s === 'PREFIX').length < limits.prefixes,
    sides.filter((s) => s === 'SUFFIX').length < limits.suffixes,
  ]
}

function reorderedKey(
  route: AcquisitionRoute,
  start: Map<string, string>,
  state: (index: number) => Map<string, string>,
  sides: (index: number) => boolean[] | null,
) {
  let before = start
  const writes = new Map<string, number>()
  const actions = []
  const reservesSlot = route.steps.some((s) => isBone(s.action))
  for (const [i, step] of route.steps.entries()) {
    const after = state(route.stateIndices[i]!)
    const changes = []
    let removesOption = false
    for (const field of new Set([...before.keys(), ...after.keys()])) {
      const previous = before.get(field)
      const next = after.get(field)
      if (previous === next) continue
      const order = writes.get(field) ?? 0
      changes.push(canonical([field, order, previous ?? null, next ?? null]))
      writes.set(field, order + 1)
      if (field.startsWith('explicit/') && next === undefined)
        removesOption = true
    }
    // Compare the actual inputs to risky removals too. Equal net changes can
    // otherwise conceal different modifiers that a failed attempt could lose.
    const uncertain = step.chance?.probability == null
    const riskyRemoval =
      (removesOption || step.consumedDesecratedSlot) &&
      step.chance?.probability !== 1
    const dependsOnSpace =
      reservesSlot && (isBone(step.action) || step.action.endsWith('EXALTED'))
    const open = dependsOnSpace
      ? sides(route.stateIndices[i - 1] ?? -1)
      : undefined
    const input =
      uncertain || riskyRemoval || open === null ? [...before].sort() : open
    // Cumulative reach describes this particular order and is still displayed
    // from the original route. Compare the conditional odds of the action.
    actions.push(
      canonical([
        { ...step, reachChance: undefined },
        changes.sort(),
        input,
        uncertain ? i : null,
      ]),
    )
    before = after
  }
  return canonical([
    route.cardIndex,
    !!route.lucky,
    route.probability,
    [...before].sort(),
    actions.sort(),
  ])
}

/** Display groups only. Every selectable version retains its exact server route. */
export function acquisitionGroupKeys(
  result: AcquisitionResult,
  start: StartingState,
  defs: Definitions,
): (string | null)[] {
  const parents = result.routes.map((_, i) => i)
  function root(i: number) {
    while (parents[i] !== i) {
      parents[i] = parents[parents[i]!]!
      i = parents[i]!
    }
    return i
  }

  const legacy = new Map<string, number>()
  const reordered = new Map<string, number>()
  const initial = itemParts(start)
  const parts = new Map<number, Map<string, string>>()
  function state(index: number) {
    let value = parts.get(index)
    if (!value) {
      value = itemParts(result.states[index]!)
      parts.set(index, value)
    }
    return value
  }
  const sideCache = new Map<number, boolean[] | null>()
  function sides(index: number) {
    if (!sideCache.has(index))
      sideCache.set(
        index,
        availableSides(index === -1 ? start : result.states[index]!, defs),
      )
    return sideCache.get(index) ?? null
  }
  // A route can link a previously supported target-order variant with a
  // reordered version of its actions. Keep both in a single version picker.
  const eligible = result.routes.map((route, index) => {
    const key = acquisitionGroupKey(result, route, start, defs)
    if (key == null) return false
    const same = legacy.get(key)
    if (same === undefined) legacy.set(key, index)
    else parents[index] = root(same)

    const permutation = reorderedKey(route, initial, state, sides)
    const equivalent = reordered.get(permutation)
    if (equivalent === undefined) reordered.set(permutation, index)
    else parents[root(index)] = root(equivalent)
    return true
  })
  return eligible.map((included, i) =>
    included ? 'route-group/' + root(i) : null,
  )
}
