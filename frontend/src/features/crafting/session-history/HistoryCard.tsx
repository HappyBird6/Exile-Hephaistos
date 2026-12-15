import priorNames from '../priorAugmentNames.json'
import { acquisitionTierRangeText } from '../method-search/acquisitionTierText'
import { layoutMessages } from '../goal-filter/layoutMessages'
import { itemCardMessages } from '../itemCardMessages'
import { acquisitionPreview, hasUnspecifiedQuality } from '../workbenchHistory'
import { useHistoryInitial } from './useHistoryInitial'
import { lastCurrencyAffectedOptions } from '../lastCurrencyAffectedOptions'
import { bondedDisplay, bondedLabel } from '../bonded'
import { installedAugmentEffects } from '../augmentEffects'
import { unidentifiedRuneEffects } from '../socketAugments'
import { stateModifierAffix, type ItemCardLine } from '../itemCardData'
import { supportsConcreteStateShape } from '../workbenchStateShape'
import { topBase, basePropertyLines } from '../topBases'
import { baseClass, baseSlugs } from '../baseRegistry'
import { useI18n } from '../../../shared/i18n/i18n'
import { ItemCard } from '../ItemCard'
import { BaseImage } from '../base-picker/BaseImage'
import { RecordedSockets } from '../item-slot/SocketAugmentSlots'
import '../item-slot/item-slot-image.css'
import { verifiedHistoryState, filmRulesetStatus } from '../workbenchHistory'
import type { Film, Frame } from '../workbenchHistory'
import { localizedModifierText } from '../localizedModifiers'
import { displayedModifierValues } from '../sanctification/preciseModifierProjection'
import { augmentName, socketText } from '../socketAugments'
import { defenceDisplay } from '../defenceDisplay'
import { historyMessages } from './messages'
import { sessionCatalystProperty } from '../localizedCrafting'

