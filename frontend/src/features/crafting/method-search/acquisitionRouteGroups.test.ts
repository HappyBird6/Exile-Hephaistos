import { expect, it } from 'vitest'
import { requestFixture } from '../path-tree/fixtures.test-support'
import type { ConcreteItem } from '../workbenchApi'
import { acquisitionGroupKeys } from './acquisitionRouteGroups'
import type {
  AcquisitionResult,
  AcquisitionRoute,
  AcquisitionStep,
} from './acquisitionRouteApi'

function blockOrders() {
  const start: ConcreteItem = {
    ...requestFixture().start.item,
    rarity: 'RARE',
    catalystQuality: null,
    explicits: [{ modifierId: 'seed', values: { roll: 1 } }],
  }
  const result: AcquisitionResult = {
    complete: true,
    routes: [],
    states: [],
    cards: [{ options: [] }],
  }
  const actions = ['EXALTED', 'PERFECT_EXALTED', 'GREATER_EXALTED', 'EXALTED']
  for (const order of [
    [1, 2, 3, 4],
    [3, 4, 1, 2],
  ]) {
    const steps: AcquisitionStep[] = []
    const stateIndices: number[] = []
    let item = start
    for (let i = 0; i < 6; ++i) {
      steps.push({
        action: 'DIVINE',
        acquired: [],
        lost: [],
        omens: [],
        chance: { probability: 1 },
      })
      item = {
        ...item,
        explicits: [{ modifierId: 'seed', values: { roll: i + 2 } }],
      }
      stateIndices.push(result.states.push(item) - 1)
    }
    let reach = 1
    for (const n of order) {
      const probability = n / 10
      reach *= probability
      steps.push({
        action: actions[n - 1]!,
        acquired: [n],
        lost: [],
        omens: [],
        chance: { probability },
        reachChance: { probability: reach },
      })
      item = {
        ...item,
        explicits: [...item.explicits, { modifierId: 'mod' + n, values: {} }],
      }
      stateIndices.push(result.states.push(item) - 1)
    }
    result.routes.push({
      cardIndex: 0,
      order,
      steps,
      stateIndices,
      probability: 0.0024,
    })
  }
  result.cards[0]!.options = [1, 2, 3, 4].map((number) => ({
    number,
    modifierIds: ['mod' + number],
  }))
  return { result, keys: () => acquisitionGroupKeys(result, start, {}) }
}

it('groups both verified orders after six shared steps while retaining both original records', () => {
  const { result, keys } = blockOrders()
  const original = structuredClone(result)
  const [a, b] = keys()
  expect(a).not.toBeNull()
  expect(a).toBe(b)
  expect(result).toEqual(original)
})

it.each([
  ['conditional chance', { chance: { probability: 0.21 } }],
  ['repeat material consumption', { expectedUses: 2, maxUses: 5 }],
  ['incidental hit', { lucky: true }],
  ['grade', { action: 'EXALTED' }],
  ['omen', { omens: ['Omen_of_Dextral_Exaltation'] }],
] satisfies [string, Partial<AcquisitionStep>][])(
  'keeps different %s separate',
  (_, override) => {
    const { result, keys } = blockOrders()
    Object.assign(result.routes[1]!.steps[6]!, override)
    expect(new Set(keys()).size).toBe(2)
  },
)

it('keeps different final rolls and unverified routes out of the same version list', () => {
  const { result, keys } = blockOrders()
  result.states.at(-1)!.explicits[0] = {
    modifierId: 'seed',
    values: { roll: 8 },
  }
  expect(new Set(keys()).size).toBe(2)
  const second: AcquisitionRoute = { ...result.routes[1]!, probability: null }
  result.routes[1] = second
  expect(keys()[1]).toBeNull()
})

it('allows a shared unmeasured setup before the two blocks', () => {
  const { result, keys } = blockOrders()
  for (const route of result.routes) delete route.steps[0]!.chance
  expect(new Set(keys()).size).toBe(1)
})

it('keeps different options exposed to a random removal in separate methods', () => {
  const { result, keys } = blockOrders()
  // Removing the same seed can instead lose mods 1 or 2 in only the first order.
  for (const route of result.routes) {
    const index = route.steps.findIndex((step) => step.acquired.includes(3))
    route.steps[index]!.action = 'CHAOS'
    for (const stateIndex of route.stateIndices.slice(index))
      result.states[stateIndex]!.explicits = result.states[
        stateIndex
      ]!.explicits.filter((m) => m.modifierId !== 'seed')
  }
  expect(new Set(keys()).size).toBe(2)
})
