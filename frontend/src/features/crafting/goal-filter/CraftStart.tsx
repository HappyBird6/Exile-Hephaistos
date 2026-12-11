import release from '../releaseAvailability.json'
import { releaseMessages } from '../releaseMessages'
import { infuserSupportsBase } from '../qualityInfuser'
import { CraftingRules } from './CraftingRules'
import { augmentEffect } from '../socketAugments'
import {
  installedAugmentEffects,
  observedAugmentEffectRows,
} from '../augmentEffects'
import { supportLayoutMessages } from '../supportLayoutMessages'
import { resetMessages } from './resetMessages'
import { currentPresetGoal, type PresetEditor } from './supportPresetStorage'
import { accountScope } from '../../account/auth'
import {
  restoredStart,
  supportEditorStartKey,
  type SavedStart,
} from './savedStart'
import { readSupport, saveSupport } from '../method-search/supportStorage'
import { canonical } from '../path-tree/validation'
import { workspaceMessages } from '../method-search/workspaceMessages'
import { AcquisitionRouteResults } from '../method-search/AcquisitionRouteResults'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { ComponentType, ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { httpGoalFilterAdapter } from './api'
import { createStore } from 'zustand/vanilla'
import { useStore } from 'zustand'
import {
  augmentItemClass,
  baseIdForKey,
  basePolicy,
  baseSlugs,
} from '../baseRegistry'
import { runeEffectPending } from '../releaseGates'
import { startInventoryQuery, startInitialQuery } from './startCatalog'
import type { Initial } from '../craftingApi'
import { concreteInitial, mapSolarText } from '../workbenchApi'
import type { ConcreteItem } from '../workbenchApi'
import { checkSessionCompatibility } from '../workbenchReferenceApi'
import { qualityShape } from '../catalystQuality'
import { supportsConcreteStateShape } from '../workbenchStateShape'
import { parseItemText, maxItemTextBytes } from '../itemTextApi'
import { useDebouncedValue } from '../../../shared/useDebouncedValue'
import { ItemCard } from '../ItemCard'
import type { ItemCardData } from '../itemCardData'
import { toItemCard } from '../itemCardData'
import { ConnectedGoalFilter } from './ConnectedGoalFilter'
import type { SearchGoalSnapshot } from './ConnectedGoalFilter'
import { createCraftingRequest } from '../path-tree/request'
import type { CreateRequest } from '../path-tree'
import { loadProvenance } from '../basic-paths/api'
import { pathTreeMessages } from '../path-tree/messages'
import { StartModifierPicker } from './StartModifierPicker'
import { craftStartMessages } from './craftStartMessages'
import { startInputIssue, startInputMessages } from './startInputMessages'
import { reviewRuneText } from './reviewRuneText'
import { setupMessages } from './setupMessages'
import { modifierPickerMessages } from './modifierPickerMessages'
import { groupStartModifiers } from './modifierGroups'
import { levelMessages } from './levelMessages'
import { ModifierRow } from './ModifierRow'
import { localizedModifierText } from '../localizedModifiers'
import {
  mappedStartCard,
  startCard,
  startText,
  appendStartModifier,
  eligibleStartModifiers,
  startClassMatches,
  startItemIssues,
  startCapacity,
} from './startItem'
import './craft-start.css'
import { useI18n, uiText } from '../../../shared/i18n/i18n'

type Draft = {
  testQualityChoice: string | null
  abstractQuality40: boolean
  abstractQuality: number
  base: string
  text: string
  item: ConcreteItem | null
  rulesetIdentity: string | null
  textEditSource: NonNullable<SavedStart['textEditSource']> | null
  card: ItemCardData | null
  issue: string
  levelEdited: boolean
  started: boolean
  editing: boolean
  root: ItemCardData | null
  rootItem: ConcreteItem | null
  rootDefinitions: Initial['modifiers'] | null
  checking: boolean
  searchGoal: SearchGoalSnapshot | null
  searchRequest: CreateRequest | null
  searchIssue: boolean
}
const uncheckedTextIssue = 'Check the edited text before starting.'
const runeDraftKey = (text: string) => ['craftStart', 'rune-draft', text]
export function CraftStart({
  active,
  activeOmens = [],
  maxMillis = 2000,
  results: Results = AcquisitionRouteResults,
}: {
  active: boolean
  children?: ReactNode
  activeOmens?: string[]
  maxMillis?: number
  results?: ComponentType<{
    onRulesChanged?: () => void
    request: CreateRequest
    baseName: string
    definitions: Initial['modifiers']
    active: boolean
  }>
}) {
  const storagePrefix = 'support-test-'
  const { t, locale, name } = useI18n()
  const client = useQueryClient()
  const [presetFooter, setPresetFooter] = useState<HTMLElement | null>(null)
  const [reloadingCatalog, setReloadingCatalog] = useState(false)
  const [reloadFailed, setReloadFailed] = useState(false)
  const copy = craftStartMessages[locale]
  const inputCopy = startInputMessages[locale]
  const setup = setupMessages[locale]
  const levels = levelMessages[locale]
  const pickerCopy = modifierPickerMessages[locale]
  const [startStorageKey] = useState(supportEditorStartKey)
  const [editor] = useState(() =>
    createStore<Draft>(() => {
      const restored = restoredStart(startStorageKey)
      return {
        testQualityChoice: null,
        abstractQuality40: false,
        abstractQuality: 0,
        base: 'solar',
        text: '',
        item: null,
        rulesetIdentity: null,
        card: null,
        levelEdited: false,
        started: false,
        editing: true,
        root: null,
        rootItem: null,
        rootDefinitions: null,
        checking: false,
        searchGoal: null,
        searchRequest: null,
        searchIssue: false,
        ...restored,
        textEditSource: restored.textEditSource ?? null,
        issue: restored.textEditSource ? uncheckedTextIssue : '',
      }
    }),
  )
  const [draftOwner] = useState(accountScope)
  const draft = useStore(editor)
  const [settingsExpanded, setSettingsExpanded] = useState(
    () =>
      readSupport(
        storagePrefix + 'settings-expanded',
        (v): v is boolean => typeof v === 'boolean',
      ) ?? true,
  )
  const [storageFailed, setStorageFailed] = useState(false)
  const persist = useCallback(() => {
    const d = editor.getState()
    setStorageFailed(
      !saveSupport(
        startStorageKey,
        {
          base: d.base,
          testQualityChoice: d.testQualityChoice,
          text: d.text,
          item: d.item,
          rulesetIdentity: d.rulesetIdentity,
          textEditSource: d.textEditSource,
          abstractQuality40: d.abstractQuality40,
          abstractQuality: d.abstractQuality,
          editing: d.editing,
          started: d.started,
          levelEdited: d.levelEdited,
          searchRequest: d.searchRequest,
        },
        draftOwner,
      ),
    )
  }, [editor, startStorageKey, draftOwner])
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | undefined
    const flush = () => {
      clearTimeout(timer)
      timer = undefined
      persist()
    }
    const unsubscribe = editor.subscribe(() => {
      clearTimeout(timer)
      timer = setTimeout(flush, 150)
    })
    window.addEventListener('pagehide', flush)
    return () => {
      unsubscribe()
      if (timer !== undefined) flush()
      clearTimeout(timer)
      window.removeEventListener('pagehide', flush)
    }
  }, [editor, persist])
  const update = (value: Partial<Draft>) =>
    editor.setState({
      searchRequest: null,
      searchIssue: false,
      ...(value.item ? { textEditSource: null } : {}),
      ...(value.base !== undefined && value.base !== editor.getState().base
        ? { testQualityChoice: null, searchGoal: null }
        : {}),
      ...((value.base !== undefined && value.base !== editor.getState().base) ||
      value.item === null
        ? { abstractQuality40: false, abstractQuality: 0 }
        : {}),
      ...value,
    })
  const onSearchGoalChange = useCallback(
    (searchGoal: SearchGoalSnapshot) => {
      const d = editor.getState()
      const changed =
        d.searchRequest &&
        (searchGoal.ready || searchGoal.edited) &&
        canonical(d.searchRequest.goal) !== canonical(searchGoal.goal)
      editor.setState({
        searchGoal,
        ...(changed ? { searchRequest: null, searchIssue: false } : {}),
      })
    },
    [editor],
  )
  const qualityBase = draft.item?.baseItemId
  const supportsEquipmentQuality = Boolean(
    qualityBase && augmentEffect('Legacy_of_Serles_Grit', qualityBase),
  )
  const supportsQualityFifty = Boolean(
    qualityBase &&
    (supportsEquipmentQuality ||
      (basePolicy(qualityBase)?.maximumQualityBreach &&
        infuserSupportsBase('Vaal_Catalysing_Infuser', qualityBase))),
  )
  const testQuality = useMemo(
    () => ({
      equipment: supportsEquipmentQuality,
      allowFifty: supportsQualityFifty,
      choice: draft.testQualityChoice,
      change: (choice: string | null) =>
        editor.setState({
          testQualityChoice: choice,
          searchGoal: null,
          searchRequest: null,
          searchIssue: false,
        }),
    }),
    [
      draft.testQualityChoice,
      supportsEquipmentQuality,
      supportsQualityFifty,
      editor,
    ],
  )
  const request = useRef<AbortController | null>(null)
  const revision = useRef(0)
  const checking = draft.checking
  const setChecking = (checking: boolean) => editor.setState({ checking })
  const startButton = useRef<HTMLButtonElement>(null)
  const editButton = useRef<HTMLButtonElement>(null)
  const importButton = useRef<HTMLButtonElement>(null)
  const modifierRegion = useRef<HTMLDivElement>(null)
  const dialog = useRef<HTMLDialogElement>(null)
  const preview = useRef<HTMLDivElement>(null)
  const tree = useRef<HTMLElement>(null)
  const [importOpen, setImportOpen] = useState(false)
  function closeImport() {
    cancel()
    setImportOpen(false)
    dialog.current?.close()
    importButton.current?.focus()
  }
  const inventory = useQuery({ ...startInventoryQuery, enabled: active })
  const selectedBase = inventory.data?.bases.find(
    (base) => base[0] === draft.base,
  )
  const initial = useQuery({
    ...startInitialQuery(
      selectedBase?.[0] ?? 'solar',
      inventory.data?.generation ?? '',
    ),
    enabled: active && !!selectedBase,
  })
  const selected = useMemo(
    () =>
      selectedBase && initial.data
        ? { base: selectedBase, initial: initial.data }
        : undefined,
    [selectedBase, initial.data],
  )
  const currentRules =
    !initial.isError &&
    !!draft.rulesetIdentity &&
    draft.rulesetIdentity === selected?.initial.rulesetIdentity
  const textEditNeedsRefresh =
    !!draft.textEditSource &&
    !!inventory.data &&
    (draft.textEditSource.rulesetIdentity !==
      selected?.initial.rulesetIdentity ||
      draft.textEditSource.item.snapshotId !==
        selected?.initial.state.snapshotId ||
      draft.textEditSource.item.baseItemId !==
        selected?.initial.state.baseItemId)
  const settledText = useDebouncedValue(draft.text, 250)
  const { data: parsedRuneDraft } = useQuery({
    queryKey: runeDraftKey(settledText),
    queryFn: ({ signal }) => parseItemText(settledText, signal),
    enabled:
      active &&
      !checking &&
      !!draft.textEditSource?.reviewRuneText &&
      !!selected &&
      !textEditNeedsRefresh &&
      settledText === draft.text &&
      !!settledText.trim() &&
      new TextEncoder().encode(settledText).length <= maxItemTextBytes,
    retry: false,
    staleTime: Infinity,
    gcTime: 0,
  })
  const runeTextReview =
    draft.textEditSource?.reviewRuneText &&
    selected &&
    !textEditNeedsRefresh &&
    parsedRuneDraft?.text.originalText === draft.text
      ? reviewRuneText(
          parsedRuneDraft,
          installedAugmentEffects(
            draft.textEditSource.item,
            'en',
            false,
            selected.initial.modifiers,
          ).map(({ english }) => english),
          observedAugmentEffectRows(
            draft.textEditSource.item,
            selected.initial.modifiers,
          ),
        )
      : null
  const provenance = useQuery({
    queryKey: ['craftStart', 'provenance', draft.rulesetIdentity, draft.base],
    enabled: active && currentRules,
    queryFn: ({ signal }) =>
      loadProvenance(signal, selected?.initial.state.baseItemId),
    retry: false,
  })
  const currentProvenance =
    !provenance.isFetching &&
    !provenance.isError &&
    provenance.data?.rulesetIdentity === draft.rulesetIdentity
  const omenIdentity = JSON.stringify(activeOmens)
  useEffect(() => {
    const d = editor.getState()
    if (
      selected &&
      d.searchRequest &&
      d.searchRequest.start.provenance.rulesetIdentity !==
        selected.initial.rulesetIdentity
    )
      editor.setState({ searchRequest: null, searchIssue: true, editing: true })
  }, [selected, omenIdentity, editor])
  const cancel = useCallback(() => {
    setReloadingCatalog(false)
    revision.current++
    request.current?.abort()
    request.current = null
    editor.setState({ checking: false })
  }, [editor])
  function invalidateCalculation() {
    cancel()
    update({
      started: false,
      editing: true,
      root: null,
      rootItem: null,
      rootDefinitions: null,
    })
    persist()
  }
  async function reloadCatalog() {
    cancel()
    const version = revision.current
    const original = editor.getState()
    const source = original.textEditSource
    const controller = new AbortController()
    request.current = controller
    setReloadingCatalog(true)
    setReloadFailed(false)
    try {
      const fresh = await inventory.refetch()
      if (version !== revision.current) return
      if (fresh.isError || !fresh.data?.bases.length)
        throw new Error('Inventory unavailable')
      const base = fresh.data.bases.find(([key]) =>
        source
          ? baseIdForKey(key) === source.item.baseItemId
          : key === original.base,
      )
      if (!base) throw new Error('Selected base is no longer available')
      const entry = {
        base,
        initial: await client.fetchQuery(
          startInitialQuery(base[0], fresh.data.generation),
        ),
      }
      if (version !== revision.current) return
      if (!original.item && !source && original.text)
        throw new Error(
          'Existing text requires review before restoring its item',
        )
      const item = {
        ...concreteInitial(entry.initial),
        itemLevel:
          original.item?.itemLevel ??
          source?.item.itemLevel ??
          entry.initial.state.itemLevel,
      }
      const context = {
        snapshotId: item.snapshotId,
        baseItemId: item.baseItemId,
        itemLevel: item.itemLevel,
      }
      const catalog = await client.fetchQuery({
        queryKey: ['goalFilter', httpGoalFilterAdapter.id, 'catalog', context],
        queryFn: ({ signal }) => httpGoalFilterAdapter.catalog(context, signal),
        staleTime: 0,
        retry: false,
      })
      if (version !== revision.current) return
      const proof = await client.fetchQuery({
        queryKey: [
          'craftStart',
          'provenance',
          entry.initial.rulesetIdentity,
          entry.base[0],
        ],
        queryFn: ({ signal }) => loadProvenance(signal, item.baseItemId),
        staleTime: 0,
        retry: false,
      })
      if (
        proof.rulesetIdentity !== entry.initial.rulesetIdentity ||
        catalog.context.snapshotId !== item.snapshotId ||
        catalog.context.baseItemId !== item.baseItemId ||
        catalog.context.itemLevel !== item.itemLevel
      )
        throw new Error('Rules changed during recovery')
      if (version !== revision.current) return
      if (source) {
        const restored = await checkSessionCompatibility(
          entry.initial,
          source.item,
          undefined,
          undefined,
          controller.signal,
        )
        if (version !== revision.current) return
        if (
          !restored.compatible ||
          !restored.state ||
          startItemIssues(entry.initial, restored.state).length
        )
          throw new Error(
            'Existing input needs explicit review against the refreshed catalog',
          )
        update({
          base: entry.base[0],
          textEditSource: {
            item: restored.state,
            rulesetIdentity: entry.initial.rulesetIdentity,
            ...(source.reviewRuneText ||
            (restored.state.installedAugments?.length &&
              (source.rulesetIdentity !== entry.initial.rulesetIdentity ||
                source.item.snapshotId !== restored.state.snapshotId))
              ? { reviewRuneText: true }
              : {}),
          },
          card: null,
          issue: uncheckedTextIssue,
          started: false,
          editing: true,
        })
        persist()
        return
      }
      if (
        original.item &&
        (original.base !== entry.base[0] ||
          startItemIssues(entry.initial, original.item).length)
      ) {
        throw new Error(
          'Existing input needs explicit review against the refreshed catalog',
        )
      }
      // Keep all user input and do not start a calculation as a side effect.
      const retained = original.item ?? item
      update({
        base: entry.base[0],
        item: retained,
        rulesetIdentity: entry.initial.rulesetIdentity,
        card: startCard(entry.base, retained, entry.initial.modifiers),
        text: original.item
          ? original.text
          : startText(entry.base, retained, entry.initial.modifiers),
        issue: '',
        started: false,
        editing: true,
      })
      persist()
    } catch {
      if (version === revision.current) setReloadFailed(true)
    } finally {
      if (request.current === controller) request.current = null
      if (version === revision.current) setReloadingCatalog(false)
    }
  }
  const restorePresetStart: PresetEditor['restore'] = async (
    preset,
    applyGoal,
  ) => {
    const { start } = preset
    const base = inventory.data?.bases.find((b) => b[0] === start.base)
    if (!base || !inventory.data) throw new Error('Unavailable base')
    const version = revision.current
    const owner = accountScope()
    const previous = editor.getState()
    const { snapshotId, baseItemId, itemLevel } = start.item
    const context = { snapshotId, baseItemId, itemLevel }
    const [initial, catalog] = await Promise.all([
      client.fetchQuery(startInitialQuery(base[0], inventory.data.generation)),
      client.fetchQuery({
        queryKey: ['goalFilter', httpGoalFilterAdapter.id, 'catalog', context],
        queryFn: ({ signal }) => httpGoalFilterAdapter.catalog(context, signal),
        staleTime: 0,
        retry: false,
      }),
    ])
    const current = editor.getState()
    if (
      version !== revision.current ||
      current.item !== previous.item ||
      current.searchRequest !== previous.searchRequest ||
      current.testQualityChoice !== previous.testQualityChoice ||
      owner !== accountScope() ||
      startItemIssues(initial, start.item).length
    )
      throw new Error('Unavailable preset')
    const restoredGoal = currentPresetGoal(preset, catalog, locale)
    const card = startCard(base, start.item, initial.modifiers)
    applyGoal(restoredGoal)
    cancel()
    update({
      base: start.base,
      item: start.item,
      text: start.text,
      levelEdited: start.levelEdited,
      rulesetIdentity: initial.rulesetIdentity,
      testQualityChoice: start.testQualityChoice,
      card,
      issue: '',
      started: false,
      editing: true,
      root: null,
      rootItem: null,
      rootDefinitions: null,
      searchGoal: null,
      abstractQuality40: false,
      abstractQuality: 0,
    })
    persist()
  }

  function resetStart() {
    if (!selected) return
    const item = {
      ...concreteInitial(selected.initial),
      itemLevel: draft.item?.itemLevel ?? selected.initial.state.itemLevel,
    }
    invalidateCalculation()
    update({
      item,
      rulesetIdentity: selected.initial.rulesetIdentity,
      abstractQuality40: false,
      abstractQuality: 0,
      text: startText(selected.base, item, selected.initial.modifiers),
      card: startCard(selected.base, item, selected.initial.modifiers),
      issue: '',
    })
    persist()
  }
  function selectBase(key: string) {
    const base = inventory.data?.bases.find((base) => base[0] === key)
    if (!base) return
    cancel()
    const cached = client.getQueryData(
      startInitialQuery(base[0], inventory.data!.generation).queryKey,
    )
    const item = cached ? concreteInitial(cached) : null
    update({
      base: key,
      levelEdited: false,
      item,
      textEditSource: null,
      rulesetIdentity: cached?.rulesetIdentity ?? null,
      text: cached && item ? startText(base, item, cached.modifiers) : '',
      card: cached && item ? startCard(base, item, cached.modifiers) : null,
      issue: '',
    })
  }
  useEffect(() => {
    const d = editor.getState()
    if (
      selected &&
      d.base === selected.base[0] &&
      !d.text &&
      !d.item &&
      !d.textEditSource
    ) {
      const item = concreteInitial(selected.initial)
      editor.setState({
        item,
        rulesetIdentity: selected.initial.rulesetIdentity,
        text: startText(selected.base, item, selected.initial.modifiers),
        card: startCard(selected.base, item, selected.initial.modifiers),
      })
    }
  }, [selected, editor])
  useEffect(() => {
    const d = editor.getState()
    if (!selected || !d.item) return
    if (!d.card || (d.searchRequest && !d.rootDefinitions)) {
      const rawRoot = d.searchRequest?.start.item
      if (
        rawRoot &&
        (!qualityShape(rawRoot.catalystQuality) ||
          !supportsConcreteStateShape(rawRoot))
      )
        return
      const rootItem = rawRoot as ConcreteItem | undefined
      editor.setState({
        card: startCard(selected.base, d.item, selected.initial.modifiers),
        ...(rootItem
          ? {
              root: startCard(
                selected.base,
                rootItem,
                selected.initial.modifiers,
              ),
              rootItem,
              rootDefinitions: selected.initial.modifiers,
            }
          : {}),
      })
    }
  }, [selected, editor])
  useEffect(
    () => () => {
      revision.current++
      request.current?.abort()
    },
    [],
  )
  useEffect(() => {
    if (!active) {
      cancel()
      dialog.current?.close()
    }
  }, [active, cancel])
  async function checkText(text: string) {
    const { item, rulesetIdentity, textEditSource } = editor.getState()
    const source =
      item && rulesetIdentity ? { item, rulesetIdentity } : textEditSource
    cancel()
    const version = revision.current
    const controller = new AbortController()
    request.current = controller
    setChecking(true)
    try {
      if (new TextEncoder().encode(text).length > maxItemTextBytes)
        throw new Error('Item text exceeds 16 KiB. Your text is preserved.')
      const parsed =
        parsedRuneDraft?.text.originalText === text
          ? parsedRuneDraft
          : await parseItemText(text, controller.signal)
      if (controller.signal.aborted || version !== revision.current) return
      if (source?.item.installedAugments?.length)
        client.setQueryData(runeDraftKey(text), parsed)
      const base = inventory.data?.bases.find(
        (base) =>
          base[2] === (parsed.displayBase ?? parsed.displayName) &&
          startClassMatches(base[1], parsed.itemClass),
      )
      const entry = base
        ? {
            base,
            initial: await client.fetchQuery(
              startInitialQuery(base[0], inventory.data!.generation),
            ),
          }
        : undefined
      if (controller.signal.aborted || version !== revision.current) return
      const parsedCard = toItemCard(parsed)
      const protectedEdit =
        source?.item.baseItemId === entry?.initial.state.baseItemId &&
        Boolean(
          source?.item.installedAugments?.length ||
          source?.item.desecrated?.length,
        )
      update({
        card: protectedEdit ? null : parsedCard,
        item: null,
        rulesetIdentity: null,
        textEditSource: source,
        base: entry?.base[0] ?? '',
        issue: '',
      })
      if (!entry)
        throw new Error(
          'Unknown or unsupported base. Select a supported base or keep editing this text.',
        )
      const before =
        source?.rulesetIdentity === entry.initial.rulesetIdentity &&
        !startItemIssues(entry.initial, source.item).length
          ? source.item
          : undefined
      if (protectedEdit && !before)
        throw new Error(t('ruleset.request_changed'))
      if (
        before &&
        text === startText(entry.base, before, entry.initial.modifiers)
      ) {
        update({
          item: before,
          rulesetIdentity: entry.initial.rulesetIdentity,
          card: startCard(entry.base, before, entry.initial.modifiers),
        })
      } else {
        const result = await mapSolarText(
          text,
          controller.signal,
          entry.initial.modifiers,
          entry.initial.rulesetIdentity,
          protectedEdit ? before : undefined,
        )
        if (controller.signal.aborted || version !== revision.current) return
        if (
          !result.mapped ||
          !result.state ||
          result.state.baseItemId !== entry.initial.state.baseItemId ||
          result.state.snapshotId !== entry.initial.state.snapshotId
        ) {
          if (protectedEdit && before?.installedAugments?.length) {
            editor.setState({
              textEditSource: {
                item: before,
                rulesetIdentity: entry.initial.rulesetIdentity,
                reviewRuneText: true,
              },
            })
          }
          throw new Error(
            result.issues
              .map((i) => `Line ${i.lineNumber}: ${i.message}`)
              .join(' ') ||
              'The item could not be verified against the selected base catalog.',
          )
        }
        update({
          item: result.state,
          card: mappedStartCard(
            parsedCard,
            result.state,
            entry.initial.modifiers,
          ),
          levelEdited: false,
          rulesetIdentity: entry.initial.rulesetIdentity,
        })
      }
    } catch (error) {
      if (!controller.signal.aborted && version === revision.current)
        update({
          item: null,
          rulesetIdentity: null,
          textEditSource: editor.getState().textEditSource ?? source,
          issue:
            error instanceof Error
              ? error.message
              : 'Item check failed. Your text is preserved.',
        })
    } finally {
      if (request.current === controller) {
        request.current = null
        setChecking(false)
      }
    }
  }
  function editText(text: string, importing = false) {
    cancel()
    const { item, rulesetIdentity, textEditSource } = editor.getState()
    update({
      text,
      item: null,
      rulesetIdentity: null,
      textEditSource: importing
        ? null
        : item && rulesetIdentity
          ? { item, rulesetIdentity }
          : textEditSource,
      card: null,
      issue: uncheckedTextIssue,
    })
  }
  function addModifier(id: string) {
    if (!currentRules || !selected || !draft.item) return
    const definition = eligibleStartModifiers(
      selected.initial,
      draft.item,
    ).find((m) => m.id === id)
    if (!definition?.stats) return
    const item = appendStartModifier(draft.item, definition)
    update({
      item,
      card: startCard(selected.base, item, selected.initial.modifiers),
      text: startText(selected.base, item, selected.initial.modifiers),
      issue: '',
    })
  }
  function saveItem(item: ConcreteItem) {
    if (!selected) return
    cancel()
    update({
      item,
      issue: '',
      card: startCard(selected.base, item, selected.initial.modifiers),
      text: startText(selected.base, item, selected.initial.modifiers),
    })
  }
  const levelConflict =
    draft.levelEdited &&
    !!draft.item?.explicits.some(
      (m) =>
        (selected?.initial.modifiers[m.modifierId]?.requiredItemLevel ?? 1) >
        draft.item!.itemLevel,
    )
  const context = draft.item ?? selected?.initial.state
  const stateIssues =
    selected && draft.item ? startItemIssues(selected.initial, draft.item) : []
  const startItemClass = draft.item
    ? augmentItemClass(draft.item.baseItemId)
    : ''
  const pendingRune = draft.item?.installedAugments?.some((augment) =>
    runeEffectPending(augment.augmentId, startItemClass),
  )
  const pendingPool =
    draft.item && release.pendingPoolBaseIds.includes(draft.item.baseItemId)
  const availableModifiers =
    selected && draft.item
      ? eligibleStartModifiers(selected.initial, draft.item)
      : []
  function displayCard(
    card: ItemCardData,
    item: ConcreteItem | null,
    definitions: Initial['modifiers'] | undefined | null,
  ) {
    return {
      ...card,
      itemClass:
        card.itemClass === 'Amulets'
          ? uiText('Amulet', locale)
          : card.itemClass,
      modifiers: [
        ...card.modifiers.map((line) => {
          const modifier =
            item &&
            [...item.implicits, ...item.explicits].find(
              (m) => m.modifierId === line.id,
            )
          const definition = definitions?.[line.id]
          return modifier && definition
            ? {
                ...line,
                text: localizedModifierText(
                  definition,
                  modifier.values,
                  locale,
                ),
              }
            : line
        }),
        ...(!item || card.modifiers.some((line) => line.kind === 'rune')
          ? []
          : installedAugmentEffects(item, locale, false, definitions ?? {}).map(
              (effect) => ({
                id: `socket-${effect.slot}-${effect.bonded}`,
                kind: 'rune' as const,
                text: effect.text,
              }),
            )),
      ],
    }
  }
  const reloadControl = (
    <button
      type="button"
      disabled={reloadingCatalog}
      onClick={() => void reloadCatalog()}
    >
      {supportLayoutMessages[locale].reload}
    </button>
  )
  return (
    <>
      <section className="craft-start" aria-label={copy.setup}>
        {storageFailed && (
          <p role="status">{workspaceMessages[locale].storage}</p>
        )}
        <section className="craft-start-target">
          <button
            className="craft-start-disclosure"
            aria-expanded={settingsExpanded}
            aria-controls="craft-start-settings"
            ref={editButton}
            onClick={() => {
              setSettingsExpanded(!settingsExpanded)
              saveSupport(
                storagePrefix + 'settings-expanded',
                !settingsExpanded,
                draftOwner,
              )
            }}
          >
            <span>
              {settingsExpanded ? '▾' : '▸'} {copy.setup}
            </span>
            <span>{settingsExpanded ? copy.hide : copy.edit}</span>
          </button>
          <div id="craft-start-settings" hidden={!settingsExpanded}>
            {draft.item && !currentRules && !initial.isFetching && (
              <p role="alert">{t('ruleset.request_changed')}</p>
            )}
            {reloadFailed && !importOpen && (
              <p role="alert">{copy.loadError}</p>
            )}
            {reloadingCatalog && <p role="status">{copy.loading}</p>}
            {inventory.isError && (
              <p role="alert">
                {copy.loadError}{' '}
                <button onClick={() => void inventory.refetch()}>
                  {copy.retry}
                </button>
              </p>
            )}
            {initial.isError && !inventory.isError && (
              <p role="alert">
                {copy.loadError}{' '}
                <button onClick={() => void initial.refetch()}>
                  {copy.retry}
                </button>
              </p>
            )}
            {(inventory.isLoading || initial.isLoading) && (
              <p role="status">{copy.loading}</p>
            )}
            {provenance.isError && (
              <p role="alert">
                {pathTreeMessages[locale].error}{' '}
                <button onClick={() => void provenance.refetch()}>
                  {copy.retry}
                </button>
              </p>
            )}
            {((provenance.data &&
              !currentProvenance &&
              !provenance.isFetching) ||
              (draft.searchGoal?.catalogVersion &&
                draft.searchGoal.catalogVersion !==
                  draft.searchGoal.goal.catalogVersion)) && (
              <p role="status">{pathTreeMessages[locale].changed}</p>
            )}
            <div className="craft-start-workspace">
              <section className="craft-start-editor" aria-label={copy.editor}>
                <header className="support-section-heading">
                  <h3>{supportLayoutMessages[locale].start}</h3>{' '}
                  <button
                    disabled={!selected}
                    aria-label={resetMessages[locale].start}
                    title={resetMessages[locale].startHelp}
                    onClick={resetStart}
                  >
                    {supportLayoutMessages[locale].reset}
                  </button>
                </header>
                {((!importOpen && (reloadFailed || textEditNeedsRefresh)) ||
                  (draft.item && !currentRules) ||
                  (provenance.data && !currentProvenance) ||
                  (draft.searchGoal &&
                    draft.searchGoal.catalogVersion !==
                      draft.searchGoal.goal.catalogVersion)) &&
                  reloadControl}
                <div className="craft-start-base-selects">
                  <label>
                    {copy.type}
                    <select
                      aria-label={copy.typeLabel}
                      value={selectedBase?.[1] ?? ''}
                      onChange={(e) => {
                        const base = inventory.data?.bases.find(
                          (base) => base[1] === e.target.value,
                        )
                        if (base) selectBase(base[0])
                      }}
                    >
                      {!selectedBase && (
                        <option value="">{copy.selectType}</option>
                      )}
                      {[
                        ...new Set(
                          inventory.data?.bases.map((base) => base[1]),
                        ),
                      ].map((type) => (
                        <option key={type} value={type}>
                          {uiText(type === 'Amulets' ? 'Amulet' : type, locale)}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    {copy.base}
                    <select
                      aria-label={copy.baseLabel}
                      value={draft.base}
                      onChange={(e) => selectBase(e.target.value)}
                    >
                      {!selectedBase && (
                        <option value="">{copy.unverified}</option>
                      )}
                      {inventory.data?.bases
                        ?.filter(
                          (base) =>
                            !selectedBase || base[1] === selectedBase[1],
                        )
                        .map((base) => (
                          <option key={base[0]} value={base[0]}>
                            {name(baseSlugs[base[0]], base[2])}
                          </option>
                        ))}
                    </select>
                  </label>
                </div>
                <div className="craft-start-level-rarity">
                  <label>
                    {setup.rarity}
                    <select
                      value={draft.item?.rarity ?? ''}
                      disabled={!currentRules || !selected || !draft.item}
                      onChange={(event) => {
                        if (!selected || !draft.item || !currentRules) return
                        const rarity = event.target.value
                        if (
                          rarity !== 'NORMAL' &&
                          rarity !== 'MAGIC' &&
                          rarity !== 'RARE'
                        )
                          return
                        const item: ConcreteItem = { ...draft.item, rarity }
                        if (startItemIssues(selected.initial, item).length)
                          return
                        cancel()
                        update({
                          item,
                          issue: '',
                          text: startText(
                            selected.base,
                            item,
                            selected.initial.modifiers,
                          ),
                          card: startCard(
                            selected.base,
                            item,
                            selected.initial.modifiers,
                          ),
                        })
                      }}
                    >
                      {!draft.item && (
                        <option value="">{copy.unverified}</option>
                      )}
                      {(['NORMAL', 'MAGIC', 'RARE'] as const).map((rarity) => (
                        <option
                          key={rarity}
                          value={rarity}
                          disabled={
                            !!selected &&
                            !!draft.item &&
                            startItemIssues(selected.initial, {
                              ...draft.item,
                              rarity,
                            }).length > 0
                          }
                        >
                          {rarity === 'NORMAL'
                            ? setup.normal
                            : rarity === 'MAGIC'
                              ? setup.magic
                              : setup.rare}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    {levels.label}
                    <input
                      type="number"
                      min={1}
                      max={100}
                      value={draft.item?.itemLevel ?? ''}
                      disabled={!draft.item || !currentRules}
                      onChange={(event) => {
                        if (!draft.item) return
                        const value = Number(event.target.value)
                        if (
                          !Number.isInteger(value) ||
                          value < 1 ||
                          value > 100
                        ) {
                          update({
                            issue:
                              'Item level must be an integer from 1 to 100.',
                          })
                          return
                        }
                        update({ levelEdited: true })
                        saveItem({ ...draft.item, itemLevel: value })
                      }}
                    />
                  </label>
                </div>
                {levelConflict && <p role="alert">{levels.conflict}</p>}
                <dialog
                  ref={dialog}
                  aria-label={copy.import}
                  onClose={(event) => {
                    if (!event.currentTarget.open) setImportOpen(false)
                  }}
                  onKeyDown={(event) => {
                    if (event.key === 'Escape') event.stopPropagation()
                  }}
                  onCancel={(event) => {
                    event.preventDefault()
                    closeImport()
                  }}
                >
                  <label>
                    {copy.text}
                    <textarea
                      aria-label={copy.textLabel}
                      spellCheck={false}
                      value={draft.text}
                      onChange={(e) => editText(e.target.value)}
                      onPaste={(e) => {
                        const text = e.clipboardData.getData('text')
                        if (text) {
                          e.preventDefault()
                          editText(text, true)
                          void checkText(text)
                        }
                      }}
                    />
                  </label>
                  <div className="craft-start-actions">
                    <button
                      disabled={
                        checking ||
                        reloadingCatalog ||
                        !draft.text.trim() ||
                        !inventory.data
                      }
                      onClick={() => void checkText(draft.text)}
                    >
                      {checking ? copy.checking : copy.check}
                    </button>
                    {(textEditNeedsRefresh || reloadFailed) && reloadControl}
                    <button onClick={closeImport}>{copy.close}</button>
                  </div>
                  {runeTextReview && (
                    <div className="craft-start-rune-review">
                      <p role="status">{inputCopy.reviewRuneEffects}</p>
                      <dl>
                        <dt>{inputCopy.draftRuneEffects}</dt>
                        {runeTextReview.previous.map((effect, index) => (
                          <dd lang="en" key={index}>
                            {effect}
                          </dd>
                        ))}
                        <dt>{inputCopy.currentRuneEffects}</dt>
                        {runeTextReview.current.map((effect, index) => (
                          <dd lang="en" key={index}>
                            {effect}
                          </dd>
                        ))}
                      </dl>
                      <button
                        type="button"
                        disabled={reloadingCatalog || checking}
                        onClick={() => editText(runeTextReview.text)}
                      >
                        {inputCopy.applyRuneEffects}
                      </button>
                    </div>
                  )}
                  {draft.issue && (
                    <p role="alert">{startInputIssue(draft.issue, locale)}</p>
                  )}
                  {reloadFailed && <p role="alert">{copy.loadError}</p>}
                </dialog>
                {runeTextReview && !importOpen && (
                  <p role="status">{inputCopy.reviewRuneEffects}</p>
                )}
                {draft.issue && !importOpen && (
                  <p role="alert">{startInputIssue(draft.issue, locale)}</p>
                )}
                {!!stateIssues.length && <p role="alert">{levels.invalid}</p>}
                <div className="craft-start-modifiers" ref={modifierRegion}>
                  <StartModifierPicker
                    key={draft.base + ':' + draft.rulesetIdentity}
                    definitions={levelConflict ? [] : availableModifiers}
                    baseId={draft.item?.baseItemId ?? ''}
                    disabled={!currentRules || !draft.item}
                    placeholder={
                      selected && draft.item
                        ? '+ ' +
                          copy.add +
                          ' · ' +
                          pickerCopy.prefix +
                          ' ≤' +
                          startCapacity(
                            selected.initial,
                            draft.item,
                            'PREFIX',
                          ) +
                          ' / ' +
                          pickerCopy.suffix +
                          ' ≤' +
                          startCapacity(selected.initial, draft.item, 'SUFFIX')
                        : '+ ' + copy.add
                    }
                    onAdd={addModifier}
                  />
                  <div className="craft-start-modifier-rows">
                    {currentRules &&
                      selected &&
                      draft.item?.explicits.map((m, index) => {
                        const definition =
                          selected.initial.modifiers[m.modifierId]
                        if (!definition) return null
                        const without = {
                          ...draft.item!,
                          explicits: draft.item!.explicits.filter(
                            (_, i) => i !== index,
                          ),
                          ...(draft.item!.desecrated
                            ? {
                                desecrated: draft.item!.desecrated.filter(
                                  (s) => s.modifierId !== m.modifierId,
                                ),
                              }
                            : {}),
                        }
                        const group = groupStartModifiers(
                          Object.values(selected.initial.modifiers),
                        ).find((g) =>
                          g.tiers.some((d) => d.id === m.modifierId),
                        )
                        const eligible = new Set(
                          eligibleStartModifiers(selected.initial, without).map(
                            (d) => d.id,
                          ),
                        )
                        return (
                          <ModifierRow
                            key={index}
                            definition={definition}
                            modifier={m}
                            canFracture={
                              !startItemIssues(selected.initial, {
                                ...draft.item!,
                                explicits: draft.item!.explicits.map(
                                  (old, i) =>
                                    i === index
                                      ? { ...old, fractured: true }
                                      : old,
                                ),
                              }).length
                            }
                            tiers={
                              group?.tiers.filter(
                                (d) =>
                                  eligible.has(d.id) || d.id === m.modifierId,
                              ) ?? [definition]
                            }
                            eligible={eligible}
                            index={index}
                            onChange={(row) =>
                              saveItem({
                                ...draft.item!,
                                explicits: draft.item!.explicits.map(
                                  (old, i) => (i === index ? row : old),
                                ),
                              })
                            }
                            onIssue={(issue) => update({ issue })}
                            onRemove={() => {
                              saveItem(without)
                              modifierRegion.current
                                ?.querySelector<HTMLInputElement>(
                                  'input[role="combobox"]',
                                )
                                ?.focus()
                            }}
                          />
                        )
                      })}
                  </div>
                </div>
                <button
                  className="craft-start-primary"
                  ref={startButton}
                  disabled={
                    reloadingCatalog ||
                    !draft.item ||
                    !currentRules ||
                    !draft.card ||
                    checking ||
                    Boolean(draft.issue) ||
                    Boolean(stateIssues.length) ||
                    pendingRune ||
                    !draft.searchGoal?.ready ||
                    !currentProvenance ||
                    levelConflict
                  }
                  onClick={() => {
                    let searchRequest: CreateRequest
                    try {
                      searchRequest = createCraftingRequest(
                        draft.item!,
                        draft.searchGoal!.goal,
                        provenance.data!,
                        activeOmens,
                      )
                      if (
                        (searchRequest.goal.general.quality ?? 0) >= 40 &&
                        draft.testQualityChoice
                      )
                        searchRequest.qualityCatalyst = draft.testQualityChoice
                    } catch {
                      update({ searchIssue: true })
                      return
                    }
                    update({
                      started: true,
                      searchRequest,
                      editing: false,
                      root: draft.card,
                      rootItem: structuredClone(draft.item),
                      rootDefinitions: structuredClone(
                        selected?.initial.modifiers ?? null,
                      ),
                    })
                  }}
                >
                  {copy.start}
                </button>
                {pendingRune && (
                  <p role="alert">{releaseMessages[locale].rune}</p>
                )}
                {pendingPool && (
                  <p role="status">{releaseMessages[locale].pool}</p>
                )}
                {draft.searchIssue && (
                  <p role="alert">{pathTreeMessages[locale].unsupported}</p>
                )}
              </section>
              <section
                className="craft-start-preview"
                aria-label={copy.preview}
              >
                <header className="support-section-heading">
                  <h3>{supportLayoutMessages[locale].start}</h3>{' '}
                  <button
                    ref={importButton}
                    onClick={() => {
                      setImportOpen(true)
                      dialog.current?.showModal()
                    }}
                  >
                    {copy.import}
                  </button>
                </header>
                {draft.card ? (
                  <div ref={preview}>
                    <ItemCard
                      item={displayCard(
                        draft.card,
                        draft.item,
                        selected?.initial.modifiers,
                      )}
                      {...(draft.item
                        ? { baseItemId: draft.item.baseItemId }
                        : {})}
                    />
                  </div>
                ) : (
                  <p>{copy.previewEmpty}</p>
                )}
                <CraftingRules />
              </section>
              <section className="craft-start-stats" aria-label={copy.target}>
                {context && (
                  <ConnectedGoalFilter
                    storageKey="support-test-tier-goal"
                    testQuality={testQuality}
                    presets={{
                      start:
                        currentRules &&
                        draft.item &&
                        draft.rulesetIdentity &&
                        !checking &&
                        !levelConflict &&
                        !stateIssues.length &&
                        !draft.issue
                          ? {
                              base: draft.base,
                              item: draft.item,
                              text: draft.text,
                              levelEdited: draft.levelEdited,
                              rulesetIdentity: draft.rulesetIdentity,
                              testQualityChoice: draft.testQualityChoice,
                            }
                          : null,
                      footer: presetFooter,
                      restore: restorePresetStart,
                    }}
                    savedRequestGoal={draft.searchRequest?.goal}
                    allowQualityWork={
                      basePolicy(context.baseItemId)?.maximumQualityBreach ===
                        true ||
                      !!augmentEffect(
                        'Legacy_of_Serles_Grit',
                        context.baseItemId,
                      )
                    }
                    onResetGoal={invalidateCalculation}
                    onSearchGoalChange={onSearchGoalChange}
                    rulesetIdentity={draft.rulesetIdentity ?? undefined}
                    item={currentRules ? draft.item : null}
                    context={context}
                    language={locale}
                    activeOmens={activeOmens}
                    maxMillis={maxMillis}
                    compact
                  />
                )}
                <footer
                  ref={setPresetFooter}
                  className="craft-start-stats-footer"
                />
              </section>
            </div>
          </div>
        </section>
      </section>
      {!reloadingCatalog &&
        currentRules &&
        draft.started &&
        !draft.editing &&
        draft.root &&
        draft.searchRequest &&
        draft.rootDefinitions && (
          <section ref={tree} tabIndex={-1} aria-label={copy.tree}>
            <Results
              onRulesChanged={reloadCatalog}
              active={active}
              request={draft.searchRequest}
              definitions={draft.rootDefinitions}
              baseName={draft.root.base!}
            />
          </section>
        )}
    </>
  )
}
