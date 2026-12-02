import { ClearSessions } from './ClearSessions'
import { libraryMessages } from './libraryMessages'
import { useEffect, useState } from 'react'
import type { PropsWithChildren } from 'react'
import { loadAccount, useAccount, AccountError } from './auth'
import { useI18n } from '../../shared/i18n/i18n'
import { accountMessages } from './messages'
import './account.css'

// Guests do not download session persistence/merge code before opening the workbench.
async function syncLibrary(owner: string, retryId?: string) {
  return (await import('./librarySync')).syncLibrary(owner, retryId)
}
async function browserMergeStatus(owner: string) {
  return (await import('./librarySync')).browserMergeStatus(owner)
}
async function decideBrowserMerge(owner: string, add: boolean) {
  return (await import('./librarySync')).decideBrowserMerge(owner, add)
}

/** Resolve identity before opening storage; never open another account's cache as guest data. */
export function AccountBootstrap({ children }: PropsWithChildren) {
  const owner = useAccount()?.user?.id ?? null
  const [refresh, setRefresh] = useState(0)
  useEffect(() => {
    const changed = (event: StorageEvent) => {
      if (event.key === 'hephaistos.account.changed')
        setRefresh((previous) => previous + 1)
    }
    window.addEventListener('storage', changed)
    return () => window.removeEventListener('storage', changed)
  }, [])
  return (
    <AccountWorkspace
      key={JSON.stringify([owner, refresh])}
      verifyChange={refresh > 0}
      retryIdentity={() => setRefresh((previous) => previous + 1)}
    >
      {children}
    </AccountWorkspace>
  )
}

function AccountWorkspace({
  children,
  verifyChange,
  retryIdentity,
}: PropsWithChildren<{ verifyChange: boolean; retryIdentity: () => void }>) {
  const auth = useAccount(),
    { locale } = useI18n(),
    text = accountMessages[locale]
  const [counts, setCounts] = useState({ sessions: 0, favorites: 0 })
  const [ready, setReady] = useState(false),
    [merge, setMerge] = useState(false),
    [error, setError] = useState(false),
    [busy, setBusy] = useState(false),
    [refresh, setRefresh] = useState(false)
  useEffect(() => {
    let alive = true
    let verified = false
    void (async () => {
      try {
        const next = await loadAccount()
        if (!alive) return
        verified = true
        if (next.user) {
          await syncLibrary(next.user.id)
          const status = await browserMergeStatus(next.user.id)
          if (alive) {
            setMerge(status.needed)
            setCounts({
              sessions: status.history.films.length,
              favorites: status.bases.length,
            })
          }
        }
      } catch {
        if (alive) setError(true)
      } finally {
        if (alive && (verified || !verifyChange)) setReady(true)
      }
    })()
    return () => {
      alive = false
    }
  }, [verifyChange])
  const owner = auth?.user?.id
  useEffect(() => {
    if (!ready || !owner) return
    let timer: number | undefined
    let active = true
    let failedAt = 0
    const run = async (retryId?: string) => {
      if (document.visibilityState === 'hidden') return
      try {
        const changed = await syncLibrary(owner, retryId)
        if (active) {
          setError(false)
          if (changed) setRefresh(true)
        }
        failedAt = 0
      } catch (e) {
        failedAt = Date.now()
        if (active) setError(true)
        if (
          e instanceof AccountError &&
          (e.status === 401 || e.status === 403)
        ) {
          const next = await loadAccount().catch(() => null)
          if (next && next.user?.id !== owner) location.reload()
        }
      }
    }
    const schedule = () => {
      clearTimeout(timer)
      timer = window.setTimeout(
        () => void run(),
        Math.max(2000, failedAt + 30000 - Date.now()),
      )
    }
    const focus = () => {
      void loadAccount()
        .then((next) => {
          if (next.user?.id !== owner) location.reload()
          else schedule()
        })
        .catch(() => setError(true))
    }
    const libraryChanged = (event: Event) => {
      if (
        event instanceof CustomEvent &&
        event.detail?.retrySessionId !== undefined
      ) {
        if (
          event.detail.owner === owner &&
          typeof event.detail.retrySessionId === 'string'
        )
          void run(event.detail.retrySessionId)
      } else schedule()
    }
    window.addEventListener('account-library-changed', libraryChanged)
    window.addEventListener('focus', focus)
    const interval = window.setInterval(() => void run(), 30000)
    return () => {
      active = false
      clearTimeout(timer)
      clearInterval(interval)
      window.removeEventListener('account-library-changed', libraryChanged)
      window.removeEventListener('focus', focus)
    }
  }, [ready, owner])
  if (!ready && error)
    return (
      <div role="alert">
        {text.unavailable}
        <button onClick={retryIdentity}>{text.retry}</button>
      </div>
    )
  if (!ready)
    return (
      <div role="status" aria-busy="true">
        …
      </div>
    )
  return (
    <>
      {(merge || error || refresh) && (
        <div className="craft-page craft-page--framed account-sync-frame">
          <aside className="account-sync">
            {merge && (
              <>
                <p>{text.merge}</p>
                <p>
                  {libraryMessages(locale)
                    .count.replace('{sessions}', String(counts.sessions))
                    .replace('{favorites}', String(counts.favorites))}
                </p>
                {[true, false].map((add) => (
                  <button
                    key={String(add)}
                    disabled={busy}
                    onClick={async () => {
                      if (!auth?.user) return
                      setBusy(true)
                      try {
                        await decideBrowserMerge(auth.user.id, add)
                        setMerge(false)
                        if (add) {
                          await syncLibrary(auth.user.id)
                          location.reload()
                        }
                      } catch {
                        setError(true)
                      } finally {
                        setBusy(false)
                      }
                    }}
                  >
                    {add ? text.add : text.skip}
                  </button>
                ))}
                <ClearSessions browserOnly />
              </>
            )}
            {error && <p role="alert">{text.unavailable}</p>}
            {refresh && <p role="status">{text.sync}</p>}
            {(error || refresh) && (
              <button disabled={busy} onClick={() => location.reload()}>
                {text.retry}
              </button>
            )}
          </aside>
        </div>
      )}
      {children}
    </>
  )
}
