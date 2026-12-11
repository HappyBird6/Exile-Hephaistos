import {
  observedSanctified,
  validSanctification,
} from './sanctification/sanctification'
import { hasSamplingAugment } from './augmentRules'
import { repeatContract } from '../../shared/contracts/public'
import { revealAction } from './abyss-workbench/revealAction'
import type { AbyssState } from './crafting-state/types'
import { baseAffixCapacity } from './baseRegistry'
import { supportsConcreteStateShape } from './workbenchStateShape'
import { isWorkbenchJewel, reviewedBasicJewel } from './basicJewel'
import { verifiedCatalystQuality } from './catalystQuality'
import { maximumQuality, qualityLimitMatches } from './qualityLimit'
import type { Definition, Initial } from './craftingApi'
import type { AppliedItem, ConcreteItem } from './workbenchApi'
import {
  baseWorkbenchAction,
  catalystActionType,
  coupledModelsMatch,
  workbenchActionNames,
  workbenchCurrencyActions,
} from './workbenchApi'
import { isRulesetIdentity } from './rulesetIdentity'
import { validAbyssResponse } from './abyssResponse'
import { itemFromSlots, sameItemState } from './crafting-state/itemIdentity'
import type { ChaosRepeatWitness } from './chaos-repeat/api/types'
import {
  readChaosRepeatReceipt,
  readAbyssChaosRepeatReceipt,
  validChaosRepeatFrame,
} from './chaos-repeat/chaosRepeatReceipt'
import type {
  ChaosRepeatMetadata,
  ChaosRepeatReceipt,
} from './chaos-repeat/chaosRepeatReceipt'

export const historyStorageKey = 'hephaistos.workbench.films.v1'
export const historyStorageLimit = 2_000_000
export type CraftEvidence = Pick<
  AppliedItem,
  | 'snapshotId'
  | 'action'
  | 'ruleVersion'
  | 'ledgerVersion'
  | 'events'
  | 'assumptions'
  | 'consumedOmens'
  | 'qualityLimit'
  | 'rulesetIdentity'
>
/** 체크포인트의 재료와 반복 상한. 기대 횟수가 null이면 비용은 확인된 최소 사용량만큼의 하한이다. */
export type PlannedCurrency = {
  repeatUntilHit?: true
  currencyId: string
  omenIds: string[]
  /** Exact material count on a single planned step. */
  quantity?: number
  expectedUses?: number | null
  omensPerUse?: boolean
  maxUses?: number
}
function isChaosCurrency(currencyId: string) {
  const action = workbenchCurrencyActions[currencyId]
  return typeof action === 'string' && baseWorkbenchAction(action) === 'CHAOS'
}

/** 준비 결과에 따라 카오스를 쓸 수 없는 분기는 0개를 소비해 반복 전체의 평균이 1 미만일 수 있다. */
export function boundedChaosCurrency(
  currencyId: string,
  maxUses: number | undefined,
) {
  return (
    maxUses !== undefined &&
    Number.isInteger(maxUses) &&
    maxUses > 1 &&
    maxUses <= repeatContract.maximumUses &&
    isChaosCurrency(currencyId)
  )
}
export function validExpectedUses(
  count: unknown,
  currencyId: string,
  maxUses?: number,
): count is number {
  return (
    typeof count === 'number' &&
    Number.isFinite(count) &&
    count > 0 &&
    (count >= 1 || boundedChaosCurrency(currencyId, maxUses)) &&
    (maxUses === undefined || count <= maxUses)
  )
}

export function validProjectedCurrencies(
  value: unknown,
): value is PlannedCurrency[] {
  return (
    Array.isArray(value) &&
    value.length <= 16 &&
    value.every(
      (step) =>
        step &&
        typeof step.currencyId === 'string' &&
        step.currencyId.length <= 160 &&
        Array.isArray(step.omenIds) &&
        step.omenIds.length <= 8 &&
        step.omenIds.every(
          (id: unknown) => typeof id === 'string' && id.length <= 160,
        ) &&
        (step.quantity === undefined ||
          (Number.isSafeInteger(step.quantity) &&
            step.quantity > 0 &&
            step.expectedUses === undefined &&
            step.maxUses === undefined &&
            !step.repeatUntilHit)) &&
        (step.repeatUntilHit === undefined ||
          (step.repeatUntilHit === true &&
            step.maxUses === undefined &&
            step.omenIds.length === 0 &&
            isChaosCurrency(step.currencyId))) &&
        (step.omensPerUse === undefined ||
          (step.omensPerUse === true && step.maxUses !== undefined)) &&
        (step.expectedUses === undefined ||
          step.expectedUses === null ||
          validExpectedUses(
            step.expectedUses,
            step.currencyId,
            step.maxUses,
          )) &&
        (step.maxUses === undefined ||
          (Number.isInteger(step.maxUses) &&
            step.maxUses >= repeatContract.minimumUses &&
            step.maxUses <= repeatContract.maximumUses)),
    )
  )
}
export type ProbabilityBounds = { lower: number; upper: number }
export type ProjectedChance = {
  probability: number | null
  probabilityBounds?: ProbabilityBounds
  assumesEligibleReveal?: true
}
export type ProjectedOmenOutcomes = {
  success: ProjectedChance
  recoverable: ProjectedChance
  failure: ProjectedChance
}
/** Presentation hints for the live support preview. Structured clones and JSON retain the real item only. */
export const acquisitionPreview = Symbol('acquisitionPreview')
export type AcquisitionPreview = {
  tierRanges: readonly string[][]
  otherIds?: readonly string[]
  dummyId?: string
}
export type Frame = {
  compatibilityId?: string
  [acquisitionPreview]?: AcquisitionPreview
  /** 공개 확률이 미확정인 빛·소멸·뼈 반복의 전체 공개 한도다. */
  projectedRevealLimit?: number
  projectedChance?: ProjectedChance
  projectedOmenOutcomes?: ProjectedOmenOutcomes
  projectedWork?:
    | 'DESECRATE_PREFIX'
    | 'DESECRATE_SUFFIX'
    | 'QUALITY_20'
    | 'QUALITY_40'
    | 'UNSPECIFIED_CATALYST_40'
  projectedCurrencies?: PlannedCurrency[]
  rulesetIdentity?: string
  state: ConcreteItem
  action: string | null
  evidence?: CraftEvidence
  abyss?: AbyssState
  manual?: { rulesetIdentity: string; action: string; consumedOmens?: string[] }
  customExalt?: { modifierId: string; probability: number }
  customChaos?: {
    removedSlotId: string
    removed: Definition | null
    added: Definition
    probability: number
  }
  chaosRepeat?: ChaosRepeatMetadata
  chaosRepeatWitness?: ChaosRepeatWitness
}
export type Film = {
  /** Saved success probability of the complete projected crafting route. */
  projectedRouteChance?: ProjectedChance
  plannedSteps?: string[]
  compatibilityId?: string
  continuationOf?: {
    sessionId: string
    frameIndex: number
    rulesetIdentity?: string
  }

  id: string
  createdAt: string
  updatedAt?: string
  favoriteAt?: string
  /** Library metadata is optional so original v1 records remain untouched. */
  title?: string
  favorite?: boolean
  sessionNumber?: number
  /** Exact clipboard provenance; never a recalculated current-item display. */
  sourceDocument?: string
  frames: Frame[]
  rulesetIdentity?: string
}

