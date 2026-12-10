import { useId, useState } from 'react'
import { repeatContract } from '../../../../shared/contracts/public'
import { useI18n } from '../../../../shared/i18n/i18n'
import { CraftActionDialog } from '../../item-slot/CraftActionDialog'
import { CurrencyGradeSelect } from '../../item-slot/CurrencyGradeSelect'
import { customExaltMessages } from '../../custom-exalt/messages'
import { chaosRepeatControlMessages } from './messages'
import { chaosRepeatCurrencyIds, type ChaosRepeatCurrencyId } from './types'

export function ChaosRepeatDialog({
  busy,
  error,
  onChange,
  onApply,
  onClose,
}: {
  busy: boolean
  error: string
  onChange: () => void
  onApply: (id: ChaosRepeatCurrencyId, pattern: string) => void
  onClose: () => void
}) {
  const { locale } = useI18n()
  const text = chaosRepeatControlMessages[locale]
  const errorId = useId()
  const [rank, setRank] = useState(0)
  const [pattern, setPattern] = useState('')
  const valid =
    pattern.length > 0 && pattern.length <= repeatContract.patternLength
  return (
    <CraftActionDialog label={text.mode} busy={busy} onClose={onClose}>
      <form
        onSubmit={(event) => {
          event.preventDefault()
          if (valid && !busy) onApply(chaosRepeatCurrencyIds[rank]!, pattern)
        }}
      >
        <h2>
          x{repeatContract.maximumUses} · {text.mode}
        </h2>
        <CurrencyGradeSelect
          ids={chaosRepeatCurrencyIds}
          rank={rank}
          disabled={busy}
          onChange={(rank) => {
            setRank(rank)
            onChange()
          }}
        />
        <label>
          {text.pattern}
          <input
            value={pattern}
            disabled={busy}
            placeholder={text.patternPlaceholder}
            maxLength={repeatContract.patternLength}
            required
            autoComplete="off"
            spellCheck={false}
            aria-invalid={Boolean(error)}
            aria-describedby={error ? errorId : undefined}
            onChange={(event) => {
              setPattern(event.target.value)
              onChange()
            }}
          />
        </label>
        {error && (
          <p id={errorId} role="alert">
            {error}
          </p>
        )}
        <div className="custom-exalt-dialog__actions">
          <button type="button" disabled={busy} onClick={onClose}>
            {customExaltMessages[locale].cancel}
          </button>
          <button type="submit" disabled={busy || !valid}>
            {busy ? text.running : text.use}
          </button>
        </div>
      </form>
    </CraftActionDialog>
  )
}
