import { webcrypto } from 'node:crypto'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { CraftingPage } from '../../CraftingPage'
import type { AbyssState } from '../../AbyssPanel'
import { useItemDraft } from '../../draft'
import {
  currentFilm,
  currentFrame,
  emptyFilms,
  historyStorageKey,
  LocalFilmRepository,
  startFilm,
} from '../../workbenchHistory'
import {
  currencyButton,
  openWorkbenchPanel,
  outerMaterialTab,
} from '../../../../shared/test/workbenchQueries'
import { fixtureFetch } from '../../../../shared/test/craftingFixtures'
import { locales, setLocale } from '../../../../shared/i18n/i18n'
import { chaosRepeatCurrencyIds } from '../controls'
import type { ChaosRepeatCurrencyId } from '../controls'
import type { ChaosRepeatRequest } from '../api'
import {
  batchResponse,
  envelopeFor,
  repeatInitial,
  requestFor,
} from '../api/fixtures.test-support'
import { repeatItem } from '../api/stateValidation'
import { chaosRepeatResultMessage } from './messages'

let client: QueryClient
let requests: ChaosRepeatRequest[]
let paths: string[]
let manualReply: ((body: string) => Promise<Response>) | undefined
let customReplies: number
let customUnavailable: boolean
let reply: (
  request: ChaosRepeatRequest,
  body: string,
) => Response | Promise<Response>
beforeEach(() => {
  localStorage.clear()
  setLocale('en')
  useItemDraft.getState().setBase()
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  client.setQueryData(
    ['crafting', 'initial', 'solar', 82, 'manual'],
    repeatInitial,
  )
  requests = []
  paths = []
  manualReply = undefined
  customReplies = 0
  customUnavailable = false
  reply = (request, body) => batchResponse(positive(request, body))
  vi.stubGlobal('crypto', webcrypto)
  vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input)
    paths.push(url)
    if (url.endsWith('/abyss/select') && manualReply)
      return manualReply(init!.body as string)
    if (url.endsWith('/custom-chaos/choices'))
      return Promise.resolve(
        batchResponse({
          status: customUnavailable ? 'UNAVAILABLE' : 'READY',
          reason: '',
          repeatTargets: ['p', 's'],
          removals: customUnavailable
            ? []
            : [
                {
                  slotId: 'prefix-0',
                  modifierId: 'p',
                  side: 'PREFIX',
                  probability: 0.25,
                  additions: [{ modifierId: 's', probability: 0.08 }],
                },
              ],
        }),
      )
    if (url.endsWith('/custom-chaos/apply')) {
      customReplies++
      const request = JSON.parse(init!.body as string)
      const modifier = {
        modifierId: request.modifierId,
        values: { strength: 6 },
      }
      const removed = {
        kind: 'REMOVE',
        modifierId: 'p',
        values: {},
        selectionProbability: 0.25,
      }
      const added = { ...modifier, kind: 'ADD', selectionProbability: 0.08 }
      return Promise.resolve(
        batchResponse({
          removedSlotId: request.slotId,
          removedModifierId: 'p',
          modifierId: request.modifierId,
          probability: 0.02,
          abyss: null,
          result: {
            applied: true,
            action: request.action,
            state: { ...request.state, explicits: [modifier] },
            snapshotId: request.state.snapshotId,
            reason: '',
            ruleVersion: 'test',
            ledgerVersion: 'test',
            events: [removed, added],
            assumptions: [],
            consumedOmens: [],
            remainingOmens: request.activeOmens,
          },
        }),
      )
    }
    if (url.endsWith('/chaos-repeat')) {
      const body = init!.body as string
      const request = JSON.parse(body) as ChaosRepeatRequest
      requests.push(request)
      return Promise.resolve().then(() => reply(request, body))
    }
    if (url.endsWith('/abyss/validate'))
      return Promise.resolve(
        batchResponse(JSON.parse(init!.body as string).state),
      )
    if (url.endsWith('/abyss/eligible'))
      return Promise.resolve(batchResponse(['s']))
    return fixtureFetch(input, init)
  })
  seed()
})
afterEach(() => {
  client.clear()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})
function seed(kind: 'CONCRETE' | 'ABYSS' = 'CONCRETE') {
  const request = requestFor(kind)
  const history = startFilm(
    emptyFilms(),
    repeatItem(request.state),
    'original',
    repeatInitial.rulesetIdentity,
  )
  if (request.state.kind === 'ABYSS')
    history.films[0]!.frames[0]!.abyss = request.state.abyss
  new LocalFilmRepository(localStorage).save(history)
  useItemDraft.getState().setActiveOmens(request.activeOmens)
  return history
}
function positive(request: ChaosRepeatRequest, body: string, uses = 3) {
  const value = envelopeFor(request, body)
  if (request.targetModifierId)
    value.requestBinding.matcherVersion = 'chaos-repeat-modifier-family-v1'
  const consumed = request.activeOmens.includes('Omen_of_Sinistral_Erasure')
    ? ['Omen_of_Sinistral_Erasure']
    : []
  value.actualUses = uses
  value.consumedOmens = Object.fromEntries(consumed.map((id) => [id, 1]))
  value.remainingOmens = request.activeOmens.filter(
    (id) => !consumed.includes(id),
  )
  value.lastAppliedWitness!.remainingOmens = [...value.remainingOmens]
  value.lastAppliedWitness!.consumedOmens = uses === 1 ? consumed : []
  return value
}