/** An untyped quality checkpoint is a plan. A later concrete catalyst application supersedes it. */
export function hasUnspecifiedQuality(film: Film, cursor: number) {
  for (let index = cursor; index >= 0; index--) {
    const frame = film.frames[index]
    if (!frame) return false
    if (
      frame.projectedWork === 'UNSPECIFIED_CATALYST_40' &&
      frame.action === 'SESSION_PLAN'
    )
      return true
    if (
      catalystActionType(frame.action) ||
      (Array.isArray(frame.projectedCurrencies) &&
        frame.projectedCurrencies.some((step) =>
          catalystActionType(workbenchCurrencyActions[step?.currencyId]),
        ))
    )
      return false
  }
  return false
}

function unitProbability(value: unknown): value is number {
  return (
    typeof value === 'number' &&
    Number.isFinite(value) &&
    value >= 0 &&
    value <= 1
  )
}
export function validStepChance(value: unknown): value is ProjectedChance {
  if (!value || typeof value !== 'object' || !('probability' in value))
    return false
  const p = value.probability
  if (p !== null && !unitProbability(p)) return false
  if (!('probabilityBounds' in value)) return true
  const bounds = value.probabilityBounds
  return (
    !!bounds &&
    typeof bounds === 'object' &&
    'lower' in bounds &&
    unitProbability(bounds.lower) &&
    'upper' in bounds &&
    unitProbability(bounds.upper) &&
    bounds.lower <= bounds.upper &&
    (p === null || (bounds.lower <= p && p <= bounds.upper))
  )
}
export type FilmRulesetStatus =
  'current' | 'mismatch' | 'legacy-unverified' | 'inconsistent'

/** Only projected Chaos using Whittling and at most one Erasure has these three outcomes. */
export function projectedWhittlingOutcomes(
  frame: Frame,
): ProjectedOmenOutcomes | undefined {
  const outcomes = frame.projectedOmenOutcomes
  const crafts = frame.projectedCurrencies
  if (
    !outcomes ||
    frame.action !== 'SESSION_PLAN' ||
    frame.manual ||
    frame.evidence ||
    !validProjectedCurrencies(crafts) ||
    crafts.length !== 1
  )
    return undefined
  const craft = crafts[0]!
  if (!isChaosCurrency(craft.currencyId)) return undefined
  const omens = craft.omenIds
  if (
    !omens.includes('Omen_of_Whittling') ||
    !(
      omens.length === 1 ||
      (omens.length === 2 &&
        (omens.includes('Omen_of_Sinistral_Erasure') ||
          omens.includes('Omen_of_Dextral_Erasure')))
    )
  )
    return undefined
  const chances = [outcomes.success, outcomes.recoverable, outcomes.failure]
  if (
    !chances.every(
      (chance) =>
        validStepChance(chance) &&
        (chance.probability !== null || chance.probabilityBounds),
    )
  )
    return undefined
  const lower = chances.reduce(
    (sum, c) => sum + (c.probability ?? c.probabilityBounds!.lower),
    0,
  )
  const upper = chances.reduce(
    (sum, c) => sum + (c.probability ?? c.probabilityBounds!.upper),
    0,
  )
  return lower <= 1 + Number.EPSILON * 2 && upper >= 1 - Number.EPSILON * 2
    ? outcomes
    : undefined
}

