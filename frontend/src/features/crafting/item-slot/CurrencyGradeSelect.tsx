import { useI18n } from '../../../shared/i18n/i18n'
import { currencyNames } from '../currencyNames'
import { currencies } from '../currencies'
import type { CurrencyRank } from '../custom-exalt/messages'
import { specialCraftMessages } from './specialCraftMessages'
import './craft-choice-picker.css'

const grades: readonly CurrencyRank[] = ['I', 'II', 'III']

export function CurrencyGradeSelect({
  ids,
  rank,
  disabled,
  onChange,
}: {
  ids: readonly [
    keyof typeof currencyNames,
    keyof typeof currencyNames,
    keyof typeof currencyNames,
  ]
  rank: number
  disabled: boolean
  onChange: (rank: number) => void
}) {
  const { locale, name } = useI18n()
  return (
    <div
      className="craft-grade-picker"
      role="group"
      aria-label={specialCraftMessages[locale].grade}
    >
      {ids.map((id, index) => (
        <button
          type="button"
          key={id}
          aria-label={name(id, currencyNames[id])}
          aria-pressed={rank === index}
          disabled={disabled}
          onClick={() => {
            if (rank !== index) onChange(index)
          }}
        >
          <img
            src={currencies.find((currency) => currency.id === id)?.image}
            alt=""
          />
          <span aria-hidden="true">{grades[index]}</span>
        </button>
      ))}
    </div>
  )
}
