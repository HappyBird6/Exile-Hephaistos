import { useI18n } from '../../../shared/i18n/i18n'
import { currencyNames } from '../currencyNames'
import { specialCraftMessages } from './specialCraftMessages'

export function CurrencyGradeSelect({
  ids,
  rank,
  disabled,
  onChange,
}: {
  ids: readonly (keyof typeof currencyNames)[]
  rank: number
  disabled: boolean
  onChange: (rank: number) => void
}) {
  const { locale, name } = useI18n()
  return (
    <select
      aria-label={specialCraftMessages[locale].grade}
      disabled={disabled}
      value={rank}
      onChange={(event) => onChange(Number(event.target.value))}
    >
      {ids.map((id, index) => (
        <option value={index} key={id}>
          {name(id, currencyNames[id])}
        </option>
      ))}
    </select>
  )
}
