import { afterEach, expect, it, vi } from 'vitest'
import {
  initialFixture,
  jsonResponse,
  fixtureFetch,
} from '../../shared/test/craftingFixtures'
import {
  checkSessionCompatibility,
  loadModifierPools,
} from './workbenchReferenceApi'
import { applyCurrency, concreteInitial } from './workbenchApi'
import { freshSession } from './session-library/freshSession'
import bases from './topBases.json'
import {
  frameCompatibilityId,
  recordCraft,
  forkFilm,
  viewFrame,
  continueFilm,
  currentFilm,
  emptyFilms,
  LocalFilmRepository,
  startFilm,
} from './workbenchHistory'

afterEach(() => vi.unstubAllGlobals())
const root = concreteInitial(initialFixture)
const signal = () => new AbortController().signal
it('uses server eligibility and sends the current identity and exact item', async () => {
  const entries = [
    {
      modifierId: 'p',
      kind: 'ordinary',
      eligible: false,
      reasons: ['FAMILY_OCCUPIED'],
      actions: [],
    },
  ]
  const fetch = vi.fn().mockResolvedValue(jsonResponse({ entries }))
  vi.stubGlobal('fetch', fetch)
  expect(await loadModifierPools(initialFixture, root, true, signal())).toEqual(
    { entries },
  )
  const options = fetch.mock.calls[0]![1] as RequestInit
  expect(JSON.parse(options.body as string)).toEqual({
    state: root,
    dynamic: true,
  })
  expect(new Headers(options.headers).get('X-Crafting-Ruleset')).toBe(
    initialFixture.rulesetIdentity,
  )
})
it.each([
  [
    {
      modifierId: 'missing',
      kind: 'ordinary',
      eligible: true,
      reasons: [],
      actions: [],
    },
  ],
  [
    {
      modifierId: 'p',
      kind: 'ordinary',
      eligible: true,
      reasons: ['ITEM_LEVEL'],
      actions: [],
    },
  ],
  [
    {
      modifierId: 'p',
      kind: 'ordinary',
      eligible: false,
      reasons: ['made-up'],
      actions: [],
    },
  ],
])('rejects inconsistent server pools %#', async (entries) => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse({ entries })))
  await expect(
    loadModifierPools(initialFixture, root, true, signal()),
  ).rejects.toThrow('Invalid modifier reference')
})
it('accepts an exact legacy checkpoint with wire defaults, preserves its original film and persists lineage', async () => {
  const past = { ...root, snapshotId: 'past', qualityInfused: true }
  const original = startFilm(
    emptyFilms(),
    past,
    'original',
    'past-rules',
    'exact original text',
  )
  const bytes = JSON.stringify(original)
  const responseState = {
    ...root,
    qualityInfused: true,
    installedAugments: [],
    desecrated: [],
    catalystQuality: null,
    augmentSockets: null,
    equipmentQuality: null,
    observations: null,
    sanctification: null,
  }
  vi.stubGlobal(
    'fetch',
    vi.fn().mockResolvedValue(
      jsonResponse({
        compatible: true,
        sameRules: false,
        compatibilityId: 'item-rules-v1:current',
        state: responseState,
        abyss: null,
        reasons: [],
      }),
    ),
  )
  const result = await checkSessionCompatibility(
    initialFixture,
    past,
    undefined,
    undefined,
    signal(),
  )
  const next = continueFilm(
    original,
    original.films[0]!,
    0,
    result.state!,
    null,
    'new',
    initialFixture.rulesetIdentity,
    result.compatibilityId!,
  )
  expect(JSON.stringify(original)).toBe(bytes)
  expect(next.films[0]).toBe(original.films[0])
  expect(currentFilm(next)?.sourceDocument).toBeUndefined()
  expect(currentFilm(next)?.continuationOf).toEqual({
    sessionId: 'original',
    frameIndex: 0,
    rulesetIdentity: 'past-rules',
  })
  const storage = new Map<string, string>()
  const repo = new LocalFilmRepository({
    getItem: (key) => storage.get(key) ?? null,
    setItem: (key, value) => {
      storage.set(key, value)
    },
  })
  repo.save(next)
  expect(currentFilm(repo.load())?.compatibilityId).toBe(result.compatibilityId)
  expect(repo.load().films[0]).toEqual(original.films[0])
  expect(currentFilm(repo.load())?.frames[0]?.state.qualityInfused).toBe(true)
})
it('rejects a response which changes item values or claims a different compatibility key', async () => {
  for (const data of [
    { state: { ...root, itemLevel: 81 }, sameRules: false },
    { state: root, sameRules: true },
  ]) {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse({
          compatible: true,
          compatibilityId: 'unexpected',
          abyss: null,
          reasons: [],
          ...data,
        }),
      ),
    )
    await expect(
      checkSessionCompatibility(
        initialFixture,
        root,
        undefined,
        'previous',
        signal(),
      ),
    ).rejects.toThrow('Invalid continued checkpoint')
  }
})
it.each(['past-rules', initialFixture.rulesetIdentity])(
  'starts a new craft with the equipped mace key when restoring %s',
  async (rulesetIdentity) => {
    const catalog = {
      ...initialFixture,
      compatibilityId: 'base-mace',
      state: {
        ...initialFixture.state,
        baseItemId: bases['fortified-hammer'].id,
        implicits: [],
      },
    }
    const equipped = {
      ...concreteInitial(catalog),
      rarity: 'RARE' as const,
      augmentSockets: 1,
      installedAugments: [{ slotIndex: 0, augmentId: 'Serles_Triumph' }],
    }
    const fetch = vi.fn().mockResolvedValue(
      jsonResponse({
        compatible: true,
        sameRules: false,
        baseCompatibilityId: catalog.compatibilityId,
        compatibilityId: 'equipped-mace',
        state: equipped,
        abyss: null,
        reasons: [],
      }),
    )
    vi.stubGlobal('fetch', fetch)
    const next = await freshSession(
      emptyFilms(),
      { compatibilityId: 'previous' },
      { rulesetIdentity, state: equipped, action: null },
      catalog,
      'continued',
      signal(),
    )
    expect(currentFilm(next)?.compatibilityId).toBe('equipped-mace')
    expect(currentFilm(next)?.frames[0]?.state).toEqual(equipped)
    expect(fetch).toHaveBeenCalledTimes(1)
  },
)

