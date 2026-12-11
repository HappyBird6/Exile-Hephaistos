import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import type { Initial } from '../craftingApi'
import { useI18n } from '../../../shared/i18n/i18n'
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
import { ModifierChoicePicker } from '../item-slot/ModifierChoicePicker'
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
  const [selected, setSelected] = useState<string | null>(null)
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
  const candidates = (choices.data ?? []).filter(
    (choice) => initial.modifiers[choice.modifierId]!.affixType !== 'NONE',
  )
  const choice = candidates.find((c) => c.modifierId === selected)
  const unavailable = choices.isFetching || choices.isError
  return (
    <CraftActionDialog label={text.title} busy={busy} onClose={onClose}>
      <form
        onSubmit={(e) => {
          e.preventDefault()
          if (choice && !busy && !unavailable)
            onApply(choice.modifierId, action)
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
            setSelected(null)
            onGradeChange()
          }}
        />
        <ModifierChoicePicker
          key={action}
          label={text.choose}
          candidates={candidates.map(
            (candidate) => initial.modifiers[candidate.modifierId]!,
          )}
          disabled={busy || unavailable}
          selection={{
            mode: 'tier',
            value: choice?.modifierId ?? null,
            onSelect: setSelected,
          }}
        />
        {choice && !unavailable && (
          <p className="custom-exalt-dialog__chance">
            {text.chance}{' '}
            <strong>{chanceText(choice.probability, locale)}</strong>
          </p>
        )}
        {choices.isFetching && (
          <p role="status">{t('ui.loading_modifier_data')}</p>
        )}
        {choices.isSuccess && candidates.length === 0 && <p>{text.empty}</p>}
        {(error || choices.isError) && (
          <p role="alert">{error || text.error}</p>
        )}
        <div className="custom-exalt-dialog__actions">
          <button type="button" onClick={onClose} disabled={busy}>
            {text.cancel}
          </button>
          <button type="submit" disabled={!choice || busy || unavailable}>
            {text.apply}
          </button>
        </div>
      </form>
    </CraftActionDialog>
  )
}
