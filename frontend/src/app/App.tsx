const AcquisitionOverviewPage = lazy(
  () => import('../features/crafting/method-search/AcquisitionOverviewPage'),
)
import { useAppLocation } from '../shared/navigation/navigation'
const AdminPage = lazy(() =>
  import('../features/admin/AdminPage').then((m) => ({ default: m.AdminPage })),
)
const PlanOverviewPage = lazy(() =>
  import('../features/crafting/method-search/PlanOverviewPage').then((m) => ({
    default: m.PlanOverviewPage,
  })),
)
const SessionOverviewPage = lazy(() =>
  import('../features/crafting/session-history/SessionOverviewPage').then(
    (m) => ({ default: m.SessionOverviewPage }),
  ),
)
import { useI18n } from '../shared/i18n/i18n'
import { useEffect, lazy, Suspense } from 'react'
const CraftingPage = lazy(() =>
  import('../features/crafting/CraftingPage').then((m) => ({
    default: m.CraftingPage,
  })),
)
import '../features/crafting/crafting.css'

export function App() {
  const { locale } = useI18n()
  useAppLocation()
  useEffect(() => {
    document.documentElement.lang = locale
  }, [locale])

  return <AppContent />
}
function AppContent() {
  useAppLocation()
  useEffect(() => {
    if (window.location.pathname === '/admin/crawling') {
      window.history.replaceState(null, '', '/admin')
    }
  }, [])
  if (
    window.location.pathname === '/admin' ||
    window.location.pathname === '/admin/crawling'
  ) {
    return (
      <Suspense fallback={<div role="status">…</div>}>
        <AdminPage />
      </Suspense>
    )
  }

  const plan = location.pathname.match(
    /^\/crafting-plans\/([a-zA-Z0-9-]+)\/overview$/,
  )
  if (plan)
    return (
      <Suspense fallback={<p role="status">…</p>}>
        <PlanOverviewPage id={plan[1]!} />
      </Suspense>
    )

  if (
    location.pathname === '/support/overview' &&
    import.meta.env.VITE_CRAFT_SUPPORT_ENABLED !== 'false'
  )
    return (
      <Suspense fallback={<p role="status">…</p>}>
        <AcquisitionOverviewPage />
      </Suspense>
    )

  const local = window.location.pathname.match(/^\/history\/([^/]+)$/)
  if (local) {
    let id = ''
    try {
      id = decodeURIComponent(local[1]!)
    } catch {
      /* Invalid URL stays unavailable. */
    }
    return (
      <Suspense
        fallback={
          <div role="status" aria-busy="true">
            …
          </div>
        }
      >
        <SessionOverviewPage id={id} />
      </Suspense>
    )
  }
  return (
    <Suspense
      fallback={
        <div role="status" aria-busy="true">
          …
        </div>
      }
    >
      <CraftingPage />
    </Suspense>
  )
}
