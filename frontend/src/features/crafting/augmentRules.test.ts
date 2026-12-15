import { expect, it } from 'vitest'
import {
  installedAugmentEffects,
  observedAugmentEffects,
} from './augmentEffects'
import { basePolicy, baseAffixCapacity } from './baseRegistry'
import { canInstallAugment } from './socketAugments'
import { equipmentQualityRefusal } from './qualityCurrency'
import { effectiveDefinitions } from './augmentRules'
import bases from './topBases.json'
import rules from './augmentCrafting.json'
import tooltips from './materialTooltips.json'
import { augmentData, terms } from '../../shared/i18n/localeData'
import { locales } from '../../shared/i18n/i18n'
import type { ConcreteItem } from './workbenchApi'
import type { Definition } from './craftingApi'
function item(itemClass: string, ids: string[] = []): ConcreteItem {
  return {
    snapshotId: 'test',
    baseItemId: Object.values(bases).find(
      (b) => basePolicy(b.id)?.itemClass === itemClass,
    )!.id,
    itemLevel: 100,
    rarity: 'RARE',
    implicits: [],
    explicits: [],
    conditions: [],
    equipmentQuality: 0,
    augmentSockets: 2,
    installedAugments: ids.map((augmentId, slotIndex) => ({
      augmentId,
      slotIndex,
    })),
  }
}
it('renders the Lifesprig Overgrowth effect consistently across the wand and material displays', () => {
  const id = 'Legacy_of_Lifesprig'
  const state = {
    ...item('Wands', [id]),
    explicits: [
      { modifierId: 'boost', values: { 'local_socketed_items_effect_+%': 30 } },
    ],
  }
  const english =
    'After spending 200 Mana your next plant skill will be Overgrown'
  const augment = augmentData.find((entry) => entry.id === id)!
  for (const locale of locales) {
    const [effect] = installedAugmentEffects(state, locale)
    const tooltip = augment.effects.Wands as Record<string, string>
    expect(effect?.english).toBe(english)
    expect(effect?.text).toBe(tooltip[locale])
    expect(effect?.text).toContain('200')
    expect(
      (terms[locale] as Record<string, { lines: string[] }>)[id]?.lines[0],
    ).toContain(tooltip[locale]!)
  }
  expect(tooltips[id].lines).toEqual([`Wands: ${english}`])
})

it('keeps historical Rune amplification separate from the current socket-bound effect', () => {
  const state = item('Wands', [
    'Legacy_of_Runeseekers_Call',
    'Perfect_Desert_Rune',
  ])
  expect(installedAugmentEffects(state, 'en').map((e) => e.english)).toEqual([
    '65% increased effect of Socketed Runes',
    'Gain 29% of Damage as Extra Fire Damage',
  ])
  expect(canInstallAugment(state, 'Perfect_Desert_Rune', 0)).toBe(false)
  expect(
    installedAugmentEffects(state, 'en', false, {}, true).map((e) => e.english),
  ).toEqual([
    '75% increased effect of Socketed Runes',
    'Gain 21% of Damage as Extra Fire Damage',
  ])
  const observed = {
    ...state,
    observations: {
      socketCount: null,
      augmentEffects: ['Gain 29% of Damage as Extra Fire Damage'],
      grantedSkills: [],
      augmentEffectScale: 1.65,
    },
  }
  expect(observedAugmentEffects(observed)).toEqual(
    observed.observations.augmentEffects,
  )
  expect(
    observedAugmentEffects({ ...observed, installedAugments: [] }),
  ).toEqual(['Gain 17% of Damage as Extra Fire Damage'])
  const precise = {
    ...observed,
    installedAugments: [],
    observations: {
      ...observed.observations,
      augmentEffects: ['21 / 20 / -20'],
    },
  }
  expect(observedAugmentEffects(precise)).toEqual(['12 / 12 / -12'])
})
it('activates Bonded on other Idols but not on Fox itself', () => {
  const state = item('Body Armours', ['Fox_Idol'])
  expect(installedAugmentEffects(state, 'en').map((row) => row.bonded)).toEqual(
    [false],
  )
  const pair = item('Body Armours', ['Fox_Idol', 'Rabbit_Idol'])
  expect(
    installedAugmentEffects(pair, 'en')
      .filter((row) => row.bonded)
      .map((row) => row.id),
  ).toEqual(['Rabbit_Idol'])
  expect(
    installedAugmentEffects(pair, 'en', true)
      .filter((row) => row.bonded)
      .map((row) => row.id),
  ).toEqual(['Fox_Idol', 'Rabbit_Idol'])
  const rabbit = item('Body Armours', ['Rabbit_Idol'])
  expect(
    installedAugmentEffects(rabbit, 'en', true)
      .filter((effect) => effect.bonded)
      .map((effect) => effect.english),
  ).toEqual(['10% increased Quantity of Gold Dropped by Slain Enemies'])
  expect(
    installedAugmentEffects({ ...state, installedAugments: [] }, 'en', false),
  ).toEqual([])
})
it('binds Serle and grants one extra suffix, while Grit enables quality up to 40', () => {
  const state = item('One Hand Maces', ['Serles_Triumph'])
  expect(canInstallAugment(state, 'Astrids_Creativity', 0)).toBe(false)
  expect(canInstallAugment(state, 'Astrids_Creativity', 1)).toBe(true)
  expect(
    baseAffixCapacity(state.baseItemId, 'RARE', state.installedAugments),
  ).toEqual({ prefixes: 3, suffixes: 4 })
  const grit = item('One Hand Maces', ['Legacy_of_Serles_Grit'])
  expect(
    equipmentQualityRefusal(
      { ...grit, equipmentQuality: 20 },
      'BLACKSMITHS_WHETSTONE',
    ),
  ).toBeNull()
  expect(
    equipmentQualityRefusal(
      { ...grit, equipmentQuality: 40 },
      'BLACKSMITHS_WHETSTONE',
    ),
  ).toBe('maximum')
})
it('activates declared simulator weights through equipped Runes and retains static weights', () => {
  const state = item('Boots', ['Uhtreds_Sidereus'])
  const definitions = Object.fromEntries(
    rules.modifiers.map((d) => [d.id, d as Definition]),
  )
  const active = effectiveDefinitions(state, definitions)
  const inactive = effectiveDefinitions(
    { ...state, installedAugments: [] },
    definitions,
  )
  const all = effectiveDefinitions(
    { ...state, installedAugments: [] },
    definitions,
    true,
  )
  const applicable = Object.keys(active).filter(
    (id) => active[id]!.weight === 500,
  )
  expect(applicable.length).toBeGreaterThan(0)
  expect(
    applicable.every((id) => active[id]!.tags!.includes('chronomancy_pool')),
  ).toBe(true)
  expect(
    applicable.every(
      (id) => inactive[id]!.weight === 0 && all[id]!.weight === 500,
    ),
  ).toBe(true)
})

