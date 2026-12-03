import { IDBFactory } from 'fake-indexeddb'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { webcrypto } from 'node:crypto'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import * as auth from '../../account/auth'
import * as reference from '../workbenchReferenceApi'
import { publicFilm } from '../../community/sharedSnapshot'
import { revealAction } from '../abyss-workbench/revealAction'
import { craftingCost } from '../currency-prices/cost'
import { requestFixture } from '../path-tree/fixtures.test-support'
import { IndexedFilmRepository } from '../session-library/IndexedFilmRepository'
import { extractSessionNotation } from '../session-notation/extractSessionNotation'
import { concreteInitial } from '../workbenchApi'
import type { Film } from '../workbenchHistory'
import { acquisitionRouteFilm } from './acquisitionRouteFilm'
import {
  transferAcquisitionRoute,
  type RouteDestination,
} from './transferAcquisitionRoute'

beforeEach(() => {
  localStorage.clear()
  vi.stubGlobal('indexedDB', new IDBFactory())
  vi.stubGlobal('crypto', webcrypto)
})
afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

const root = concreteInitial(initialFixture)
const identity = initialFixture.rulesetIdentity
function recipe(currencyId = 'Perfect_Exalted_Orb'): Film {
  const prefix = { modifierId: 'p', values: { life: 18 } }
  return {
    id: 'request-0',
    createdAt: '',
    rulesetIdentity: identity,
    title: 'Target 1 · 1 → 2',
    projectedRouteChance: {
      probability: null,
      probabilityBounds: { lower: 0.125, upper: 0.25 },
    },
    frames: [
      {
        action: null,
        state: { ...root, rarity: 'RARE' },
        rulesetIdentity: identity,
      },
      {
        state: { ...root, rarity: 'RARE', explicits: [prefix] },
        action: 'SESSION_PLAN',
        rulesetIdentity: identity,
        projectedCurrencies: [{ currencyId, omenIds: [] }],
        projectedChance: {
          probability: null,
          probabilityBounds: { lower: 0.25, upper: 0.5 },
        },
      },
      {
        state: {
          ...root,
          rarity: 'RARE',
          explicits: [prefix, { modifierId: 's', values: { strength: 6 } }],
        },
        action: 'SESSION_PLAN',
        rulesetIdentity: identity,
        projectedCurrencies: [
          {
            currencyId: 'Chaos_Orb',
            omenIds: ['Omen_of_Whittling'],
            omensPerUse: true,
            expectedUses: 2.6,
            maxUses: 1000,
          },
        ],
        projectedChance: { probability: 0.5 },
        projectedOmenOutcomes: {
          success: { probability: 0.5 },
          recoverable: {
            probability: null,
            probabilityBounds: { lower: 0.1, upper: 0.4 },
          },
          failure: {
            probability: null,
            probabilityBounds: { lower: 0.1, upper: 0.4 },
          },
        },
      },
    ],
  }
}
function open(film: Film, cursor: number, destination: RouteDestination) {
  return transferAcquisitionRoute(
    film,
    cursor,
    destination,
    initialFixture,
    null,
    new AbortController().signal,
  )
}

it('saves the full verified grade once for the library and composer without switching the active craft', async () => {
  const film = recipe()
  const link = await open(film, 1, 'library')
  const id = new URL(link, location.origin).searchParams.get('session')
  const repository = new IndexedFilmRepository()
  const first = await repository.load()
  expect(first.active).toBeNull()
  expect(first.films).toHaveLength(1)
  const saved = first.films[0]!
  expect(new Date(saved.createdAt).toISOString()).toBe(saved.createdAt)
  expect(saved.id).toBe(id)
  expect(saved.id.length).toBeLessThanOrEqual(160)
  expect(saved.frames).toEqual(film.frames)
  expect(saved.projectedRouteChance).toEqual(film.projectedRouteChance)
  expect(publicFilm(saved).projectedRouteChance).toEqual(
    film.projectedRouteChance,
  )
  expect(film.createdAt).toBe('')
  expect(publicFilm(saved).frames[2]).toEqual(film.frames[2])
  await repository.save({
    ...first,
    films: [{ ...saved, favorite: true, title: 'My version' }],
  })
  expect(await open(film, 0, 'community')).toBe('/community/new?session=' + id)
  const reopened = await repository.load()
  expect(reopened.films).toHaveLength(1)
  expect(reopened.films[0]).toMatchObject({
    title: 'My version',
    favorite: true,
    createdAt: saved.createdAt,
  })
  expect(await open(recipe('Exalted_Orb'), 1, 'library')).not.toBe(link)
  expect((await repository.load()).films).toHaveLength(2)
  await repository.close()
})

