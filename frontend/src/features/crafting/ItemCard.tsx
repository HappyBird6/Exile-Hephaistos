import type { ReactNode } from 'react'
import { useFeedbackTitle } from './feedback-tooltip/feedbackContext'
import { UnrevealedRune } from './abyss-workbench/UnrevealedRune'
import { useI18n, formatNumber, uiText } from '../../shared/i18n/i18n'
import { isExplicitOption, isTradePrice } from './itemCardData'
import type { ItemCardData, ItemCardLine } from './itemCardData'
import './item-card.css'
import { formatAttributeText } from './numeric-display/attributeNumbers'
import { itemCardMessages } from './itemCardMessages'
import { modifierPickerMessages } from './goal-filter/modifierPickerMessages'

function Lines({
  lines,
  flags = false,
  changes,
}: {
  lines: readonly ItemCardLine[]
  flags?: boolean
  changes?: Record<string, 'added' | 'changed'> | undefined
}) {
  const { t, locale } = useI18n()
  const candidateTitle = useFeedbackTitle(t('omen.candidate_title'))
  const visible = lines.filter((line) => !isTradePrice(line.text))
  if (!visible.length) return null
  return (
    <div className="item-card__section">
      {visible.map((sourceLine) => {
        const sanctified =
          flags && /^(SANCTIFIED|Sanctified)$/.test(sourceLine.text.trim())
        const line = sanctified
          ? { ...sourceLine, text: itemCardMessages[locale].sanctified }
          : sourceLine.kind === 'unknown'
            ? sourceLine
            : {
                ...sourceLine,
                text: formatAttributeText(
                  sourceLine.text,
                  sourceLine.numericLocale ?? locale,
                ),
              }
        const side = isExplicitOption(line.kind) ? line.affixType : undefined
        const sideLabel =
          side === 'PREFIX'
            ? modifierPickerMessages[locale].prefix
            : side === 'SUFFIX'
              ? modifierPickerMessages[locale].suffix
              : undefined
        const source = line.sourceLabel ? (
          <span className="item-card__source">{line.sourceLabel}</span>
        ) : null
        const body = (
          <>
            {line.unrevealedDesecrated ? (
              <UnrevealedRune />
            ) : line.tierRows?.length ? (
              <details className="item-card__modifier-detail">
                <summary>{line.text}</summary>
                <table
                  className="item-card__tier-values"
                  aria-label={line.text}
                >
                  <tbody>
                    {line.tierRows.map((row, index) => (
                      <tr key={index}>
                        <th scope="row">{row.label}</th>
                        <td>{formatAttributeText(row.value, locale)}</td>
                        {row.chance && <td>{row.chance}</td>}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </details>
            ) : line.detail ? (
              <details className="item-card__modifier-detail">
                <summary>
                  {(line.fractured || line.kind === 'fractured') && (
                    <span className="sr-only">{t('ui.fractured')}: </span>
                  )}
                  {line.text}
                </summary>
                <span>{line.detail}</span>
              </details>
            ) : (
              <>
                {(line.fractured || line.kind === 'fractured') && (
                  <span className="sr-only">{t('ui.fractured')}: </span>
                )}
                {line.text}
              </>
            )}
            {line.tierRange && (
              <small className="item-card__tier-range">
                {itemCardMessages[locale].tierRange} · {line.tierRange}
              </small>
            )}
          </>
        )
        return (
          <div
            key={`${line.unrevealedDesecrated ? 'slot' : 'line'}:${line.id}`}
            className={`item-card__line item-card__line--${sanctified ? 'sanctified' : flags && /^(Corrupted|Twice Corrupted)$/.test(line.text.trim()) ? 'corrupted' : (line.kind ?? 'property')}${line.removalCandidate ? ' item-card__line--removal-candidate' : ''}${changes?.[line.id] ? ' item-card__line--' + changes[line.id] : ''}`}
            data-removal-candidate={line.removalCandidate ? line.id : undefined}
            data-fractured={
              line.fractured || line.kind === 'fractured' ? true : undefined
            }
            data-last-currency-affected={
              line.lastCurrencyAffected ? line.id : undefined
            }
            {...(line.removalCandidate
              ? { ...candidateTitle, tabIndex: 0 }
              : {})}
          >
            {line.kind !== 'explicit' && source}
            {line.lastCurrencyAffected && (
              <span
                className="item-card__last-currency-mark"
                role="img"
                aria-label={itemCardMessages[locale].lastCurrencyAffected}
              />
            )}
            {(sideLabel || line.affixLabel) && (
              <span className="item-card__affix" title={sideLabel}>
                {sideLabel && (
                  <>
                    <span className="sr-only">{sideLabel}</span>
                    <span aria-hidden="true">
                      {side === 'PREFIX' ? 'P' : 'S'}
                    </span>
                  </>
                )}
                {sideLabel && line.affixLabel && ' '}
                {line.affixLabel}{' '}
              </span>
            )}
            {line.kind === 'explicit' ? (
              <div className="item-card__line-body">
                {source}
                {body}
              </div>
            ) : (
              body
            )}
          </div>
        )
      })}
    </div>
  )
}

// Rendering has no item state: replacing props updates all fields together.
export function ItemCard({
  item,
  baseItemId,
  artwork,
  showOriginalOrder = false,
  modifierChanges,
}: {
  item: ItemCardData
  artwork?: ReactNode
  baseItemId?: string
  showOriginalOrder?: boolean
  modifierChanges?: Record<string, 'added' | 'changed'> | undefined
}) {
  const { t, name, locale } = useI18n()
  const implicit = item.modifiers.filter((line) => line.kind === 'implicit')
  const other = item.modifiers.filter((line) => line.kind !== 'implicit')
  if (!showOriginalOrder)
    other.sort(
      (a, b) =>
        Number(Boolean(b.fractured || b.kind === 'fractured')) -
        Number(Boolean(a.fractured || a.kind === 'fractured')),
    )
  const doubleHeader =
    (item.rarity === 'RARE' || item.rarity === 'UNIQUE') &&
    item.base &&
    item.base !== item.name
  return (
    <article
      className={`item-card item-card--${item.rarity.toLowerCase()}`}
      aria-label={t('ui.item_card')}
    >
      <header className="item-card__header">
        <h2>
          {baseItemId && item.name === item.base
            ? name(baseItemId, item.name)
            : item.name}
        </h2>
        {doubleHeader && (
          <div>{baseItemId ? name(baseItemId, item.base!) : item.base}</div>
        )}
      </header>
      <div className="item-card__content">
        {artwork}
        <div className="item-card__class">
          {(baseItemId ? uiText(item.itemClass ?? '') : item.itemClass) ||
            t('ui.unknown')}
        </div>
        <Lines lines={item.properties} />
        <div className="item-card__section">
          <div>
            {t('ui.item_level_colon')}{' '}
            <span className="item-card__value">
              {item.itemLevel === null
                ? t('ui.unknown')
                : formatNumber(item.itemLevel)}
            </span>
          </div>
          {item.requirements
            .filter((line) => !isTradePrice(line.text))
            .map((line) => (
              <div key={line.id}>
                {formatAttributeText(line.text, line.numericLocale ?? locale)}
              </div>
            ))}
        </div>
        <Lines lines={implicit} changes={modifierChanges} />
        <Lines lines={other} changes={modifierChanges} />
        <Lines lines={item.flags} flags />
      </div>
    </article>
  )
}