function validRepeatFrame(frame: Frame): boolean {
  if (
    frame.projectedOmenOutcomes !== undefined &&
    !projectedWhittlingOutcomes(frame)
  )
    return false
  if (
    frame.projectedChance !== undefined &&
    !validStepChance(frame.projectedChance)
  )
    return false
  if (
    frame.projectedRevealLimit !== undefined &&
    (frame.action !== revealAction ||
      !frame.rulesetIdentity ||
      frame.manual?.action !== revealAction ||
      frame.manual.rulesetIdentity !== frame.rulesetIdentity ||
      !validStepChance(frame.projectedChance) ||
      frame.projectedChance.probability !== null ||
      !Number.isInteger(frame.projectedRevealLimit) ||
      frame.projectedRevealLimit < 2 ||
      frame.projectedRevealLimit > 1000)
  )
    return false
  if (!validChaosRepeatFrame(frame)) return false
  if (frame.chaosRepeatWitness?.kind !== 'ABYSS') return true
  try {
    return (
      !!frame.abyss &&
      supportsConcreteStateShape(frame.abyss.item) &&
      Array.isArray(frame.abyss.slots) &&
      sameItemState(frame.state, storedAbyssItem(frame.abyss))
    )
  } catch {
    return false
  }
}

export function filmRulesetStatus(
  film: Film,
  identity: string,
): FilmRulesetStatus {
  if (
    film.projectedRouteChance !== undefined &&
    !validStepChance(film.projectedRouteChance)
  )
    return 'inconsistent'
  const identities: unknown[] = [film.rulesetIdentity]
  for (const [index, frame] of film.frames.entries()) {
    if (
      !validRepeatFrame(frame) ||
      (index === 0 && Object.hasOwn(frame, 'chaosRepeat'))
    )
      return 'inconsistent'
    identities.push(frame.rulesetIdentity)
    if (index > 0 && frame.projectedCurrencies !== undefined) {
      if (
        !validProjectedCurrencies(frame.projectedCurrencies) ||
        frame.action !== 'SESSION_PLAN' ||
        frame.evidence ||
        frame.manual
      )
        return 'inconsistent'
    } else if (index > 0 || frame.evidence)
      identities.push(
        frame.manual?.action === frame.action
          ? frame.manual.rulesetIdentity
          : frame.evidence?.rulesetIdentity,
      )
  }
  const present = identities.filter((value) => value !== undefined)
  if (
    present.some((value) => !isRulesetIdentity(value)) ||
    new Set(present).size > 1
  )
    return 'inconsistent'
  if (present.length !== identities.length) return 'legacy-unverified'
  return isRulesetIdentity(identity) && film.rulesetIdentity === identity
    ? 'current'
    : 'mismatch'
}
export type Films = {
  version: 1
  films: Film[]
  /** Local ID remapping only; never overwrite fields inside an imported Film. */
  importSources?: Record<string, string>
  active: string | null
  cursor: number
  nextSessionNumber?: number
  /** Only the latest deletion remains recoverable until this absolute deadline. */
  pendingDeletion?: { deletion: FilmDeletion; expiresAt: number }
}
export const emptyFilms = (): Films => ({
  version: 1,
  films: [],
  active: null,
  cursor: 0,
})
export const currentFilm = (films: Films) =>
  films.films.find((film) => film.id === films.active)
export const currentFrame = (films: Films) =>
  currentFilm(films)?.frames[films.cursor]

export function filmSessionNumber(film: Film, index: number): number {
  return Number.isSafeInteger(film.sessionNumber) && film.sessionNumber! > 0
    ? film.sessionNumber!
    : index + 1
}

function nextFilmNumber(films: Films): number {
  return Math.max(
    Number.isSafeInteger(films.nextSessionNumber) &&
      films.nextSessionNumber! > 0
      ? films.nextSessionNumber!
      : 1,
    ...films.films.map((film, index) => filmSessionNumber(film, index) + 1),
  )
}

/** Metadata edits never rebuild item frames, original text or ruleset evidence. */
export function updateFilmMetadata(
  films: Films,
  id: string,
  metadata: { title?: string; favorite?: boolean },
): Films {
  if (!films.films.some((film) => film.id === id)) return films
  return {
    ...films,
    films: films.films.map((film) =>
      film.id === id
        ? {
            ...film,
            ...metadata,
            ...(metadata.favorite === true
              ? { favoriteAt: new Date().toISOString() }
              : {}),
          }
        : film,
    ),
  }
}

export type FilmDeletion = {
  film: Film
  index: number
  active: string | null
  cursor: number
  nextActive: string | null
  nextCursor: number
}

/** Deletes exactly one explicitly identified session; callers retain the undo token. */
export function deleteFilm(
  history: Films,
  id: string,
): { history: Films; deletion: FilmDeletion } | null {
  const index = history.films.findIndex((film) => film.id === id)
  if (index < 0) return null
  // Stabilize legacy display numbers before removing an entry from the list.
  const numbered = history.films.map((film, position) => ({
    ...film,
    sessionNumber: filmSessionNumber(film, position),
  }))
  const films = numbered.filter((film) => film.id !== id)
  const replacement = films[Math.min(index, films.length - 1)]
  const active =
    history.active === id ? (replacement?.id ?? null) : history.active
  const cursor =
    history.active === id
      ? replacement
        ? replacement.frames.length - 1
        : 0
      : history.cursor
  return {
    history: {
      ...history,
      films,
      active,
      cursor,
      nextSessionNumber: nextFilmNumber(history),
    },
    deletion: {
      film: numbered[index]!,
      index,
      active: history.active,
      cursor: history.cursor,
      nextActive: active,
      nextCursor: cursor,
    },
  }
}

