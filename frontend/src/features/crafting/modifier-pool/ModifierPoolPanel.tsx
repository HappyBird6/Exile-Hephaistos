import { modifierPoolKey } from './poolQuery'
import type { ModifierPoolSnapshot } from './poolQuery'
import { cachedPool } from './poolSnapshots'
import { useVisible } from '../../../shared/useVisible'
import { performanceSettings } from '../../../shared/performance'
import { effectiveDefinitions } from '../augmentRules'
import { useQuery } from '@tanstack/react-query'
import { loadModifierPools } from '../workbenchReferenceApi'
import { referenceMessages } from '../referenceMessages'
import { concreteInitial } from '../workbenchApi'
import {
  Fragment,
  useId,
  useMemo,
  useState,
  useDeferredValue,
  useEffect,
} from 'react'
import { useI18n } from '../../../shared/i18n/i18n'
import type { Initial } from '../craftingApi'
import type { ConcreteItem, WorkbenchAction } from '../workbenchApi'
import { localizedAction } from '../localizedCrafting'
import type { ModifierPoolMode } from './modifierPool'
import { localizedModifierText } from '../localizedModifiers'
import { modifierPoolSections, poolProbability } from './modifierPool'
import release from '../releaseAvailability.json'
import { releaseMessages } from '../releaseMessages'
import { modifierPoolMessages } from './modifierPoolMessages'
import './modifier-pool.css'

