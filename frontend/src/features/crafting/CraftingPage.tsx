import {
  useRecoveryFilms,
  retainRecovery,
} from './session-library/recoveryFilms'
import { SiteFooter } from '../../shared/site/SiteFooter'
import { workspacePath } from '../../shared/site/workspaceRoutes'
import {
  navigate,
  subscribeAppLocation,
} from '../../shared/navigation/navigation'
import { WorkspaceNavigation } from '../../shared/site/WorkspaceNavigation'
import {
  freshSession,
  plannedFrameForWorkbench,
} from './session-library/freshSession'
import { accountScope, useAccount } from '../account/auth'
import { SiteHeader } from '../../shared/site/SiteHeader'
import { SessionStepControls } from './session-detail/SessionStepControls'
import { SessionNotation } from './session-notation/SessionNotation'
import { CraftingCostLine } from './currency-prices/CurrencyPrices'
import { RouteChanceSummary } from './currency-prices/SelectedStepChance'
import './session-detail/session-detail.css'
import { HistoryCard } from './session-history/HistoryCard'
import { sessionNotationMessages } from './session-notation/messages'
import { cancelSelection } from './compact-viewport/mobileMessages'
import { useDebouncedValue } from '../../shared/useDebouncedValue'
import { performanceSettings } from '../../shared/performance'
import { saveBaseFavorite } from './base-favorites/repository'
import { baseFavoriteMessages } from './base-favorites/messages'
import { IndexedFilmRepository } from './session-library/IndexedFilmRepository'
import { sameItemState } from './crafting-state/itemIdentity'
import {
  resolveCraftingState,
  withSlotItemMetadata,
} from './crafting-state/craftingState'
import { categoryImageIds } from './stash/categoryImages'
import { CustomExaltDialog } from './custom-exalt/CustomExaltDialog'
import { applyCustomExalt } from './custom-exalt/api'
import type { CustomExaltContext } from './custom-exalt/api'
import {
  customExaltMessages,
  type ExaltedAction,
} from './custom-exalt/messages'
import { freshCraftMessages } from './session-library/freshCraftMessages'
import { hasUnspecifiedQuality, resetCurrentFilm } from './workbenchHistory'
import { startingItem } from './base-picker/baseAffixSetup'
import type { StartingAffix } from './base-picker/baseAffixSetup'
import { loadModifierPools } from './workbenchReferenceApi'
import { craftedLimitMessages } from './augmentRules'
import { bondedDisplay, bondedLabel } from './bonded'
import { installedAugmentEffects } from './augmentEffects'
import type { Item } from './itemModels'
import { unidentifiedRuneEffects } from './socketAugments'
import { CurrencyPriceContext } from './currency-prices/context'
import { useCurrencyPrices } from './currency-prices/useCurrencyPrices'
import { SessionContinuation } from './session-library/SessionContinuation'
import { revealAction } from './abyss-workbench/revealAction'
import { currentItemText, tryCurrentItemText } from './currentItemText'
import { ItemTextEditorContent } from './item-editor/ItemTextEditorContent'
import { validateItemText } from './item-editor/validateItemText'
import type { ItemTextProblem } from './item-editor/validateItemText'
import { RecoveryActions } from './session-library/RecoveryActions'
import { appendDocument, appendFilm } from './session-history/transfer'
import {
  augmentMaterials,
  augmentName,
  socketText,
  installAugment,
  isSelectableAugment,
  canInstallAugment,
} from './socketAugments'
import {
  RecordedSockets,
  SocketAugmentSlots,
} from './item-slot/SocketAugmentSlots'
import { createPortal } from 'react-dom'
import { defenceDisplay } from './defenceDisplay'
import { preciseModifierProjection } from './sanctification/preciseModifierProjection'
import {
  applyBone,
  isBone,
  boneText,
  putrefactionText,
  boneConsumedOmens,
  boneRemainingOmens,
} from './desecrationCurrency'
import {
  applyAbyssCurrency,
  abyssFromConcrete,
} from './abyss-workbench/applyAbyssCurrency'
import { abyssCurrencyReason } from './abyss-workbench/currencyMessages'
import { validAbyssResponse } from './abyssResponse'
import { AbyssPanel } from './AbyssPanel'
import { readSupport, saveSupport } from './method-search/supportStorage'
import {
  baseSlugs,
  baseTexts,
  baseClass,
  baseStartingRarity,
  baseKeyForItem,
  clipboardBase,
  supersededBases,
} from './baseRegistry'
import type { WorkbenchBaseKey } from './baseRegistry'
import {
  basePropertyLines,
  baseSkillLines,
  topBase,
  topBaseKey,
} from './topBases'
const WorkbenchBasePicker = lazy(() =>
  import('./base-picker/WorkbenchBasePicker').then((m) => ({
    default: m.WorkbenchBasePicker,
  })),
)
const SessionHistoryWorkspace = lazy(() =>
  import('./session-library/SessionHistoryWorkspace').then((m) => ({
    default: m.SessionHistoryWorkspace,
  })),
)
import { sessionTitle } from './session-library/sessionTitle'
import {
  queueSessionDeletion,
  clearDeletionUndo,
  restoreDeletedSession,
} from './session-library/deletionUndo'
import { ItemSlotImage } from './item-slot/ItemSlotImage'
import { ServiceMessage } from './ServiceMessage'
import { serviceText } from './serviceMessages'
import { getLocale, useI18n, uiText, translate } from '../../shared/i18n/i18n'
import { LocaleSelector } from '../../shared/i18n/LocaleSelector'
import { localizedAction, sessionCatalystProperty } from './localizedCrafting'
import { localizedModifierText } from './localizedModifiers'
import {
  applyCustomChaos,
  type CustomChaosChoice,
} from './chaos-repeat/api/customChaos'
import type { ChaosRepeatCondition } from './chaos-repeat/api/types'
import type { ChaosRepeatAction } from './chaos-repeat/chaosRepeatReceipt'
import { customChaosMessages } from './chaos-repeat/controls/customChaosMessages'
import { inServiceScope } from './serviceScope'
import { catalystProjection } from './catalystQuality'
import type { CatalystQuality } from './catalystQuality'
import { currencyNames } from './currencyNames'
import { skipToken, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  useCallback,
  useEffect,
  useEffectEvent,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
} from 'react'
import { ItemCard } from './ItemCard'
import { lastCurrencyAffectedOptions } from './lastCurrencyAffectedOptions'
import { whittlingCandidates } from './omenRemovalCandidates'
import { stateModifierAffix, toItemCard } from './itemCardData'
import {
  FeedbackTooltipProvider,
  FeedbackTooltipOutlet,
} from './feedback-tooltip/FeedbackTooltipProvider'
import { MaterialTooltip } from './MaterialTooltip'
import { chaosRepeatMaximumUsesLimit } from './chaos-repeat/controls'
import { ChaosRepeatDialog } from './chaos-repeat/controls/ChaosRepeatDialog'
import { CraftActionDialog } from './item-slot/CraftActionDialog'
import { RevealIcon } from './abyss-workbench/RevealIcon'
import { specialCraftMessages } from './item-slot/specialCraftMessages'
import './chaos-repeat/integration/chaos-repeat-integration.css'
import { chaosRepeatResultMessage } from './chaos-repeat/integration/messages'
import { applyChaosRepeat } from './chaos-repeat/api'
import type { ChaosRepeatRequest } from './chaos-repeat/api'
import { useItemTextImport } from './useItemTextImport'
import { CurrencyImage } from './CurrencyImage'
import { currencies } from './currencies'
import { abyssWorkbenchMessages } from './abyss-workbench/messages'
import { excludedWorkbenchBoneIds } from './abyss-workbench/policy'
import { WorkbenchStash } from './stash/WorkbenchStash'
import { visibilityPolicy } from './stash/visibilityPolicy'
import { additionalStashCurrencies } from './materials'
import type { WorkbenchResource } from './stash/stashTypes'
import { materials, materialTabs } from './materials'
import type { MaterialTab } from './materials'
import { useItemDraft } from './draft'
import { lazy, Suspense } from 'react'
const CraftSupport = lazy(() =>
  import('./CraftSupport').then((m) => ({ default: m.CraftSupport })),
)
import { loadInitial } from './craftingApi'
import {
  applyCurrency,
  concreteInitial,
  workbenchCurrencyActions,
  workbenchOmens,
  compatibleOmenPair,
} from './workbenchApi'
import type { AppliedItem, MappingResult } from './workbenchApi'
import {
  currentFilm,
  currentFrame,
  startFilm,
  continueFilm,
  recordCraft,
  recordChaosRepeat,
  recordAbyss,
  storedAbyssItem,
  viewFrame,
  verifiedHistoryState,
  verifiedFrameEvidence,
  filmRulesetStatus,
  updateFilmMetadata,
} from './workbenchHistory'
import type { Films, Film, Frame, FilmRepository } from './workbenchHistory'
import { isWorkbenchJewel, workbenchJewelBases } from './basicJewel'
import { ModifierPoolPanel } from './modifier-pool/ModifierPoolPanel'
import './crafting.css'
import './compact-viewport/compactViewport.css'
import './compact-viewport/mobileWorkbench.css'

function tooltipEvents(id: string) {
  return { 'data-material-tooltip': id }
}

const workspaceTabs = (['workbench', 'support', 'history'] as const).filter(
  (tab) =>
    tab !== 'support' || import.meta.env.VITE_CRAFT_SUPPORT_ENABLED !== 'false',
)

type Selection = { id: string; name: string; image: string }

function filmId() {
  return crypto.randomUUID()
}

export function CraftingPage() {
  const owner = useAccount()?.user?.id ?? null
  return <AccountCraftingPage key={owner ?? ''} owner={owner} />
}

