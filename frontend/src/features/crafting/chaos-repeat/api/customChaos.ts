import type { Initial } from '../../craftingApi'
import type { AbyssState } from '../../crafting-state/types'
import { resolveCraftingState } from '../../crafting-state/craftingState'
import { currencyOmens } from '../../crafting-state/activeOmens'
import {
  sameItemState,
  sameModifier,
  sameSlot,
} from '../../crafting-state/itemIdentity'
import { rulesetHeaders, verifyRulesetResponse } from '../../rulesetIdentity'
import { storedAbyssItem, verifiedHistoryState } from '../../workbenchHistory'
import type { AppliedItem, ConcreteItem } from '../../workbenchApi'
import { validAbyssResponse } from '../../abyssResponse'
import type { ChaosRepeatAction } from '../chaosRepeatReceipt'

export type CustomChaosContext = {
  state: ConcreteItem
  abyss?: AbyssState | undefined
  activeOmens: string[]
}
export type ChaosRemoval = {
  slotId: string
  modifierId: string | null
  side: 'PREFIX' | 'SUFFIX'
  probability: number
  additions: { modifierId: string; probability: number }[]
}
export type ChaosPreview = {
  status: 'READY' | 'UNAVAILABLE' | 'UNCONFIRMED'
  reason: string
  repeatTargets: string[]
  removals: ChaosRemoval[]
}
export type CustomChaosChoice = {
  removedModifierId: string | null
  removedSlotId: string
  modifierId: string
  probability: number
}
export type CustomChaosApplied = CustomChaosChoice & {
  result: AppliedItem
  abyss?: AbyssState | null
}

const odds = (value: number) =>
  Number.isFinite(value) && value > 0 && value <= 1

async function post(
  endpoint: 'choices' | 'apply',
  context: CustomChaosContext,
  action: ChaosRepeatAction,
  initial: Initial,
  signal: AbortSignal,
  selection?: { slotId: string; modifierId: string; requestId: string },
) {
  const current = resolveCraftingState(context.state, initial, context.abyss)
  const omens = currencyOmens(context.activeOmens)
  const reply = await fetch(
    `/api/v1/crafting/workbench/custom-chaos/${endpoint}`,
    {
      method: 'POST',
      headers: rulesetHeaders(initial.rulesetIdentity),
      signal,
      body: JSON.stringify({
        ...current,
        action,
        activeOmens: omens.requested,
        ...selection,
      }),
    },
  )
  verifyRulesetResponse(reply, initial.rulesetIdentity)
  if (!reply.ok) throw Error('Custom Chaos request failed')
  return { data: await reply.json(), current, omens }
}

export async function previewCustomChaos(
  context: CustomChaosContext,
  action: ChaosRepeatAction,
  initial: Initial,
  signal: AbortSignal,
): Promise<ChaosPreview> {
  const { data, current } = await post(
    'choices',
    context,
    action,
    initial,
    signal,
  )
  const preview = data as ChaosPreview
  if (
    !preview ||
    !['READY', 'UNAVAILABLE', 'UNCONFIRMED'].includes(preview.status) ||
    !Array.isArray(preview.repeatTargets) ||
    !preview.repeatTargets.every((id) =>
      Object.hasOwn(initial.modifiers, id),
    ) ||
    !Array.isArray(preview.removals) ||
    (preview.status === 'READY') !== preview.removals.length > 0 ||
    preview.removals.some((r) => {
      if (
        !r ||
        typeof r.slotId !== 'string' ||
        !odds(r.probability) ||
        !['PREFIX', 'SUFFIX'].includes(r.side) ||
        !Array.isArray(r.additions)
      )
        return true
      const known = context.state.explicits.find(
        (m) => m.modifierId === r.modifierId,
      )
      const recorded = current.abyss?.slots.find((slot) => slot.id === r.slotId)
      if (
        recorded &&
        (recorded.side !== r.side ||
          (recorded.modifier?.modifierId ?? null) !== r.modifierId)
      )
        return true
      if (r.modifierId === null ? !recorded : !known || known.fractured)
        return true
      return r.additions.some(
        (a) =>
          !a ||
          !odds(a.probability) ||
          !Object.hasOwn(initial.modifiers, a.modifierId),
      )
    })
  )
    throw Error('Invalid Custom Chaos preview')
  return preview
}

export async function applyCustomChaos(
  context: CustomChaosContext,
  action: ChaosRepeatAction,
  choice: CustomChaosChoice,
  initial: Initial,
  signal: AbortSignal,
): Promise<CustomChaosApplied> {
  const { data, current, omens } = await post(
    'apply',
    context,
    action,
    initial,
    signal,
    {
      requestId: crypto.randomUUID(),
      slotId: choice.removedSlotId,
      modifierId: choice.modifierId,
    },
  )
  const applied = data as CustomChaosApplied
  const result = applied?.result
  const before = current.state
  if (
    !result?.applied ||
    result.action !== action ||
    !odds(applied.probability) ||
    applied.removedModifierId !== choice.removedModifierId ||
    applied.removedSlotId !== choice.removedSlotId ||
    applied.modifierId !== choice.modifierId ||
    Math.abs(applied.probability - choice.probability) > 1e-12 ||
    !verifiedHistoryState(result.state, initial) ||
    !omens.valid(result.consumedOmens, result.remainingOmens) ||
    !Array.isArray(result.events) ||
    result.events.length !== 2 ||
    !Array.isArray(result.assumptions)
  )
    throw Error('Invalid Custom Chaos result')
  const [removed, added] = result.events
  const addedModifier = result.state.explicits.find(
    (m) => m.modifierId === choice.modifierId,
  )
  const retained = before.explicits.filter(
    (m) => m.modifierId !== choice.removedModifierId,
  )
  if (
    removed?.kind !== 'REMOVE' ||
    removed.modifierId !== (choice.removedModifierId ?? choice.removedSlotId) ||
    added?.kind !== 'ADD' ||
    added.modifierId !== choice.modifierId ||
    !addedModifier ||
    !odds(removed.selectionProbability) ||
    !odds(added.selectionProbability) ||
    Math.abs(
      removed.selectionProbability * added.selectionProbability -
        choice.probability,
    ) > 1e-12 ||
    result.state.explicits.length !== retained.length + 1 ||
    !retained.every((m) =>
      result.state.explicits.some((next) => sameModifier(m, next)),
    ) ||
    !sameItemState(
      {
        ...before,
        explicits: result.state.explicits,
        desecrated: result.state.desecrated ?? [],
        catalystQuality: result.state.catalystQuality,
      },
      result.state,
    )
  )
    throw Error('Invalid Chaos replacement')
  if (current.abyss || applied.abyss) {
    if (
      !current.abyss ||
      !applied.abyss ||
      !validAbyssResponse('validate', applied.abyss, result.state, initial) ||
      !sameItemState(storedAbyssItem(applied.abyss), result.state) ||
      !current.abyss.slots
        .filter((slot) => slot.id !== choice.removedSlotId)
        .every((slot) =>
          applied.abyss!.slots.some((next) => sameSlot(slot, next)),
        )
    )
      throw Error('Invalid Chaos slot replacement')
  } else if (result.state.desecrated?.length)
    throw Error('Unexpected Chaos slots')
  signal.throwIfAborted()
  return {
    ...applied,
    result: {
      ...result,
      rulesetIdentity: initial.rulesetIdentity,
      remainingOmens: omens.restore(result.remainingOmens),
    },
  }
}