/** Restores the exact record without discarding sessions or edits made after deletion. */
export function undoFilmDeletion(
  history: Films,
  deletion: FilmDeletion,
): Films {
  if (history.films.some((film) => film.id === deletion.film.id)) return history
  const films = [...history.films]
  films.splice(Math.min(deletion.index, films.length), 0, deletion.film)
  const restoreSelection =
    history.active === deletion.nextActive &&
    history.cursor === deletion.nextCursor
  return {
    ...history,
    films,
    active: restoreSelection ? deletion.active : history.active,
    cursor: restoreSelection ? deletion.cursor : history.cursor,
  }
}

export function validPlannedSteps(value: unknown) {
  return (
    value === undefined ||
    (Array.isArray(value) &&
      value.every((step) => typeof step === 'string' && step.length > 0))
  )
}
export function validStoredFilm(film: Film): boolean {
  return Boolean(
    film &&
    typeof film.id === 'string' &&
    typeof film.createdAt === 'string' &&
    (film.projectedRouteChance === undefined ||
      validStepChance(film.projectedRouteChance)) &&
    validPlannedSteps(film.plannedSteps) &&
    (film.sourceDocument === undefined ||
      typeof film.sourceDocument === 'string') &&
    (film.compatibilityId === undefined ||
      typeof film.compatibilityId === 'string') &&
    (film.continuationOf === undefined ||
      (typeof film.continuationOf.sessionId === 'string' &&
        Number.isSafeInteger(film.continuationOf.frameIndex) &&
        film.continuationOf.frameIndex >= 0 &&
        (film.continuationOf.rulesetIdentity === undefined ||
          isRulesetIdentity(film.continuationOf.rulesetIdentity)))) &&
    Array.isArray(film.frames) &&
    film.frames.length > 0 &&
    film.frames.every(
      (frame, index) =>
        frame &&
        (frame.compatibilityId === undefined ||
          (typeof frame.compatibilityId === 'string' &&
            frame.compatibilityId.length > 0)) &&
        typeof frame.state === 'object' &&
        frame.state !== null &&
        (frame.action === null || typeof frame.action === 'string') &&
        (frame.projectedCurrencies === undefined ||
          (index > 0 &&
            frame.action === 'SESSION_PLAN' &&
            validProjectedCurrencies(frame.projectedCurrencies))) &&
        validRepeatFrame(frame) &&
        (index > 0 || !Object.hasOwn(frame, 'chaosRepeat')),
    ),
  )
}
function validPendingDeletion(
  pending: NonNullable<Films['pendingDeletion']>,
  films: Film[],
): boolean {
  const token = pending?.deletion
  const original =
    token?.active === token?.film?.id
      ? token?.film
      : films.find((film) => film.id === token?.active)
  const next = films.find((film) => film.id === token?.nextActive)
  return Boolean(
    pending &&
    Number.isFinite(pending.expiresAt) &&
    pending.expiresAt > 0 &&
    token &&
    validStoredFilm(token.film) &&
    Number.isInteger(token.index) &&
    token.index >= 0 &&
    Number.isInteger(token.cursor) &&
    token.cursor >= 0 &&
    Number.isInteger(token.nextCursor) &&
    token.nextCursor >= 0 &&
    (token.active === null || typeof token.active === 'string') &&
    (token.nextActive === null || typeof token.nextActive === 'string') &&
    (token.active === null ||
      (original && token.cursor < original.frames.length)) &&
    (token.nextActive === null ||
      (next && token.nextCursor < next.frames.length)),
  )
}

export function validateFilms(value: Films) {
  if (
    value?.version !== 1 ||
    !Array.isArray(value.films) ||
    !Number.isInteger(value.cursor) ||
    value.cursor < 0 ||
    !value.films.every(validStoredFilm) ||
    (value.pendingDeletion !== undefined &&
      !validPendingDeletion(value.pendingDeletion, value.films)) ||
    new Set(value.films.map((film) => film.id)).size !== value.films.length ||
    (value.active !== null && (!currentFilm(value) || !currentFrame(value)))
  )
    throw new Error('Saved history is invalid. It has not been overwritten.')
}

// A future per-user DB repository can replace this boundary without changing film semantics.
export interface FilmRepository {
  load(): Films | Promise<Films>
  save(films: Films, expected?: Films): void | Promise<void>
}
export class LocalFilmRepository implements FilmRepository {
  constructor(private storage: Pick<Storage, 'getItem' | 'setItem'>) {}
  load(): Films {
    const raw = this.storage.getItem(historyStorageKey)
    if (!raw) return emptyFilms()
    if (raw.length * 2 > historyStorageLimit)
      throw new Error('Saved history exceeds the supported size.')
    const value = JSON.parse(raw) as Films
    validateFilms(value)
    return value
  }
  save(films: Films) {
    if (new Set(films.films.map((film) => film.id)).size !== films.films.length)
      throw new Error('Duplicate session IDs. Existing storage is preserved.')
    if (
      !films.films.every(
        (film) =>
          (film.projectedRouteChance === undefined ||
            validStepChance(film.projectedRouteChance)) &&
          film.frames.every(
            (frame, index) =>
              (frame.projectedCurrencies === undefined ||
                (index > 0 &&
                  frame.action === 'SESSION_PLAN' &&
                  validProjectedCurrencies(frame.projectedCurrencies))) &&
              validRepeatFrame(frame) &&
              (index > 0 || !Object.hasOwn(frame, 'chaosRepeat')),
          ),
      )
    )
      throw new Error('Invalid repeat history. Existing storage is preserved.')
    const raw = JSON.stringify(films)
    if (raw.length * 2 > historyStorageLimit)
      throw new Error('History storage limit reached.')
    // Preserve the exact pre-boundary bytes before the first write, including selection changes.
    const archiveKey = historyStorageKey + '.preserved'
    const previous = this.storage.getItem(historyStorageKey)
    if (previous !== null && this.storage.getItem(archiveKey) === null)
      this.storage.setItem(archiveKey, previous)
    this.storage.setItem(historyStorageKey, raw)
  }
}

