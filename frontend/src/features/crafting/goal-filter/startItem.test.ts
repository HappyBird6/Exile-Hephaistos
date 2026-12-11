import { describe, expect, it } from 'vitest'
import { initialFixture } from '../../../shared/test/craftingFixtures'
import { concreteInitial } from '../workbenchApi'
import type { ConcreteItem } from '../workbenchApi'
import type { Definition, Initial } from '../craftingApi'
import jewelDefinitions from '../basicJewelDefinitions.json'
import reveal from '../manualRevealDefinitions.json'
import { baseClass, baseSlugs, newBaseSelectionAllowed } from '../baseRegistry'
import { topBase } from '../topBases'
import {
  appendStartModifier,
  eligibleStartModifiers,
  startClassMatches,
  startItemIssues,
  startBases,
  startCard,
  startText,
} from './startItem'

it('offers every reviewed registry base exactly once with its canonical class and name', () => {
  expect(new Set(startBases.map(([key]) => key)).size).toBe(startBases.length)
  expect(startBases.map(([key]) => key).sort()).toEqual(
    Object.keys(baseSlugs).filter(newBaseSelectionAllowed).sort(),
  )
  for (const [key, itemClass, name] of startBases) {
    const base = topBase(key)
    if (base) {
      expect(itemClass).toBe(baseClass(key))
      expect(name).toBe(base.name)
    }
  }
})