function AccountCraftingPage({ owner }: { owner: string | null }) {
  const { t } = useI18n()
  const recovery = useRecoveryFilms().filter((entry) => entry.owner === owner)
  const [repository] = useState(
    () => new IndexedFilmRepository(localStorage, globalThis.indexedDB, owner),
  )
  const [legacyHistory] = useState(() => {
    try {
      return repository.loadSyncFallback()
    } catch {
      return undefined
    }
  })
  const loaded = useQuery({
    queryKey: ['workbench-history-bootstrap', owner],
    ...(legacyHistory ? { initialData: legacyHistory } : {}),
    structuralSharing: false,
    refetchOnMount: false,
    queryFn: () => repository.load(),
    retry: false,
    staleTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    gcTime: 0,
  })
  return (
    <>
      {recovery.length > 0 && (
        <section role="alert">
          {t('notice.history_save')}
          {recovery.map((entry) => (
            <RecoveryActions key={entry.id} entry={entry} />
          ))}
        </section>
      )}
      {loaded.isPending ? (
        <main role="status" aria-busy="true">
          …
        </main>
      ) : loaded.data ? (
        <ReadyCraftingPage
          hasRecovery={recovery.length > 0}
          onRecovery={(film) => retainRecovery(owner, film)}
          key={loaded.data.active}
          repository={repository}
          owner={owner}
          savedHistory={loaded.data}
        />
      ) : (
        <main role="alert">
          {t('notice.history_load')}
          <button onClick={() => void loaded.refetch()}>↻</button>
        </main>
      )}
    </>
  )
}
function ReadyCraftingPage({
  owner,
  repository,
  savedHistory,
  onRecovery,
  hasRecovery,
}: {
  hasRecovery: boolean
  onRecovery: (film: Film) => void
  owner: string | null
  repository: FilmRepository
  savedHistory: Films
}) {
  const { t, name, locale } = useI18n()
  const [boneCounts, setBoneCounts] = useState([0, 0])
  const client = useQueryClient()
  const market = useCurrencyPrices()
  const draft = useItemDraft()
  const [observedPreview, setObservedPreview] = useState<Item | null>(null)
  const imported = useItemTextImport()
  const importedBase = imported.data
    ? clipboardBase(
        imported.data.displayBase ?? imported.data.displayName,
        imported.data.itemClass,
        imported.data.text.originalText,
      )
    : undefined
  const [filmState, setFilmState] = useState(() => ({
    history: savedHistory,
    revision: draft.baseRevision,
    error: '',
    blockedSaving: false,
  }))
  const [bootstrap, setBootstrap] = useState(savedHistory)
  if (bootstrap !== savedHistory) {
    setBootstrap(savedHistory)
    setFilmState({
      history: savedHistory,
      revision: draft.baseRevision,
      error: '',
      blockedSaving: false,
    })
  }
  const savingRef = useRef(false)
  const [saving, setSaving] = useState(false)
  useEffect(() => {
    const protect = (event: BeforeUnloadEvent) => {
      if (savingRef.current) {
        event.preventDefault()
        event.returnValue = ''
      }
    }
    window.addEventListener('beforeunload', protect)
    return () => window.removeEventListener('beforeunload', protect)
  }, [])
  const storedFrame =
    !observedPreview && filmState.revision === draft.baseRevision
      ? currentFrame(filmState.history)
      : undefined
  const storedLevel = storedFrame?.state?.itemLevel
  const catalogBase =
    draft.source === 'text'
      ? (importedBase ?? 'solar')
      : (topBaseKey(storedFrame?.state.baseItemId) ??
        (Object.values(workbenchJewelBases).some(
          (id) => id === storedFrame?.state.baseItemId,
        )
          ? (Object.keys(workbenchJewelBases).find(
              (b) =>
                workbenchJewelBases[b as keyof typeof workbenchJewelBases] ===
                storedFrame?.state.baseItemId,
            ) as keyof typeof workbenchJewelBases)
          : storedFrame?.state.baseItemId ===
              'Metadata/Items/Armours/Gloves/FourGlovesStr1'
            ? 'stocky'
            : storedFrame?.state.baseItemId ===
                'Metadata/Items/Weapons/TwoHandWeapons/Bows/FourBow1'
              ? 'bow'
              : storedFrame?.state.baseItemId ===
                  'Metadata/Items/Weapons/OneHandWeapons/Wands/FourWand3'
                ? 'wand'
                : storedFrame?.state.baseItemId ===
                    'Metadata/Items/Armours/BodyArmours/FourBodyStr1'
                  ? 'body'
                  : storedFrame?.state.baseItemId ===
                      'Metadata/Items/Weapons/OneHandWeapons/Sceptres/FourSceptre1'
                    ? 'sceptre'
                    : storedFrame?.state.baseItemId ===
                        'Metadata/Items/Belts/FourBelt1'
                      ? 'belt'
                      : storedFrame?.state.baseItemId ===
                          'Metadata/Items/Rings/FourRing1'
                        ? 'ring'
                        : storedFrame?.state.baseItemId ===
                            'Metadata/Items/Armours/Helmets/FourHelmetStr1'
                          ? 'helmet'
                          : storedFrame
                            ? 'solar'
                            : draft.base))
  const baseName =
    topBase(catalogBase)?.name ??
    (Object.hasOwn(workbenchJewelBases, catalogBase)
      ? baseSlugs[catalogBase]
      : catalogBase === 'stocky'
        ? 'Stocky Mitts'
        : catalogBase === 'bow' || topBase(catalogBase)?.family === 'bows'
          ? 'Crude Bow'
          : catalogBase === 'wand' || topBase(catalogBase)?.family === 'wands'
            ? 'Attuned Wand'
            : catalogBase === 'body' ||
                catalogBase === 'soldier' ||
                topBase(catalogBase)?.family === 'body'
              ? 'Rusted Cuirass'
              : catalogBase === 'sceptre' ||
                  topBase(catalogBase)?.family === 'sceptres'
                ? 'Rattling Sceptre'
                : catalogBase === 'belt'
                  ? 'Rawhide Belt'
                  : catalogBase === 'ring'
                    ? 'Iron Ring'
                    : catalogBase === 'helmet' || catalogBase === 'imperial'
                      ? 'Rusted Greathelm'
                      : 'Solar Amulet')
  const catalogLevel =
    Number.isInteger(storedLevel) && storedLevel! >= 1 && storedLevel! <= 100
      ? storedLevel!
      : draft.source === 'text'
        ? (imported.data?.itemLevel ?? draft.baseItemLevel)
        : draft.baseItemLevel
  async function saveFilms(
    history: Films,
    revision = draft.baseRevision,
    requirePersistence = false,
  ) {
    if (savingRef.current || filmState.blockedSaving) return false
    const draftRevision = useItemDraft.getState().baseRevision
    savingRef.current = true
    setSaving(true)
    try {
      await repository.save(history, filmState.history)
      setFilmState((previous) =>
        previous.history !== filmState.history
          ? previous
          : {
              ...previous,
              history,
              revision,
              error: '',
            },
      )
      return draftRevision === useItemDraft.getState().baseRevision
    } catch {
      // Capture the attempted craft even if a reload has already replaced this checkpoint.
      const attempted = currentFilm(history)
      if (
        !requirePersistence &&
        attempted &&
        attempted.frames !==
          filmState.history.films.find((f) => f.id === attempted.id)?.frames
      )
        onRecovery(attempted)
      setFilmState((previous) =>
        previous.history !== filmState.history
          ? previous
          : {
              ...previous,
              ...(requirePersistence ? {} : { history, revision }),
              error: t('notice.history_save'),
              blockedSaving: true,
            },
      )
      return false
    } finally {
      savingRef.current = false
      setSaving(false)
    }
  }
  const [view, setViewState] = useState<(typeof workspaceTabs)[number]>(() => {
    const entry = new URLSearchParams(location.search).get('workbench')
    if (entry === 'history') return 'history'
    if (entry === 'simulation') return 'workbench'
    if (entry === 'support' && workspaceTabs.includes('support'))
      return 'support'
    return (
      readSupport(
        'workspace',
        (value): value is (typeof workspaceTabs)[number] =>
          workspaceTabs.includes(value as (typeof workspaceTabs)[number]),
      ) ?? 'workbench'
    )
  })
  useEffect(() => {
    const url = new URL(location.href)
    if (
      view === 'support' &&
      url.pathname === '/' &&
      !url.searchParams.has('workbench')
    ) {
      url.searchParams.set('workbench', 'support')
      navigate(url.href, { replace: true, scroll: false })
    }
    saveSupport('workspace', view)
  }, [view])
  const [supportVisited, setSupportVisited] = useState(view === 'support')
  const [historyVisited, setHistoryVisited] = useState(view === 'history')
  useEffect(
    () =>
      subscribeAppLocation(() => {
        const entry = new URLSearchParams(location.search).get('workbench')
        const tab = entry === 'simulation' ? 'workbench' : entry
        if (
          tab === 'history' ||
          tab === 'workbench' ||
          (tab === 'support' && workspaceTabs.includes('support'))
        ) {
          setViewState(tab)
          if (tab === 'support') setSupportVisited(true)
          if (tab === 'history') setHistoryVisited(true)
        }
      }),
    [],
  )
  function setView(next: (typeof workspaceTabs)[number]) {
    navigate(workspacePath(next), { replace: true, scroll: false })
    if (next === 'support') setSupportVisited(true)
    if (next === 'history') setHistoryVisited(true)
    setViewState(next)
  }
  const dialog = useRef<HTMLDialogElement>(null)
  const [activeTab, setActiveTab] = useState<MaterialTab>('Currency')
  const excludedResourceIds: readonly string[] = excludedWorkbenchBoneIds
  const fixedCurrencies = currencies.filter(
    (currency) =>
      inServiceScope(currency.id) &&
      !isBone(currency.id) &&
      currency.id !== 'Artificers_Orb' &&
      !excludedResourceIds.includes(currency.id),
  )
  const stashResources: WorkbenchResource[] = [
    ...currencies.map((currency) => ({
      ...currency,
      name: currencyNames[currency.id],
      category: 'Currency' as const,
    })),
    ...materials,
    ...additionalStashCurrencies,
  ]
  const [selected, setSelected] = useState<Selection | null>(null)
  const [held, setHeld] = useState<WorkbenchResource | null>(null)
  const [customExaltState, setCustomExaltState] = useState<
    | {
        context: CustomExaltContext
        key: typeof repeatContext
        revision: number
      }
    | 'expired'
    | null
  >(null)
  const customExaltRequest =
    customExaltState === 'expired' ? null : customExaltState
  const [customExaltError, setCustomExaltError] = useState('')
  const [specialRequest, setSpecialRequest] = useState<{
    kind: 'repeat' | 'reveal'
    key: typeof repeatContext
  } | null>(null)
  const [repeatError, setRepeatError] = useState('')
  const [repeatSettings, setRepeatSettings] = useState({
    rank: 0,
    pattern: '',
    usePattern: true,
  })
  const [abyssBusy, setAbyssBusy] = useState(false)
  const abyssBusyRef = useRef(false)
  const handleAbyssBusy = useCallback((value: boolean) => {
    abyssBusyRef.current = value
    setAbyssBusy(value)
  }, [])
  const [feedbackAnchor, setFeedbackAnchor] = useState<HTMLElement | null>(null)
  function rememberFeedbackAnchor(event: { target: EventTarget | null }) {
    if (mutationLocked()) return
    const anchor =
      event.target instanceof Element
        ? event.target.closest<HTMLElement>('[data-material-tooltip]')
        : null
    if (anchor) setFeedbackAnchor(anchor)
  }
  const [pointer, setPointer] = useState<{ x: number; y: number } | null>(null)
  const [leftMenu, setLeftMenu] = useState<'base' | null>(null)
  const baseAnchor = useRef<HTMLButtonElement>(null)
  const simulationCanvas = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const viewport =
      simulationCanvas.current?.closest<HTMLElement>('.stash-viewport')
    const page = viewport?.closest<HTMLElement>('.craft-page--workbench')
    const panel = viewport?.closest<HTMLElement>('.workspace-panel')
    if (!viewport || !page || !panel || typeof ResizeObserver === 'undefined')
      return
    const update = () => {
      // Measure the same layout even when the history tab is the first visited page.
      // Restore synchronously before paint so the hidden panel cannot cause a visible layout shift.
      const hidden = panel.hidden
      const originalStyle = panel.style.cssText
      if (hidden) {
        panel.style.visibility = 'hidden'
        panel.hidden = false
      }
      const height = viewport.offsetHeight
      if (hidden) {
        panel.hidden = true
        panel.style.cssText = originalStyle
      }
      if (height > 0)
        page.style.setProperty('--workbench-stash-height', `${height}px`)
    }
    let width = page.clientWidth
    const observer = new ResizeObserver(() => {
      if (!panel.hidden || page.clientWidth !== width) {
        width = page.clientWidth
        update()
      }
    })
    observer.observe(page)
    if (!panel.hidden) observer.observe(viewport)
    update()
    return () => observer.disconnect()
  }, [view])

  const [inputOpen, setInputOpen] = useState(false)
  const inputOpener = useRef<HTMLElement | null>(null)
  const [announcement, setAnnouncement] = useState('')
  const [failedApplication, setFailedApplication] = useState<{
    revision: number
    message: string
  } | null>(null)
  const applicationFailure =
    failedApplication?.revision === draft.baseRevision
      ? failedApplication.message
      : ''
  const [repeatNotice, setRepeatNotice] = useState<{
    revision: number
    film: string | null
    cursor: number
    kind: 'match' | 'optionMatch' | 'limit'
    uses: number
  } | null>(null)
  const repeatSuccess =
    repeatNotice?.revision === draft.baseRevision &&
    repeatNotice.film === filmState.history.active &&
    repeatNotice.cursor === filmState.history.cursor
      ? chaosRepeatResultMessage(locale, repeatNotice.kind, repeatNotice.uses)
      : ''
  const [showDetails, setShowDetails] = useState(false)
  const editRequest = useRef<AbortController | null>(null)
  const [editPending, setEditPending] = useState(false)
  const [pendingApplication, setApplying] = useState<{
    controller: AbortController
    revision: number
  } | null>(null)
  const applying =
    pendingApplication?.revision === draft.baseRevision
      ? pendingApplication.controller
      : null
  const applyingRequest = useRef<AbortController | null>(null)
  const pendingCustomCraft = useRef<AbortController | null>(null)
  const augmentFocusRevision = useRef<number | null>(null)
  const placementRequest = useRef(0)
  const placementPending = useRef(false)
  const inputRequestGeneration = useRef(0)
  const inputFilm = useRef(filmState)
  useLayoutEffect(() => {
    inputFilm.current = filmState
  }, [filmState])
  useEffect(
    () => () => {
      inputRequestGeneration.current++
    },
    [],
  )
  const workbenchPending =
    saving || applying !== null || abyssBusy || imported.pending || editPending
  const workbenchBusy = workbenchPending || filmState.blockedSaving
  const focusImportedSession = useRef(false)
  useLayoutEffect(() => {
    if (!focusImportedSession.current || view !== 'workbench' || workbenchBusy)
      return
    focusImportedSession.current = false
    document
      .getElementById('workbench-panel-simulation')
      ?.focus({ preventScroll: true })
    window.scrollTo({ top: 0, behavior: 'instant' })
  }, [view, workbenchBusy])
  useLayoutEffect(() => {
    const revision = augmentFocusRevision.current
    if (revision === null || workbenchBusy) return
    augmentFocusRevision.current = null
    if (
      useItemDraft.getState().baseRevision === revision &&
      (document.activeElement === document.body ||
        document.activeElement?.matches('.wb-socket:disabled'))
    )
      document.querySelector<HTMLButtonElement>('.item-slot')?.focus()
  }, [workbenchBusy, draft.baseRevision])
  const inputBusy = applying !== null || abyssBusy
  const inputMutationLocked = useCallback(
    () =>
      Boolean(
        savingRef.current ||
        applyingRequest.current ||
        placementPending.current ||
        abyssBusyRef.current,
      ),
    [],
  )
  const mutationLocked = useCallback(
    () =>
      Boolean(
        savingRef.current ||
        applyingRequest.current ||
        placementPending.current ||
        abyssBusyRef.current ||
        editRequest.current ||
        imported.pending,
      ),
    [imported.pending],
  )
  const canMutateAbyss = useCallback(
    () =>
      !savingRef.current &&
      !applyingRequest.current &&
      !placementPending.current &&
      !editRequest.current &&
      !imported.pending,
    [imported.pending],
  )
  const initialKey = [
    'crafting',
    'initial',
    catalogBase,
    catalogLevel,
    'manual',
  ] as const
  const initial = useQuery({
    queryKey: initialKey,
    queryFn: ({ signal }) =>
      loadInitial(catalogLevel, signal, catalogBase, true),
    staleTime: 60_000,
    retry: false,
  })
  const workbenchKey = ['crafting', 'workbench', draft.baseRevision] as const
  const workbench = useQuery<AppliedItem>({
    queryKey: workbenchKey,
    queryFn: skipToken,
  })
  const mappingKey = ['crafting', 'mapped', draft.baseRevision] as const
  const mapping = useQuery<MappingResult>({
    queryKey: mappingKey,
    queryFn: skipToken,
  })
  const activeFilm =
    !observedPreview && filmState.revision === draft.baseRevision
      ? currentFilm(filmState.history)
      : undefined
  const rulesetStatus =
    activeFilm && initial.data
      ? filmRulesetStatus(activeFilm, initial.data.rulesetIdentity)
      : undefined
  const restoredValid =
    storedFrame && initial.data
      ? rulesetStatus === 'current' &&
        verifiedHistoryState(storedFrame.state, initial.data) &&
        (!storedFrame.abyss ||
          (validAbyssResponse(
            'validate',
            storedFrame.abyss,
            storedFrame.state,
            initial.data,
          ) &&
            sameItemState(
              storedAbyssItem(storedFrame.abyss),
              storedFrame.state,
            )))
      : false
  const restoredState =
    restoredValid && initial.data && storedFrame ? storedFrame.state : undefined
  const canCraft =
    !observedPreview &&
    (draft.source === 'base' || mapping.data?.mapped === true) &&
    (!storedFrame || restoredValid)
  const film = activeFilm
  const repeatInputs = JSON.stringify([
    draft.baseRevision,
    draft.source,
    filmState.revision,
    restoredState ?? workbench.data?.state ?? mapping.data?.state,
    draft.activeOmens,
    locale,
    initial.data?.rulesetIdentity,
  ])
  // History updates replace this immutable checkpoint, including changes to other sessions.
  const repeatContext = useMemo(
    () => ({ inputs: repeatInputs, history: filmState.history }),
    [repeatInputs, filmState.history],
  )
  if (specialRequest && specialRequest.key !== repeatContext)
    setSpecialRequest(null)
  if (customExaltRequest && customExaltRequest.key !== repeatContext)
    setCustomExaltState('expired')
  const latestRepeatContext = useRef(repeatContext)
  const appliedRepeatRequests = useRef(new Set<string>())
  useLayoutEffect(() => {
    latestRepeatContext.current = repeatContext
    return () => {
      const controller = pendingCustomCraft.current
      if (!controller) return
      pendingCustomCraft.current = null
      controller.abort()
      if (applyingRequest.current === controller) applyingRequest.current = null
      setApplying((current) =>
        current?.controller === controller ? null : current,
      )
    }
  }, [repeatContext])
  function isCurrentCraftContext(key: typeof repeatContext) {
    // A refetch can replace the checkpoint before React commits the new render.
    return (
      key === latestRepeatContext.current &&
      useItemDraft.getState().baseRevision === draft.baseRevision &&
      useItemDraft.getState().source === draft.source &&
      useItemDraft.getState().activeOmens === draft.activeOmens &&
      getLocale() === locale &&
      client.getQueryData(['workbench-history-bootstrap', owner]) ===
        savedHistory
    )
  }
  async function startBase(
    level: number,
    base: WorkbenchBaseKey = 'solar',
    catalystQuality: CatalystQuality | null = null,
    baseRarity: 'NORMAL' | 'MAGIC' | 'RARE' = 'NORMAL',
    affixes: StartingAffix[] = [],
  ) {
    if (mutationLocked()) return
    setObservedPreview(null)
    const request = ++placementRequest.current
    const revision = useItemDraft.getState().baseRevision
    placementPending.current = true
    applyingRequest.current?.abort()
    applyingRequest.current = null
    setApplying(null)
    try {
      const data = await client.fetchQuery({
        queryKey: ['crafting', 'initial', base, level, 'manual'],
        queryFn: ({ signal }) => loadInitial(level, signal, base, true),
        staleTime: 60_000,
      })
      if (
        request !== placementRequest.current ||
        revision !== useItemDraft.getState().baseRevision
      )
        return
      const root = {
        ...startingItem(data, baseRarity, affixes),
        ...(catalystQuality ? { catalystQuality } : {}),
      }
      if (!verifiedHistoryState(root, data))
        throw new Error('Unsupported starting quality')
      draft.setBase(level, base)
      await saveFilms(
        startFilm(
          filmState.history,
          root,
          filmId(),
          data.rulesetIdentity,
          undefined,
          data.compatibilityId,
        ),
        useItemDraft.getState().baseRevision,
      )
      setSelected(null)
      setHeld(null)
      setAnnouncement('')
    } catch {
      setAnnouncement(t('notice.load_base'))
    } finally {
      if (request === placementRequest.current) placementPending.current = false
    }
  }
  async function newCraftFromFrame(
    sourceFilm: Pick<Film, 'compatibilityId'>,
    frame: Frame,
    plannedFilm?: Film,
  ) {
    if (mutationLocked() || filmState.blockedSaving) return false
    const base = baseKeyForItem(frame.state.baseItemId)
    if (!base) return false
    const revision = useItemDraft.getState().baseRevision,
      request = ++placementRequest.current
    placementPending.current = true
    const controller = new AbortController()
    applyingRequest.current?.abort()
    applyingRequest.current = controller
    try {
      const catalog = await client.fetchQuery({
        queryKey: [
          'crafting',
          'initial',
          base,
          frame.state.itemLevel,
          'manual',
        ],
        queryFn: ({ signal }) =>
          loadInitial(frame.state.itemLevel, signal, base, true),
        staleTime: 60_000,
      })
      if (plannedFilm && frame.rulesetIdentity !== catalog.rulesetIdentity)
        return false
      const startingFrame = plannedFilm
        ? plannedFrameForWorkbench(frame, catalog)
        : frame
      const next = await freshSession(
        filmState.history,
        sourceFilm,
        startingFrame,
        catalog,
        filmId(),
        controller.signal,
      )
      if (
        request !== placementRequest.current ||
        revision !== useItemDraft.getState().baseRevision ||
        controller.signal.aborted
      )
        return false
      placementPending.current = false
      if (applyingRequest.current === controller) applyingRequest.current = null
      if (plannedFilm) {
        const session = currentFilm(next)!
        const final = session.frames[0]!
        session.frames = plannedFilm.frames.map((f) =>
          plannedFrameForWorkbench(f, catalog),
        )
        if (
          !session.frames.every((f) => verifiedHistoryState(f.state, catalog))
        )
          return false
        session.frames[session.frames.length - 1] = {
          ...session.frames.at(-1)!,
          state: final.state,
          ...(final.compatibilityId
            ? { compatibilityId: final.compatibilityId }
            : {}),
          ...(final.abyss ? { abyss: final.abyss } : {}),
        }
        session.title = Array.from(plannedFilm.title ?? '')
          .slice(0, 64)
          .join('')
        next.cursor = session.frames.length - 1
      }
      if (await commitLibraryHistory(next)) {
        focusImportedSession.current = !!plannedFilm
        setView('workbench')
        setObservedPreview(null)
        setSelected(null)
        setHeld(null)
        setAnnouncement('')
        return true
      }
    } catch {
      if (!controller.signal.aborted) setAnnouncement(t('notice.load_base'))
    } finally {
      if (request === placementRequest.current) placementPending.current = false
      if (applyingRequest.current === controller) applyingRequest.current = null
    }
    return false
  }
  async function restoreFilm(
    id: string,
    sourceHistory = filmState.history,
    cursor?: number,
    alreadySaved = false,
  ) {
    if (mutationLocked()) return
    const selectedFilm = sourceHistory.films.find((entry) => entry.id === id)
    if (!selectedFilm) return
    setObservedPreview(null)
    const nextCursor = cursor ?? selectedFilm.frames.length - 1
    const state = selectedFilm.frames[nextCursor]!.state
    const base =
      topBaseKey(state.baseItemId) ??
      (isWorkbenchJewel(state.baseItemId)
        ? (Object.keys(workbenchJewelBases).find(
            (b) =>
              workbenchJewelBases[b as keyof typeof workbenchJewelBases] ===
              state.baseItemId,
          ) as keyof typeof workbenchJewelBases)
        : state.baseItemId === 'Metadata/Items/Armours/Gloves/FourGlovesStr1'
          ? 'stocky'
          : state.baseItemId === 'Metadata/Items/Rings/FourRing1'
            ? 'ring'
            : state.baseItemId ===
                'Metadata/Items/Armours/Helmets/FourHelmetStr1'
              ? 'helmet'
              : state.baseItemId === 'Metadata/Items/Belts/FourBelt1'
                ? 'belt'
                : state.baseItemId ===
                    'Metadata/Items/Weapons/OneHandWeapons/Sceptres/FourSceptre1'
                  ? 'sceptre'
                  : state.baseItemId ===
                      'Metadata/Items/Armours/BodyArmours/FourBodyStr1'
                    ? 'body'
                    : state.baseItemId ===
                        'Metadata/Items/Weapons/OneHandWeapons/Wands/FourWand3'
                      ? 'wand'
                      : state.baseItemId ===
                          'Metadata/Items/Weapons/TwoHandWeapons/Bows/FourBow1'
                        ? 'bow'
                        : 'solar')
    // Reading a historical record must not depend on availability of its catalog or engine.
    draft.setBase(state.itemLevel, base)
    if (alreadySaved) {
      const revision = useItemDraft.getState().baseRevision
      setFilmState((previous) => ({ ...previous, revision }))
    } else
      await saveFilms(
        {
          ...sourceHistory,
          active: selectedFilm.id,
          cursor: nextCursor,
        },
        useItemDraft.getState().baseRevision,
      )
    setSelected(null)
    setHeld(null)
    setAnnouncement('')
  }
  async function commitLibraryHistory(next: Films) {
    if (mutationLocked() || filmState.blockedSaving) return false
    if (!(await saveFilms(next, draft.baseRevision, true))) return false
    const activeChanged =
      next.active !== filmState.history.active ||
      next.cursor !== filmState.history.cursor
    if (activeChanged && next.active)
      await restoreFilm(next.active, next, next.cursor, true)
    else if (activeChanged) {
      setObservedPreview(null)
      draft.setBase(catalogLevel, catalogBase)
      setFilmState({
        ...filmState,
        history: next,
        revision: useItemDraft.getState().baseRevision,
        error: '',
      })
      setSelected(null)
      setHeld(null)
      setPointer(null)
    }
    return true
  }
  function deleteSession(id: string) {
    const next = queueSessionDeletion(filmState.history, id)
    if (next) commitLibraryHistory(next)
  }
  function undoSessionDeletion() {
    commitLibraryHistory(restoreDeletedSession(filmState.history))
  }
  const expireDeletionUndo = useEffectEvent((now: number) => {
    const pending = filmState.history.pendingDeletion
    if (pending && pending.expiresAt <= now)
      return commitLibraryHistory(clearDeletionUndo(filmState.history))
    return true
  })
  const undoDeadline = filmState.history.pendingDeletion?.expiresAt
  useEffect(() => {
    if (undoDeadline === undefined) return
    let timer: number
    const expire = async () => {
      if (!(await expireDeletionUndo(Date.now())))
        timer = window.setTimeout(expire, 1000)
    }
    timer = window.setTimeout(expire, Math.max(0, undoDeadline - Date.now()))
    return () => clearTimeout(timer)
  }, [undoDeadline])
  const lastDeletion = filmState.history.pendingDeletion ?? null
  async function browse(cursor: number) {
    if (mutationLocked()) return
    setObservedPreview(null)
    await saveFilms(viewFrame(filmState.history, cursor))
    setFailedApplication(null)
    setRepeatNotice(null)
    setSelected(null)
    setHeld(null)
    setPointer(null)
    setAnnouncement('')
  }
  useEffect(
    () => () => {
      applyingRequest.current?.abort()
      applyingRequest.current = null
      placementRequest.current++
      placementPending.current = false
    },
    [draft.baseRevision, draft.source],
  )
  const [baseLevel, setBaseLevel] = useState('82')
  const [baseRarity, setBaseRarity] = useState<'NORMAL' | 'MAGIC' | 'RARE'>(
    'NORMAL',
  )
  const [baseChoice, setBaseChoice] = useState<WorkbenchBaseKey>('solar')
  const [baseAffixes, setBaseAffixes] = useState<StartingAffix[]>([])
  const settledBaseLevel = useDebouncedValue(
    baseLevel,
    performanceSettings.basePreviewDebounceMs,
  )
  const setupLevel = Number(settledBaseLevel)
  const setupLevelValid =
    baseLevel === settledBaseLevel &&
    baseLevel.trim() !== '' &&
    Number.isInteger(setupLevel) &&
    setupLevel >= 1 &&
    setupLevel <= 100
  const setupInitial = useQuery({
    queryKey: ['crafting', 'initial', baseChoice, setupLevel, 'manual'],
    queryFn: ({ signal }) => loadInitial(setupLevel, signal, baseChoice, true),
    enabled: leftMenu === 'base' && setupLevelValid,
    staleTime: 60_000,
    retry: false,
  })
  const setupReference = useQuery({
    queryKey: [
      'crafting',
      'base-start-modifiers',
      baseChoice,
      setupInitial.data?.rulesetIdentity,
    ],
    queryFn: ({ signal }) =>
      loadModifierPools(
        setupInitial.data!,
        concreteInitial(setupInitial.data!),
        false,
        signal,
      ),
    enabled: leftMenu === 'base' && !!setupInitial.data && setupLevelValid,
    staleTime: 60_000,
    retry: false,
  })
  const setupItem = setupInitial.data
    ? startingItem(setupInitial.data, baseRarity, baseAffixes)
    : undefined
  const inputToggle = useRef<HTMLButtonElement>(null)
  const inputClose = useRef<HTMLButtonElement>(null)
  const restoreInputFocus = useRef(false)

  useEffect(() => {
    if (inputOpen) {
      dialog.current?.showModal()
      inputClose.current?.focus()
    } else {
      dialog.current?.close()
      if (restoreInputFocus.current) {
        restoreInputFocus.current = false
        ;(inputOpener.current ?? inputToggle.current)?.focus()
      }
    }
  }, [inputOpen])
  useEffect(() => {
    const cancel = (event: KeyboardEvent) => {
      if (
        inputOpen && event.key === 'Escape'
          ? inputMutationLocked()
          : mutationLocked()
      )
        return
      if (
        event.defaultPrevented ||
        (event.key === 'Escape' &&
          document.querySelector('dialog[open]:not(#item-input-panel)'))
      )
        return
      if (event.key === 'Escape') {
        setFailedApplication(null)
        setRepeatNotice(null)
        setSelected(null)
        setHeld(null)
        setPointer(null)
        if (inputOpen)
          dialog.current?.dispatchEvent(
            new Event('cancel', { cancelable: true }),
          )
        if (inputOpen) inputToggle.current?.focus()
        setAnnouncement(translate('notice.selection_cleared'))
      }
    }
    const hide = () => {
      setPointer(null)
    }
    window.addEventListener('keydown', cancel)
    window.addEventListener('blur', hide)
    return () => {
      window.removeEventListener('keydown', cancel)
      window.removeEventListener('blur', hide)
    }
  }, [inputOpen, mutationLocked, inputMutationLocked])

  function choose(resource: Selection) {
    if (mutationLocked()) return
    if (
      excludedResourceIds.includes(resource.id) ||
      !visibilityPolicy(resource)
    )
      return
    setFailedApplication(null)
    setRepeatNotice(null)
    setSelected(resource)
    setHeld(null)
    setAnnouncement(
      t('material.selected', { name: name(resource.id, resource.name) }),
    )
  }
  function toggleOmen(id: string) {
    if (mutationLocked()) return
    if (
      !draft.activeOmens.includes(id) &&
      !visibilityPolicy({ id, category: 'Omen' })
    )
      return
    const omen = workbenchOmens.find((entry) => entry.id === id)
    if (!omen) {
      setAnnouncement(t('notice.omen_rule'))
      return
    }
    const active = draft.activeOmens.includes(id)
    const conflict = workbenchOmens.find(
      (entry) =>
        entry.id !== id &&
        entry.trigger === omen.trigger &&
        !compatibleOmenPair(entry.id, id) &&
        draft.activeOmens.includes(entry.id),
    )
    if (!active && conflict) {
      const oppositeSides =
        (id.includes('Sinistral') && conflict.id.includes('Dextral')) ||
        (id.includes('Dextral') && conflict.id.includes('Sinistral'))
      setAnnouncement(
        `${oppositeSides ? t('omen.opposite_sides') + ' ' : ''}${t('omen.conflict', { name: name(conflict.id, conflict.id.replaceAll('_', ' ')) })}`,
      )
      return
    }
    draft.setActiveOmens(
      active
        ? draft.activeOmens.filter((entry) => entry !== id)
        : [...draft.activeOmens, id],
    )
    setSelected(null)
    setHeld(null)
    setPointer(null)
    setAnnouncement(
      t(active ? 'omen.deactivate' : 'omen.activate', {
        name: name(id, id.replaceAll('_', ' ')),
      }),
    )
  }
  function applySelection(keepSelection = false) {
    if (mutationLocked() || filmState.blockedSaving) return
    if (
      !selected ||
      !['custom-exalt', 'chaos-repeat', revealAction].includes(selected.id)
    ) {
      void apply(keepSelection, undefined, undefined, held ?? selected)
      return
    }
    if (!initial.data || !canCraft) {
      setFailedApplication({
        revision: draft.baseRevision,
        message: t(
          observedPreview ? 'notice.observed_item' : 'notice.wait_catalog',
        ),
      })
      return
    }
    setPointer(null)
    setFailedApplication(null)
    if (selected.id !== 'custom-exalt') {
      setRepeatError('')
      setSpecialRequest({
        kind: selected.id === revealAction ? 'reveal' : 'repeat',
        key: repeatContext,
      })
      return
    }
    const state =
      restoredState ??
      workbench.data?.state ??
      mapping.data?.state ??
      concreteInitial(initial.data)
    setCustomExaltError('')
    setCustomExaltState({
      context: {
        state: structuredClone(state),
        abyss: storedFrame?.abyss
          ? structuredClone(storedFrame.abyss)
          : undefined,
        action: 'EXALTED',
        activeOmens: [...draft.activeOmens],
      },
      key: repeatContext,
      revision: draft.baseRevision,
    })
  }
  async function confirmCustomExalt(modifierId: string, action: ExaltedAction) {
    const request = customExaltRequest
    if (
      !request ||
      !initial.data ||
      mutationLocked() ||
      filmState.blockedSaving
    )
      return
    if (!isCurrentCraftContext(request.key)) {
      setCustomExaltState('expired')
      return
    }
    const controller = new AbortController()
    applyingRequest.current = controller
    pendingCustomCraft.current = controller
    setApplying({ controller, revision: request.revision })
    try {
      const applied = await applyCustomExalt(
        { ...request.context, action },
        initial.data,
        controller.signal,
        modifierId,
      )
      if (
        controller.signal.aborted ||
        applyingRequest.current !== controller ||
        !isCurrentCraftContext(request.key) ||
        request.revision !== useItemDraft.getState().baseRevision
      )
        return
      // The response has been accepted. Saving now owns the checkpoint.
      pendingCustomCraft.current = null
      const next = recordCraft(
        filmState.history,
        request.context.state,
        applied.result,
        filmId(),
        initial.data.compatibilityId,
        applied.abyss,
      )
      const frame = currentFrame(next)!
      frame.customExalt = structuredClone(applied.choice)
      if (!(await saveFilms(next, request.revision, true)))
        throw Error('Save failed')
      client.setQueryData(workbenchKey, applied.result)
      draft.setActiveOmens(applied.result.remainingOmens)
      setSelected(null)
      setHeld(null)
      setCustomExaltState(null)
      setAnnouncement(
        t('craft.applied', { name: customExaltMessages[locale].title }),
      )
    } catch {
      if (!controller.signal.aborted)
        setCustomExaltError(customExaltMessages[locale].error)
    } finally {
      if (pendingCustomCraft.current === controller)
        pendingCustomCraft.current = null
      if (applyingRequest.current === controller) applyingRequest.current = null
      setApplying((current) =>
        current?.controller === controller ? null : current,
      )
    }
  }
  async function confirmCustomChaos(
    action: ChaosRepeatAction,
    choice: CustomChaosChoice,
  ) {
    if (
      !initial.data ||
      !chaosContext ||
      specialRequest?.kind !== 'repeat' ||
      !isCurrentCraftContext(specialRequest.key) ||
      mutationLocked() ||
      filmState.blockedSaving
    )
      return
    const request = specialRequest
    const revision = draft.baseRevision
    const controller = new AbortController()
    applyingRequest.current = controller
    pendingCustomCraft.current = controller
    setApplying({ controller, revision })
    try {
      const applied = await applyCustomChaos(
        chaosContext,
        action,
        choice,
        initial.data,
        controller.signal,
      )
      if (
        controller.signal.aborted ||
        applyingRequest.current !== controller ||
        !isCurrentCraftContext(request.key) ||
        useItemDraft.getState().baseRevision !== revision
      )
        return
      pendingCustomCraft.current = null
      const next = recordCraft(
        filmState.history,
        chaosContext.state,
        applied.result,
        filmId(),
        initial.data.compatibilityId,
        applied.abyss ?? undefined,
      )
      currentFrame(next)!.customChaos = {
        removedSlotId: applied.removedSlotId,
        removed: applied.removedModifierId
          ? initial.data.modifiers[applied.removedModifierId]!
          : null,
        added: initial.data.modifiers[applied.modifierId]!,
        probability: applied.probability,
      }
      if (!(await saveFilms(next, revision, true))) throw Error('Save failed')
      client.setQueryData(workbenchKey, applied.result)
      draft.setActiveOmens(applied.result.remainingOmens, revision)
      setSpecialRequest(null)
      setSelected(null)
      setHeld(null)
      setPointer(null)
      setAnnouncement(
        t('craft.applied', { name: customChaosMessages(locale).title }),
      )
    } catch {
      if (!controller.signal.aborted)
        setRepeatError(customChaosMessages(locale).applyError)
    } finally {
      if (pendingCustomCraft.current === controller)
        pendingCustomCraft.current = null
      if (applyingRequest.current === controller) applyingRequest.current = null
      setApplying((current) =>
        current?.controller === controller ? null : current,
      )
    }
  }

  async function apply(
    repeat = false,
    socketSlot?: number,
    augmentId?: string,
    selectedMaterial: Selection | null = selected,
    repeatCondition?: ChaosRepeatCondition,
  ) {
    if (mutationLocked() || filmState.blockedSaving) return
    const selection = augmentId
      ? augmentMaterials.find((entry) => entry.id === augmentId)
      : selectedMaterial
    setFailedApplication(null)
    setRepeatNotice(null)
    const failApply = (message: string) => {
      setFailedApplication({ revision: draft.baseRevision, message })
      setAnnouncement(serviceText(message))
    }
    if (!selection) {
      failApply(t('notice.select_currency'))
      return
    }
    if (!canCraft) {
      if (rulesetStatus && rulesetStatus !== 'current') {
        failApply(t(`ruleset.${rulesetStatus}`))
        return
      }
      failApply(
        observedPreview
          ? t('notice.observed_item')
          : 'The item has not changed. Pasted items are display-only. Select the Solar Amulet base to explore probabilities.',
      )
      return
    }
    const isAugment = isSelectableAugment(selection.id)
    const action = workbenchCurrencyActions[selection.id]
    if (!action && !isBone(selection.id) && !isAugment) {
      failApply(t('notice.no_rule'))
      return
    }
    if (!initial.data) {
      failApply(t('notice.wait_catalog'))
      return
    }
    const repeatingChaos =
      repeatCondition !== undefined &&
      (action === 'CHAOS' ||
        action === 'GREATER_CHAOS' ||
        action === 'PERFECT_CHAOS')
    const controller = new AbortController()
    applyingRequest.current = controller
    setApplying({
      controller,
      revision: draft.baseRevision,
    })
    const revision = draft.baseRevision
    const state =
      restoredState ??
      workbench.data?.state ??
      mapping.data?.state ??
      concreteInitial(initial.data)
    const repeatContextCurrent = () =>
      !controller.signal.aborted &&
      applyingRequest.current === controller &&
      useItemDraft.getState().baseRevision === revision &&
      useItemDraft.getState().source === draft.source &&
      JSON.stringify(useItemDraft.getState().activeOmens) ===
        JSON.stringify(draft.activeOmens) &&
      getLocale() === locale &&
      client.getQueryData(initialKey) === initial.data &&
      isCurrentCraftContext(repeatContext) &&
      (restoredState !== undefined ||
        sameItemState(
          client.getQueryData<AppliedItem>(workbenchKey)?.state ??
            client.getQueryData<MappingResult>(mappingKey)?.state ??
            concreteInitial(initial.data!),
          state,
        ))
    try {
      if (repeatingChaos) {
        setRepeatError('')
        const abyssRepeat = Boolean(
          state.desecrated?.length || storedFrame?.abyss,
        )
        const dormant = abyssRepeat ? boneConsumedOmens(draft.activeOmens) : []
        const request: ChaosRepeatRequest = {
          requestId: crypto.randomUUID(),
          state: abyssRepeat
            ? {
                kind: 'ABYSS',
                abyss:
                  storedFrame?.abyss ?? abyssFromConcrete(state, initial.data),
              }
            : { kind: 'CONCRETE', item: state },
          action,
          activeOmens: abyssRepeat
            ? boneRemainingOmens(draft.activeOmens)
            : [...draft.activeOmens],
          ...repeatCondition,
          locale,
          maximumUses: chaosRepeatMaximumUsesLimit,
        }
        const history =
          filmState.revision === revision
            ? filmState.history
            : { ...filmState.history, active: null, cursor: 0 }
        const result = await applyChaosRepeat(
          request,
          initial.data,
          controller.signal,
        )
        if (
          !repeatContextCurrent() ||
          result.requestId !== request.requestId ||
          appliedRepeatRequests.current.has(request.requestId)
        )
          return
        if (result.kind === 'completed' || result.kind === 'partial') {
          let next: Films
          try {
            next = recordChaosRepeat(
              history,
              result.receipt,
              filmId(),
              initial.data,
            )
            if (next === history) throw new Error('Unverified receipt')
          } catch {
            const message = chaosRepeatResultMessage(locale, 'invalid')
            setRepeatError(message)
            failApply(message)
            return
          }
          appliedRepeatRequests.current.add(request.requestId)
          const saved = await saveFilms(next, revision)
          setSpecialRequest(null)
          if (!saved) return
          client.setQueryData(['crafting', 'chaos-repeat', revision], result)
          draft.setActiveOmens([...result.remainingOmens, ...dormant], revision)
          const matchKind = repeatCondition.targetModifierId
            ? 'optionMatch'
            : 'match'
          const kind =
            result.kind === 'partial'
              ? result.failure?.stage === 'STOP_SIGNAL'
                ? 'stopped'
                : 'partial'
              : result.termination === 'MATCH'
                ? matchKind
                : 'limit'
          const message = [
            chaosRepeatResultMessage(locale, kind, result.actualUses),
            result.lastRejection && customChaosMessages(locale).unavailable,
          ]
            .filter(Boolean)
            .join(' ')
          if (result.kind === 'partial') {
            setRepeatError(message)
            failApply(message)
          } else {
            setRepeatNotice({
              revision,
              film: next.active,
              cursor: next.cursor,
              kind: result.termination === 'MATCH' ? matchKind : 'limit',
              uses: result.actualUses,
            })
            setAnnouncement(message)
          }
          if (!repeat) {
            setSelected(null)
            setHeld(null)
            setPointer(null)
          }
        } else {
          const kind =
            result.kind === 'no-use'
              ? 'noUse'
              : result.kind === 'rejected'
                ? result.status === 429
                  ? 'busy'
                  : 'rejected'
                : result.kind === 'uncertain'
                  ? 'uncertain'
                  : 'invalid'
          const summary =
            result.kind === 'rejected' && result.patternError
              ? specialCraftMessages[locale].invalidPattern
              : result.kind === 'no-use' &&
                  result.failure?.stage === 'STOP_SIGNAL'
                ? chaosRepeatResultMessage(locale, 'stopped', 0)
                : chaosRepeatResultMessage(locale, kind)
          const message = [
            summary,
            result.kind === 'no-use' &&
              result.lastRejection &&
              customChaosMessages(locale).unavailable,
          ]
            .filter(Boolean)
            .join(' ')
          setRepeatError(message)
          failApply(message)
        }
        return
      }
      if (isBone(selection.id)) {
        const next = await applyBone(
          state,
          selection.id,
          '',
          '',
          draft.activeOmens,
          initial.data,
          controller.signal,
          boneText[locale][6],
          draft.activeOmens.includes('Omen_of_Putrefaction')
            ? [
                ...Array(boneCounts[0]).fill('PREFIX'),
                ...Array(boneCounts[1]).fill('SUFFIX'),
              ]
            : undefined,
        )
        if (
          controller.signal.aborted ||
          useItemDraft.getState().baseRevision !== revision
        )
          return
        const history =
          filmState.revision === revision
            ? filmState.history
            : { ...filmState.history, active: null, cursor: 0 }
        await saveFilms(
          recordAbyss(
            history,
            state,
            next,
            selection.id,
            filmId(),
            initial.data.rulesetIdentity,
            boneConsumedOmens(draft.activeOmens),
            initial.data.compatibilityId,
          ),
          revision,
        )
        draft.setActiveOmens(boneRemainingOmens(draft.activeOmens), revision)
        setAnnouncement(
          [
            t('craft.applied', { name: name(selection.id, selection.name) }),
            boneConsumedOmens(draft.activeOmens).length
              ? t('craft.consumed', {
                  names: boneConsumedOmens(draft.activeOmens)
                    .map((id) => name(id, id.replaceAll('_', ' ')))
                    .join(', '),
                })
              : '',
          ]
            .filter(Boolean)
            .join(' '),
        )
        setBoneCounts([0, 0])
        if (!repeat) {
          setSelected(null)
          setHeld(null)
          setPointer(null)
        }
        return
      }
      if (isAugment) {
        const slot =
          socketSlot ??
          Array.from({ length: state.augmentSockets ?? 0 }, (_, i) => i).find(
            (i) =>
              !(state.installedAugments ?? []).some((a) => a.slotIndex === i),
          )
        if (slot === undefined) throw new Error(socketText().unsupported)
        const result = await installAugment(
          state,
          slot,
          selection.id,
          initial.data.rulesetIdentity,
          controller.signal,
          initial.data.modifiers,
        )
        if (!repeatContextCurrent()) return
        result.remainingOmens = [...draft.activeOmens]
        const history =
          filmState.revision === revision
            ? filmState.history
            : { ...filmState.history, active: null, cursor: 0 }
        const next = recordCraft(
          history,
          state,
          result,
          filmId(),
          initial.data.compatibilityId,
          withSlotItemMetadata(
            resolveCraftingState(state, initial.data, storedFrame?.abyss).abyss,
            result.state,
          ),
        )
        if (!(await saveFilms(next, revision))) throw Error('Save failed')
        client.setQueryData(workbenchKey, result)
        setAnnouncement(augmentName(selection.id))
        setSelected(null)
        setHeld(null)
        setPointer(null)
        augmentFocusRevision.current = revision
        return
      }
      if (!action) throw new Error(t('notice.no_rule'))
      if (state.desecrated?.length || storedFrame?.abyss) {
        const source = resolveCraftingState(
          state,
          initial.data,
          storedFrame?.abyss,
        ).abyss!
        const result = await applyAbyssCurrency(
          source,
          action,
          draft.activeOmens,
          initial.data,
          controller.signal,
          t('notice.apply_error'),
        )
        if (
          controller.signal.aborted ||
          useItemDraft.getState().baseRevision !== revision ||
          useItemDraft.getState().source !== draft.source
        )
          return
        if (!result.applied) {
          failApply(abyssCurrencyReason(result.reason, locale))
          return
        }
        const history =
          filmState.revision === revision
            ? filmState.history
            : { ...filmState.history, active: null, cursor: 0 }
        await saveFilms(
          recordAbyss(
            history,
            state,
            result.state,
            action,
            filmId(),
            initial.data.rulesetIdentity,
            result.consumedOmens,
            initial.data.compatibilityId,
          ),
          revision,
        )
        draft.setActiveOmens(result.remainingOmens, revision)
        setAnnouncement(
          [
            t('craft.applied', { name: localizedAction(action) }),
            result.consumedOmens.length
              ? t('craft.consumed', {
                  names: result.consumedOmens
                    .map((id) => name(id, id.replaceAll('_', ' ')))
                    .join(', '),
                })
              : '',
          ]
            .filter(Boolean)
            .join(' '),
        )
        if (!repeat) {
          setSelected(null)
          setHeld(null)
          setPointer(null)
        }
        return
      }
      const result = await applyCurrency(
        state,
        action,
        initial.data.modifiers,
        controller.signal,
        draft.activeOmens,
        initial.data.rulesetIdentity,
      )
      if (
        controller.signal.aborted ||
        useItemDraft.getState().baseRevision !== revision ||
        useItemDraft.getState().source !== draft.source
      )
        return
      if (result.applied) {
        client.setQueryData(workbenchKey, result)
        const history =
          filmState.revision === revision
            ? filmState.history
            : { ...filmState.history, active: null, cursor: 0 }
        await saveFilms(
          recordCraft(
            history,
            state,
            result,
            filmId(),
            initial.data.compatibilityId,
          ),
          revision,
        )
        draft.setActiveOmens(result.remainingOmens, revision)
        setAnnouncement(
          [
            t('craft.applied', { name: localizedAction(action) }),
            result.consumedOmens.length
              ? t('craft.consumed', {
                  names: result.consumedOmens
                    .map((id) => name(id, id.replaceAll('_', ' ')))
                    .join(', '),
                })
              : '',
          ]
            .filter(Boolean)
            .join(' '),
        )
        if (!repeat) {
          setSelected(null)
          setHeld(null)
          setPointer(null)
        }
      } else
        failApply(
          result.reason === 'Crafted modifier limit reached.'
            ? craftedLimitMessages[locale]
            : translate('craft.blocked', { reason: result.reason ?? '' }, 'en'),
        )
    } catch (error) {
      if (
        !controller.signal.aborted &&
        (!repeatingChaos || repeatContextCurrent())
      ) {
        const message = repeatingChaos
          ? chaosRepeatResultMessage(locale, 'uncertain')
          : error instanceof Error
            ? error.message
            : t('notice.apply_error')
        if (repeatingChaos) setRepeatError(message)
        failApply(message)
      }
    } finally {
      if (applyingRequest.current === controller) {
        applyingRequest.current = null
        setApplying(null)
      }
    }
  }
  const [editorProblems, setEditorProblems] = useState<ItemTextProblem[]>([])
  const [editContext, setEditContext] = useState<string | null>(null)
  const composing = useRef(false)
  useEffect(() => () => editRequest.current?.abort(), [])
  async function applyItemText() {
    if (mutationLocked() || composing.current || !initial.data) return
    if (editContext !== textContext) {
      draft.resetText(generatedText ?? draft.currentText.text)
      setEditContext(textContext)
      setEditorProblems([])
      return
    }
    if (concrete && draft.text === generatedText) {
      closeInput()
      return
    }
    const request = new AbortController()
    editRequest.current = request
    setEditPending(true)
    setEditorProblems([])
    const text = draft.text
    const generation = inputRequestGeneration.current
    const requestLocale = getLocale()
    const history = filmState.history
    const revision = draft.baseRevision
    try {
      const result = await validateItemText({
        text,
        rulesetIdentity: initial.data.rulesetIdentity,
        signal: request.signal,
        ...(concrete ? { before: concrete } : {}),
        catalogFor: (base, level) =>
          client.fetchQuery({
            queryKey: ['crafting', 'initial', base, level, 'manual'],
            queryFn: () => loadInitial(level, request.signal, base, true),
            staleTime: 60_000,
          }),
      })
      if (
        request.signal.aborted ||
        getLocale() !== requestLocale ||
        generation !== inputRequestGeneration.current ||
        useItemDraft.getState().baseRevision !== revision ||
        useItemDraft.getState().text !== text ||
        inputFilm.current.history !== history
      )
        return
      if (!result.ok) {
        setEditorProblems(result.problems)
        return
      }
      if ('observed' in result) {
        client.setQueryData(['workbench', 'current-item'], result.observed)
        draft.setBase(result.observed.itemLevel ?? 82, result.base)
        draft.acceptText(text)
        setObservedPreview(result.observed)
        setSelected(null)
        setHeld(null)
        setInputOpen(false)
        restoreInputFocus.current = true
        return
      }
      const nextRevision = revision + 1
      if (
        !(await saveFilms(
          startFilm(
            history,
            result.state,
            filmId(),
            result.catalog.rulesetIdentity,
            text,
            result.compatibilityId,
          ),
          nextRevision,
          true,
        ))
      ) {
        setEditorProblems([{ code: 'notice.history_save' }])
        return
      }
      setObservedPreview(null)
      draft.setBase(result.state.itemLevel, result.base)
      draft.resetText(
        currentItemText(
          result.state,
          result.catalog.modifiers,
          baseTexts[result.base]!.split('\n').at(-1)!,
          baseClass(result.base),
          true,
        ),
      )
      setSelected(null)
      setHeld(null)
      setInputOpen(false)
      restoreInputFocus.current = true
    } catch {
      if (!request.signal.aborted)
        setEditorProblems([{ code: 'input.connection' }])
    } finally {
      if (editRequest.current === request) {
        editRequest.current = null
        setEditPending(false)
      }
    }
  }
  function invalidateInput() {
    inputRequestGeneration.current++
    editRequest.current?.abort()
    editRequest.current = null
    setEditPending(false)
    imported.invalidate()
  }
  function closeInput() {
    if (inputMutationLocked()) return
    invalidateInput()
    restoreInputFocus.current = true
    draft.resetText(generatedText ?? draft.currentText.text)
    setEditorProblems([])
    setInputOpen(false)
    ;(inputOpener.current ?? inputToggle.current)?.focus()
  }
  const item =
    observedPreview ?? (draft.source === 'text' ? imported.data : undefined)
  const displayedName =
    draft.source === 'base'
      ? name(baseSlugs[catalogBase], baseName)
      : (item?.displayName ?? 'Pasted item')
  const cursor = held ?? selected
  const concrete = observedPreview
    ? undefined
    : storedFrame
      ? restoredState
      : (workbench.data?.state ?? mapping.data?.state)
  const augmentReady = Boolean(
    !workbenchBusy &&
    canCraft &&
    concrete &&
    canInstallAugment(concrete, cursor?.id),
  )
  const stashBaseId =
    storedFrame?.state.baseItemId ??
    concrete?.baseItemId ??
    (draft.source === 'text' && importedBase
      ? initial.data?.state.baseItemId
      : undefined)
  const stashBaseActions =
    initial.data?.state.baseItemId === stashBaseId
      ? initial.data?.baseMaterialActions
      : undefined
  const generatedText = observedPreview
    ? observedPreview.text.originalText
    : initial.data
      ? tryCurrentItemText(
          concrete ?? concreteInitial(initial.data),
          initial.data.modifiers,
          baseName,
          baseClass(catalogBase),
          true,
        )
      : null
  const textContext = JSON.stringify([
    draft.baseRevision,
    filmState.history.active,
    filmState.history.cursor,
    concrete,
    initial.data?.rulesetIdentity,
  ])
  useEffect(() => {
    if (inputOpen || draft.textDirty || generatedText === null) return
    draft.syncText(generatedText)
  }, [inputOpen, draft, generatedText, textContext])
  const craftEvidence =
    storedFrame && initial.data
      ? verifiedFrameEvidence(
          storedFrame,
          initial.data,
          activeFilm?.frames[filmState.history.cursor - 1]?.state,
        )
      : workbench.data && sameItemState(concrete, workbench.data.state)
        ? workbench.data
        : undefined
  const evidenceInvalid =
    storedFrame?.evidence !== undefined && restoredValid && !craftEvidence
  const slotBaseItemId =
    concrete?.baseItemId ??
    (draft.source === 'base' || importedBase
      ? initial.data?.state.baseItemId
      : undefined)
  const removalCandidates =
    concrete && initial.data && !storedFrame?.abyss?.offer
      ? whittlingCandidates(concrete, initial.data.modifiers, draft.activeOmens)
      : undefined
  const lastAffected =
    restoredValid && initial.data
      ? lastCurrencyAffectedOptions(
          film,
          filmState.history.cursor,
          initial.data,
        )
      : undefined
  const defences =
    concrete && initial.data
      ? defenceDisplay(concrete, initial.data.modifiers, locale, bondedDisplay)
      : { properties: [], replacedSourceIndexes: new Set<number>() }
  const card =
    item && !concrete
      ? toItemCard(item)
      : concrete && initial.data
        ? {
            rarity: concrete.rarity,
            name: item?.displayName ?? baseName,
            base: baseName,
            itemClass: baseClass(catalogBase),
            itemLevel: concrete.itemLevel,
            properties: [
              ...basePropertyLines(catalogBase, locale)
                .filter(
                  (text, index) =>
                    !defences.replacedSourceIndexes.has(index) &&
                    !topBase(catalogBase)?.skillLines?.[locale]?.includes(text),
                )
                .map((text, i) => ({
                  id: 'source-property-' + i,
                  text,
                })),
              ...defences.properties,
              ...unidentifiedRuneEffects(concrete, initial.data!.modifiers),
              ...installedAugmentEffects(
                concrete,
                locale,
                bondedDisplay,
                initial.data!.modifiers,
              ).map((a) => ({
                id: `socket-effect-${a.slot}-${a.bonded ? 'bonded' : 'ordinary'}`,
                text: `${a.bonded ? bondedLabel[locale] : augmentName(a.id)}: ${a.text}`,
                kind: 'rune' as const,
              })),
              ...(catalogBase === 'belt'
                ? [
                    {
                      id: 'belt-charm',
                      text: t('base.charms'),
                    },
                  ]
                : []),
              ...(catalogBase === 'sceptre'
                ? [
                    {
                      id: 'base-spirit',
                      text: t('base.spirit'),
                    },
                    {
                      id: 'innate-skill',
                      text: t('base.skeletal_warrior'),
                    },
                  ]
                : []),
              ...(catalogBase === 'wand'
                ? [
                    {
                      id: 'innate-skill',
                      text: t('base.mana_drain'),
                    },
                  ]
                : []),
              ...(concrete.equipmentQuality == null
                ? []
                : [
                    {
                      id: 'equipment-quality',
                      text: t('quality.equipment', {
                        value: concrete.equipmentQuality,
                      }),
                    },
                  ]),
              ...sessionCatalystProperty(
                concrete,
                !!film &&
                  restoredValid &&
                  hasUnspecifiedQuality(film, filmState.history.cursor),
                locale,
              ),
              ...(catalogBase === 'stocky'
                ? [
                    {
                      id: 'augment-sockets',
                      text:
                        concrete.augmentSockets == null
                          ? t('base.sockets_unknown')
                          : t('base.sockets', {
                              value: concrete.augmentSockets,
                            }),
                    },
                  ]
                : []),
            ],
            requirements: topBase(catalogBase)
              ? [
                  {
                    id: 'base-requirements',
                    text: topBase(catalogBase)!.requirements[locale],
                  },
                ]
              : [],
            flags: concrete.conditions.includes('SANCTIFIED')
              ? [{ id: 'sanctified', text: 'SANCTIFIED' }]
              : [],
            modifiers: [...concrete.implicits, ...concrete.explicits]
              .map((m, i) => {
                const d = initial.data!.modifiers[m.modifierId]!
                const projection = catalystProjection(
                  d,
                  m.values,
                  concrete.catalystQuality,
                  concrete,
                )
                const displayedValues = concrete.conditions.includes(
                  'SANCTIFIED',
                )
                  ? preciseModifierProjection(
                      concrete,
                      d,
                      m,
                      i < concrete.implicits.length ? 'implicits' : 'explicits',
                    ).values
                  : projection.values
                const displayText = localizedModifierText(d, displayedValues)
                return {
                  id: m.modifierId,
                  lastCurrencyAffected:
                    lastAffected?.modifiers.has(m.modifierId) ?? false,
                  removalCandidate:
                    i >= concrete.implicits.length &&
                    (removalCandidates?.modifiers.includes(m.modifierId) ??
                      false),
                  text: showDetails ? localizedModifierText(d) : displayText,
                  fractured: 'fractured' in m && Boolean(m.fractured),
                  detail:
                    concrete.catalystQuality ||
                    projection.status === 'JEWEL_EFFECT_AND_QUALITY_PROVISIONAL'
                      ? t('quality.original_roll', {
                          roll: localizedModifierText(d, m.values),
                        })
                      : undefined,
                  ...stateModifierAffix(
                    concrete,
                    m,
                    d,
                    i < concrete.implicits.length,
                  ),
                }
              })
              .concat(
                baseSkillLines(catalogBase, locale).map((text, i) => ({
                  id: 'source-skill-' + i,
                  lastCurrencyAffected: false,
                  removalCandidate: false,
                  text,
                  fractured: false,
                  detail: undefined,
                  kind: 'implicit' as const,
                  affixType: undefined,
                  affixLabel: undefined,
                })),
              )
              .sort((a, b) => {
                const rank = (line: typeof a) =>
                  !showDetails && line.fractured
                    ? -1
                    : line.kind === 'implicit'
                      ? 0
                      : line.affixType === 'PREFIX'
                        ? 1
                        : 2
                return rank(a) - rank(b)
              }),
          }
        : null

  const feedbackContextKey = JSON.stringify([
    view,
    locale,
    draft.baseRevision,
    filmState.history.active,
    filmState.history.cursor,
    activeTab,
    draft.activeOmens,
    inputOpen,
  ])
  const revealLabel = `${abyssWorkbenchMessages[locale].desecration} ${abyssWorkbenchMessages[locale].reveal}`
  const workbenchCopy = specialCraftMessages[locale]
  const chaosContext =
    initial.data && specialRequest?.kind === 'repeat'
      ? {
          state:
            restoredState ??
            workbench.data?.state ??
            mapping.data?.state ??
            concreteInitial(initial.data),
          abyss: storedFrame?.abyss,
          activeOmens: draft.activeOmens,
        }
      : null
  const specialSlots = [
    {
      id: 'custom-exalt',
      name: customExaltMessages[locale].title,
      image: '/assets/currency/CurrencyAddModToRare.webp',
      mark: 'C',
      hint: workbenchCopy.exaltHint,
    },
    {
      id: 'chaos-repeat',
      name: customChaosMessages(locale).title,
      image: '/assets/currency/CurrencyRerollRare.webp',
      mark: 'C',
      hint: workbenchCopy.repeatHint,
    },
    {
      id: revealAction,
      name: revealLabel,
      image: '',
      hint: workbenchCopy.revealHint,
    },
  ]
  const specialHint = specialSlots.find((slot) => slot.id === selected?.id)
  const canApplyFromCard = Boolean(
    cursor &&
    !isSelectableAugment(cursor.id) &&
    canCraft &&
    !workbenchBusy &&
    (!film || filmState.history.cursor === film.frames.length - 1),
  )
  const page = (
    <main
      className={`craft-page ${view === 'support' ? 'craft-page--support' : 'craft-page--workbench'}`}
      onClickCapture={rememberFeedbackAnchor}
      onContextMenuCapture={rememberFeedbackAnchor}
      onDragStartCapture={rememberFeedbackAnchor}
      onDragEndCapture={() => {
        if (held?.category === 'Augments') {
          setHeld(null)
          setPointer(null)
        }
      }}
      onClick={(event) => {
        if (mutationLocked()) return
        const target = event.target as HTMLElement
        if (
          !target.closest(
            'button, input, label, dialog, a, .workbench-feedback-region',
          )
        ) {
          setSelected(null)
          setHeld(null)
          setPointer(null)
        }
      }}
      onPointerMove={(event) => {
        if (event.pointerType !== 'touch')
          setPointer({ x: event.clientX, y: event.clientY })
      }}
      onPointerLeave={() => setPointer(null)}
    >
      <SiteHeader
        navigation={
          <WorkspaceNavigation
            active={view}
            disabled={workbenchPending}
            onSelect={(tab) => {
              if (mutationLocked()) return
              if (tab === 'community') {
                navigate(workspacePath(tab))
                return
              }
              setView(tab)
              setLeftMenu(null)
              setHeld(null)
              setSelected(null)
              setPointer(null)
            }}
          />
        }
        languageControls={
          <fieldset
            className="chaos-repeat-language-lock"
            disabled={workbenchBusy}
            onClickCapture={(event) => {
              if (mutationLocked()) {
                event.preventDefault()
                event.stopPropagation()
              }
            }}
            onKeyDownCapture={(event) => {
              if (mutationLocked()) {
                event.preventDefault()
                event.stopPropagation()
              }
            }}
          >
            <LocaleSelector />
          </fieldset>
        }
      />

      {view === 'workbench' && (
        <nav
          className="mobile-workbench-jumps"
          aria-label={t('ui.crafting_workspace')}
        >
          {[
            ['.stash-canvas__upper', t('stash.Currency')],
            ['.bench-item-card', t('ui.item')],
            ['.wb-session-notation', sessionNotationMessages[locale].title],
          ].map(([selector, label]) => (
            <button
              key={selector}
              type="button"
              onClick={() =>
                document.querySelector(selector!)?.scrollIntoView({
                  block: 'start',
                  behavior: window.matchMedia(
                    '(prefers-reduced-motion: reduce)',
                  ).matches
                    ? 'instant'
                    : 'smooth',
                })
              }
            >
              {label}
            </button>
          ))}
        </nav>
      )}

      <div
        className="workbench-layout workspace-panel"
        id="workbench-panel-simulation"
        tabIndex={-1}
        role="tabpanel"
        aria-labelledby="workspace-workbench"
        hidden={view !== 'workbench'}
        onContextMenu={(event) => event.preventDefault()}
      >
        <div className="stash-panel">
          <div className="stash-board">
            <div className="stash-viewport">
              <div className="stash-canvas" aria-label={t('ui.currency_stash')}>
                <div className="workbench-settings-bar">
                  <div className="workbench-item-controls">
                    <button
                      type="button"
                      className="item-input-toggle"
                      disabled={workbenchBusy}
                      ref={baseAnchor}
                      aria-expanded={leftMenu === 'base'}
                      aria-controls="workbench-base-picker"
                      onClick={() => {
                        if (mutationLocked()) return
                        const nextBase =
                          supersededBases[catalogBase] ?? catalogBase
                        if (nextBase !== baseChoice) {
                          setBaseRarity(baseStartingRarity(nextBase))
                          setBaseAffixes([])
                        }
                        setBaseChoice(nextBase)
                        setLeftMenu(leftMenu === 'base' ? null : 'base')
                      }}
                    >
                      {t('ui.select_base')}
                    </button>
                    <button
                      type="button"
                      ref={inputToggle}
                      className="item-input-toggle"
                      disabled={
                        workbenchBusy || !initial.data || generatedText === null
                      }
                      aria-expanded={inputOpen}
                      aria-controls="item-input-panel"
                      onClick={(event) => {
                        if (mutationLocked()) return
                        inputOpener.current = event.currentTarget
                        if (inputOpen) {
                          closeInput()
                          return
                        }
                        invalidateInput()
                        draft.resetText(generatedText ?? draft.currentText.text)
                        setEditContext(textContext)
                        setEditorProblems([])
                        setInputOpen(true)
                      }}
                    >
                      {t('ui.edit_item')}
                    </button>
                    <button
                      type="button"
                      className="item-input-toggle"
                      disabled={workbenchBusy}
                      onClick={() => {
                        if (mutationLocked()) return
                        invalidateInput()
                        const next = supersededBases[catalogBase] ?? catalogBase
                        setBaseChoice(next)
                        setBaseRarity(baseStartingRarity(next))
                        setBaseLevel(String(catalogLevel))
                        setBaseAffixes([])
                        setLeftMenu('base')
                        setAnnouncement('')
                        setSelected(null)
                        setHeld(null)
                      }}
                    >
                      {t('ui.new_craft')}
                    </button>
                    <button
                      type="button"
                      className="item-input-toggle"
                      disabled={
                        workbenchBusy || !film || film.frames.length <= 1
                      }
                      onClick={async () => {
                        if (mutationLocked()) return
                        invalidateInput()
                        if (
                          await commitLibraryHistory(
                            resetCurrentFilm(filmState.history),
                          )
                        ) {
                          draft.setActiveOmens([])
                          setObservedPreview(null)
                          setSelected(null)
                          setHeld(null)
                          setAnnouncement('')
                        }
                      }}
                    >
                      {freshCraftMessages[locale].reset}
                    </button>
                  </div>
                  <div className="workbench-settings-bar__shortcuts">
                    <span>
                      <kbd>Q</kbd>, <kbd>E</kbd> · {workbenchCopy.changeStep}
                    </span>
                    <button
                      type="button"
                      className="item-input-toggle"
                      aria-label={`Alt · ${workbenchCopy.modifierRanges}`}
                      aria-pressed={showDetails}
                      disabled={workbenchBusy}
                      onClick={() => {
                        if (!mutationLocked())
                          setShowDetails((visible) => !visible)
                      }}
                    >
                      Alt
                    </button>
                  </div>
                </div>
                <div className="stash-canvas__content" ref={simulationCanvas}>
                  <div className="stash-canvas__upper">
                    <div className="currency-catalog">
                      {fixedCurrencies.map((currency) => {
                        const currencyName = name(
                          currency.id,
                          currencyNames[currency.id],
                        )
                        return (
                          <button
                            key={currency.id}
                            type="button"
                            className={`currency-slot ${selected?.id === currency.id ? 'is-selected' : ''}`}
                            style={
                              {
                                '--currency-x': currency.x,
                                left: `${currency.x / 9.35}%`,
                                top: `${currency.y / 5.5}%`,
                              } as React.CSSProperties
                            }
                            aria-label={currencyName}
                            aria-pressed={selected?.id === currency.id}
                            {...tooltipEvents(currency.id)}
                            disabled={workbenchBusy}
                            onContextMenu={(event) => {
                              event.preventDefault()
                              if (mutationLocked()) return
                              setPointer({
                                x: event.clientX,
                                y: event.clientY,
                              })
                              const resource = {
                                ...currency,
                                name: currencyNames[currency.id],
                              }
                              choose(resource)
                            }}
                            onClick={(event) => {
                              if (mutationLocked()) return
                              if (event.detail === 0) setPointer(null)
                              const resource = {
                                ...currency,
                                name: currencyNames[currency.id],
                              }
                              choose(resource)
                            }}
                          >
                            <CurrencyImage {...currency} name={currencyName} />
                            {currency.id.startsWith('Greater') && (
                              <span
                                className="currency-tier"
                                aria-hidden="true"
                              >
                                II
                              </span>
                            )}
                            {currency.id.startsWith('Perfect') && (
                              <span
                                className="currency-tier"
                                aria-hidden="true"
                              >
                                III
                              </span>
                            )}
                          </button>
                        )
                      })}
                    </div>
                  </div>
                  <div className="workbench-left-controls">
                    <div className="workbench-special-slots">
                      {specialSlots.map((slot) => (
                        <button
                          key={slot.id}
                          type="button"
                          className={`currency-slot ${selected?.id === slot.id ? 'is-selected' : ''}`}
                          aria-label={slot.name}
                          data-material-tooltip={slot.id}
                          aria-pressed={selected?.id === slot.id}
                          disabled={workbenchBusy}
                          onClick={() => {
                            if (mutationLocked()) return
                            setCustomExaltState(null)
                            setSelected(slot)
                            setHeld(null)
                            setPointer(null)
                            setFailedApplication(null)
                            setRepeatNotice(null)
                            setAnnouncement(
                              t('material.selected', { name: slot.name }),
                            )
                          }}
                        >
                          {slot.image ? (
                            <CurrencyImage {...slot} />
                          ) : (
                            <RevealIcon />
                          )}
                          {slot.mark && <b aria-hidden="true">{slot.mark}</b>}
                        </button>
                      ))}
                    </div>
                    <div className="workbench-craft-help workbench-feedback-region">
                      <FeedbackTooltipOutlet />
                    </div>
                  </div>
                  <div className="bench-item">
                    <div className="bench-item-top">
                      {storedFrame &&
                      rulesetStatus &&
                      rulesetStatus !== 'current' ? (
                        <div className="item-slot item-slot--preserved">
                          {initial.data &&
                          activeFilm &&
                          rulesetStatus !== 'inconsistent' ? (
                            <SessionContinuation
                              compact
                              initial={initial.data}
                              film={activeFilm}
                              frame={storedFrame}
                              disabled={
                                workbenchBusy || filmState.blockedSaving
                              }
                              onContinue={async (result) => {
                                if (
                                  mutationLocked() ||
                                  !result.compatible ||
                                  !result.state ||
                                  !result.compatibilityId
                                )
                                  return
                                const next = continueFilm(
                                  filmState.history,
                                  activeFilm,
                                  filmState.history.cursor,
                                  result.state,
                                  result.abyss,
                                  filmId(),
                                  initial.data!.rulesetIdentity,
                                  result.compatibilityId,
                                )
                                if (await commitLibraryHistory(next)) {
                                  setAnnouncement('')
                                  document
                                    .getElementById('workspace-workbench')
                                    ?.focus()
                                }
                              }}
                            />
                          ) : (
                            <p role="alert">{t(`ruleset.${rulesetStatus}`)}</p>
                          )}
                        </div>
                      ) : (
                        <button
                          className={`item-slot ${selected ? 'is-ready' : ''} ${augmentReady ? 'is-augment-ready' : ''}`}
                          type="button"
                          aria-label={t(
                            'ui.use_selected_currency_on_the_central_item',
                          )}
                          aria-description={displayedName}
                          disabled={workbenchBusy}
                          onClick={(event) => applySelection(event.shiftKey)}
                        >
                          <ItemSlotImage
                            baseItemId={slotBaseItemId ?? ''}
                            label={
                              slotBaseItemId
                                ? name(baseSlugs[catalogBase], baseName)
                                : displayedName
                            }
                          />
                        </button>
                      )}
                      <div className="bench-item-top__navigation wb-scrollbar">
                        <div className="bench-item-top__sockets">
                          {concrete?.augmentSockets != null &&
                            concrete.augmentSockets > 0 && (
                              <SocketAugmentSlots
                                key={
                                  held?.category === 'Augments'
                                    ? `drag:${held.id}`
                                    : 'selected'
                                }
                                item={concrete}
                                augmentId={cursor?.id}
                                draggedAugmentId={
                                  held?.category === 'Augments'
                                    ? held.id
                                    : undefined
                                }
                                ready={augmentReady}
                                onInstall={(slot, id) =>
                                  void apply(false, slot, id)
                                }
                              />
                            )}
                          {!concrete &&
                            storedFrame &&
                            !!storedFrame.state.augmentSockets && (
                              <RecordedSockets item={storedFrame.state} />
                            )}
                        </div>
                        <SessionStepControls
                          film={film}
                          cursor={filmState.history.cursor}
                          onNavigate={browse}
                          disabled={workbenchBusy}
                        />
                      </div>
                    </div>
                    <div
                      className={`bench-item-card wb-scrollbar${canApplyFromCard ? ' bench-item-card--applicable' : ''}`}
                      tabIndex={0}
                      role="region"
                      aria-label={t(
                        canApplyFromCard
                          ? 'ui.use_selected_currency_on_the_central_item'
                          : 'ui.item',
                      )}
                      onClick={(event) => {
                        const target = event.target
                        if (
                          !canApplyFromCard ||
                          event.defaultPrevented ||
                          !(target instanceof Element) ||
                          !target.closest('.item-card') ||
                          target.closest(
                            'button, a, input, select, textarea, label, summary, [role="button"], [role="link"]',
                          )
                        )
                          return
                        event.stopPropagation()
                        applySelection(event.shiftKey)
                      }}
                      onKeyDown={(event) => {
                        if (
                          canApplyFromCard &&
                          event.target === event.currentTarget &&
                          (event.key === 'Enter' || event.key === ' ')
                        ) {
                          event.preventDefault()
                          applySelection(event.shiftKey)
                        }
                      }}
                    >
                      <>
                        {observedPreview && (
                          <p role="status">{t('notice.observed_item')}</p>
                        )}
                        {!hasRecovery && filmState.error && (
                          <p role="alert">{uiText(filmState.error)}</p>
                        )}
                        {storedFrame &&
                          rulesetStatus === 'current' &&
                          initial.data &&
                          !restoredValid && (
                            <p role="alert">{t('notice.saved_catalog')}</p>
                          )}
                        {storedFrame && activeFilm && !restoredValid ? (
                          <HistoryCard
                            film={activeFilm}
                            frame={storedFrame}
                            showArtwork={false}
                          />
                        ) : card ? (
                          <ItemCard
                            item={{
                              ...card,
                              modifiers: [
                                ...card.modifiers,
                                ...(concrete?.desecrated ?? [])
                                  .filter((slot) => slot.modifierId === null)
                                  .map((slot) => ({
                                    id: slot.id,
                                    lastCurrencyAffected:
                                      lastAffected?.hiddenSlots.has(slot.id) ??
                                      false,
                                    removalCandidate:
                                      removalCandidates?.hiddenSlots.includes(
                                        slot.id,
                                      ) ?? false,
                                    text: abyssWorkbenchMessages[locale].hidden,
                                    kind: 'desecrated' as const,
                                    unrevealedDesecrated: true,
                                    affixType: slot.side,
                                  })),
                              ],
                            }}
                            showOriginalOrder={showDetails}
                            {...(concrete
                              ? { baseItemId: baseSlugs[catalogBase] }
                              : {})}
                          />
                        ) : (
                          <ItemCard
                            baseItemId={baseSlugs[catalogBase]}
                            item={{
                              rarity: baseStartingRarity(catalogBase),
                              name: baseName,
                              base: baseName,
                              itemClass: baseClass(catalogBase),
                              itemLevel: draft.baseItemLevel,
                              properties: [],
                              requirements: [],
                              modifiers:
                                catalogBase !== 'solar'
                                  ? []
                                  : [
                                      {
                                        id: 'spirit',
                                        text: '+15 to Spirit',
                                        kind: 'implicit',
                                      },
                                    ],
                              flags: [],
                            }}
                          />
                        )}
                      </>
                    </div>
                  </div>
                  <div className="workbench-stash-column">
                    <WorkbenchStash
                      tabs={
                        <>
                          <div
                            role="tablist"
                            aria-label={t('ui.material_stash_tabs')}
                            className="workbench-stash__nav"
                            aria-orientation="vertical"
                          >
                            {materialTabs.map((tab, index) => (
                              <button
                                key={tab.id}
                                type="button"
                                role="tab"
                                id={`tab-${tab.id}`}
                                aria-label={
                                  tab.id === 'Augments'
                                    ? socketText().tab
                                    : t(`stash.${tab.id}`)
                                }
                                aria-selected={activeTab === tab.id}
                                aria-controls="material-list"
                                tabIndex={activeTab === tab.id ? 0 : -1}
                                disabled={workbenchBusy}
                                onClick={() => {
                                  if (!mutationLocked()) setActiveTab(tab.id)
                                }}
                                onKeyDown={(event) => {
                                  if (mutationLocked()) return
                                  const next =
                                    event.key === 'ArrowDown' ||
                                    event.key === 'ArrowRight'
                                      ? (index + 1) % materialTabs.length
                                      : event.key === 'ArrowUp' ||
                                          event.key === 'ArrowLeft'
                                        ? (index + materialTabs.length - 1) %
                                          materialTabs.length
                                        : event.key === 'Home'
                                          ? 0
                                          : event.key === 'End'
                                            ? materialTabs.length - 1
                                            : null
                                  if (next === null) return
                                  event.preventDefault()
                                  const target = materialTabs[next]!
                                  setActiveTab(target.id)
                                  document
                                    .getElementById(`tab-${target.id}`)
                                    ?.focus()
                                }}
                              >
                                <img
                                  src={
                                    stashResources.find(
                                      (resource) =>
                                        resource.id ===
                                        categoryImageIds[tab.id],
                                    )!.image
                                  }
                                  alt=""
                                  draggable={false}
                                />
                              </button>
                            ))}
                          </div>
                        </>
                      }
                      fixedCurrencyIds={fixedCurrencies.map(
                        (currency) => currency.id,
                      )}
                      baseItemId={stashBaseId}
                      baseMaterialActions={stashBaseActions}
                      resources={stashResources}
                      excludedIds={excludedResourceIds}
                      activeTab={activeTab}
                      selectedId={selected?.id ?? null}
                      activeOmenIds={draft.activeOmens}
                      held={held}
                      disabled={workbenchBusy}
                      onActivateOmen={(resource) => toggleOmen(resource.id)}
                      onSelect={(resource, pointer) => {
                        if (mutationLocked()) return
                        setPointer(pointer ?? null)
                        choose(resource)
                      }}
                      onPickUp={(resource, pointer) => {
                        if (mutationLocked()) return
                        setFailedApplication(null)
                        setRepeatNotice(null)
                        setPointer(pointer ?? null)
                        setHeld(resource)
                        setSelected(null)
                        setAnnouncement(
                          t('material.selected', {
                            name: name(resource.id, resource.name),
                          }),
                        )
                      }}
                    />
                    <SessionNotation
                      film={film}
                      cursor={filmState.history.cursor}
                      resources={stashResources}
                      onNavigate={browse}
                      disabled={workbenchBusy}
                      onNewCraft={() => {
                        if (film && storedFrame)
                          void newCraftFromFrame(film, storedFrame)
                      }}
                      costSummary={
                        <>
                          <RouteChanceSummary film={film} />
                          <CraftingCostLine
                            film={film}
                            cursor={filmState.history.cursor}
                          />
                        </>
                      }
                    />
                    <div className="workbench-feedback-region wb-scrollbar">
                      {(applicationFailure || repeatSuccess) && (
                        <div
                          className="workbench-feedback-panel wb-scrollbar"
                          tabIndex={0}
                          role={applicationFailure ? 'alert' : 'status'}
                          aria-label={t('ui.crafting_notes')}
                        >
                          <p className="workbench-feedback">
                            {applicationFailure
                              ? serviceText(applicationFailure)
                              : repeatSuccess}
                          </p>
                        </div>
                      )}
                    </div>
                  </div>
                </div>
              </div>
              <div className="workbench-currency-controls">
                {selected &&
                  isBone(selected.id) &&
                  draft.activeOmens.includes('Omen_of_Putrefaction') && (
                    <fieldset disabled={workbenchBusy}>
                      <legend>{name(selected.id, selected.name)}</legend>
                      {draft.activeOmens.includes('Omen_of_Putrefaction') ? (
                        <div>
                          {(['PREFIX', 'SUFFIX'] as const).map(
                            (side, index) => (
                              <label key={side}>
                                {putrefactionText[locale][index + 1]}{' '}
                                <input
                                  type="number"
                                  min={0}
                                  max={3}
                                  step={1}
                                  value={boneCounts[index]}
                                  onChange={(event) => {
                                    if (mutationLocked()) return
                                    const value = event.target.valueAsNumber
                                    if (
                                      Number.isInteger(value) &&
                                      value >= 0 &&
                                      value <= 3
                                    )
                                      setBoneCounts((current) =>
                                        current.map((n, i) =>
                                          i === index ? value : n,
                                        ),
                                      )
                                  }}
                                />
                              </label>
                            ),
                          )}
                        </div>
                      ) : null}
                    </fieldset>
                  )}
              </div>
              <div className="workbench-input-status">
                {customExaltState === 'expired' && (
                  <p role="status">{customExaltMessages[locale].reselect}</p>
                )}
                {mapping.data?.issues.map((issue, index) => (
                  <p key={index}>
                    {' '}
                    {issue.lineNumber
                      ? `${t('ui.line')} ${issue.lineNumber}`
                      : t('ui.item')}
                    : <ServiceMessage text={issue.message} />
                  </p>
                ))}
                {initial.isError && (
                  <p role="alert">
                    {' '}
                    {t('ui.catalog_load_error')}{' '}
                    <button
                      type="button"
                      disabled={workbenchBusy}
                      onClick={() => {
                        if (!mutationLocked()) void initial.refetch()
                      }}
                    >
                      {t('ui.retry_catalog')}
                    </button>
                  </p>
                )}
                {evidenceInvalid && (
                  <p role="alert">{t('notice.saved_evidence')}</p>
                )}
              </div>
            </div>
            <div className="bench-lower">
              <ModifierPoolPanel
                key={`${draft.baseRevision}:${catalogBase}:${catalogLevel}:${initial.data?.rulesetIdentity ?? ''}`}
                catalog={
                  !imported.pending &&
                  (!storedFrame || restoredValid) &&
                  slotBaseItemId === initial.data?.state.baseItemId
                    ? initial.data
                    : undefined
                }
                baseName={
                  draft.source === 'base' || importedBase
                    ? name(baseSlugs[catalogBase], baseName)
                    : displayedName
                }
                itemLevel={catalogLevel}
                item={
                  (restoredValid || !storedFrame ? concrete : undefined) ??
                  (!storedFrame && initial.data
                    ? concreteInitial(initial.data)
                    : undefined)
                }
                loading={initial.isPending || imported.pending}
              />
            </div>
          </div>
          {leftMenu === 'base' && (
            <Suspense fallback={<span role="status">…</span>}>
              <WorkbenchBasePicker
                id="workbench-base-picker"
                onPlaceFavorite={(film) => {
                  if (mutationLocked()) return
                  invalidateInput()
                  void newCraftFromFrame(film, film.frames[0]!)
                  setLeftMenu(null)
                }}
                onSaveFavorite={(base, withAffixes = false) => {
                  if (mutationLocked()) return
                  void (async () => {
                    try {
                      const data = await client.fetchQuery({
                        queryKey: [
                          'crafting',
                          'initial',
                          base,
                          Number(baseLevel),
                          'manual',
                        ],
                        queryFn: ({ signal }) =>
                          loadInitial(Number(baseLevel), signal, base, true),
                        staleTime: 60_000,
                      })
                      const state =
                        withAffixes && base === baseChoice && setupItem
                          ? setupItem
                          : startingItem(data, baseStartingRarity(base), [])
                      if (!verifiedHistoryState(state, data))
                        throw Error('Invalid base')
                      saveBaseFavorite({
                        id: filmId(),
                        createdAt: new Date().toISOString(),
                        rulesetIdentity: data.rulesetIdentity,
                        ...(data.compatibilityId
                          ? { compatibilityId: data.compatibilityId }
                          : {}),
                        frames: [
                          {
                            state,
                            action: null,
                            rulesetIdentity: data.rulesetIdentity,
                          },
                        ],
                      })
                      setAnnouncement(baseFavoriteMessages[locale].saved)
                    } catch {
                      setAnnouncement(baseFavoriteMessages[locale].error)
                    }
                  })()
                }}
                anchor={baseAnchor}
                canvas={simulationCanvas}
                open={leftMenu === 'base'}
                onOpenChange={(open) => {
                  if (!mutationLocked()) setLeftMenu(open ? 'base' : null)
                }}
                value={baseChoice}
                onChange={(value) => {
                  if (!mutationLocked()) {
                    if (value !== baseChoice) {
                      setBaseRarity(baseStartingRarity(value))
                      setBaseAffixes([])
                    }
                    setBaseChoice(value)
                  }
                }}
                level={baseLevel}
                onLevelChange={(value) => {
                  if (!mutationLocked()) {
                    setBaseLevel(value)
                    setBaseAffixes([])
                  }
                }}
                disabled={workbenchBusy}
                selectedRarity={baseRarity}
                valid={
                  !!setupItem &&
                  !!setupInitial.data &&
                  verifiedHistoryState(setupItem, setupInitial.data)
                }
                setup={
                  setupItem && setupInitial.data
                    ? {
                        initial: setupInitial.data,
                        item: setupItem,
                        reference: setupReference.data,
                        affixes: baseAffixes,
                        onChange: setBaseAffixes,
                        disabled: workbenchBusy,
                      }
                    : undefined
                }
                extraControls={
                  <label htmlFor="base-rarity">
                    {t('ui.rarity')}
                    <select
                      id="base-rarity"
                      aria-label={t('ui.rarity')}
                      value={baseRarity}
                      disabled={
                        workbenchBusy ||
                        baseStartingRarity(baseChoice) === 'RARE'
                      }
                      onChange={(e) => {
                        if (!mutationLocked()) {
                          setBaseRarity(
                            e.target.value as 'NORMAL' | 'MAGIC' | 'RARE',
                          )
                          setBaseAffixes([])
                        }
                      }}
                    >
                      <option value="NORMAL">{t('ui.normal')}</option>
                      <option value="MAGIC">{t('ui.magic')}</option>
                      <option value="RARE">{t('ui.rare')}</option>
                    </select>
                  </label>
                }
                onPlace={() => {
                  if (mutationLocked()) return
                  invalidateInput()
                  void startBase(
                    Number(baseLevel),
                    baseChoice,
                    null,
                    baseRarity,
                    baseAffixes,
                  )
                  setSelected(null)
                  setLeftMenu(null)
                }}
              />
            </Suspense>
          )}
          <dialog
            ref={dialog}
            onCancel={(event) => {
              event.preventDefault()
              closeInput()
            }}
            onClick={(event) => {
              if (event.target === event.currentTarget) closeInput()
            }}
            id="item-input-panel"
            className="item-input-panel item-editor-dialog detail-body"
            aria-label={t('ui.edit_item')}
            aria-busy={editPending}
          >
            {inputOpen && (
              <ItemTextEditorContent
                value={draft.text}
                pending={editPending}
                disabled={inputBusy}
                problems={editorProblems}
                closeRef={inputClose}
                onClose={closeInput}
                onApply={() => void applyItemText()}
                onCompositionChange={(value) => {
                  composing.current = value
                }}
                onChange={(text) => {
                  if (inputMutationLocked()) return
                  invalidateInput()
                  draft.setText(text)
                  setEditorProblems([])
                }}
              />
            )}
          </dialog>
        </div>
      </div>
      <div
        id="workbench-panel-history"
        className="workspace-panel stash-panel wb-history-panel"
        role="tabpanel"
        aria-labelledby="workspace-history"
        hidden={view !== 'history'}
      >
        {(historyVisited || view === 'history') && (
          <Suspense fallback={<span role="status">…</span>}>
            <SessionHistoryWorkspace
              active={view === 'history'}
              history={filmState.history}
              onImport={async (document, recoveryOwner) => {
                if (mutationLocked() || filmState.blockedSaving) return null
                if (
                  recoveryOwner !== undefined &&
                  recoveryOwner !== accountScope()
                )
                  return null
                const added =
                  recoveryOwner === undefined
                    ? appendDocument(filmState.history, document)
                    : appendFilm(filmState.history, document.film)
                if (!(await commitLibraryHistory(added.history))) return null
                return added.id
              }}
              disabled={workbenchBusy || filmState.blockedSaving}
              error={
                !hasRecovery && filmState.error ? uiText(filmState.error) : ''
              }
              onNewCraft={(id) => {
                const selected = filmState.history.films.find(
                    (f) => f.id === id,
                  ),
                  frame = selected?.frames.at(-1)
                if (selected && frame) void newCraftFromFrame(selected, frame)
              }}
              onContinue={(id) => {
                if (mutationLocked()) return
                setObservedPreview(null)
                restoreFilm(id)
                setView('workbench')
                document.getElementById('workspace-workbench')?.focus()
              }}
              onRename={(id, title) =>
                commitLibraryHistory(
                  updateFilmMetadata(filmState.history, id, { title }),
                )
              }
              onFavoriteChange={(id, favorite) =>
                commitLibraryHistory(
                  updateFilmMetadata(filmState.history, id, { favorite }),
                )
              }
              onDelete={deleteSession}
              {...(lastDeletion
                ? {
                    undo: {
                      title: sessionTitle(lastDeletion.deletion.film, locale),
                      expiresAt: lastDeletion.expiresAt,
                      onUndo: undoSessionDeletion,
                    },
                  }
                : {})}
            />
          </Suspense>
        )}
      </div>
      <div
        id="panel-support"
        className="workspace-panel"
        role="tabpanel"
        aria-labelledby="workspace-support"
        hidden={view !== 'support'}
      >
        {(supportVisited || view === 'support') && (
          <Suspense fallback={<span role="status">…</span>}>
            <CraftSupport active={view === 'support'} />
          </Suspense>
        )}
      </div>
      <span className="sr-only" role="status">
        {imported.pending ? t('ui.analyzing_item') : announcement}
      </span>
      {view === 'workbench' && cursor && !inputOpen && !leftMenu && (
        <div className="mobile-craft-action">
          {cursor.image ? (
            <CurrencyImage {...cursor} name={name(cursor.id, cursor.name)} />
          ) : (
            <RevealIcon />
          )}
          <span>{name(cursor.id, cursor.name)}</span>
          <button
            type="button"
            disabled={workbenchBusy}
            aria-label={`${t('input.apply')}: ${name(cursor.id, cursor.name)}`}
            onClick={() => applySelection()}
          >
            {t('input.apply')}
          </button>
          <button
            type="button"
            disabled={workbenchBusy}
            aria-label={cancelSelection[locale]}
            onClick={() => {
              setSelected(null)
              setHeld(null)
              setPointer(null)
            }}
          >
            ×
          </button>
        </div>
      )}
      <SiteFooter />
      {customExaltRequest && initial.data && (
        <CustomExaltDialog
          context={customExaltRequest.context}
          initial={initial.data}
          busy={workbenchPending}
          error={customExaltError}
          onApply={(id, action) => void confirmCustomExalt(id, action)}
          onGradeChange={() => setCustomExaltError('')}
          onClose={() => {
            if (!mutationLocked()) setCustomExaltState(null)
          }}
        />
      )}
      {specialRequest?.kind === 'repeat' && initial.data && chaosContext && (
        <ChaosRepeatDialog
          busy={workbenchPending}
          error={repeatError}
          settings={repeatSettings}
          context={chaosContext}
          initial={initial.data}
          onChange={(settings) => {
            setRepeatSettings(settings)
            setRepeatError('')
          }}
          onClose={() => setSpecialRequest(null)}
          onChoose={(action, choice) => void confirmCustomChaos(action, choice)}
          onApply={(id, condition) => {
            if (!isCurrentCraftContext(specialRequest.key)) return
            const currency = currencies.find((currency) => currency.id === id)!
            void apply(
              false,
              undefined,
              undefined,
              { ...currency, name: currencyNames[id] },
              condition,
            )
          }}
        />
      )}
      {specialRequest?.kind === 'reveal' && (
        <CraftActionDialog
          label={revealLabel}
          busy={workbenchPending}
          onClose={() => setSpecialRequest(null)}
        >
          <h2>{revealLabel}</h2>
          {concrete?.rarity === 'RARE' &&
          concrete.desecrated?.some((slot) => slot.modifierId === null) &&
          initial.data &&
          restoredValid ? (
            <AbyssPanel
              key={JSON.stringify([concrete, storedFrame?.abyss])}
              source={concrete}
              localScenario={false}
              allowAdd={false}
              directSelection
              compact
              embedded={!!concrete.desecrated?.length}
              initial={initial.data}
              {...(storedFrame?.abyss
                ? { restoredState: storedFrame.abyss }
                : {})}
              externalBusy={
                applying !== null || imported.pending || filmState.blockedSaving
              }
              canMutate={() =>
                canMutateAbyss() && isCurrentCraftContext(specialRequest.key)
              }
              onBusyChange={handleAbyssBusy}
              onTransition={async (next, transition) => {
                if (
                  transition.operation !== 'select' ||
                  !canMutateAbyss() ||
                  !isCurrentCraftContext(specialRequest.key) ||
                  useItemDraft.getState().baseRevision !== draft.baseRevision
                )
                  return
                const saved = await saveFilms(
                  recordAbyss(
                    filmState.history,
                    concrete,
                    next,
                    revealAction,
                    filmId(),
                    initial.data!.rulesetIdentity,
                    [],
                    initial.data!.compatibilityId,
                  ),
                  draft.baseRevision,
                )
                if (saved) {
                  setSpecialRequest(null)
                  setSelected(null)
                }
              }}
            />
          ) : (
            <p>{specialCraftMessages[locale].noReveal}</p>
          )}
          <div className="custom-exalt-dialog__actions">
            <button
              type="button"
              disabled={workbenchPending}
              onClick={() => setSpecialRequest(null)}
            >
              {customExaltMessages[locale].cancel}
            </button>
          </div>
        </CraftActionDialog>
      )}
      <MaterialTooltip />
      {cursor &&
        pointer &&
        createPortal(
          <span
            className="currency-cursor"
            aria-hidden="true"
            style={{ left: pointer.x + 14, top: pointer.y + 14 }}
          >
            {cursor.image ? (
              <CurrencyImage key={cursor.id} {...cursor} />
            ) : (
              <RevealIcon />
            )}
          </span>,
          document.body,
        )}
    </main>
  )
  return (
    <CurrencyPriceContext.Provider value={market}>
      <FeedbackTooltipProvider
        enabled={view === 'workbench'}
        priorityMaterialId={cursor?.id ?? null}
        priorityAnchor={feedbackAnchor}
        priorityMaterialHint={
          specialHint && !customExaltRequest && !specialRequest
            ? { materialId: specialHint.id, text: specialHint.hint }
            : null
        }
        contextKey={feedbackContextKey}
        interactionLocked={workbenchBusy}
        isInteractionLocked={mutationLocked}
      >
        {page}
      </FeedbackTooltipProvider>
    </CurrencyPriceContext.Provider>
  )
}
