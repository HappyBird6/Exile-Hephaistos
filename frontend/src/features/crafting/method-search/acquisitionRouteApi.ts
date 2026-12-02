import { traceLabel } from '../../../shared/apiTrace'
import { queryOptions, skipToken } from '@tanstack/react-query'
import { craftingFetch } from '../../../shared/gameIdTransport'
import { GoalFilterApiError, readGoalFilterResponse } from '../goal-filter/api'
import type { CreateRequest } from '../path-tree/types'
import { rulesetHeaders, verifyRulesetResponse } from '../rulesetIdentity'
import type { ConcreteItem } from '../workbenchApi'
import type {
  ProbabilityBounds,
  ProjectedOmenOutcomes,
} from '../workbenchHistory'

export interface RouteOption {
  hasLowerBound?: boolean
  hasUpperBound?: boolean
  number: number
  modifierIds: string[]
}

export interface AcquisitionChance {
  probability: number | null
  probabilityBounds?: ProbabilityBounds
}

export interface AcquisitionStep {
  /** The explicit modifier locked by this particular Fracturing Orb outcome. */
  fracturedModifierId?: string
  /** Replacement essence removed the unrevealed desecrated slot in this outcome. */
  consumedDesecratedSlot?: boolean
  dummy?: boolean
  /** The chosen example acquired a goal incidentally during this step's preparation. */
  lucky?: boolean
  repeatUntilHit?: true
  repeatTarget?: number
  omenOutcomes?: ProjectedOmenOutcomes
  action: string
  /** Cumulative probability of reaching this post-action outcome from the starting item. */
  reachChance?: AcquisitionChance | null
  chance?: AcquisitionChance | null
  expectedUses?: number | null
  maxUses?: number
  socketIndex?: number | null
  omens: string[]
  acquired: number[]
  lost: number[]
}

export interface FractureStrategy {
  decisionId: string
  stepIndex: number
  successChance: AcquisitionChance
  baselineChance: AcquisitionChance
  conditionalChance: AcquisitionChance
}

export interface AcquisitionRoute {
  fractureStrategy?: FractureStrategy
  lucky?: boolean
  cardIndex: number
  order: number[]
  steps: AcquisitionStep[]
  /** Post-action snapshots, including the hidden slot after a bone and the chosen modifier after REVEAL. */
  stateIndices: number[]
  probability: number | null
  probabilityBounds?: ProbabilityBounds
}

export interface BranchOutcome {
  blocked?: boolean
  stateIndex: number
  acquired: number[]
  lost: number[]
  consumedDesecratedSlot: boolean
}

export interface AcquisitionResult {
  branchPoints?: {
    routeIndex: number
    stepIndex: number
    outcomes: BranchOutcome[]
  }[]
  cards: { options: RouteOption[] }[]
  states: ConcreteItem[]
  routes: AcquisitionRoute[]
  complete: boolean
  coverageComplete?: boolean
  diagnostics?: {
    stage: string
    outcomeBudget: number
    branchExamples?: {
      budget: number
      used: number
      inputsEvaluated: number
      outcomesEnumerated: number
      budgetLimited: boolean
    }
    search: {
      actions: Record<
        string,
        { trials: number; outcomes: number; accepted: number }
      >
    } | null
  }
}

export function coverageComplete(result: AcquisitionResult) {
  return result.coverageComplete ?? result.complete
}

export function acquisitionRouteQuery(request: CreateRequest | null) {
  return queryOptions({
    queryKey: [
      'support-test-routes',
      request?.start.provenance.rulesetIdentity,
      request?.start.item,
      request?.goal,
      ...(request?.qualityCatalyst ? [request.qualityCatalyst] : []),
    ],
    queryFn: request
      ? ({ signal, client }) => {
          const key = ['support-progress', request.clientRequestId]
          client.setQueryDefaults(['support-progress'], { gcTime: 0 })
          client.setQueryData(key, [] as AcquisitionRoute[])
          return loadAcquisitionRoutes(request, signal, (batch) =>
            client.setQueryData<AcquisitionRoute[]>(key, (previous) => [
              ...(previous ?? []),
              ...batch,
            ]),
          )
        }
      : skipToken,
    staleTime: Infinity,
    retry: false,
  })
}

