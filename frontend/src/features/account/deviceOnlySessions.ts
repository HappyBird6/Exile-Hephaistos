import { create } from 'zustand'
import { accountScope } from './auth'

// The sync checkpoint owns persistence. The library subscribes to its current account.
export const useDeviceOnlySessions = create<{
  owner: string | null
  ids: ReadonlySet<string>
}>(() => ({ owner: null, ids: new Set() }))
export function publishDeviceOnly(
  owner: string,
  rejected: readonly { id: string }[],
) {
  if (owner !== accountScope()) return
  const current = useDeviceOnlySessions.getState()
  if (
    current.owner === owner &&
    current.ids.size === rejected.length &&
    rejected.every((s) => current.ids.has(s.id))
  )
    return
  useDeviceOnlySessions.setState({
    owner,
    ids: new Set(rejected.map((s) => s.id)),
  })
}
