import { expect, it } from 'vitest'
import type { PriceSnapshot } from '../currency-prices/api'
import { craftingCost } from '../currency-prices/cost'
import { extractSessionNotation } from '../session-notation/extractSessionNotation'
import { requestFixture } from '../path-tree/fixtures.test-support'
import type { ConcreteItem } from '../workbenchApi'
import {
  fixedSteps,
  hasGradeOverride,
  readRouteGrades,
} from './fixedRouteGrades'
import { planTitle } from './probabilityPresentation'
import { projectedFrames } from './projectedFrame'
import type { AutomaticArrow } from './automaticApi'
import {
  filmRulesetStatus,
  validStepChance,
  projectedWhittlingOutcomes,
  validProjectedCurrencies,
  validStoredFilm,
} from '../workbenchHistory'
import { formatExpectedUses } from '../currency-prices/formatCurrencyAmount'
import type { AcquisitionResult, AcquisitionStep } from './acquisitionRouteApi'
import {
  acquisitionRouteCost,
  acquisitionRouteFilm,
} from './acquisitionRouteFilm'

const request = requestFixture()
const state = request.start.item as ConcreteItem
const snapshot: PriceSnapshot = {
  league: 'test',
  updatedAt: '2026-11-09T00:00:00Z',
  exaltedPerDivine: 100,
  prices: {
    'Flesh Catalyst': { name: 'Flesh Catalyst', divine: 0.02, exalted: 2 },
    'Divine Orb': { name: 'Divine Orb', divine: 1, exalted: 100 },
    'Chaos Orb': { name: 'Chaos Orb', divine: 0.02, exalted: 2 },
    'Omen of Whittling': { name: 'Omen of Whittling', divine: 1, exalted: 100 },
  },
}
function routeFilm(step: Partial<AcquisitionStep>) {
  const result: AcquisitionResult = {
    cards: [{ options: [] }],
    complete: true,
    states: [state],
    routes: [
      {
        cardIndex: 0,
        order: [],
        stateIndices: [0],
        probability: 1,
        steps: [
          { action: 'DIVINE', omens: [], acquired: [], lost: [], ...step },
        ],
      },
    ],
  }
  const film = acquisitionRouteFilm(request, result, 0, 'en')!
  return { film, cost: acquisitionRouteCost(result.routes[0]!, snapshot) }
}
it('preserves a bounded step independently of the session success probability', () => {
  const chance = {
    probability: null,
    probabilityBounds: { lower: 0.02, upper: 0.9 },
  }
  const { film } = routeFilm({ chance })
  expect(film.projectedRouteChance).toEqual({ probability: 1 })
  expect(film.frames[1]?.projectedChance).toEqual(chance)
  expect(
    validStepChance({
      probability: null,
      probabilityBounds: { lower: 0.9, upper: 0.02 },
    }),
  ).toBe(false)
  expect(
    validStepChance({
      probability: 0.95,
      probabilityBounds: chance.probabilityBounds,
    }),
  ).toBe(false)
})
it('restores the three outcomes only for a valid Whittling Chaos combination', () => {
  const omenOutcomes = {
    success: { probability: 0.2 },
    recoverable: { probability: 0.55 },
    failure: { probability: 0.25 },
  }
  for (const side of [
    null,
    'Omen_of_Sinistral_Erasure',
    'Omen_of_Dextral_Erasure',
  ]) {
    const omens = side ? ['Omen_of_Whittling', side] : ['Omen_of_Whittling']
    const step = { action: 'CHAOS', omens, omenOutcomes }
    const { film } = routeFilm(step)
    expect(projectedWhittlingOutcomes(film.frames[1]!)).toEqual(omenOutcomes)
  }
  const plain = routeFilm({ action: 'CHAOS', omens: [], omenOutcomes })
  expect(projectedWhittlingOutcomes(plain.film.frames[1]!)).toBeUndefined()
  const overlaps = routeFilm({
    action: 'CHAOS',
    omens: ['Omen_of_Whittling'],
    omenOutcomes: { ...omenOutcomes, failure: { probability: 0.8 } },
  })
  expect(projectedWhittlingOutcomes(overlaps.film.frames[1]!)).toBeUndefined()
})
it('uses the same verified expected Divine cost in the list and the restored film', () => {
  const { film, cost } = routeFilm({
    expectedUses: 2.5,
    maxUses: 1000,
    chance: { probability: 0.4 },
  })
  const saved = JSON.parse(JSON.stringify(film)) as typeof film
  expect(
    filmRulesetStatus(saved, request.start.provenance.rulesetIdentity),
  ).toBe('current')
  expect(saved.frames[1]!.projectedChance).toEqual({ probability: 0.4 })
  expect(saved.frames[1]!.projectedCurrencies![0]).toMatchObject({
    expectedUses: 2.5,
    maxUses: 1000,
  })
  expect(cost).toMatchObject({ divine: 2.5, exalted: 250, incomplete: false })
  expect(craftingCost(saved, 1, snapshot)).toEqual(cost)
})
it('keeps unknown Divine expectations as a lower bound and preserves explicit one-use intermediate Divine', () => {
  for (const expectedUses of [null, undefined]) {
    const { film, cost } = routeFilm({
      ...(expectedUses === undefined ? {} : { expectedUses }),
      chance: { probability: null },
    })
    expect(film.frames[1]!.projectedChance).toEqual({ probability: null })
    expect(cost).toMatchObject({
      incomplete: true,
      unknownUses: true,
      divine: 1,
    })
    expect(craftingCost(film, 1, snapshot)).toEqual(cost)
  }
  const { film, cost } = routeFilm({ expectedUses: 1 })
  expect(cost).toMatchObject({ divine: 1, incomplete: false })
  expect(film.frames[1]).not.toHaveProperty('projectedChance')
})
it('keeps the concrete tier and omens when the selected action is stored', () => {
  const { film } = routeFilm({
    action: 'GREATER_EXALTED',
    omens: ['Omen_of_Dextral_Exaltation'],
    chance: { probability: 0 },
  })
  expect(film.frames[1]).toMatchObject({
    projectedChance: { probability: 0 },
    projectedCurrencies: [
      {
        currencyId: 'Greater_Exalted_Orb',
        omenIds: ['Omen_of_Dextral_Exaltation'],
      },
    ],
  })
})