it('keeps the regex text but sends only the selected family when its checkbox is off', async () => {
  show()
  configure()
  let dialog = controlRegion()
  const pattern = within(dialog).getByRole('textbox', { name: 'Pattern' })
  fireEvent.change(pattern, { target: { value: '(invalid and unchanged' } })
  fireEvent.click(
    within(dialog).getByRole('checkbox', { name: 'Use a regular expression' }),
  )
  expect(pattern).toBeDisabled()
  fireEvent.click(
    await within(dialog).findByRole('button', { name: '+# to maximum Life' }),
  )
  submitRepeat()
  await finished()
  expect(requests[0]).toMatchObject({ targetModifierId: 'p' })
  expect(requests[0]).not.toHaveProperty('pattern')
  fireEvent.click(repeatSlot())
  fireEvent.click(slot())
  dialog = controlRegion()
  expect(within(dialog).getByRole('textbox', { name: 'Pattern' })).toHaveValue(
    '(invalid and unchanged',
  )
})

it('blocks family repeat when the first use is unavailable even with a selectable target', async () => {
  customUnavailable = true
  show()
  configure()
  const dialog = controlRegion()
  fireEvent.click(
    within(dialog).getByRole('checkbox', { name: 'Use a regular expression' }),
  )
  fireEvent.click(
    await within(dialog).findByRole('button', { name: '+# to maximum Life' }),
  )
  const submit = within(dialog).getByRole('button', { name: 'Use' })
  expect(submit).toBeDisabled()
  expect(within(dialog).getByText('This craft is unavailable.')).toBeVisible()
  fireEvent.submit(submit.closest('form')!)
  expect(requests).toHaveLength(0)
})

it('opens the same C Chaos dialog from the card and stores one exact replacement at its natural odds', async () => {
  show()
  fireEvent.click(repeatSlot())
  const card = document.querySelector('.bench-item-card article')!
  fireEvent.click(card)
  const dialog = controlRegion()
  fireEvent.click(
    within(dialog).getByRole('button', { name: 'Choose replacement' }),
  )
  fireEvent.click(
    await within(dialog).findByRole('button', {
      name: '+(10—20) to maximum Life',
    }),
  )
  fireEvent.click(
    within(dialog).getByRole('button', { name: '+# to Strength' }),
  )
  fireEvent.click(
    within(dialog).getByRole('button', { name: 'T1 +(5—8) to Strength' }),
  )
  expect(within(dialog).getByText('2%')).toBeVisible()
  const submit = within(dialog).getByRole('button', { name: 'Apply' })
  act(() => {
    fireEvent.click(submit)
    fireEvent.click(submit)
  })
  await waitFor(() =>
    expect(currentFrame(stored())?.customChaos?.probability).toBe(0.02),
  )
  expect(customReplies).toBe(1)
  expect(requests).toHaveLength(0)
  expect(currentFilm(stored())!.frames).toHaveLength(2)
  expect(currentFrame(stored())?.state.explicits).toEqual([
    { modifierId: 's', values: { strength: 6 } },
  ])
  expect(currentFrame(stored())?.chaosRepeat).toBeUndefined()
})
function show() {
  return render(
    <QueryClientProvider client={client}>
      <CraftingPage />
    </QueryClientProvider>,
  )
}
const slot = () => document.querySelector<HTMLButtonElement>('.item-slot')!
const controlRegion = () =>
  document.querySelector<HTMLDialogElement>('dialog.custom-exalt-dialog[open]')!
const gradeButton = (id: ChaosRepeatCurrencyId) =>
  controlRegion().querySelectorAll('.craft-grade-picker button')[
    chaosRepeatCurrencyIds.indexOf(id)
  ]!
const stored = () => new LocalFilmRepository(localStorage).load()
const notation = () =>
  document.querySelector<HTMLElement>('.wb-session-notation')!
const repeatSlot = () =>
  document.querySelector<HTMLButtonElement>(
    '.workbench-special-slots button:nth-child(2)',
  )!
function configure(id: ChaosRepeatCurrencyId = 'Chaos_Orb') {
  fireEvent.click(repeatSlot())
  fireEvent.click(slot())
  fireEvent.click(gradeButton(id))
  fireEvent.change(
    controlRegion().querySelector('input:not([type="checkbox"])')!,
    {
      target: { value: '.' },
    },
  )
}
const submitRepeat = () =>
  fireEvent.click(controlRegion().querySelector('button[type="submit"]')!)
