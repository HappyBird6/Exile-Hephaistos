import { useId, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { repeatContract } from '../../../../shared/contracts/public'
import { useI18n } from '../../../../shared/i18n/i18n'
import { CraftActionDialog } from '../../item-slot/CraftActionDialog'
import { CurrencyGradeSelect } from '../../item-slot/CurrencyGradeSelect'
import { ModifierChoicePicker } from '../../item-slot/ModifierChoicePicker'
import { chanceText, customExaltMessages } from '../../custom-exalt/messages'
import { localizedModifierChoiceText } from '../../localizedModifiers'
import type { Initial } from '../../craftingApi'
import type { ChaosRepeatAction } from '../chaosRepeatReceipt'
import {
  previewCustomChaos,
  type CustomChaosChoice,
  type CustomChaosContext,
} from '../api/customChaos'
import type { ChaosRepeatCondition } from '../api/types'
import { chaosRepeatControlMessages } from './messages'
import { customChaosMessages } from './customChaosMessages'
import { chaosRepeatCurrencyIds, type ChaosRepeatCurrencyId } from './types'
import './custom-chaos.css'

const actions = ['CHAOS', 'GREATER_CHAOS', 'PERFECT_CHAOS'] as const

export type RepeatSettings = {
  rank: number
  pattern: string
  usePattern: boolean
}

export function ChaosRepeatDialog({
  busy,
  error,
  settings,
  context,
  initial,
  onChange,
  onClose,
  onApply,
  onChoose,
}: {
  busy: boolean
  error: string
  settings: RepeatSettings
  context: CustomChaosContext
  initial: Initial
  onChange: (settings: RepeatSettings) => void
  onApply: (id: ChaosRepeatCurrencyId, condition: ChaosRepeatCondition) => void
  onChoose: (action: ChaosRepeatAction, choice: CustomChaosChoice) => void
  onClose: () => void
}) {
  const { locale, t } = useI18n()
  const text = chaosRepeatControlMessages[locale]
  const copy = customChaosMessages(locale)
  const common = customExaltMessages[locale]
  const { rank, pattern, usePattern } = settings
  const action = actions[rank]!
  const errorId = useId()
  const [mode, setMode] = useState<'repeat' | 'choice'>('repeat')
  const [family, setFamily] = useState<{
    id: string
    modifierIds: string[]
  } | null>(null)
  const [slotId, setSlotId] = useState<string | null>(null)
  const [modifierId, setModifierId] = useState<string | null>(null)
  const selectingRepeatTarget = mode === 'repeat' && !usePattern
  const needPreview = mode === 'choice' || selectingRepeatTarget
  const preview = useQuery({
    queryKey: [
      'crafting',
      'custom-chaos',
      initial.rulesetIdentity,
      context,
      action,
    ],
    queryFn: ({ signal }) =>
      previewCustomChaos(context, action, initial, signal),
    enabled: needPreview,
    retry: false,
  })
  const data =
    needPreview && !preview.isFetching && !preview.isError
      ? preview.data
      : undefined
  const removal = data?.removals.find((r) => r.slotId === slotId)
  const addition = removal?.additions.find((a) => a.modifierId === modifierId)
  const probability =
    removal && addition ? removal.probability * addition.probability : undefined
  const repeatTarget =
    data?.status === 'READY'
      ? family?.modifierIds.find((id) => data.repeatTargets.includes(id))
      : undefined
  const condition: ChaosRepeatCondition | undefined = usePattern
    ? pattern.length > 0 && pattern.length <= repeatContract.patternLength
      ? { pattern }
      : undefined
    : repeatTarget
      ? { targetModifierId: repeatTarget }
      : undefined
  const choice =
    removal && addition && probability !== undefined
      ? {
          removedSlotId: removal.slotId,
          removedModifierId: removal.modifierId,
          modifierId: addition.modifierId,
          probability,
        }
      : undefined
  const canSubmit = !busy && (mode === 'repeat' ? !!condition : !!choice)
  const title = (id: string | null) =>
    id === null
      ? copy.hidden
      : localizedModifierChoiceText(initial.modifiers[id]!, locale)
  return (
    <CraftActionDialog label={copy.title} busy={busy} onClose={onClose}>
      <form
        onSubmit={(event) => {
          event.preventDefault()
          if (!canSubmit) return
          if (mode === 'repeat' && condition)
            onApply(chaosRepeatCurrencyIds[rank]!, condition)
          if (mode === 'choice' && choice) onChoose(action, choice)
        }}
      >
        <h2>{copy.title}</h2>
        <div
          className="custom-chaos-modes"
          role="group"
          aria-label={copy.title}
        >
          {(['repeat', 'choice'] as const).map((next) => (
            <button
              key={next}
              type="button"
              aria-pressed={mode === next}
              disabled={busy}
              onClick={() => {
                setMode(next)
                onChange(settings)
              }}
            >
              {copy[next]}
            </button>
          ))}
        </div>
        <CurrencyGradeSelect
          ids={chaosRepeatCurrencyIds}
          rank={rank}
          disabled={busy}
          onChange={(rank) => {
            setFamily(null)
            setSlotId(null)
            setModifierId(null)
            onChange({ ...settings, rank })
          }}
        />
        {mode === 'repeat' && (
          <>
            <label className="custom-chaos-condition">
              <input
                type="checkbox"
                checked={usePattern}
                disabled={busy}
                onChange={(event) =>
                  onChange({ ...settings, usePattern: event.target.checked })
                }
              />
              {copy.usePattern}
            </label>
            <label>
              {text.pattern}
              <input
                value={pattern}
                disabled={busy || !usePattern}
                placeholder={text.patternPlaceholder}
                maxLength={repeatContract.patternLength}
                required={usePattern}
                autoComplete="off"
                spellCheck={false}
                aria-invalid={usePattern && Boolean(error)}
                aria-describedby={usePattern && error ? errorId : undefined}
                onChange={(event) =>
                  onChange({ ...settings, pattern: event.target.value })
                }
              />
            </label>
            {!usePattern && data && (
              <ModifierChoicePicker
                key={action}
                label={common.choose}
                candidates={data.repeatTargets.map(
                  (id) => initial.modifiers[id]!,
                )}
                disabled={busy}
                selection={{
                  mode: 'family',
                  value: family?.id ?? null,
                  onSelect: setFamily,
                }}
              />
            )}
          </>
        )}
        {mode === 'choice' && data?.status === 'READY' && (
          <>
            <fieldset className="custom-chaos-removals">
              <legend>{copy.removal}</legend>
              {data.removals.map((r) => (
                <button
                  key={r.slotId}
                  type="button"
                  disabled={busy}
                  aria-pressed={removal?.slotId === r.slotId}
                  onClick={() => {
                    setSlotId(r.slotId)
                    setModifierId(null)
                  }}
                >
                  {title(r.modifierId)}
                </button>
              ))}
            </fieldset>
            {removal && (
              <ModifierChoicePicker
                key={`${action}-${removal.slotId}`}
                label={common.choose}
                candidates={removal.additions.map(
                  (a) => initial.modifiers[a.modifierId]!,
                )}
                disabled={busy}
                selection={{
                  mode: 'tier',
                  value: addition?.modifierId ?? null,
                  onSelect: setModifierId,
                }}
              />
            )}
            {probability !== undefined && removal && addition && (
              <p className="custom-exalt-dialog__chance" aria-live="polite">
                <span>
                  {common.chance} · {chanceText(removal.probability, locale)} ×{' '}
                  {chanceText(addition.probability, locale)}
                </span>
                <strong>{chanceText(probability, locale)}</strong>
              </p>
            )}
          </>
        )}
        {needPreview && preview.isFetching && (
          <p role="status">{t('ui.loading_modifier_data')}</p>
        )}
        {needPreview && preview.isError && (
          <p role="alert">{copy.unavailable}</p>
        )}
        {needPreview && data?.status === 'UNCONFIRMED' && (
          <p>{copy.unconfirmed}</p>
        )}
        {((needPreview && data?.status === 'UNAVAILABLE') ||
          (selectingRepeatTarget &&
            data?.status === 'READY' &&
            data.repeatTargets.length === 0)) && <p>{copy.unavailable}</p>}
        {error && (
          <p id={errorId} role="alert">
            {error}
          </p>
        )}
        <div className="custom-exalt-dialog__actions">
          <button type="button" disabled={busy} onClick={onClose}>
            {common.cancel}
          </button>
          <button type="submit" disabled={!canSubmit}>
            {busy ? text.running : mode === 'repeat' ? text.use : common.apply}
          </button>
        </div>
      </form>
    </CraftActionDialog>
  )
}
