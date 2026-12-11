import { expect, it } from 'vitest'
import catalog from '../../shared/test/sapphire-catalog.json'
import reveal from './manualRevealDefinitions.json'
import templates from '../../shared/i18n/modifierTemplates.json'
import { reviewedSapphire, sapphireBase } from './sapphireJewel'
import { workbenchCurrencyActions } from './workbenchApi'
import type { ConcreteItem } from './workbenchApi'

const item = (
  ids: string[],
  rarity: ConcreteItem['rarity'] = 'RARE',
): ConcreteItem => ({
  snapshotId: catalog.metadata.snapshotId,
  baseItemId: sapphireBase,
  itemLevel: 82,
  rarity,
  implicits: [],
  conditions: [],
  explicits: ids.map((id) => {
    const d =
      catalog.modifiers.find((d) => d.id === id) ??
      (
        reveal.definitions as Record<
          string,
          { stats: { id: string; min: number }[] }
        >
      )[id]!
    return {
      modifierId: id,
      values: Object.fromEntries(d.stats.map((s) => [s.id, s.min])),
    }
  }),
})
it('preserves valid four-slot Sapphire films and retains reachable five-slot overflow but rejects six slots, shared families and two Crafted results', () => {
  expect(reviewedSapphire(item([], 'NORMAL'))).toBe(true)
  const prefixes = reveal.bases[sapphireBase]
    .filter(
      (id) =>
        reveal.definitions[id as keyof typeof reveal.definitions].affixType ===
        'PREFIX',
    )
    .filter((id) => !id.endsWith('PoisonChanceAndMagnitude'))
    .slice(0, 3)
  const suffixes = reveal.bases[sapphireBase].filter(
    (id) =>
      reveal.definitions[id as keyof typeof reveal.definitions].affixType ===
      'SUFFIX',
  )
  const full = [...prefixes.slice(0, 2), ...suffixes.slice(0, 2)]
  expect(
    reviewedSapphire(item(['sapphire:crafted:JewelColdDamage'], 'MAGIC')),
  ).toBe(true)
  expect(reviewedSapphire(item(full))).toBe(true)
  expect(reviewedSapphire(item(full, 'MAGIC'))).toBe(false)
  expect(reviewedSapphire(item([...full, suffixes[2]!]))).toBe(true)
  expect(reviewedSapphire(item([...prefixes, ...suffixes]))).toBe(false)
  expect(reviewedSapphire(item([prefixes[0]!, prefixes[0]!]))).toBe(false)
  expect(
    reviewedSapphire(
      item([
        'sapphire:crafted:JewelColdDamage',
        'sapphire:crafted:JewelCastSpeed',
      ]),
    ),
  ).toBe(false)
  expect(
    reviewedSapphire(
      item(['sapphire:prefix:chilling', 'sapphire:crafted:JewelColdDamage']),
    ),
  ).toBe(false)
})
it('binds all 58 ordinary and 10 zero-spawn Crafted definitions to six sourced languages and material IDs', () => {
  expect(catalog.modifiers.filter((d) => d.weight > 0)).toHaveLength(58)
  const bindings = templates.definitions as Record<
    string,
    { template: string; englishText: string }
  >
  const langs = templates.templates as Record<
    string,
    Record<string, { name: string; template: string }>
  >
  for (const d of catalog.modifiers) {
    expect(bindings[d.id]?.englishText).toBe(d.text)
    for (const locale of ['en', 'ko', 'zh-CN', 'zh-TW', 'ja', 'es'])
      expect(langs[locale]?.[bindings[d.id]!.template]?.template).toBeTruthy()
    if (d.tags.includes('crafted'))
      expect(
        workbenchCurrencyActions[d.sourceUrl.split('/').at(-1)!],
      ).toBeTruthy()
  }
})
