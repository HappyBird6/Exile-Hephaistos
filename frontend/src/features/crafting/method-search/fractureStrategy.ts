import type { PriceSnapshot } from '../currency-prices/api'
import { costAccumulator } from '../currency-prices/decimalAmount'
import type { CraftingCost } from '../currency-prices/cost'
import type {
  AcquisitionResult,
  AcquisitionStep,
  AcquisitionRoute,
  FractureStrategy,
} from './acquisitionRouteApi'
import {
  acquisitionRouteCost,
  assumesEligibleReveal,
} from './acquisitionRouteFilm'
import { validStepChance } from '../workbenchHistory'

type FractureSession = {
  key: string
  chance: FractureStrategy['successChance']
  assumesReveal: boolean
  cost: CraftingCost
  lucky: boolean
  removalSteps: Map<AcquisitionRoute, number[]>
  outcomes: Map<string, number[]>
}

/** The material is chosen before its target, losses and slot consumption are observed. */
export function choiceKey(step: AcquisitionStep) {
  return JSON.stringify([
    step.action,
    [...step.omens].sort(),
    step.socketIndex,
    step.repeatTarget,
    step.repeatUntilHit ?? false,
    step.maxUses,
  ])
}
function outcomeKey(step: AcquisitionStep) {
  return JSON.stringify([
    [...step.acquired].sort((a, b) => a - b),
    [...step.lost].sort((a, b) => a - b),
    step.fracturedModifierId,
    step.consumedDesecratedSlot ?? false,
    step.dummy ?? false,
  ])
}

type CostHistory = Map<string, Map<string, CostHistory>>

/** A policy pays for an action once when its preceding observations are reached. */
function strategyHistory(
  routes: AcquisitionRoute[],
  market: PriceSnapshot | null | undefined,
) {
  const root: CostHistory = new Map()
  const visits = new Map<AcquisitionRoute, Map<string, CostHistory>[]>()
  const exalted = costAccumulator(),
    divine = costAccumulator()
  const unknown = new Set<string>()
  const retryMaterials: NonNullable<CraftingCost['retryMaterials']> = []
  let incomplete = false,
    hasCosts = false,
    unknownUses = false
  for (const route of routes) {
    let node = root
    const choices: Map<string, CostHistory>[] = []
    visits.set(route, choices)
    route.steps.forEach((step, i) => {
      const choice = choiceKey(step)
      let children = node.get(choice)
      if (!children) {
        children = new Map()
        node.set(choice, children)
        const cost = acquisitionRouteCost({ ...route, steps: [step] }, market)
        const previous = route.steps[i - 1]
        // Early stored responses supplied the exact first fracture draw without a cumulative field.
        const reach =
          previous?.reachChance ??
          (i === 1 && previous?.action === 'FRACTURING'
            ? previous.chance
            : undefined)
        const lo =
          i === 0
            ? 1
            : (reach?.probability ?? reach?.probabilityBounds?.lower ?? 0)
        const hi =
          i === 0
            ? 1
            : (reach?.probability ?? reach?.probabilityBounds?.upper ?? 1)
        if (hi > 0 && cost.hasCosts) {
          hasCosts = true
          incomplete ||=
            cost.incomplete ||
            (lo !== hi && (cost.exalted > 0 || cost.divine > 0))
          unknownUses ||= !!cost.unknownUses
          cost.unknown.forEach((id) => unknown.add(id))
          if (cost.retryMaterials) retryMaterials.push(...cost.retryMaterials)
          exalted.add(cost.exalted, lo)
          divine.add(cost.divine, lo)
        }
      }
      choices.push(children)
      const observation = outcomeKey(step)
      let next = children.get(observation)
      if (!next) {
        next = new Map()
        children.set(observation, next)
      }
      node = next
    })
  }
  // Each route records only the observations at which the chosen policy actually branches.
  const removalSteps = new Map<AcquisitionRoute, number[]>()
  for (const [route, choices] of visits) {
    const after = route.fractureStrategy!.stepIndex
    removalSteps.set(
      route,
      choices.flatMap((children, i) =>
        i > after && children.size > 1 ? [i] : [],
      ),
    )
  }
  const cost: CraftingCost = {
    exalted: exalted.total(),
    divine: divine.total(),
    unknown: [...unknown],
    incomplete,
    hasCosts,
    ...(unknownUses ? { unknownUses } : {}),
    ...(retryMaterials.length ? { retryMaterials } : {}),
  }
  return { cost, removalSteps }
}

export function fractureSessions(
  result: AcquisitionResult,
  market: PriceSnapshot | null | undefined,
) {
  const groups = new Map<string, number[]>()
  result.routes.forEach((route, i) => {
    const meta = route.fractureStrategy
    if (!meta) return
    const key = JSON.stringify(['fracture', route.cardIndex, meta.decisionId])
    const group = groups.get(key)
    if (group) group.push(i)
    else groups.set(key, [i])
  })
  const byIndex = new Map<number, FractureSession>()
  for (const [key, indices] of groups) {
    const routes = indices.map((i) => result.routes[i]!)
    const { stepIndex, successChance, baselineChance } =
      routes[0]!.fractureStrategy!
    const outcomes = new Map<string, number[]>()
    for (const i of indices) {
      const id = result.routes[i]!.steps[stepIndex]?.fracturedModifierId
      if (!id) continue
      const leaves = outcomes.get(id)
      if (leaves) leaves.push(i)
      else outcomes.set(id, [i])
    }
    if (
      !validStepChance(successChance) ||
      !validStepChance(baselineChance) ||
      !routes.every((route) => {
        const meta = route.fractureStrategy!
        const step = route.steps[stepIndex]
        const id = step?.fracturedModifierId
        if (
          !id ||
          meta.stepIndex !== stepIndex ||
          !validStepChance(meta.conditionalChance) ||
          step.action !== 'FRACTURING' ||
          step.chance?.probability == null ||
          Math.abs(step.chance.probability - 1 / outcomes.size) > 1e-12
        )
          return false
        return true
      })
    )
      continue
    const session = {
      key,
      chance: successChance,
      ...strategyHistory(routes, market),
      outcomes,
      assumesReveal: routes.some((route) =>
        route.steps.some(assumesEligibleReveal),
      ),
      lucky: routes.some((route) => route.lucky),
    }
    for (const index of indices) byIndex.set(index, session)
  }
  return byIndex
}
