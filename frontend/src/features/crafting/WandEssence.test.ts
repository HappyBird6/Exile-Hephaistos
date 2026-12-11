import { afterEach, expect, it, vi } from 'vitest'
import {
  initialFixture,
  jsonResponse,
} from '../../shared/test/craftingFixtures'
import actual from '../../shared/test/wand-essence-responses.json'
import { releaseFixture } from '../../shared/test/workbenchReleaseFixtures'
import { applyCurrency } from './workbenchApi'
import type { ConcreteItem } from './workbenchApi'
import type { Definition } from './craftingApi'
import { loadInitial } from './craftingApi'
import { maximumQuality } from './qualityLimit'
import { supportsConcreteStateShape } from './workbenchStateShape'

afterEach(() => vi.unstubAllGlobals())
const definitions = actual.definitions as Record<string, Definition>
const base = 'Metadata/Items/Weapons/OneHandWeapons/Wands/FourWand3'
it.each(['missing', 'extra', 'out-of-range', 'source', 'missing-ledger'])(
  'rejects forged %s replacement data',
  async (kind) => {
    const capture = releaseFixture.cases.find(
      (c) => c.base === 'wand' && c.action === 'GREATER_ESSENCE_SEEKING',
    )!
    const initial = releaseFixture.initials.wand!.body
    const { body: result, rulesetHeader } = capture.response
    const response = structuredClone(result)
    const event = response.events.find((e) => e.kind === 'ADD')!,
      modifier = response.state.explicits.find(
        (m) => m.modifierId === event.modifierId,
      )!,
      key = Object.keys(modifier.values)[0]!
    if (kind === 'missing') {
      delete modifier.values[key]
      delete event.values[key]
    } else if (kind === 'extra') {
      modifier.values['forged'] = 1
      event.values['forged'] = 1
    } else if (kind === 'out-of-range') {
      modifier.values[key] =
        initial.modifiers[modifier.modifierId]!.stats![0]!.max + 1
      event.values[key] = modifier.values[key]!
    } else if (kind === 'source')
      response.assumptions.find(
        (a) => a.id === 'assumed-source-integer-roll-v1',
      )!.sourceUrl = 'https://poe2db.tw/us/hover?s=Data%5CMods%2FUnverified'
    else
      response.assumptions = response.assumptions.filter(
        (a) => a.id !== 'assumed-source-integer-roll-v1',
      )
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify(response), {
          status: 200,
          headers: { 'X-Crafting-Ruleset': rulesetHeader },
        }),
      ),
    )
    await expect(
      applyCurrency(
        capture.before,
        capture.action,
        initial.modifiers,
        new AbortController().signal,
        capture.activeOmens,
        initial.rulesetIdentity,
      ),
    ).rejects.toThrow('Could not verify')
  },
)
it('dispatches Wand initial separately and rejects a valid Bow response delivered for Wand', async () => {
  const initial = {
    ...initialFixture,
    state: { ...initialFixture.state, baseItemId: base, implicits: [] },
    augmentSockets: null,
  }
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(jsonResponse(initial))
    .mockResolvedValueOnce(
      jsonResponse({
        ...initial,
        state: {
          ...initial.state,
          baseItemId: 'Metadata/Items/Weapons/TwoHandWeapons/Bows/FourBow1',
        },
      }),
    )
  vi.stubGlobal('fetch', fetch)
  await expect(
    loadInitial(82, new AbortController().signal, 'wand'),
  ).resolves.toMatchObject({ state: { baseItemId: base } })
  expect(fetch.mock.calls[0]![0]).toBe(
    '/api/v1/crafting/workbench/initial?base=wand&itemLevel=82&catalog=shared',
  )
  await expect(
    loadInitial(82, new AbortController().signal, 'wand'),
  ).rejects.toThrow('verify')
})
it('preserves the known cap and refuses unimplemented sockets or innate-skill projections', () => {
  const state = actual.captures[0]!.before as ConcreteItem
  expect(maximumQuality(state, definitions)).toBe(20)
  expect(supportsConcreteStateShape(state)).toBe(true)
  expect(supportsConcreteStateShape({ ...state, augmentSockets: 0 })).toBe(true)
  expect(
    supportsConcreteStateShape({
      ...state,
      innateSkill: { name: 'Mana Drain', level: 20 },
    }),
  ).toBe(false)
})
