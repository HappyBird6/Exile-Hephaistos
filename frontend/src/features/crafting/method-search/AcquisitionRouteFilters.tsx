import './method-search.css'
import { useI18n } from '../../../shared/i18n/i18n'
import { useState } from 'react'
import { acquisitionRouteMessages } from './acquisitionRouteMessages'

type Props = {
  lower: number
  cap: number
  lucky: boolean
  fracture: boolean
  setFracture: (value: boolean) => void
  setLower: (value: number) => void
  setCap: (value: number) => void
  setLucky: (checked: boolean) => void
}

export function AcquisitionRouteFilters({
  lower,
  cap,
  lucky,
  fracture,
  setFracture,
  setLower,
  setCap,
  setLucky,
}: Props) {
  const { locale } = useI18n()
  const text = acquisitionRouteMessages[locale]
  const [chanceInput, setChanceInput] = useState<string | null>(null)
  return (
    <div className="acquisition-route-filters">
      <label>
        {text.minimumChance} (%)
        <input
          type="number"
          min="0"
          max="100"
          step="any"
          placeholder={text.unlimited}
          value={
            chanceInput ?? (lower ? Number((lower * 100).toPrecision(7)) : '')
          }
          onChange={(e) => {
            if (e.target.validity.valid) {
              setChanceInput(e.target.value)
              setLower(Number(e.target.value) / 100)
            }
          }}
        />
      </label>
      <label>
        {text.fracture}
        <input
          type="checkbox"
          role="switch"
          checked={fracture}
          onChange={(e) => setFracture(e.target.checked)}
        />
      </label>
      <label>
        {text.maximumPrice}
        <input
          type="number"
          min="0"
          step="any"
          placeholder={text.unlimited}
          value={Number.isFinite(cap) ? cap : ''}
          onChange={(e) => {
            if (e.target.validity.valid)
              setCap(e.target.value === '' ? Infinity : e.target.valueAsNumber)
          }}
        />
      </label>
      <label>
        {text.showLucky}
        <input
          type="checkbox"
          role="switch"
          checked={lucky}
          onChange={(e) => setLucky(e.target.checked)}
        />
      </label>
    </div>
  )
}