it('charges a fresh omen on each verified same-base repeat, including after saving', () => {
  const { film, cost } = routeFilm({
    action: 'CHAOS',
    omens: ['Omen_of_Whittling'],
    expectedUses: 2.5,
    maxUses: 1000,
  })
  expect(cost).toMatchObject({ divine: 2.55, exalted: 255, incomplete: false })
  expect(craftingCost(JSON.parse(JSON.stringify(film)), 1, snapshot)).toEqual(
    cost,
  )
})

it.each([false, true])(
  'keeps unknown Light retry costs in the list and in a saved reveal (shown bone %s)',
  (shownBone) => {
    const slot = { id: 'd', side: 'PREFIX' as const, modifierId: null }
    const hidden = { ...state, desecrated: [slot] }
    const after = {
      ...state,
      desecrated: [{ ...slot, modifierId: 'chosen' }],
      explicits: [
        ...state.explicits,
        { modifierId: 'chosen', values: { life: 3 } },
      ],
    }
    const req = {
      ...request,
      start: {
        ...request.start,
        item: {
          ...request.start.item,
          ...(shownBone ? {} : { desecrated: [slot] }),
        },
      },
    }
    const setup: AcquisitionStep[] = shownBone
      ? [{ action: 'Preserved_Collarbone', omens: [], acquired: [], lost: [] }]
      : []
    const result: AcquisitionResult = {
      cards: [{ options: [] }],
      complete: false,
      states: [hidden, after],
      routes: [
        {
          cardIndex: 0,
          order: [2],
          probability: null,
          stateIndices: shownBone ? [0, 1] : [1],
          steps: [
            ...setup,
            {
              action: 'REVEAL',
              maxUses: 1000,
              chance: { probability: null },
              omens: [],
              acquired: [2],
              lost: [],
            },
          ],
        },
      ],
    }
    const cap = 1000
    const market = {
      ...snapshot,
      prices: {
        ...snapshot.prices,
        'Preserved Collarbone': {
          name: 'Preserved Collarbone',
          divine: 0.1,
          exalted: 10,
        },
      },
    }
    const route = result.routes[0]!
    const film = acquisitionRouteFilm(req, result, 0, 'en')!
    const saved = JSON.parse(JSON.stringify(film)) as typeof film
    const cost = acquisitionRouteCost(route, market)
    expect(saved.frames.at(-1)).toMatchObject({
      projectedRevealLimit: cap,
      projectedChance: { probability: null },
    })
    expect(filmRulesetStatus(saved, req.start.provenance.rulesetIdentity)).toBe(
      'current',
    )
    expect(cost).toMatchObject({
      hasCosts: true,
      incomplete: true,
      unknownUses: true,
      retryMaterials: [
        {
          currencyId: 'Orb_of_Annulment',
          omenIds: ['Omen_of_Light'],
          bone: shownBone ? 'Preserved_Collarbone' : null,
        },
      ],
      exalted: shownBone ? 10 : 0,
    })
    expect(craftingCost(saved, saved.frames.length - 1, market)).toEqual(cost)
    if (shownBone)
      expect(craftingCost(saved, 1, market)).toMatchObject({
        incomplete: false,
        exalted: 10,
      })
    expect(planTitle(cost, 'en', 'Unresolved')).toBe(
      'Expected number of uses unknown · Unresolved',
    )
    const normal = structuredClone(route)
    delete normal.steps.at(-1)!.maxUses
    expect(acquisitionRouteCost(normal, market)).not.toHaveProperty(
      'retryMaterials',
    )
  },
)