const equipment: Initial = {
  ...initialFixture,
  state: {
    ...initialFixture.state,
    baseItemId: 'Metadata/Items/Rings/FourRing1',
  },
}
const ruby: Initial = {
  ...initialFixture,
  state: {
    ...initialFixture.state,
    baseItemId: 'Metadata/Items/Jewels/JewelStr',
    implicits: [],
  },
  modifiers: {
    ...Object.fromEntries(
      reveal.bases['Metadata/Items/Jewels/JewelStr'].map((id) => [
        id,
        (reveal.definitions as Record<string, Definition>)[id]!,
      ]),
    ),
    ...(Object.fromEntries(
      Object.entries(jewelDefinitions)
        .filter(([, d]) => d.baseItemId === 'Metadata/Items/Jewels/JewelStr')
        .map(([id, d]) => [
          id,
          {
            id,
            name: id,
            text: id,
            tier: 1,
            affixType: d.affixType,
            familyIds: d.familyIds,
            stats: d.stats,
            layer: 'EXPLICIT',
            tags: d.crafted ? ['crafted'] : [],
          },
        ]),
    ) as Record<string, Definition>),
  },
}
function add(item: ConcreteItem, definition: Definition): ConcreteItem {
  return appendStartModifier({ ...item, rarity: 'RARE' }, definition)
}
function ordinary(initial: Initial, item: ConcreteItem, side: string) {
  return eligibleStartModifiers(initial, item).find(
    (d) => d.affixType === side && !d.tags?.includes('crafted'),
  )!
}
describe('Starting item catalog validation', () => {
  it('uses catalog capacities rather than assumed equipment limits and never promotes rarity', () => {
    const initial: Initial = {
      ...equipment,
      baseRules: {
        magicPrefixes: 2,
        magicSuffixes: 0,
        rarePrefixes: 4,
        rareSuffixes: 2,
      },
    }
    const normal = concreteInitial(initial)
    expect(eligibleStartModifiers(initial, normal)).toEqual([])
    const magic: ConcreteItem = { ...normal, rarity: 'MAGIC' }
    expect(
      eligibleStartModifiers(initial, magic).map((d) => d.affixType),
    ).toEqual(['PREFIX'])
    const second = {
      ...initial.modifiers.p!,
      id: 'second',
      familyIds: ['second'],
    }
    initial.modifiers = { ...initial.modifiers, second }
    const two: ConcreteItem = {
      ...add(add(magic, initial.modifiers.p!), second),
      rarity: 'MAGIC',
    }
    expect(startItemIssues(initial, two)).toEqual([])
    expect(eligibleStartModifiers(initial, two)).toEqual([])
    expect(two.rarity).toBe('MAGIC')
    expect(startItemIssues(initial, { ...two, rarity: 'NORMAL' })).not.toEqual(
      [],
    )
    expect(
      startItemIssues(initial, { ...magic, conditions: ['CORRUPTED'] }),
    ).not.toEqual([])
    const missingRules = { ...initial }
    delete missingRules.baseRules
    expect(startItemIssues(missingRules, magic)).not.toEqual([])
  })
  it('uses exact known class aliases without matching other classes or names', () => {
    expect(startClassMatches('Amulets', 'Amulet')).toBe(true)
    expect(startClassMatches('Amulets', 'Amulets')).toBe(true)
    expect(startClassMatches('Amulets', 'Unknown Amulet')).toBe(false)
    expect(startClassMatches('Rings', 'Amulet')).toBe(false)
  })
  it('permits non-Solar equipment definitions and rejects conflicts, stat errors and wrong snapshots', () => {
    const normal: ConcreteItem = {
      ...concreteInitial(equipment),
      rarity: 'RARE',
    }
    const rare = add(normal, ordinary(equipment, normal, 'PREFIX'))
    expect(startItemIssues(equipment, rare)).toEqual([])
    expect(
      eligibleStartModifiers(equipment, rare).some((d) => d.id === 'p'),
    ).toBe(false)
    expect(
      startItemIssues(equipment, { ...rare, snapshotId: 'other' }),
    ).not.toEqual([])
    expect(
      startItemIssues(equipment, {
        ...rare,
        explicits: [...rare.explicits, ...rare.explicits],
      }),
    ).not.toEqual([])
    expect(
      startItemIssues(equipment, {
        ...rare,
        explicits: [{ modifierId: 'p', values: { life: 21 } }],
      }),
    ).not.toEqual([])
    expect(
      startItemIssues(equipment, {
        ...rare,
        explicits: [{ modifierId: 'p', values: { other: 10 } }],
      }),
    ).not.toEqual([])
  })
  it('validates Normal/Magic/Rare equipment capacities against catalog instances', () => {
    const initial = { ...equipment, modifiers: { ...equipment.modifiers } }
    for (let i = 0; i < 4; i++)
      initial.modifiers[`p${i}`] = {
        ...initialFixture.modifiers.p!,
        id: `p${i}`,
        familyIds: [`family${i}`],
      }
    let item = concreteInitial(initial)
    for (let i = 0; i < 3; i++) item = add(item, initial.modifiers[`p${i}`]!)
    expect(startItemIssues(initial, item)).toEqual([])
    expect(
      eligibleStartModifiers(initial, item).filter(
        (d) => d.affixType === 'PREFIX',
      ),
    ).toEqual([])
    expect(
      startItemIssues(initial, add(item, initial.modifiers.p3!)),
    ).not.toEqual([])
    expect(startItemIssues(initial, { ...item, rarity: 'MAGIC' })).not.toEqual(
      [],
    )
    expect(startItemIssues(initial, { ...item, rarity: 'NORMAL' })).not.toEqual(
      [],
    )
  })
  it('reuses jewel insertion limits and rejects a third ordinary prefix', () => {
    let item: ConcreteItem = { ...concreteInitial(ruby), rarity: 'RARE' }
    item = add(item, ordinary(ruby, item, 'PREFIX'))
    item = add(item, ordinary(ruby, item, 'PREFIX'))
    expect(startItemIssues(ruby, item)).toEqual([])
    expect(
      eligibleStartModifiers(ruby, item).filter(
        (d) => d.affixType === 'PREFIX' && !d.tags?.includes('crafted'),
      ),
    ).toEqual([])
    item = add(item, ordinary(ruby, item, 'SUFFIX'))
    item = add(item, ordinary(ruby, item, 'SUFFIX'))
    expect(startItemIssues(ruby, item)).toEqual([])
    expect(eligibleStartModifiers(ruby, item)).toEqual([])
  })
  it('allows a reviewed Crafted capacity grant, preserves valid cap-loss state, and blocks a second Crafted modifier', () => {
    let item: ConcreteItem = { ...concreteInitial(ruby), rarity: 'RARE' }
    const grant = Object.values(ruby.modifiers).find((d) =>
      d.id.endsWith(':crafted:CraftedJewelAdditionalPrefixAllowed'),
    )!
    item = add(item, grant)
    for (let i = 0; i < 3; i++) item = add(item, ordinary(ruby, item, 'PREFIX'))
    expect(startItemIssues(ruby, item)).toEqual([])
    expect(
      eligibleStartModifiers(ruby, item).some((d) =>
        d.tags?.includes('crafted'),
      ),
    ).toBe(false)
    const lost = {
      ...item,
      explicits: item.explicits.filter((m) => m.modifierId !== grant.id),
    }
    expect(startItemIssues(ruby, lost)).toEqual([])
    expect(
      eligibleStartModifiers(ruby, lost).some((d) => d.affixType === 'PREFIX'),
    ).toBe(false)
  })
})