export function HistoryCard({
  film,
  frame,
  showArtwork = true,
}: {
  film: Film
  frame: Frame
  showArtwork?: boolean
}) {
  const { locale, name, t } = useI18n()
  const text = historyMessages[locale]
  const state = frame.state
  const frameIndex = film.frames.indexOf(frame)
  const plannedQuality = hasUnspecifiedQuality(film, frameIndex)
  const { base, initial } = useHistoryInitial(state)
  const historical =
    initial.data &&
    filmRulesetStatus(film, initial.data.rulesetIdentity) === 'current'
      ? false
      : (frame.rulesetIdentity ?? film.rulesetIdentity ?? true)
  const names: Record<string, Record<string, string>> = priorNames
  const supported = supportsConcreteStateShape(state)
  const valid =
    supported &&
    initial.data &&
    filmRulesetStatus(film, initial.data.rulesetIdentity) === 'current' &&
    verifiedHistoryState(state, initial.data)
  const affected = initial.data
    ? lastCurrencyAffectedOptions(film, frameIndex, initial.data)
    : undefined
  const definitions = initial.data?.modifiers
  const defences =
    valid && definitions
      ? defenceDisplay(state, definitions, locale, bondedDisplay)
      : { properties: [], replacedSourceIndexes: new Set<number>() }
  if (!supported)
    return (
      <>
        <p>{text.unknown}</p>
      </>
    )
  return (
    <>
      {!valid && <p className="history-warning">{text.unknown}</p>}
      <ItemCard
        baseItemId={state.baseItemId}
        artwork={
          showArtwork &&
          (state.augmentSockets ?? 0) > 0 && (
            <div className="item-card__socket-art">
              <BaseImage
                baseItemId={state.baseItemId}
                label={
                  base
                    ? name(
                        baseSlugs[base],
                        topBase(base)?.name ??
                          baseSlugs[base].replaceAll('_', ' '),
                      )
                    : state.baseItemId
                }
              />
              <RecordedSockets item={state} />
            </div>
          )
        }
        item={{
          rarity: state.rarity,
          name: base
            ? name(
                baseSlugs[base],
                topBase(base)?.name ?? baseSlugs[base].replaceAll('_', ' '),
              )
            : state.baseItemId,
          base: null,
          itemClass: base ? baseClass(base) : '',
          itemLevel: state.itemLevel,
          properties: [
            ...(valid && base
              ? basePropertyLines(base, locale)
                  .filter((_, i) => !defences.replacedSourceIndexes.has(i))
                  .map((text, i) => ({ id: `base-${i}`, text }))
              : []),
            ...defences.properties,
            ...unidentifiedRuneEffects(state, definitions),
            ...(state.observations?.grantedSkills ?? []).map((skill, i) => ({
              id: `observed-skill-${i}`,
              text:
                skill.name + (skill.level == null ? '' : ` (${skill.level})`),
            })),
            ...(state.augmentSockets == null &&
            state.observations?.socketCount != null
              ? [
                  {
                    id: 'observed-sockets',
                    text: `${socketText().socket}: ${state.observations.socketCount}`,
                  },
                ]
              : []),
            ...(state.equipmentQuality != null
              ? [
                  {
                    id: 'quality',
                    text: t('quality.equipment', {
                      value: state.equipmentQuality,
                    }),
                  },
                ]
              : []),
            ...sessionCatalystProperty(state, plannedQuality, locale),
            ...(state.augmentSockets != null
              ? [
                  {
                    id: 'sockets',
                    text: `${socketText().socket}: ${state.augmentSockets}`,
                  },
                ]
              : []),
            ...installedAugmentEffects(
              state,
              locale,
              bondedDisplay,
              definitions,
              historical,
            ).map((a) => ({
              id: `augment-${a.slot}-${a.bonded ? 'bonded' : 'ordinary'}`,
              text: `${a.bonded ? bondedLabel[locale] : historical && names[a.id] ? (names[a.id]?.[locale] ?? names[a.id]?.en) : augmentName(a.id)}: ${a.text}`,
              kind: 'rune' as const,
            })),
          ],
          requirements:
            valid && base
              ? [
                  {
                    id: 'requirements',
                    text: topBase(base)?.requirements[locale] ?? '',
                  },
                ]
              : [],
          flags: state.conditions.map((text, i) => ({ id: `flag-${i}`, text })),
          modifiers: [...state.implicits, ...state.explicits]
            .map((m, i): ItemCardLine => {
              // A ruleset mismatch blocks crafting, not readable labels for known stats.
              const candidate = definitions?.[m.modifierId]
              const definition =
                candidate &&
                Object.keys(m.values).every((id) =>
                  candidate.stats?.some((stat) => stat.id === id),
                )
                  ? candidate
                  : undefined
              const values =
                definition && valid
                  ? displayedModifierValues(
                      state,
                      definition,
                      m,
                      i < state.implicits.length ? 'implicits' : 'explicits',
                    )
                  : m.values
              const preview =
                valid && i >= state.implicits.length
                  ? frame[acquisitionPreview]
                  : undefined
              const eligibleTiers = preview?.tierRanges.find((ids) =>
                ids.includes(m.modifierId),
              )
              const isDummy = preview?.dummyId === m.modifierId
              const other = preview?.otherIds?.includes(m.modifierId)
              const text =
                isDummy && !other
                  ? itemCardMessages[locale].replaceable
                  : definition
                    ? localizedModifierText(definition, values, locale)
                    : `${m.modifierId}: ${Object.entries(m.values)
                        .map(([key, value]) => `${key} ${value}`)
                        .join(', ')}`
              return {
                id: `${i}`,
                text: other
                  ? `${layoutMessages[locale].other} · ${text}`
                  : text,
                ...(eligibleTiers && definitions
                  ? {
                      tierRange: acquisitionTierRangeText(
                        eligibleTiers,
                        definitions,
                        locale,
                      ),
                    }
                  : {}),
                fractured: m.fractured,
                ...stateModifierAffix(
                  state,
                  m,
                  definition,
                  i < state.implicits.length,
                ),
                ...(isDummy && definition
                  ? {
                      affixLabel: undefined,
                      detail: localizedModifierText(definition, values, locale),
                    }
                  : {}),
                lastCurrencyAffected:
                  affected?.modifiers.has(m.modifierId) ?? false,
              }
            })
            .concat(
              (state.desecrated ?? [])
                .filter((s) => s.modifierId === null)
                .map((s) => ({
                  id: s.id,
                  text: s.side,
                  affixType: s.side,
                  unrevealedDesecrated: true,
                  lastCurrencyAffected:
                    affected?.hiddenSlots.has(s.id) ?? false,
                  kind: 'desecrated' as const,
                })),
            ),
        }}
      />
    </>
  )
}
