import { render, fireEvent, screen } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { RouteVersions } from './RouteVersions'

it('scrolls a long version list by dragging without selecting a version on release', () => {
  const select = vi.fn()
  render(
    <RouteVersions
      label="Version"
      indices={Array.from({ length: 15 }, (_, i) => i)}
      selected={0}
      onSelect={select}
    />,
  )
  const button = screen.getByRole('button', { name: 'Version XIV' })
  const rail = button.parentElement!
  rail.setPointerCapture = vi.fn()
  fireEvent.pointerDown(button, {
    pointerId: 1,
    pointerType: 'mouse',
    button: 0,
    clientX: 80,
  })
  fireEvent.pointerMove(rail, {
    pointerId: 1,
    pointerType: 'mouse',
    buttons: 1,
    clientX: 30,
  })
  fireEvent.pointerUp(rail)
  fireEvent.click(button, { detail: 1 })
  expect(rail.scrollLeft).toBe(50)
  expect(select).not.toHaveBeenCalled()
  button.focus()
  fireEvent.click(button, { detail: 0 })
  expect(select).toHaveBeenCalledWith(13)
})

it('has one tab stop and selects a neighboring version with the arrow keys', () => {
  const select = vi.fn()
  render(
    <RouteVersions
      label="Version"
      indices={[2, 7, 9]}
      selected={7}
      onSelect={select}
    />,
  )
  const buttons = screen.getAllByRole('button')
  expect(buttons.map((b) => b.tabIndex)).toEqual([-1, 0, -1])
  fireEvent.keyDown(screen.getByRole('button', { name: 'Version II' }), {
    key: 'ArrowRight',
  })
  expect(buttons[2]).toHaveFocus()
  expect(select).toHaveBeenCalledWith(9)
})