export function ModifierPoolPanel({
  catalog,
  baseName,
  itemLevel,
  loading,
  item,
}: {
  catalog: Initial | undefined
  baseName: string
  itemLevel: number
  loading: boolean
  item?: ConcreteItem | undefined
}) {
  const { locale } = useI18n()
  const text = modifierPoolMessages[locale]
  const titleId = useId()
  const reasonsText = referenceMessages[locale]
  const [affix, setAffix] = useState<'PREFIX' | 'SUFFIX'>('PREFIX')
  const [query, setQuery] = useState('')
  const [mode, setMode] = useState<ModifierPoolMode>('dynamic')
  const state = item ?? (catalog ? concreteInitial(catalog) : undefined)
  const requestState =
    mode === 'static' && catalog ? concreteInitial(catalog) : state
  const { ref, visible: inViewport } = useVisible<HTMLElement>()
  const key = modifierPoolKey(catalog, state, mode)
  const identity = JSON.stringify(key)
  const [settled, setSettled] = useState(identity)
  useEffect(() => {
    const timer = setTimeout(
      () => setSettled(identity),
      performanceSettings.poolDebounceMs,
    )
    return () => clearTimeout(timer)
  }, [identity])
  const reference = useQuery<ModifierPoolSnapshot>({
    queryKey: key,
    queryFn: async ({ signal }) => ({
      catalog: catalog!,
      state: requestState!,
      mode,
      reference: await loadModifierPools(
        catalog!,
        requestState!,
        mode === 'dynamic',
        signal,
      ),
    }),
    initialData: () => {
      if (!catalog || !requestState || loading) return undefined
      const reference = cachedPool(
        requestState,
        mode === 'dynamic',
        catalog.rulesetIdentity,
      )
      return reference
        ? { catalog, state: requestState, mode, reference }
        : undefined
    },
    placeholderData: (previous) =>
      !loading &&
      catalog &&
      requestState &&
      previous?.mode === mode &&
      previous.catalog.rulesetIdentity === catalog.rulesetIdentity &&
      previous.state.baseItemId === requestState.baseItemId &&
      previous.state.snapshotId === requestState.snapshotId &&
      previous.state.itemLevel === requestState.itemLevel
        ? previous
        : undefined,
    enabled:
      !!catalog &&
      !!requestState &&
      !loading &&
      inViewport &&
      identity === settled,
    retry: false,
    staleTime: Infinity,
    gcTime: performanceSettings.referenceRetentionMs,
  })
  const snapshot =
    !loading && catalog && !reference.isError ? reference.data : undefined
  const refreshing =
    !!snapshot && (reference.isPlaceholderData || reference.isFetching)
  const pending = loading || (!!catalog && reference.isPending)
  const ordinaryPending =
    state != null && release.pendingPoolBaseIds.includes(state.baseItemId)
  const sides = useMemo(
    () =>
      snapshot
        ? modifierPoolSections(
            {
              ...snapshot.catalog,
              modifiers: effectiveDefinitions(
                snapshot.state,
                snapshot.catalog.modifiers,
                snapshot.mode === 'static',
              ),
            },
            snapshot.reference,
          ).map((side) => ({
            ...side,
            groups: side.groups
              .map((group) => {
                const tierTexts = group.tiers.map((tier) =>
                  localizedModifierText(tier, undefined, locale),
                )
                return {
                  ...group,
                  label:
                    tierTexts[
                      Math.max(
                        0,
                        group.tiers.findIndex(
                          (tier) => group.eligibility[tier.id]!.eligible,
                        ),
                      )
                    ]!,
                  tierTexts,
                  search: [
                    ...tierTexts,
                    ...group.tiers.flatMap((tier) => [tier.name, tier.text]),
                  ]
                    .join('\n')
                    .normalize('NFC')
                    .toLocaleLowerCase(locale),
                }
              })
              .sort((a, b) => {
                // Each section shares one denominator, so eligible weight orders
                // probabilities without rounding ties in displayed percentages.
                const chanceOrder =
                  snapshot.mode === 'dynamic' ? b.weight - a.weight : 0
                return chanceOrder || a.label.localeCompare(b.label, locale)
              }),
          }))
        : [],
    [snapshot, locale],
  )
  const number = useMemo(() => new Intl.NumberFormat(locale), [locale])
  const percent = useMemo(
    () =>
      new Intl.NumberFormat(locale, {
        style: 'percent',
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
      }),
    [locale],
  )
  function probability(weight: number, total: number) {
    const value = poolProbability(weight, total)
    return value > 0 && value < 0.0001
      ? `<${percent.format(0.0001)}`
      : percent.format(value)
  }
  const needle = useDeferredValue(
    query.normalize('NFC').trim().toLocaleLowerCase(locale),
  )
  const visibleSides = sides.filter((side) => side.affix === affix)
  const source = (snapshot?.catalog ?? catalog)?.metadata.sourceUrl
  const sourceUrl =
    source && /^https:\/\/poe2db\.tw\//.test(source) ? source : null
  return (
    <section
      ref={ref}
      className="modifier-pool wb-scrollbar"
      aria-labelledby={titleId}
    >
      {refreshing && (
        <div className="modifier-pool__refresh">
          <span role="status">{text.refreshing}</span>
        </div>
      )}
      <header className="modifier-pool__header">
        <div>
          <h2 id={titleId}>{text.title}</h2>
          <div className="modifier-pool__context">
            <span>{baseName}</span>
            <span className="modifier-pool__level">
              {text.itemLevel} {number.format(itemLevel)}
            </span>
          </div>
        </div>
        <div className="modifier-pool__tools">
          <div
            className="modifier-pool__mode"
            role="group"
            aria-labelledby={titleId}
          >
            {(['PREFIX', 'SUFFIX'] as const).map((side) => (
              <button
                type="button"
                key={side}
                aria-pressed={side === affix}
                onClick={() => setAffix(side)}
              >
                {side === 'PREFIX' ? text.prefix : text.suffix}
              </button>
            ))}
          </div>
          <div
            className="modifier-pool__mode"
            role="group"
            aria-label={text.mode}
          >
            {(['dynamic', 'static'] as const).map((value) => (
              <button
                type="button"
                key={value}
                aria-pressed={mode === value}
                onClick={() => setMode(value)}
              >
                {text[value]}
              </button>
            ))}
          </div>
          <input
            className="modifier-pool__search"
            type="search"
            aria-label={text.search}
            placeholder={text.search}
            value={query}
            disabled={!catalog}
            onChange={(event) => setQuery(event.target.value)}
          />
          {sourceUrl && (
            <a
              className="modifier-pool__source"
              href={sourceUrl}
              target="_blank"
              rel="noreferrer"
            >
              {text.source} <span aria-hidden="true">↗</span>
            </a>
          )}
        </div>
      </header>
      {ordinaryPending && (
        <p className="modifier-pool__status" role="status">
          {releaseMessages[locale].pool}
        </p>
      )}
      {!snapshot ? (
        <p className="modifier-pool__status" role="status">
          {pending ? text.loading : text.unavailable}
          {reference.isError && catalog && (
            <button type="button" onClick={() => void reference.refetch()}>
              {reasonsText.retry}
            </button>
          )}
        </p>
      ) : (
        <>
          <div className="modifier-pool__columns" aria-busy={refreshing}>
            {visibleSides.map((side) => {
              const published =
                side.kind === 'ordinary' &&
                !ordinaryPending &&
                [
                  'VERIFIED_1_0_ORDINARY_WEIGHTS',
                  'POE2DB_AS_PUBLISHED',
                  'POE2DB_WITH_MODELED_PLACEHOLDERS',
                ].includes(snapshot.catalog.metadata.weightPolicy ?? '')
              const unavailable =
                side.kind === 'essence' ? '—' : text.unpublished
              const category = side.kind === 'ordinary' ? '' : text[side.kind]
              const heading =
                side.affix === 'PREFIX' ? text.prefix : text.suffix
              const visible = side.groups.filter((group) =>
                group.search.includes(needle),
              )
              return (
                <Fragment key={`${side.kind}:${side.affix}`}>
                  {side.kind !== 'ordinary' && (
                    <div className="modifier-pool__category">
                      <h3>{category}</h3>
                      {side.kind === 'essence' && <p>{text.essenceNote}</p>}
                    </div>
                  )}
                  <section
                    key={side.affix}
                    className={`modifier-pool__column${side.affix === 'SUFFIX' ? ' modifier-pool__column--suffix' : ''}`}
                    aria-label={category ? `${category} ${heading}` : heading}
                  >
                    <header className="modifier-pool__column-header">
                      <h3>
                        {heading}{' '}
                        <span className="modifier-pool__count">
                          {number.format(visible.length)}
                          {needle &&
                            ` / ${number.format(side.groups.length)}`}{' '}
                          {text.groups}
                        </span>
                      </h3>
                      <span className="modifier-pool__total">
                        {text.totalWeight}{' '}
                        {published
                          ? number.format(side.totalWeight)
                          : unavailable}
                      </span>
                    </header>
                    <div className="modifier-pool__labels" aria-hidden="true">
                      <span>{text.modifier}</span>
                      <span>{text.weight}</span>
                      <span>{text.probability}</span>
                    </div>
                    {!visible.length && (
                      <p className="modifier-pool__status" role="status">
                        {side.groups.length
                          ? text.noMatch
                          : mode === 'dynamic' && item
                            ? text.dynamicEmpty
                            : text.empty}
                      </p>
                    )}
                    {visible.map((group) => {
                      const label = group.label
                      return (
                        <details
                          className={`modifier-pool__group${group.tiers.every((t) => !group.eligibility[t.id]!.eligible) ? ' modifier-pool__group--excluded' : ''}`}
                          key={group.id}
                        >
                          <summary>
                            <span className="modifier-pool__effect">
                              {label}
                              {group.tiers.every(
                                (t) => !group.eligibility[t.id]!.eligible,
                              ) && (
                                <small className="modifier-pool__reason-summary">
                                  ⊘{' '}
                                  {[
                                    ...new Set(
                                      group.tiers.flatMap(
                                        (t) => group.eligibility[t.id]!.reasons,
                                      ),
                                    ),
                                  ]
                                    .map((r) => reasonsText.reasons[r])
                                    .join(' · ')}
                                </small>
                              )}
                              <small>
                                {number.format(group.tiers.length)} {text.tiers}
                              </small>
                              {group.actions.length > 0 && (
                                <small>
                                  {group.actions
                                    .map((action) =>
                                      localizedAction(
                                        action as WorkbenchAction,
                                      ),
                                    )
                                    .join(' · ')}
                                </small>
                              )}
                            </span>
                            <span className="modifier-pool__weight">
                              <span className="sr-only">{text.weight} </span>
                              {published
                                ? number.format(group.weight)
                                : unavailable}
                            </span>
                            <span className="modifier-pool__chance">
                              <span className="sr-only">
                                {text.probability}{' '}
                              </span>
                              {published
                                ? probability(group.weight, side.totalWeight)
                                : unavailable}
                              {published && (
                                <span
                                  className="modifier-pool__bar"
                                  aria-hidden="true"
                                >
                                  <span
                                    style={{
                                      width: `${poolProbability(group.weight, side.totalWeight) * 100}%`,
                                    }}
                                  />
                                </span>
                              )}
                            </span>
                          </summary>
                          <div
                            className="modifier-pool__details wb-scrollbar"
                            tabIndex={0}
                            role="region"
                            aria-label={`${heading}: ${label}`}
                          >
                            <table className="modifier-pool__table">
                              <caption className="sr-only">{label}</caption>
                              <thead>
                                <tr>
                                  {[
                                    text.tier,
                                    text.level,
                                    text.effect,
                                    text.weight,
                                    text.probability,
                                  ].map((label) => (
                                    <th key={label} scope="col">
                                      {label}
                                    </th>
                                  ))}
                                </tr>
                              </thead>
                              <tbody>
                                {group.tiers.map((tier, index) => (
                                  <tr
                                    key={tier.id}
                                    className={
                                      group.eligibility[tier.id]!.eligible
                                        ? ''
                                        : 'modifier-pool__tier--excluded'
                                    }
                                  >
                                    <td>
                                      {tier.tier > 0
                                        ? `T${number.format(tier.tier)}`
                                        : '—'}
                                    </td>
                                    <td>
                                      {number.format(tier.requiredItemLevel!)}
                                    </td>
                                    <td>
                                      {group.tierTexts[index]}
                                      {!group.eligibility[tier.id]!
                                        .eligible && (
                                        <span
                                          className="modifier-pool__exclusion"
                                          tabIndex={0}
                                          title={group.eligibility[
                                            tier.id
                                          ]!.reasons.map(
                                            (r) => reasonsText.reasons[r],
                                          ).join(' · ')}
                                          aria-label={`${reasonsText.excluded}: ${group.eligibility[tier.id]!.reasons.map((r) => reasonsText.reasons[r]).join(' · ')}`}
                                        >
                                          <span aria-hidden="true">⊘</span>
                                          <span className="modifier-pool__reason">
                                            {group.eligibility[
                                              tier.id
                                            ]!.reasons.map(
                                              (r) => reasonsText.reasons[r],
                                            ).join(' · ')}
                                          </span>
                                        </span>
                                      )}
                                      <small>{tier.name}</small>
                                    </td>
                                    <td>
                                      {published
                                        ? number.format(tier.weight!)
                                        : unavailable}
                                    </td>
                                    <td>
                                      {published
                                        ? probability(
                                            group.eligibility[tier.id]!.eligible
                                              ? tier.weight!
                                              : 0,
                                            side.totalWeight,
                                          )
                                        : unavailable}
                                    </td>
                                  </tr>
                                ))}
                              </tbody>
                            </table>
                          </div>
                        </details>
                      )
                    })}
                  </section>
                </Fragment>
              )
            })}
          </div>
        </>
      )}
    </section>
  )
}
