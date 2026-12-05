import { expect, it } from 'vitest'
import { requestFixture } from '../path-tree/fixtures.test-support'
import type { ConcreteItem } from '../workbenchApi'
import type {
  AcquisitionResult,
  AcquisitionRoute,
  AcquisitionStep,
  BranchOutcome,
} from './acquisitionRouteApi'
import { acquisitionRouteFilm } from './acquisitionRouteFilm'
import {
  branchExampleRoute,
  branchOverviewKey,
  observedBranchChance,
  resolveBranchOverview,
  routeBranches,
} from './routeBranches'

function step(action: string, acquired: number[] = []): AcquisitionStep {
  return { action, omens: [], acquired, lost: [] }
}

function route(
  steps: AcquisitionStep[],
  stateIndices: number[],
  probability: number,
): AcquisitionRoute {
  return {
    cardIndex: 0,
    order: steps.flatMap((s) => s.acquired),
    steps,
    stateIndices,
    probability,
  }
}

function setup() {
  const input = requestFixture()
  input.start.item = { ...input.start.item, rarity: 'MAGIC' }
  const state = (...ids: string[]): ConcreteItem => ({
    ...input.start.item,
    rarity: 'RARE',
    catalystQuality: null,
    explicits: [
      ...input.start.item.explicits,
      ...ids.map((modifierId) => ({ modifierId, values: {} })),
    ],
  })
  const states = [
    state('life'),
    state('life', 'cold'),
    state('life', 'cold', 'fire'),
    state('life', 'fire'),
    state('life', 'fire', 'cold'),
    state('life', 'filler'),
    state('life', 'filler', 'cold'),
    state('life', 'filler', 'cold', 'fire'),
  ]
  const prefix = step('REGAL', [1])
  const cold = step('EXALTED', [2])
  const fire = step('EXALTED', [3])
  const acquire = route(
    [
      {
        ...cold,
        chance: { probability: 0.5 },
        reachChance: { probability: 0.5 },
      },
    ],
    [4],
    0.5,
  )
  const keep = route([cold, fire], [6, 7], 0.25)
  const consume = route([step('CHAOS', [2]), fire], [1, 2], 0.125)
  const outcomes: BranchOutcome[] = [
    {
      stateIndex: 3,
      acquired: [3],
      lost: [],
      consumedDesecratedSlot: false,
      exaltRecovery: true,
      outcomeProbability: 0.2,
      continuations: [{ policy: 'ACQUIRE', route: acquire }],
    },
    {
      stateIndex: 5,
      acquired: [],
      lost: [],
      consumedDesecratedSlot: false,
      exaltRecovery: true,
      outcomeProbability: 0.7,
      continuations: [
        { policy: 'KEEP', route: keep },
        { policy: 'CONSUME', route: consume },
      ],
    },
  ]
  const result: AcquisitionResult = {
    cards: [
      {
        options: ['life', 'cold', 'fire'].map((id, i) => ({
          number: i + 1,
          modifierIds: [id],
        })),
      },
    ],
    routes: [route([prefix, cold, fire], [0, 1, 2], 0.04)],
    states,
    complete: false,
    branchPoints: [{ routeIndex: 0, stepIndex: 1, outcomes }],
  }
  return { input, result, outcomes, prefix, cold, fire }
}

it('keeps ACQUIRE and both decisions after the same missed Exalted Orb', () => {
  const { input, result } = setup()
  const groups = routeBranches(result, input)(0, 0)
  expect(groups.map((g) => g.step)).toEqual([2])
  expect(groups[0]!.branches).toHaveLength(3)
  expect(groups[0]!.branches).toEqual(
    expect.arrayContaining([
      expect.objectContaining({
        stateIndex: 3,
        terminal: true,
        outcomeProbability: 0.2,
        continuation: expect.objectContaining({ policy: 'ACQUIRE' }),
      }),
      ...['KEEP', 'CONSUME'].map((policy) =>
        expect.objectContaining({
          stateIndex: 5,
          terminal: true,
          outcomeProbability: 0.7,
          continuation: expect.objectContaining({ policy }),
        }),
      ),
    ]),
  )
})

