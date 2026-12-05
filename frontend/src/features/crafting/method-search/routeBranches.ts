import type {
  AcquisitionChance,
  AcquisitionResult,
  AcquisitionRoute,
  AcquisitionStep,
  BranchOutcome,
  BranchContinuation,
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
  continuation?: BranchContinuation
  outcomeProbability?: number
  groupedOutcomeProbability?: number
  outcomeProbabilityBounds?: AcquisitionChance['probabilityBounds']
  continuationUncalculated?: boolean
  exaltRecovery?: boolean
  blocked?: boolean
  terminal: boolean
  goalMatched?: boolean
}

export function branchOverviewKey(branch: SessionBranch) {
  if (!branch.continuation && !branch.goalMatched) return null
  return `${branch.step}.${branch.stateIndex}.${branch.continuation?.policy ?? 'complete'}`
}

type ObservedOutcome = BranchOutcome & { drawPartial?: boolean }

export function observedBranchChance(
  branch: SessionBranch,
): AcquisitionChance | undefined {
  if (branch.outcomeProbabilityBounds)
    return {
      probability: null,
      probabilityBounds: branch.outcomeProbabilityBounds,
    }
  if (branch.outcomeProbability != null)
    return { probability: branch.outcomeProbability }
}

// A choice is made before observing its outcome. Index histories once and only build
// the children of a displayed path when needed. Different choices stay separate.
function indexRouteBranches(result: AcquisitionResult, request: CreateRequest) {
  type Decision = {
    continuations: Map<string, SessionBranch[]>
    examples: BranchOutcome[]
    recovery?: {
      outcomes: Map<number, ObservedOutcome>
      completed: Map<number, SessionBranch[]>
    }
  }
  const visits: { decision: Decision; current: string }[][] = []
  const histories = new Map<string, number>()
  const decisions = new Map<string, Decision>()
  const examples = new Map<string, BranchOutcome[]>()
  const examplesByVisit = new Map<string, BranchOutcome[]>()
  const recoveryByVisit = new Map<string, ObservedOutcome[]>()
  const recoveryByInput = new Map<string, ObservedOutcome[]>()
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
      event.action === 'REVEAL' ? stateIndex : null,
    ])
    return { key, removedQualityCap, consumedSlot, remainingSlots }
  }
  for (const point of result.branchPoints ?? []) {
    const route = result.routes[point.routeIndex]
    if (!route?.steps[point.stepIndex]) continue
    const outcomes = point.outcomes.filter((outcome) => !outcome.exaltRecovery)
    if (outcomes.length) {
      const inputKey = input(route, point.stepIndex)
      examples.set(
        inputKey,
        outcomes.map((outcome) => ({ ...outcome, goalMatched: false })),
      )
      examplesByVisit.set(`${point.routeIndex}/${point.stepIndex}`, outcomes)
      for (const visit of point.equivalentVisits ?? []) {
        examplesByVisit.set(`${visit.routeIndex}/${visit.stepIndex}`, outcomes)
      }
    }
    const observedHere = point.outcomes
      .filter((outcome) => outcome.exaltRecovery)
      .map((outcome) => ({ ...outcome, drawPartial: point.partial === true }))
    if (observedHere.length) {
      recoveryByVisit.set(
        `${point.routeIndex}/${point.stepIndex}`,
        observedHere,
      )
      for (const visit of point.equivalentVisits ?? []) {
        recoveryByVisit.set(
          `${visit.routeIndex}/${visit.stepIndex}`,
          observedHere,
        )
      }
      recoveryByInput.set(
        input(route, point.stepIndex),
        observedHere.map((outcome) => ({
          ...outcome,
          continuations: [],
          blocked: false,
          goalMatched: false,
        })),
      )
    }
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
      const observedHere = examplesByVisit.get(`${index}/${depth}`)
      if (observedHere) decision.examples = observedHere
      // The same input and grade can produce the same actual roll on a different history.
      // Completion and verified suffixes belong to the originating history and its proven equivalents.
      if (!decision.recovery) {
        const shared = recoveryByInput.get(inputKey)
        const rolls =
          event.acquired.length || event.dummy
            ? shared
            : shared?.filter((outcome) => outcome.drawPartial)
        if (rolls?.length)
          decision.recovery = {
            outcomes: new Map(
              rolls.map((outcome) => [outcome.stateIndex, outcome]),
            ),
            completed: new Map(),
          }
      }
      for (const example of recoveryByVisit.get(`${index}/${depth}`) ?? []) {
        const recovery = (decision.recovery ??= {
          outcomes: new Map(),
          completed: new Map(),
        })
        recovery.outcomes.set(example.stateIndex, example)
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
  // A recovery can begin at one particular item even when another draw acquired the same set of goals.
  for (const { continuations, recovery } of decisions.values()) {
    if (!recovery) continue
    for (const [key, candidates] of continuations) {
      const ordinary: SessionBranch[] = []
      for (const candidate of candidates) {
        if (recovery.outcomes.has(candidate.stateIndex)) {
          let sameState = recovery.completed.get(candidate.stateIndex)
          if (!sameState)
            recovery.completed.set(candidate.stateIndex, (sameState = []))
          sameState.push(candidate)
        } else ordinary.push(candidate)
      }
      if (ordinary.length) continuations.set(key, ordinary)
      else continuations.delete(key)
    }
  }
  function collectBranches(
    routeIndex: number,
    from: number,
    eligible?: ReadonlySet<number>,
    recoveryMatches = eligible,
  ) {
    const route = result.routes[routeIndex]!
    const groups: { step: number; branches: SessionBranch[] }[] = []
    for (let i = from; i < (route.exaltFinishFrom ?? route.steps.length); i++) {
      const { decision, current } = visits[routeIndex]![i]!
      const step = route.steps[i]!
      // Compare completed continuations after the step, including a retained reveal or repeat result.
      if (step.action === 'DIVINE') continue
      const options = new Map<string, SessionBranch | null>()
      for (const [key, candidates] of decision.continuations) {
        if (key !== current)
          options.set(
            key,
            candidates.find((b) => !eligible || eligible.has(b.route)) ?? null,
          )
      }
      const examples: ObservedOutcome[] = decision.recovery
        ? [...decision.examples, ...decision.recovery.outcomes.values()]
        : decision.examples
      for (const example of examples) {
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
          ...((step.lucky && example.acquired.length) ||
          (step.dummy && example.acquired.length) ||
          (step.action.endsWith('EXALTED') &&
            example.acquired.some((n) => !step.acquired.includes(n)))
            ? { lucky: true }
            : {}),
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
        const branch: SessionBranch = {
          route: routeIndex,
          step: i + 1,
          stateIndex: example.stateIndex,
          event,
          ...observation,
          terminal: true,
          ...(example.goalMatched ? { goalMatched: true } : {}),
          blocked: !!example.blocked,
          ...(example.exaltRecovery ? { exaltRecovery: true } : {}),
          ...(example.outcomeProbability != null
            ? { outcomeProbability: example.outcomeProbability }
            : {}),
          ...(example.outcomeProbabilityBounds
            ? { outcomeProbabilityBounds: example.outcomeProbabilityBounds }
            : {}),
        }
        if (!example.exaltRecovery) {
          if (
            (example.goalMatched || !step.action.endsWith('EXALTED')) &&
            !options.has(key)
          )
            options.set(key, branch)
          continue
        }
        const currentState = example.stateIndex === route.stateIndices[i]
        const stateKey = `recovery/${example.stateIndex}`
        const candidates =
          decision.recovery?.completed.get(example.stateIndex) ?? []
        const covered = new Set<number>()
        for (const continuation of example.continuations ?? []) {
          const matches = candidates.filter((b) =>
            sameContinuation(
              result.routes[b.route]!,
              b.step,
              continuation.route,
            ),
          )
          for (const match of matches) covered.add(match.route)
          if (currentState && matches.some((b) => b.route === routeIndex))
            continue
          if (
            matches.length &&
            !matches.some(
              (b) => !recoveryMatches || recoveryMatches.has(b.route),
            )
          )
            continue
          options.set(`${stateKey}/${continuation.policy}`, {
            ...branch,
            continuation,
          })
        }
        const alternative = candidates.find(
          (b) =>
            b.route !== routeIndex &&
            !covered.has(b.route) &&
            (!eligible || eligible.has(b.route)),
        )
        if (alternative)
          options.set(stateKey, {
            ...alternative,
            exaltRecovery: true,
            ...(branch.outcomeProbability != null
              ? { outcomeProbability: branch.outcomeProbability }
              : {}),
            ...(branch.outcomeProbabilityBounds
              ? { outcomeProbabilityBounds: branch.outcomeProbabilityBounds }
              : {}),
          })
        else if (
          (example.goalMatched || example.drawPartial) &&
          !currentState &&
          !candidates.length &&
          !example.continuations?.length
        )
          options.set(stateKey, {
            ...branch,
            ...(example.drawPartial && !example.goalMatched
              ? { continuationUncalculated: true }
              : {}),
          })
      }
      options.delete(current)
      const branches = [...options.values()].filter((b) => b !== null)
      if (branches.length) groups.push({ step: i + 1, branches })
    }
    return groups
  }

  return collectBranches
}

export function routeBranches(
  result: AcquisitionResult,
  request: CreateRequest,
) {
  const collectBranches = indexRouteBranches(result, request)
  return (
    routeIndex: number,
    from: number,
    eligible?: ReadonlySet<number>,
    recoveryMatches = eligible,
  ) =>
    collectBranches(routeIndex, from, eligible, recoveryMatches).map(
      ({ step, branches }) => ({
        step,
        branches: mergeCompletedBranches(
          result,
          branches,
          routeIndex,
          step,
          `${request.clientRequestId}/${routeIndex}/${step - 1}`,
        ),
      }),
    )
}

/** Restore the witnessed roll directly, regardless of which items the list merges or filters. */
export function resolveBranchOverview(
  result: AcquisitionResult,
  request: CreateRequest,
  routeIndex: number,
  key: string,
) {
  for (const { branches } of indexRouteBranches(result, request)(
    routeIndex,
    0,
  )) {
    const branch = branches.find(
      (candidate) => branchOverviewKey(candidate) === key,
    )
    if (branch) return branch
  }
}

/** Ordinary sessions already carry the cumulative chance of the observed state. */
function conditionalSuffix(route: AcquisitionRoute, from: number) {
  if (from === route.steps.length) return route.probability == null ? null : 1
  const reached =
    from === 0 ? 1 : route.steps[from - 1]?.reachChance?.probability
  return route.probability != null && reached != null && reached > 0
    ? route.probability / reached
    : null
}

/** Exact actions, uses, odds and final goal rolls identify the same continuation. */
function completionKey(
  result: AcquisitionResult,
  route: AcquisitionRoute,
  from: number,
  probability: number | null,
  finalIndex = route.stateIndices.at(-1),
) {
  if (probability == null || finalIndex == null) return null
  const final = result.states[finalIndex]
  if (!final) return null
  const targets = new Set(
    result.cards[route.cardIndex]?.options.flatMap(
      (option) => option.modifierIds,
    ),
  )
  const { explicits, ...board } = final
  return JSON.stringify([
    route.cardIndex,
    probability,
    route.steps.slice(from).map((step, i) => ({
      method: choiceKey(step),
      chance: step.chance,
      expectedUses: step.expectedUses,
      fractured: step.fracturedModifierId,
      consumedSlot: !!step.consumedDesecratedSlot,
      acquired:
        route.exaltFinishFrom != null && from + i >= route.exaltFinishFrom
          ? undefined
          : step.acquired,
      lost: step.lost,
    })),
    board,
    explicits
      .filter((modifier) => targets.has(modifier.modifierId))
      .sort((a, b) => a.modifierId.localeCompare(b.modifierId)),
  ])
}

function continuationKey(result: AcquisitionResult, branch: SessionBranch) {
  const suffix = branch.continuation?.route
  if (suffix) return completionKey(result, suffix, 0, suffix.probability)
  const route = result.routes[branch.route]!
  if (!branch.terminal)
    return completionKey(
      result,
      route,
      branch.step,
      conditionalSuffix(route, branch.step),
    )
  if (branch.goalMatched)
    return completionKey(
      result,
      { ...route, steps: [] },
      0,
      1,
      branch.stateIndex,
    )
  return null
}

function mergeCompletedBranches(
  result: AcquisitionResult,
  branches: SessionBranch[],
  routeIndex: number,
  step: number,
  seed: string,
) {
  const route = result.routes[routeIndex]!
  const main = completionKey(
    result,
    route,
    step,
    conditionalSuffix(route, step),
  )
  const displayed: SessionBranch[] = []
  const methods = new Map<
    string,
    { index: number; outcomes: Map<number, SessionBranch> }
  >()
  const finalDraw =
    step === route.steps.length ? route.steps[step - 1] : undefined
  for (const branch of branches) {
    // A final target Exalt already includes all rolls that satisfy that same goal.
    if (
      finalDraw?.action.endsWith('EXALTED') &&
      finalDraw.acquired.length > 0 &&
      !finalDraw.dummy &&
      branch.goalMatched &&
      !branch.continuation &&
      JSON.stringify(branch.event.acquired) ===
        JSON.stringify(finalDraw.acquired) &&
      branch.event.lost.length === 0 &&
      finalDraw.lost.length === 0
    )
      continue
    const key = continuationKey(result, branch)
    if (key === null) {
      displayed.push(branch)
      continue
    }
    if (key === main) continue
    let entry = methods.get(key)
    if (!entry) {
      entry = { index: displayed.length, outcomes: new Map() }
      methods.set(key, entry)
      displayed.push(branch)
    }
    // One concrete observation can have two policy names.
    if (!entry.outcomes.has(branch.stateIndex))
      entry.outcomes.set(branch.stateIndex, branch)
  }
  let hash = 2166136261
  for (const char of seed) hash = Math.imul(hash ^ char.charCodeAt(0), 16777619)
  for (const { index, outcomes } of methods.values()) {
    if (outcomes.size === 1) continue
    const items = [...outcomes.values()]
    if (
      items.some(
        (item) =>
          item.outcomeProbability == null || item.outcomeProbabilityBounds,
      )
    )
      continue
    const total = items.reduce((sum, item) => sum + item.outcomeProbability!, 0)
    let roll = ((hash >>> 0) / 2 ** 32) * total
    const sample =
      items.find((item) => (roll -= item.outcomeProbability!) < 0) ?? items[0]!
    displayed[index] = { ...sample, groupedOutcomeProbability: total }
  }
  return displayed
}

/** Same actions, observations and actual states denote the same continuation in the original results. */
function sameContinuation(
  original: AcquisitionRoute,
  from: number,
  suffix: AcquisitionRoute,
) {
  return (
    original.steps.length === from + suffix.steps.length &&
    suffix.steps.every((step, i) => {
      const other = original.steps[from + i]!
      return (
        original.stateIndices[from + i] === suffix.stateIndices[i] &&
        choiceKey(other) === choiceKey(step) &&
        other.fracturedModifierId === step.fracturedModifierId &&
        !!other.consumedDesecratedSlot === !!step.consumedDesecratedSlot &&
        JSON.stringify([other.acquired, other.lost]) ===
          JSON.stringify([step.acquired, step.lost])
      )
    })
  )
}

/** Reaching the parent, observing the roll and completing the suffix are distinct events. */
export function branchCompletionChance(
  result: AcquisitionResult,
  branch: SessionBranch,
  grouped: boolean,
): AcquisitionChance {
  const parent = result.routes[branch.route]!
  const before: AcquisitionChance | null | undefined =
    branch.step === 1
      ? { probability: 1 }
      : parent.steps[branch.step - 2]?.reachChance
  const observed =
    grouped && branch.groupedOutcomeProbability != null
      ? { probability: branch.groupedOutcomeProbability }
      : observedBranchChance(branch)
  const suffix =
    branch.continuation?.route ??
    (branch.goalMatched ? { probability: 1 } : undefined)
  if (!before || !observed || !suffix) return { probability: null }
  const parts: AcquisitionChance[] = [before, observed, suffix]
  if (parts.every((part) => part.probability != null))
    return { probability: parts.reduce((p, part) => p * part.probability!, 1) }
  if (
    !parts.every((part) => part.probability != null || part.probabilityBounds)
  )
    return { probability: null }
  return {
    probability: null,
    probabilityBounds: {
      lower: parts.reduce(
        (p, part) => p * (part.probability ?? part.probabilityBounds!.lower),
        1,
      ),
      upper: parts.reduce(
        (p, part) => p * (part.probability ?? part.probabilityBounds!.upper),
        1,
      ),
    },
  }
}

/** Combine the witnessed original prefix and the verified continuation of this particular item. */
export function branchExampleRoute(
  result: AcquisitionResult,
  branch: SessionBranch,
): AcquisitionRoute {
  const parent = result.routes[branch.route]!
  const suffix = branch.continuation?.route
  const chance = observedBranchChance(branch)
  const event = {
    ...branch.event,
    ...(chance ? { chance } : {}),
    ...(branch.continuation?.policy === 'CONSUME' ? { dummy: true } : {}),
  }
  // A suffix's reachChance starts at the observed item. It cannot describe a prefix from the original start.
  const steps = [
    ...parent.steps.slice(0, branch.step - 1),
    event,
    ...(suffix?.steps.map((step) => ({ ...step, reachChance: null })) ?? []),
  ]
  return {
    cardIndex: parent.cardIndex,
    order: steps.flatMap((s) => s.acquired),
    steps,
    ...branchCompletionChance(result, branch, false),
    stateIndices: [
      ...parent.stateIndices.slice(0, branch.step - 1),
      branch.stateIndex,
      ...(suffix?.stateIndices ?? []),
    ],
  }
}
