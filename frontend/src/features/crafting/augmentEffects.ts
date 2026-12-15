import augmentHistory from './augmentHistory.json'
import priorTemplates from './priorAugmentTemplates.json'
import { runeEffectPending } from './releaseGates'
import { decimalFraction } from './currency-prices/decimalAmount'
import { modifierMagnitudeValues } from './modifierMagnitudes'
import type { Definition } from './craftingApi'
import {
  augmentRule,
  structuralAugment,
  hasIdolBonded,
  visibleAugmentText,
} from './augmentRules'
import {
  augmentData as data,
  augmentEffectTemplates as templates,
} from '../../shared/i18n/localeData'
import { augmentItemClass } from './baseRegistry'
import { sanctifiedValues } from './sanctification/sanctification'
import type { Locale } from '../../shared/i18n/i18n'
import type { ConcreteItem } from './workbenchApi'

type Effect = { template: string; values: string[] }
type Effects = { classes: string[]; locales: Record<string, Effect[]> }[]
const source = templates as Record<
  string,
  { ordinary: Effects; bonded: Effects }
>

/** Keep decimal arithmetic for source-marked values so 100 × 1.15 cannot truncate to 114. */
function scaledAugmentNumber(
  value: string,
  multiplier: number,
  anchor = 1,
): string {
  const source = decimalFraction(value)
  const scale = decimalFraction(multiplier)
  const original = decimalFraction(anchor)
  const digits = value.includes('.') ? 1 : 0
  const kept =
    (source.numerator *
      scale.numerator *
      original.denominator *
      (digits ? 10n : 1n)) /
    (source.denominator * scale.denominator * original.numerator)
  if (!digits || kept % 10n === 0n) return String(kept / (digits ? 10n : 1n))
  const abs = kept < 0n ? -kept : kept
  return `${kept < 0n ? '-' : ''}${abs / 10n}.${abs % 10n}`
}

/** Only source-marked effect values scale; durations/conditions outside mod-value spans stay intact. */
export function renderAugmentEffect(
  effect: Effect,
  multiplier: number,
): string {
  return effect.template.replace(/\{v(\d+)\}/g, (_, index: string) =>
    effect.values[Number(index)]!.replace(/-?\d+(?:\.\d+)?/g, (value) =>
      multiplier === 1 ? value : scaledAugmentNumber(value, multiplier),
    ),
  )
}

/** One shared numeric sum for item properties and socket-effect strength. */
export function itemStatValues(
  state: ConcreteItem,
  definitions: Record<string, Definition> = {},
): Record<string, number> {
  const values: Record<string, number> = {}
  for (const layer of ['implicits', 'explicits'] as const)
    for (const modifier of state[layer])
      for (const [id, value] of Object.entries(
        definitions[modifier.modifierId]
          ? modifierMagnitudeValues(
              state,
              definitions[modifier.modifierId]!,
              sanctifiedValues(state, modifier, layer),
              layer,
            )
          : sanctifiedValues(state, modifier, layer),
      ))
        values[id] = (values[id] ?? 0) + value
  return values
}

function socketEffectPercent(
  state: ConcreteItem,
  definitions: Record<string, Definition> = {},
): number {
  return Math.max(
    0,
    100 +
      (itemStatValues(state, definitions)['local_socketed_items_effect_+%'] ??
        0),
  )
}

function runeEffectPercent(
  augmentId: string,
  genericPercent: number,
  previousTemplates?: typeof source,
): number {
  const current = augmentRule(augmentId).runeEffectPercent
  if (!current) return 0
  const prior =
    previousTemplates?.[augmentId]?.ordinary[0]?.locales.en?.[0]?.values[0]
  return Math.trunc((Number(prior ?? current) * genericPercent) / 100)
}