it('preserves a bounded Chaos mean below one and prices every fractional orb and omen', () => {
  const options = {
    omens: ['Omen_of_Whittling'],
    maxUses: 1000,
    expectedUses: 0.125,
  }
  for (const [action, id] of [
    ['CHAOS', 'Chaos_Orb'],
    ['GREATER_CHAOS', 'Greater_Chaos_Orb'],
    ['PERFECT_CHAOS', 'Perfect_Chaos_Orb'],
  ] as const) {
    const { film, cost } = routeFilm({ ...options, action })
    const saved = JSON.parse(JSON.stringify(film)) as typeof film
    expect(saved.frames[1]!.projectedCurrencies).toMatchObject([
      { currencyId: id, expectedUses: 0.125, omensPerUse: true },
    ])
    expect(
      filmRulesetStatus(saved, request.start.provenance.rulesetIdentity),
    ).toBe('current')
    expect(craftingCost(saved, 1, snapshot)).toEqual(cost)
    if (action === 'CHAOS')
      expect(cost).toMatchObject({
        divine: 0.1275,
        exalted: 12.75,
        incomplete: false,
      })
  }
  expect(formatExpectedUses(0.00012, 'Chaos_Orb', 'en')).toBe('0.00012')
  expect(
    validProjectedCurrencies([
      { currencyId: 'Chaos_Orb', omenIds: [], ...options, expectedUses: 0 },
    ]),
  ).toBe(false)
  expect(
    validProjectedCurrencies([
      { currencyId: 'Chaos_Orb', omenIds: [], expectedUses: 0.125 },
    ]),
  ).toBe(false)
  expect(
    validProjectedCurrencies([
      { currencyId: 'Divine_Orb', omenIds: [], ...options },
    ]),
  ).toBe(false)
})
it('shows the materials for unknown bounded Chaos consumption without assuming even one guaranteed attempt', () => {
  const { film, cost } = routeFilm({
    action: 'CHAOS',
    omens: ['Omen_of_Whittling'],
    maxUses: 1000,
    chance: { probability: null },
  })
  expect(cost).toMatchObject({
    divine: 0,
    exalted: 0,
    incomplete: true,
    unknownUses: true,
    retryMaterials: [
      { currencyId: 'Chaos_Orb', omenIds: ['Omen_of_Whittling'] },
    ],
  })
  expect(craftingCost(film, 1, snapshot)).toEqual(cost)
  expect(planTitle(cost, 'en', 'Unresolved')).toBe(
    'Expected number of uses unknown · Unresolved',
  )
})

