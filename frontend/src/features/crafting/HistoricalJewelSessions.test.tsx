import { readFileSync } from 'node:fs'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { releaseFixture } from '../../shared/test/workbenchReleaseFixtures'
import { checkSessionCompatibility } from './workbenchReferenceApi'
import { HistoryCard } from './session-history/HistoryCard'
import { localizedModifierText } from './localizedModifiers'
import { displayedModifierValues } from './sanctification/preciseModifierProjection'
import { rulesetHeader } from './rulesetIdentity'
import { reviewedBasicJewel } from './basicJewel'
import type { Definition } from './craftingApi'
import {
  appendDocument,
  decodeDocument,
  documentFor,
} from './session-history/transfer'
import type { AppliedItem, ConcreteItem } from './workbenchApi'
import {
  continueFilm,
  currentFilm,
  currentFrame,
  emptyFilms,
  filmRulesetStatus,
  LocalFilmRepository,
  viewFrame,
  type Film,
} from './workbenchHistory'

type Capture = {
  base?: string
  before: ConcreteItem
  action: string
  activeOmens: string[]
  result: AppliedItem
}

type Corpus = {
  initials?: Record<string, { modifiers: Record<string, Definition> }>
  definitions?: Record<string, Definition>
  captures: Capture[]
}

function archivedCorpus(name: string): Corpus {
  return JSON.parse(
    readFileSync(
      new URL(
        '../../../../docs/legacy/contracts/workbench-jewels-20261004/' +
          name +
          '-responses.json',
        import.meta.url,
      ),
      'utf8',
    ),
  )
}

function fixtureFilm({ before, result }: Capture, index: number): Film {
  const { rulesetIdentity, state, action } = result
  return {
    id: `capture-${index}`,
    createdAt: '2026-10-04T00:00:00Z',
    rulesetIdentity,
    frames: [
      { state: before, action: null, rulesetIdentity },
      ...(result.applied
        ? [{ state, action, evidence: result, rulesetIdentity }]
        : []),
    ],
  }
}

afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear()
})

describe.each([
  ['ancient-liquid', 763],
  ['basic-jewel-potent', 509],
  ['sapphire-generation', 92],
] as const)('%s historical captures', (name, count) => {
  const corpus = archivedCorpus(name)

  it('retains every original capture', () => {
    expect(corpus.captures).toHaveLength(count)
  })

  it.each(corpus.captures.map((capture, index) => ({ ...capture, index })))(
    'preserves capture $index ($action)',
    (capture) => {
      const { base, before, action, result, index } = capture
      const definitions = base
        ? corpus.initials![base]!.modifiers
        : corpus.definitions!

      expect(result.action).toBe(action)
      expect(result.state.snapshotId).toBe(result.snapshotId)
      expect(result.state.baseItemId).toBe(before.baseItemId)
      for (const state of [before, result.state]) {
        for (const modifier of state.explicits) {
          const stats = definitions[modifier.modifierId]?.stats
          if (!stats)
            throw Error(`Missing archived stats for ${modifier.modifierId}`)
          expect(Object.keys(modifier.values).sort()).toEqual(
            stats.map((stat) => stat.id).sort(),
          )
          for (const stat of stats) {
            expect(modifier.values[stat.id]).toBeGreaterThanOrEqual(stat.min)
            expect(modifier.values[stat.id]).toBeLessThanOrEqual(stat.max)
          }
        }
      }
      for (const omen of result.consumedOmens)
        expect(capture.activeOmens).toContain(omen)

      const film = fixtureFilm(capture, index)
      const document = decodeDocument(JSON.stringify(documentFor(film)))
      const { history } = appendDocument(emptyFilms(), document)
      const repository = new LocalFilmRepository(localStorage)
      repository.save({ ...history, active: document.film.id })
      const restored = repository.load()
      expect(currentFrame(viewFrame(restored, 0))?.state).toEqual(before)
      const exported = documentFor(currentFilm(restored)!)
      expect(exported.film).toEqual(film)

      if (result.applied) {
        expect(currentFrame(viewFrame(restored, 1))).toMatchObject({
          state: result.state,
          action,
          evidence: { events: result.events },
        })
      } else {
        expect(result.state).toEqual(before)
        expect(viewFrame(restored, 1)).toBe(restored)
      }
    },
  )
})

