import { type ReactNode, useMemo, useState } from 'react'
import { useI18n } from '../../../shared/i18n/i18n'
import { sessionNotationMessages } from '../session-notation/messages'
import type { SessionBranch, routeBranches } from './routeBranches'
import { branchMessages } from './branchMessages'
import './session-branches.css'

export function SessionBranches({
  route,
  from = 0,
  childrenOf,
  renderCard,
  renderBranch,
  ancestors = [],
}: {
  renderCard: (toggle: ReactNode) => ReactNode
  ancestors?: SessionBranch[]
  renderBranch: (
    branch: SessionBranch,
    toggle: ReactNode,
    ancestors: SessionBranch[],
  ) => ReactNode
  route: number
  from?: number
  childrenOf: ReturnType<typeof routeBranches>
}) {
  const [expandedRoute, setExpandedRoute] = useState<number | null>(null)
  const open = expandedRoute === route
  const { locale } = useI18n()
  const groups = useMemo(
    () => childrenOf(route, from),
    [childrenOf, route, from],
  )
  return (
    <div className="session-branches">
      {renderCard(
        groups.length ? (
          <button
            className="session-branches__toggle"
            type="button"
            aria-expanded={open}
            onClick={() => setExpandedRoute(open ? null : route)}
          >
            <span aria-hidden="true">{open ? '▾' : '▸'}</span>{' '}
            {branchMessages[locale].sessions} (
            {groups.reduce((n, g) => n + g.branches.length, 0)})
          </button>
        ) : null,
      )}
      {open &&
        groups.map((group) => (
          <div className="session-branches__group" key={group.step}>
            <span
              className="session-branches__step"
              aria-label={
                sessionNotationMessages[locale].step + ' ' + group.step
              }
            >
              {group.step}
            </span>
            <ul>
              {group.branches.map((branch) => (
                <li
                  key={[
                    branch.route,
                    branch.stateIndex,
                    branch.continuation?.policy,
                  ].join('/')}
                >
                  {branch.terminal ? (
                    renderBranch(branch, null, ancestors)
                  ) : (
                    <SessionBranches
                      route={branch.route}
                      from={branch.step}
                      childrenOf={childrenOf}
                      renderCard={(toggle) =>
                        renderBranch(branch, toggle, ancestors)
                      }
                      ancestors={[...ancestors, branch]}
                      renderBranch={renderBranch}
                    />
                  )}
                </li>
              ))}
            </ul>
          </div>
        ))}
    </div>
  )
}
