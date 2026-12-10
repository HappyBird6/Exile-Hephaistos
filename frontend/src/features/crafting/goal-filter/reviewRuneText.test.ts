import { expect, it } from 'vitest'
import { reviewRuneText } from './reviewRuneText'

it('replaces only marked effect rows and retains the draft’s mixed line endings', () => {
  const before =
    'Preview (rune)\r\n--------\r\nItem Level: 84\nOld Rune (rune)\r\nGrants Skill: Spellslinger\nOther Rune (rune)\nRune: An observed augment'
  const current = ['New Rune (rune)', 'Rune: An observed augment']
  expect(reviewRuneText(before, current)).toEqual({
    previous: ['Old Rune (rune)', 'Other Rune (rune)'],
    current: ['New Rune (rune)'],
    text: 'Preview (rune)\r\n--------\r\nItem Level: 84\nNew Rune (rune)\r\nGrants Skill: Spellslinger\nRune: An observed augment',
  })
})