/** A saved key belongs to its frame and the uninterrupted crafting steps following it. */
export function frameCompatibilityId(
  film: Pick<Film, 'compatibilityId'> & Partial<Pick<Film, 'frames'>>,
  frame: Frame,
): string | undefined {
  if (frame.compatibilityId) return frame.compatibilityId
  const frames = film.frames
  if (!frames) return undefined
  for (let i = frames.indexOf(frame); i >= 0; i--) {
    const step = frames[i]!
    if (step.rulesetIdentity !== frame.rulesetIdentity) return undefined
    if (step.compatibilityId) return step.compatibilityId
    if (step.action === 'INSTALL_AUGMENT') return undefined
    if (i === 0) return film.compatibilityId
    const current = step.state.installedAugments ?? []
    const prior = frames[i - 1]!.state.installedAugments ?? []
    if (
      current.length !== prior.length ||
      current.some(
        (a, j) =>
          a.augmentId !== prior[j]?.augmentId ||
          a.slotIndex !== prior[j]?.slotIndex,
      )
    )
      return undefined
  }
  return undefined
}
export function startFilm(
  films: Films,
  root: ConcreteItem,
  id: string,
  rulesetIdentity: string,
  sourceDocument?: string,
  compatibilityId?: string,
): Films {
  if (!isRulesetIdentity(rulesetIdentity))
    throw new Error('Ruleset identity is required.')
  if (films.films.some((film) => film.id === id))
    throw new Error(
      'Session ID already exists. Original sessions are preserved.',
    )
  return {
    ...films,
    nextSessionNumber: nextFilmNumber(films) + 1,
    films: [
      ...films.films,
      {
        id,
        sessionNumber: nextFilmNumber(films),
        rulesetIdentity,
        ...(compatibilityId ? { compatibilityId } : {}),
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
        ...(sourceDocument !== undefined ? { sourceDocument } : {}),
        frames: [
          {
            state: structuredClone(root),
            action: null,
            rulesetIdentity,
            ...(compatibilityId ? { compatibilityId } : {}),
          },
        ],
      },
    ],
    active: id,
    cursor: 0,
  }
}
/** Fork the selected path, retaining all earlier receipts without changing its source film. */
export function forkFilm(
  films: Films,
  before: ConcreteItem,
  id: string,
  rulesetIdentity: string,
  compatibilityId?: string,
): Films {
  const source = currentFilm(films)
  const matches =
    source?.rulesetIdentity === rulesetIdentity &&
    source.frames[0]?.rulesetIdentity === rulesetIdentity &&
    sameItemState(currentFrame(films)?.state, before)
  const next = startFilm(
    films,
    before,
    id,
    rulesetIdentity,
    matches ? source?.sourceDocument : undefined,
    matches
      ? frameCompatibilityId(source, source.frames[films.cursor]!)
      : hasSamplingAugment(before)
        ? undefined
        : compatibilityId,
  )
  if (source && matches) {
    const created = currentFilm(next)!
    created.frames = structuredClone(source.frames.slice(0, films.cursor + 1))
    const rootKey = frameCompatibilityId(source, source.frames[0]!)
    if (rootKey) created.frames[0]!.compatibilityId = rootKey
    else delete created.compatibilityId
    if (
      source.projectedRouteChance &&
      created.frames.length === source.frames.length
    )
      created.projectedRouteChance = structuredClone(
        source.projectedRouteChance,
      )
    created.continuationOf = {
      sessionId: source.id,
      frameIndex: films.cursor,
      rulesetIdentity,
    }
    next.cursor = created.frames.length - 1
  }
  return next
}
/** Starts a current-rules checkpoint without altering the original film or its provenance. */
export function continueFilm(
  films: Films,
  source: Film,
  frameIndex: number,
  state: ConcreteItem,
  abyss: AbyssState | null,
  id: string,
  rulesetIdentity: string,
  compatibilityId: string,
): Films {
  const next = startFilm(
    films,
    state,
    id,
    rulesetIdentity,
    undefined,
    compatibilityId,
  )
  const created = next.films[next.films.length - 1]!
  created.continuationOf = {
    sessionId: source.id,
    frameIndex,
    ...(source.rulesetIdentity
      ? { rulesetIdentity: source.rulesetIdentity }
      : {}),
  }
  if (abyss) created.frames[0]!.abyss = structuredClone(abyss)
  return next
}
/** A changed recipe no longer has the success probability of the original route. */
function replaceFilmFrames(film: Film, frames: Frame[]): Film {
  const updated = { ...film, frames, updatedAt: new Date().toISOString() }
  delete updated.projectedRouteChance
  return updated
}
export function recordCraft(
  films: Films,
  before: ConcreteItem,
  result: AppliedItem,
  id: string,
  compatibilityId?: string,
  abyss?: AbyssState,
): Films {
  if (!result.applied) return films
  if (
    (abyss && !sameItemState(itemFromSlots(abyss), result.state)) ||
    (((sameItemState(currentFrame(films)?.state, before) &&
      currentFrame(films)?.abyss) ||
      result.state.desecrated?.length) &&
      !abyss)
  )
    throw Error('Missing or inconsistent crafting checkpoint')
  let next = films
  const film = currentFilm(next)
  if (
    !isRulesetIdentity(result.rulesetIdentity) ||
    (film && filmRulesetStatus(film, result.rulesetIdentity) !== 'current')
  )
    throw new Error(
      'Saved ruleset is unverified or inconsistent. Start a new craft; the original record is preserved.',
    )
  if (
    !film ||
    next.cursor !== film.frames.length - 1 ||
    !sameItemState(currentFrame(next)?.state, before)
  )
    next = forkFilm(next, before, id, result.rulesetIdentity, compatibilityId)
  const active = currentFilm(next)!
  const frames = [
    ...active.frames,
    {
      state: structuredClone(result.state),
      ...(result.action === 'INSTALL_AUGMENT' && result.compatibilityId
        ? { compatibilityId: result.compatibilityId }
        : {}),
      ...(abyss ? { abyss: structuredClone(abyss) } : {}),
      rulesetIdentity: result.rulesetIdentity,
      action: result.action,
      evidence: structuredClone({
        snapshotId: result.snapshotId,
        rulesetIdentity: result.rulesetIdentity,
        action: result.action,
        ruleVersion: result.ruleVersion,
        ledgerVersion: result.ledgerVersion,
        events: result.events,
        assumptions: result.assumptions,
        consumedOmens: result.consumedOmens,
        ...(result.qualityLimit ? { qualityLimit: result.qualityLimit } : {}),
      }),
    },
  ]
  return {
    ...next,
    films: next.films.map((entry) =>
      entry.id === active.id ? replaceFilmFrames(entry, frames) : entry,
    ),
    cursor: frames.length - 1,
  }
}

