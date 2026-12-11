import { useId, useState } from 'react'
import { useI18n } from '../../../shared/i18n/i18n'
import type { Definition } from '../craftingApi'
import { groupStartModifiers } from '../goal-filter/modifierGroups'
import { localizedModifierChoiceText } from '../localizedModifiers'
import { modifierPoolMessages } from '../modifier-pool/modifierPoolMessages'
import './craft-choice-picker.css'

type FamilyChoice = { id: string; modifierIds: string[] }
type Selection =
  | {
      mode: 'tier'
      value: string | null
      onSelect: (modifierId: string) => void
    }
  | {
      mode: 'family'
      value: string | null
      onSelect: (family: FamilyChoice) => void
    }

function hasTier(definition: Definition) {
  return definition.tier > 0 && !definition.tags?.includes('tier_unknown')
}

export function ModifierChoicePicker({
  label,
  candidates,
  disabled,
  selection,
}: {
  label: string
  candidates: readonly Definition[]
  disabled: boolean
  selection: Selection
}) {
  const { locale } = useI18n()
  const copy = modifierPoolMessages[locale]
  const id = useId()
  const [expanded, setExpanded] = useState<string | null>(null)
  const groups = [
    ...groupStartModifiers(candidates.filter(hasTier)),
    ...candidates
      .filter((candidate) => !hasTier(candidate))
      .map((candidate) => ({ id: candidate.id, tiers: [candidate] })),
  ]
  return (
    <div className="modifier-choice-picker" role="group" aria-label={label}>
      {(['PREFIX', 'SUFFIX'] as const).map((side) => {
        const heading = side === 'PREFIX' ? copy.prefix : copy.suffix
        const column = groups.filter(
          ({ tiers }) => tiers[0]!.affixType === side,
        )
        return (
          <section
            key={side}
            aria-label={heading}
            className="modifier-choice-picker__side"
          >
            <h3>{heading}</h3>
            <div className="modifier-choice-picker__options wb-scrollbar">
              {column.length === 0 && <span aria-hidden="true">—</span>}
              {column.map((group, index) => {
                const { tiers } = group
                const first = tiers[0]!
                const detailsId = `${id}-${side}-${index}`
                const isExpanded =
                  selection.mode === 'tier' && expanded === group.id
                const isSelected =
                  selection.mode === 'family'
                    ? selection.value === group.id
                    : tiers.some((tier) => tier.id === selection.value)
                return (
                  <div key={group.id} className="modifier-choice-picker__row">
                    <button
                      type="button"
                      className="modifier-choice-picker__family"
                      data-selected={isSelected}
                      disabled={disabled}
                      aria-pressed={
                        selection.mode === 'family' ? isSelected : undefined
                      }
                      aria-expanded={
                        selection.mode === 'tier' ? isExpanded : undefined
                      }
                      aria-controls={isExpanded ? detailsId : undefined}
                      onClick={() => {
                        if (selection.mode === 'family') {
                          selection.onSelect({
                            id: group.id,
                            modifierIds: tiers.map((tier) => tier.id),
                          })
                        } else setExpanded(isExpanded ? null : group.id)
                      }}
                    >
                      <span>
                        {localizedModifierChoiceText(first, locale, true)}
                      </span>
                      {selection.mode === 'tier' && (
                        <span aria-hidden="true">{isExpanded ? '▾' : '▸'}</span>
                      )}
                    </button>
                    {isExpanded && selection.mode === 'tier' && (
                      <div
                        id={detailsId}
                        className="modifier-choice-picker__tiers"
                      >
                        {tiers.map((tier) => (
                          <button
                            type="button"
                            key={tier.id}
                            disabled={disabled}
                            aria-pressed={tier.id === selection.value}
                            onClick={() => selection.onSelect(tier.id)}
                          >
                            {hasTier(tier) && (
                              <>
                                <b>T{tier.tier}</b>{' '}
                              </>
                            )}
                            <span>
                              {localizedModifierChoiceText(tier, locale)}
                            </span>
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                )
              })}
            </div>
          </section>
        )
      })}
    </div>
  )
}
