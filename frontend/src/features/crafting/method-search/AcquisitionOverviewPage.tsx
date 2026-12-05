import { isRulesetMismatch } from '../goal-filter/api'
import { useRouteKeys, resolveRoute } from './routeIdentity'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useI18n } from '../../../shared/i18n/i18n'
import { craftStartMessages } from '../goal-filter/craftStartMessages'
import { hasActiveTotalGoal } from '../goal-filter/types'
import { isFlatRouteGoal } from '../goal-filter/testRouteGoal'
import { loadStart } from '../goal-filter/savedStart'
import { acquisitionRouteQuery, coverageComplete } from './acquisitionRouteApi'
import { acquisitionRouteFilm } from './acquisitionRouteFilm'
import {
  branchExampleRoute,
  branchOverviewKey,
  routeBranches,
} from './routeBranches'
import {
  readRouteGrades,
  hasGradeOverride,
  fixedRouteQuery,
  evaluatedRouteResult,
} from './fixedRouteGrades'
import { pathTreeMessages } from '../path-tree/messages'
import { historyMessages } from '../session-history/messages'
import { SessionOverviewLayout } from '../session-history/SessionOverviewLayout'
import { SessionOverviewPage } from '../session-history/SessionOverviewPage'
import type { Film } from '../workbenchHistory'

export default function AcquisitionOverviewPage() {
  const { locale, t } = useI18n()
  const messages = pathTreeMessages[locale]
  const params = new URLSearchParams(location.search)
  const requestId = params.get('request')
  const indexText = params.get('route') ?? ''
  const hint = /^(0|[1-9]\d*)$/.test(indexText) ? Number(indexText) : NaN
  const valid = !!requestId && Number.isSafeInteger(hint)
  const client = useQueryClient()
  const cached =
    client.getQueryData<Film>([
      'plan-film',
      location.pathname + location.search,
    ]) ??
    client.getQueryData<Film>([
      'plan-film',
      '/support-test/overview' + location.search,
    ])
  const saved =
    valid && !cached && params.has('routeKey')
      ? loadStart('support-test-start')?.searchRequest
      : null
  const request =
    saved &&
    saved.clientRequestId === requestId &&
    isFlatRouteGoal(saved.goal) &&
    !hasActiveTotalGoal(saved.goal)
      ? saved
      : null
  const query = useQuery(acquisitionRouteQuery(request))
  const base = query.data
  const keys = useRouteKeys(base)
  const index = resolveRoute(keys, params.get('routeKey'))
  const recipe = base?.routes[index]
  const grades = recipe ? readRouteGrades(location.search, recipe) : null
  const changed = hasGradeOverride(recipe, grades)
  const replay = useQuery(fixedRouteQuery(request, base, index, grades))
  const displayed =
    base && grades
      ? changed
        ? replay.data && evaluatedRouteResult(base, index, replay.data)
        : base
      : null
  const branchKey = params.get('branch')
  const branch =
    branchKey && request && base && recipe
      ? routeBranches(base, request)(index, 0)
          .flatMap((group) => group.branches)
          .find((candidate) => branchOverviewKey(candidate) === branchKey)
      : undefined
  const shown =
    branch && base
      ? { ...base, routes: [branchExampleRoute(base, branch)] }
      : branchKey
        ? null
        : displayed
  const film =
    valid &&
    (cached ??
      (request &&
        shown &&
        acquisitionRouteFilm(
          request,
          shown,
          changed || branch ? 0 : index,
          locale,
          index,
        )))
  const activeQuery = changed ? replay : query
  const backLabel = t('workspace.support')
  const backParams = new URLSearchParams()
  if (valid && (cached || (index >= 0 && grades))) {
    backParams.set('request', requestId)
    backParams.set('route', index >= 0 ? String(index) : indexText)
    if (params.has('routeKey'))
      backParams.set('routeKey', params.get('routeKey')!)
    const selectedGrades = params.get('grades')
    if (selectedGrades && (cached || grades))
      backParams.set('grades', selectedGrades)
  }
  const backHref = backParams.size
    ? '/?workbench=support&' + backParams
    : '/?workbench=support'
  const title = historyMessages[locale].title
  if (film)
    return (
      <SessionOverviewPage
        id={film.id}
        source={{ film, title: film.title ?? title, backHref, backLabel }}
      />
    )

  return (
    <SessionOverviewLayout
      title={title}
      backHref={backHref}
      backLabel={backLabel}
    >
      {request && activeQuery.isError ? (
        <p role="alert">
          {messages.error}{' '}
          {isRulesetMismatch(activeQuery.error) ? (
            <a href="/?workbench=support">{backLabel}</a>
          ) : (
            <button type="button" onClick={() => void activeQuery.refetch()}>
              {craftStartMessages[locale].retry}
            </button>
          )}
        </p>
      ) : (
        <p role="status">
          {request && (activeQuery.isPending || (!!base && !keys))
            ? messages.calculating
            : changed && replay.data && !coverageComplete(replay.data)
              ? messages.unknown
              : messages.unavailable}
        </p>
      )}
    </SessionOverviewLayout>
  )
}