it('restores unlimited Chaos above the former cap with unchanged expected cost and replays the method', () => {
  const step = {
    action: 'CHAOS',
    acquired: [1],
    lost: [],
    omens: [],
    repeatUntilHit: true as const,
    repeatTarget: 1,
    expectedUses: 2382.2,
    chance: { probability: 1 },
  }
  const { film, cost } = routeFilm(step)
  const restored = JSON.parse(JSON.stringify(film)) as typeof film
  expect(validStoredFilm(restored)).toBe(true)
  expect(restored.frames[1]?.projectedCurrencies).toEqual([
    {
      currencyId: 'Chaos_Orb',
      omenIds: [],
      repeatUntilHit: true,
      expectedUses: 2382.2,
    },
  ])
  expect(formatExpectedUses(step.expectedUses, 'Chaos_Orb', 'en', true)).toBe(
    '2,382',
  )
  expect(cost).toMatchObject({ exalted: 4764.4, incomplete: false })
  expect(craftingCost(restored, 1, snapshot)).toEqual(cost)
  expect(
    fixedSteps(
      {
        cardIndex: 0,
        order: [1],
        stateIndices: [0],
        probability: 1,
        steps: [step],
      },
      [2],
    ),
  ).toEqual([
    {
      action: 'GREATER_CHAOS',
      originalAction: 'CHAOS',
      acquired: [1],
      lost: [],
      omens: [],
      repeatUntilHit: true,
      repeatTarget: 1,
    },
  ])
  const currency = restored.frames[1]!.projectedCurrencies![0]!
  expect(validProjectedCurrencies([{ ...currency, maxUses: 1000 }])).toBe(false)
  expect(
    validProjectedCurrencies([{ ...currency, omenIds: ['Omen_of_Whittling'] }]),
  ).toBe(false)
})

it('validates the dummy grade on reload and omits derived dummy metadata when replaying an editable step', () => {
  const step = { action: 'EXALTED', omens: [], acquired: [], lost: [] }
  const route = {
    cardIndex: 0,
    order: [1],
    stateIndices: [0, 1],
    probability: 0.4,
    steps: [
      { ...step, dummy: true, chance: { probability: 1 } },
      { ...step, acquired: [1], chance: { probability: 0.4 } },
    ],
  }
  expect(readRouteGrades('?grades=1.3', route)).toEqual([1, 3])
  expect(hasGradeOverride(route, [1, 3])).toBe(true)
  expect(readRouteGrades('?grades=3.3', route)).toBeNull()
  expect(hasGradeOverride(route, [3, 3])).toBe(false)
  expect(fixedSteps(route, [3, 3])).toEqual([
    step,
    {
      ...step,
      acquired: [1],
      action: 'PERFECT_EXALTED',
      originalAction: 'EXALTED',
    },
  ])
})

it('records and prices automatic quality materials with the server quantities', () => {
  const count = (n: number) => {
    const value = { numerator: String(n), denominator: '1' }
    return {
      lower: value,
      upper: value,
      arithmeticWidth: { numerator: '0', denominator: '1' },
      exact: true,
      confirmedPercent: null,
    }
  }
  const outcome = { kind: 'GOAL', target: 1, probability: count(1) }
  const method: AutomaticArrow = {
    executionMode: 'SINGLE_PASS',
    id: 'quality50',
    source: 0,
    initial: [
      { currency: 'ESSENCE_BREACH', omens: [], purpose: 'QUALITY_CHECKPOINT' },
      { currency: 'ESSENCE_BREACH', omens: [], purpose: 'GOAL_ACQUISITION' },
      { currency: 'CATALYST_FLESH', omens: [], purpose: 'QUALITY_CURRENCY' },
    ],
    cycle: [
      {
        currency: 'VAAL_CATALYSING_INFUSER',
        omens: [],
        purpose: 'QUALITY_CURRENCY',
      },
    ],
    reasons: [],
    finished: true,
    points: [
      {
        cycles: 1,
        complete: true,
        outcomes: [outcome],
        initialUses: { ESSENCE_BREACH: count(1), CATALYST_FLESH: count(40) },
        cycleUses: { VAAL_CATALYSING_INFUSER: count(1) },
      },
    ],
  }
  const frames = projectedFrames(
    state,
    method,
    outcome,
    {
      id: 1,
      depth: 1,
      quality40: false,
      item: state as typeof request.start.item,
      progress: { goal: 'MATCH', entries: [] },
      discoveryFinished: true,
      directFinished: true,
    },
    1,
    request.start.provenance.rulesetIdentity,
  )!
  const film = {
    id: 'quality50',
    createdAt: '2026-12-09T00:00:00Z',
    frames: [{ state, action: null }, ...frames],
  }
  expect(
    extractSessionNotation(film, 1)
      .steps.filter((step) => !step.work)
      .map((step) => [step.currencyId, step.uses]),
  ).toEqual([
    ['Essence_of_the_Breach', 1],
    ['Flesh_Catalyst', 40],
    ['Vaal_Catalysing_Infuser', 1],
  ])
  expect(
    craftingCost(film, 1, {
      ...snapshot,
      prices: {
        ...snapshot.prices,
        'Essence of the Breach': {
          name: 'Essence of the Breach',
          divine: 0.03,
          exalted: 3,
        },
        'Vaal Catalysing Infuser': {
          name: 'Vaal Catalysing Infuser',
          divine: 0.05,
          exalted: 5,
        },
      },
    }),
  ).toMatchObject({ exalted: 88, incomplete: false, unknown: [] })
})