async function finished(uses = 3) {
  await waitFor(() =>
    expect(currentFrame(stored())?.chaosRepeat?.uses).toBe(uses),
  )
  await waitFor(() => expect(slot()).toBeEnabled())
}

it.each([
  ['Chaos_Orb', 'CHAOS', 'CONCRETE'],
  ['Greater_Chaos_Orb', 'GREATER_CHAOS', 'CONCRETE'],
  ['Perfect_Chaos_Orb', 'PERFECT_CHAOS', 'CONCRETE'],
  ['Chaos_Orb', 'CHAOS', 'ABYSS'],
  ['Greater_Chaos_Orb', 'GREATER_CHAOS', 'ABYSS'],
  ['Perfect_Chaos_Orb', 'PERFECT_CHAOS', 'ABYSS'],
] as const)(
  'applies one %s %s batch to %s and saves one final frame with confirmed omens',
  async (id, action, kind) => {
    const before = seed(kind)
    show()
    if (kind === 'ABYSS')
      await waitFor(() =>
        expect(
          screen.getByRole('button', { name: 'Desecrated Reveal' }),
        ).toBeEnabled(),
      )
    configure(id)
    submitRepeat()
    await finished()
    expect(requests).toHaveLength(1)
    expect(requests[0]).toMatchObject({
      action,
      state: { kind },
      maximumUses: 1000,
      pattern: '.',
      locale: 'en',
    })
    const frames = currentFilm(stored())!.frames
    expect(frames).toHaveLength(2)
    expect(frames[0]).toEqual(currentFrame(before))
    expect(frames[1]!.chaosRepeat).toEqual({ version: 1, action, uses: 3 })
    expect(frames[1]!.state.explicits[0]!.values.life).toBe(17)
    expect(useItemDraft.getState().activeOmens).toEqual([
      'Omen_of_Sinistral_Necromancy',
    ])
    expect(within(notation()).getAllByRole('listitem')).toHaveLength(1)
    expect(notation()).toHaveTextContent('3 uses')
    expect(document.querySelector('.workbench-feedback-panel')).toHaveAttribute(
      'role',
      'status',
    )
    if (kind === 'ABYSS') {
      expect(frames[1]!.abyss?.slots.find((s) => s.id === 'hidden')).toEqual(
        frames[0]!.abyss?.slots[1],
      )
      expect(frames[1]!.evidence).toBeUndefined()
      expect(frames[1]!.chaosRepeatWitness).not.toHaveProperty('events')
    }
  },
)

it.each(locales)(
  'uses the captured %s locale and still applies a first use when the starting text matches',
  async (locale) => {
    reply = (request, body) => batchResponse(positive(request, body, 1))
    act(() => setLocale(locale))
    show()
    configure()
    submitRepeat()
    await finished(1)
    expect(requests).toHaveLength(1)
    expect(requests[0]!.locale).toBe(locale)
    expect(
      document.querySelector('.workbench-feedback-panel'),
    ).toHaveTextContent(chaosRepeatResultMessage(locale, 'match', 1))
    expect(controlRegion()).toBeNull()
  },
)

it.each([
  ['Chaos_Orb', 'CHAOS', 'Omen_of_Sinistral_Necromancy'],
  ['Greater_Chaos_Orb', 'GREATER_CHAOS', 'Omen_of_Dextral_Necromancy'],
  ['Perfect_Chaos_Orb', 'PERFECT_CHAOS', 'Omen_of_Putrefaction'],
  ['Chaos_Orb', 'CHAOS', 'Omen_of_the_Liege'],
  ['Greater_Chaos_Orb', 'GREATER_CHAOS', 'Omen_of_the_Sovereign'],
  ['Perfect_Chaos_Orb', 'PERFECT_CHAOS', 'Omen_of_the_Blackblooded'],
] as const)(
  'sends only the engine omen for %s %s and preserves dormant %s on Abyss',
  async (id, action, dormant) => {
    seed('ABYSS')
    useItemDraft
      .getState()
      .setActiveOmens([dormant, 'Omen_of_Sinistral_Erasure'])
    reply = (request, body) =>
      request.activeOmens.length === 1 &&
      request.activeOmens[0] === 'Omen_of_Sinistral_Erasure'
        ? batchResponse(positive(request, body))
        : batchResponse({ code: 'INVALID_CHAOS_REPEAT_REQUEST' }, 422)
    show()
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Desecrated Reveal' }),
      ).toBeEnabled(),
    )
    configure(id)
    submitRepeat()
    await finished()
    expect(requests).toHaveLength(1)
    expect(requests[0]).toMatchObject({
      action,
      state: { kind: 'ABYSS' },
      activeOmens: ['Omen_of_Sinistral_Erasure'],
    })
    expect(useItemDraft.getState().activeOmens).toEqual([dormant])
    const frame = currentFrame(stored())!
    expect(currentFilm(stored())!.frames).toHaveLength(2)
    expect(frame.chaosRepeat).toEqual({ version: 1, action, uses: 3 })
    expect(frame.manual?.consumedOmens).toEqual(['Omen_of_Sinistral_Erasure'])
    expect(frame.chaosRepeatWitness).toMatchObject({
      kind: 'ABYSS',
      consumedOmens: [],
      remainingOmens: [],
    })
    expect(frame.chaosRepeatWitness).not.toHaveProperty('events')
    expect(frame.chaosRepeatWitness).not.toHaveProperty('assumptions')
    expect(frame.evidence).toBeUndefined()
    expect(frame.abyss?.slots[1]!.modifier).toBeNull()
  },
)

