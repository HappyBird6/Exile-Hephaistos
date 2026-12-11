import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { setLocale } from '../../../shared/i18n/i18n'
import {
  fixtureFetch,
  initialFixture,
  jsonResponse,
} from '../../../shared/test/craftingFixtures'
import { CraftingPage } from '../CraftingPage'
import { useItemDraft } from '../draft'
import { concreteInitial } from '../workbenchApi'
import { emptyFilms, LocalFilmRepository, startFilm } from '../workbenchHistory'

afterEach(() => vi.unstubAllGlobals())

async function selectLife(dialog: HTMLElement) {
  const choices = within(dialog).getByRole('group', { name: 'Choose modifier' })
  fireEvent.click(
    await within(choices).findByRole('button', { name: '+# to maximum Life' }),
  )
  fireEvent.click(
    within(choices).getByRole('button', {
      name: 'T1 +(10—20) to maximum Life',
    }),
  )
}

it.each(['while choosing', 'just before applying', 'while applying'])(
  'expires the choice when the same active history is reloaded %s',
  async (timing) => {
    localStorage.clear()
    setLocale('en')
    useItemDraft.getState().setBase()
    const history = startFilm(
      emptyFilms(),
      { ...concreteInitial(initialFixture), rarity: 'RARE' },
      'active',
      initialFixture.rulesetIdentity,
    )
    new LocalFilmRepository(localStorage).save(history)
    const client = new QueryClient()
    client.setQueryData(
      ['crafting', 'initial', 'solar', 82, 'manual'],
      initialFixture,
    )
    const pending: {
      action: string
      signal: AbortSignal
      finish: () => void
    }[] = []
    const fetch = vi.fn((...args: Parameters<typeof fixtureFetch>) => {
      if (String(args[0]).endsWith('/custom-exalt/choices'))
        return Promise.resolve(
          jsonResponse([{ modifierId: 'p', probability: 1 }]),
        )
      if (String(args[0]).endsWith('/custom-exalt/apply'))
        return new Promise<Response>((resolve) => {
          const state = history.films[0]!.frames[0]!.state
          const { action } = JSON.parse(String(args[1]!.body))
          pending.push({
            action,
            signal: args[1]!.signal!,
            finish: () =>
              resolve(
                jsonResponse({
                  result: {
                    state: {
                      ...state,
                      explicits: [{ modifierId: 'p', values: { life: 15 } }],
                    },
                    action,
                    snapshotId: state.snapshotId,
                    applied: true,
                    ruleVersion: 'test',
                    ledgerVersion: 'test',
                    reason: '',
                    events: [],
                    assumptions: [],
                    consumedOmens: [],
                    remainingOmens: [],
                  },
                  choice: { modifierId: 'p', probability: 1 },
                  abyss: null,
                }),
              ),
          })
        })
      return fixtureFetch(...args)
    })
    vi.stubGlobal('fetch', fetch)
    const page = render(
      <QueryClientProvider client={client}>
        <CraftingPage />
      </QueryClientProvider>,
    )
    try {
      fireEvent.click(
        await screen.findByRole('button', { name: 'Custom Exalted Orb' }),
      )
      const item = screen.getByRole('button', {
        name: 'Use selected currency on the central item',
      })
      fireEvent.click(item)
      const dialog = await screen.findByRole('dialog', {
        name: 'Custom Exalted Orb',
      })
      expect(
        within(dialog).getByRole('button', { name: 'Exalted Orb' }),
      ).toHaveAttribute('aria-pressed', 'true')
      const select = within(dialog).getByRole('group', {
        name: 'Choose modifier',
      })
      await selectLife(dialog)
      expect(select).toContainElement(
        within(dialog).getByRole('button', { name: /T1/, pressed: true }),
      )
      const apply = within(dialog).getByRole('button', { name: 'Apply' })
      expect(apply).toBeEnabled()
      if (timing === 'while applying') {
        fireEvent.click(apply)
        await waitFor(() => expect(pending).toHaveLength(1))
        expect(item).toBeDisabled()
      }
      act(() => {
        client.setQueryData(
          ['workbench-history-bootstrap', null],
          structuredClone(history),
        )
        if (timing === 'just before applying') fireEvent.click(apply)
      })
      await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
      expect(
        screen.getByText(
          'Use the Exalted Orb again to choose a modifier for the current item.',
        ),
      ).toBeVisible()
      if (timing === 'while applying')
        expect(pending[0]!.signal.aborted).toBe(true)
      else expect(pending).toHaveLength(0)
      expect(item).toBeEnabled()
      fireEvent.click(item)
      expect(await screen.findByRole('dialog')).toBeVisible()
      expect(
        screen.queryByText(
          'Use the Exalted Orb again to choose a modifier for the current item.',
        ),
      ).toBeNull()
      if (timing === 'while applying') {
        const nextDialog = screen.getByRole('dialog')
        const grade = within(nextDialog).getByRole('group', {
          name: 'Currency grade',
        })
        expect(
          within(grade).getByRole('button', { name: 'Exalted Orb' }),
        ).toHaveAttribute('aria-pressed', 'true')
        await selectLife(nextDialog)
        const greater = within(grade).getByRole('button', {
          name: 'Greater Exalted Orb',
        })
        fireEvent.click(greater)
        expect(greater).toHaveAttribute('aria-pressed', 'true')
        expect(
          within(nextDialog).getByRole('button', { name: 'Apply' }),
        ).toBeDisabled()
        await selectLife(nextDialog)
        const perfect = within(grade).getByRole('button', {
          name: 'Perfect Exalted Orb',
        })
        fireEvent.click(perfect)
        expect(perfect).toHaveAttribute('aria-pressed', 'true')
        expect(
          within(nextDialog).getByRole('button', { name: 'Apply' }),
        ).toBeDisabled()
        await selectLife(nextDialog)
        fireEvent.click(
          within(nextDialog).getByRole('button', { name: 'Apply' }),
        )
        await waitFor(() => expect(pending).toHaveLength(2))
        expect(pending[1]!.action).toBe('PERFECT_EXALTED')
        expect(
          fetch.mock.calls.some(
            ([url, init]) =>
              String(url).endsWith('/custom-exalt/choices') &&
              JSON.parse(String(init?.body)).action === 'PERFECT_EXALTED',
          ),
        ).toBe(true)
        await act(async () => pending[0]!.finish())
        expect(item).toBeDisabled()
        expect(pending[1]!.signal.aborted).toBe(false)
        const repo = new LocalFilmRepository(localStorage)
        expect(repo.load().films[0]!.frames).toHaveLength(1)
        await act(async () => pending[1]!.finish())
        await waitFor(() =>
          expect(repo.load().films[0]!.frames).toHaveLength(2),
        )
        expect(item).toBeEnabled()
      }
    } finally {
      page.unmount()
      client.clear()
    }
  },
)