/** Records one batch frame after dedicated response validation, never N fake rolls. */
export function recordChaosRepeat(
  films: Films,
  receipt: ChaosRepeatReceipt | null,
  id: string,
  initial: Initial,
): Films {
  const abyssInput = readAbyssChaosRepeatReceipt(receipt)
  if (abyssInput) {
    const {
      before,
      finalState,
      finalWitness,
      rulesetIdentity,
      action,
      uses,
      consumedOmens,
    } = abyssInput
    const beforeItem = storedAbyssItem(before)
    const finalItem = storedAbyssItem(finalState)
    if (
      rulesetIdentity !== initial.rulesetIdentity ||
      !verifiedHistoryState(beforeItem, initial) ||
      !verifiedHistoryState(finalItem, initial) ||
      !validAbyssResponse('validate', before, before.item, initial) ||
      !validAbyssResponse('validate', finalState, before.item, initial)
    )
      throw new Error(
        'Could not verify repeat history. The original is preserved.',
      )
    const next = recordAbyss(
      films,
      beforeItem,
      finalState,
      action,
      id,
      rulesetIdentity,
      consumedOmens,
      initial.compatibilityId,
    )
    const active = currentFilm(next)!
    const frames = active.frames.map((frame, index): Frame =>
      index === next.cursor
        ? {
            ...frame,
            chaosRepeat: { version: 1, action, uses },
            chaosRepeatWitness: finalWitness,
          }
        : index === next.cursor - 1 &&
            active.id !== films.active &&
            !frame.abyss
          ? { ...frame, abyss: structuredClone(before) }
          : frame,
    )
    if (!validRepeatFrame(frames[next.cursor]!))
      throw new Error(
        'Could not verify repeat history. The original is preserved.',
      )
    return {
      ...next,
      films: next.films.map((film) =>
        film === active
          ? { ...film, frames, updatedAt: new Date().toISOString() }
          : film,
      ),
    }
  }
  const input = readChaosRepeatReceipt(receipt)
  if (!input) return films
  const { before, action, uses, finalWitness, consumedOmens } = input
  const result = { ...finalWitness, consumedOmens }
  const metadata: ChaosRepeatMetadata = { version: 1, action, uses }
  const candidate: Frame = {
    state: result.state,
    rulesetIdentity: result.rulesetIdentity,
    action,
    evidence: result,
    chaosRepeat: metadata,
    ...(input.witness ? { chaosRepeatWitness: input.witness } : {}),
  }
  if (
    !verifiedHistoryState(before, initial) ||
    !verifiedFrameEvidence(candidate, initial)
  )
    throw new Error(
      'Could not verify repeat history. The original is preserved.',
    )
  // recordCraft only appends evidence; it does not run the one-application API validator.
  const next = recordCraft(films, before, result, id, initial.compatibilityId)
  const active = currentFilm(next)!
  return {
    ...next,
    films: next.films.map((film) =>
      film === active
        ? {
            ...film,
            frames: film.frames.map((frame, index) =>
              index === next.cursor
                ? {
                    ...frame,
                    chaosRepeat: metadata,
                    ...(input.witness
                      ? { chaosRepeatWitness: input.witness }
                      : {}),
                  }
                : frame,
            ),
          }
        : film,
    ),
  }
}
/** Observations are steps, not invented currency rolls or probabilities. */
export function recordAbyss(
  films: Films,
  before: ConcreteItem,
  abyss: AbyssState,
  action: string,
  id: string,
  rulesetIdentity: string,
  consumedOmens: string[] = [],
  compatibilityId?: string,
): Films {
  if (!isRulesetIdentity(rulesetIdentity))
    throw new Error('Ruleset identity required')
  const film = currentFilm(films)
  if (film && filmRulesetStatus(film, rulesetIdentity) !== 'current')
    throw new Error('Saved ruleset is unverified')
  const matches = sameItemState(currentFrame(films)?.state, before)
  const next =
    film && films.cursor === film.frames.length - 1 && matches
      ? films
      : forkFilm(films, before, id, rulesetIdentity, compatibilityId)
  const active = currentFilm(next)!
  const frame: Frame = {
    state: structuredClone(storedAbyssItem(abyss)),
    action,
    rulesetIdentity,
    abyss: structuredClone(abyss),
    manual: {
      rulesetIdentity,
      action,
      consumedOmens: [...consumedOmens],
    },
  }
  const frames = [...active.frames, frame]
  return {
    ...next,
    films: next.films.map((f) =>
      f.id === active.id ? replaceFilmFrames(f, frames) : f,
    ),
    cursor: frames.length - 1,
  }
}

