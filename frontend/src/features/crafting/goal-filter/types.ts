export const groupTypes = [
  'AND',
  'NOT',
  'IF',
  'COUNT',
  'WEIGHTED_V1',
  'WEIGHTED_V2',
] as const
export type GroupType = (typeof groupTypes)[number]
export type Support = 'SUPPORTED' | 'UNKNOWN' | 'UNSUPPORTED'
export type Range = { min: number | null; max: number | null }
export type Context = {
  snapshotId: string
  baseItemId: string
  itemLevel: number
}
export type Entry = {
  id: string
  statId: string
  unit: string
  range: Range
  weight: number | null
  disabled: boolean
  minimumTier?: number
}
export type Group = {
  id: string
  type: GroupType
  disabled: boolean
  range: Range | null
  entries: Entry[]
}
export type FinalLayout = {
  minFreePrefixes?: number | null
  minFreeSuffixes?: number | null
  allowCrafted?: boolean
  allowDesecrated?: boolean
}
export function hasLayoutGoal(layout?: FinalLayout | null) {
  return (
    !!layout &&
    ((layout.minFreePrefixes ?? 0) > 0 ||
      (layout.minFreeSuffixes ?? 0) > 0 ||
      layout.allowCrafted === false ||
      layout.allowDesecrated === false)
  )
}
export type GoalFilter = {
  version: 1
  catalogVersion: string
  general: {
    baseItemId: string
    itemLevel: Range
    rarities: string[]
    layout?: FinalLayout | null
    quality?: number | null
  }
  groups: Group[]
}
export function hasNumericAffixRange(goal: GoalFilter) {
  return goal.groups.some(
    (group) =>
      !group.disabled &&
      group.entries.some(
        (entry) =>
          !entry.disabled &&
          (entry.range.min !== null || entry.range.max !== null),
      ),
  )
}
export type Issue = {
  code: string
  path: string
  message: string
  severity: 'ERROR' | 'WARNING'
}
export type Stat = {
  statId: string
  label: string
  unit: string
  kind: 'EXPLICIT' | 'IMPLICIT' | 'PSEUDO'
  support: {
    evaluation: Support
    probability: Support
    reasonCode: string | null
  }
  eligible: boolean
  eligibilityReason: string | null
  sourceStatIds: string[]
  contributions: { statId: string; coefficient: number }[]
  sourceUrls: string[]
  sourceDivisor?: number
}
export type Catalog = {
  sourceModifiers?: Record<string, import('../craftingApi').Definition>
  minimumTiers?: Record<string, number[]>
  version: 1
  catalogVersion: string
  context: Context
  groupTypes: {
    type: GroupType
    evaluation: Support
    probability: Support
    reasonCode: string | null
  }[]
  stats: Stat[]
  issues: Issue[]
}
export type Validation = {
  version: 1
  valid: boolean
  issues: Issue[]
  capabilities: { evaluation: Support; probability: Support }
}
export type Recommendation = {
  version: 1
  catalogVersion: string
  evaluation: string
  probability: {
    status: 'COMPLETE' | 'PARTIAL' | 'UNKNOWN' | 'UNSUPPORTED'
    reasonCode: string | null
    modelVersion: string | null
    ledgerVersion: string | null
    interpretation?: string | null
    assumptions?: string[]
  }
  comparisons: {
    sequence: string[]
    successLower: number
    successUpper: number
    failureProbability: number
    unresolvedProbability: number
    complete: boolean
  }[]
  rankingCertified: boolean
  comparedSequences: number
  totalSequences: number | null
}
export interface GoalFilterAdapter {
  readonly id: string
  readonly mock?: boolean
  catalog(context: Context, signal: AbortSignal): Promise<Catalog>
  validate(
    context: Context,
    goal: GoalFilter,
    signal: AbortSignal,
  ): Promise<Validation>
}
export const weighted = (type: GroupType) =>
  type === 'WEIGHTED_V1' || type === 'WEIGHTED_V2'

const totalPrefix = 'hephaistos:v1:pseudo:'
export function isTotalStat(statId: string, catalog?: Catalog) {
  if (statId.startsWith('hephaistos:v1:')) return statId.startsWith(totalPrefix)
  return (
    catalog?.stats.some(
      (stat) => stat.statId === statId && stat.kind === 'PSEUDO',
    ) ?? false
  )
}

export function hasActiveTotalGoal(goal: GoalFilter, catalog?: Catalog) {
  return goal.groups.some(
    (group) =>
      !group.disabled &&
      group.entries.some(
        (entry) => !entry.disabled && isTotalStat(entry.statId, catalog),
      ),
  )
}

export function savedTotalLabel(statId: string) {
  return statId
    .slice(totalPrefix.length)
    .split('_')
    .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
    .join(' ')
}
