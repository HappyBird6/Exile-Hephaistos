import { priceMessages } from '../currency-prices/messages'
import { supportLayoutMessages } from '../supportLayoutMessages'
import { resolveRoute, useRouteKeys } from './routeIdentity'
import { useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, useState } from 'react'
import { gameName, getLocale, useI18n } from '../../../shared/i18n/i18n'
import { manualRevealDefinitions, materialNames } from '../catalogData'
import type { Initial } from '../craftingApi'
import { useCurrencyMarket } from '../currency-prices/context'
import { supportProbabilityText } from '../supportProbability'
import {
  currencyId,
  type NotationStep,
} from '../session-notation/extractSessionNotation'
import { sessionNotationMessages } from '../session-notation/messages'
import { revealAction } from '../abyss-workbench/revealAction'
import { abyssWorkbenchMessages } from '../abyss-workbench/messages'
import {
  workbenchActionNames,
  type WorkbenchAction,
} from '../currencyDefinitions'
import { isRulesetMismatch } from '../goal-filter/api'
import { craftStartMessages } from '../goal-filter/craftStartMessages'
import { localizedAction } from '../localizedCrafting'
import { localizedModifierText } from '../localizedModifiers'
import { displayedModifierValues } from '../sanctification/preciseModifierProjection'
import { pathTreeMessages } from '../path-tree/messages'
import type { CreateRequest } from '../path-tree/types'
import { SessionDetail } from '../session-detail/SessionDetail'
import { historyResources } from '../session-history/resources'
import { SessionListCard } from '../session-library/SessionListCard'
import { sessionLibraryMessages } from '../session-library/sessionLibraryMessages'
import { socketText } from '../socketAugments'
import {
  SessionPlanOverviewLink,
  SessionPlansLayout,
} from './RankedCraftingSessions'
import {
  acquisitionRouteQuery,
  type AcquisitionResult,
  coverageComplete,
  type AcquisitionRoute,
  type AcquisitionStep,
  type RouteOption,
} from './acquisitionRouteApi'
import {
  acquisitionOverviewHref,
  acquisitionRouteCost,
  acquisitionRouteFilm,
  acquisitionRouteTitle,
  qualityMaterialQuantity,
} from './acquisitionRouteFilm'
import { revealPoolMaterial } from '../desecrationCurrency'
import { modifierPoolMessages } from '../modifier-pool/modifierPoolMessages'
import { qualityWorkMessages } from './qualityWorkMessages'
import { acquisitionRouteMessages } from './acquisitionRouteMessages'
import { acquisitionTierText } from './acquisitionTierText'
import {
  evaluatedRouteResult,
  fixedRouteQuery,
  fixedSteps,
  gradeActions,
  gradeSearch,
  hasGradeOverride,
  readRouteGrades,
  routeGrades,
} from './fixedRouteGrades'
import { AcquisitionRouteActions } from './AcquisitionRouteActions'
import { RouteGradePicker } from './RouteGradePicker'
import { fractureSessions } from './fractureStrategy'
import { SessionBranches } from './SessionBranches'
import { branchMessages } from './branchMessages'
import {
  branchExampleRoute,
  routeBranches,
  type SessionBranch,
} from './routeBranches'
import { fractureMessages } from './fractureMessages'
import { acquisitionGroupKey } from './acquisitionRouteGroups'
import { AcquisitionRouteFilters } from './AcquisitionRouteFilters'
import { graphStateMessages } from './graphStateMessages'
import { planTitle } from './probabilityPresentation'

type Props = {
  request: CreateRequest
  definitions: Initial['modifiers']
  baseName: string
  onRulesChanged?: () => void
  active: boolean
}

function materialLabel(id: string) {
  if (id === 'QUALITY_40') return qualityWorkMessages[getLocale()].work
  if (id === 'REVEAL') {
    const { desecration, reveal } = abyssWorkbenchMessages[getLocale()]
    return `${desecration} ${reveal}`
  }
  if (Object.hasOwn(workbenchActionNames, id))
    return localizedAction(id as WorkbenchAction)
  return gameName(id, materialNames[id] ?? id.replaceAll('_', ' '))
}

function stepLabel(step: AcquisitionStep) {
  const materials = [step.action, ...step.omens].map(materialLabel).join(' + ')
  const quantity = qualityMaterialQuantity(step)
  if (quantity !== undefined) return `${materials} ×${quantity}`
  return step.socketIndex == null
    ? materials
    : `${materials} (${socketText().socket} ${step.socketIndex + 1})`
}

export function AcquisitionRouteResults({
  request,
  definitions,
  baseName,
  onRulesChanged,
}: Props) {
  const { locale } = useI18n()
  const messages = pathTreeMessages[locale]
  const query = useQuery(acquisitionRouteQuery(request))
  const keys = useRouteKeys(query.data)
  if (query.isError) {
    const changed = isRulesetMismatch(query.error)
    return (
      <p role="alert">
        {changed ? messages.changed : messages.error}{' '}
        <button
          type="button"
          onClick={
            changed && onRulesChanged
              ? onRulesChanged
              : () => void query.refetch()
          }
        >
          {changed && onRulesChanged
            ? supportLayoutMessages[locale].reload
            : craftStartMessages[locale].retry}
        </button>
      </p>
    )
  }
  if (!query.data || !keys)
    return (
      <CalculationProgress
        key={request.clientRequestId}
        complete={!!query.data}
      />
    )
  if (keys.length !== query.data.routes.length)
    return <p role="status">{messages.unavailable}</p>
  return (
    <>
      {coverageComplete(query.data) &&
        query.data.diagnostics?.branchExamples?.budgetLimited && (
          <p role="status">{branchMessages[locale].examplesOmitted}</p>
        )}
      <RouteList
        onRulesChanged={onRulesChanged}
        keys={keys}
        key={request.clientRequestId}
        result={query.data}
        definitions={definitions}
        request={request}
        baseName={baseName}
      />
    </>
  )
}

