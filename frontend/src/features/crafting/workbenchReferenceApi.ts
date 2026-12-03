import { craftingFetch as fetch } from '../../shared/gameIdTransport'
import type { Initial } from './craftingApi'
import type { ConcreteItem } from './workbenchApi'
import type { AbyssState } from './AbyssPanel'
import { rulesetHeaders, verifyRulesetResponse } from './rulesetIdentity'
import { sameItemState, sameRevealOffer } from './crafting-state/itemIdentity'
import { storedAbyssItem, verifiedHistoryState } from './workbenchHistory'
import { validAbyssResponse } from './abyssResponse'
import { hasSamplingAugment } from './augmentRules'

import { cachedPool, rememberPool } from './modifier-pool/poolSnapshots'
import { validPoolEntries } from './modifier-pool/poolReference'
import type { PoolReference } from './modifier-pool/poolReference'
export { exclusionReasons } from './modifier-pool/poolReference'
export type {
  ExclusionReason,
  PoolEntry,
  PoolReference,
} from './modifier-pool/poolReference'
async function post(
  path: string,
  body: unknown,
  initial: Initial,
  signal: AbortSignal,
): Promise<unknown> {
  const response = await fetch(`/api/v1/crafting/workbench/${path}`, {
    method: 'POST',
    headers: rulesetHeaders(initial.rulesetIdentity),
    body: JSON.stringify(body),
    signal,
  })
  verifyRulesetResponse(response, initial.rulesetIdentity)
  if (!response.ok) throw new Error('Reference request failed')
  return response.json()
}
export async function loadModifierPools(
  initial: Initial,
  state: ConcreteItem,
  dynamic: boolean,
  signal: AbortSignal,
): Promise<PoolReference> {
  const cached = cachedPool(state, dynamic, initial.rulesetIdentity)
  if (cached) return cached
  const data = (await post(
    'modifier-pools',
    { state, dynamic },
    initial,
    signal,
  )) as PoolReference
  if (!validPoolEntries(data, initial.modifiers))
    throw new Error('Invalid modifier reference')
  if (!signal.aborted)
    rememberPool(state, dynamic, initial.rulesetIdentity, data)
  return data
}
export type SessionCompatibility = {
  compatible: boolean
  sameRules: boolean
  compatibilityId: string | null
  baseCompatibilityId?: string | null
  state: ConcreteItem | null
  abyss: AbyssState | null
  reasons: string[]
}
export async function checkSessionCompatibility(
  initial: Initial,
  state: ConcreteItem,
  abyss: AbyssState | undefined,
  compatibilityId: string | undefined,
  signal: AbortSignal,
): Promise<SessionCompatibility> {
  const data = (await post(
    'session-compatibility',
    { state, abyss, compatibilityId },
    initial,
    signal,
  )) as SessionCompatibility
  if (
    !data ||
    typeof data.compatible !== 'boolean' ||
    typeof data.sameRules !== 'boolean' ||
    !Array.isArray(data.reasons) ||
    data.reasons.some((r) => typeof r !== 'string')
  )
    throw new Error('Invalid compatibility response')
  if (data.compatible) {
    const rebased = { ...state, snapshotId: initial.metadata.snapshotId }
    // Earlier responses only supplied the item key. It verifies the base only if the two agree.
    const baseKey =
      data.baseCompatibilityId === undefined
        ? data.compatibilityId
        : data.baseCompatibilityId
    if (
      !data.state ||
      typeof data.compatibilityId !== 'string' ||
      !data.compatibilityId ||
      data.reasons.length > 0 ||
      typeof baseKey !== 'string' ||
      !baseKey ||
      (initial.compatibilityId !== undefined &&
        initial.compatibilityId !== baseKey) ||
      !verifiedHistoryState(data.state, initial) ||
      !sameItemState(rebased, data.state) ||
      (!hasSamplingAugment(data.state) && data.compatibilityId !== baseKey) ||
      data.sameRules !== (data.compatibilityId === compatibilityId) ||
      (!!abyss && !data.abyss) ||
      (data.abyss &&
        (!validAbyssResponse('validate', data.abyss, data.state, initial) ||
          !sameItemState(data.state, storedAbyssItem(data.abyss)) ||
          (abyss &&
            (!sameItemState(
              {
                ...abyss.item,
                snapshotId: initial.metadata.snapshotId,
              },
              data.abyss.item,
            ) ||
              !sameRevealOffer(
                abyss.offer ?? null,
                data.abyss.offer ?? null,
              )))))
    )
      throw new Error('Invalid continued checkpoint')
  }
  return data
}
