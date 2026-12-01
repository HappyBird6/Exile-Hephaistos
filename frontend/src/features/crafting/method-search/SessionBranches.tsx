import { useMemo, useState } from 'react'
import { useI18n } from '../../../shared/i18n/i18n'
import { sessionNotationMessages } from '../session-notation/messages'
import type { SessionBranch, routeBranches } from './routeBranches'
import { branchMessages } from './branchMessages'
import './session-branches.css'

export function SessionBranches({
  route,
  from = 0,
  childrenOf,
  label,
  onSelect,
  selected,
}: {
  route: number
  from?: number
  childrenOf: ReturnType<typeof routeBranches>
  label: (branch: SessionBranch) => string
  onSelect: (branch: SessionBranch) => void
  selected: SessionBranch | null
}) {
  const [open, setOpen] = useState(false)
  const { locale } = useI18n()
  const groups = useMemo(
    () => childrenOf(route, from),
    [childrenOf, route, from],
  )
  if (!groups.length) return null
  return (
    <div className="session-branches">
      <button
        className="session-branches__toggle"
        type="button"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
      >
        <span aria-hidden="true">{open ? '▾' : '▸'}</span>{' '}
        {branchMessages[locale].sessions} (
        {groups.reduce((n, g) => n + g.branches.length, 0)})
      </button>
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
                <li key={branch.route + '/' + branch.stateIndex}>
                  <button
                    type="button"
                    className="session-branches__outcome"
                    aria-pressed={
                      selected?.route === branch.route &&
                      selected.step === branch.step &&
                      selected.stateIndex === branch.stateIndex
                    }
                    onClick={() => onSelect(branch)}
                  >
                    {label(branch)}
                  </button>
                  {!branch.terminal && (
                    <SessionBranches
                      route={branch.route}
                      from={branch.step}
                      childrenOf={childrenOf}
                      label={label}
                      onSelect={onSelect}
                      selected={selected}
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
