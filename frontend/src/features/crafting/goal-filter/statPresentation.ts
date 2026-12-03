import type { Locale } from '../../../shared/i18n/i18n'
import {
  localizedModifierText,
  localizedModifierValueLabel,
} from '../localizedModifiers'
import type { Catalog, Stat } from './types'
import { modifierPickerMessages } from './modifierPickerMessages'
import { startInputMessages } from './startInputMessages'

/** Display joins use canonical source and layer, never translated text or family alone. */
export function presentGoalStat(
  stat: Stat,
  catalog: Catalog,
  locale: Locale,
): Stat & { searchText: string } {
  if (stat.kind === 'PSEUDO') return { ...stat, searchText: stat.label }
  const [effectId, fieldId] = stat.sourceStatIds[0]?.split('/') ?? []
  const side =
    effectId === 'PREFIX' || effectId === 'SUFFIX' ? effectId : undefined
  const rawSources = side && fieldId ? [fieldId] : stat.sourceStatIds
  const effect = catalog.sourceModifiers?.[effectId!]
  if (effect) {
    const label =
      effect.stats && effect.stats.length > 1
        ? localizedModifierValueLabel(
            effect,
            fieldId ?? effect.stats[0]!.id,
            startInputMessages[locale].value,
            locale,
          )
        : localizedModifierText(effect, undefined, locale)
    const sideLabel =
      effect.affixType === 'PREFIX' || effect.affixType === 'SUFFIX'
        ? modifierPickerMessages[locale][
            effect.affixType === 'PREFIX' ? 'prefix' : 'suffix'
          ]
        : null
    const titled = sideLabel ? label + ' (' + sideLabel + ')' : label
    return {
      ...stat,
      label: titled,
      searchText: [titled, stat.label, effect.name].join(' '),
    }
  }
  const sources = Object.values(catalog.sourceModifiers ?? {})
    .filter(
      (d) =>
        d.layer === stat.kind &&
        (!side || d.affixType === side) &&
        d.stats?.some((s) => rawSources.includes(s.id)),
    )
    .sort(
      (a, b) =>
        Number((b.requiredItemLevel ?? 1) <= catalog.context.itemLevel) -
          Number((a.requiredItemLevel ?? 1) <= catalog.context.itemLevel) ||
        (a.stats?.length ?? 0) - (b.stats?.length ?? 0) ||
        a.tier - b.tier ||
        a.id.localeCompare(b.id),
    )
  const first = sources[0]
  const baseLabel = first
    ? localizedModifierValueLabel(
        first,
        rawSources[0]!,
        startInputMessages[locale].value,
        locale,
      )
    : stat.label
  const label = side
    ? baseLabel +
      ' (' +
      modifierPickerMessages[locale][side === 'PREFIX' ? 'prefix' : 'suffix'] +
      ')'
    : baseLabel
  return {
    ...stat,
    label,
    searchText: [
      label,
      stat.label,
      ...sources.flatMap((d) => [
        d.name,
        d.text,
        localizedModifierText(d, undefined, locale),
      ]),
    ].join(' '),
  }
}