it.each(['LIMIT', 'INAPPLICABLE', 'ERROR'] as const)(
  'restores dormant bone omens after a verified positive Abyss %s result',
  async (termination) => {
    seed('ABYSS')
    useItemDraft
      .getState()
      .setActiveOmens(['Omen_of_Putrefaction', 'Omen_of_Sinistral_Erasure'])
    const uses = termination === 'LIMIT' ? 1000 : 2
    reply = (request, body) => {
      const value = positive(request, body, uses)
      value.termination = termination
      if (termination === 'INAPPLICABLE')
        value.lastRejection = {
          code: 'CURRENCY_INAPPLICABLE',
          reason: 'Synthetic boundary',
        }
      if (termination === 'ERROR')
        value.failure = { code: 'REPEAT_EXECUTION_FAILED', stage: 'APPLY' }
      return batchResponse(
        termination === 'ERROR'
          ? { status: 500, partialOutcome: value }
          : value,
        termination === 'ERROR' ? 500 : 200,
      )
    }
    show()
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Desecrated Reveal' }),
      ).toBeEnabled(),
    )
    configure('Perfect_Chaos_Orb')
    submitRepeat()
    await finished(uses)
    expect(requests[0]!.activeOmens).toEqual(['Omen_of_Sinistral_Erasure'])
    expect(useItemDraft.getState().activeOmens).toEqual([
      'Omen_of_Putrefaction',
    ])
    expect(currentFrame(stored())!.manual?.consumedOmens).toEqual([
      'Omen_of_Sinistral_Erasure',
    ])
    expect(currentFrame(stored())!.chaosRepeat?.uses).toBe(uses)
    expect(currentFilm(stored())!.frames).toHaveLength(2)
  },
)

it.each([
  'no-use',
  'zero-error',
  'uncertain',
  'invalid-response',
  'rejected',
] as const)(
  'preserves the full Abyss omen context and bytes on %s',
  async (kind) => {
    seed('ABYSS')
    const omens = ['Omen_of_Putrefaction', 'Omen_of_Sinistral_Erasure']
    useItemDraft.getState().setActiveOmens(omens)
    reply = (request, body) => {
      if (kind === 'uncertain')
        return Promise.reject(new Error('Synthetic network failure'))
      if (kind === 'rejected')
        return batchResponse({ code: 'INVALID_CHAOS_REPEAT_REQUEST' }, 422)
      const value = positive(request, body)
      if (kind === 'invalid-response') {
        value.requestBinding.requestSha256 = 'wrong'
        return batchResponse(value)
      }
      value.actualUses = 0
      value.finalState = structuredClone(request.state)
      value.consumedOmens = {}
      value.remainingOmens = [...request.activeOmens]
      value.lastAppliedWitness = null
      if (kind === 'zero-error') {
        value.termination = 'ERROR'
        value.failure = { code: 'REPEAT_EXECUTION_FAILED', stage: 'APPLY' }
        return batchResponse({ status: 500, partialOutcome: value }, 500)
      }
      value.termination = 'INAPPLICABLE'
      value.lastRejection = {
        code: 'CURRENCY_INAPPLICABLE',
        reason: 'Synthetic boundary',
      }
      return batchResponse(value)
    }
    const before = localStorage.getItem(historyStorageKey)
    show()
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Desecrated Reveal' }),
      ).toBeEnabled(),
    )
    configure('Greater_Chaos_Orb')
    submitRepeat()
    const resultKind =
      kind === 'no-use' || kind === 'zero-error'
        ? 'noUse'
        : kind === 'invalid-response'
          ? 'invalid'
          : kind
    await waitFor(() =>
      expect(
        document.querySelector('.workbench-feedback-panel'),
      ).toHaveTextContent(chaosRepeatResultMessage('en', resultKind)),
    )
    expect(requests).toHaveLength(1)
    expect(requests[0]!.activeOmens).toEqual(['Omen_of_Sinistral_Erasure'])
    expect(useItemDraft.getState().activeOmens).toEqual(omens)
    expect(localStorage.getItem(historyStorageKey)).toBe(before)
    expect(currentFilm(stored())!.frames).toHaveLength(1)
  },
)

