import { expect, it } from 'vitest'
import { initialFixture } from '../../shared/test/craftingFixtures'
import type { AppliedItem, ConcreteItem } from './workbenchApi'
import { concreteInitial } from './workbenchApi'
import {
  currencyMaterial,
  verifyMaterialTransition,
} from './verifyMaterialTransition'

it.each([2, 3])(
  'verifies the Celestial Alloy removal denominator with %i occupied prefixes',
  (prefixCount) => {
    const prefix = initialFixture.modifiers.p!
    const target = 'equipment:prefix:alloy-accuracy-critical-chance-hybrid1-v2'
    const definitions = {
      ...initialFixture.modifiers,
      p2: { ...prefix, id: 'p2' },
      p3: { ...prefix, id: 'p3' },
      [target]: {
        ...prefix,
        id: target,
        stats: [
          { id: 'accuracy_rating', min: 327, max: 427 },
          { id: 'local_critical_strike_chance_+%', min: 5, max: 8 },
        ],
      },
    }
    const prefixes = ['p', 'p2', 'p3'].slice(0, prefixCount)
    const before: ConcreteItem = {
      ...concreteInitial(initialFixture),
      baseItemId:
        'Metadata/Items/Weapons/OneHandWeapons/OneHandMaces/FourOneHandMace7',
      rarity: 'RARE',
      implicits: [],
      explicits: [
        ...prefixes.map((modifierId) => ({ modifierId, values: { life: 17 } })),
        { modifierId: 's', values: { strength: 6 } },
      ],
    }
    const candidates = prefixCount === 3 ? prefixes : [...prefixes, 's']
    const values = {
      accuracy_rating: 327,
      'local_critical_strike_chance_+%': 5,
    }
    const result: AppliedItem = {
      action: 'CELESTIAL_ALLOY',
      applied: true,
      reason: '',
      rulesetIdentity: initialFixture.rulesetIdentity,
      ruleVersion: initialFixture.ruleVersion,
      ledgerVersion: 'fixture',
      snapshotId: before.snapshotId,
      state: {
        ...before,
        explicits: [
          ...before.explicits.slice(1),
          { modifierId: target, values },
        ],
      },
      events: [
        {
          kind: 'REMOVE',
          modifierId: 'p',
          selectionProbability: 1 / candidates.length,
          values: {},
        },
        { kind: 'ADD', modifierId: target, selectionProbability: 1, values },
      ],
      consumedOmens: [],
      remainingOmens: [],
      assumptions: [
        {
          id: 'uniform-removal-v1',
          candidateUnit: 'eligible explicit modifier instance',
          n: candidates.length,
          candidates,
          min: null,
          max: null,
          reason: 'Uniform removal assumption',
          sourceUrl: 'https://poe2db.tw/us/Celestial_Alloy',
        },
      ],
    }
    const context = currencyMaterial(before, 'CELESTIAL_ALLOY')
    expect(() =>
      verifyMaterialTransition(before, result, definitions, [], context),
    ).not.toThrow()
    result.events[0]!.selectionProbability = 1 / (prefixCount === 3 ? 4 : 2)
    expect(() =>
      verifyMaterialTransition(before, result, definitions, [], context),
    ).toThrow()
  },
)