export function installedAugmentEffects(
  state: ConcreteItem,
  locale: Locale,
  bonded = false,
  definitions: Record<string, Definition> = {},
  historical: boolean | string = false,
): {
  slot: number
  id: string
  text: string
  english: string
  bonded: boolean
}[] {
  const previousTemplates =
    historical === false
      ? undefined
      : typeof historical === 'string' &&
          Object.hasOwn(augmentHistory, historical)
        ? (augmentHistory as Record<string, typeof source>)[historical]
        : (priorTemplates as typeof source)
  const itemClass = augmentItemClass(state.baseItemId)
  const genericPercent = socketEffectPercent(state, definitions)
  return (state.installedAugments ?? []).flatMap((installed) => {
    if (runeEffectPending(installed.augmentId, itemClass)) return []
    const entry = data.find((a) => a.id === installed.augmentId)
    if (!entry || !(itemClass in entry.effects)) return []
    const peerRuneEffect =
      entry.kind === 'Rune'
        ? (state.installedAugments ?? [])
            .filter(
              (a) =>
                a.slotIndex !== installed.slotIndex &&
                !runeEffectPending(a.augmentId, itemClass),
            )
            .reduce(
              (sum, a) =>
                sum +
                runeEffectPercent(
                  a.augmentId,
                  genericPercent,
                  previousTemplates,
                ),
              0,
            )
        : 0
    const multiplier = (genericPercent + peerRuneEffect) / 100
    const activeBonded =
      bonded ||
      (entry.kind === 'Idol' &&
        itemClass === 'Body Armours' &&
        hasIdolBonded(
          state,
          installed.slotIndex,
          previousTemplates === priorTemplates,
        ))
    return (
      activeBonded ? (['ordinary', 'bonded'] as const) : (['ordinary'] as const)
    ).flatMap((group) => {
      const effectMultiplier =
        group === 'ordinary' && structuralAugment(entry.id) ? 1 : multiplier
      const previous = previousTemplates?.[entry.id]
      const effects = (previous ?? source[entry.id])?.[group]?.find((row) =>
        row.classes.includes(itemClass),
      )?.locales
      const english = effects?.en
      const localized = effects?.[locale] ?? english
      if (english && localized)
        return [
          {
            slot: installed.slotIndex,
            id: entry.id,
            text: visibleAugmentText(
              localized
                .map((effect) => renderAugmentEffect(effect, effectMultiplier))
                .join('\n'),
            ),
            english: visibleAugmentText(
              english
                .map((effect) => renderAugmentEffect(effect, effectMultiplier))
                .join('\n'),
            ),
            bonded: group === 'bonded',
          },
        ]
      if (group === 'bonded' || previous) return []
      // New catalog entries can provide numeric effect sentences before a source-span bundle exists.
      const raw = (entry.effects as Record<string, Record<string, string>>)[
        itemClass
      ]
      const text = raw?.[locale]
      const scale = (value: string) =>
        value.replace(/-?\d+(?:\.\d+)?/g, (n) =>
          multiplier === 1 ? n : scaledAugmentNumber(n, multiplier),
        )
      return raw?.en
        ? [
            {
              slot: installed.slotIndex,
              id: entry.id,
              text: scale(text ?? raw.en),
              english: scale(raw.en),
              bonded: false,
            },
          ]
        : []
    })
  })
}

export function augmentEffectText(
  state: ConcreteItem,
  bonded: boolean,
  definitions: Record<string, Definition>,
): string[] {
  return [
    ...installedAugmentEffects(state, 'en', bonded, definitions).flatMap(
      (effect) => effect.english.split('\n').map((line) => `${line} (rune)`),
    ),
    ...observedAugmentEffects(state, bonded, definitions),
  ]
}

/** Keep the copied text paired with its value at the item's current Rune effect strength. */
export function observedAugmentEffectRows(
  state: ConcreteItem,
  definitions: Record<string, Definition>,
) {
  const genericPercent = socketEffectPercent(state, definitions)
  const amount =
    (genericPercent +
      (state.installedAugments ?? []).reduce(
        (sum, a) => sum + runeEffectPercent(a.augmentId, genericPercent),
        0,
      )) /
    100
  const anchor = state.observations?.augmentEffectScale ?? 1
  return (state.observations?.augmentEffects ?? []).map((original) => ({
    original,
    rendered:
      amount === anchor
        ? original
        : original.replace(/-?\d+(?:\.\d+)?/g, (n) =>
            scaledAugmentNumber(n, amount, anchor),
          ),
  }))
}

/** Unidentified copied effects are treated as Rune effects, anchored at their imported strength. */
export function observedAugmentEffects(
  state: ConcreteItem,
  bonded = false,
  definitions: Record<string, Definition> = {},
): string[] {
  const effects = observedAugmentEffectRows(state, definitions).map(
    ({ rendered }) => rendered,
  )
  const renderedBonded = installedAugmentEffects(
    state,
    'en',
    bonded,
    definitions,
  )
    .filter((e) => e.bonded)
    .flatMap((e) => e.english.split('\n'))
  return effects.filter((line) => {
    const index = renderedBonded.indexOf(
      line.replace(/\s*\(rune\)$/, '').trim(),
    )
    if (index < 0) return true
    renderedBonded.splice(index, 1)
    return false
  })
}
