import { afterEach, expect, it, vi } from 'vitest'
import { validAbyssResponse } from './abyssResponse'
import type { WorkbenchBaseKey } from './baseRegistry'
import { workbenchJewelBases } from './basicJewel'
import { applyChaosRepeat } from './chaos-repeat/api/applyChaosRepeat'
import { loadInitial } from './craftingApi'
import { sameItemState } from './crafting-state/itemIdentity'
import { rulesetHeader } from './rulesetIdentity'
import { applyCurrency, type WorkbenchAction } from './workbenchApi'
import {
  releaseFixture as fixture,
  type Http,
} from '../../shared/test/workbenchReleaseFixtures'
import {
  currentFrame,
  emptyFilms,
  LocalFilmRepository,
  recordAbyss,
  recordChaosRepeat,
  recordCraft,
  startFilm,
  verifiedFrameEvidence,
  verifiedHistoryState,
} from './workbenchHistory'

function http<T>(value: Http<T>) {
  return new Response(JSON.stringify(value.body), {
    status: value.status,
    headers: {
      'Content-Type': 'application/json',
      [rulesetHeader]: value.rulesetHeader,
    },
  })
}

function capture<T>(value: Http<T>) {
  const fetch = vi.fn().mockImplementation(() => Promise.resolve(http(value)))
  vi.stubGlobal('fetch', fetch)
  return fetch
}

const signal = () => new AbortController().signal
async function load(base: WorkbenchBaseKey) {
  const request = capture(fixture.initials[base]!)
  const initial = await loadInitial(82, signal(), base, true)
  expect(request.mock.calls[0]?.[0]).toContain(
    base === 'solar' ? '/crafting/initial?' : `base=${base}&`,
  )
  return initial
}

afterEach(() => {
  localStorage.clear()
  vi.unstubAllGlobals()
})

it('captures the matching API catalog for every supported jewel base', async () => {
  for (const [base, id] of Object.entries(workbenchJewelBases)) {
    const initial = await load(base as WorkbenchBaseKey)
    expect(initial.state.baseItemId).toBe(id)
  }
})

it.each(fixture.cases)('$base $label', async (sample) => {
  const { base, before, action, activeOmens, response } = sample
  const initial = await load(base)
  const request = capture(response)
  const identity = initial.rulesetIdentity
  const history = startFilm(
    emptyFilms(),
    before,
    'capture',
    identity,
    initial.compatibilityId,
  )
  expect(verifiedHistoryState(before, initial)).toBe(true)
  const result = await applyCurrency(
    before,
    action,
    initial.modifiers,
    signal(),
    activeOmens,
    identity,
  )
  expect(request.mock.calls[0]?.[0]).toBe('/api/v1/crafting/workbench/apply')
  expect(JSON.parse(request.mock.calls[0]![1].body)).toEqual({
    state: before,
    action,
    activeOmens,
  })
  expect(result).toEqual(response.body)
  const next = recordCraft(history, before, result, 'capture')
  if (result.applied) {
    const repository = new LocalFilmRepository(localStorage)
    repository.save(next)
    const frame = currentFrame(repository.load())!
    expect(frame.state).toEqual(result.state)
    expect(verifiedHistoryState(frame.state, initial)).toBe(true)
    expect(verifiedFrameEvidence(frame, initial)?.events).toEqual(result.events)
  } else {
    expect(next).toBe(history)
    expect(sameItemState(result.state, before)).toBe(true)
  }
})

it.each(fixture.repeats)(
  'validates captured Chaos repeat on $base',
  async ({ base, request, response }) => {
    const initial = await load(base)
    capture(response)
    if (request.state.kind !== 'CONCRETE') throw Error('Expected concrete item')
    const before = request.state.item
    const history = startFilm(
      emptyFilms(),
      before,
      'capture',
      initial.rulesetIdentity,
    )
    const result = await applyChaosRepeat(request, initial, signal())
    if (response.body.actualUses === 0) {
      expect(result).toMatchObject({
        kind: 'no-use',
        termination: 'INAPPLICABLE',
      })
      expect(response.body.finalState.kind).toBe('CONCRETE')
      if (response.body.finalState.kind === 'CONCRETE')
        expect(sameItemState(response.body.finalState.item, before)).toBe(true)
      expect(currentFrame(history)?.state).toEqual(before)
    } else {
      expect(result).toMatchObject({
        kind: 'completed',
        actualUses: response.body.actualUses,
        finalState: response.body.finalState,
      })
      if (result.kind !== 'completed') throw Error('Expected completed repeat')
      const next = recordChaosRepeat(
        history,
        result.receipt,
        'capture',
        initial,
      )
      const repository = new LocalFilmRepository(localStorage)
      repository.save(next)
      expect(currentFrame(repository.load())?.chaosRepeat?.uses).toBe(
        result.actualUses,
      )
    }
  },
)

it.each(fixture.reveals)(
  'accepts the actual revealed modifier for $base and stores the exact roll',
  async ({ base, before, hidden, eligible, candidate, selected }) => {
    const initial = await load(base)
    expect(eligible.body).toContain(candidate.modifierId)
    expect(eligible.body.every((id) => initial.modifiers[id])).toBe(true)
    expect(validAbyssResponse('desecrate', hidden.body, before, initial)).toBe(
      true,
    )
    expect(validAbyssResponse('select', selected.body, before, initial)).toBe(
      true,
    )
    const first = recordAbyss(
      emptyFilms(),
      before,
      hidden.body,
      'Preserved_Cranium',
      'reveal',
      initial.rulesetIdentity,
    )
    const films = recordAbyss(
      first,
      currentFrame(first)!.state,
      selected.body,
      'DESECRATION_REVEAL',
      'reveal',
      initial.rulesetIdentity,
    )
    const repository = new LocalFilmRepository(localStorage)
    repository.save(films)
    const state = currentFrame(repository.load())!.state
    expect(state.explicits).toContainEqual(expect.objectContaining(candidate))
    expect(verifiedHistoryState(state, initial)).toBe(true)
  },
)

it('rejects the unconfirmed Flux response and declines malformed confirmed rolls', async () => {
  const initial = await load('ruby')
  const annuled = fixture.cases.find(
    (c) => c.base === 'ruby' && c.action === 'ANNULMENT',
  )!
  const flux = fixture.unconfirmedFlux
  expect(flux.body.code).toBe('CATALOG_DATA_UNCONFIRMED')
  capture(flux)
  await expect(
    applyCurrency(
      annuled.before,
      'CHILLING_FLUX' as WorkbenchAction,
      initial.modifiers,
      signal(),
      [],
      initial.rulesetIdentity,
    ),
  ).rejects.toThrow('unchanged')

  const sample = fixture.cases.find(
    (c) => c.base === 'ruby' && c.action === 'DIVINE',
  )!
  for (const modifier of [
    { ...sample.response.body.state.explicits[0]!, modifierId: 'unknown' },
    { ...sample.response.body.state.explicits[0]!, values: { invalid: 9 } },
  ]) {
    const bad = structuredClone(sample.response)
    bad.body.state.explicits[0] = modifier
    capture(bad)
    await expect(
      applyCurrency(
        sample.before,
        sample.action,
        initial.modifiers,
        signal(),
        [],
        initial.rulesetIdentity,
      ),
    ).rejects.toThrow('unchanged')
  }
})