it('forks at the selected verified checkpoint, keeps the full source and preserves user edits on retry', async () => {
  const film = recipe()
  expect(await open(film, 1, 'simulation')).toBe('/?workbench=simulation')
  const repository = new IndexedFilmRepository()
  const next = await repository.load()
  const [source, branch] = next.films
  expect(next.active).toBe(branch!.id)
  expect(next.cursor).toBe(1)
  expect(source!.frames).toEqual(film.frames)
  expect(branch!.frames).toEqual(film.frames.slice(0, 2))
  expect(branch!.projectedRouteChance).toBeUndefined()
  expect(branch!.continuationOf).toEqual({
    sessionId: source!.id,
    frameIndex: 1,
    rulesetIdentity: identity,
  })
  const modified = { ...source!, frames: source!.frames.slice(0, 1) }
  await repository.save({ ...next, films: [modified, branch!] })
  const resaved = await open(film, 0, 'library')
  expect(resaved.endsWith('session=' + source!.id)).toBe(false)
  expect(await open(film, 2, 'library')).toBe(resaved)
  const retrieved = await repository.load()
  expect(retrieved.films).toHaveLength(3)
  expect(retrieved.films[0]).toEqual(modified)
  expect(retrieved.active).toBe(branch!.id)
  expect(retrieved.films[2]!.frames).toEqual(film.frames)
  await repository.close()
})

it('continues before Divine from the acquired model value and keeps the later roll in the saved route', async () => {
  const request = requestFixture()
  request.start.provenance.rulesetIdentity = identity
  request.start.item = {
    ...request.start.item,
    snapshotId: root.snapshotId,
    baseItemId: root.baseItemId,
    rarity: 'RARE',
    implicits: root.implicits.map((mod) => ({ ...mod, fractured: false })),
    explicits: [],
  }
  const acquired = {
    ...root,
    rarity: 'RARE' as const,
    explicits: [{ modifierId: 'p', values: { life: 10 } }],
  }
  const divined = {
    ...acquired,
    explicits: [{ modifierId: 'p', values: { life: 17 } }],
  }
  const film = acquisitionRouteFilm(
    request,
    {
      cards: [
        {
          options: [
            {
              number: 1,
              modifierIds: ['p'],
              hasLowerBound: true,
              hasUpperBound: true,
            },
          ],
        },
      ],
      states: [acquired, divined],
      complete: true,
      routes: [
        {
          cardIndex: 0,
          order: [1],
          probability: 1,
          stateIndices: [0, 1],
          steps: [
            { action: 'EXALTED', omens: [], acquired: [1], lost: [] },
            {
              action: 'DIVINE',
              omens: [],
              acquired: [],
              lost: [],
              maxUses: 1000,
              expectedUses: 2,
            },
          ],
        },
      ],
    },
    0,
  )!
  await open(film, 1, 'simulation')
  const repository = new IndexedFilmRepository()
  try {
    const history = await repository.load()
    const branch = history.films.find((entry) => entry.id === history.active)!
    const saved = history.films.find(
      (entry) => entry.id === branch.continuationOf?.sessionId,
    )!
    expect(branch.frames[history.cursor]!.state.explicits).toEqual(
      acquired.explicits,
    )
    expect(saved.frames[1]!.state.explicits).toEqual(acquired.explicits)
    expect(publicFilm(saved).frames[2]!.state.explicits).toEqual(
      divined.explicits,
    )
  } finally {
    await repository.close()
  }
})

