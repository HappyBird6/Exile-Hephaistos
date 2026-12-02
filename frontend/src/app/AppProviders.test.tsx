import { useQueryClient } from '@tanstack/react-query'
import { act, renderHook } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { loadAccount, logout } from '../features/account/auth'
import { AppProviders } from './AppProviders'

it('isolates a previous account’s pending query from the next workspace', async () => {
  vi.stubGlobal(
    'fetch',
    vi
      .fn()
      .mockResolvedValueOnce(
        Response.json({
          enabled: true,
          user: { id: 'previous', displayName: 'Previous' },
          csrf: 'signed',
        }),
      )
      .mockResolvedValueOnce(new Response(null, { status: 204 })),
  )
  try {
    await loadAccount()
    const view = renderHook(useQueryClient, { wrapper: AppProviders })
    const previous = view.result.current
    const key = ['workbench', 'current-item']
    let resolve!: (value: string) => void
    const late = previous.fetchQuery({
      queryKey: key,
      queryFn: () =>
        new Promise<string>((done) => {
          resolve = done
        }),
    })
    await act(() => logout())
    const guest = view.result.current
    expect(guest).not.toBe(previous)
    resolve('Private item')
    await late
    expect(previous.getQueryData(key)).toBe('Private item')
    expect(guest.getQueryData(key)).toBeUndefined()
    view.unmount()
    guest.clear()
    previous.clear()
  } finally {
    vi.unstubAllGlobals()
  }
})
