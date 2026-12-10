import { expect, it } from 'vitest'
import { reviewRuneText } from './reviewRuneText'
import type { Modifier } from '../itemModels'

function runeRow(
  number: number,
  raw: string,
  metadata: Modifier['metadata'] = null,
): Modifier {
  return {
    source: { number, raw, section: 1, kind: 'CONTENT' },
    metadata,
    type: 'RUNE',
    text: raw.replace(/ \(rune\)$/, ''),
    affix: null,
    tier: null,
    affixName: null,
  }
}

it('replaces only parsed effect rows and retains the draft’s mixed line endings', () => {
  const before =
    'Preview (rune)\r\n--------\r\nItem Level: 84\nOld Rune (rune)\r\nGrants Skill: Spellslinger\nOther Rune (rune)\nRune: An observed augment'
  const parsed = {
    text: { originalText: before, lines: [] },
    modifiers: [runeRow(4, 'Old Rune (rune)'), runeRow(6, 'Other Rune (rune)')],
  }
  const current = ['New Rune']
  const named = 'Rune: An observed augment'
  expect(
    reviewRuneText(parsed, current, [{ original: named, rendered: named }]),
  ).toEqual({
    previous: ['Old Rune (rune)', 'Other Rune (rune)'],
    current: ['New Rune (rune)'],
    text: 'Preview (rune)\r\n--------\r\nItem Level: 84\nNew Rune (rune)\r\nGrants Skill: Spellslinger\nRune: An observed augment',
  })
})

it('uses header-only Rune rows and removes an orphaned Rune header', () => {
  const header = {
    raw: '{ Rune Modifier }',
    number: 2,
    kind: 'CONTENT' as const,
    section: 1,
  }
  const parsed = {
    text: {
      originalText:
        '--------\r\n{ Rune Modifier }\n6% Extra Fire\r\n--------\n{ Rune Modifier }\nExtra Armour\n--------\nItem Level: 84',
      lines: [],
    },
    modifiers: [
      runeRow(3, '6% Extra Fire', header),
      runeRow(6, 'Extra Armour', { ...header, number: 5 }),
    ],
  }
  expect(reviewRuneText(parsed, ['12% Extra Fire'], [])?.text).toBe(
    '--------\r\n{ Rune Modifier }\n12% Extra Fire\r\n--------\n--------\nItem Level: 84',
  )
})

it('keeps unchanged effects in place when the catalog lists a different order', () => {
  const header = {
    raw: '{ Rune Modifier }',
    number: 1,
    kind: 'CONTENT' as const,
    section: 1,
  }
  const parsed = {
    text: {
      originalText: '{ Rune Modifier }\n+15 to Strength\n6% Extra Fire',
      lines: [],
    },
    modifiers: [
      runeRow(2, '+15 to Strength', header),
      runeRow(3, '6% Extra Fire', header),
    ],
  }
  expect(
    reviewRuneText(parsed, ['12% Extra Fire', '+15 to Strength'], [])?.text,
  ).toBe('{ Rune Modifier }\n+15 to Strength\n12% Extra Fire')
})

it.each([4, 5])(
  'retains the %i%% unidentified effect and its original formatting under a shared Rune header',
  (amount) => {
    const header = {
      raw: '{ Rune Modifier }',
      number: 1,
      kind: 'CONTENT' as const,
      section: 1,
    }
    const line = (value: number) =>
      `  ${value}% increased Damage while stationary `
    const observed = line(amount)
    const parsed = {
      text: {
        originalText: `${header.raw}\r\n${observed}\n+14 to Strength`,
        lines: [],
      },
      modifiers: [
        runeRow(2, observed, header),
        runeRow(3, '+14 to Strength', header),
      ],
    }
    expect(
      reviewRuneText(
        parsed,
        ['+15 to Strength'],
        [
          {
            original: `${header.raw}\n${line(4)}`,
            rendered: `${header.raw}\n${line(5)}`,
          },
        ],
      ),
    ).toEqual({
      previous: ['+14 to Strength'],
      current: ['+15 to Strength (rune)'],
      text: `${header.raw}\r\n${observed}\n+15 to Strength`,
    })
  },
)