it('accepts one Rare explicit lock, preserves its slot/family, card and copy marker, and rejects invalid locks', () => {
  const base = concreteInitial(equipment)
  const item: ConcreteItem = {
    ...base,
    rarity: 'RARE',
    explicits: [{ modifierId: 'p', values: { life: 15 }, fractured: true }],
  }
  expect(startItemIssues(equipment, item)).toEqual([])
  expect(eligibleStartModifiers(equipment, item).map((m) => m.id)).toEqual([
    's',
  ])
  expect(startItemIssues(equipment, { ...item, rarity: 'MAGIC' })).not.toEqual(
    [],
  )
  expect(
    startItemIssues(equipment, {
      ...item,
      explicits: [
        ...item.explicits,
        { modifierId: 's', values: { strength: 5 }, fractured: true },
      ],
    }),
  ).not.toEqual([])
  expect(
    startItemIssues(equipment, {
      ...item,
      implicits: item.implicits.map((m) => ({ ...m, fractured: true })),
    }),
  ).not.toEqual([])
  expect(
    startCard(startBases[0]!, item, equipment.modifiers).modifiers.at(-1),
  ).toMatchObject({ fractured: true })
  expect(startText(startBases[0]!, item, equipment.modifiers)).toContain(
    '+15 to maximum Life (fractured)',
  )
  const full = {
    ...equipment,
    baseRules: { ...equipment.baseRules!, rarePrefixes: 1 },
  }
  expect(
    eligibleStartModifiers(full, item).every((m) => m.affixType !== 'PREFIX'),
  ).toBe(true)
})

it('excludes retired options from new choices and displays them on existing items', () => {
  const retired: Definition = {
    ...initialFixture.modifiers.p!,
    requiredItemLevel: 65,
    tags: ['retired_1_0'],
  }
  const initial = {
    ...equipment,
    modifiers: { ...equipment.modifiers, [retired.id]: retired },
  }
  const item: ConcreteItem = {
    ...concreteInitial(initial),
    rarity: 'RARE',
    itemLevel: 65,
  }
  const choices = eligibleStartModifiers(initial, item)
  expect(choices).toContain(initial.modifiers.s)
  expect(choices).not.toContain(retired)

  const existing = appendStartModifier(item, retired)
  expect(startItemIssues(initial, existing)).toEqual([])
  expect(
    startCard(startBases[0]!, existing, initial.modifiers).modifiers,
  ).toContainEqual(expect.objectContaining({ id: retired.id }))
})

it('keeps the slot and source when selecting an already revealed starting modifier', () => {
  const definition: Definition = {
    ...Object.values(initialFixture.modifiers).find(
      (m) => m.affixType === 'PREFIX',
    )!,
    id: 'reveal:example',
    tags: ['reveal_only', 'otherworldly'],
  }
  const initial = {
    ...initialFixture,
    modifiers: { ...initialFixture.modifiers, [definition.id]: definition },
  }
  const rare: ConcreteItem = {
    ...concreteInitial(initial),
    rarity: 'RARE',
    explicits: [],
  }
  expect(eligibleStartModifiers(initial, rare)).toContain(definition)
  expect(
    eligibleStartModifiers(initial, { ...rare, rarity: 'MAGIC' }),
  ).not.toContain(definition)
  const held = appendStartModifier(rare, definition)
  expect(held.desecrated).toEqual([
    {
      id: 'selected-0',
      side: 'PREFIX',
      modifierId: definition.id,
      revealPool: 'ALTERED',
    },
  ])
  expect(startItemIssues(initial, held)).toEqual([])
  expect(startItemIssues(initial, { ...held, explicits: [] })).not.toEqual([])
})

it('writes both Amanamu rolls under one desecrated prefix header', () => {
  const id = 'reveal:AbyssModWandAmanamuPrefixHybridSpellAndMinionDamage'
  const definition: Definition = {
    ...initialFixture.modifiers.p!,
    id,
    name: "Amanamu's",
    tier: 0,
    text: '(55-64)% increased Spell Damage\nMinions deal (55-64)% increased Damage',
    stats: [0, 1].map((index) => ({
      id: `display_reveal_value_${index}`,
      min: 55,
      max: 64,
    })),
  }
  const item: ConcreteItem = {
    ...concreteInitial(equipment),
    rarity: 'RARE',
    explicits: [
      {
        modifierId: id,
        values: { display_reveal_value_0: 56, display_reveal_value_1: 63 },
      },
    ],
    desecrated: [{ id: 'amanamu', side: 'PREFIX', modifierId: id }],
  }
  const wand = startBases.find(([key]) => key === 'dueling')!
  expect(startText(wand, item, { [id]: definition })).toContain(
    `{ Desecrated Prefix Modifier "Amanamu's" }\n56% increased Spell Damage (desecrated)\nMinions deal 63% increased Damage (desecrated)`,
  )
})
