import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useState } from 'react'
import { useAccount } from '../features/account/auth'
import type { PropsWithChildren } from 'react'

export function AppProviders({ children }: PropsWithChildren) {
  const owner = useAccount()?.user?.id ?? null
  return <AccountQueries key={owner ?? ''}>{children}</AccountQueries>
}

function AccountQueries({ children }: PropsWithChildren) {
  const [queryClient] = useState(() => new QueryClient())
  return (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  )
}
