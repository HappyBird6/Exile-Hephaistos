import './method-search.css'
import { useI18n } from '../../../shared/i18n/i18n'
import { acquisitionRouteMessages } from './acquisitionRouteMessages'

type Props = {
  lucky: boolean
  fracture: boolean
  setFracture: (value: boolean) => void
  setLucky: (checked: boolean) => void
}

export function AcquisitionRouteFilters({
  lucky,
  fracture,
  setFracture,
  setLucky,
}: Props) {
  const { locale } = useI18n()
  const text = acquisitionRouteMessages[locale]
  return (
    <div className="acquisition-route-filters">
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