it.each([
  { baseCompatibilityId: 'wrong-base', compatibilityId: 'base' },
  { baseCompatibilityId: null, compatibilityId: 'base' },
  { baseCompatibilityId: 'base', compatibilityId: 'wrong-item' },
  { baseCompatibilityId: 'base', compatibilityId: 'base', sameRules: false },
])('rejects inconsistent identity receipts %#', async (receipt) => {
  vi.stubGlobal(
    'fetch',
    vi.fn().mockResolvedValue(
      jsonResponse({
        compatible: true,
        sameRules: true,
        state: root,
        abyss: null,
        reasons: [],
        ...receipt,
      }),
    ),
  )
  await expect(
    checkSessionCompatibility(
      { ...initialFixture, compatibilityId: 'base' },
      root,
      undefined,
      'base',
      signal(),
    ),
  ).rejects.toThrow('Invalid continued checkpoint')
})

it('rejects reference responses from a different ruleset', async () => {
  vi.stubGlobal(
    'fetch',
    vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ entries: [] }), {
        headers: { 'X-Crafting-Ruleset': 'other' },
      }),
    ),
  )
  await expect(
    loadModifierPools(initialFixture, root, true, signal()),
  ).rejects.toThrow()
})

it('keeps per-item identity when rewinding into a separate craft film', async () => {
  vi.stubGlobal('fetch', vi.fn(fixtureFetch))
  const result = await applyCurrency(
    root,
    'TRANSMUTATION',
    initialFixture.modifiers,
    signal(),
    [],
    initialFixture.rulesetIdentity,
  )
  const history = recordCraft(
    startFilm(
      emptyFilms(),
      root,
      'root',
      initialFixture.rulesetIdentity,
      undefined,
      'equipped-key',
    ),
    root,
    result,
    'unused',
  )
  const original = structuredClone(history.films[0])
  const branched = recordCraft(
    viewFrame(history, 0),
    root,
    result,
    'branch',
    'base-key',
  )
  expect(currentFilm(branched)?.compatibilityId).toBe('equipped-key')
  expect(branched.films[0]).toEqual(original)
})

