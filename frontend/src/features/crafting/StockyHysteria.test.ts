import { afterEach, expect, it, vi } from 'vitest'
import { releaseFixture } from '../../shared/test/workbenchReleaseFixtures'
import { applyCurrency } from './workbenchApi'
import { sameItemState } from './crafting-state/itemIdentity'
import type { AppliedItem } from './workbenchApi'

const { before, action, activeOmens, response } = releaseFixture.cases.find(
  (c) => c.base === 'stocky' && c.action === 'ESSENCE_HYSTERIA',
)!
const initial = releaseFixture.initials.stocky!.body
const result = response.body

function apply(body: AppliedItem) {
  vi.stubGlobal('fetch', () =>
    Promise.resolve(
      new Response(JSON.stringify(body), {
        headers: { 'X-Crafting-Ruleset': response.rulesetHeader },
      }),
    ),
  )
  return applyCurrency(
    before,
    action,
    initial.modifiers,
    new AbortController().signal,
    activeOmens,
    initial.rulesetIdentity,
  )
}

afterEach(() => vi.unstubAllGlobals())

it('keeps the fractured roll and both omens when the 1.0 glove outcome is pending', async () => {
  const applied = await apply(result)
  expect(applied.applied).toBe(false)
  expect(applied.events).toEqual([])
  expect(sameItemState(applied.state, before)).toBe(true)
  expect(applied.state.explicits.some((m) => m.fractured)).toBe(true)
  expect(applied.consumedOmens).toEqual([])
  expect(applied.remainingOmens).toEqual(activeOmens)
})

it('rejects a misleading pending response that edits a roll, appends an event, or consumes an omen', async () => {
  for (const invalid of [
    {
      ...result,
      state: { ...result.state, explicits: result.state.explicits.slice(1) },
    },
    {
      ...result,
      events: [
        {
          kind: 'REMOVE' as const,
          modifierId: before.explicits[0]!.modifierId,
          values: {},
          selectionProbability: 1,
        },
      ],
    },
    {
      ...result,
      consumedOmens: [activeOmens[0]!],
      remainingOmens: activeOmens.slice(1),
    },
  ]) {
    await expect(apply(invalid)).rejects.toThrow('unchanged')
  }
})