it('restores an assumed reveal from an existing slot alongside a recorded Light and Annulment payment', async () => {
  const slot = { id: 'd', side: 'PREFIX' as const, modifierId: null }
  const base = { ...root, rarity: 'RARE' as const }
  const hidden = { ...base, desecrated: [slot] }
  const revealed = {
    ...base,
    desecrated: [{ ...slot, modifierId: 'p' }],
    explicits: [{ modifierId: 'p', values: { life: 15 } }],
  }
  const request = requestFixture()
  request.start.item = {
    ...request.start.item,
    snapshotId: hidden.snapshotId,
    baseItemId: hidden.baseItemId,
    rarity: hidden.rarity,
    implicits: hidden.implicits.map((modifier) => ({
      ...modifier,
      fractured: false,
    })),
    explicits: [],
    desecrated: hidden.desecrated,
  }
  request.start.provenance.rulesetIdentity = identity
  const result = {
    complete: true,
    cards: [{ options: [{ number: 1, modifierIds: ['p'] }] }],
    states: [revealed],
    routes: [
      {
        cardIndex: 0,
        order: [1],
        stateIndices: [0],
        probability: 1,
        steps: [
          {
            action: 'REVEAL',
            acquired: [1],
            lost: [],
            omens: [],
            chance: { probability: 1 },
          },
        ],
      },
    ],
  }
  const film = acquisitionRouteFilm(request, result, 0)!
  await open(film, 1, 'library')
  const repository = new IndexedFilmRepository()
  const history = await repository.load()
  const saved = history.films[0]!
  expect(saved.frames[1]!.projectedChance).toEqual({
    probability: 1,
    assumesEligibleReveal: true,
  })
  expect(extractSessionNotation(saved, 1).steps).toMatchObject([
    {
      kind: 'reveal',
      currencyId: revealAction,
      consumedOmenIds: [],
    },
  ])
  expect(craftingCost(saved, 1, null)).toEqual({
    divine: 0,
    exalted: 0,
    unknown: [],
    incomplete: false,
    hasCosts: false,
  })

  const payment: Film = {
    id: 'older-light-payment',
    createdAt: saved.createdAt,
    rulesetIdentity: identity,
    frames: [
      { state: revealed, action: null, rulesetIdentity: identity },
      {
        state: base,
        action: 'ANNULMENT',
        rulesetIdentity: identity,
        manual: {
          action: 'ANNULMENT',
          rulesetIdentity: identity,
          consumedOmens: ['Omen_of_Light'],
        },
      },
    ],
  }
  await repository.save({ ...history, films: [...history.films, payment] })
  const restored = (await repository.load()).films.find(
    (f) => f.id === payment.id,
  )!
  expect(restored.frames).toEqual(payment.frames)
  expect(extractSessionNotation(restored, 1).steps).toMatchObject([
    {
      currencyId: 'Orb_of_Annulment',
      consumedOmenIds: ['Omen_of_Light'],
      uses: 1,
    },
  ])
  expect(
    craftingCost(restored, 1, {
      league: 'fixture',
      updatedAt: '',
      exaltedPerDivine: 100,
      prices: {
        'Orb of Annulment': {
          name: 'Orb of Annulment',
          divine: 0.03,
          exalted: 3,
        },
        'Omen of Light': { name: 'Omen of Light', divine: 0.07, exalted: 7 },
      },
    }),
  ).toEqual({
    divine: 0.1,
    exalted: 10,
    unknown: [],
    incomplete: false,
    hasCosts: true,
  })
  await repository.close()
})

it('rejects stale scopes, mismatched rulesets and an invalid later checkpoint before changing the library', async () => {
  const film = recipe()
  await expect(
    transferAcquisitionRoute(
      film,
      0,
      'library',
      initialFixture,
      'previous-account',
      new AbortController().signal,
    ),
  ).rejects.toThrow('ACCOUNT_CHANGED')
  await expect(
    open({ ...film, rulesetIdentity: 'obsolete' }, 0, 'library'),
  ).rejects.toThrow('INVALID_ROUTE_SESSION')
  film.frames[2]!.state.explicits[1]!.values.strength = 999
  await expect(open(film, 0, 'community')).rejects.toThrow(
    'INVALID_ROUTE_STATE',
  )
  const repository = new IndexedFilmRepository()
  expect((await repository.load()).films).toHaveLength(0)
  await repository.close()
})

