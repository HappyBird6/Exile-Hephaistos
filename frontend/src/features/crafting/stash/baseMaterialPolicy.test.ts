import { describe, expect, it } from 'vitest'
import { baseMaterialTargets, supportsBaseMaterial } from './baseMaterialPolicy'
import { visibilityPolicy } from './visibilityPolicy'
import { materials } from '../materials'
import { basePolicy } from '../baseRegistry'
import { augments, augmentEffect } from '../socketAugments'
import { maximumQuality } from '../qualityLimit'
import { verifiedCatalystQuality } from '../catalystQuality'
import { concreteInitial } from '../workbenchApi'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import bases from '../topBases.json'

const solar = 'Metadata/Items/Amulets/FourAmulet9'
const gloves = 'Metadata/Items/Armours/Gloves/FourGlovesStr1'
const resource = (id: string) => materials.find((m) => m.id === id)!

describe('base material policy', () => {
  it.each([
    [
      bases['stalking-belt'].id,
      2,
      'Soul_Core_of_Xopec',
      'Soul_Core_of_Puhuarte',
    ],
    [
      bases['grasping-ring'].id,
      1,
      'Soul_Core_of_Puhuarte',
      'Soul_Core_of_Xopec',
    ],
  ] as const)(
    'uses the socket effect and starting count for %s',
    (base, count, allowed, denied) => {
      expect(basePolicy(base)?.initialAugmentSockets).toBe(count)
      expect(augmentEffect(allowed, base)).toBeTruthy()
      expect(
        supportsBaseMaterial({ id: allowed, category: 'Augments' }, base),
      ).toBe(true)
      expect(
        supportsBaseMaterial({ id: denied, category: 'Augments' }, base),
      ).toBe(false)
    },
  )

  it.each([
    [bases['breach-ring'].id, 40],
    [bases['refined-breach-ring'].id, 45],
  ] as const)(
    'preserves applied quality while enforcing a lower cap on new crafts for %s',
    (base, cap) => {
      const state = {
        ...concreteInitial(initialFixture),
        baseItemId: base,
        catalystQuality: { type: 'REAVER' as const, amount: cap },
      }
      expect(maximumQuality(state, {})).toBe(20)
      expect(verifiedCatalystQuality(state, {})).toBe(true)
      expect(
        verifiedCatalystQuality(
          { ...state, catalystQuality: { type: 'REAVER', amount: 20 } },
          {},
        ),
      ).toBe(true)
    },
  )

  it('keeps all globally selectable materials until a base is actually selected', () => {
    for (const entry of materials)
      expect(supportsBaseMaterial(entry)).toBe(true)
    const visible = materials.filter(
      (m) => m.category === 'Augments' && visibilityPolicy(m),
    )
    expect(visible.map((m) => m.id)).toEqual(
      expect.arrayContaining([
        'Perfect_Desert_Rune',
        'Tempered_Rune',
        'Soul_Core_of_Xopec',
      ]),
    )
    expect(visible.map((m) => m.id)).toContain('Lesser_Desert_Rune')
    expect(visible.map((m) => m.id)).not.toContain('Greater_Desert_Rune')
    expect(new Set(visible.map((m) => m.id)).size).toBe(visible.length)
  })
  it('preserves an unclassified legacy base without guessing its target groups', () => {
    expect(
      supportsBaseMaterial(
        { id: 'Preserved_Collarbone', category: 'Currency' },
        'legacy-unclassified',
      ),
    ).toBe(true)
    expect(
      supportsBaseMaterial(
        resource('Greater_Essence_of_Enhancement'),
        'legacy-unclassified',
        [],
      ),
    ).toBe(true)
    expect(
      supportsBaseMaterial(
        resource('Perfect_Desert_Rune'),
        'legacy-unclassified',
        [],
      ),
    ).toBe(false)
  })
  it('uses source target classes and keeps Omen and ordinary Currency independent', () => {
    expect(
      supportsBaseMaterial(resource('Greater_Essence_of_the_Body'), solar, [
        'GREATER_ESSENCE_BODY',
      ]),
    ).toBe(true)
    expect(
      supportsBaseMaterial(resource('Perfect_Essence_of_the_Body'), solar, [
        'GREATER_ESSENCE_BODY',
      ]),
    ).toBe(false)
    expect(supportsBaseMaterial(resource('Runic_Alloy'), solar, [])).toBe(true)
    expect(
      supportsBaseMaterial(resource('Flesh_Catalyst'), solar, [
        'CATALYST_FLESH',
      ]),
    ).toBe(true)
    expect(
      supportsBaseMaterial(resource('Refined_Flesh_Catalyst'), solar, [
        'CATALYST_FLESH',
      ]),
    ).toBe(false)
    expect(supportsBaseMaterial(resource('Omen_of_Whittling'), solar, [])).toBe(
      true,
    )
    expect(
      supportsBaseMaterial(
        { id: 'Artificers_Orb', category: 'Currency' },
        solar,
        [],
      ),
    ).toBe(true)
    expect(supportsBaseMaterial(resource('Runic_Alloy'), solar)).toBe(
      supportsBaseMaterial(resource('Runic_Alloy'), solar, []),
    )
  })
  it('uses registered socket support and the exact effect class, even before sockets exist', () => {
    expect(
      supportsBaseMaterial(resource('Perfect_Desert_Rune'), solar, []),
    ).toBe(false)
    expect(
      supportsBaseMaterial(resource('Perfect_Desert_Rune'), gloves, []),
    ).toBe(true)
    // Check every pair, but avoid constructing an assertion for each of 200k+ matches.
    const mismatches = []
    for (const base of Object.values(bases)) {
      const policy = basePolicy(base.id)
      const target = policy?.augmentItemClass ?? policy?.itemClass ?? ''
      for (const augment of augments) {
        const expected =
          (policy?.socketExecutionMaximum ?? 0) > 0 && !!augment.effects[target]
        const actual = supportsBaseMaterial(
          { id: augment.id, category: 'Augments' },
          base.id,
          [],
        )
        if (actual !== expected)
          mismatches.push({
            base: base.id,
            augment: augment.id,
            expected,
            actual,
          })
      }
    }
    expect(mismatches).toEqual([])
  })
  it('includes Armour-targeting Essence on Body Armour independently of action availability', () => {
    const body = Object.values(bases).find(
      (b) => basePolicy(b.id)?.itemClass === 'Body Armours',
    )!.id
    expect(baseMaterialTargets(body)).toContain('Armour')
    for (const actions of [undefined, [], ['PERFECT_ESSENCE_BODY']]) {
      expect(
        supportsBaseMaterial(
          resource('Greater_Essence_of_Enhancement'),
          body,
          actions,
        ),
      ).toBe(true)
      expect(
        supportsBaseMaterial(
          resource('Perfect_Essence_of_the_Body'),
          body,
          actions,
        ),
      ).toBe(true)
      expect(
        supportsBaseMaterial(
          resource('Greater_Essence_of_Flames'),
          body,
          actions,
        ),
      ).toBe(false)
    }
    expect(
      supportsBaseMaterial(
        resource('Greater_Essence_of_Enhancement'),
        solar,
        [],
      ),
    ).toBe(false)
  })
  it('filters desecration and quality by item class, never by current rarity or quality', () => {
    const currency = (id: string) => ({ id, category: 'Currency' as const })
    const bow = Object.values(bases).find(
      (b) => basePolicy(b.id)?.itemClass === 'Bows',
    )!.id
    const wand = Object.values(bases).find(
      (b) => basePolicy(b.id)?.itemClass === 'Wands',
    )!.id
    for (const base of Object.values(bases)) {
      const caster = ['Wands', 'Staves', 'Sceptres'].includes(
        basePolicy(base.id)!.itemClass!,
      )
      expect(supportsBaseMaterial(currency('Arcanists_Etcher'), base.id)).toBe(
        caster,
      )
      expect(
        supportsBaseMaterial(currency('Vaal_Arcanists_Infuser'), base.id),
      ).toBe(caster)
      if (basePolicy(base.id)?.itemClass === 'Quarterstaves') {
        expect(
          supportsBaseMaterial(currency('Blacksmiths_Whetstone'), base.id),
        ).toBe(true)
        expect(
          supportsBaseMaterial(currency('Vaal_Blacksmiths_Infuser'), base.id),
        ).toBe(true)
      }
    }
    for (const actions of [undefined, []]) {
      expect(
        supportsBaseMaterial(currency('Preserved_Rib'), gloves, actions),
      ).toBe(true)
      expect(
        supportsBaseMaterial(currency('Preserved_Jawbone'), gloves, actions),
      ).toBe(false)
      expect(
        supportsBaseMaterial(currency('Ancient_Collarbone'), solar, actions),
      ).toBe(true)
      expect(
        supportsBaseMaterial(currency('Altered_Collarbone'), gloves, actions),
      ).toBe(false)
      expect(
        supportsBaseMaterial(
          currency('Preserved_Cranium'),
          'Metadata/Items/Jewels/JewelStr',
          actions,
        ),
      ).toBe(true)
      expect(
        supportsBaseMaterial(currency('Preserved_Cranium'), solar, actions),
      ).toBe(false)
      expect(
        supportsBaseMaterial(currency('Armourers_Scrap'), gloves, actions),
      ).toBe(true)
      expect(
        supportsBaseMaterial(currency('Armourers_Scrap'), bow, actions),
      ).toBe(false)
      expect(
        supportsBaseMaterial(currency('Blacksmiths_Whetstone'), bow, actions),
      ).toBe(true)
      expect(
        supportsBaseMaterial(currency('Blacksmiths_Whetstone'), wand, actions),
      ).toBe(false)
    }
  })
})
