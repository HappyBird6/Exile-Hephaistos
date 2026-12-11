import { qualityWorkGoal } from './qualityWorkGoal'
import { FinalLayoutRows } from './FinalLayoutRows'
import { TestQualityControl } from './TestQualityControl'
import { testRouteGoal, type TestQualityEditor } from './testRouteGoal'
import type { ReactNode } from 'react'
import { supportLayoutMessages } from '../supportLayoutMessages'
import {
  useCatalogRecovery,
  useRefreshConflictedCatalog,
} from './useCatalogRecovery'
import { recoveryMessages } from './recoveryMessages'
import { hasImplicitGoal } from '../method-search/supportStorage'
import { workspaceMessages } from '../method-search/workspaceMessages'
import { pendingModifierOptions } from '../releaseGates'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useStore } from 'zustand'
import type { StoreApi } from 'zustand/vanilla'
import { addStat } from './editor'
import { presentedGroupType, orHelp } from './groupPresentation'
import type { GroupPresentation } from './groupPresentation'
import { GoalFilterApiError } from './api'
import type { Editor } from './editor'
import { goalFilterMessages, goalFilterActions } from './i18n'
import { goalTierMessages } from './goalTierMessages'
import type { GoalFilterLanguage } from './i18n'
import {
  groupTypes,
  weighted,
  isTotalStat,
  hasActiveTotalGoal,
  hasNumericAffixRange,
  savedTotalLabel,
} from './types'
import { setupMessages } from './setupMessages'
import { startInputMessages } from './startInputMessages'
import { PickerPopover } from './PickerPopover'
import { PickerSearchInput } from './PickerSearchInput'
import { craftStartMessages } from './craftStartMessages'
import { presentGoalStat } from './statPresentation'
import type {
  Context,
  GoalFilter,
  GoalFilterAdapter,
  Range,
  Recommendation,
} from './types'
import {
  hasCompleteGoal,
  useGoalFilterCatalog,
  useGoalFilterValidation,
} from './useGoalFilter'
import './goal-filter.css'
function NumberField({
  fieldId,
  invalidLabel,
  onValidityChange,
  label,
  value,
  onChange,
}: {
  fieldId: string
  invalidLabel: string
  onValidityChange: (id: string, invalid: boolean) => void
  label: string
  value: number | null
  onChange: (value: number | null) => void
}) {
  const [draft, setDraft] = useState<string | null>(null)
  const invalid =
    draft !== null && draft !== '' && !Number.isFinite(Number(draft))
  useEffect(
    () => () => onValidityChange(fieldId, false),
    [fieldId, onValidityChange],
  )
  return (
    <label className="goal-filter-number">
      <span className="goal-filter-sr-only">{label}</span>
      <input
        type="text"
        inputMode="decimal"
        placeholder={label}
        title={label}
        value={draft ?? (value === null ? '' : String(value))}
        aria-invalid={invalid}
        onChange={(event) => {
          const text = event.target.value
          setDraft(text)
          onValidityChange(
            fieldId,
            text.trim() !== '' && !Number.isFinite(Number(text)),
          )
          if (text.trim() === '') onChange(null)
          else if (Number.isFinite(Number(text))) onChange(Number(text))
        }}
        onBlur={() => {
          if (!invalid) setDraft(null)
        }}
      />
      {invalid && <span role="alert">{invalidLabel}</span>}
    </label>
  )
}
export function GoalFilterPanel({
  adapter,
  context,
  editor,
  bases,
  language = 'ko',
  recommendation,
  recommendationGoal,
  onInputEdit,
  onSearchReadinessChange,
  onInvalidInputChange,
  presentStatIds = new Set<string>(),
  compact = false,
  headerActions,
  allowQualityWork = true,
  testQuality,
}: {
  adapter: GoalFilterAdapter
  context: Context
  editor: StoreApi<Editor>
  bases: { id: string; label: string }[]
  language?: GoalFilterLanguage
  recommendation?: Recommendation | undefined
  recommendationGoal?: GoalFilter | undefined
  onEvaluate?: (goal: GoalFilter) => void
  onInputEdit?: () => void
  onSearchReadinessChange?: (ready: boolean) => void
  onInvalidInputChange?: ((invalid: boolean) => void) | undefined
  evaluationPending?: boolean
  presentStatIds?: ReadonlySet<string>
  evaluationAvailable?: boolean
  compact?: boolean
  headerActions?: ReactNode
  allowQualityWork?: boolean
  testQuality?: TestQualityEditor | undefined
}) {
  const t = goalFilterMessages[language]
  const tierCopy = goalTierMessages[language]
  const actions = goalFilterActions[language]
  const setup = setupMessages[language]
  const unitLabel = (unit: string) =>
    unit === 'percent'
      ? '%'
      : unit === 'flat' || unit === 'roll'
        ? startInputMessages[language].value
        : '?'
  const {
    goal,
    edit,
    collapse,
    collapsedByGroupId,
    presentedTypes,
    chooseGroupType,
  } = useStore(editor)
  const groupPresentation = (group: GoalFilter['groups'][number]) =>
    presentedGroupType(group, presentedTypes[group.id])
  const groupHelp = (group: GoalFilter['groups'][number]) =>
    groupPresentation(group) === 'OR'
      ? orHelp[language]
      : t.operations[group.type]
  const catalog = useGoalFilterCatalog(adapter, {
    ...context,
    baseItemId: goal.general.baseItemId,
  })
  const [invalidFields, setInvalidFields] = useState<Record<string, boolean>>(
    {},
  )
  const onValidityChange = useCallback((id: string, invalid: boolean) => {
    setInvalidFields((fields) => {
      if (fields[id] === invalid) return fields
      return { ...fields, [id]: invalid }
    })
  }, [])
  const currentRecommendation =
    recommendationGoal &&
    JSON.stringify(recommendationGoal) === JSON.stringify(goal) &&
    recommendation?.catalogVersion === goal.catalogVersion
      ? recommendation
      : undefined
  const implicitGoal = hasImplicitGoal(goal)
  const totalGoal = hasActiveTotalGoal(goal, catalog.data)
  const calculationGoal = testQuality
    ? testRouteGoal(goal, allowQualityWork && testQuality.choice !== null)
    : qualityWorkGoal(goal, allowQualityWork)
  const invalidNumber = Object.values(invalidFields).some(Boolean)
  const needsTierSelection = !!testQuality && hasNumericAffixRange(goal)
  const validInput =
    !implicitGoal &&
    !totalGoal &&
    !needsTierSelection &&
    hasCompleteGoal(calculationGoal) &&
    !invalidNumber
  const recovery = useCatalogRecovery(
    adapter,
    context,
    goal,
    catalog.data,
    editor,
    validInput,
  )
  const validation = useGoalFilterValidation(
    adapter,
    context,
    calculationGoal,
    validInput &&
      !!catalog.data &&
      catalog.data.catalogVersion === goal.catalogVersion,
  )
  useRefreshConflictedCatalog(
    validation.error ?? recovery.error,
    catalog.refetch,
  )
  const recoveryCopy = recoveryMessages[language]
  const searchReady =
    validInput &&
    catalog.data?.catalogVersion === goal.catalogVersion &&
    validation.data?.valid === true &&
    !validation.isFetching &&
    !validation.isError
  useEffect(() => {
    onSearchReadinessChange?.(searchReady)
  }, [searchReady, onSearchReadinessChange])
  useEffect(() => {
    onInvalidInputChange?.(invalidNumber)
  }, [invalidNumber, onInvalidInputChange])
  const [search, setSearch] = useState('')
  const [searchOpen, setSearchOpen] = useState(false)
  const [activeStat, setActiveStat] = useState(0)
  const [generalCollapsed, setGeneralCollapsed] = useState(false)
  const [target, setTarget] = useState(goal.groups[0]?.id ?? '')
  const searchRef = useRef<HTMLInputElement>(null)
  const candidatesRef = useRef<HTMLUListElement>(null)
  const addGroupRef = useRef<HTMLButtonElement>(null)
  const targetId = goal.groups.some((g) => g.id === target)
    ? target
    : goal.groups[0]?.id
  useEffect(() => {
    if (searchOpen) searchRef.current?.focus()
  }, [targetId, searchOpen])
  function editRange(range: Range, bound: keyof Range, value: number | null) {
    range[bound] = value
  }
  const presentedStats =
    catalog.data?.stats.map((s) =>
      presentGoalStat(s, catalog.data!, language),
    ) ?? []
  const splitSources = new Set(
    presentedStats.flatMap((s) =>
      s.sourceStatIds
        .filter((id) => id.startsWith('PREFIX/'))
        .map((id) => id.slice(7)),
    ),
  )
  const stats =
    presentedStats.filter(
      (s) =>
        s.kind === 'EXPLICIT' &&
        !splitSources.has(s.sourceStatIds[0] ?? '') &&
        s.searchText
          .normalize('NFC')
          .toLocaleLowerCase(language)
          .includes(search.normalize('NFC').toLocaleLowerCase(language).trim()),
    ) ?? []
  const activeIndex = Math.min(activeStat, Math.max(0, stats.length - 1))
  const canAdd = (stat: (typeof stats)[number]) =>
    (stat.eligible || presentStatIds.has(stat.statId)) &&
    !!targetId &&
    !goal.groups
      .find((g) => g.id === targetId)
      ?.entries.some((e) => e.statId === stat.statId)
  function chooseStat(index: number) {
    const stat = stats[index]
    if (!stat || !canAdd(stat)) return
    edit((g) => {
      const group = g.groups.find((item) => item.id === targetId)
      if (group) addStat(group, stat, presentStatIds.has(stat.statId))
    })
    setSearch('')
    searchRef.current?.focus()
    setSearchOpen(false)
  }
  useEffect(() => {
    if (searchOpen)
      candidatesRef.current?.children[activeIndex]?.scrollIntoView?.({
        block: 'nearest',
      })
  }, [activeIndex, searchOpen])
  const searchPanel = (
    <div
      className="goal-filter-search"
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget))
          setSearchOpen(false)
      }}
    >
      <PickerSearchInput
        label={testQuality ? undefined : craftStartMessages[language].add}
        aria-label={t.search}
        inputRef={searchRef}
        type="search"
        role="combobox"
        autoComplete="off"
        aria-autocomplete="list"
        aria-activedescendant={
          searchOpen && stats.length ? `goal-stat-${activeIndex}` : undefined
        }
        placeholder={`+ ${craftStartMessages[language].add}`}
        aria-expanded={searchOpen}
        aria-controls="goal-stat-candidates"
        value={search}
        onFocus={() => setSearchOpen(true)}
        onClick={() => setSearchOpen(true)}
        onKeyDown={(event) => {
          if (event.nativeEvent.isComposing || event.keyCode === 229) return
          if (event.key === 'Escape') {
            event.preventDefault()
            event.stopPropagation()
            setSearchOpen(false)
            setSearch('')
          }
          if (event.key === 'Enter') {
            event.preventDefault()
            if (searchOpen) chooseStat(activeIndex)
            else setSearchOpen(true)
          }
          if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
            event.preventDefault()
            setSearchOpen(true)
            setActiveStat(
              searchOpen
                ? (activeIndex +
                    (event.key === 'ArrowDown' ? 1 : -1) +
                    stats.length) %
                    Math.max(1, stats.length)
                : event.key === 'ArrowUp'
                  ? Math.max(0, stats.length - 1)
                  : 0,
            )
          }
        }}
        onChange={(e) => {
          setSearch(e.target.value)
          setSearchOpen(true)
          setActiveStat(0)
        }}
      />
      {searchOpen && (
        <PickerPopover anchor={searchRef}>
          {!testQuality && (
            <div className="goal-filter-search-options" hidden={!searchOpen}>
              <label>
                {t.group}
                <select
                  value={targetId ?? ''}
                  onChange={(e) => setTarget(e.target.value)}
                >
                  {goal.groups.map((g, i) => (
                    <option key={g.id} value={g.id}>
                      {i + 1}: {groupPresentation(g)}
                    </option>
                  ))}
                </select>
              </label>
            </div>
          )}
          {catalog.isPending && <p role="status">{t.loading}</p>}
          {catalog.isError && <p role="alert">{t.error}</p>}
          <ul
            ref={candidatesRef}
            id="goal-stat-candidates"
            className="goal-filter-candidates"
            role="listbox"
            aria-label={t.search}
            hidden={!searchOpen}
            onKeyDown={(event) => {
              if (event.key === 'Escape') {
                searchRef.current?.focus()
                setSearch('')
                setSearchOpen(false)
              }
            }}
          >
            {(searchOpen ? stats : []).map((stat, index) => (
              <li
                key={stat.statId}
                id={`goal-stat-${index}`}
                role="option"
                aria-selected={index === activeIndex}
                aria-disabled={!canAdd(stat)}
                onMouseDown={(event) => event.preventDefault()}
                onClick={() => chooseStat(index)}
              >
                <span className="goal-filter-candidate-label">
                  {stat.label}{' '}
                  {stat.unit !== 'presence' && `(${unitLabel(stat.unit)})`}{' '}
                  <small>{setup.explicit}</small>
                </span>
                {!compact && (
                  <small>
                    {stat.kind} · {stat.support.evaluation} ·{' '}
                    {stat.eligibilityReason}
                  </small>
                )}
                {compact && stat.support.evaluation !== 'SUPPORTED' && (
                  <small>{actions.unavailable}</small>
                )}
                {presentStatIds.has(stat.statId) && (
                  <span>{actions.present}</span>
                )}
                <button
                  type="button"
                  aria-label={`${t.add} ${stat.label}`}
                  disabled={!canAdd(stat)}
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={(event) => {
                    event.stopPropagation()
                    chooseStat(index)
                  }}
                >
                  <span aria-hidden="true">+</span>
                </button>
              </li>
            ))}
            {pendingModifierOptions(context.baseItemId, search, language).map(
              ({ id, label }) => (
                <li
                  key={id}
                  role="option"
                  aria-disabled="true"
                  aria-selected="false"
                >
                  {label}
                </li>
              ),
            )}
          </ul>
          {catalog.data && !stats.length && <p>{t.empty}</p>}
        </PickerPopover>
      )}
    </div>
  )
  return (
    <section
      className={`goal-filter${compact ? ' goal-filter-compact' : ''}`}
      aria-label={t.title}
      onChangeCapture={onInputEdit}
    >
      {implicitGoal && (
        <p role="alert">{workspaceMessages[language].implicit}</p>
      )}
      {totalGoal && <p role="alert">{setup.retiredTotal}</p>}
      <header className="support-section-heading goal-filter-heading">
        <h3>{compact ? craftStartMessages[language].target : t.title}</h3>
        {headerActions}
        {adapter.mock && <p>{t.mock}</p>}
        {testQuality ? (
          <TestQualityControl
            quality={testQuality}
            allowed={allowQualityWork}
            locale={language}
            target={goal.general.quality === 50 ? 50 : 40}
            onTargetChange={(quality) =>
              edit((g) => {
                g.general.quality = quality
              })
            }
          />
        ) : (
          <>
            <label
              className="quality-work-toggle"
              title={supportLayoutMessages[language].qualityHelp}
            >
              <input
                type="checkbox"
                disabled={!allowQualityWork}
                aria-label={supportLayoutMessages[language].qualityHelp}
                checked={allowQualityWork && (goal.general.quality ?? 0) > 20}
                onChange={(event) => {
                  onValidityChange('quality', false)
                  edit((g) => {
                    g.general.quality = event.target.checked ? 40 : null
                  })
                }}
              />
              <span>{supportLayoutMessages[language].quality}</span>
            </label>
            {allowQualityWork && (goal.general.quality ?? 0) > 20 && (
              <select
                aria-label={supportLayoutMessages[language].quality}
                value={goal.general.quality === 50 ? 50 : 40}
                onChange={(event) =>
                  edit((g) => {
                    g.general.quality = event.target.value === '50' ? 50 : 40
                  })
                }
              >
                <option value={40}>40%</option>
                <option value={50}>50%</option>
              </select>
            )}
          </>
        )}
      </header>
      <div className="goal-filter-layout">
        {!compact && (
          <aside className="goal-filter-general">
            <h3 className="goal-filter-section-heading">
              <button
                type="button"
                aria-expanded={!generalCollapsed}
                aria-controls="goal-general-filters"
                onClick={() => setGeneralCollapsed((value) => !value)}
              >
                <span aria-hidden="true">{generalCollapsed ? '▸' : '▾'}</span>{' '}
                {t.equipment}
              </button>
            </h3>
            <div id="goal-general-filters" hidden={generalCollapsed}>
              <label className="goal-filter-general-row">
                <span>{t.base}</span>
                <select
                  value={goal.general.baseItemId}
                  onChange={(e) =>
                    edit((g) => {
                      g.general.baseItemId = e.target.value
                    })
                  }
                >
                  {!bases.some((b) => b.id === goal.general.baseItemId) && (
                    <option value={goal.general.baseItemId}>
                      {goal.general.baseItemId}
                    </option>
                  )}
                  {bases.map((b) => (
                    <option key={b.id} value={b.id}>
                      {b.label}
                    </option>
                  ))}
                </select>
              </label>
              <fieldset className="goal-filter-general-row goal-filter-range">
                <legend>{t.level}</legend>
                {(['min', 'max'] as const).map((bound) => (
                  <NumberField
                    fieldId={`general:${bound}`}
                    invalidLabel={t.invalid}
                    onValidityChange={onValidityChange}
                    key={bound}
                    label={t[bound]}
                    value={goal.general.itemLevel[bound]}
                    onChange={(n) =>
                      edit((g) => editRange(g.general.itemLevel, bound, n))
                    }
                  />
                ))}
              </fieldset>
            </div>
          </aside>
        )}
        <div className="goal-filter-stats">
          {goal.groups.map((group, index) => (
            <fieldset
              key={group.id}
              className={
                testQuality
                  ? 'test-goal-options'
                  : `goal-filter-group${group.disabled ? ' goal-filter-disabled' : ''}`
              }
            >
              {!testQuality && (
                <>
                  <legend className="goal-filter-sr-only">
                    {t.group} {index + 1}
                  </legend>
                  <div className="goal-filter-group-controls">
                    <label className="goal-filter-group-type">
                      <span
                        className="goal-filter-group-title"
                        aria-hidden="true"
                      >
                        {actions.stats}
                      </span>
                      <span className="goal-filter-sr-only">
                        {t.group} {index + 1}
                      </span>
                      <select
                        title={groupHelp(group)}
                        value={groupPresentation(group)}
                        onChange={(e) =>
                          chooseGroupType(
                            group.id,
                            e.target.value as GroupPresentation,
                          )
                        }
                      >
                        {(['AND', 'OR', 'COUNT', 'NOT'] as const).map(
                          (type) => (
                            <option key={type} value={type}>
                              {type === 'OR' ? 'OR' : setup.groups[type]}
                            </option>
                          ),
                        )}
                        <optgroup label={setup.advanced}>
                          {groupTypes
                            .filter(
                              (type) => !['AND', 'COUNT', 'NOT'].includes(type),
                            )
                            .map((type) => (
                              <option key={type} value={type}>
                                {setup.groups[type]}
                              </option>
                            ))}
                        </optgroup>
                      </select>
                    </label>
                    <label className="goal-filter-toggle" title={t.active}>
                      <input
                        type="checkbox"
                        checked={!group.disabled}
                        onChange={(e) =>
                          edit((g) => {
                            g.groups[index]!.disabled = !e.target.checked
                          })
                        }
                      />
                      <span className="goal-filter-sr-only">{t.active}</span>
                    </label>
                    <button
                      type="button"
                      className="goal-filter-icon"
                      aria-label={
                        collapsedByGroupId[group.id] ? t.expand : t.collapse
                      }
                      title={
                        collapsedByGroupId[group.id] ? t.expand : t.collapse
                      }
                      aria-expanded={!collapsedByGroupId[group.id]}
                      aria-controls={`goal-group-${group.id}`}
                      onClick={() => collapse(group.id)}
                    >
                      <span aria-hidden="true">
                        {collapsedByGroupId[group.id] ? '▸' : '▾'}
                      </span>
                    </button>
                    <button
                      type="button"
                      className="goal-filter-icon"
                      aria-label={`${t.remove} ${t.group} ${index + 1}`}
                      title={`${t.remove} ${t.group} ${index + 1}`}
                      onClick={() => {
                        edit((g) => {
                          g.groups.splice(index, 1)
                        })
                        addGroupRef.current?.focus()
                        setSearchOpen(false)
                      }}
                    >
                      <span aria-hidden="true">×</span>
                    </button>
                  </div>
                </>
              )}
              <div
                id={`goal-group-${group.id}`}
                hidden={collapsedByGroupId[group.id]}
              >
                {!testQuality && (
                  <p className="goal-filter-group-help">{groupHelp(group)}</p>
                )}
                {group.range && groupPresentation(group) !== 'OR' && (
                  <fieldset className="goal-filter-group-range">
                    <legend>
                      {group.type === 'COUNT' ? t.count : t.score}
                    </legend>
                    {(['min', 'max'] as const).map((bound) => (
                      <NumberField
                        fieldId={`${group.id}:${bound}`}
                        invalidLabel={t.invalid}
                        onValidityChange={onValidityChange}
                        key={bound}
                        label={t[bound]}
                        value={group.range![bound]}
                        onChange={(n) =>
                          edit((g) =>
                            editRange(g.groups[index]!.range!, bound, n),
                          )
                        }
                      />
                    ))}
                  </fieldset>
                )}
                {testQuality && index === 0 && (
                  <FinalLayoutRows
                    language={language}
                    layout={goal.general.layout}
                    onChange={(layout) =>
                      edit((g) => {
                        g.general.layout = layout
                      })
                    }
                  />
                )}
                {group.entries.map((entry, row) => {
                  const stat = presentedStats.find(
                    (s) => s.statId === entry.statId,
                  )
                  const total = isTotalStat(entry.statId, catalog.data)
                  const label =
                    stat?.label ??
                    (total ? savedTotalLabel(entry.statId) : entry.statId)
                  const tierOptions =
                    catalog.data?.minimumTiers?.[entry.statId] ?? []
                  const previousRange =
                    entry.range.min !== null || entry.range.max !== null
                  const unavailableTier =
                    entry.minimumTier !== undefined &&
                    !!catalog.data &&
                    !tierOptions.includes(entry.minimumTier)
                  return (
                    <div
                      key={entry.id}
                      role="group"
                      aria-label={label}
                      className={`goal-filter-row${entry.disabled ? ' goal-filter-disabled' : ''}`}
                    >
                      <div className="goal-filter-row-label">
                        {total && <strong>{setup.pseudo} </strong>}
                        <span>
                          {!stat && !total && compact
                            ? actions.unavailable
                            : label}{' '}
                          {entry.unit !== 'presence' &&
                            `(${unitLabel(entry.unit)})`}
                        </span>
                      </div>
                      {catalog.data && (total || !stat || !stat.eligible) && (
                        <p className="goal-filter-row-warning" role="status">
                          {compact || total
                            ? actions.unavailable
                            : (stat?.eligibilityReason ?? 'UNKNOWN_STAT')}
                        </p>
                      )}
                      {testQuality &&
                        stat?.kind === 'EXPLICIT' &&
                        (tierOptions.length > 0 ||
                          previousRange ||
                          entry.minimumTier !== undefined) && (
                          <label className="goal-filter-tier">
                            <span>{tierCopy.minimum}</span>
                            <select
                              value={
                                entry.minimumTier ??
                                (previousRange ? '' : 'any')
                              }
                              aria-invalid={unavailableTier || previousRange}
                              onChange={(event) => {
                                const value = event.target.value
                                edit((goal) => {
                                  const target =
                                    goal.groups[index]!.entries[row]!
                                  target.range = { min: null, max: null }
                                  if (value === 'any') delete target.minimumTier
                                  else target.minimumTier = Number(value)
                                })
                              }}
                            >
                              {previousRange && (
                                <option value="" disabled>
                                  {tierCopy.minimum}
                                </option>
                              )}
                              {(!previousRange || tierOptions.length === 0) && (
                                <option value="any">{tierCopy.any}</option>
                              )}
                              {unavailableTier && (
                                <option value={entry.minimumTier} disabled>
                                  T{entry.minimumTier}
                                </option>
                              )}
                              {tierOptions.map((tier) => (
                                <option key={tier} value={tier}>
                                  T{tier}
                                </option>
                              ))}
                            </select>
                          </label>
                        )}
                      {testQuality && previousRange && (
                        <p className="goal-filter-row-warning">
                          {tierCopy.previous} {entry.range.min ?? '–'} ~{' '}
                          {entry.range.max ?? '–'}
                        </p>
                      )}
                      {testQuality && unavailableTier && (
                        <p className="goal-filter-row-warning" role="status">
                          {tierCopy.unavailable}
                        </p>
                      )}
                      {!testQuality &&
                        entry.unit !== 'presence' &&
                        (['min', 'max'] as const).map((bound) => (
                          <NumberField
                            fieldId={`${entry.id}:${bound}`}
                            invalidLabel={t.invalid}
                            onValidityChange={onValidityChange}
                            key={bound}
                            label={t[bound]}
                            value={entry.range[bound]}
                            onChange={(n) =>
                              edit((g) =>
                                editRange(
                                  g.groups[index]!.entries[row]!.range,
                                  bound,
                                  n,
                                ),
                              )
                            }
                          />
                        ))}
                      {weighted(group.type) && (
                        <NumberField
                          fieldId={`${entry.id}:weight`}
                          invalidLabel={t.invalid}
                          onValidityChange={onValidityChange}
                          label={t.weight}
                          value={entry.weight}
                          onChange={(n) =>
                            edit((g) => {
                              g.groups[index]!.entries[row]!.weight = n
                            })
                          }
                        />
                      )}
                      <label className="goal-filter-toggle" title={t.active}>
                        <input
                          type="checkbox"
                          checked={!entry.disabled}
                          onChange={(e) =>
                            edit((g) => {
                              g.groups[index]!.entries[row]!.disabled =
                                !e.target.checked
                            })
                          }
                        />
                        <span className="goal-filter-sr-only">{t.active}</span>
                      </label>
                      <button
                        type="button"
                        className="goal-filter-icon"
                        aria-label={`${t.remove} ${label}`}
                        title={`${t.remove} ${label}`}
                        onClick={() => {
                          edit((g) => {
                            g.groups[index]!.entries.splice(row, 1)
                          })
                          searchRef.current?.focus()
                          setSearchOpen(false)
                        }}
                      >
                        <span aria-hidden="true">×</span>
                      </button>
                    </div>
                  )
                })}
              </div>
              {targetId === group.id ? (
                <div hidden={collapsedByGroupId[group.id]}>{searchPanel}</div>
              ) : (
                <button
                  type="button"
                  className="goal-filter-add-stat"
                  hidden={collapsedByGroupId[group.id]}
                  onClick={() => {
                    setTarget(group.id)
                    setSearch('')
                    searchRef.current?.focus()
                    setSearchOpen(true)
                  }}
                >
                  + {actions.add}
                </button>
              )}
            </fieldset>
          ))}
          {!goal.groups.length && <p>{t.noGroups}</p>}
          {!testQuality && (
            <button
              ref={addGroupRef}
              className="goal-filter-add-group"
              type="button"
              onClick={() => {
                const id = crypto.randomUUID()
                edit((g) => {
                  g.groups.push({
                    id,
                    type: 'AND',
                    disabled: false,
                    range: null,
                    entries: [],
                  })
                })
                setTarget(id)
              }}
            >
              + {t.addGroup}
            </button>
          )}
        </div>
      </div>
      <div aria-live="polite">
        {recovery.pending && <p role="status">{recoveryCopy.pending}</p>}
        {(recovery.issues.length > 0 || recovery.failed) && (
          <div role="alert">
            <p>{recoveryCopy.blocked}</p>
            {recovery.issues.map((issue, index) => {
              const match = issue.path.match(/\/groups\/(\d+)\/entries\/(\d+)/)
              const entry = match
                ? goal.groups[Number(match[1])]?.entries[Number(match[2])]
                : undefined
              const label =
                catalog.data?.stats.find((s) => s.statId === entry?.statId)
                  ?.label ??
                entry?.statId ??
                issue.path
              const message =
                recoveryCopy[issue.code as keyof typeof recoveryCopy] ??
                recoveryCopy.invalid
              return (
                <p key={`${issue.path}-${index}`}>
                  {label}: {message} ({issue.path})
                </p>
              )
            })}
            {recovery.failed && !recovery.issues.length && <p>{t.error}</p>}
          </div>
        )}
        {!testQuality && !validInput && !totalGoal && (
          <p role="alert">{t.invalid}</p>
        )}
        {catalog.data &&
          catalog.data.catalogVersion !== goal.catalogVersion && (
            <p>{t.stale}</p>
          )}
        {(!compact || goal.groups.some((group) => group.entries.length > 0)) &&
          [
            ...(catalog.data?.issues ?? []),
            ...(validInput
              ? (validation.data?.issues ??
                (validation.error instanceof GoalFilterApiError
                  ? validation.error.issues
                  : []))
              : []),
          ].map((issue, i) => (
            <p key={`${issue.path}-${i}`}>
              {compact
                ? actions.unavailable
                : `${issue.code}: ${issue.message} (${issue.path})`}
            </p>
          ))}
        {validation.isError &&
          !(compact && validation.error instanceof GoalFilterApiError) && (
            <p>{t.error}</p>
          )}
      </div>
      {!compact && (
        <p role="status">
          {validInput &&
          (currentRecommendation?.probability.status === 'COMPLETE' ||
            currentRecommendation?.probability.status === 'PARTIAL')
            ? `${currentRecommendation.probability.status} · ${currentRecommendation.probability.reasonCode ?? ''}`
            : currentRecommendation?.probability.status === 'UNKNOWN'
              ? t.unknownProbability
              : t.probability}
          {currentRecommendation?.probability.reasonCode && (
            <span> · {currentRecommendation.probability.reasonCode}</span>
          )}
        </p>
      )}
      {!compact &&
        validInput &&
        currentRecommendation &&
        (currentRecommendation.probability.status === 'COMPLETE' ||
          currentRecommendation.probability.status === 'PARTIAL') && (
          <div>
            <p>
              Declared model probability; the game roll distribution has not
              been verified.
            </p>
            <p>
              Model: {currentRecommendation.probability.modelVersion}; ledger:{' '}
              {currentRecommendation.probability.ledgerVersion}
            </p>
            <p>
              {currentRecommendation.rankingCertified
                ? 'Ranking certified within this model and sequence scope.'
                : 'Ranking unresolved: budgets may leave better sequences unexplored.'}
            </p>
            <p>
              Compared sequences: {currentRecommendation.comparedSequences} /{' '}
              {currentRecommendation.totalSequences}
            </p>
            <ul>
              {currentRecommendation.comparisons.map((comparison, i) => (
                <li key={i}>
                  {comparison.sequence.length
                    ? comparison.sequence.join(' / ')
                    : 'Stop'}
                  : success {(comparison.successLower * 100).toFixed(4)}% to{' '}
                  {(comparison.successUpper * 100).toFixed(4)}%; failure{' '}
                  {(comparison.failureProbability * 100).toFixed(4)}%;
                  unresolved{' '}
                  {(comparison.unresolvedProbability * 100).toFixed(4)}% (
                  {comparison.complete ? 'complete' : 'partial'})
                </li>
              ))}
            </ul>
          </div>
        )}
    </section>
  )
}
