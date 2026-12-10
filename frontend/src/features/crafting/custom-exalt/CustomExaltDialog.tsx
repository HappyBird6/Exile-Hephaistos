import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import type { Initial } from '../craftingApi'
import { useI18n } from '../../../shared/i18n/i18n'
import { localizedModifierText } from '../localizedModifiers'
import { modifierPoolMessages } from '../modifier-pool/modifierPoolMessages'
import { customExaltChoices } from './api'
import type { CustomExaltContext } from './api'
import {
  customExaltMessages,
  chanceText,
  exaltedActions,
  type ExaltedAction,
} from './messages'
import { CraftActionDialog } from '../item-slot/CraftActionDialog'
import { CurrencyGradeSelect } from '../item-slot/CurrencyGradeSelect'
import '../custom-exalt/custom-exalt.css'
const exaltCurrencyIds = [
  'Exalted_Orb',
  'Greater_Exalted_Orb',
  'Perfect_Exalted_Orb',
] as const

export function CustomExaltDialog({
  context,
  initial,
  busy,
  error,
  onApply,
  onGradeChange,
  onClose,
}: {
  context: CustomExaltContext
  initial: Initial
  busy: boolean
  error: string
  onApply: (modifierId: string, action: ExaltedAction) => void
  onGradeChange: () => void
  onClose: () => void
}) {
  const { locale, t } = useI18n(),
    text = customExaltMessages[locale]
  const [rank, setRank] = useState(0)
  const [selected, setSelected] = useState('')
  const action = exaltedActions[rank]!
  const rankedContext = { ...context, action }
  const choices = useQuery({
    queryKey: [
      'crafting',
      'custom-exalt',
      initial.rulesetIdentity,
      rankedContext,
    ],
    queryFn: ({ signal }) => customExaltChoices(rankedContext, initial, signal),
    retry: false,
  })
  const choice = choices.data?.find((c) => c.modifierId === selected)
  return (
    <CraftActionDialog label={text.title} busy={busy} onClose={onClose}>
      <form
        onSubmit={(e) => {
          e.preventDefault()
          if (choice && !busy) onApply(choice.modifierId, action)
        }}
      >
        <h2>
          <span className="custom-currency-art">
            <img src="/assets/currency/CurrencyAddModToRare.webp" alt="" />
            <b aria-hidden="true">C</b>
          </span>
          {text.title}
        </h2>
        <CurrencyGradeSelect
          ids={exaltCurrencyIds}
          rank={rank}
          disabled={busy}
          onChange={(rank) => {
            setRank(rank)
            setSelected('')
            onGradeChange()
          }}
        />
        <label>
          {text.choose}
          <select
            aria-label={text.choose}
            disabled={busy || !choices.data?.length}
            value={selected}
            onChange={(e) => setSelected(e.target.value)}
          >
            <option value="">—</option>
            {(['PREFIX', 'SUFFIX'] as const).map((side) => (
              <optgroup
                key={side}
                label={
                  modifierPoolMessages[locale][
                    side === 'PREFIX' ? 'prefix' : 'suffix'
                  ]
                }
              >
                {choices.data
                  ?.filter(
                    (c) => initial.modifiers[c.modifierId]?.affixType === side,
                  )
                  .map((c) => {
                    const d = initial.modifiers[c.modifierId]!
                    return (
                      <option key={c.modifierId} value={c.modifierId}>
                        {localizedModifierText(d, undefined, locale)}
                        {d.tier > 0 ? ` · T${d.tier}` : ''} ·{' '}
                        {chanceText(c.probability, locale)}
                      </option>
                    )
                  })}
              </optgroup>
            ))}
          </select>
        </label>
        {choice && (
          <p className="custom-exalt-dialog__chance">
            {text.chance}{' '}
            <strong>{chanceText(choice.probability, locale)}</strong>
          </p>
        )}
        {choices.isPending && (
          <p role="status">{t('ui.loading_modifier_data')}</p>
        )}
        {choices.data?.length === 0 && <p>{text.empty}</p>}
        {(error || choices.isError) && (
          <p role="alert">{error || text.error}</p>
        )}
        <div className="custom-exalt-dialog__actions">
          <button type="button" onClick={onClose} disabled={busy}>
            {text.cancel}
          </button>
          <button type="submit" disabled={!choice || busy}>
            {text.apply}
          </button>
        </div>
      </form>
    </CraftActionDialog>
  )
}
