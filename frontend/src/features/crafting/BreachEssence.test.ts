import { expect, it, vi } from 'vitest'
import { releaseFixture } from '../../shared/test/workbenchReleaseFixtures'
import { applyCurrency } from './workbenchApi'
import type { AppliedItem } from './workbenchApi'

const { before, action, activeOmens, response } = releaseFixture.cases.find(
  (c) => c.base === 'solar' && c.action === 'ESSENCE_BREACH',
)!
const initial = releaseFixture.initials.solar!.body
const result = response.body
const apply = (body: AppliedItem) => {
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

it('accepts a guaranteed prefix replacement with exact preservation and matching omen consumption', async () => {
  expect((await apply(result)).state).toEqual(result.state)
  expect(
    result.state.explicits.find(
      (m) => m.modifierId === result.events[1]?.modifierId,
    )?.fractured,
  ).toBe(true)
  expect(result.consumedOmens).toEqual(['Omen_of_Sinistral_Crystallisation'])
})

it('rejects invented choices, wrong removal ledger, changed fracture and missing omen consumption', async () => {
  for (const invalid of [
    {
      ...result,
      events: [
        result.events[0]!,
        { ...result.events[1]!, selectionProbability: 1 / 3 },
      ],
    },
    {
      ...result,
      events: [
        { ...result.events[0]!, modifierId: before.explicits[1]!.modifierId },
        result.events[1]!,
      ],
    },
    {
      ...result,
      assumptions: [
        {
          ...result.assumptions[0]!,
          candidates: [before.explicits[1]!.modifierId],
        },
      ],
    },
    {
      ...result,
      consumedOmens: [],
      remainingOmens: [...result.consumedOmens, ...result.remainingOmens],
    },
    {
      ...result,
      state: {
        ...result.state,
        explicits: result.state.explicits.map((m) => ({
          ...m,
          fractured: false,
        })),
      },
    },
  ]) {
    await expect(apply(invalid)).rejects.toThrow('Your item is unchanged')
  }
})