it.each([
  ['CATALYST_FLESH', 40, 80, true],
  ['QUALITY_40', null, 0, false],
] as const)(
  'prices %s once in the results and in a restored session',
  (action, expectedUses, exalted, hasCosts) => {
    const { film, cost } = routeFilm({
      action,
      expectedUses,
      chance: { probability: 1 },
    })
    const restored = JSON.parse(JSON.stringify(film)) as typeof film
    expect(validStoredFilm(restored)).toBe(true)
    expect(cost).toMatchObject({
      exalted,
      hasCosts,
      incomplete: false,
      unknown: [],
    })
    expect(craftingCost(restored, 1, snapshot)).toEqual(cost)
    if (hasCosts) {
      expect(restored.frames[1]!.projectedCurrencies).toEqual([
        { currencyId: 'Flesh_Catalyst', omenIds: [], quantity: 40 },
      ])
      expect(craftingCost(restored, 1, null)).toMatchObject({
        incomplete: true,
        unknown: ['Flesh_Catalyst'],
      })
      expect(
        validProjectedCurrencies([
          {
            currencyId: 'Flesh_Catalyst',
            omenIds: [],
            quantity: 40,
            expectedUses: 40,
          },
        ]),
      ).toBe(false)
    } else {
      expect(restored.frames[1]).toMatchObject({
        projectedWork: 'UNSPECIFIED_CATALYST_40',
        projectedCurrencies: [],
      })
      expect(craftingCost(restored, 1, null)).toEqual(cost)
    }
  },
)

it.each([
  {
    action: 'ARTIFICER+Astrids_Creativity',
    sockets: 0,
    total: 10,
    opening: true,
  },
  { action: 'Astrids_Creativity', sockets: 1, total: 7, opening: false },
])(
  'charges and records the actual socket materials for $action as one step',
  ({ action, sockets, total, opening }) => {
    const start = { ...state, augmentSockets: sockets, installedAugments: [] }
    const installed = {
      ...start,
      augmentSockets: 1,
      installedAugments: [{ slotIndex: 0, augmentId: 'Astrids_Creativity' }],
    }
    const requestWithSocket = {
      ...request,
      start: {
        ...request.start,
        item: {
          ...request.start.item,
          augmentSockets: sockets,
          installedAugments: [],
        },
      },
    }
    const result: AcquisitionResult = {
      cards: [{ options: [] }],
      complete: true,
      states: [installed],
      routes: [
        {
          cardIndex: 0,
          order: [],
          stateIndices: [0],
          probability: 1,
          steps: [
            {
              action,
              socketIndex: 0,
              acquired: [],
              lost: [],
              omens: [],
              chance: { probability: 1 },
            },
          ],
        },
      ],
    }
    const quotes = {
      ...snapshot,
      prices: {
        "Artificer's Orb": {
          name: "Artificer's Orb",
          divine: 0.03,
          exalted: 3,
        },
        "Astrid's Creativity": {
          name: "Astrid's Creativity",
          divine: 0.07,
          exalted: 7,
        },
      },
    }
    const film = acquisitionRouteFilm(requestWithSocket, result, 0)!
    expect(film.frames).toHaveLength(2)
    expect(film.frames[1]!.state).toEqual(installed)
    expect(
      film.frames[1]!.projectedCurrencies?.map((c) => c.currencyId),
    ).toEqual(
      opening
        ? ['Artificers_Orb', 'Astrids_Creativity']
        : ['Astrids_Creativity'],
    )
    const restored = JSON.parse(JSON.stringify(film))
    expect(extractSessionNotation(restored, 1).steps).toMatchObject([
      {
        number: 1,
        frameIndex: 1,
        currencyId: 'Astrids_Creativity',
        ...(opening ? { socketOpening: true } : {}),
        consumedOmenIds: [],
      },
    ])
    expect(craftingCost(restored, 1, quotes)).toMatchObject({
      exalted: total,
      unknown: [],
    })
    expect(acquisitionRouteCost(result.routes[0]!, quotes)).toEqual(
      craftingCost(restored, 1, quotes),
    )
  },
)
