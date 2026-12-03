import { useRef } from 'react'

const numerals = [
  [1000, 'M'],
  [900, 'CM'],
  [500, 'D'],
  [400, 'CD'],
  [100, 'C'],
  [90, 'XC'],
  [50, 'L'],
  [40, 'XL'],
  [10, 'X'],
  [9, 'IX'],
  [5, 'V'],
  [4, 'IV'],
  [1, 'I'],
] as const

function roman(number: number) {
  let result = ''
  for (const [value, symbol] of numerals) {
    result += symbol.repeat(Math.floor(number / value))
    number %= value
  }
  return result
}

export function RouteVersions({
  label,
  indices,
  selected,
  onSelect,
}: {
  label: string
  indices: number[]
  selected: number
  onSelect: (index: number) => void
}) {
  const drag = useRef<{ x: number; left: number } | null>(null)
  const moved = useRef(false)
  return (
    <div className="route-versions" role="group" aria-label={label}>
      <span>{label} :</span>
      <div
        className="route-versions__rail"
        onPointerDown={(e) => {
          moved.current = false
          if (e.pointerType !== 'mouse' || e.button !== 0) return
          drag.current = { x: e.clientX, left: e.currentTarget.scrollLeft }
        }}
        onPointerMove={(e) => {
          if (!drag.current || !e.buttons) return
          const delta = e.clientX - drag.current.x
          if (!moved.current && Math.abs(delta) < 5) return
          moved.current = true
          e.currentTarget.setPointerCapture(e.pointerId)
          e.currentTarget.scrollLeft = drag.current.left - delta
        }}
        onPointerUp={() => {
          drag.current = null
        }}
        onPointerCancel={() => {
          drag.current = null
        }}
        onClickCapture={(e) => {
          if (moved.current && e.detail > 0) {
            moved.current = false
            e.stopPropagation()
          }
        }}
      >
        {indices.map((index, i) => (
          <button
            key={index}
            type="button"
            className="wb-session-card__overview"
            aria-label={label + ' ' + roman(i + 1)}
            aria-pressed={index === selected}
            tabIndex={index === selected ? 0 : -1}
            onKeyDown={(e) => {
              if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return
              e.preventDefault()
              const next =
                (i + (e.key === 'ArrowRight' ? 1 : -1) + indices.length) %
                indices.length
              const sibling = e.currentTarget.parentElement?.children[next]
              if (sibling instanceof HTMLButtonElement) sibling.focus()
              const nextIndex = indices[next]
              if (nextIndex !== undefined) onSelect(nextIndex)
            }}
            onClick={() => onSelect(index)}
          >
            {roman(i + 1)}
          </button>
        ))}
      </div>
    </div>
  )
}
