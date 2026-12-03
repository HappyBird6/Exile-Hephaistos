import type { GoalFilterLanguage } from './i18n'
import { layoutMessages } from './layoutMessages'
import type { FinalLayout } from './types'

export function FinalLayoutRows({
  language,
  layout,
  onChange,
}: {
  language: GoalFilterLanguage
  layout: FinalLayout | null | undefined
  onChange: (value: FinalLayout) => void
}) {
  const t = layoutMessages[language]
  return (
    <>
      {(['minFreePrefixes', 'minFreeSuffixes'] as const).map((key) => (
        <div
          className="goal-filter-row goal-layout-row"
          key={key}
          role="group"
          aria-label={t[key]}
        >
          <div className="goal-filter-row-label">{t[key]}</div>
          <label className="goal-filter-number">
            <input
              type="number"
              aria-label={t[key]}
              min={0}
              max={6}
              step={1}
              value={layout?.[key] ?? ''}
              onChange={(e) => {
                if (e.currentTarget.validity.valid)
                  onChange({
                    ...layout,
                    [key]:
                      e.currentTarget.value === ''
                        ? null
                        : e.currentTarget.valueAsNumber,
                  })
              }}
            />
          </label>
          <span
            className="goal-filter-number goal-layout-unavailable"
            aria-hidden="true"
          >
            ×
          </span>
        </div>
      ))}
      {(['allowCrafted', 'allowDesecrated'] as const).map((key) => (
        <div
          className="goal-filter-row goal-layout-row"
          key={key}
          role="group"
          aria-label={t[key]}
        >
          <div className="goal-filter-row-label">{t[key]}</div>
          {[false, true].map((value) => (
            <button
              type="button"
              className="goal-filter-number"
              key={String(value)}
              aria-pressed={(layout?.[key] ?? true) === value}
              onClick={() => onChange({ ...layout, [key]: value })}
            >
              {value ? t.include : t.exclude}
            </button>
          ))}
        </div>
      ))}
    </>
  )
}
