import { useEffect, useState } from 'react'
import type { AcquisitionResult } from './acquisitionRouteApi'

type Recipes = Pick<AcquisitionResult, 'routes' | 'cards'>
const pending = new WeakMap<Recipes, Promise<string[]>>()

export function routeKeys(result: Recipes) {
  const cached = pending.get(result)
  if (cached) return cached
  const keys = Promise.all(
    result.routes.map(async (route) => {
      const options = result.cards[route.cardIndex]!.options.map(
        (o) =>
          [
            o.number,
            [...o.modifierIds].sort(),
            !!o.hasLowerBound,
            !!o.hasUpperBound,
          ] as const,
      ).sort((a, b) => a[0] - b[0])
      const steps = route.steps.map((s) => [
        s.action,
        [...s.omens].sort(),
        s.acquired,
        s.lost,
        s.socketIndex ?? null,
        s.maxUses ?? null,
        !!s.repeatUntilHit,
        s.repeatTarget ?? null,
        s.fracturedModifierId ?? null,
        !!s.consumedDesecratedSlot,
        !!s.dummy,
        !!s.lucky,
      ])
      const identity = JSON.stringify([
        options,
        route.order,
        steps,
        !!route.lucky,
        route.fractureStrategy?.stepIndex ?? null,
      ])
      if (!crypto.subtle) return 'raw-v1-' + identity
      const bytes = new TextEncoder().encode(identity)
      const digest = await crypto.subtle.digest('SHA-256', bytes)
      return (
        'v1-' +
        Array.from(new Uint8Array(digest), (n) =>
          n.toString(16).padStart(2, '0'),
        ).join('')
      )
    }),
  )
  pending.set(result, keys)
  return keys
}

export function useRouteKeys(result: Recipes | undefined) {
  const [ready, setReady] = useState<{
    result: Recipes
    keys: string[]
  } | null>(null)
  useEffect(() => {
    let active = true
    if (result)
      routeKeys(result).then(
        (keys) => {
          if (active) setReady({ result, keys })
        },
        () => {
          if (active) setReady({ result, keys: [] })
        },
      )
    return () => {
      active = false
    }
  }, [result])
  return ready && ready.result === result ? ready.keys : null
}

export function resolveRoute(
  keys: readonly string[] | null,
  key: string | null,
) {
  if (!keys || !key) return -1
  const index = keys.indexOf(key)
  return index >= 0 && keys.lastIndexOf(key) === index ? index : -1
}