it('rejects a late Abyss result when only the dormant part of the captured omen context changed', async () => {
  seed('ABYSS')
  let complete!: (response: Response) => void
  let captured!: { request: ChaosRepeatRequest; body: string }
  reply = (request, body) => {
    captured = { request, body }
    return new Promise<Response>((resolve) => {
      complete = resolve
    })
  }
  const before = localStorage.getItem(historyStorageKey)
  show()
  await waitFor(() =>
    expect(
      screen.getByRole('button', { name: 'Desecrated Reveal' }),
    ).toBeEnabled(),
  )
  configure()
  submitRepeat()
  await waitFor(() => expect(requests).toHaveLength(1))
  expect(requests[0]!.activeOmens).toEqual(['Omen_of_Sinistral_Erasure'])
  const newer = ['Omen_of_Sinistral_Erasure', 'Omen_of_Dextral_Necromancy']
  act(() => useItemDraft.getState().setActiveOmens(newer))
  await act(async () => {
    complete(batchResponse(positive(captured.request, captured.body)))
    await new Promise((resolve) => setTimeout(resolve, 0))
  })
  await waitFor(() => expect(slot()).toBeEnabled())
  expect(useItemDraft.getState().activeOmens).toEqual(newer)
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
})

it('retains unknown omen IDs for rejection instead of silently filtering them with dormant bones', async () => {
  seed('ABYSS')
  const omens = [
    'Omen_of_Putrefaction',
    'Omen_of_Sinistral_Erasure',
    'Unsupported_Omen',
  ]
  useItemDraft.getState().setActiveOmens(omens)
  const before = localStorage.getItem(historyStorageKey)
  show()
  await waitFor(() =>
    expect(
      screen.getByRole('button', { name: 'Desecrated Reveal' }),
    ).toBeEnabled(),
  )
  configure()
  submitRepeat()
  await waitFor(() =>
    expect(
      document.querySelector('.workbench-feedback-panel'),
    ).toHaveTextContent(chaosRepeatResultMessage('en', 'rejected')),
  )
  expect(requests).toHaveLength(0)
  expect(useItemDraft.getState().activeOmens).toEqual(omens)
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
})

it('reopens after the limit and repeats with the same grade and pattern', async () => {
  reply = (request, body) =>
    batchResponse({ ...positive(request, body, 1000), termination: 'LIMIT' })
  show()
  configure('Perfect_Chaos_Orb')
  submitRepeat()
  await finished(1000)
  expect(document.querySelector('.workbench-feedback-panel')).toHaveAttribute(
    'role',
    'status',
  )
  expect(document.querySelector('.workbench-feedback-panel')).toHaveTextContent(
    'Reached the limit after 1,000 Chaos uses.',
  )
  expect(controlRegion()).toBeNull()

  fireEvent.click(repeatSlot())
  fireEvent.click(slot())
  expect(gradeButton('Perfect_Chaos_Orb')).toHaveAttribute(
    'aria-pressed',
    'true',
  )
  expect(
    controlRegion().querySelector('input:not([type="checkbox"])'),
  ).toHaveValue('.')
  submitRepeat()
  await waitFor(() => expect(currentFilm(stored())!.frames).toHaveLength(3))
  expect(requests).toHaveLength(2)
  expect(requests[1]).toMatchObject({
    action: 'PERFECT_CHAOS',
    pattern: '.',
    maximumUses: 1000,
    state: { kind: 'CONCRETE', item: currentFilm(stored())!.frames[1]!.state },
  })
  expect(requests[1]!.requestId).not.toBe(requests[0]!.requestId)
})

it.each(['INAPPLICABLE', 'ERROR'] as const)(
  'applies only the confirmed partial final result for %s',
  async (termination) => {
    reply = (request, body) => {
      const value = positive(request, body, 2)
      value.termination = termination
      if (termination === 'INAPPLICABLE')
        value.lastRejection = {
          code: 'CURRENCY_INAPPLICABLE',
          reason: 'PRIVATE RAW REASON',
        }
      else value.failure = { code: 'REPEAT_EXECUTION_FAILED', stage: 'APPLY' }
      return batchResponse(
        termination === 'ERROR'
          ? { status: 500, partialOutcome: value }
          : value,
        termination === 'ERROR' ? 500 : 200,
      )
    }
    show()
    configure()
    submitRepeat()
    await finished(2)
    expect(currentFilm(stored())!.frames).toHaveLength(2)
    expect(document.querySelector('.workbench-feedback-panel')).toHaveAttribute(
      'role',
      'alert',
    )
    expect(
      document.querySelector('.workbench-feedback-panel'),
    ).toHaveTextContent('Stopped after 2 confirmed Chaos uses.')
    expect(document.body).not.toHaveTextContent('PRIVATE RAW REASON')
    expect(useItemDraft.getState().activeOmens).toEqual([
      'Omen_of_Sinistral_Necromancy',
    ])
    expect(requests).toHaveLength(1)
  },
)

