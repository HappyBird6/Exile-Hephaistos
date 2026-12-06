import { priceMessages } from '../currency-prices/messages'
import { supportLayoutMessages } from '../supportLayoutMessages'
import { resolveRoute, useRouteKeys } from './routeIdentity'
import { useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, useState } from 'react'
import { gameName, getLocale, useI18n } from '../../../shared/i18n/i18n'
import { manualRevealDefinitions, materialNames } from '../catalogData'
import type { Initial } from '../craftingApi'
import { CoinAmount } from '../currency-prices/CurrencyPrices'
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
import { sameItemState } from '../crafting-state/itemIdentity'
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
  openedSocketRune,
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
  branchCompletionChance,
  branchExampleRoute,
  branchOverviewKey,
  observedBranchChance,
  routeBranches,
  type SessionBranch,
} from './routeBranches'
import { fractureMessages } from './fractureMessages'
import { RouteVersions } from './RouteVersions'
import { acquisitionGroupKeys } from './acquisitionRouteGroups'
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
  const rune = openedSocketRune(step.action)
  const materials = [
    ...(rune ? ['ARTIFICER', rune] : [step.action]),
    ...step.omens,
  ]
    .map(materialLabel)
    .join(' + ')
  const quantity = qualityMaterialQuantity(step)
  if (quantity !== undefined) return `${materials} ×${quantity}`
  return step.socketIndex == null
    ? materials
    : `${materials} (${socketText().socket} ${step.socketIndex + 1})`
}

export function AcquisitionRouteResults({
  request,
  active = true,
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
        (query.data.diagnostics?.branchExamples?.budgetLimited ||
          query.data.branchPoints?.some((point) => point.partial)) && (
          <p role="status">{branchMessages[locale].examplesOmitted}</p>
        )}
      <RouteList
        active={active}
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
  url.searchParams.delete('grades')
  if (url.href !== location.href) history.replaceState(history.state, '', url)
}

