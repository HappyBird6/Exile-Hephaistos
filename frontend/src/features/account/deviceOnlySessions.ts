import { create } from 'zustand'
import { accountScope } from './auth'

// The sync checkpoint owns persistence. The library subscribes to its current account.
export const useDeviceOnlySessions = create<{
  owner: string | null
  retryable: ReadonlySet<string>
  ids: ReadonlySet<string>
}>(() => ({ owner: null, ids: new Set(), retryable: new Set() }))
export function publishDeviceOnly(
  owner: string,
  rejected: readonly {
    id: string
    serverLimit?: number
    documentTooLarge?: boolean
  }[],
  currentLimit: number | null | undefined,
) {
  if (owner !== accountScope()) return
  const current = useDeviceOnlySessions.getState()
  const retryable = new Set(
    rejected
      .filter(
        (s) =>
          !s.documentTooLarge ||
          (currentLimit === undefined
            ? s.serverLimit === undefined
            : currentLimit === null),
      )
      .map((s) => s.id),
  )
  if (
    current.retryable.size === retryable.size &&
    [...retryable].every((id) => current.retryable.has(id)) &&
    current.owner === owner &&
    current.ids.size === rejected.length &&
    rejected.every((s) => current.ids.has(s.id))
  )
    return
  useDeviceOnlySessions.setState({
    owner,
    retryable,
    ids: new Set(rejected.map((s) => s.id)),
  })
}
