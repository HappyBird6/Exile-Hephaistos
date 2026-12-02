import { create } from 'zustand'
import type { Film } from '../workbenchHistory'

// Failed craft results survive navigation within the tab and belong to the account that attempted the save.
export type Recovery = { id: number; owner: string | null; film: Film }
let nextId = 0
export const useRecoveryFilms = create<Recovery[]>(() => [])
function protect(event: BeforeUnloadEvent) {
  event.preventDefault()
  event.returnValue = ''
}
export function retainRecovery(owner: string | null, film: Film) {
  const previous = useRecoveryFilms.getState()
  if (previous.some((entry) => entry.owner === owner && entry.film === film))
    return
  if (!previous.length) window.addEventListener('beforeunload', protect)
  useRecoveryFilms.setState([...previous, { id: ++nextId, owner, film }], true)
}
export function releaseRecovery(entry: Recovery) {
  const remaining = useRecoveryFilms
    .getState()
    .filter((candidate) => candidate !== entry)
  useRecoveryFilms.setState(remaining, true)
  if (!remaining.length) window.removeEventListener('beforeunload', protect)
}