it.each([
  { policy: 'ACQUIRE', indices: [0, 3, 4], order: [1, 3, 2], probability: 0.5 },
  {
    policy: 'KEEP',
    indices: [0, 5, 6, 7],
    order: [1, 2, 3],
    probability: 0.25,
  },
  {
    policy: 'CONSUME',
    indices: [0, 5, 1, 2],
    order: [1, 2, 3],
    probability: 0.125,
  },
])(
  'joins the verified prefix, observation and $policy suffix in the playable film',
  ({ policy, indices, order, probability }) => {
    const { input, result } = setup()
    const branches = routeBranches(result, input)(0, 0)[0]!.branches
    const branch = branches.find((b) => b.continuation?.policy === policy)!
    expect(branch.continuation?.route.probability).toBe(probability)
    const joined = branchExampleRoute(result, branch)
    expect(joined.stateIndices).toEqual(indices)
    expect(joined.steps[0]).toEqual(result.routes[0]!.steps[0])
    expect(joined.steps[1]).toEqual({
      ...branch.event,
      chance: { probability: branch.outcomeProbability },
      ...(policy === 'CONSUME' ? { dummy: true } : {}),
    })
    const suffix = branch.continuation!.route.steps
    expect(joined.steps.slice(2).map((s) => s.action)).toEqual(
      suffix.map((s) => s.action),
    )
    expect(joined.steps.slice(2).map((s) => s.chance)).toEqual(
      suffix.map((s) => s.chance),
    )
    expect(joined.steps.slice(2).every((s) => s.reachChance == null)).toBe(true)
    expect(joined.order).toEqual(order)
    expect(joined.probability).toBeNull()
    const film = acquisitionRouteFilm(input, { ...result, routes: [joined] }, 0)
    expect(film?.frames.map((f) => f.state)).toEqual([
      input.start.item,
      ...indices.map((index) => result.states[index]),
    ])
  },
)

it.each([true, false])(
  'offers a dummy Exalted incident without a suffix only if the item already meets the goal (%s)',
  (goalMatched) => {
    const { input, result, outcomes } = setup()
    const point = result.branchPoints![0]!
    result.routes[point.routeIndex]!.steps[point.stepIndex]!.dummy = true
    point.outcomes = [
      {
        ...outcomes[0]!,
        goalMatched,
        continuations: [],
      },
    ]
    const branches = routeBranches(result, input)(0, 0).flatMap(
      (group) => group.branches,
    )
    if (!goalMatched) {
      expect(branches).toHaveLength(0)
      return
    }
    expect(branches).toEqual([
      expect.objectContaining({
        event: expect.objectContaining({ lucky: true }),
        terminal: true,
        goalMatched: true,
      }),
    ])
  },
)

it('links an identical completed route once and respects the eligible-route filter', () => {
  const { input, result, prefix, fire, cold } = setup()
  result.routes.push(route([prefix, fire, cold], [0, 3, 4], 0.1))
  const branches = routeBranches(result, input)
  const options = (ids: number[]) =>
    branches(0, 0, new Set(ids)).flatMap((group) => group.branches)
  const visible = options([0, 1]).filter((b) => b.stateIndex === 3)
  expect(visible).toHaveLength(1)
  expect(visible[0]?.continuation?.policy).toBe('ACQUIRE')
  // Only the original record exceeded its price cap. Price the witnessed continuation separately.
  expect(
    branches(0, 0, new Set([0]), new Set([0, 1]))
      .flatMap((group) => group.branches)
      .filter((b) => b.stateIndex === 3)
      .map((b) => b.continuation?.policy),
  ).toEqual(['ACQUIRE'])
  expect(options([0]).some((b) => b.stateIndex === 3)).toBe(false)
  expect(
    options([0])
      .map((b) => b.continuation?.policy)
      .sort(),
  ).toEqual(['CONSUME', 'KEEP'])
})

it('offers the other policy for the currently observed item and omits the selected continuation', () => {
  const { input, result, prefix, cold, fire } = setup()
  const missed = step('EXALTED')
  const keepRoute = route([prefix, missed, cold, fire], [0, 5, 6, 7], 0.175)
  const keepIndex = result.routes.push(keepRoute) - 1
  const branches = routeBranches(result, input)(keepIndex, 0)
    .flatMap((group) => group.branches)
    .filter((branch) => branch.step === 2 && branch.stateIndex === 5)
  expect(branches.map((branch) => branch.continuation?.policy)).toEqual([
    'CONSUME',
  ])
  expect(branchExampleRoute(result, branches[0]!).stateIndices).toEqual([
    0, 5, 1, 2,
  ])
})

it('shares the Exalted draw at the same item but keeps recovery proofs with the verified history', () => {
  const { input, result, cold, fire } = setup()
  const otherPrefix = step('GREATER_REGAL', [1])
  const otherRoute = route([otherPrefix, cold, fire], [0, 1, 2], 0.04)
  const otherIndex = result.routes.push(otherRoute) - 1
  const branches = routeBranches(result, input)
  const verified = branches(0, 1).flatMap((group) => group.branches)
  expect(verified.map((b) => b.continuation?.policy).sort()).toEqual([
    'ACQUIRE',
    'CONSUME',
    'KEEP',
  ])
  const observed = branches(otherIndex, 1).flatMap((group) => group.branches)
  expect(observed).toEqual([])
})

