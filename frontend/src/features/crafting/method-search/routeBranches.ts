import type {
  AcquisitionResult,
  AcquisitionRoute,
  AcquisitionStep,
  BranchOutcome,
} from './acquisitionRouteApi'
import { choiceKey } from './fractureStrategy'

export type SessionBranch = {
  route: number
  /** Absolute, one-based number in the original crafting history. */
  step: number
  event: AcquisitionStep
  stateIndex: number
  blocked?: boolean
  terminal: boolean
}

function eventKey(step: AcquisitionStep, hiddenSide?: string) {
  return JSON.stringify([
    [...step.acquired].sort((a, b) => a - b),
    [...step.lost].sort((a, b) => a - b),
    step.fracturedModifierId,
    !!step.consumedDesecratedSlot,
    hiddenSide,
  ])
}

// A choice is made before observing its outcome. Index histories once and only build
// the children of a displayed path when needed. Different choices stay separate.
export function routeBranches(result: AcquisitionResult) {
  type Decision = {
    continuations: Map<string, SessionBranch>
    examples: BranchOutcome[]
  }
  const visits: Decision[][] = []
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
  function side(index: number) {
    return result.states[index]?.desecrated?.find((s) => s.modifierId === null)
      ?.side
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
      const observation = eventKey(event, side(stateIndex))
      const decisionKey = JSON.stringify([
        route.fractureStrategy?.decisionId,
        history,
        input(route, depth),
      ])
      let decision = decisions.get(decisionKey)
      if (!decision) {
        decision = {
          continuations: new Map(),
          examples: examples.get(input(route, depth)) ?? [],
        }
        decisions.set(decisionKey, decision)
      }
      if (!decision.continuations.has(observation)) {
        decision.continuations.set(observation, {
          route: index,
          step: depth + 1,
          event,
          stateIndex,
          terminal: false,
        })
      }
      const next = JSON.stringify([decisionKey, observation, stateIndex])
      if (!histories.has(next)) histories.set(next, histories.size)
      history = histories.get(next)!
      return decision
    })
  })
  return (routeIndex: number, from: number) => {
    const route = result.routes[routeIndex]!
    const groups: { step: number; branches: SessionBranch[] }[] = []
    for (let i = from; i < route.steps.length; i++) {
      const decision = visits[routeIndex]![i]!
      const step = route.steps[i]!
      // A chosen reveal or a roll inside a repeat is not a distinct witnessed branch.
      if (
        step.repeatUntilHit ||
        step.maxUses != null ||
        step.action === 'DIVINE' ||
        step.action === 'REVEAL'
      )
        continue
      const current = eventKey(step, side(route.stateIndices[i]!))
      const options = new Map(decision.continuations)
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
        const key = eventKey(event, side(example.stateIndex))
        if (!options.has(key))
          options.set(key, {
            route: routeIndex,
            step: i + 1,
            stateIndex: example.stateIndex,
            event,
            terminal: true,
            blocked: !!example.blocked,
          })
      }
      options.delete(current)
      if (options.size)
        groups.push({ step: i + 1, branches: [...options.values()] })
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
