import type {
  AcquisitionResult,
  AcquisitionRoute,
  AcquisitionStep,
  BranchOutcome,
} from './acquisitionRouteApi'
import type { DesecratedSlot } from '../workbenchApi'
import { choiceKey } from './fractureStrategy'
import { maximumQualityModifierId } from '../qualityLimit'
import type { CreateRequest } from '../path-tree/types'

type HiddenSlotConditions = readonly [
  side: DesecratedSlot['side'],
  minimumModifierLevel: number | null,
  revealPool: string | null,
]

export type SessionBranch = {
  route: number
  /** Absolute, one-based number in the original crafting history. */
  step: number
  event: AcquisitionStep
  stateIndex: number
  removedQualityCap: boolean
  consumedSlot: boolean
  remainingSlots: HiddenSlotConditions[]
  blocked?: boolean
  terminal: boolean
}

// A choice is made before observing its outcome. Index histories once and only build
// the children of a displayed path when needed. Different choices stay separate.
export function routeBranches(
  result: AcquisitionResult,
  request: CreateRequest,
) {
  type Decision = {
    continuations: Map<string, SessionBranch[]>
    examples: BranchOutcome[]
  }
  const visits: { decision: Decision; current: string }[][] = []
  const histories = new Map<string, number>()
  const decisions = new Map<string, Decision>()
  const examples = new Map<string, BranchOutcome[]>()
  function input(route: AcquisitionRoute, depth: number) {
    return JSON.stringify([
      route.cardIndex,
      route.stateIndices[depth - 1] ?? -1,
      choiceKey(route.steps[depth]!),
    ])
  }
  // Slot IDs identify the removed instance. Subsequent reveal choices depend on the
  // multiset of surviving conditions, including repeated slots with the same conditions.
  const hiddenByState = (result.states ?? []).map((state) =>
    (state?.desecrated ?? [])
      .filter((slot) => slot.modifierId === null)
      .map<HiddenSlotConditions>((slot) => [
        slot.side,
        slot.minimumModifierLevel ?? null,
        slot.revealPool ?? null,
      ])
      .sort(),
  )
  const temporaryCap = result.cards.map(
    (card) =>
      request.goal.general.quality === 40 &&
      !card.options.some((o) =>
        o.modifierIds.includes(maximumQualityModifierId),
      ),
  )
  function observe(
    route: AcquisitionRoute,
    depth: number,
    event: AcquisitionStep,
    stateIndex: number,
  ) {
    const before =
      depth === 0
        ? request.start.item
        : result.states[route.stateIndices[depth - 1]!]
    const after = result.states[stateIndex]
    const removedQualityCap =
      !!temporaryCap[route.cardIndex] &&
      !!after &&
      !!before?.explicits.some(
        (m) => m.modifierId === maximumQualityModifierId,
      ) &&
      !after.explicits.some((m) => m.modifierId === maximumQualityModifierId)
    const consumedSlot =
      !!event.consumedDesecratedSlot ||
      (!!after &&
        !!before?.desecrated?.some(
          (slot) =>
            slot.modifierId === null &&
            !after.desecrated?.some((next) => next.id === slot.id),
        ))
    const remainingSlots = hiddenByState[stateIndex] ?? []
    const key = JSON.stringify([
      [...event.acquired].sort((a, b) => a - b),
      [...event.lost].sort((a, b) => a - b),
      event.fracturedModifierId,
      consumedSlot,
      remainingSlots,
      removedQualityCap,
    ])
    return { key, removedQualityCap, consumedSlot, remainingSlots }
  }
  for (const point of result.branchPoints ?? []) {
    const route = result.routes[point.routeIndex]
    if (route?.steps[point.stepIndex])
      examples.set(input(route, point.stepIndex), point.outcomes)
  }
  result.routes.forEach((route, index) => {
    let history = -1
    visits[index] = route.steps.map((event, depth) => {
      const stateIndex = route.stateIndices[depth]!
      const { key, ...observation } = observe(route, depth, event, stateIndex)
      const inputKey = input(route, depth)
      // Later steps inherit the fracture decision through their observed history.
      const decisionKey = JSON.stringify([
        event.action === 'FRACTURING'
          ? route.fractureStrategy?.decisionId
          : null,
        history,
        inputKey,
      ])
      let decision = decisions.get(decisionKey)
      if (!decision) {
        decision = {
          continuations: new Map(),
          examples: examples.get(inputKey) ?? [],
        }
        decisions.set(decisionKey, decision)
      }
      let candidates = decision.continuations.get(key)
      if (!candidates) decision.continuations.set(key, (candidates = []))
      candidates.push({
        route: index,
        step: depth + 1,
        event,
        stateIndex,
        ...observation,
        terminal: false,
      })
      const next = JSON.stringify([decisionKey, key, stateIndex])
      if (!histories.has(next)) histories.set(next, histories.size)
      history = histories.get(next)!
      return { decision, current: key }
    })
  })
  return (routeIndex: number, from: number, eligible?: ReadonlySet<number>) => {
    const route = result.routes[routeIndex]!
    const groups: { step: number; branches: SessionBranch[] }[] = []
    for (let i = from; i < route.steps.length; i++) {
      const { decision, current } = visits[routeIndex]![i]!
      const step = route.steps[i]!
      // A chosen reveal or a roll inside a repeat is not a distinct witnessed branch.
      if (
        step.repeatUntilHit ||
        step.maxUses != null ||
        step.action === 'DIVINE' ||
        step.action === 'REVEAL'
      )
        continue
      const options = new Map<string, SessionBranch | null>()
      for (const [key, candidates] of decision.continuations) {
        if (key !== current)
          options.set(
            key,
            candidates.find((b) => !eligible || eligible.has(b.route)) ?? null,
          )
      }
      for (const example of decision.examples) {
        const state = result.states[example.stateIndex]
        if (!state) continue
        const fracturedModifierId =
          step.action === 'FRACTURING'
            ? state.explicits.find((m) => m.fractured)?.modifierId
            : undefined
        const event: AcquisitionStep = {
          action: step.action,
          omens: step.omens,
          ...(fracturedModifierId ? { fracturedModifierId } : {}),
          acquired: example.acquired,
          lost: example.lost,
          consumedDesecratedSlot: example.consumedDesecratedSlot,
        }
        const { key, ...observation } = observe(
          route,
          i,
          event,
          example.stateIndex,
        )
        if (!options.has(key))
          options.set(key, {
            route: routeIndex,
            step: i + 1,
            stateIndex: example.stateIndex,
            event,
            ...observation,
            terminal: true,
            blocked: !!example.blocked,
          })
      }
      options.delete(current)
      const branches = [...options.values()].filter((b) => b !== null)
      if (branches.length) groups.push({ step: i + 1, branches })
    }
    return groups
  }
}

/** Keep only the verified prefix and the actual example produced by the alternative draw. */
export function branchExampleRoute(
  result: AcquisitionResult,
  branch: SessionBranch,
): AcquisitionRoute {
  const parent = result.routes[branch.route]!
  const steps = [...parent.steps.slice(0, branch.step - 1), branch.event]
  return {
    cardIndex: parent.cardIndex,
    order: steps.flatMap((s) => s.acquired),
    steps,
    probability: null,
    stateIndices: [
      ...parent.stateIndices.slice(0, branch.step - 1),
      branch.stateIndex,
    ],
  }
}
