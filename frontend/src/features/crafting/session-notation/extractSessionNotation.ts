import { revealAction } from '../abyss-workbench/revealAction'
import { augments } from '../socketAugments'
import { isBone } from '../desecrationCurrency'
import { sameValues } from '../currencyResultEquality'
import { workbenchCurrencyActions, workbenchOmens } from '../workbenchApi'
import {
  validProjectedCurrencies,
  type Film,
  type Frame,
} from '../workbenchHistory'
import { validChaosRepeatFrame } from '../chaos-repeat/chaosRepeatReceipt'

export type NotationStep = {
  socketOpening?: boolean
  repeatUntilHit?: true
  omensPerUse?: boolean
  expectedUses?: number | null
  maxUses?: number
  customExalt?: { modifierId: string; probability: number }
  customChaos?: NonNullable<Frame['customChaos']>
  work?: Frame['projectedWork']
  kind?: 'reveal'

  number: number
  frameIndex: number
  currencyId: string
  consumedOmenIds: string[]
  omensKnown: boolean
  uses: number
  repeated: boolean
}

export function showsRepeatRange(step: NotationStep): boolean {
  return (
    step.maxUses !== undefined &&
    step.expectedUses == null &&
    step.currencyId !== 'Divine_Orb'
  )
}

export type SessionNotationData = {
  steps: NotationStep[]
  /** Currency applications whose ID or successful-record evidence is missing. */
  omittedFrames: number
  /** Includes missing arrays and unrecognized/invalid recorded omen IDs. */
  incompleteOmens: boolean
}

const augmentIds = new Set(augments.map((a) => a.id))
const currencyIds = new Map<string, string>(
  Object.entries(workbenchCurrencyActions).map(([id, action]) => [action, id]),
)
const omenIds = new Set<string>(workbenchOmens.map((omen) => omen.id))
const nonCurrencyActions = new Set(['IMPORT', 'BASE_SELECTION'])

export function currencyId(action: string): string | undefined {
  return isBone(action) ? action : currencyIds.get(action)
}

function isObservation(action: string): boolean {
  return (
    nonCurrencyActions.has(action) ||
    (action.startsWith('ABYSS_') && action !== 'ABYSS_APPLY')
  )
}

function receipt(frame: Frame) {
  const evidence = frame.evidence
  const manual = frame.manual
  // The two writers use different evidence fields; conflicting records are not proof.
  if (evidence && manual) return undefined
  const record = evidence ?? manual
  return record?.action === frame.action ? record : undefined
}

function recordedChaosProbability(
  frame: Frame,
  choice: NonNullable<Frame['customChaos']>,
): number | undefined {
  const events = frame.evidence?.events
  if (!Array.isArray(events) || events.length !== 2) return undefined
  const [removed, added] = events
  if (
    removed?.kind !== 'REMOVE' ||
    removed.modifierId !== (choice.removed?.id ?? choice.removedSlotId) ||
    added?.kind !== 'ADD' ||
    added.modifierId !== choice.added.id
  )
    return undefined
  const modifier = frame.state.explicits.find(
    (instance) => instance.modifierId === added.modifierId,
  )
  if (!sameValues(added.values, modifier?.values)) return undefined
  const rates = [removed.selectionProbability, added.selectionProbability]
  if (!rates.every((rate) => Number.isFinite(rate) && rate > 0 && rate <= 1))
    return undefined
  return removed.selectionProbability * added.selectionProbability
}

/** Only a successful, receipted transition from a hidden slot to a known modifier is a reveal. */
export function completedReveal(
  frame: Frame,
  before: Frame | undefined,
): boolean {
  if (
    !before ||
    ![revealAction, 'ABYSS_SELECT', 'ABYSS_CHOOSE'].includes(
      frame.action ?? '',
    ) ||
    !receipt(frame)
  )
    return false
  if (
    !Array.isArray(frame.state.desecrated) ||
    !Array.isArray(before.state.desecrated) ||
    !Array.isArray(frame.state.explicits)
  )
    return false
  return !!frame.state.desecrated.some(
    (slot) =>
      !!slot &&
      typeof slot.modifierId === 'string' &&
      before.state.desecrated?.some(
        (previous) =>
          previous.id === slot.id &&
          previous.side === slot.side &&
          previous.modifierId === null,
      ) &&
      frame.state.explicits.some(
        (modifier) => modifier.modifierId === slot.modifierId,
      ),
  )
}

/**
 * Read-only projection of the complete active Film. Writers record only completed
 * applications; observations carry no inferred currency or omen consumption.
 * A branch is a separate Film and retains the selected prefix before adding new steps.
 */