function RouteList({
  active,
  onRulesChanged,
  keys,
  result,
  definitions: startingDefinitions,
  request,
  baseName,
}: {
  onRulesChanged?: (() => void) | undefined
  active?: boolean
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
  const [choices, setChoices] = useState<Record<number, number[]>>({})
  if (!active && Object.keys(choices).length) setChoices({})
  const [position, setPosition] = useState<{
    route: number
    step: number
  } | null>(null)
  const [allowFracture, setAllowFracture] = useState(true)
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
  const fractureCopy = fractureMessages[locale]
  const groupKeys = useMemo(
    () => acquisitionGroupKeys(result, request.start.item, definitions),
    [result, request.start.item, definitions],
  )
  const chance = (route: AcquisitionRoute) =>
    supportProbabilityText(route, locale)
  const rate = market?.exaltedPerDivine
  const belowOne = {
    en: 'Less than 1%',
    ko: '1% 미만',
    'zh-CN': '低于 1%',
    'zh-TW': '低於 1%',
    ja: '1% 未満',
    es: 'Menos del 1%',
    ru: 'Менее 1%',
    th: 'ต่ำกว่า 1%',
  }
  function titleChance(route: AcquisitionRoute) {
    const upper = route.probabilityBounds?.upper ?? route.probability
    return upper !== null && upper < 0.01 ? belowOne[locale] : chance(route)
  }
  function displayCost(cost: (typeof baseCosts)[number], title: boolean) {
    if (cost.retryMaterials?.length) return priceMessages[locale].unknownUses
    if ((cost.incomplete && !cost.exalted) || (title && !rate)) return '—'
    const divine = !!rate && (title || cost.exalted >= rate)
    return (
      <CoinAmount
        kind={divine ? 'Divine_Orb' : 'Exalted_Orb'}
        value={divine ? cost.exalted / rate : cost.exalted}
        digits={divine ? 2 : 0}
        prefix={cost.incomplete ? '≥ ' : ''}
      />
    )
  }
  function routeSummary(
    route: AcquisitionRoute,
    cost: (typeof baseCosts)[number],
    showChance = true,
  ) {
    const costView = displayCost(cost, true)
    const suffix =
      (showChance ? ' · ' + titleChance(route) : '') +
      (route.steps.some((s) => s.action === 'FRACTURING')
        ? ' · ' + copy.fracture
        : '')
    const accessibleCost =
      typeof costView === 'string'
        ? costView
        : (cost.incomplete ? '≥ ' : '') +
          (cost.exalted / rate!).toLocaleString(locale, {
            minimumFractionDigits: 2,
            maximumFractionDigits: 2,
          }) +
          ' ' +
          gameName('Divine_Orb', 'Divine Orb', locale)
    return {
      content: (
        <>
          {costView}
          {suffix}
        </>
      ),
      label: accessibleCost + suffix,
    }
  }
  const rows = result.routes.map((route, index) => {
    const strategy = strategies.get(index)
    return {
      index,
      route,
      summary: routeSummary(route, baseCosts[index]!),
      strategy,
      group:
        strategy?.key ??
        (route.fractureStrategy ? index : (groupKeys[index] ?? index)),
      lower: route.probability ?? route.probabilityBounds?.lower ?? 0,
    }
  })
  const eligible = rows.filter(
    (row) =>
      (!row.route.lucky || row.route.steps.at(-1)?.lucky) &&
      (allowFracture ||
        !row.route.steps.some((s) => s.action === 'FRACTURING')),
  )

  const groups = new Map<string | number, typeof rows>()
  for (const row of eligible) {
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
  const opening = eligible.find((row) => row.index === preferred)
  const lower = Math.min(cutoff, opening?.lower ?? cutoff)
  const visibleGroups = rankedGroups
    .map((group) => group.filter((row) => row.lower >= lower))
    .filter((group) => group.length > 0)
  const eligibleOriginals = new Set(
    visibleGroups.flat().map((row) => row.index),
  )
  const branchIndex = useMemo(
    () => routeBranches(result, request),
    [result, request],
  )
  const childrenOf = (route: number, from: number) =>
    branchIndex(route, from, eligibleOriginals, eligibleOriginals)
      .map((group) => ({
        ...group,
        branches: group.branches.filter(
          (branch) =>
            (!branch.terminal ||
              !!branch.continuation ||
              !!branch.goalMatched) &&
            !(
              branch.continuation &&
              (branch.event.lucky || branch.continuation.route.lucky)
            ) &&
            (allowFracture ||
              !branch.continuation?.route.steps.some(
                (step) => step.action === 'FRACTURING',
              )),
        ),
      }))
      .filter((group) => group.branches.length)
  const visible = visibleGroups.flat()
  const allowed = eligibleOriginals
  const mainSelection =
    visible.find((row) => row.index === preferred)?.index ??
    (preferred !== null
      ? visible.find((row) => row.group === rows[preferred]?.group)?.index
      : undefined) ??
    visible[0]?.index ??
    -1
  let branch: SessionBranch | null = null
  if (branchSelection && branchSelection.root === mainSelection) {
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
  if (changedIndices.some((index) => index !== selection)) setChoices({})
  const linkedIndex = branch?.terminal ? mainSelection : selection
  useEffect(() => {
    if (linkMode !== 'selected' || !active) return
    writeSelection(
      request.clientRequestId,
      keys,
      linkedIndex >= 0 ? linkedIndex : null,
    )
  }, [active, linkMode, request.clientRequestId, keys, linkedIndex])
  const cursor = position?.route === selection ? position.step : null
  function setCursor(step: number | null) {
    setPosition(step === null ? null : { route: selection, step })
  }
  const notice = !coverageComplete(result) && (
    <span role="status">{messages.partial}</span>
  )
  const filters = (
    <AcquisitionRouteFilters
      fracture={allowFracture}
      setFracture={setAllowFracture}
    />
  )
  const replay = branch?.terminal ? undefined : updated.get(selection)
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
  const grades = choices[selection] ?? routeGrades(base)
  const steps = selected?.steps ?? fixedSteps(base, grades)
  const pendingSteps: NotationStep[] = film
    ? []
    : steps.map((step, index) => ({
        number: index + 1,
        frameIndex: index + 1,
        currencyId:
          step.action === 'REVEAL'
            ? revealAction
            : (openedSocketRune(step.action) ??
              currencyId(step.action) ??
              step.action),
        socketOpening: !!openedSocketRune(step.action),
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
  function select(index: number | null) {
    if (branch || selection !== index) setChoices({})
    setBranchSelection(null)
    setLinkMode('selected')
    if (branch || selection !== index) setCursor(null)
    setSelection(index)
  }
  function changeGrade(stepIndex: number, grade: number) {
    setLinkMode('selected')
    const next = [...grades]
    next[stepIndex] = grade
    const override = hasGradeOverride(base, next)
    setChoices(override ? { [selection]: next } : {})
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
    writeSelection(request.clientRequestId, keys, index)
    if (!original) select(index)
    setChoices({})
  }
  const selectedRow = rows[selection]!
  const strategy = changed ? undefined : selectedRow.strategy
  const summary = selected
    ? routeSummary(selected, acquisitionRouteCost(selected, market)).content
    : replay?.isPending
      ? messages.calculating
      : replay?.isError
        ? messages.error
        : replay?.data && coverageComplete(replay.data)
          ? copy.empty
          : messages.unknown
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
    const added = after?.explicits.filter(
      (m) => !before?.explicits.some((old) => old.modifierId === m.modifierId),
    )
    if (!after || !added?.length) return
    return added
      .map((mod) => {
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
      })
      .join(' / ')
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
    if (event.acquired.length && (b.exaltRecovery || event.lucky)) {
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
    setChoices({})
    setSelection(root)
    setBranchSelection({ root, branch: b, ancestors })
    setPosition({ route: b.route, step: b.step })
    if (window.innerWidth <= 760)
      section.current
        ?.querySelector('.wb-history-preview')
        ?.scrollIntoView?.({ block: 'nearest' })
  }
  const previewStep = (cursor ?? steps.length) - 1
  const previewAction = steps[previewStep]?.action
  const findExample = (view: AcquisitionResult | undefined, index: number) =>
    view?.nonTargetExamples?.find(
      (example) =>
        example.routeIndex === index &&
        example.stepIndex === previewStep &&
        example.action === previewAction,
    )
  const previousStep = previewStep - 1
  const originalBefore = result.states[base.stateIndices[previousStep]!]
  const replayBefore =
    selected && replayData?.states[selected.stateIndices[previousStep]!]
  // The initial item is shared. For later steps, the witnessed board must match.
  const canReuseOriginal =
    !changed ||
    previewStep === 0 ||
    (!!originalBefore &&
      !!replayBefore &&
      sameItemState(originalBefore, replayBefore))
  const preview =
    findExample(replayData, 0) ??
    (canReuseOriginal ? findExample(result, selection) : undefined)
  const nonTargetLabel = {
    en: 'Non-goal roll example',
    ko: '비목표 옵션 예시',
    'zh-CN': '非目标词缀示例',
    'zh-TW': '非目標詞綴範例',
    ja: '目標外のモッド例',
    es: 'Ejemplo de modificador fuera del objetivo',
    ru: 'Пример нецелевого свойства',
    th: 'ตัวอย่างม็อดนอกเป้าหมาย',
  }[locale]
  const observationExamples =
    !changed && previewStep >= 0
      ? (
          branchIndex(selection, previewStep, allowed, allowed).find(
            (group) => group.step === previewStep + 1,
          )?.branches ?? []
        ).filter(
          (example) =>
            example.terminal && !example.continuation && !example.goalMatched,
        )
      : []
  const rolledModifier = branch && exampleExaltModifier(branch)
  const branchChance = branch && observedBranchChance(branch)
  const branchBlocked =
    branch &&
    !branch.goalMatched &&
    (branch.blocked ||
      (!branch.event.action.endsWith('EXALTED') && coverageComplete(result)))
  const terminalRoute = branch?.terminal
    ? branchExampleRoute(result, branch)
    : null
  const terminalFilm = terminalRoute
    ? acquisitionRouteFilm(
        request,
        { ...result, routes: [terminalRoute] },
        0,
        locale,
        selection,
      )
    : null
  const branchOverviewHref =
    (branch?.continuation || branch?.goalMatched) && terminalFilm
      ? href(selection, true) +
        '&branch=' +
        encodeURIComponent(branchOverviewKey(branch)!)
      : undefined
  function costBreakdown(route: AcquisitionRoute) {
    return (
      <>
        <h4>{copy.costs}</h4>
        <ol>
          {route.steps.map((step, i) => {
            const amount = acquisitionRouteCost(
              { ...route, steps: [step] },
              market,
            )
            return <li key={i}>{displayCost(amount, false)}</li>
          })}
        </ol>
      </>
    )
  }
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
              onClickCapture={(event) => {
                if (
                  terminalFilm &&
                  branchOverviewHref &&
                  event.target instanceof Element &&
                  event.target.closest('a.session-overview-entry')
                )
                  cache.setQueryData(
                    ['plan-film', branchOverviewHref],
                    terminalFilm,
                  )
              }}
            >
              <h3>{branchLabel(branch)}</h3>
              {rolledModifier && (
                <p>
                  {branchMessages[locale].exampleRoll} · {rolledModifier}
                </p>
              )}
              {branchChance && (
                <p>
                  {branchMessages[locale].branchChance} ·{' '}
                  {supportProbabilityText(branchChance, locale)}
                </p>
              )}
              {branch.continuation && (
                <p>
                  {branchMessages[locale].continuationChance} ·{' '}
                  {supportProbabilityText(branch.continuation.route, locale)}
                </p>
              )}
              {terminalRoute &&
                (terminalRoute.probability != null ||
                  terminalRoute.probabilityBounds) && (
                  <p>
                    {copy.chance} · {chance(terminalRoute)}
                  </p>
                )}
              {terminalFilm ? (
                <SessionDetail
                  materialTooltips={false}
                  film={terminalFilm}
                  itemFooter={<></>}
                  cursor={
                    branch.continuation ? (cursor ?? branch.step) : branch.step
                  }
                  {...(branch.continuation ? { onNavigate: setCursor } : {})}
                  resources={historyResources}
                  showOverview={!!branchOverviewHref}
                  {...(branchOverviewHref
                    ? {
                        overviewHref: branchOverviewHref,
                        actions: (
                          <AcquisitionRouteActions
                            key={branchOverviewHref}
                            film={terminalFilm}
                            cursor={cursor ?? branch.step}
                          />
                        ),
                      }
                    : {})}
                  terminalLabel={
                    branch.continuation ||
                    branch.goalMatched ? undefined : branchBlocked ? (
                      <span
                        className="route-failure"
                        role="img"
                        aria-label={branchMessages[locale].unreachable}
                      >
                        ×
                      </span>
                    ) : branch.continuationUncalculated ? (
                      branchMessages[locale].continuationUncalculated
                    ) : (
                      messages.unknown
                    )
                  }
                  itemClassName="wb-history-preview__item"
                />
              ) : (
                <p role="status">{messages.unavailable}</p>
              )}
              {branchOverviewHref && terminalRoute && (
                <>
                  <p>
                    {displayCost(
                      acquisitionRouteCost(terminalRoute, market),
                      false,
                    )}
                  </p>
                  {costBreakdown(terminalRoute)}
                </>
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
              {preview && (
                <p>
                  {nonTargetLabel} ·{' '}
                  {preview.modifiers
                    .map((modifier) => {
                      const definition = definitions[modifier.modifierId]
                      return definition
                        ? localizedModifierText(
                            definition,
                            displayedModifierValues(
                              preview.state,
                              definition,
                              modifier,
                              'explicits',
                            ),
                            locale,
                          )
                        : gameName(
                            modifier.modifierId,
                            modifier.modifierId,
                            locale,
                          )
                    })
                    .join(', ')}
                </p>
              )}
              {observationExamples.length > 0 && (
                <details>
                  <summary>{branchMessages[locale].exampleRoll}</summary>
                  <ul>
                    {observationExamples.map((example) => {
                      const observed = observedBranchChance(example)
                      return (
                        <li key={example.stateIndex}>
                          {branchLabel(example)}
                          {observed && (
                            <>
                              {' '}
                              · {branchMessages[locale].branchChance} ·{' '}
                              {supportProbabilityText(observed, locale)}
                            </>
                          )}
                          {' · '}
                          {branchMessages[locale].continuationUncalculated}
                        </li>
                      )
                    })}
                  </ul>
                </details>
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
                itemFooter={
                  selected && (
                    <>
                      <p>
                        {copy.chance} · {chance(selected)}
                      </p>
                      {film?.projectedRouteChance?.assumesEligibleReveal && (
                        <p>{priceMessages[locale].assumedReveal}</p>
                      )}
                    </>
                  )
                }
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
                overviewHref={href(selection)}
                itemClassName="wb-history-preview__item"
              />
              {selected && (
                <>
                  {(() => {
                    const rows = selected.steps.flatMap((step, i) => {
                      const reached = step.reachChance
                      if (step.chance?.probability === 1) return []
                      return [
                        <li key={i} value={i + 1}>
                          ×{' '}
                          {step.chance
                            ? supportProbabilityText(step.chance, locale)
                            : '—'}
                          {' = '}
                          {reached
                            ? supportProbabilityText(reached, locale)
                            : '—'}
                        </li>,
                      ]
                    })
                    return (
                      rows.length > 0 && (
                        <>
                          <h4>{copy.chance}</h4>
                          <ol>{rows}</ol>
                        </>
                      )
                    )
                  })()}
                  {costBreakdown(selected)}
                </>
              )}
            </section>
          )
        }
      >
        {visibleGroups.map((group, rank) => {
          const { index, route, summary, strategy } =
            group.find((row) => row.index === mainSelection) ?? group[0]!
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
                route={index}
                childrenOf={childrenOf}
                renderCard={(toggle) => (
                  <SessionListCard
                    title={summary.label}
                    titleContent={summary.content}
                    baseId={request.start.item.baseItemId}
                    baseName={baseName}
                    selected={
                      !needsSelection && !branch && index === mainSelection
                    }
                    selectLabel={`${rank + 1}. ${options} · ${summary.label}`}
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
                        {uniqueKeys.has(keys[index]!) && (
                          <SessionPlanOverviewLink
                            href={href(index, true)}
                            onClick={() => openOverview(index, true)}
                          />
                        )}
                        {!strategy && group.length > 1 && (
                          <RouteVersions
                            label={copy.variants}
                            indices={group.map((row) => row.index)}
                            selected={index}
                            onSelect={select}
                          />
                        )}
                      </>
                    }
                  />
                )}
                renderBranch={(b, toggle, ancestors) => {
                  const label = branchLabel(b)
                  const example = b.terminal
                    ? branchExampleRoute(result, b)
                    : undefined
                  const branchSummary = example
                    ? routeSummary(
                        {
                          ...example,
                          ...branchCompletionChance(b, true),
                        },
                        acquisitionRouteCost(example, market),
                        b.step === 1,
                      )
                    : rows[b.route]!.summary
                  const rolled = b.event.acquired.length
                    ? undefined
                    : exampleExaltModifier(b)
                  const groupedChance =
                    b.groupedOutcomeProbability == null
                      ? undefined
                      : `${branchMessages[locale].branchChance} · ${supportProbabilityText(
                          { probability: b.groupedOutcomeProbability },
                          locale,
                        )}`
                  const observed = observedBranchChance(b)
                  const conditional =
                    b.step > 1 ? b.continuation?.route : undefined
                  const metadata = [
                    b.terminal ? label : undefined,
                    rolled ?? (!b.terminal ? label : undefined),
                    groupedChance ??
                      (b.terminal && observed && b.step > 1
                        ? `${branchMessages[locale].branchChance} · ${supportProbabilityText(observed, locale)}`
                        : undefined),
                    conditional
                      ? `${branchMessages[locale].continuationChance} · ${supportProbabilityText(conditional, locale)}`
                      : undefined,
                  ]
                    .filter(Boolean)
                    .join(' · ')
                  return (
                    <SessionListCard
                      title={branchSummary.label}
                      titleContent={branchSummary.content}
                      baseId={request.start.item.baseItemId}
                      baseName={baseName}
                      selected={
                        mainSelection === index &&
                        branch?.stateIndex === b.stateIndex &&
                        branch?.route === b.route &&
                        branch?.continuation?.policy === b.continuation?.policy
                      }
                      selectLabel={[
                        label,
                        rolled,
                        groupedChance,
                        branchSummary.label,
                      ]
                        .filter(Boolean)
                        .join(' · ')}
                      metadata={metadata && <small>{metadata}</small>}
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
            </div>
          )
        })}
      </SessionPlansLayout>
    </>
  )
}