it('stores a signed-in selection in that account alone and retains the workbench quality default', async () => {
  vi.spyOn(auth, 'accountScope').mockReturnValue('owner-A')
  const baseItemId = 'Metadata/Items/Weapons/TwoHandWeapons/Bows/FourBow1'
  const catalog = {
    ...initialFixture,
    equipmentQuality: 0,
    state: { ...initialFixture.state, baseItemId, implicits: [] },
  }
  const film = recipe()
  film.frames = film.frames.map((frame) => ({
    ...frame,
    state: { ...frame.state, baseItemId, implicits: [] },
  }))
  await transferAcquisitionRoute(
    film,
    2,
    'community',
    catalog,
    'owner-A',
    new AbortController().signal,
  )
  const guest = new IndexedFilmRepository()
  const owner = new IndexedFilmRepository(localStorage, indexedDB, 'owner-A')
  expect((await guest.load()).films).toHaveLength(0)
  const [saved] = (await owner.load()).films
  expect(
    saved!.frames.every((frame) => frame.state.equipmentQuality === 0),
  ).toBe(true)
  expect(
    film.frames.every((frame) => frame.state.equipmentQuality === undefined),
  ).toBe(true)
  await guest.close()
  await owner.close()
})

it.each([true, false])(
  'keeps the verified quality checkpoint in the library, composer and continuation (specified catalyst: %s)',
  async (specified) => {
    const baseItemId = 'Metadata/Items/Amulets/FourAmulet9'
    const breach = 'amulet:prefix:essence-maximum-quality'
    const stat = 'local_maximum_quality_+'
    const catalog = {
      ...initialFixture,
      state: { ...initialFixture.state, baseItemId },
      modifiers: {
        ...initialFixture.modifiers,
        [breach]: {
          id: breach,
          name: 'of the Breach',
          text: '+20% to Maximum Quality',
          tier: 1,
          affixType: 'PREFIX' as const,
          familyIds: ['LocalMaximumQuality'],
          stats: [{ id: stat, min: 20, max: 20 }],
        },
      },
    }
    const request = requestFixture()
    request.start.provenance.rulesetIdentity = identity
    request.start.item = {
      ...request.start.item,
      snapshotId: root.snapshotId,
      baseItemId,
      rarity: 'RARE',
      implicits: root.implicits.map((mod) => ({ ...mod, fractured: false })),
      explicits: [
        { modifierId: breach, values: { [stat]: 20 }, fractured: false },
      ],
    }
    request.goal.general.quality = 40
    if (specified) request.qualityCatalyst = 'Flesh_Catalyst'
    const capped = {
      ...root,
      baseItemId,
      rarity: 'RARE' as const,
      explicits: request.start.item.explicits,
      catalystQuality: specified
        ? { type: 'FLESH' as const, amount: 40 }
        : null,
    }
    const prices = {
      league: 'Test',
      updatedAt: '2026-11-09T00:00:00Z',
      exaltedPerDivine: 100,
      prices: {
        'Flesh Catalyst': { name: 'Flesh Catalyst', divine: 0.02, exalted: 2 },
        'Orb of Annulment': {
          name: 'Orb of Annulment',
          divine: 0.03,
          exalted: 3,
        },
      },
    }
    const route = {
      cardIndex: 0,
      order: [],
      probability: 1,
      stateIndices: [0, 1],
      steps: [
        {
          action: specified ? 'CATALYST_FLESH' : 'QUALITY_40',
          expectedUses: specified ? 40 : null,
          chance: { probability: 1 },
          omens: [],
          acquired: [],
          lost: [],
        },
        { action: 'ANNULMENT', omens: [], acquired: [], lost: [] },
      ],
    }
    const film = acquisitionRouteFilm(
      request,
      {
        complete: true,
        cards: [{ options: [] }],
        states: [capped, { ...capped, explicits: [] }],
        routes: [route],
      },
      0,
    )!
    const transfer = (destination: RouteDestination) =>
      transferAcquisitionRoute(
        film,
        2,
        destination,
        catalog,
        null,
        new AbortController().signal,
      )
    const id = new URL(
      await transfer('library'),
      location.origin,
    ).searchParams.get('session')
    expect(await transfer('community')).toBe('/community/new?session=' + id)
    expect(await transfer('simulation')).toBe('/?workbench=simulation')
    const repository = new IndexedFilmRepository()
    try {
      const stored = await repository.load()
      expect(stored.films).toHaveLength(2)
      const source = stored.films.find((f) => f.id === id)!
      const continued = stored.films.find((f) => f.id === stored.active)!
      for (const copy of [source, continued, publicFilm(source)]) {
        expect(copy.frames[1]?.projectedChance).toEqual({ probability: 1 })
        expect(copy.frames[2]?.state.catalystQuality ?? null).toEqual(
          specified ? { type: 'FLESH', amount: 40 } : null,
        )
        const [first, cleanup] = extractSessionNotation(copy, 2).steps
        expect(copy.frames[1]?.state.explicits).toEqual(capped.explicits)
        expect(copy.frames[2]?.state.explicits).toEqual([])
        expect(cleanup).toMatchObject({
          frameIndex: 2,
          currencyId: 'Orb_of_Annulment',
          consumedOmenIds: [],
          uses: 1,
        })
        expect(craftingCost(copy, 1, prices).exalted).toBe(specified ? 80 : 0)
        expect(craftingCost(copy, 2, prices)).toMatchObject({
          exalted: specified ? 83 : 3,
          incomplete: false,
        })
        if (specified)
          expect(first).toMatchObject({
            currencyId: 'Flesh_Catalyst',
            uses: 40,
            repeated: false,
          })
        else
          expect(first).toMatchObject({
            work: 'UNSPECIFIED_CATALYST_40',
            uses: 0,
          })
      }
    } finally {
      await repository.close()
    }
  },
)

