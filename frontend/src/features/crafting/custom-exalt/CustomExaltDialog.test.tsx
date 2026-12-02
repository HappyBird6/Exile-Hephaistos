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
import { currencyButton } from '../../../shared/test/workbenchQueries'
import { CraftingPage } from '../CraftingPage'
import { useItemDraft } from '../draft'
import { concreteInitial } from '../workbenchApi'
import { emptyFilms, LocalFilmRepository, startFilm } from '../workbenchHistory'

afterEach(() => vi.unstubAllGlobals())

it.each(['while choosing', 'just before applying'])(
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
    const fetch = vi.fn((...args: Parameters<typeof fixtureFetch>) =>
      String(args[0]).endsWith('/custom-exalt/choices')
        ? Promise.resolve(jsonResponse([{ modifierId: 'p', probability: 1 }]))
        : fixtureFetch(...args),
    )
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
      fireEvent.contextMenu(currencyButton('Exalted Orb'))
      const item = screen.getByRole('button', {
        name: 'Use selected currency on the central item',
      })
      fireEvent.click(item)
      const dialog = await screen.findByRole('dialog', {
        name: 'Custom Exalted Orb',
      })
      const select = within(dialog).getByRole('combobox')
      await waitFor(() => expect(select).toBeEnabled())
      fireEvent.change(select, { target: { value: 'p' } })
      const apply = within(dialog).getByRole('button', { name: 'Apply' })
      expect(apply).toBeEnabled()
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
      expect(
        fetch.mock.calls.some(([url]) =>
          String(url).endsWith('/custom-exalt/apply'),
        ),
      ).toBe(false)
      fireEvent.click(item)
      expect(await screen.findByRole('dialog')).toBeVisible()
      expect(
        screen.queryByText(
          'Use the Exalted Orb again to choose a modifier for the current item.',
        ),
      ).toBeNull()
    } finally {
      page.unmount()
      client.clear()
    }
  },
)
