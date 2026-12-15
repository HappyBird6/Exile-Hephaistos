import release from './releaseAvailability.json'
import { releaseMessages } from './releaseMessages'
import type { Locale } from '../../shared/i18n/i18n'

const confirmedRuneClasses: Record<string, readonly string[]> =
  release.confirmedRuneClasses

export function runeEffectPending(id: string, itemClass: string): boolean {
  return (
    (release.pendingRuneIds as string[]).includes(id) &&
    !confirmedRuneClasses[id]?.includes(itemClass)
  )
}

type PendingTier = { id: string; name: string; stat: string; tier: number }
const {
  byBase,
  rows,
}: {
  byBase: Record<string, number>
  rows: readonly (readonly PendingTier[])[]
} = release.pendingModifierTiers

export function pendingModifierOptions(
  baseId: string,
  query: string,
  locale: Locale,
) {
  const needle = query.normalize('NFC').toLocaleLowerCase(locale).trim()
  return (rows[byBase[baseId] ?? -1] ?? []).flatMap(
    ({ id, name, stat, tier }) => {
      const effect =
        stat === 'base_maximum_life'
          ? locale === 'ko'
            ? '최대 생명력'
            : 'Maximum Life'
          : locale === 'ko'
            ? '주문 피해'
            : 'Spell Damage'
      const label = `${name} · ${effect} · T${tier} (-${tier}) · ${releaseMessages[locale].option}`
      return label.normalize('NFC').toLocaleLowerCase(locale).includes(needle)
        ? [{ id, label }]
        : []
    },
  )
}