it('continues from the installed rune frame and persists the verified loadout key', async () => {
  const baseItemId =
    'Metadata/Items/Weapons/OneHandWeapons/OneHandMaces/FourOneHandMace8Endgame'
  const catalog = {
    ...initialFixture,
    compatibilityId: 'bare-mace',
    state: { ...initialFixture.state, baseItemId },
  }
  const film = recipe()
  for (const [index, frame] of film.frames.entries()) {
    frame.state = {
      ...frame.state,
      baseItemId,
      augmentSockets: index ? 1 : 0,
      installedAugments: index
        ? [{ slotIndex: 0, augmentId: 'Serles_Triumph' }]
        : [],
    }
  }
  film.frames[1]!.projectedCurrencies = [
    { currencyId: 'Artificers_Orb', omenIds: [] },
    { currencyId: 'Serles_Triumph', omenIds: [] },
  ]
  const check = vi
    .spyOn(reference, 'checkSessionCompatibility')
    .mockResolvedValue({
      compatible: true,
      sameRules: false,
      state: film.frames[1]!.state,
      abyss: null,
      reasons: [],
      compatibilityId: 'augmented-mace',
      baseCompatibilityId: 'bare-mace',
    })
  await transferAcquisitionRoute(
    film,
    1,
    'simulation',
    catalog,
    null,
    new AbortController().signal,
  )
  expect(check).toHaveBeenCalledTimes(1)
  const repo = new IndexedFilmRepository()
  try {
    const saved = await repo.load()
    const active = saved.films.find((f) => f.id === saved.active)!
    expect(active.frames).toHaveLength(2)
    expect(active.frames[1]).toMatchObject({
      compatibilityId: 'augmented-mace',
      state: {
        augmentSockets: 1,
        installedAugments: [{ slotIndex: 0, augmentId: 'Serles_Triumph' }],
      },
    })
    expect(extractSessionNotation(active, 1).steps).toMatchObject([
      { currencyId: 'Serles_Triumph', socketOpening: true },
    ])
    const legacy = structuredClone(
      saved.films.find((f) => f.id !== saved.active)!,
    )
    delete legacy.frames[1]!.compatibilityId
    legacy.favorite = true
    await repo.save({
      ...saved,
      films: saved.films.map((f) => (f.id === legacy.id ? legacy : f)),
    })
    await transferAcquisitionRoute(
      film,
      1,
      'library',
      catalog,
      null,
      new AbortController().signal,
    )
    const refreshed = (await repo.load()).films
    expect(refreshed).toHaveLength(2)
    expect(refreshed.find((f) => f.id === legacy.id)).toMatchObject({
      favorite: true,
      frames: [
        expect.anything(),
        expect.objectContaining({ compatibilityId: 'augmented-mace' }),
        expect.anything(),
      ],
    })
  } finally {
    await repo.close()
  }
})
