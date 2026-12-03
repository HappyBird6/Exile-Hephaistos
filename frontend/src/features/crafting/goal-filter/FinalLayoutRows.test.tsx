import { fireEvent, render, screen, within } from '@testing-library/react'
import { useState } from 'react'
import { expect, it } from 'vitest'
import { FinalLayoutRows } from './FinalLayoutRows'
import type { FinalLayout } from './types'

it('keeps four permanent rows independent of modifier goals and toggles each origin separately', () => {
  function Form() {
    const [layout, setLayout] = useState<FinalLayout>({})
    return (
      <FinalLayoutRows language="ko" layout={layout} onChange={setLayout} />
    )
  }
  render(<Form />)
  expect(screen.getAllByRole('group')).toHaveLength(4)
  const free = screen.getByRole('spinbutton', { name: '빈 접두어 개수' })
  expect(free).toHaveValue(null)
  fireEvent.change(free, { target: { value: '1' } })
  expect(free).toHaveValue(1)
  fireEvent.change(free, { target: { value: '' } })
  expect(free).toHaveValue(null)
  const crafted = within(screen.getByRole('group', { name: '제작 옵션 포함' }))
  const desecrated = within(
    screen.getByRole('group', { name: '훼손 옵션 포함' }),
  )
  expect(crafted.getByRole('button', { name: '포함' })).toHaveAttribute(
    'aria-pressed',
    'true',
  )
  fireEvent.click(crafted.getByRole('button', { name: '미포함' }))
  expect(crafted.getByRole('button', { name: '포함' })).toHaveAttribute(
    'aria-pressed',
    'false',
  )
  expect(crafted.getByRole('button', { name: '미포함' })).toHaveAttribute(
    'aria-pressed',
    'true',
  )
  expect(desecrated.getByRole('button', { name: '포함' })).toHaveAttribute(
    'aria-pressed',
    'true',
  )
  expect(screen.getAllByRole('button')).toHaveLength(4)
})