function CalculationProgress({ complete }: { complete: boolean }) {
  const { locale } = useI18n()
  const [percent, setPercent] = useState(0)
  useEffect(() => {
    const start = Date.now()
    const timer = window.setInterval(() => {
      const elapsed = Date.now() - start
      setPercent(Math.floor((98 * elapsed) / (elapsed + 12000)))
    }, 250)
    return () => window.clearInterval(timer)
  }, [])
  const value = complete ? 100 : percent
  return (
    <label className="route-calculation-progress">
      {pathTreeMessages[locale].calculating} {value}%
      <progress value={value} max={100} />
    </label>
  )
}

function writeSelection(
  requestId: string,
  keys: string[],
  index: number | null,
  grades?: number[],
) {
  if (
    location.pathname !== '/' ||
    new URLSearchParams(location.search).get('workbench') !== 'support'
  )
    return
  if (index !== null && resolveRoute(keys, keys[index]!) !== index) index = null
  const url = new URL(location.href)
  url.searchParams.set('request', requestId)
  if (index === null) {
    url.searchParams.delete('route')
    url.searchParams.delete('routeKey')
  } else {
    url.searchParams.set('route', String(index))
    url.searchParams.set('routeKey', keys[index]!)
  }
  const encoded = index === null ? undefined : gradeSearch(grades)
  if (encoded) url.searchParams.set('grades', encoded)
  else url.searchParams.delete('grades')
  if (url.href !== location.href) history.replaceState(history.state, '', url)
}

