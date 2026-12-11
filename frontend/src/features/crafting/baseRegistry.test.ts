import { describe, expect, it } from 'vitest'
import baseline from './baseRegistry.baseline.json'
import data from './topBases.json'
import {
  baseTexts,
  baseSlugs,
  baseClass,
  basePolicy,
  baseStartingRarity,
  legacyBaseKeys,
} from './baseRegistry'
import { reviewedArmourKeys } from './topBases'
describe('central base registration', () => {
  it('preserves every initial text and source slug across 125 bases', () => {
    for (const [key, text] of Object.entries(baseline.textMap)) {
      expect(baseTexts[key as keyof typeof baseTexts]).toEqual(
        baseStartingRarity(key) === 'RARE'
          ? text.replace('Rarity: Normal', 'Rarity: Rare')
          : key === 'sapphire'
            ? 'Item Class: Jewels\nRarity: Normal\nSapphire'
            : text,
      )
      expect(baseSlugs[key as keyof typeof baseSlugs]).toEqual(
        baseline.slugs[key as keyof typeof baseline.slugs],
      )
    }
    expect(Object.keys(baseline.textMap)).toHaveLength(125)
    const keys = new Set([...Object.keys(data), ...legacyBaseKeys])
    expect(new Set(Object.keys(baseTexts))).toEqual(keys)
    expect(new Set(Object.keys(baseSlugs))).toEqual(keys)
    expect(reviewedArmourKeys).toEqual(
      Object.keys(data).filter((key) => !['soldier', 'imperial'].includes(key)),
    )
  })
  it('resolves source class and explicit capabilities without a base-key union or class allowlist', () => {
    for (const [key, base] of Object.entries(data).filter(
      ([key]) => key in baseline.textMap,
    )) {
      expect(baseClass(key)).toEqual(
        baseline.textMap[key as keyof typeof baseline.textMap]
          .split('\n')[0]!
          .replace('Item Class: ', ''),
      )
      expect(basePolicy(base.id)).toBeDefined()
    }
    expect(basePolicy(data['grand-spear'].id)?.ordinaryCatalyst).toBe(false)
    expect(basePolicy(data['grand-spear'].id)?.socketExecutionMaximum).toBe(2)
    expect(basePolicy(data.kinetic.id)?.ordinaryCatalyst).toBe(true)
    expect(basePolicy(data['linen-belt'].id)?.qualityLimit).toBe(false)
    expect(basePolicy('Metadata/Items/Unknown')).toBeUndefined()
  })
  it('registers the published Staves and Talismans through class policies', () => {
    for (const [family, itemClass] of [
      ['staves', 'Staves'],
      ['talismans', 'Talismans'],
    ] as const) {
      const roster = Object.entries(data).filter(
        ([, base]) => base.family === family,
      )
      expect(roster.length).toBeGreaterThan(0)
      expect(new Set(roster.map(([, base]) => base.id)).size).toBe(
        roster.length,
      )
      for (const [key, base] of roster) {
        expect(baseClass(key)).toBe(itemClass)
        expect(baseTexts[key as keyof typeof baseTexts]).toBe(
          `Item Class: ${itemClass}\nRarity: Normal\n${base.name}`,
        )
        expect(baseSlugs[key as keyof typeof baseSlugs]).toBe(base.slug)
        expect(basePolicy(base.id)?.socketExecutionMaximum).toBe(3)
        expect(basePolicy(base.id)?.ordinaryCatalyst).toBe(false)
      }
    }
  })
})
