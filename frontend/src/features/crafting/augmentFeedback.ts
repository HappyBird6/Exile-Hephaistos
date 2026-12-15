import { socketBound, visibleAugmentText } from './augmentRules'
import { augments } from './socketAugments'
import { runeEffectPending } from './releaseGates'
import { releaseMessages } from './releaseMessages'
import type { Locale } from '../../shared/i18n/i18n'
import { uiText } from '../../shared/i18n/i18n'

// PoE2DB Rune categories, limited to classes present in the reviewed catalog.
const groups = [
  [
    'Bows',
    'Crossbows',
    'One Hand Maces',
    'Two Hand Maces',
    'Quarterstaves',
    'Spears',
    'Talismans',
  ],
  ['Wands', 'Staves'],
  ['Gloves', 'Boots', 'Helmets', 'Body Armours', 'Shields', 'Bucklers'],
] as const
const labels: Record<Locale, readonly string[]> = {
  en: ['Martial Weapons', 'Wand or Staff', 'Armour'],
  ko: ['무도 무기', '마법봉 또는 지팡이', '방어구'],
  'zh-CN': ['武术武器', '法杖或长杖', '护甲'],
  'zh-TW': ['武術武器', '法杖或長杖', '護甲'],
  ja: ['武器', 'ワンドまたはスタッフ', '防具'],
  es: ['Armas marciales', 'Varita o báculo', 'Armadura'],

  ru: ['Боевое оружие', 'Жезл или посох', 'Доспехи'],
  th: ['อาวุธต่อสู้', 'ไม้กายสิทธิ์หรือไม้พลอง', 'เกราะ'],
}

export function augmentFeedbackLines(
  id: string,
  locale: Locale,
): string[] | undefined {
  const entry = augments.find((a) => a.id === id)
  if (!entry) return undefined
  const grouped = new Set<string>(groups.flat())
  const sections = [
    ...groups.map((classes, index) => ({
      classes,
      label: labels[locale][index],
    })),
    ...Object.keys(entry.effects)
      .filter((itemClass) => !grouped.has(itemClass))
      .map((itemClass) => ({
        classes: [itemClass],
        label: uiText(itemClass, locale),
      })),
  ]
  const lines = sections.flatMap(({ classes, label }) => {
    const effects = new Map<string, string[]>()
    for (const itemClass of classes) {
      const text =
        entry.effects[itemClass]?.[locale] ?? entry.effects[itemClass]?.en
      if (text) {
        const visible = runeEffectPending(id, itemClass)
          ? releaseMessages[locale].rune
          : visibleAugmentText(text)
        effects.set(visible, [...(effects.get(visible) ?? []), itemClass])
      }
    }
    return [...effects].map(
      ([effect, parts]) =>
        `${label}${effects.size > 1 || parts.length < classes.length ? ` (${parts.map((part) => uiText(part, locale)).join(', ')})` : ''}: ${effect}`,
    )
  })
  if (entry.limit) {
    const propertyIndex = entry.properties.en!.findIndex((line) =>
      line.startsWith('Limited to:'),
    )
    const property =
      entry.properties[locale]?.[propertyIndex] ??
      entry.properties.en![propertyIndex]
    if (property) lines.push(property)
  }
  if (socketBound(id)) {
    const tags: Record<Locale, string> = {
      en: 'Socket-bound',
      ko: '홈 귀속',
      'zh-CN': '插槽绑定',
      'zh-TW': '插槽綁定',
      ja: 'ソケットに固定',
      es: 'Ligado al engarce',
      ru: 'Привязано к гнезду',
      th: 'ผูกกับรู',
    }
    lines.push(tags[locale])
  }
  return lines
}
