import { catalystItemIds } from '../localizedCrafting'
import type { CatalystQuality } from '../catalystQuality'
import type { Locale } from '../../../shared/i18n/i18n'
import { catalystOptionLabel, testGoalMessages } from './testGoalMessages'
import type { TestQualityEditor } from './testRouteGoal'

export function TestQualityControl({
  quality,
  allowed,
  locale,
  target = 40,
  onTargetChange,
}: {
  quality: TestQualityEditor
  allowed: boolean
  locale: Locale
  target?: 40 | 50
  onTargetChange?: (quality: 40 | 50) => void
}) {
  const copy = testGoalMessages(locale)
  const enabled = allowed && quality.choice !== null
  return (
    <div className="test-quality-control" data-enabled={enabled}>
      {enabled && !quality.equipment && (
        <select
          aria-label={copy.catalyst}
          value={quality.choice ?? ''}
          onChange={(event) => {
            if (!event.target.value && target === 50) onTargetChange?.(40)
            quality.change(event.target.value)
          }}
        >
          <option value="">{copy.anyCatalyst}</option>
          {(Object.keys(catalystItemIds) as CatalystQuality['type'][]).map(
            (type) => (
              <option key={type} value={catalystItemIds[type]}>
                {catalystOptionLabel(type, locale)}
              </option>
            ),
          )}
        </select>
      )}
      {enabled && quality.allowFifty && (
        <select
          aria-label={copy.quality40.replace('40', '').trim()}
          value={target}
          onChange={(event) =>
            onTargetChange?.(event.target.value === '50' ? 50 : 40)
          }
        >
          <option value="40">40%</option>
          <option value="50" disabled={!quality.equipment && !quality.choice}>
            50%
          </option>
        </select>
      )}
      <button
        type="button"
        disabled={!allowed}
        aria-pressed={enabled}
        onClick={() => {
          if (enabled && target === 50) onTargetChange?.(40)
          quality.change(enabled ? null : '')
        }}
      >
        {copy.quality40.replace('40', String(target))}
      </button>
    </div>
  )
}
