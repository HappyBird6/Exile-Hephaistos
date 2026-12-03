import { craftingFetch as fetch } from '../../../shared/gameIdTransport'
import { rulesetHeaders, verifyRulesetResponse } from '../rulesetIdentity'
import type { ConcreteItem } from '../workbenchApi'
import { readGoalFilterResponse } from './api'
import type { Catalog, GoalFilter, Issue, Recommendation } from './types'
type Evaluation = {
  status: string
  generalStatus: string
  groups: {
    id: string
    status: string
    count: number | null
    score: number | null
    exactScore?: { numerator: string; denominator: string }
    entries: {
      id: string
      status: string
      presence: string
      value: number | null
      exactValue?: { numerator: string; denominator: string }
    }[]
  }[]
  issues: Issue[]
}
export async function evaluateNumericItemOnly(
  item: ConcreteItem,
  goal: GoalFilter,
  signal: AbortSignal,
  rulesetIdentity: string,
) {
  const response = await fetch(
    '/api/v1/crafting/support/goal-filters/evaluate',
    {
      method: 'POST',
      signal,
      headers: rulesetHeaders(rulesetIdentity),
      body: JSON.stringify({ item, goal }),
    },
  )
  if (response.ok) verifyRulesetResponse(response, rulesetIdentity)
  return {
    evaluation: await readGoalFilterResponse<Evaluation>(response),
    recommendation: undefined,
  }
}
export async function evaluateNumericItem(
  item: ConcreteItem,
  goal: GoalFilter,
  activeOmens: string[],
  maxMillis: number,
  signal: AbortSignal,
  rulesetIdentity: string,
) {
  async function post<T>(path: string, body: unknown): Promise<T> {
    const response = await fetch(
      `/api/v1/crafting/support/goal-filters/${path}`,
      {
        method: 'POST',
        signal,
        headers: rulesetHeaders(rulesetIdentity),
        body: JSON.stringify(body),
      },
    )
    if (response.ok) verifyRulesetResponse(response, rulesetIdentity)
    return readGoalFilterResponse<T>(response)
  }
  const evaluation = await post<Evaluation>('evaluate', { item, goal })
  const recommendation = await post<Recommendation>('recommend', {
    item,
    goal,
    activeOmens,
    limits: { maxStates: 10000, maxEdges: 100000, maxMillis },
  })
  return { evaluation, recommendation }
}

export function presentNumericStats(
  item: ConcreteItem | null,
  catalog: Catalog,
): Set<string> {
  const present = new Set<string>()
  if (
    !item ||
    item.baseItemId !== catalog.context.baseItemId ||
    item.snapshotId !== catalog.context.snapshotId
  )
    return present
  for (const stat of catalog.stats) {
    if (stat.kind === 'PSEUDO') continue
    const sources = stat.kind === 'EXPLICIT' ? item.explicits : item.implicits
    if (
      sources.some((modifier) =>
        stat.sourceStatIds.some(
          (id) =>
            (id.startsWith(
              (catalog.sourceModifiers?.[modifier.modifierId]?.affixType ??
                '') + '/',
            ) &&
              Object.hasOwn(modifier.values, id.slice(id.indexOf('/') + 1))) ||
            modifier.modifierId === id ||
            (id.startsWith(modifier.modifierId + '/') &&
              Object.hasOwn(
                modifier.values,
                id.slice(modifier.modifierId.length + 1),
              )) ||
            Object.hasOwn(modifier.values, id),
        ),
      )
    )
      present.add(stat.statId)
  }
  return present
}