export async function loadAcquisitionRoutes(
  request: CreateRequest,
  signal: AbortSignal,
  onProgress?: (routes: AcquisitionRoute[]) => void,
): Promise<AcquisitionResult> {
  const { item, provenance } = request.start
  const token = crypto.randomUUID()
  let offset = 0
  const polls = new AbortController()
  let timer: ReturnType<typeof setTimeout>
  async function poll() {
    try {
      const response = await craftingFetch(
        '/api/v1/crafting/support/goal-filters/test-routes/progress?offset=' +
          offset,
        {
          signal: polls.signal,
          headers: {
            ...rulesetHeaders(provenance.rulesetIdentity),
            'X-Route-Progress': token,
          },
          cache: 'no-store',
        },
      )
      if (response.ok) {
        verifyRulesetResponse(response, provenance.rulesetIdentity)
        const batch: AcquisitionRoute[] = await response.json()
        if (
          !polls.signal.aborted &&
          !signal.aborted &&
          Array.isArray(batch) &&
          batch.length
        ) {
          onProgress?.(batch)
          offset += batch.length
        }
      }
    } catch {
      /* The original request still delivers its complete result. */
    }
    if (!polls.signal.aborted && !signal.aborted) timer = setTimeout(poll, 5000)
  }
  if (onProgress) timer = setTimeout(poll, 5000)
  try {
    const response = await craftingFetch(
      '/api/v1/crafting/support/goal-filters/test-routes',
      {
        method: 'POST',
        signal,
        headers: {
          ...rulesetHeaders(provenance.rulesetIdentity),
          ...(onProgress ? { 'X-Route-Progress': token } : {}),
        },
        body: JSON.stringify({
          item,
          goal: request.goal,
          qualityCatalyst: request.qualityCatalyst,
        }),
      },
    )
    return await readAcquisitionResponse(response, request)
  } finally {
    clearTimeout(timer!)
    polls.abort()
  }
}

export async function readAcquisitionResponse(
  response: Response,
  request: CreateRequest,
) {
  const label = traceLabel(response)
  const { item, provenance } = request.start
  console.info(label, '탐색 입력', {
    request: request.clientRequestId,
    base: item.baseItemId,
    level: item.itemLevel,
    rarity: item.rarity,
    explicits: item.explicits.map(({ modifierId, fractured }) => ({
      modifierId,
      fractured,
    })),
    goals: request.goal.groups
      .filter((group) => !group.disabled)
      .map((group) => ({
        type: group.type,
        entries: group.entries
          .filter((entry) => !entry.disabled)
          .map(({ statId, range }) => ({ statId, range })),
      })),
  })
  try {
    if (response.ok) verifyRulesetResponse(response, provenance.rulesetIdentity)
    const result = await readGoalFilterResponse<AcquisitionResult>(response)
    const regular = result.routes.filter((route) => !route.lucky).length
    console.info(label, result.diagnostics?.stage ?? '탐색 응답', {
      cards: result.cards.length,
      firstCardOptions: result.cards[0]?.options,
      routes: result.routes.length,
      regular,
      lucky: result.routes.length - regular,
      complete: result.complete,
      coverageComplete: coverageComplete(result),
      ...result.diagnostics,
    })
    if (result.diagnostics?.search?.actions) {
      console.groupCollapsed(
        label,
        '화폐별 전이 (시도 · 생성 결과 · 채택 결과)',
      )
      console.table(result.diagnostics.search.actions)
      console.groupEnd()
    }
    return result
  } catch (error) {
    console.warn(
      label,
      '탐색 응답 검증 실패',
      error instanceof GoalFilterApiError
        ? error.issues.map(({ code, path }) => ({ code, path }))
        : error instanceof Error
          ? error.name
          : 'Error',
    )
    throw error
  }
}