it('restores the equipped rules at the install frame and inherits them only forward', async () => {
  vi.stubGlobal('fetch', vi.fn(fixtureFetch))
  const identity = initialFixture.rulesetIdentity
  const result = await applyCurrency(
    root,
    'TRANSMUTATION',
    initialFixture.modifiers,
    signal(),
    [],
    identity,
  )
  const installed = {
    ...result.state,
    augmentSockets: 1,
    installedAugments: [{ slotIndex: 0, augmentId: 'Serles_Triumph' }],
  }
  const history = recordCraft(
    startFilm(emptyFilms(), root, 'mace', identity, undefined, 'base-key'),
    root,
    {
      ...result,
      action: 'INSTALL_AUGMENT',
      state: installed,
      compatibilityId: 'equipped-key',
    },
    'install',
  )
  const complete = recordCraft(
    history,
    installed,
    { ...result, state: installed },
    'next',
  )
  const { documentFor, decodeDocument } =
    await import('./session-history/transfer')
  const film = decodeDocument(
    JSON.stringify(documentFor(currentFilm(complete)!)),
  ).film
  const keys = () => film.frames.map((f) => frameCompatibilityId(film, f))
  expect(keys()).toEqual(['base-key', 'equipped-key', 'equipped-key'])
  expect(film.frames[2]?.compatibilityId).toBeUndefined()
  for (const [index, key] of keys().entries()) {
    const fork = forkFilm(
      viewFrame(complete, index),
      film.frames[index]!.state,
      'fork',
      identity,
      'base-key',
    )
    expect(currentFilm(fork)?.compatibilityId).toBe(key)
  }
  delete film.frames[1]!.compatibilityId
  expect(keys()).toEqual(['base-key', undefined, undefined])
  const legacy = {
    ...film,
    compatibilityId: 'equipped-key',
    frames: film.frames.slice(1),
  }
  legacy.frames[0]!.action = null
  expect(frameCompatibilityId(legacy, legacy.frames[1]!)).toBe('equipped-key')
})

it('uses the new checkpoint key when the source item or ruleset differs', () => {
  const identity = initialFixture.rulesetIdentity
  const history = startFilm(
    emptyFilms(),
    root,
    'source',
    identity,
    undefined,
    'source-key',
  )
  for (const next of [
    forkFilm(history, root, 'next', 'new-rules', 'new-key'),
    forkFilm(history, { ...root, itemLevel: 1 }, 'next', identity, 'new-key'),
  ]) {
    expect(currentFilm(next)?.compatibilityId).toBe('new-key')
    expect(currentFilm(next)?.continuationOf).toBeUndefined()
  }
})

it('receives a pool delta with a verified craft, reuses it without a second request and strips it from history', async () => {
  const { rememberPool, cachedPool } =
    await import('./modifier-pool/poolSnapshots')
  const identity = initialFixture.rulesetIdentity
  const revision = 'c'.repeat(64)
  rememberPool(root, true, identity, { revision, entries: [] })
  const fetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const response = await fixtureFetch(input, init)
    const value = await response.json()
    return jsonResponse({
      ...value,
      modifierPool: {
        fromRevision: revision,
        revision: 'd'.repeat(64),
        reset: false,
        entries: [
          {
            modifierId: 'p',
            kind: 'ordinary',
            eligible: false,
            reasons: ['FAMILY_OCCUPIED'],
            actions: [],
          },
        ],
        removed: [],
      },
    })
  })
  vi.stubGlobal('fetch', fetch)
  const result = await applyCurrency(
    root,
    'TRANSMUTATION',
    initialFixture.modifiers,
    signal(),
    [],
    identity,
  )
  expect(result).not.toHaveProperty('modifierPool')
  expect(
    new Headers(fetch.mock.calls[0]![1]?.headers).get(
      'X-Modifier-Pool-Revision',
    ),
  ).toBe(revision)
  const pool = await loadModifierPools(
    initialFixture,
    result.state,
    true,
    signal(),
  )
  expect(pool.entries[0]?.reasons).toEqual(['FAMILY_OCCUPIED'])
  expect(cachedPool(result.state, true, identity)?.revision).toBe(
    'd'.repeat(64),
  )
  expect(fetch).toHaveBeenCalledTimes(1)
})
