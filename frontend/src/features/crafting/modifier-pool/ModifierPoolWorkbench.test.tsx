import { modifierPoolKey, type ModifierPoolSnapshot } from './poolQuery'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { concreteInitial } from '../workbenchApi'
import { CraftingPage } from '../CraftingPage'
import { useItemDraft } from '../draft'
import type { Initial } from '../craftingApi'
import {
  fixtureFetch,
  initialFixture,
  jsonResponse,
} from '../../../shared/test/craftingFixtures'
import { currencyButton } from '../../../shared/test/workbenchQueries'
import type { PoolReference } from './poolReference'

function catalog(level: number, jewel = false): Initial {
  return {
    ...initialFixture,
    metadata: {
      ...initialFixture.metadata,
      weightPolicy: jewel
        ? 'USER_APPROVED_UNIFORM_CANDIDATES_NOT_GAME_WEIGHTS'
        : 'POE2DB_AS_PUBLISHED',
    },
    state: {
      ...initialFixture.state,
      itemLevel: level,
      baseItemId: jewel
        ? 'Metadata/Items/Jewels/JewelInt'
        : 'Metadata/Items/Amulets/FourAmulet9',
    },
    modifiers: {
      ...initialFixture.modifiers,
      p: {
        ...initialFixture.modifiers.p!,
        layer: 'EXPLICIT',
        requiredItemLevel: 80,
        weight: 100,
      },
      s: {
        ...initialFixture.modifiers.s!,
        layer: 'EXPLICIT',
        requiredItemLevel: 1,
        weight: 50,
      },
    },
  }
}

function pool(data: Initial): PoolReference {
  return {
    entries: ['p', 's'].map((modifierId) => ({
      modifierId,
      kind: 'ordinary',
      eligible: modifierId !== 'p' || data.state.itemLevel === 82,
      reasons:
        modifierId === 'p' && data.state.itemLevel === 1 ? ['ITEM_LEVEL'] : [],
      actions: [],
    })),
  }
}

function seedPool(client: QueryClient, data: Initial) {
  const state = concreteInitial(data)
  client.setQueryData(modifierPoolKey(data, state, 'dynamic'), {
    catalog: data,
    state,
    mode: 'dynamic',
    reference: pool(data),
  } satisfies ModifierPoolSnapshot)
}

it('places the reference panel in the right work area, follows base/level and hides mismatched imported data', () => {
  useItemDraft.getState().setBase()
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  client.setQueryData(
    ['crafting', 'initial', 'solar', 82, 'manual'],
    catalog(82),
  )
  client.setQueryData(['crafting', 'initial', 'solar', 1, 'manual'], catalog(1))
  client.setQueryData(
    ['crafting', 'initial', 'sapphire', 82, 'manual'],
    catalog(82, true),
  )
  for (const data of [catalog(82), catalog(1), catalog(82, true)])
    seedPool(client, data)
  const mounted = render(
    <QueryClientProvider client={client}>
      <CraftingPage />
    </QueryClientProvider>,
  )
  let panel = screen.getByRole('region', {
    name: 'Modifier weights & probabilities',
  })
  expect(panel.parentElement).toHaveClass('bench-lower')
  expect(panel.parentElement?.previousElementSibling).toHaveClass(
    'stash-viewport',
  )
  expect(within(panel).getByText('Item level 82')).toBeVisible()
  expect(
    within(panel)
      .getByRole('region', { name: 'Prefixes' })
      .querySelectorAll('details'),
  ).toHaveLength(1)
  act(() => useItemDraft.getState().setBase(1))
  panel = screen.getByRole('region', {
    name: 'Modifier weights & probabilities',
  })
  expect(within(panel).getByText('Item level 1')).toBeVisible()
  expect(
    within(panel)
      .getByRole('region', { name: 'Prefixes' })
      .querySelectorAll('details'),
  ).toHaveLength(1)
  expect(
    panel.querySelector('.modifier-pool__group--excluded summary'),
  ).toBeVisible()
  act(() => useItemDraft.getState().setBase(82, 'sapphire'))
  panel = screen.getByRole('region', {
    name: 'Modifier weights & probabilities',
  })
  expect(panel.querySelector('.modifier-pool__note')).toBeNull()
  expect(panel.querySelector('.modifier-pool__bar')).toBeNull()
  fireEvent.click(screen.getByRole('tab', { name: 'History' }))
  expect(panel).not.toBeVisible()
  fireEvent.click(screen.getByRole('tab', { name: 'Crafting Workbench' }))
  act(() =>
    useItemDraft.getState().acceptText('Unrecognized original item text'),
  )
  panel = screen.getByRole('region', {
    name: 'Modifier weights & probabilities',
  })
  expect(
    within(panel).getByText('Modifier data is unavailable for this item.'),
  ).toBeVisible()
  expect(panel.querySelector('details')).toBeNull()
  mounted.unmount()
  client.clear()
})

it('updates the crafted item immediately and keeps the workbench pool visible until its response is ready', async () => {
  useItemDraft.getState().setBase()
  const data = catalog(82)
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  client.setQueryData(['crafting', 'initial', 'solar', 82, 'manual'], data)
  seedPool(client, data)
  let reply!: (response: Response) => void
  const requestPool = vi.fn(
    () =>
      new Promise<Response>((resolve) => {
        reply = resolve
      }),
  )
  vi.stubGlobal('fetch', (input: RequestInfo | URL, init?: RequestInit) =>
    String(input).endsWith('/modifier-pools')
      ? requestPool()
      : fixtureFetch(input, init),
  )
  const mounted = render(
    <QueryClientProvider client={client}>
      <CraftingPage />
    </QueryClientProvider>,
  )
  const panel = screen.getByRole('region', {
    name: 'Modifier weights & probabilities',
  })
  const prefix = within(panel).getByRole('region', { name: 'Prefixes' })
  const life = prefix.querySelector('details')!
  fireEvent.click(life.querySelector('summary')!)
  expect(life).not.toHaveClass('modifier-pool__group--excluded')

  fireEvent.click(currencyButton('Orb of Transmutation'))
  fireEvent.click(
    screen.getByRole('button', {
      name: 'Use selected currency on the central item',
    }),
  )
  await waitFor(() => expect(requestPool).toHaveBeenCalledTimes(1))
  expect(document.querySelector('.bench-item-card article')).toHaveClass(
    'item-card--magic',
  )
  expect(within(panel).getByRole('region', { name: 'Prefixes' })).toBe(prefix)
  expect(life).not.toHaveClass('modifier-pool__group--excluded')
  expect(within(panel).getByText('Updating modifiers…')).toBeVisible()

  const after: PoolReference = {
    entries: pool(data).entries.map((entry) =>
      entry.modifierId === 'p'
        ? { ...entry, eligible: false, reasons: ['AFFIX_FULL'] }
        : entry,
    ),
  }
  await act(async () => reply(jsonResponse(after)))
  await waitFor(() =>
    expect(life).toHaveClass('modifier-pool__group--excluded'),
  )
  expect(life).toHaveAttribute('open')
  expect(within(panel).queryByText('Updating modifiers…')).toBeNull()
  mounted.unmount()
  client.clear()
})