it('attaches shared proofs only to declared visits and uses the selected history for their prefix', () => {
  const { input, result, cold, fire } = setup()
  const alternative = [step('EXALTED'), step('ANNULMENT', [1])]
  const index =
    result.routes.push(
      route([...alternative, cold, fire], [5, 0, 1, 2], 0.03),
    ) - 1
  result.branchPoints![0]!.equivalentVisits = [
    { routeIndex: index, stepIndex: 2 },
  ]
  const choices = routeBranches(result, input)(index, 2).flatMap(
    (group) => group.branches,
  )
  expect(choices.map((b) => b.continuation?.policy).sort()).toEqual([
    'ACQUIRE',
    'CONSUME',
    'KEEP',
  ])
  for (const b of choices) {
    const example = branchExampleRoute(result, b)
    expect(example.steps.slice(0, 2)).toEqual(alternative)
    expect(example.stateIndices.slice(0, 3)).toEqual([5, 0, b.stateIndex])
  }
})

it.each([true, false])(
  'keeps a terminal roll local to the history that completed quality (recovery: %s)',
  (exaltRecovery) => {
    const { input, result, prefix, cold, fire, outcomes } = setup()
    result.routes.push(
      route([prefix, step('QUALITY_40'), cold, fire], [0, 0, 1, 2], 0.1),
    )
    result.branchPoints = [
      {
        routeIndex: 1,
        stepIndex: 2,
        outcomes: [
          {
            ...outcomes[0]!,
            exaltRecovery,
            goalMatched: true,
            continuations: [],
          },
        ],
      },
    ]
    const branches = routeBranches(result, input)
    expect(branches(0, 1).flatMap((group) => group.branches)).toEqual([])
    expect(branches(1, 2).flatMap((group) => group.branches)).toEqual([
      expect.objectContaining({ terminal: true, goalMatched: true }),
    ])
    const equivalent = route(
      [prefix, step('CATALYST_REAVER'), step('QUALITY_40'), cold, fire],
      [0, 0, 0, 1, 2],
      0.1,
    )
    const index = result.routes.push(equivalent) - 1
    result.branchPoints[0]!.equivalentVisits = [
      { routeIndex: index, stepIndex: 3 },
    ]
    expect(
      routeBranches(result, input)(index, 3).flatMap((group) => group.branches),
    ).toEqual([expect.objectContaining({ terminal: true, goalMatched: true })])
  },
)

it('merges equivalent recovery methods by outcome, counting each physical observation once', () => {
  const { input, result, outcomes } = setup()
  const original = outcomes[1]!
  const keep = original.continuations![0]!
  original.outcomeProbability = 0.3
  original.continuations = [keep, { ...keep, policy: 'CONSUME' }]
  const another = result.states.length
  for (const state of result.states.slice(5, 8)) {
    result.states.push({
      ...state,
      explicits: state.explicits.map((modifier) =>
        modifier.modifierId === 'filler'
          ? { ...modifier, modifierId: 'other-filler' }
          : modifier,
      ),
    })
  }
  outcomes.push({
    ...original,
    stateIndex: another,
    outcomeProbability: 0.2,
    continuations: [
      {
        policy: 'KEEP',
        route: { ...keep.route, stateIndices: [another + 1, another + 2] },
      },
      {
        policy: 'CONSUME',
        route: {
          ...keep.route,
          probability: 0.249999,
          stateIndices: [another + 1, another + 2],
        },
      },
    ],
  })

  const branchIndex = routeBranches(result, input)
  const branches = branchIndex(0, 0)[0]!.branches.filter(
    (branch) => !branch.event.acquired.length,
  )
  expect(branches).toHaveLength(2)
  const merged = branches.find(
    (branch) => branch.groupedOutcomeProbability === 0.5,
  )!
  expect(merged.continuation?.route.probability).toBe(0.25)
  const probability = merged.stateIndex === another ? 0.2 : 0.3
  expect(observedBranchChance(merged)).toEqual({ probability })
  const example = branchExampleRoute(result, merged)
  expect(example.stateIndices[1]).toBe(merged.stateIndex)
  expect(example.steps[1]!.chance).toEqual({ probability })
  expect(branches.find((branch) => branch !== merged)?.outcomeProbability).toBe(
    0.2,
  )

  // The normal route matching the sampled suffix can disappear from the list.
  // Reloading an overview rebuilds the index without that filter.
  result.routes.push(example)
  const rebuilt = routeBranches(result, input)
  const filtered = rebuilt(0, 0, new Set([0]))[0]!.branches.find(
    (branch) => branch.continuation?.route.probability === 0.25,
  )!
  expect(filtered.stateIndex).not.toBe(merged.stateIndex)
  const stillGrouped = rebuilt(0, 0)[0]!.branches.find(
    (branch) => branch.groupedOutcomeProbability === 0.5,
  )!
  expect(stillGrouped.stateIndex).toBe(merged.stateIndex)
  const restored = resolveBranchOverview(
    result,
    input,
    0,
    branchOverviewKey(filtered)!,
  )!
  expect(restored.stateIndex).toBe(filtered.stateIndex)
  expect(branchExampleRoute(result, restored)).toEqual(
    branchExampleRoute(result, filtered),
  )
})
