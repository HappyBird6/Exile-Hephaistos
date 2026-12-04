import { describe, expect, it } from 'vitest'
import type { WorkbenchResource } from '../stash/stashTypes'
import { craftingMaterialDescription } from './craftingMaterialMessages'
import { craftingMaterialRule } from './craftingMaterialRules'

describe('crafting rule explanations', () => {
  const cases = [
    ['Exalted_Orb', 'Currency', 0, 'exalt'],
    ['Greater_Exalted_Orb', 'Currency', 2, 'previewExalt'],
    ['Fracturing_Orb', 'Currency', 2, 'fracture'],
    ['Artificers_Orb', 'Currency', 2, 'socket'],
    ['Omen_of_Dextral_Exaltation', 'Omen', 2, 'omen'],
    ['Omen_of_Dextral_Alchemy', 'Omen', 1, 'excluded'],
    ['Omen_of_Light', 'Omen', 1, 'excluded'],
    ['Essence_of_the_Breach', 'Essence', 2, 'replacement'],
  ] as const

  it.each(cases)(
    'classifies %s by its route support',
    (id, category, status, meaning) => {
      const resource: WorkbenchResource = { id, category, name: '', image: '' }
      expect(craftingMaterialRule(resource)).toEqual({ status, meaning })
    },
  )

  it('gives each locale distinct instructions for different actions', () => {
    for (const locale of [
      'en',
      'ko',
      'zh-CN',
      'zh-TW',
      'ja',
      'es',
      'ru',
      'th',
    ] as const) {
      const exalt = craftingMaterialDescription('exalt', locale)
      const fracture = craftingMaterialDescription('fracture', locale)
      expect(exalt.length).toBeGreaterThan(10)
      expect(fracture.length).toBeGreaterThan(10)
      expect(exalt).not.toBe(fracture)
    }
  })
})