it('reads a withdrawn modifier without accepting it for current crafting', () => {
  const capture = archivedCorpus('sapphire-generation').captures[0]!
  const film = fixtureFilm(capture, 0)
  expect(capture.result.applied).toBe(true)
  expect(reviewedBasicJewel(capture.result.state)).toBe(false)

  const document = documentFor(film)
  const imported = decodeDocument(JSON.stringify(document))
  expect(imported.film.frames[1]?.state).toEqual(capture.result.state)
  expect(filmRulesetStatus(imported.film, '1.0')).toBe('mismatch')

  const modifier = document.film.frames[1]!.state.explicits[0]!
  const [stat] = Object.keys(modifier.values)
  const corrupt = JSON.stringify(document, (key, value: unknown) =>
    key === stat ? 'corrupt roll' : value,
  )
  expect(() => decodeDocument(corrupt)).toThrow('invalid')
})

it.each(Object.entries(releaseFixture.sapphireCompatibility))(
  'respects the current server continuation decision for historical Sapphire capture %s',
  async (index, response) => {
    const capture = archivedCorpus('sapphire-generation').captures[
      Number(index)
    ]!
    const film = fixtureFilm(capture, Number(index))
    const initial = releaseFixture.initials.sapphire!.body
    const original = appendDocument(emptyFilms(), documentFor(film)).history
    const request = vi.fn(() =>
      Promise.resolve(
        new Response(JSON.stringify(response.body), {
          status: response.status,
          headers: { [rulesetHeader]: response.rulesetHeader },
        }),
      ),
    )
    vi.stubGlobal('fetch', request)
    const result = await checkSessionCompatibility(
      initial,
      capture.result.state,
      undefined,
      undefined,
      new AbortController().signal,
    )
    expect(result).toEqual(response.body)
    expect(result.sameRules).toBe(false)
    if (result.compatible) {
      const continued = continueFilm(
        original,
        film,
        1,
        result.state!,
        result.abyss,
        'continued',
        initial.rulesetIdentity,
        result.compatibilityId!,
      )
      expect(continued.films[0]).toEqual(film)
      expect(currentFilm(continued)).toMatchObject({
        compatibilityId: result.compatibilityId,
        rulesetIdentity: initial.rulesetIdentity,
        continuationOf: {
          sessionId: film.id,
          frameIndex: 1,
          rulesetIdentity: film.rulesetIdentity,
        },
      })
      expect(currentFrame(continued)?.state).toEqual(result.state)
    } else {
      expect(result.reasons).toEqual(['UNKNOWN_MODIFIER'])
      expect(result.state).toBeNull()
    }
    expect(original.films).toEqual([film])
  },
)

it('displays the saved roll of a withdrawn Sapphire modifier in the history card', () => {
  const capture = archivedCorpus('sapphire-generation').captures[0]!
  const film = fixtureFilm(capture, 0)
  const initial = releaseFixture.initials.sapphire!.body
  const client = new QueryClient()
  client.setQueryData(
    ['crafting', 'initial', 'sapphire', 82, 'manual'],
    initial,
  )
  const modifier = capture.result.state.explicits[0]!
  expect(initial.modifiers[modifier.modifierId]).toBeUndefined()
  const [stat, value] = Object.entries(modifier.values)[0]!
  const view = render(
    <QueryClientProvider client={client}>
      <HistoryCard film={film} frame={film.frames[1]!} />
    </QueryClientProvider>,
  )
  expect(
    screen.getByText(`${modifier.modifierId}: ${stat} ${value}`),
  ).toBeVisible()
  view.unmount()
  client.clear()
})

it('displays the historical roll of a retained Sapphire modifier before current quality scaling', () => {
  const capture = archivedCorpus('sapphire-generation').captures[54]!
  const film = fixtureFilm(capture, 54)
  const initial = releaseFixture.initials.sapphire!.body
  const frame = film.frames[1]!
  const modifier = frame.state.explicits.find(
    (m) => m.modifierId === 'sapphire:crafted:JewelSpellDamage',
  )!
  const definition = initial.modifiers[modifier.modifierId]!
  const currentValues = displayedModifierValues(
    frame.state,
    definition,
    modifier,
    'explicits',
  )
  expect(currentValues).not.toEqual(modifier.values)
  const client = new QueryClient()
  client.setQueryData(
    ['crafting', 'initial', 'sapphire', 82, 'manual'],
    initial,
  )
  const view = render(
    <QueryClientProvider client={client}>
      <HistoryCard film={film} frame={frame} />
    </QueryClientProvider>,
  )
  expect(
    screen.getByText(localizedModifierText(definition, modifier.values, 'en')),
  ).toBeVisible()
  view.unmount()
  client.clear()
})