export function extractSessionNotation(
  film: Film | null | undefined,
  cursor: number,
): SessionNotationData {
  const result: SessionNotationData = {
    steps: [],
    omittedFrames: 0,
    incompleteOmens: false,
  }
  if (
    !film ||
    !Number.isInteger(cursor) ||
    cursor < 0 ||
    cursor >= film.frames.length
  )
    return result

  for (let frameIndex = 1; frameIndex < film.frames.length; frameIndex++) {
    const frame = film.frames[frameIndex]!
    if (!validChaosRepeatFrame(frame)) {
      result.omittedFrames++
      continue
    }
    if (
      frame.action === 'SESSION_PLAN' &&
      validProjectedCurrencies(frame.projectedCurrencies)
    ) {
      const crafts = frame.projectedCurrencies
      const [first, second] = crafts
      const socketOpening =
        crafts.length === 2 &&
        first?.currencyId === 'Artificers_Orb' &&
        !!second &&
        augmentIds.has(second.currencyId) &&
        crafts.every(
          (c) =>
            c.omenIds.length === 0 &&
            (c.quantity ?? 1) === 1 &&
            (c.expectedUses === undefined || c.expectedUses === 1) &&
            c.maxUses === undefined &&
            !c.repeatUntilHit,
        )
      for (const craft of socketOpening ? crafts.slice(1) : crafts) {
        result.steps.push({
          number: result.steps.length + 1,
          frameIndex,
          currencyId: craft.currencyId,
          ...(socketOpening ? { socketOpening: true } : {}),
          consumedOmenIds: craft.omenIds,
          omensKnown: true,
          uses: craft.quantity ?? 1,
          repeated: false,
          ...(craft.expectedUses !== undefined
            ? { expectedUses: craft.expectedUses }
            : {}),
          ...(craft.maxUses ? { maxUses: craft.maxUses } : {}),
          ...(craft.repeatUntilHit ? { repeatUntilHit: true } : {}),
          ...(craft.omensPerUse ? { omensPerUse: true } : {}),
        })
      }
      if (frame.projectedWork)
        result.steps.push({
          number: result.steps.length + 1,
          frameIndex,
          work: frame.projectedWork,
          currencyId: '',
          uses: 0,
          consumedOmenIds: [],
          omensKnown: true,
          repeated: false,
        })
      continue
    }
    const reveal = completedReveal(frame, film.frames[frameIndex - 1])
    if (frame.action === null || (!reveal && isObservation(frame.action)))
      continue
    const previous = film.frames[frameIndex - 1]?.state.installedAugments ?? []
    const changed = (frame.state.installedAugments ?? []).filter(
      (a) =>
        !previous.some(
          (p) => p.slotIndex === a.slotIndex && p.augmentId === a.augmentId,
        ),
    )
    const id = reveal
      ? revealAction
      : frame.action === 'INSTALL_AUGMENT' &&
          frame.evidence?.ruleVersion === 'socket-augments-v1' &&
          changed.length === 1 &&
          augments.some((a) => a.id === changed[0]!.augmentId)
        ? changed[0]!.augmentId
        : currencyId(frame.action)
    const recorded = receipt(frame)
    if (!id || !recorded) {
      result.omittedFrames++
      continue
    }
    const consumed: unknown = recorded.consumedOmens
    const validArray =
      Array.isArray(consumed) &&
      consumed.every((id): id is string => typeof id === 'string') &&
      (frame.chaosRepeat !== undefined ||
        new Set(consumed).size === consumed.length)
    const consumedOmenIds = validArray ? [...consumed] : []
    const omensKnown =
      validArray && consumedOmenIds.every((id) => omenIds.has(id))
    result.incompleteOmens ||= !omensKnown
    const chaos = frame.customChaos
    const before = film.frames[frameIndex - 1]!
    const chosenChaos =
      chaos &&
      !frame.chaosRepeat &&
      ['CHAOS', 'GREATER_CHAOS', 'PERFECT_CHAOS'].includes(
        frame.action ?? '',
      ) &&
      typeof chaos.added?.text === 'string' &&
      (chaos.removed === null
        ? before.state.desecrated?.some(
            (slot) =>
              slot.id === chaos.removedSlotId && slot.modifierId === null,
          )
        : typeof chaos.removed?.text === 'string' &&
          before.state.explicits.some(
            (m) => m.modifierId === chaos.removed!.id && !m.fractured,
          ))
    const chaosProbability = chosenChaos
      ? recordedChaosProbability(frame, chaos)
      : undefined
    result.steps.push({
      ...(chaos && chaosProbability !== undefined
        ? { customChaos: { ...chaos, probability: chaosProbability } }
        : {}),
      ...(reveal ? { kind: 'reveal' as const } : {}),
      ...(reveal && frame.projectedRevealLimit
        ? { maxUses: frame.projectedRevealLimit, expectedUses: null }
        : {}),
      ...(frame.customExalt &&
      ['EXALTED', 'GREATER_EXALTED', 'PERFECT_EXALTED'].includes(
        frame.action ?? '',
      ) &&
      Number.isFinite(frame.customExalt.probability) &&
      frame.customExalt.probability > 0 &&
      frame.customExalt.probability <= 1 &&
      frame.state.explicits.some(
        (m) => m.modifierId === frame.customExalt!.modifierId,
      ) &&
      !film.frames[frameIndex - 1]!.state.explicits.some(
        (m) => m.modifierId === frame.customExalt!.modifierId,
      )
        ? { customExalt: frame.customExalt }
        : {}),
      number: result.steps.length + 1,
      frameIndex,
      currencyId: id,
      consumedOmenIds,
      omensKnown,
      uses: frame.chaosRepeat?.uses ?? 1,
      repeated: frame.chaosRepeat !== undefined,
    })
  }
  return result
}
