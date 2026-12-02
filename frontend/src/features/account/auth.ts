import { useSyncExternalStore } from 'react'
export type Account = { id: string; displayName: string }
export type Auth = { enabled: boolean; user: Account | null; csrf: string }
let state: Auth | null = null
let nextRead = 0
let lastPublished = 0
const listeners = new Set<() => void>()
function publish(next: Auth) {
  state = next
  listeners.forEach((fn) => fn())
}
export const currentAuth = () => state
export const accountScope = () => state?.user?.id ?? null
export function subscribeAccount(fn: () => void) {
  listeners.add(fn)
  return () => {
    listeners.delete(fn)
  }
}
export function useAccount() {
  return useSyncExternalStore(
    subscribeAccount,
    () => state,
    () => null,
  )
}
export async function loadAccount() {
  const read = ++nextRead
  const response = await fetch('/api/account/me', {
    cache: 'no-store',
    signal: AbortSignal.timeout(15000),
    credentials: 'same-origin',
  })
  if (!response.ok) throw new Error('ACCOUNT_UNAVAILABLE')
  const next = (await response.json()) as Auth
  if (
    typeof next.enabled !== 'boolean' ||
    typeof next.csrf !== 'string' ||
    (next.user !== null &&
      (typeof next.user?.id !== 'string' ||
        typeof next.user.displayName !== 'string'))
  )
    throw new Error('INVALID_ACCOUNT_RESPONSE')
  if (read < lastPublished && state) return state
  lastPublished = read
  publish(next)
  return next
}
export async function accountRequest(
  path: string,
  init: RequestInit = {},
  owner = accountScope(),
) {
  if (!state) await loadAccount()
  const response = await fetch(`/api/account/${path}`, {
    ...init,
    signal: init.signal ?? AbortSignal.timeout(15000),
    credentials: 'same-origin',
    cache: 'no-store',
    headers: {
      'Content-Type': 'application/json',
      'X-CSRF-Token': state?.csrf ?? '',
      ...(owner ? { 'X-Account-Id': owner } : {}),
      ...init.headers,
    },
  })
  if (!response.ok) {
    let documentTooLarge = false
    if (
      response.status === 413 &&
      response.headers.get('content-type')?.includes('application/problem+json')
    ) {
      const problem = await response.json().catch(() => null)
      documentTooLarge = problem?.code === 'LIBRARY_DOCUMENT_TOO_LARGE'
    }
    throw new AccountError(response.status, documentTooLarge)
  }
  return response
}
export class AccountError extends Error {
  constructor(
    public status: number,
    public documentTooLarge = false,
  ) {
    super(`ACCOUNT_${status}`)
  }
}
export async function authenticate(
  username: string,
  password: string,
  register: boolean,
) {
  const response = await accountRequest(register ? 'register' : 'login', {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  })
  const auth = (await response.json()) as Auth
  lastPublished = ++nextRead
  publish(auth)
}
export async function logout() {
  await accountRequest('logout', { method: 'POST' })
  lastPublished = ++nextRead
  publish({ enabled: true, user: null, csrf: '' })
}