it('uses the published destruction weights only when the pool is active', () => {
  const definitions = Object.fromEntries(
    rules.modifiers.map((d) => [d.id, d as Definition]),
  )
  for (const [baseItemId, weights] of Object.entries(rules.verifiedWeights)) {
    const state = { ...item('Bows', ['Thruds_Might']), baseItemId }
    const on = effectiveDefinitions(state, definitions)
    const off = effectiveDefinitions(
      { ...state, installedAugments: [] },
      definitions,
    )
    expect(Object.keys(weights).length).toBeGreaterThanOrEqual(8)
    for (const [id, weight] of Object.entries(weights)) {
      expect(on[id]!.weight).toBe(weight)
      expect(off[id]!.weight).toBe(0)
    }
    expect(
      on['augment:destruction:DestructionInfluenceElementalModifierEffect']!
        .weight,
    ).toBe(250)
  }
})

it('preserves the socket binding through a saved quarterstaff round trip', () => {
  const empty = item('Quarterstaves')
  const id = 'Legacy_of_The_Blood_Thorn'
  expect(canInstallAugment(empty, id, 0)).toBe(true)
  const staff = item('Quarterstaves', [id])
  for (const state of [staff, JSON.parse(JSON.stringify(staff))]) {
    expect(canInstallAugment(state, 'Perfect_Desert_Rune', 0)).toBe(false)
    expect(canInstallAugment(state, 'Perfect_Desert_Rune', 1)).toBe(true)
  }
})

it.each([
  ['0.5.5', '+2 to Level of all Spell Skills', 6, 12, 75],
  [
    'reviewed-equipment-1.0-v3-95041964ecce6682582f735a4f6ae9d548d76e6c8d4ea4c508904a4659614cf5',
    'After spending 200 Mana your next plant skill will be Overgrown',
    12,
    18,
    65,
  ],
  [
    'reviewed-equipment-1.0-v3-c320c8dec03e61e3db02e525a6be3413ce6692fbc543b79fbb0580d8456a0e14',
    'After spending 200 Mana your next plant skill will be Overgrown',
    12,
    18,
    65,
  ],
] as const)(
  'restores wand effects and amplification for %s',
  (identity, spell, lesser, perfect, boost) => {
    const effects = (...ids: string[]) =>
      installedAugmentEffects(
        item('Wands', ids),
        'en',
        false,
        {},
        identity,
      ).map((row) => row.english)
    expect(effects('Legacy_of_Lifesprig')).toEqual([spell])
    expect(effects('Lesser_Storm_Rune')[0]).toContain(`${lesser}%`)
    expect(effects('Perfect_Storm_Rune')[0]).toContain(`${perfect}%`)
    expect(effects('Legacy_of_Runeseekers_Call', 'Perfect_Storm_Rune')).toEqual(
      [
        `${boost}% increased effect of Socketed Runes`,
        `Gain ${Math.trunc((perfect * (100 + boost)) / 100)}% of Damage as Extra Lightning Damage`,
      ],
    )
  },
)

it('retains the old Rune of Acrobatics ID and separates its flask effect from Liberation', () => {
  const state = item('Wands', ['Rune_of_Acrobatics'])
  expect(installedAugmentEffects(state, 'en')[0]?.text).toBe('+1 Charm Slots')
  expect(
    installedAugmentEffects(
      state,
      'en',
      false,
      {},
      'reviewed-equipment-1.0-v3-f1d4dbc88e3a85bc84377ec0860512630a1d586c2c254a3033a0098b7cc0d318',
    )[0]?.text,
  ).toBe('Flasks gain 0.2 charges per Second')
})

it('retains localized slot labels and replaces both reviewed tooltip rows', () => {
  for (const locale of locales) {
    for (const id of ['Fox_Idol', 'Rune_of_Acrobatics']) {
      const lines = (terms[locale] as Record<string, { lines: string[] }>)[id]!
        .lines
      expect(lines).toHaveLength(2)
      expect(lines.join(' ')).not.toContain('display additional socketable')
    }
  }
  expect(terms.ko.Fox_Idol.lines[0]).toMatch(/^갑옷: .*다른 우상/)
  expect(terms.ko.Rune_of_Acrobatics.lines[0]).toMatch(/^무기: /)
})