export const storedAbyssItem = itemFromSlots

export function viewFrame(films: Films, cursor: number): Films {
  const film = currentFilm(films)
  return film &&
    Number.isInteger(cursor) &&
    cursor >= 0 &&
    cursor < film.frames.length
    ? { ...films, cursor }
    : films
}

function removedHiddenChaosSlot(
  frame: Frame,
  before: ConcreteItem | undefined,
  initial: Initial,
  slotId: string,
): boolean {
  const choice = frame.customChaos
  const action = frame.evidence?.action
  if (
    !before ||
    frame.chaosRepeat ||
    !action ||
    baseWorkbenchAction(action) !== 'CHAOS' ||
    choice?.removed !== null ||
    choice.removedSlotId !== slotId ||
    before.itemLevel !== frame.state.itemLevel ||
    !before.desecrated?.some(
      (slot) => slot.id === slotId && slot.modifierId === null,
    ) ||
    !verifiedHistoryState(before, initial)
  )
    return false
  const abyss = frame.abyss
  const replacement = abyss?.slots.find((slot) => slot.id === slotId)
  return (
    !!abyss &&
    replacement?.desecrated === false &&
    replacement.modifier?.modifierId === choice.added.id &&
    sameItemState(itemFromSlots(abyss), frame.state)
  )
}

// Invalid optional evidence does not discard item frames or overwrite existing storage.
export function verifiedFrameEvidence(
  frame: Frame,
  initial: Initial,
  before?: ConcreteItem,
): CraftEvidence | undefined {
  try {
    const e = frame.evidence
    if (
      !e ||
      !validRepeatFrame(frame) ||
      frame.rulesetIdentity !== initial.rulesetIdentity ||
      e.rulesetIdentity !== initial.rulesetIdentity ||
      (e.qualityLimit !== undefined &&
        (e.qualityLimit === null
          ? maximumQuality(frame.state, initial.modifiers) !== null
          : !qualityLimitMatches(
              e.qualityLimit,
              frame.state,
              initial.modifiers,
            ))) ||
      !verifiedHistoryState(frame.state, initial) ||
      e.action !== frame.action ||
      !Object.hasOwn(workbenchActionNames, e.action) ||
      (e.snapshotId !== frame.state.snapshotId &&
        !initial.compatibleSnapshotIds?.includes(e.snapshotId)) ||
      typeof e.ruleVersion !== 'string' ||
      !e.ruleVersion.trim() ||
      typeof e.ledgerVersion !== 'string' ||
      !e.ledgerVersion.trim() ||
      !Array.isArray(e.consumedOmens) ||
      !e.consumedOmens.every((id) => typeof id === 'string') ||
      !Array.isArray(e.events) ||
      !Array.isArray(e.assumptions)
    )
      return undefined
    const instances = [...frame.state.implicits, ...frame.state.explicits]
    if (
      !e.events.every((event) => {
        if (
          ![
            'ADD',
            'REMOVE',
            'REROLL_IMPLICIT',
            'REROLL_EXPLICIT',
            'FRACTURE',
          ].includes(event.kind) ||
          (!Object.hasOwn(initial.modifiers, event.modifierId) &&
            !(
              event.kind === 'REMOVE' &&
              removedHiddenChaosSlot(frame, before, initial, event.modifierId)
            )) ||
          !event.values ||
          !Number.isFinite(event.selectionProbability) ||
          event.selectionProbability < 0 ||
          event.selectionProbability > 1 ||
          !Object.values(event.values).every(Number.isSafeInteger)
        )
          return false
        if (event.kind === 'REMOVE')
          return Object.keys(event.values).length === 0
        const item = instances.find((m) => m.modifierId === event.modifierId)
        return (
          !!item &&
          Object.keys(event.values).length ===
            Object.keys(item.values).length &&
          Object.entries(item.values).every(
            ([id, value]) => event.values[id] === value,
          )
        )
      }) ||
      !e.assumptions.every((a) => {
        if (
          typeof a.id !== 'string' ||
          typeof a.candidateUnit !== 'string' ||
          typeof a.reason !== 'string' ||
          !Number.isSafeInteger(a.n) ||
          a.n <= 0 ||
          !Array.isArray(a.candidates) ||
          !a.candidates.every((id) => typeof id === 'string') ||
          !(a.min === null || Number.isSafeInteger(a.min)) ||
          !(a.max === null || Number.isSafeInteger(a.max)) ||
          typeof a.sourceUrl !== 'string'
        )
          return false
        return ['https:', 'http:'].includes(new URL(a.sourceUrl).protocol)
      }) ||
      !coupledModelsMatch({ ...e, state: frame.state }, initial.modifiers)
    )
      return undefined
    return e
  } catch {
    return undefined
  }
}

