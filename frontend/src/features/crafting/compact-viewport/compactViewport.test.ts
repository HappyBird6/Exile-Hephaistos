import { expect, it } from 'vitest'
import { currencies } from '../currencies'

it('preserves the original tier columns and five family rows', () => {
  for (const [family, y] of [
    ['Orb_of_Transmutation', 40],
    ['Orb_of_Augmentation', 140],
    ['Regal_Orb', 240],
    ['Exalted_Orb', 340],
    ['Chaos_Orb', 440],
  ] as const) {
    for (const [index, prefix] of ['', 'Greater_', 'Perfect_'].entries()) {
      expect(
        currencies.find((c) => c.id === `${prefix}${family}`),
      ).toMatchObject({ x: 29 + 90 * index, y })
    }
  }
})