it.each(['INAPPLICABLE', 'ERROR'] as const)(
  'preserves the item, omens and stored bytes when %s completes zero uses',
  async (termination) => {
    reply = (request, body) => {
      const value = positive(request, body)
      value.actualUses = 0
      value.finalState = structuredClone(request.state)
      value.consumedOmens = {}
      value.remainingOmens = [...request.activeOmens]
      value.lastAppliedWitness = null
      value.termination = termination
      if (termination === 'INAPPLICABLE')
        value.lastRejection = {
          code: 'CURRENCY_INAPPLICABLE',
          reason: 'PRIVATE ZERO REASON',
        }
      else value.failure = { code: 'REPEAT_EXECUTION_FAILED', stage: 'APPLY' }
      return batchResponse(
        termination === 'ERROR'
          ? { status: 500, partialOutcome: value }
          : value,
        termination === 'ERROR' ? 500 : 200,
      )
    }
    const before = localStorage.getItem(historyStorageKey)
    show()
    configure()
    submitRepeat()
    await waitFor(() =>
      expect(
        document.querySelector('.workbench-feedback-panel'),
      ).toHaveTextContent('No Chaos use completed.'),
    )
    expect(localStorage.getItem(historyStorageKey)).toBe(before)
    expect(useItemDraft.getState().activeOmens).toEqual(
      requestFor().activeOmens,
    )
    expect(document.body).not.toHaveTextContent('PRIVATE ZERO REASON')
    expect(requests).toHaveLength(1)
  },
)

it.each(['network', 'damaged', 'rejected'] as const)(
  'does not estimate a count, retry or fall back after a %s result',
  async (kind) => {
    reply = (request, body) => {
      if (kind === 'network')
        return Promise.reject(new Error('PRIVATE NETWORK'))
      if (kind === 'rejected')
        return batchResponse({ detail: 'PRIVATE SERVER REASON' }, 422)
      const value = positive(request, body)
      value.requestBinding.requestSha256 = 'wrong'
      return batchResponse(value)
    }
    const before = localStorage.getItem(historyStorageKey)
    show()
    configure()
    submitRepeat()
    const message = chaosRepeatResultMessage(
      'en',
      kind === 'network'
        ? 'uncertain'
        : kind === 'damaged'
          ? 'invalid'
          : 'rejected',
    )
    await waitFor(() =>
      expect(
        document.querySelector('.workbench-feedback-panel'),
      ).toHaveTextContent(message),
    )
    expect(localStorage.getItem(historyStorageKey)).toBe(before)
    expect(useItemDraft.getState().activeOmens).toEqual(
      requestFor().activeOmens,
    )
    expect(currentFilm(stored())!.frames).toHaveLength(1)
    expect(requests).toHaveLength(1)
    expect(document.body).not.toHaveTextContent('PRIVATE')
  },
)

it('shows server regex validation beside the input without recording a step', async () => {
  reply = () => batchResponse({ code: 'INVALID_REPEAT_PATTERN' }, 422)
  const before = localStorage.getItem(historyStorageKey)
  show()
  configure()
  const dialog = controlRegion()
  const input = within(dialog).getByRole('textbox', { name: 'Pattern' })
  fireEvent.change(input, { target: { value: '(' } })
  submitRepeat()
  expect(await within(dialog).findByRole('alert')).toHaveTextContent(
    'Enter a valid, supported regular expression.',
  )
  expect(input).toHaveAttribute('aria-invalid', 'true')
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
  expect(requests).toHaveLength(1)
  fireEvent.click(
    within(dialog).getByRole('button', { name: 'Greater Chaos Orb' }),
  )
  expect(input).toHaveAttribute('aria-invalid', 'false')
})

it('undoes the whole batch and preserves the original future when branching from its before state', async () => {
  show()
  configure()
  submitRepeat()
  await finished()
  const original = structuredClone(currentFilm(stored())!)
  fireEvent.click(
    screen.getByRole('button', { name: 'Previous crafting step' }),
  )
  expect(currentFrame(stored())?.state.explicits[0]!.values.life).toBe(10)
  expect(currentFilm(stored())!.frames).toHaveLength(2)
  await waitFor(() => expect(slot()).toBeEnabled())
  configure('Perfect_Chaos_Orb')
  submitRepeat()
  await waitFor(() => expect(stored().films).toHaveLength(2))
  expect(stored().films.find((film) => film.id === original.id)).toEqual(
    original,
  )
  expect(currentFilm(stored())!.frames).toHaveLength(2)
  expect(currentFrame(stored())!.chaosRepeat).toMatchObject({
    action: 'PERFECT_CHAOS',
    uses: 3,
  })
  expect(within(notation()).getAllByRole('listitem')).toHaveLength(1)
})