function RouteList({
  onRulesChanged,
  keys,
  result,
  definitions: startingDefinitions,
  request,
  baseName,
}: {
  onRulesChanged?: (() => void) | undefined
  keys: string[]
  result: AcquisitionResult
  definitions: Initial['modifiers']
  request: CreateRequest
  baseName: string
}) {
  const { locale } = useI18n()
  const uniqueKeys = useMemo(() => {
    const seen = new Set<string>()
    const unique = new Set<string>()
    for (const key of keys) {
      if (seen.has(key)) unique.delete(key)
      else unique.add(key)
      seen.add(key)
    }
    return unique
  }, [keys])
  const definitions = useMemo(() => {
    const extra: Initial['modifiers'] = {}
    const reveal: Initial['modifiers'] =
      manualRevealDefinitions.definitions as Initial['modifiers']
    for (const card of result.cards)
      for (const option of card.options)
        for (const id of option.modifierIds)
          if (!startingDefinitions[id] && reveal[id]) extra[id] = reveal[id]
    return { ...startingDefinitions, ...extra }
  }, [startingDefinitions, result.cards])
  const copy = acquisitionRouteMessages[locale]
  const messages = pathTreeMessages[locale]
  const changes = graphStateMessages[locale]
  const section = useRef<HTMLElement>(null)
  const cache = useQueryClient()
  const market = useCurrencyMarket()?.data?.snapshot
  const strategies = useMemo(
    () => fractureSessions(result, market),
    [result, market],
  )
  const [branchSelection, setBranchSelection] = useState<{
    root: number
    branch: SessionBranch
    ancestors: SessionBranch[]
  } | null>(null)
  const [preferred, setSelection] = useState<number | null>(() => {
    const params = new URLSearchParams(location.search)
    const index = resolveRoute(keys, params.get('routeKey'))
    return params.get('request') === request.clientRequestId && index >= 0
      ? index
      : null
  })
  const [linkMode, setLinkMode] = useState<
    'automatic' | 'selected' | 'missing'
  >(() => {
    const params = new URLSearchParams(location.search)
    if (
      (params.has('route') || params.has('routeKey')) &&
      (preferred === null ||
        !readRouteGrades(location.search, result.routes[preferred]))
    )
      return 'missing'
    return preferred === null ? 'automatic' : 'selected'
  })
  const needsSelection = linkMode === 'missing'
  const [choices, setChoices] = useState<Record<number, number[]>>(() => {
    const params = new URLSearchParams(location.search)
    if (
      params.get('request') !== request.clientRequestId ||
      preferred === null ||
      params.get('routeKey') !== keys[preferred]
    )
      return {}
    const grades = readRouteGrades(location.search, result.routes[preferred])
    return grades && hasGradeOverride(result.routes[preferred], grades)
      ? { [preferred]: grades }
      : {}
  })
  const [position, setPosition] = useState<{
    route: number
    step: number
  } | null>(null)
  const [showLucky, setShowLucky] = useState(
    () =>
      preferred !== null &&
      (strategies.get(preferred)?.lucky ??
        result.routes[preferred]?.lucky ??
        false),
  )
  const [allowFracture, setAllowFracture] = useState(true)
  const [priceCap, setPriceCap] = useState(Infinity)
  const [minimum, setMinimum] = useState<number | null>(null)
  const [openingRoute, setOpeningRoute] = useState(preferred)
  const changedIndices = Object.keys(choices).map(Number)
  const replays = useQueries({
    queries: changedIndices.map((index) =>
      fixedRouteQuery(request, result, index, choices[index]!),
    ),
  })
  const updated = new Map(
    changedIndices.map((index, i) => [index, replays[i]!]),
  )
  const baseCosts = useMemo(
    () => result.routes.map((route) => acquisitionRouteCost(route, market)),
    [result.routes, market],
  )
  const editedStrategies = new Set(
    changedIndices.map((index) => strategies.get(index)?.key),
  )
  const fractureCopy = fractureMessages[locale]
  const groupKeys = useMemo(
    () =>
      result.routes.map((route) =>
        route.fractureStrategy
          ? null
          : acquisitionGroupKey(result, route, request.start.item, definitions),
      ),
    [result, request.start.item, definitions],
  )
  const chance = (route: AcquisitionRoute) =>
    supportProbabilityText(route, locale)
  function routeSummary(
    route: AcquisitionRoute,
    cost: (typeof baseCosts)[number],
  ) {
    const value = planTitle(cost, locale, chance(route))
    return route.steps.some((s) => s.action === 'FRACTURING')
      ? value + ' · ' + copy.fracture
      : value
  }
  const rows = result.routes.map((route, index) => {
    const entry = updated.get(index)
    const active = entry ? entry.data?.routes[0] : route
    const originalStrategy = strategies.get(index)
    const strategy =
      originalStrategy && !editedStrategies.has(originalStrategy.key)
        ? originalStrategy
        : undefined
    const branchCost =
      entry && active ? acquisitionRouteCost(active, market) : baseCosts[index]!
    const cost = branchCost
    const probability = active
    const lower =
      probability?.probability ?? probability?.probabilityBounds?.lower ?? 0
    const price = active && !cost.incomplete ? cost.exalted : undefined
    let summary = messages.unknown
    if (active) {
      summary = routeSummary(active, cost)
    } else if (entry?.isPending) summary = messages.calculating
    else if (entry?.isError) summary = messages.error
    else if (entry?.data && coverageComplete(entry.data)) summary = copy.empty
    return {
      index,
      route,
      active,
      summary,
      strategy,
      branchCost,
      group:
        strategy?.key ??
        (entry || route.fractureStrategy ? index : (groupKeys[index] ?? index)),
      lower,
      price,
      lucky: active?.lucky ?? route.lucky ?? false,
    }
  })
  const eligible = rows.filter(
    (row) =>
      (showLucky || !row.lucky) &&
      (allowFracture ||
        !row.route.steps.some((s) => s.action === 'FRACTURING')),
  )

  const priced = eligible.filter(
    (row) =>
      !Number.isFinite(priceCap) ||
      (row.price !== undefined && row.price <= priceCap),
  )
  const groups = new Map<string | number, typeof rows>()
  for (const row of priced) {
    const group = groups.get(row.group)
    if (group) group.push(row)
    else groups.set(row.group, [row])
  }
  const bestChance = (group: typeof rows) =>
    group.reduce((best, row) => Math.max(best, row.lower), 0)
  const rankedGroups = [...groups.values()].sort(
    (a, b) => bestChance(b) - bestChance(a) || a[0]!.index - b[0]!.index,
  )
  const cutoff = bestChance(rankedGroups[9] ?? [])
  // Returning from an overview should reopen the route the user explicitly chose.
  const opening = eligible.find((row) => row.index === openingRoute)
  const lower = minimum ?? Math.min(cutoff, opening?.lower ?? cutoff)
  const visibleGroups = rankedGroups
    .map((group) =>
      group.filter((row) => {
        if (row.lower >= lower) return true
        // Keep the grade selector available while retrying a previously visible method.
        return (
          !row.active &&
          row.index === preferred &&
          updated.has(preferred) &&
          (row.route.probability ?? row.route.probabilityBounds?.lower ?? 0) >=
            lower
        )
      }),
    )
    .filter((group) => group.length > 0)
  // Sub-sessions replay the original grades, so apply the filters to their original record.
  const eligibleOriginals = useMemo(() => {
    const matching = new Set<number>()
    const priced = new Set<number>()
    result.routes.forEach((route, index) => {
      const chance = route.probability ?? route.probabilityBounds?.lower ?? 0
      if (
        chance < lower ||
        (!showLucky && route.lucky) ||
        (!allowFracture &&
          route.steps.some((step) => step.action === 'FRACTURING'))
      )
        return
      matching.add(index)
      const cost = baseCosts[index]!
      if (
        !Number.isFinite(priceCap) ||
        (!cost.incomplete && cost.exalted <= priceCap)
      )
        priced.add(index)
    })
    return { matching, priced }
  }, [result.routes, baseCosts, lower, showLucky, allowFracture, priceCap])
  const branchIndex = useMemo(
    () => routeBranches(result, request),
    [result, request],
  )
  const childrenOf = useMemo(
    () => (route: number, from: number) =>
      branchIndex(
        route,
        from,
        eligibleOriginals.priced,
        eligibleOriginals.matching,
      )
        .map((group) => ({
          ...group,
          branches: group.branches.filter((branch) => {
            if (!branch.continuation) return true
            if (!showLucky && branch.continuation.route.lucky) return false
            if (!Number.isFinite(priceCap)) return true
            const cost = acquisitionRouteCost(
              branchExampleRoute(result, branch),
              market,
            )
            return !cost.incomplete && cost.exalted <= priceCap
          }),
        }))
        .filter((group) => group.branches.length),
    [branchIndex, eligibleOriginals, result, market, priceCap, showLucky],
  )
  const visible = visibleGroups.flat()
  const allowed = new Set(visible.map((row) => row.index))
  useEffect(() => {
    console.info('[API] 제작 경로 화면 필터', {
      request: request.clientRequestId,
      received: rows.length,
      afterLuckyFilter: eligible.length,
      visible: visible.length,
      showLucky,
      minimumProbability: lower,
      maximumCost: priceCap,
    })
  }, [
    request.clientRequestId,
    rows.length,
    eligible.length,
    visible.length,
    showLucky,
    lower,
    priceCap,
  ])
  const mainSelection =
    visible.find((row) => row.index === preferred)?.index ??
    (preferred !== null
      ? visible.find((row) => row.group === rows[preferred]?.group)?.index
      : undefined) ??
    visible[0]?.index ??
    -1
  let branch: SessionBranch | null = null
  if (
    branchSelection &&
    branchSelection.root === mainSelection &&
    !updated.has(mainSelection)
  ) {
    let parent = mainSelection
    let from = 0
    for (const child of [
      ...branchSelection.ancestors,
      branchSelection.branch,
    ]) {
      const present = childrenOf(parent, from)
        .find((g) => g.step === child.step)
        ?.branches.some(
          (b) =>
            b.route === child.route &&
            b.stateIndex === child.stateIndex &&
            b.terminal === child.terminal &&
            b.continuation?.policy === child.continuation?.policy,
        )
      if (!present) break
      if (child === branchSelection.branch) branch = child
      parent = child.route
      from = child.step
    }
  }
  if (branchSelection && !branch) {
    setBranchSelection(null)
    setPosition(null)
  }
  const selection = branch?.route ?? mainSelection
  const linkedIndex = branch?.terminal ? mainSelection : selection
  const linkedGrades = branch ? undefined : choices[selection]
  useEffect(() => {
    if (linkMode !== 'selected') return
    writeSelection(
      request.clientRequestId,
      keys,
      linkedIndex >= 0 ? linkedIndex : null,
      linkedGrades,
    )
  }, [linkMode, request.clientRequestId, keys, linkedIndex, linkedGrades])
  const cursor = position?.route === selection ? position.step : null
  function setCursor(step: number | null) {
    setPosition(step === null ? null : { route: selection, step })
  }
  const [rulesOpen, setRulesOpen] = useState(false)
  const notice = (
    <>
      {!coverageComplete(result) && (
        <span role="status">{messages.partial}</span>
      )}
      <div
        className="route-rules"
        onPointerEnter={() => setRulesOpen(true)}
        onPointerLeave={() => setRulesOpen(false)}
        onBlur={() => setRulesOpen(false)}
        onKeyDown={(e) => {
          if (e.key === 'Escape') setRulesOpen(false)
        }}
      >
        <button
          type="button"
          aria-expanded={rulesOpen}
          onFocus={() => setRulesOpen(true)}
          onClick={() => setRulesOpen(true)}
        >
          {copy.rules}
        </button>
        <ol hidden={!rulesOpen}>
          <li>{priceMessages[locale].assumedReveal}</li>
          <li>{copy.repeatRule}</li>
          <li>{copy.fractureRule}</li>
        </ol>
      </div>
    </>
  )
  const filters = (
    <AcquisitionRouteFilters
      lower={lower}
      cap={priceCap}
      lucky={showLucky}
      fracture={allowFracture}
      setFracture={setAllowFracture}
      setLower={setMinimum}
      setCap={setPriceCap}
      setLucky={(checked) => {
        setShowLucky(checked)
        if (!checked && opening?.lucky) setOpeningRoute(null)
        if (!checked && preferred !== null && rows[preferred]?.lucky)
          setSelection(null)
      }}
    />
  )
  const replay = branch ? undefined : updated.get(selection)
  const base = result.routes[selection]
  const replayData = replay?.data
  const changed = !!replay
  const selectedView = changed
    ? replayData && evaluatedRouteResult(result, selection, replayData)
    : result
  const viewIndex = changed ? 0 : selection
  const selected = selectedView?.routes[viewIndex]
  const film = selectedView
    ? acquisitionRouteFilm(request, selectedView, viewIndex, locale, selection)
    : null
  if (!base && result.routes.length)
    return (
      <>
        <SessionPlansLayout
          sectionRef={section}
          notice={notice}
          filters={filters}
          detail={<p role="status">{copy.noFilteredRoutes}</p>}
        >
          {null}
        </SessionPlansLayout>
      </>
    )
  if (!base)
    return (
      <p role="status">
        {coverageComplete(result) ? copy.empty : messages.unknown}
      </p>
    )
  const card = result.cards[base.cardIndex]!
  const grades = (!branch && choices[selection]) || routeGrades(base)
  const steps = selected?.steps ?? fixedSteps(base, grades)
  const pendingSteps: NotationStep[] = film
    ? []
    : steps.map((step, index) => ({
        number: index + 1,
        frameIndex: index + 1,
        currencyId:
          step.action === 'REVEAL'
            ? revealAction
            : (currencyId(step.action) ?? step.action),
        consumedOmenIds: step.omens,
        omensKnown: true,
        uses: qualityMaterialQuantity(base.steps[index]!) ?? 1,
        repeated: false,
        ...(step.action === 'REVEAL' ? { kind: 'reveal' as const } : {}),
        ...(step.action === 'QUALITY_40'
          ? { work: 'UNSPECIFIED_CATALYST_40' as const }
          : {}),
      }))
  const optionText = (option: RouteOption) =>
    acquisitionTierText(option.modifierIds, definitions, locale, option)
  const goalLabel = (number: number) => {
    const option = card.options.find((target) => target.number === number)
    return option ? optionText(option) : String(number)
  }
  const frameIndex = cursor ?? steps.length
  const selectedState = film?.frames[frameIndex]?.state
  const acquiredLabels = (selected?.steps[frameIndex - 1]?.acquired ?? []).map(
    (number) => {
      const option = card.options.find((target) => target.number === number)
      const mod = selectedState?.explicits.find((instance) =>
        option?.modifierIds.includes(instance.modifierId),
      )
      const definition = mod && definitions[mod.modifierId]
      return selectedState && mod && definition
        ? localizedModifierText(
            definition,
            displayedModifierValues(
              selectedState,
              definition,
              mod,
              'explicits',
            ),
            locale,
          )
        : option
          ? optionText(option)
          : String(number)
    },
  )
  const title = (route: AcquisitionRoute) => {
    const options = result.cards[route.cardIndex]?.options ?? []
    const labels = route.order.map((number) => {
      const goal = options.find((option) => option.number === number)
      return goal && optionText(goal)
    })
    return labels.length && labels.every(Boolean)
      ? labels.join(' → ')
      : acquisitionRouteTitle(route, locale)
  }
  const href = (index: number, original = false) =>
    acquisitionOverviewHref(
      request.clientRequestId,
      index,
      original ? undefined : choices[index],
      keys[index],
    )
  function select(index: number) {
    setBranchSelection(null)
    setLinkMode('selected')
    if (branch || selection !== index) setCursor(null)
    setSelection(index)
  }
  function changeGrade(stepIndex: number, grade: number) {
    setLinkMode('selected')
    setBranchSelection(null)
    setSelection(selection)
    const next = [...grades]
    next[stepIndex] = grade
    const override = hasGradeOverride(base, next)
    setChoices((stored) => {
      const edited = { ...stored }
      if (override) edited[selection] = next
      else delete edited[selection]
      return edited
    })
  }
  function openOverview(index: number, original = false) {
    const entry = original ? undefined : updated.get(index)
    const view = entry
      ? entry.data && evaluatedRouteResult(result, index, entry.data)
      : result
    const example =
      index === selection && !branch?.terminal && (original ? !replay : !branch)
        ? film
        : view &&
          acquisitionRouteFilm(request, view, entry ? 0 : index, locale, index)
    if (example && uniqueKeys.has(keys[index]!))
      cache.setQueryData(['plan-film', href(index, original)], example)
    writeSelection(
      request.clientRequestId,
      keys,
      index,
      original ? undefined : choices[index],
    )
    if (!original) select(index)
  }
  const selectedRow = rows[selection]!
  const { strategy } = selectedRow
  const summary = branch
    ? routeSummary(base, baseCosts[selection]!)
    : selectedRow.summary
  const meta = selected?.fractureStrategy
  const fractureIndex =
    selected?.steps.findIndex((step) => step.action === 'FRACTURING') ?? -1
  const fractureStep = selected?.steps[fractureIndex]
  const beforeFracture = film?.frames[fractureIndex]?.state
  function fractureLabel(route: AcquisitionRoute) {
    const meta = route.fractureStrategy
    if (!meta) return ''
    const step = route.steps[meta.stepIndex]
    const id = step?.fracturedModifierId
    if (!id) return ''
    const state = result.states[route.stateIndices[meta.stepIndex]!]
    const instance = state?.explicits.find(
      (mod) => mod.modifierId === id && mod.fractured,
    )
    const definition = definitions[id]
    return definition && state && instance
      ? localizedModifierText(
          definition,
          displayedModifierValues(state, definition, instance, 'explicits'),
          locale,
        )
      : gameName(id, definition?.name ?? id, locale)
  }
  const eligibleOutcomes = Array.from(
    strategy?.outcomes.values() ?? [],
    (leaves) => leaves.filter((i) => allowed.has(i)),
  ).filter((leaves) => leaves.length > 0)
  const selectedLeaves = fractureStep?.fracturedModifierId
    ? eligibleOutcomes.find((leaves) => leaves.includes(selection))
    : undefined

  function observedRemovalLabels(index: number) {
    const route = result.routes[index]!
    const splits = strategies.get(index)?.removalSteps.get(route) ?? []
    return splits
      .map((i) => {
        const step = route.steps[i]!
        const labels = step.lost.map(fractureCopy.removedTarget)
        if (step.consumedDesecratedSlot) labels.push(fractureCopy.consumedSlot)
        if (labels.length === 0) labels.push(fractureCopy.removedNonTarget)
        return [
          `${sessionNotationMessages[locale].step} ${i + 1}`,
          stepLabel(step),
          ...labels,
        ].join(' · ')
      })
      .join(' → ')
  }
  function exampleExaltModifier(b: SessionBranch) {
    if (!b.exaltRecovery) return
    const parent = result.routes[b.route]!
    const before =
      b.step === 1
        ? request.start.item
        : result.states[parent.stateIndices[b.step - 2]!]
    const after = result.states[b.stateIndex]
    const mod = after?.explicits.find(
      (m) => !before?.explicits.some((old) => old.modifierId === m.modifierId),
    )
    if (!mod || !after) return
    const definition = definitions[mod.modifierId]
    if (definition)
      return localizedModifierText(
        definition,
        displayedModifierValues(after, definition, mod, 'explicits'),
        locale,
      )
    const name = gameName(mod.modifierId, mod.modifierId, locale)
    const values = Object.values(mod.values).map((value) =>
      value.toLocaleString(locale),
    )
    return [name, ...values].join(' · ')
  }
  function branchLabel(b: SessionBranch) {
    const event = b.event
    const labels: string[] = []
    const state = result.states[b.stateIndex]
    if (event.fracturedModifierId) {
      const id = event.fracturedModifierId
      const mod = state?.explicits.find((m) => m.modifierId === id)
      const definition = definitions[id]
      labels.push(
        mod && definition && state
          ? localizedModifierText(
              definition,
              displayedModifierValues(state, definition, mod, 'explicits'),
              locale,
            )
          : gameName(id, definition?.name ?? id, locale),
      )
    }
    const targets = result.cards[result.routes[b.route]!.cardIndex]!.options
    const name = (n: number) => {
      const target = targets.find((option) => option.number === n)
      return target ? optionText(target) : String(n)
    }
    if (b.consumedSlot) {
      labels.push(fractureCopy.consumedSlot)
      if (b.remainingSlots.length) {
        const remaining = b.remainingSlots.map(([side, level, pool]) => {
          const constraints: string[] = []
          if (level != null)
            constraints.push(`${modifierPoolMessages[locale].level} ≥ ${level}`)
          if (pool != null) {
            const source = revealPoolMaterial(pool)
            constraints.push(source ? materialLabel(source) : pool)
          }
          const affix = side === 'PREFIX' ? 'P' : 'S'
          return constraints.length
            ? `${affix} (${constraints.join(', ')})`
            : affix
        })
        labels.push(
          `${branchMessages[locale].remainingSlots} ${remaining.join(', ')}`,
        )
      }
    }
    if (b.removedQualityCap)
      labels.push(branchMessages[locale].removedQualityCap)
    if (event.lost.length)
      labels.push(changes.removed + ' ' + event.lost.map(name).join(', '))
    if (event.acquired.length && b.exaltRecovery) {
      for (const n of event.acquired) {
        const target = targets.find((option) => option.number === n)
        const mod = state?.explicits.find((m) =>
          target?.modifierIds.includes(m.modifierId),
        )
        const definition = mod && definitions[mod.modifierId]
        const option =
          state && definition && mod
            ? localizedModifierText(
                definition,
                displayedModifierValues(state, definition, mod, 'explicits'),
                locale,
              )
            : name(n)
        labels.push(
          branchMessages[locale].acquiredOption.replace('{option}', option),
        )
      }
    } else if (event.acquired.length) {
      labels.push(changes.added + ' ' + event.acquired.map(name).join(', '))
    }
    if (!labels.length) {
      const parent = result.routes[b.route]!
      const old =
        b.step === 1
          ? request.start.item
          : result.states[parent.stateIndices[b.step - 2]!]!
      if (state?.desecrated?.length && !old.desecrated?.length) {
        labels.push(
          abyssWorkbenchMessages[locale].hidden +
            ' (' +
            (state.desecrated[0]!.side === 'PREFIX' ? 'P' : 'S') +
            ')',
        )
      } else if (
        old.explicits.some(
          (m) =>
            !state?.explicits.some((next) => next.modifierId === m.modifierId),
        )
      )
        labels.push(fractureCopy.removedNonTarget)
      else labels.push(branchMessages[locale].missed)
    }
    if (b.continuation?.policy === 'KEEP')
      labels.push(branchMessages[locale].keepOption)
    if (b.continuation?.policy === 'CONSUME')
      labels.push(branchMessages[locale].useAsDummy)
    return [stepLabel(event), ...labels].join(' · ')
  }
  function selectBranch(
    root: number,
    b: SessionBranch,
    ancestors: SessionBranch[],
  ) {
    setLinkMode('selected')
    setSelection(root)
    setBranchSelection({ root, branch: b, ancestors })
    setPosition({ route: b.route, step: b.step })
    if (window.innerWidth <= 760)
      section.current
        ?.querySelector('.wb-history-preview')
        ?.scrollIntoView?.({ block: 'nearest' })
  }
  const rolledModifier = branch && exampleExaltModifier(branch)
  const branchBlocked =
    branch &&
    (branch.blocked ||
      (!branch.event.action.endsWith('EXALTED') && coverageComplete(result)))
  const terminalFilm = branch?.terminal
    ? acquisitionRouteFilm(
        request,
        { ...result, routes: [branchExampleRoute(result, branch)] },
        0,
        locale,
        selection,
      )
    : null
  const status = replay?.isError ? (
    <p role="alert">
      {messages.error}{' '}
      <button
        type="button"
        onClick={
          isRulesetMismatch(replay.error) && onRulesChanged
            ? onRulesChanged
            : () => void replay.refetch()
        }
      >
        {isRulesetMismatch(replay.error) && onRulesChanged
          ? supportLayoutMessages[locale].reload
          : craftStartMessages[locale].retry}
      </button>
    </p>
  ) : (
    <p role="status">{selected ? messages.unknown : summary}</p>
  )
  return (
    <>
      <SessionPlansLayout
        sectionRef={section}
        notice={notice}
        filters={filters}
        detail={
          needsSelection ? (
            <p role="status">{messages.unavailable}</p>
          ) : branch?.terminal ? (
            <section
              className="wb-history-preview session-plan-steps"
              aria-label={sessionLibraryMessages[locale].finalState}
            >
              <h3>{branchLabel(branch)}</h3>
              {rolledModifier && (
                <p>
                  {branchMessages[locale].exampleRoll} · {rolledModifier}
                </p>
              )}
              {branch.outcomeProbability != null && (
                <p>
                  {branch.event.acquired.length
                    ? branchMessages[locale].branchChance
                    : branchMessages[locale].outcomeChance}{' '}
                  ·{' '}
                  {supportProbabilityText(
                    { probability: branch.outcomeProbability },
                    locale,
                  )}
                </p>
              )}
              {branch.continuation && (
                <p>
                  {branchMessages[locale].continuationChance} ·{' '}
                  {supportProbabilityText(branch.continuation.route, locale)}
                </p>
              )}
              {terminalFilm ? (
                <SessionDetail
                  materialTooltips={false}
                  film={terminalFilm}
                  cursor={
                    branch.continuation ? (cursor ?? branch.step) : branch.step
                  }
                  {...(branch.continuation ? { onNavigate: setCursor } : {})}
                  resources={historyResources}
                  showOverview={false}
                  terminalLabel={
                    branch.continuation ? undefined : branchBlocked ? (
                      <span
                        className="route-failure"
                        role="img"
                        aria-label={branchMessages[locale].unreachable}
                      >
                        ×
                      </span>
                    ) : (
                      messages.unknown
                    )
                  }
                  itemClassName="wb-history-preview__item"
                />
              ) : (
                <p role="status">{messages.unavailable}</p>
              )}
            </section>
          ) : (
            <section
              className="wb-history-preview session-plan-steps"
              aria-label={sessionLibraryMessages[locale].finalState}
              onClickCapture={(event) => {
                if (
                  event.target instanceof Element &&
                  event.target.closest('a.session-overview-entry')
                )
                  openOverview(selection, !!branch)
              }}
            >
              <div className="wb-history-preview__heading">
                <div className="wb-history-title">
                  <h3>{selected ? summary : title(base)}</h3>
                </div>
              </div>
              {strategy && selectedLeaves && (
                <label className="acquisition-route-variants">
                  {fractureCopy.outcome}
                  <select
                    value={selectedLeaves[0]}
                    onChange={(e) => select(Number(e.target.value))}
                  >
                    {eligibleOutcomes.map(([first]) => (
                      <option key={first} value={first}>
                        {fractureLabel(result.routes[first!]!)}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              {selectedLeaves && selectedLeaves.length > 1 && (
                <label className="acquisition-route-variants">
                  {fractureCopy.removal}
                  <select
                    value={selection}
                    onChange={(event) => select(Number(event.target.value))}
                  >
                    {selectedLeaves.map((index) => (
                      <option key={index} value={index}>
                        {observedRemovalLabels(index)}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              {meta && strategy && (
                <p>
                  {fractureCopy.baseline} ·{' '}
                  {supportProbabilityText(meta.baselineChance, locale)}
                </p>
              )}
              {fractureStep?.chance && (
                <p>
                  {fractureCopy.roll} ·{' '}
                  {beforeFracture &&
                    fractureStep.chance.probability ===
                      1 / beforeFracture.explicits.length && (
                      <>1/{beforeFracture.explicits.length} · </>
                    )}
                  {supportProbabilityText(fractureStep.chance, locale)}
                </p>
              )}
              {meta && (
                <p>
                  {fractureCopy.completion} ·{' '}
                  {supportProbabilityText(meta.conditionalChance, locale)}
                </p>
              )}
              {strategy && selected && (
                <p>
                  {fractureCopy.total} ·{' '}
                  {planTitle(
                    strategy.cost,
                    locale,
                    supportProbabilityText(strategy.chance, locale),
                  )}
                </p>
              )}
              {film && <h4>{copy.example}</h4>}
              <SessionDetail
                materialTooltips={false}
                film={film}
                cursor={cursor ?? steps.length}
                onNavigate={setCursor}
                actions={
                  film && (
                    <AcquisitionRouteActions
                      key={href(selection) + '/' + (cursor ?? steps.length)}
                      film={film}
                      cursor={cursor ?? steps.length}
                    />
                  )
                }
                {...(!film ? { item: status, pendingSteps } : {})}
                stepControls={(frameIndex) => {
                  const action = steps[frameIndex - 1]!.action
                  const available = gradeActions(base.steps[frameIndex - 1]!)
                  return (
                    available && (
                      <RouteGradePicker
                        choices={available}
                        current={action}
                        step={frameIndex}
                        onSelect={(grade) => changeGrade(frameIndex - 1, grade)}
                      />
                    )
                  )
                }}
                resources={historyResources}
                showOverview={uniqueKeys.has(keys[selection]!)}
                overviewHref={href(selection, !!branch)}
                itemClassName="wb-history-preview__item"
              />
              {acquiredLabels.length > 0 && (
                <p>
                  {changes.added} {acquiredLabels.join(' · ')}
                </p>
              )}
              {selected && !film?.projectedRouteChance && (
                <p>
                  {copy.chance} · {chance(selected)}
                </p>
              )}
              {card.options.length + steps.length > 0 && (
                <details>
                  <summary>{copy.order}</summary>
                  <div role="region" aria-label={copy.order}>
                    {steps.length > 0 && (
                      <ol>
                        {steps.map((step, index) => (
                          <li key={index}>
                            <strong>{stepLabel(step)}</strong>
                            {'consumedDesecratedSlot' in step &&
                              step.consumedDesecratedSlot && (
                                <>
                                  {' '}
                                  · {changes.removed}{' '}
                                  {abyssWorkbenchMessages[locale].hidden}
                                </>
                              )}
                            {step.lost.length > 0 && (
                              <>
                                {' '}
                                · {changes.removed}{' '}
                                {step.lost.map(goalLabel).join(', ')}
                              </>
                            )}
                            {step.acquired.length > 0 && (
                              <>
                                {' '}
                                · {changes.added}{' '}
                                {step.acquired.map(goalLabel).join(', ')}
                              </>
                            )}
                          </li>
                        ))}
                      </ol>
                    )}
                  </div>
                </details>
              )}
              {selected && (
                <>
                  <h4>{copy.chance}</h4>
                  <ol>
                    {selected.steps.map((step, i) => {
                      const previous =
                        i === 0
                          ? 1
                          : selected.steps[i - 1]?.reachChance?.probability
                      const reached = step.reachChance
                      return (
                        <li key={i}>
                          {previous != null
                            ? supportProbabilityText(
                                { probability: previous },
                                locale,
                              )
                            : '—'}{' '}
                          ×{' '}
                          {previous != null &&
                          previous > 0 &&
                          reached?.probability != null
                            ? supportProbabilityText(
                                {
                                  probability: Math.min(
                                    1,
                                    reached.probability / previous,
                                  ),
                                },
                                locale,
                              )
                            : '—'}{' '}
                          ={' '}
                          {reached
                            ? supportProbabilityText(reached, locale)
                            : '—'}
                        </li>
                      )
                    })}
                  </ol>
                  <h4>{copy.costs}</h4>
                  <ol>
                    {selected.steps.map((step, i) => {
                      const amount = acquisitionRouteCost(
                        { ...selected, steps: [step] },
                        market,
                      )
                      return (
                        <li key={i}>
                          {amount.incomplete
                            ? '—'
                            : amount.exalted.toLocaleString(locale) + ' ex'}
                        </li>
                      )
                    })}
                  </ol>
                </>
              )}
            </section>
          )
        }
      >
        {visibleGroups.map((group, rank) => {
          const { index, route, active, summary, strategy } =
            group.find((row) => row.index === mainSelection) ?? group[0]!
          // Show just the material positions that distinguish variants with the same goal order.
          const differingSteps = strategy
            ? []
            : route.steps.map((_, i) =>
                group.some(
                  (row) =>
                    stepLabel(row.route.steps[i]!) !==
                    stepLabel(route.steps[i]!),
                ),
              )

          const options = [
            title(route),
            ...(!strategy && route.fractureStrategy
              ? [fractureLabel(route), observedRemovalLabels(index)].filter(
                  Boolean,
                )
              : []),
            ...route.steps.filter((s) => s.socketIndex != null).map(stepLabel),
          ].join(' · ')
          return (
            <div role="listitem" key={group[0]!.index}>
              <SessionBranches
                key={index}
                route={index}
                childrenOf={updated.has(index) ? () => [] : childrenOf}
                renderCard={(toggle) => (
                  <SessionListCard
                    title={summary}
                    baseId={request.start.item.baseItemId}
                    baseName={baseName}
                    selected={
                      !needsSelection && !branch && index === mainSelection
                    }
                    selectLabel={`${rank + 1}. ${options} · ${summary}`}
                    metadata={
                      <small>
                        {baseName} · {options}
                      </small>
                    }
                    onSelect={() => {
                      select(index)
                      if (window.innerWidth <= 760)
                        section.current
                          ?.querySelector('.wb-history-preview')
                          ?.scrollIntoView?.({ block: 'nearest' })
                    }}
                    actions={
                      <>
                        {toggle}
                        {active && uniqueKeys.has(keys[index]!) && (
                          <SessionPlanOverviewLink
                            href={href(index)}
                            onClick={() => openOverview(index)}
                          />
                        )}
                      </>
                    }
                  />
                )}
                renderBranch={(b, toggle, ancestors) => {
                  const label = branchLabel(b)
                  const rolled = b.event.acquired.length
                    ? undefined
                    : exampleExaltModifier(b)
                  return (
                    <SessionListCard
                      title={
                        b.terminal
                          ? label
                          : routeSummary(
                              result.routes[b.route]!,
                              baseCosts[b.route]!,
                            )
                      }
                      baseId={request.start.item.baseItemId}
                      baseName={baseName}
                      selected={
                        mainSelection === index &&
                        branch?.stateIndex === b.stateIndex &&
                        branch?.route === b.route &&
                        branch?.continuation?.policy === b.continuation?.policy
                      }
                      selectLabel={rolled ? `${label} · ${rolled}` : label}
                      metadata={
                        (rolled || !b.terminal) && (
                          <small>{rolled ?? label}</small>
                        )
                      }
                      onSelect={() => selectBranch(index, b, ancestors)}
                      actions={
                        <>
                          {toggle}
                          {!b.terminal && uniqueKeys.has(keys[b.route]!) && (
                            <SessionPlanOverviewLink
                              href={href(b.route, true)}
                              onClick={() => openOverview(b.route, true)}
                            />
                          )}
                        </>
                      }
                    />
                  )
                }}
              />
              {!strategy && group.length > 1 && (
                <label className="acquisition-route-variants">
                  {copy.variants.replace('{n}', String(group.length))}
                  <select
                    value={index}
                    onChange={(e) => select(Number(e.target.value))}
                  >
                    {group.map((row) => (
                      <option key={row.index} value={row.index}>
                        {[
                          row.route.order.join(' → '),
                          row.route.steps
                            .filter((_, i) => differingSteps[i])
                            .map(stepLabel)
                            .join(' → '),
                        ]
                          .filter(Boolean)
                          .join(' · ')}
                      </option>
                    ))}
                  </select>
                </label>
              )}
            </div>
          )
        })}
      </SessionPlansLayout>
    </>
  )
}
