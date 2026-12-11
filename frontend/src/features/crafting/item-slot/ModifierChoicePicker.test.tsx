import { fireEvent, render, screen, within } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { setLocale } from '../../../shared/i18n/i18n'
import type { Definition } from '../craftingApi'
import { ModifierChoicePicker } from './ModifierChoicePicker'

const high: Definition = {
  id: 'damage-high',
  name: 'Damage high',
  text: 'Adds (3—4) to (6—7) Cold Damage',
  tier: 1,
  affixType: 'PREFIX',
  familyIds: ['ColdDamage'],
  stats: [
    { id: 'min_cold', min: 3, max: 4 },
    { id: 'max_cold', min: 6, max: 7 },
  ],
}
const low: Definition = {
  ...high,
  id: 'damage-low',
  tier: 2,
  text: 'Adds (1—2) to (4—5) Cold Damage',
  stats: [
    { id: 'min_cold', min: 1, max: 2 },
    { id: 'max_cold', min: 4, max: 5 },
  ],
}
const other: Definition = {
  ...high,
  id: 'damage-other',
  familyIds: ['OtherColdDamage'],
}
const fixed: Definition = {
  id: 'fixed',
  tier: 0,
  name: 'Fixed',
  text: 'Can use an additional Rune',
  affixType: 'SUFFIX',
  familyIds: ['Rune'],
}

it('keeps identical wording in separate families and expands exact tier ranges beneath the selected row', () => {
  setLocale('en')
  const onSelect = vi.fn()
  render(
    <ModifierChoicePicker
      label="Choose modifier"
      candidates={[low, high, other, fixed]}
      selection={{ mode: 'tier', value: null, onSelect }}
      disabled={false}
    />,
  )
  const prefixes = screen.getByRole('region', { name: 'Prefixes' })
  const suffixes = screen.getByRole('region', { name: 'Suffixes' })
  const families = within(prefixes).getAllByRole('button', {
    name: 'Adds # to # Cold Damage',
  })
  expect(families).toHaveLength(2)
  fireEvent.click(families[0]!)
  expect(families[0]).toHaveAttribute('aria-expanded', 'true')
  const details = document.getElementById(
    families[0]!.getAttribute('aria-controls')!,
  )!
  expect(families[0]!.nextElementSibling).toBe(details)
  expect(onSelect).not.toHaveBeenCalled()
  expect(
    within(details).getByRole('button', {
      name: 'T1 Adds (3—4) to (6—7) Cold Damage',
    }),
  ).toBeVisible()
  fireEvent.click(
    within(details).getByRole('button', {
      name: 'T2 Adds (1—2) to (4—5) Cold Damage',
    }),
  )
  expect(onSelect).toHaveBeenLastCalledWith('damage-low')
  fireEvent.click(families[1]!)
  fireEvent.click(
    within(prefixes).getByRole('button', {
      name: 'T1 Adds (3—4) to (6—7) Cold Damage',
    }),
  )
  expect(onSelect).toHaveBeenLastCalledWith('damage-other')
  fireEvent.click(within(suffixes).getByRole('button', { name: fixed.text }))
  const single = within(suffixes).getAllByRole('button', { name: fixed.text })
  expect(single).toHaveLength(2)
  fireEvent.click(single[1]!)
  expect(onSelect).toHaveBeenLastCalledWith('fixed')
  expect(suffixes).not.toHaveTextContent('T0')
})

it('selects the eligible family IDs without requiring a tier in family mode', () => {
  setLocale('en')
  const onSelect = vi.fn()
  render(
    <ModifierChoicePicker
      label="Choose modifier"
      candidates={[low, high, other]}
      selection={{ mode: 'family', value: null, onSelect }}
      disabled={false}
    />,
  )
  const [family] = screen.getAllByRole('button', {
    name: 'Adds # to # Cold Damage',
  })
  fireEvent.click(family!)
  expect(onSelect).toHaveBeenCalledWith({
    id: expect.any(String),
    modifierIds: ['damage-high', 'damage-low'],
  })
  expect(screen.queryByRole('button', { name: /T1/ })).toBeNull()
  expect(
    within(screen.getByRole('region', { name: 'Suffixes' })).queryByRole(
      'button',
    ),
  ).toBeNull()
})
