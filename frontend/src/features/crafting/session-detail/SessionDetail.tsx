import type { ReactNode } from 'react'
import type { Film } from '../workbenchHistory'
import type { NotationStep } from '../session-notation/extractSessionNotation'
import { SessionStepControls } from './SessionStepControls'
import { HistoryCard } from '../session-history/HistoryCard'
import { RouteChanceSummary } from '../currency-prices/SelectedStepChance'
import { CraftingCostLine } from '../currency-prices/CurrencyPrices'
import { SessionNotation } from '../session-notation/SessionNotation'
import type { WorkbenchResource } from '../stash/stashTypes'
import './session-detail.css'

/** Display only: the caller owns persistence, cursor changes and reuse permissions. */
export function SessionDetail({
  film,
  cursor,
  item,
  itemClassName,
  itemFooter,
  className,
  onNavigate,
  stepControls,
  pendingSteps,
  disabled = false,
  resources,
  onNewCraft,
  actions,
  costControls,
  materialTooltips = true,
  showOverview = true,
  layout = 'stack',
  artwork,
  overviewHref,
  terminalLabel,
}: {
  film?: Film | null | undefined
  cursor: number
  item?: ReactNode
  itemClassName?: string
  itemFooter?: ReactNode
  className?: string
  onNavigate?: (cursor: number) => void
  stepControls?: (frameIndex: number) => ReactNode
  pendingSteps?: NotationStep[]
  disabled?: boolean
  resources?: readonly WorkbenchResource[]
  onNewCraft?: () => void
  actions?: ReactNode
  costControls?: ReactNode
  materialTooltips?: boolean
  showOverview?: boolean
  layout?: 'stack' | 'columns'
  artwork?: ReactNode
  terminalLabel?: import('react').ReactNode
  overviewHref?: string
}) {
  const index = Math.max(0, Math.min(cursor, (film?.frames.length ?? 1) - 1))
  const frame = film?.frames[index]
  const controls = onNavigate && (film || !pendingSteps) && (
    <SessionStepControls
      film={film}
      cursor={index}
      onNavigate={onNavigate}
      disabled={disabled}
    />
  )
  const itemView = (
    <div
      className={['session-detail__card', itemClassName]
        .filter(Boolean)
        .join(' ')}
    >
      {item ??
        (film && frame ? <HistoryCard film={film} frame={frame} /> : null)}
    </div>
  )
  const record = (
    <>
      {!itemFooter && <RouteChanceSummary film={film} />}
      {(film || !pendingSteps) && (
        <CraftingCostLine film={film ?? undefined} cursor={index}>
          {costControls}
        </CraftingCostLine>
      )}
      {resources && (
        <SessionNotation
          film={film}
          cursor={index}
          resources={resources}
          materialTooltips={materialTooltips}
          showOverview={showOverview}
          {...(terminalLabel ? { terminalLabel } : {})}
          {...(overviewHref ? { overviewHref } : {})}
          {...(onNavigate ? { onNavigate } : {})}
          {...(stepControls ? { stepControls } : {})}
          {...(pendingSteps ? { pendingSteps } : {})}
          disabled={disabled}
          {...(onNewCraft ? { onNewCraft } : {})}
        />
      )}
    </>
  )
  return (
    <div
      className={[
        'session-detail',
        layout === 'columns' && 'session-detail--columns',
        className,
      ]
        .filter(Boolean)
        .join(' ')}
    >
      {layout === 'columns' ? (
        <>
          {(artwork || actions) && (
            <div className="session-detail__tools">
              {artwork && (
                <div className="session-detail__artwork">{artwork}</div>
              )}
              {actions && (
                <div className="session-detail__actions">{actions}</div>
              )}
            </div>
          )}
          <div className="session-detail__item">
            {controls}
            {itemView}
            {itemFooter}
          </div>
          <div className="session-detail__record">{record}</div>
        </>
      ) : (
        <>
          {controls}
          {itemView}
          {itemFooter}
          {record}
          {actions}
        </>
      )}
    </div>
  )
}