it('locks the dialog and crafting controls during a repeat, even for duplicate submits', async () => {
  let complete!: (response: Response) => void
  let captured!: { request: ChaosRepeatRequest; body: string }
  reply = (request, body) => {
    captured = { request, body }
    return new Promise<Response>((resolve) => {
      complete = resolve
    })
  }
  show()
  configure()
  const before = localStorage.getItem(historyStorageKey)
  const form = controlRegion().querySelector('form')!
  act(() => {
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
  })
  await waitFor(() => expect(requests).toHaveLength(1))
  expect(controlRegion()).toHaveAttribute('aria-busy', 'true')
  expect(
    controlRegion().querySelector('input:not([type="checkbox"])'),
  ).toBeDisabled()
  expect(gradeButton('Chaos_Orb')).toBeDisabled()
  expect(
    within(controlRegion()).getByRole('button', { name: 'Cancel' }),
  ).toBeDisabled()
  expect(screen.getByRole('tab', { name: 'History' })).toBeDisabled()
  expect(repeatSlot()).toBeDisabled()
  expect(slot()).toBeDisabled()
  expect(outerMaterialTab('Essence')).toBeDisabled()
  fireEvent(controlRegion(), new Event('cancel', { cancelable: true }))
  expect(controlRegion()).toBeVisible()
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
  complete(batchResponse(positive(captured.request, captured.body)))
  await finished()
  expect(controlRegion()).toBeNull()
})

it.each(['unmount', 'base', 'locale', 'catalog', 'omens', 'history'] as const)(
  'discards a late result after %s changes',
  async (change) => {
    let complete!: (response: Response) => void
    let captured!: { request: ChaosRepeatRequest; body: string }
    reply = (request, body) => {
      captured = { request, body }
      return new Promise<Response>((resolve) => {
        complete = resolve
      })
    }
    const mounted = show()
    configure()
    submitRepeat()
    await waitFor(() => expect(requests).toHaveLength(1))
    const before = localStorage.getItem(historyStorageKey)
    if (change === 'unmount') mounted.unmount()
    else
      act(() => {
        if (change === 'history') {
          const checkpoint = stored()
          client.setQueryData(['workbench-history-bootstrap', null], {
            ...checkpoint,
            films: [
              ...checkpoint.films,
              { ...checkpoint.films[0]!, id: 'other' },
            ],
          })
        }
        if (change === 'base') useItemDraft.getState().setBase()
        if (change === 'locale') setLocale('ja')
        if (change === 'omens') useItemDraft.getState().setActiveOmens([])
        if (change === 'catalog')
          client.setQueryData(['crafting', 'initial', 'solar', 82, 'manual'], {
            ...repeatInitial,
            modifiers: {
              ...repeatInitial.modifiers,
              p: {
                ...repeatInitial.modifiers.p!,
                stats: [{ id: 'life', min: 18, max: 20 }],
              },
            },
          })
      })
    const activeOmens = [...useItemDraft.getState().activeOmens]
    await act(async () => {
      complete(batchResponse(positive(captured.request, captured.body)))
      await new Promise((resolve) => setTimeout(resolve, 20))
    })
    expect(localStorage.getItem(historyStorageKey)).toBe(before)
    expect(useItemDraft.getState().activeOmens).toEqual(activeOmens)
    if (change !== 'unmount') expect(controlRegion()).toBeNull()
  },
)

it('blocks Abyss manual selection during a batch while retaining the complete before state', async () => {
  seed('ABYSS')
  let complete!: (response: Response) => void
  let captured!: { request: ChaosRepeatRequest; body: string }
  reply = (request, body) => {
    captured = { request, body }
    return new Promise<Response>((resolve) => {
      complete = resolve
    })
  }
  show()
  const reveal = await screen.findByRole('button', {
    name: 'Desecrated Reveal',
  })
  configure()
  const before = localStorage.getItem(historyStorageKey)
  submitRepeat()
  await waitFor(() => expect(requests).toHaveLength(1))
  expect(reveal).toBeDisabled()
  fireEvent.click(reveal)
  fireEvent.click(slot())
  expect(screen.queryByRole('dialog', { name: 'Desecrated Reveal' })).toBeNull()
  expect(paths.some((path) => path.endsWith('/abyss/select'))).toBe(false)
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
  complete(batchResponse(positive(captured.request, captured.body)))
  await finished()
  expect(currentFrame(stored())!.abyss?.slots[1]!.modifier).toBeNull()
})