// Stored concrete items are untrusted. Do not render or craft from them until the catalog agrees.
export function verifiedHistoryState(
  state: ConcreteItem,
  initial: Initial,
): boolean {
  try {
    if (
      !supportsConcreteStateShape(state) ||
      !validSanctification(state, initial.modifiers) ||
      (isWorkbenchJewel(state.baseItemId) && !reviewedBasicJewel(state)) ||
      !verifiedCatalystQuality(state, initial.modifiers) ||
      (state.snapshotId !== initial.metadata.snapshotId &&
        !initial.compatibleSnapshotIds?.includes(state.snapshotId)) ||
      state.baseItemId !== initial.state.baseItemId ||
      !Number.isInteger(state.itemLevel) ||
      state.itemLevel < 1 ||
      state.itemLevel > 100 ||
      !['NORMAL', 'MAGIC', 'RARE'].includes(state.rarity) ||
      !Array.isArray(state.conditions) ||
      (state.conditions.length !== 0 &&
        !(
          state.conditions.length === 1 &&
          (state.conditions[0] === 'SANCTIFIED' ||
            (state.conditions[0] === 'CORRUPTED' && state.desecrated?.length))
        )) ||
      !Array.isArray(state.implicits) ||
      state.implicits.length !== initial.state.implicits.length ||
      state.implicits.some((m) => m.fractured || m.crafted) ||
      state.implicits[0]?.modifierId !==
        initial.state.implicits[0]?.modifierId ||
      !Array.isArray(state.explicits) ||
      state.explicits.length > 7 ||
      state.explicits.filter((m) => m.fractured).length > 1 ||
      (state.explicits.some((m) => m.fractured) && state.rarity !== 'RARE')
    )
      return false
    const families = new Set<string>()
    let p = 0,
      s = 0
    for (const [index, instance] of [
      ...state.implicits,
      ...state.explicits,
    ].entries()) {
      const definition = initial.modifiers[instance.modifierId]
      if (
        !definition?.stats ||
        (index >= state.implicits.length &&
          instance.fractured !== undefined &&
          typeof instance.fractured !== 'boolean') ||
        (instance.crafted !== undefined &&
          typeof instance.crafted !== 'boolean') ||
        !instance.values ||
        Object.keys(instance.values).length !== definition.stats.length ||
        !definition.stats.every(
          (stat) =>
            Number.isSafeInteger(instance.values[stat.id]) &&
            (observedSanctified(state) ||
              (instance.values[stat.id]! >= stat.min &&
                instance.values[stat.id]! <= stat.max)),
        )
      )
        return false
      if (index >= state.implicits.length) {
        if (
          definition.affixType === 'NONE' ||
          definition.familyIds.some((id) => families.has(id))
        )
          return false
        definition.familyIds.forEach((id) => families.add(id))
        if (definition.affixType === 'PREFIX') p++
        else s++
      }
    }
    const marked = new Set<string>()
    for (const slot of state.desecrated ?? []) {
      if (state.rarity !== 'RARE') return false
      if (slot.modifierId === null) {
        if (slot.side === 'PREFIX') p++
        else s++
      } else {
        const instance = state.explicits.find(
          (m) => m.modifierId === slot.modifierId,
        )
        if (
          !instance ||
          instance.fractured ||
          marked.has(slot.modifierId) ||
          initial.modifiers[slot.modifierId]?.affixType !== slot.side ||
          (initial.modifiers[slot.modifierId]?.requiredItemLevel ?? 1) <
            (slot.minimumModifierLevel ?? 0)
        )
          return false
        const definition = initial.modifiers[slot.modifierId]!
        if (
          (definition.tags?.includes('otherworldly') &&
            slot.revealPool !== 'ALTERED') ||
          (slot.revealPool &&
            slot.revealPool !== 'ALTERED' &&
            !definition.tags?.includes(`${slot.revealPool.toLowerCase()}_mod`))
        )
          return false
        marked.add(slot.modifierId)
      }
    }
    if (
      state.explicits.some(
        (m) =>
          initial.modifiers[m.modifierId]?.tags?.includes('reveal_only') &&
          !marked.has(m.modifierId),
      )
    )
      return false
    const capacity = baseAffixCapacity(
      state.baseItemId,
      state.rarity,
      state.installedAugments,
    )
    return isWorkbenchJewel(state.baseItemId)
      ? reviewedBasicJewel(state)
      : p <= capacity.prefixes && s <= capacity.suffixes
  } catch {
    return false
  }
}

/** Sort a copy; existing session and frame order in storage remains intact. */
export function orderedFilms(films: Film[], favorites = false): Film[] {
  const time = (film: Film) =>
    Date.parse(
      (favorites ? film.favoriteAt : film.updatedAt) ?? film.createdAt,
    ) ||
    Date.parse(film.createdAt) ||
    0
  return films
    .map((film, index) => ({ film, index }))
    .sort((a, b) => time(b.film) - time(a.film) || b.index - a.index)
    .map(({ film }) => film)
}

/** Discard only the active session's actions; return to its exact initial item without creating an archive session. */
export function resetCurrentFilm(films: Films): Films {
  const active = currentFilm(films)
  if (!active || !active.frames.length) return films
  return {
    ...films,
    cursor: 0,
    films: films.films.map((f) =>
      f.id === active.id
        ? replaceFilmFrames(f, [structuredClone(f.frames[0]!)])
        : f,
    ),
  }
}
