import { openWorkbenchPanel } from '../../../shared/test/workbenchQueries'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { beforeEach, expect, it } from 'vitest'
import { CraftingPage } from '../CraftingPage'
import { useItemDraft } from '../draft'
import { initialFixture } from '../../../shared/test/craftingFixtures'

beforeEach(() => useItemDraft.getState().setBase())
it(
  'shows all before explicit selection and filters the selected and restored base',
  { timeout: 15000 },
  async () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    client.setQueryData(['crafting', 'initial', 'solar', 82, 'manual'], {
      ...initialFixture,
      state: {
        ...initialFixture.state,
        baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
      },
      baseMaterialActions: ['CATALYST_FLESH'],
    })
    const show = () =>
      render(
        <QueryClientProvider client={client}>
          <CraftingPage />
        </QueryClientProvider>,
      )
    let page = await show()
    fireEvent.click(screen.getByRole('tab', { name: 'Catalysts' }))
    const list = () => document.querySelector('.workbench-stash__resources')!
    expect(list().querySelectorAll('button')).toHaveLength(26)
    await openWorkbenchPanel(
      screen.getByRole('button', { name: 'Select base' }),
    )
    fireEvent.click(
      within(
        await screen.findByRole('dialog', { name: 'Select base' }),
      ).getByRole('button', { name: 'Select base' }),
    )
    await waitFor(() =>
      expect(list().querySelectorAll('button')).toHaveLength(1),
    )
    expect(screen.getByRole('button', { name: 'Flesh Catalyst' })).toBeVisible()
    fireEvent.click(screen.getByRole('button', { name: 'New craft' }))
    await waitFor(() =>
      expect(list().querySelectorAll('button')).toHaveLength(1),
    )
    page.unmount()
    page = await show()
    fireEvent.click(screen.getByRole('tab', { name: 'Catalysts' }))
    // New craft opens the picker; its draft is not a committed base after remount.
    expect(list().querySelectorAll('button')).toHaveLength(26)
    await openWorkbenchPanel(
      screen.getByRole('button', { name: 'Select base' }),
    )
    fireEvent.click(
      within(
        await screen.findByRole('dialog', { name: 'Select base' }),
      ).getByRole('button', { name: 'Select base' }),
    )
    await waitFor(() =>
      expect(list().querySelectorAll('button')).toHaveLength(1),
    )
    expect(screen.getByRole('button', { name: 'Flesh Catalyst' })).toBeVisible()
    page.unmount()
    client.clear()
  },
)