it('locks the saved-session editor and rejects forced submit while a batch is pending', async () => {
  let complete!: (response: Response) => void
  let captured!: { request: ChaosRepeatRequest; body: string }
  reply = (request, body) => {
    captured = { request, body }
    return new Promise<Response>((resolve) => {
      complete = resolve
    })
  }
  show()
  await openWorkbenchPanel(screen.getByRole('tab', { name: 'History' }))
  const session = await screen.findByRole('button', {
    name: /^Select session:/,
  })
  fireEvent.click(session)
  fireEvent.click(await screen.findByRole('button', { name: /^Rename:/ }))
  const title = screen.getByRole('textbox', { name: 'Session title' })
  title.textContent = 'Uncommitted title'
  fireEvent.click(screen.getByRole('tab', { name: 'Crafting Workbench' }))
  configure()
  const before = localStorage.getItem(historyStorageKey)
  submitRepeat()
  await waitFor(() => expect(requests).toHaveLength(1))
  expect(title).toHaveAttribute('contenteditable', 'false')
  expect(title).toHaveAttribute('aria-disabled', 'true')
  expect(screen.getByRole('tab', { name: 'History' })).toBeDisabled()
  fireEvent.keyDown(title, { key: 'Enter' })
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
  complete(batchResponse(positive(captured.request, captured.body)))
  await finished()
  expect(currentFilm(stored())!.title).toBeUndefined()
})

it('blocks a same-event Chaos request while Abyss selection owns the mutation, then retains the revealed slot', async () => {
  seed('ABYSS')
  let complete!: (response: Response) => void
  let manual!: {
    state: AbyssState
    slotId: string
    candidate: AbyssState['slots'][number]['modifier']
  }
  manualReply = (body) => {
    manual = JSON.parse(body) as typeof manual
    return new Promise<Response>((resolve) => {
      complete = resolve
    })
  }
  show()
  const reveal = await screen.findByRole('button', {
    name: 'Desecrated Reveal',
  })
  await waitFor(() => expect(reveal).toBeEnabled())
  fireEvent.click(reveal)
  fireEvent.click(slot())
  const candidate = await screen.findByRole('group', {
    name: 'Choose modifier',
  })
  fireEvent.click(
    await within(candidate).findByRole('button', { name: '+# to Strength' }),
  )
  fireEvent.click(
    within(candidate).getByRole('button', { name: 'T1 +(5—8) to Strength' }),
  )
  const manualButton = screen.getByRole('button', {
    name: 'Apply chosen modifier',
  })
  const target = slot()
  act(() => {
    manualButton.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    target.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  })
  await waitFor(() =>
    expect(paths.filter((path) => path.endsWith('/abyss/select'))).toHaveLength(
      1,
    ),
  )
  expect(requests).toHaveLength(0)
  expect(slot()).toBeDisabled()
  complete(
    batchResponse({
      ...manual.state,
      offer: null,
      slots: manual.state.slots.map((slot) =>
        slot.id === manual.slotId
          ? { ...slot, modifier: manual.candidate }
          : slot,
      ),
    }),
  )
  await waitFor(() =>
    expect(currentFrame(stored())!.action).toBe('DESECRATION_REVEAL'),
  )
  await waitFor(() => expect(slot()).toBeEnabled())
  configure()
  submitRepeat()
  await finished()
  expect(requests).toHaveLength(1)
  expect(currentFilm(stored())!.frames).toHaveLength(3)
  expect(currentFrame(stored())!.abyss?.slots[1]!.modifier).toEqual(
    manual.candidate,
  )
})

it('does not publish the same successful requestId twice', async () => {
  vi.spyOn(globalThis.crypto, 'randomUUID').mockReturnValue(
    '123e4567-e89b-12d3-a456-426614174000',
  )
  show()
  configure()
  submitRepeat()
  await finished()
  const before = localStorage.getItem(historyStorageKey)
  configure()
  submitRepeat()
  await waitFor(() => expect(requests).toHaveLength(2))
  await waitFor(() => expect(slot()).toBeEnabled())
  expect(localStorage.getItem(historyStorageKey)).toBe(before)
  expect(currentFilm(stored())!.frames).toHaveLength(2)
})

it('keeps an unrelated film out of JSON serialization when selecting currencies', async () => {
  const history = stored()
  const serialize = vi.fn(() => null)
  const other = { ...history.films[0]!, id: 'other' }
  Object.defineProperty(other, 'toJSON', { value: serialize })
  client.setQueryData(['workbench-history-bootstrap', null], {
    ...history,
    films: [...history.films, other],
  })
  show()
  fireEvent.contextMenu(currencyButton('Chaos Orb'))
  fireEvent.click(screen.getByRole('tab', { name: 'History' }))
  fireEvent.click(screen.getByRole('tab', { name: 'Crafting Workbench' }))
  await act(() => vi.dynamicImportSettled())
  expect(serialize).not.toHaveBeenCalled()
})
