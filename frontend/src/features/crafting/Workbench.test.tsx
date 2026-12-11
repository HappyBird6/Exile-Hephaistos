import {
  openWorkbenchPanel,
  currencyButton,
  selectSavedSession,
} from '../../shared/test/workbenchQueries'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CraftingPage } from './CraftingPage'
import { useItemDraft } from './draft'
import {
  fixtureFetch,
  initialFixture,
  jsonResponse,
} from '../../shared/test/craftingFixtures'
import { applyCurrency, concreteInitial, rolledText } from './workbenchApi'
import { historyStorageKey } from './workbenchHistory'
import {
  emptyFilms,
  startFilm,
  recordCraft,
  currentFrame,
} from './workbenchHistory'
import type { Films } from './workbenchHistory'

let client: QueryClient
beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  useItemDraft.getState().setBase()
})
afterEach(() => client.clear())
function show() {
  return render(
    <QueryClientProvider client={client}>
      <CraftingPage />
    </QueryClientProvider>,
  )
}
async function selectAndApply() {
  await waitFor(() =>
    expect(
      client.getQueryData(['crafting', 'initial', 'solar', 82, 'manual']),
    ).toBeDefined(),
  )
  await act(async () => {
    fireEvent.click(currencyButton('Orb of Transmutation'))
  })
  await act(async () => {
    fireEvent.click(
      screen.getByRole('button', {
        name: 'Use selected currency on the central item',
      }),
    )
  })
}
describe('Workbench actual application', () => {
  it('shows source model weights separately from verified game odds', async () => {
    vi.stubGlobal('fetch', fixtureFetch)
    show()
    await selectAndApply()
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    const saved = JSON.parse(localStorage.getItem(historyStorageKey)!)
    expect(
      saved.films[0].frames.at(-1).evidence.assumptions.length,
    ).toBeGreaterThan(0)
    expect(
      screen.queryByText('Last craft and roll assumptions'),
    ).not.toBeInTheDocument()
  })
  it(
    'does not replace the draft or saved films when a base response arrives after unmount',
    { timeout: 15000 },
    async () => {
      let release: ((value: Response) => void) | undefined
      vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) =>
        String(input).includes('workbench/initial')
          ? new Promise<Response>((resolve) => {
              release = resolve
            })
          : fixtureFetch(input, init),
      )
      const mounted = show()
      await waitFor(() =>
        expect(screen.getByRole('article')).toHaveClass('item-card--normal'),
      )
      await openWorkbenchPanel(
        screen.getByRole('button', { name: 'Select base' }),
      )
      await screen.findByRole('dialog', { name: 'Select base' })
      await act(async () => {
        fireEvent.change(
          screen.getByRole('combobox', { name: 'Equipment type' }),
          { target: { value: 'Gloves' } },
        )
      })
      await act(async () => {
        fireEvent.click(
          screen.getAllByRole('button', { name: /Massive Mitts/ })[0]!,
        )
      })
      fireEvent.change(screen.getByRole('spinbutton', { name: 'Item level' }), {
        target: { value: '83' },
      })
      await act(async () => {
        fireEvent.click(
          within(
            await screen.findByRole('dialog', { name: 'Select base' }),
          ).getByRole('button', { name: 'Select base' }),
        )
      })
      await waitFor(() => expect(release).toBeDefined())
      const revision = useItemDraft.getState().baseRevision
      const bytes = localStorage.getItem(historyStorageKey)
      mounted.unmount()
      const response = structuredClone(initialFixture)
      response.state.baseItemId =
        'Metadata/Items/Armours/Gloves/FourGlovesStr6Endgame'
      response.state.itemLevel = 83
      response.state.implicits = []
      await act(async () => {
        release!(jsonResponse(response))
      })
      expect(useItemDraft.getState().baseRevision).toBe(revision)
      expect(useItemDraft.getState().base).toBe('solar')
      expect(localStorage.getItem(historyStorageKey)).toBe(bytes)
    },
  )

  it('preserves a valid saved item and bytes when optional evidence is invalid', async () => {
    const root = concreteInitial(initialFixture)
    const result = await (
      await fixtureFetch('/api/v1/crafting/workbench/apply', {
        body: JSON.stringify({ state: root, action: 'TRANSMUTATION' }),
      })
    ).json()
    const films = recordCraft(
      startFilm(emptyFilms(), root, 'saved', 'fixture-ruleset'),
      root,
      result,
      'unused',
    )
    currentFrame(films)!.evidence!.assumptions[0]!.sourceUrl =
      'javascript:alert(1)'
    const bytes = JSON.stringify(films)
    localStorage.setItem(historyStorageKey, bytes)
    vi.stubGlobal('fetch', fixtureFetch)
    show()
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    expect(document.querySelector('a[href^="javascript:"]')).toBeNull()
    expect(
      screen.queryByText('Last craft and roll assumptions'),
    ).not.toBeInTheDocument()
    expect(localStorage.getItem(historyStorageKey)).toBe(bytes)
  })
  it('labels user conjectures separately from verified probability and restores saved films', async () => {
    vi.stubGlobal(
      'fetch',
      async (url: RequestInfo | URL, init?: RequestInit) => {
        const response = await fixtureFetch(url, init)
        if (String(url).includes('/crafting/initial')) {
          const initial = await response.json()
          initial.modifiers.p.stats.push({ id: 'mana', min: 1, max: 3 })
          return jsonResponse(initial)
        }
        if (!String(url).endsWith('/workbench/apply')) return response
        const result = await response.json()
        result.state.explicits[0].values.mana = 2
        result.events[0].values.mana = 2
        result.assumptions.push({
          id: 'user-coupled-ratio-half-up-v1',
          candidateUnit: 'assumed ratio ticks, not rounded outcomes',
          n: 10001,
          candidates: ['p'],
          min: 0,
          max: 10000,
          sourceUrl: 'https://poe2db.tw/us/Gloves_str',
          reason: 'Unverified user conjecture; HALF_UP; ISSUES.md WB-001.',
          ratioTick: 7000,
        })
        return jsonResponse(result)
      },
    )
    const mounted = show()
    await selectAndApply()
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    expect(
      screen.queryByText('Last craft and roll assumptions'),
    ).not.toBeInTheDocument()
    expect(localStorage.getItem(historyStorageKey)).toContain('WB-001')
    expect(localStorage.getItem(historyStorageKey)).toContain(
      'not rounded outcomes',
    )
    const stored = window.localStorage.getItem(historyStorageKey)
    expect(stored).not.toBeNull()
    mounted.unmount()
    show()
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    expect(window.localStorage.getItem(historyStorageKey)).toBe(stored)
    expect(localStorage.getItem(historyStorageKey)).toContain(
      '"ratioTick":7000',
    )
  })
  it('preserves the original future when crafting from a prior step and restores films after remount', async () => {
    vi.stubGlobal('fetch', fixtureFetch)
    const mounted = show()
    await selectAndApply()
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    const original = JSON.parse(
      window.localStorage.getItem(historyStorageKey)!,
    ) as Films
    expect(original.films).toHaveLength(1)
    await act(async () => {
      fireEvent.click(
        screen.getByRole('button', { name: 'Previous crafting step' }),
      )
    })
    expect(screen.getByRole('article')).toHaveClass('item-card--normal')
    expect(
      (JSON.parse(window.localStorage.getItem(historyStorageKey)!) as Films)
        .films,
    ).toHaveLength(1)
    await selectAndApply()
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    const fork = JSON.parse(
      window.localStorage.getItem(historyStorageKey)!,
    ) as Films
    expect(fork.films).toHaveLength(2)
    expect(fork.films[0]).toEqual(original.films[0])
    mounted.unmount()
    client.clear()
    act(() => useItemDraft.getState().setBase())
    show()
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    await selectSavedSession(1)
    await waitFor(() =>
      expect(
        (JSON.parse(window.localStorage.getItem(historyStorageKey)!) as Films)
          .active,
      ).toBe(fork.films[0]!.id),
    )
    await act(async () => {
      fireEvent.click(
        screen.getByRole('button', { name: 'Previous crafting step' }),
      )
    })
    expect(screen.getByRole('article')).toHaveClass('item-card--normal')
    await act(async () => {
      fireEvent.click(
        screen.getByRole('button', { name: 'Next crafting step' }),
      )
    })
    expect(screen.getByRole('article')).toHaveClass('item-card--magic')
  })

  it('keeps a completed craft visible and prevents further writes after storage failure', async () => {
    vi.stubGlobal('fetch', fixtureFetch)
    const storage = vi
      .spyOn(Storage.prototype, 'setItem')
      .mockImplementation(() => {
        throw new DOMException('Quota exceeded', 'QuotaExceededError')
      })
    try {
      show()
      await selectAndApply()
      await waitFor(() =>
        expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
      )
      expect(screen.getByRole('alert')).toHaveTextContent(
        'History could not be saved',
      )
      await act(async () => {
        fireEvent.click(
          screen.getByRole('button', { name: 'Previous crafting step' }),
        )
      })
      expect(screen.getByRole('article')).toHaveClass('item-card--magic')
      expect(
        screen.getByRole('button', { name: 'Previous crafting step' }),
      ).toBeDisabled()
      expect(
        screen.getByRole('button', {
          name: 'Use selected currency on the central item',
        }),
      ).toBeDisabled()
    } finally {
      storage.mockRestore()
    }
  })
  it('keeps the currency for a Shift craft and clears it on an empty stash click', async () => {
    vi.stubGlobal('fetch', fixtureFetch)
    show()
    await waitFor(() =>
      expect(
        client.getQueryData(['crafting', 'initial', 'solar', 82, 'manual']),
      ).toBeDefined(),
    )
    const currency = currencyButton('Orb of Transmutation')
    fireEvent.contextMenu(currency)
    await act(async () => {
      fireEvent.click(
        screen.getByRole('button', {
          name: 'Use selected currency on the central item',
        }),
        { shiftKey: true },
      )
    })
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    expect(currency).toHaveAttribute('aria-pressed', 'true')
    await act(async () => {
      fireEvent.click(document.querySelector('.stash-canvas')!)
    })
    expect(currency).toHaveAttribute('aria-pressed', 'false')
    act(() => useItemDraft.getState().setBase())
    await act(async () => {
      fireEvent.click(currency)
    })
    await act(async () => {
      fireEvent.click(
        screen.getByRole('button', {
          name: 'Use selected currency on the central item',
        }),
      )
    })
    await waitFor(() =>
      expect(currency).toHaveAttribute('aria-pressed', 'false'),
    )
  })

  it('toggles modifier ranges from the Alt button and ignores physical Alt and blur', async () => {
    vi.stubGlobal('fetch', fixtureFetch)
    show()
    await selectAndApply()
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    const card = screen.getByRole('article')
    const alt = screen.getByRole('button', {
      name: 'Alt · Show modifier ranges',
    })
    expect(card).toHaveTextContent('+17 to maximum Life')
    expect(alt).toHaveAttribute('aria-pressed', 'false')
    fireEvent.keyDown(window, { key: 'Alt' })
    expect(card).toHaveTextContent('+17 to maximum Life')
    fireEvent.click(alt)
    expect(alt).toHaveAttribute('aria-pressed', 'true')
    expect(card).toHaveTextContent(initialFixture.modifiers.p!.text)
    fireEvent.keyUp(window, { key: 'Alt' })
    fireEvent.blur(window)
    expect(card).toHaveTextContent(initialFixture.modifiers.p!.text)
    fireEvent.click(alt)
    expect(alt).toHaveAttribute('aria-pressed', 'false')
    expect(card).toHaveTextContent('+17 to maximum Life')
  })
  it('applies a selected currency once from the current card and leaves the recorded step intact', async () => {
    const fetch = vi.fn(fixtureFetch)
    vi.stubGlobal('fetch', fetch)
    show()
    await waitFor(() =>
      expect(
        client.getQueryData(['crafting', 'initial', 'solar', 82, 'manual']),
      ).toBeDefined(),
    )
    const currency = currencyButton('Orb of Transmutation')
    fireEvent.click(currency)
    await act(async () => {
      fireEvent.click(within(screen.getByRole('article')).getByRole('heading'))
    })
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
    const applyCalls = () =>
      fetch.mock.calls.filter(([url]) =>
        String(url).endsWith('/workbench/apply'),
      )
    expect(applyCalls()).toHaveLength(1)
    expect(
      JSON.parse(localStorage.getItem(historyStorageKey)!).films[0].frames,
    ).toHaveLength(2)

    await act(async () => {
      fireEvent.keyDown(window, { key: 'q' })
    })
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--normal'),
    )
    fireEvent.click(currency)
    await act(async () => {
      fireEvent.click(screen.getByRole('article'))
    })
    expect(applyCalls()).toHaveLength(1)
  })

  it('preserves the current item and tab on a network failure, then retries the same selection', async () => {
    let fail = true
    vi.stubGlobal('fetch', (url: RequestInfo | URL, init?: RequestInit) =>
      String(url).endsWith('/workbench/apply') && fail
        ? Promise.resolve(jsonResponse({}, 500))
        : fixtureFetch(url, init),
    )
    show()
    await selectAndApply()
    await waitFor(() =>
      expect(
        document.querySelector('.craft-page > .sr-only[role="status"]'),
      ).toHaveTextContent('Could not apply currency. Please retry.'),
    )
    expect(screen.getByRole('article')).toHaveClass('item-card--normal')
    expect(
      screen.getByRole('tab', { name: 'Crafting Workbench' }),
    ).toHaveAttribute('aria-selected', 'true')
    fail = false
    await act(async () => {
      fireEvent.click(
        screen.getByRole('button', {
          name: 'Use selected currency on the central item',
        }),
      )
    })
    await waitFor(() =>
      expect(screen.getByRole('article')).toHaveClass('item-card--magic'),
    )
  })

  it('blocks duplicate applies and ignores a late result after replacing the base', async () => {
    let signal: AbortSignal | undefined
    let finish: (r: Response) => void = () => {
      throw Error('not started')
    }
    let calls = 0
    vi.stubGlobal('fetch', (url: RequestInfo | URL, init?: RequestInit) => {
      if (String(url).endsWith('/workbench/apply')) {
        calls++
        signal = init?.signal as AbortSignal
        return new Promise<Response>((resolve) => {
          finish = resolve
        })
      }
      return fixtureFetch(url, init)
    })
    show()
    await selectAndApply()
    const button = screen.getByRole('button', {
      name: 'Use selected currency on the central item',
    })
    expect(button).toBeDisabled()
    await act(async () => {
      fireEvent.click(button)
    })
    expect(calls).toBe(1)
    act(() => useItemDraft.getState().setBase(70))
    await waitFor(() => expect(signal?.aborted).toBe(true))
    const result = await fixtureFetch('/api/v1/crafting/workbench/apply', {
      body: JSON.stringify({
        state: concreteInitial(initialFixture),
        action: 'TRANSMUTATION',
      }),
    })
    await act(async () => finish(result))
    expect(screen.getByRole('article')).toHaveClass('item-card--normal')
    expect(screen.getByRole('article')).toHaveTextContent('70')
  })

  it('rejects an out-of-range numeric roll instead of updating the item', async () => {
    const result = await (
      await fixtureFetch('/api/v1/crafting/workbench/apply', {
        body: JSON.stringify({
          state: concreteInitial(initialFixture),
          action: 'TRANSMUTATION',
        }),
      })
    ).json()
    result.state.explicits[0].values.life = 9000
    vi.stubGlobal('fetch', () => Promise.resolve(jsonResponse(result)))
    await expect(
      applyCurrency(
        concreteInitial(initialFixture),
        'TRANSMUTATION',
        initialFixture.modifiers,
        new AbortController().signal,
        [],
        'fixture-ruleset',
      ),
    ).rejects.toThrow('verify')
  })

  it('renders source units honestly when the source range differs from the display range', () => {
    expect(
      rolledText(
        {
          ...initialFixture.modifiers.p!,
          name: 'Regeneration',
          text: 'Regenerate (1–2) Life per second',
          stats: [{ id: 'life_regeneration_per_minute', min: 60, max: 120 }],
        },
        { life_regeneration_per_minute: 90 },
      ),
    ).toContain('90 (source units)')
    expect(rolledText(initialFixture.modifiers.p!, { life: 17 })).toBe(
      '+17 to maximum Life',
    )
  })
})
