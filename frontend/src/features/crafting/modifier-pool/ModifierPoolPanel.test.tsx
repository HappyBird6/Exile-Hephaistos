import { modifierPoolKey, type ModifierPoolSnapshot } from './poolQuery'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { concreteInitial } from '../workbenchApi'
import type { PoolReference } from '../workbenchReferenceApi'
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { setLocale, locales } from '../../../shared/i18n/i18n'
import {
  initialFixture,
  jsonResponse,
} from '../../../shared/test/craftingFixtures'
import type { Definition, Initial } from '../craftingApi'
import { ModifierPoolPanel } from './ModifierPoolPanel'
import { modifierPoolMessages } from './modifierPoolMessages'

const definition = (
  id: string,
  values: Partial<Definition> = {},
): Definition => ({
  id,
  name: id,
  text: '+(1—10) to maximum Life',
  tier: 2,
  affixType: 'PREFIX',
  layer: 'EXPLICIT',
  familyIds: ['life'],
  requiredItemLevel: 1,
  weight: 100,
  stats: [{ id: 'life', min: 1, max: 10 }],
  ...values,
})
const catalog: Initial = {
  ...initialFixture,
  metadata: {
    ...initialFixture.metadata,
    sourceUrl: 'https://poe2db.tw/us/Amulets#ModifiersCalc',
    weightPolicy: 'POE2DB_AS_PUBLISHED',
  },
  modifiers: {
    low: definition('low'),
    high: definition('high', {
      tier: 1,
      requiredItemLevel: 80,
      weight: 20,
      text: '+(11—20) to maximum Life',
      stats: [{ id: 'life', min: 11, max: 20 }],
    }),
    locked: definition('locked', { tier: 0, requiredItemLevel: 90, weight: 5 }),
    defence: definition('defence', {
      weight: 80,
      text: '+(1—20) to maximum Energy Shield',
      familyIds: ['energy'],
      stats: [{ id: 'energy', min: 1, max: 20 }],
    }),
    suffix: definition('suffix', {
      affixType: 'SUFFIX',
      weight: 40,
      text: '+(1—10) to Strength',
      familyIds: ['strength'],
      stats: [{ id: 'strength', min: 1, max: 10 }],
    }),
  },
}
function show(
  data: Initial | undefined = catalog,
  loading = false,
  level = 82,
  suffixKind: PoolReference['entries'][number]['kind'] = 'ordinary',
) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  if (data) {
    const reference: PoolReference = {
      entries: Object.values(data.modifiers)
        .filter((d) => d.affixType !== 'NONE')
        .map((d) => ({
          modifierId: d.id,
          kind: d.id === 'suffix' ? suffixKind : 'ordinary',
          eligible: d.id !== 'locked',
          reasons: d.id === 'locked' ? ['ITEM_LEVEL'] : [],
          actions: [],
        })),
    }
    for (const mode of ['dynamic', 'static'] as const)
      client.setQueryData(modifierPoolKey(data, concreteInitial(data), mode), {
        catalog: data,
        state: concreteInitial(data),
        mode,
        reference,
      } satisfies ModifierPoolSnapshot)
  }
  return render(
    <ModifierPoolPanel
      catalog={data}
      baseName="Solar Amulet"
      itemLevel={level}
      loading={loading}
    />,
    {
      wrapper: ({ children }) => (
        <QueryClientProvider client={client}>{children}</QueryClientProvider>
      ),
    },
  )
}
it('keeps the verified 1.0 denominator intact during search and shows tier probabilities against that same pool', () => {
  show({
    ...catalog,
    metadata: {
      ...catalog.metadata,
      weightPolicy: 'VERIFIED_1_0_ORDINARY_WEIGHTS',
    },
  })
  const prefix = screen.getByRole('region', { name: 'Prefixes' })
  expect(within(prefix).getByText('Total weight 200')).toBeVisible()
  const life = [...prefix.querySelectorAll('details')].find((d) =>
    d.textContent?.includes('maximum Life'),
  )!
  expect(within(life).getByText('60.00%')).toBeVisible()
  fireEvent.click(life.querySelector('summary')!)
  expect(within(life).getByRole('table')).toBeVisible()
  expect(within(life).getByText('10.00%')).toBeVisible()
  expect(within(life).getByText('50.00%')).toBeVisible()
  expect(within(life).getByText('locked')).toBeVisible()
  expect(
    within(life).getByLabelText('Unavailable: Item level is too low'),
  ).toBeVisible()
  expect(within(life).getByText('0.00%')).toBeVisible()
  fireEvent.change(screen.getByRole('searchbox'), {
    target: { value: 'maximum Life' },
  })
  expect(prefix.querySelectorAll('details')).toHaveLength(1)
  expect(within(prefix).getByText('60.00%')).toBeVisible()
  expect(within(prefix).getByText('Total weight 200')).toBeVisible()
  fireEvent.click(screen.getByRole('button', { name: 'Suffixes' }))
  const suffix = screen.getByRole('region', { name: 'Suffixes' })
  expect(within(suffix).getByText('Total weight 40')).toBeVisible()
  expect(within(suffix).getByRole('status')).toHaveTextContent(
    'No matching modifiers.',
  )
  fireEvent.change(screen.getByRole('searchbox'), { target: { value: '' } })
  expect(
    within(suffix).getByText('100.00%', { selector: '.modifier-pool__chance' }),
  ).toBeVisible()
})
it('shows the special suffix heading and note while keeping the selected mode and search', () => {
  show(catalog, false, 82, 'essence')
  const text = modifierPoolMessages.en
  fireEvent.click(screen.getByRole('button', { name: text.static }))
  fireEvent.change(screen.getByRole('searchbox'), {
    target: { value: 'strength' },
  })
  fireEvent.click(screen.getByRole('button', { name: text.suffix }))
  expect(screen.getByRole('button', { name: text.static })).toHaveAttribute(
    'aria-pressed',
    'true',
  )
  expect(screen.getByRole('searchbox')).toHaveValue('strength')
  expect(screen.getByRole('heading', { name: text.essence })).toBeVisible()
  expect(screen.getByText(text.essenceNote)).toBeVisible()
  const row = screen
    .getByRole('region', { name: `${text.essence} ${text.suffix}` })
    .querySelector('summary')
  expect(row).toHaveTextContent('Strength')
})

it.each([
  'USER_APPROVED_UNIFORM_CANDIDATES_NOT_GAME_WEIGHTS',
  'UNVERIFIED_GAME_WEIGHTS_EXPLICIT_UNIFORM_ELIGIBLE_CANDIDATES',
  undefined,
])(
  'hides all weights, percentages and probability bars for %s without removing modifiers',
  (policy) => {
    const metadata = { ...catalog.metadata }
    delete metadata.weightPolicy
    if (policy) metadata.weightPolicy = policy
    const { container } = show({ ...catalog, metadata })
    expect(container.querySelector('.modifier-pool__note')).toBeNull()
    expect(container.querySelectorAll('details')).toHaveLength(2)
    expect(container.querySelector('.modifier-pool__bar')).toBeNull()
    expect(container.textContent).not.toContain('%')
    const group = container.querySelector('details')!
    fireEvent.click(group.querySelector('summary')!)
    const rows = within(group).getAllByRole('row')
    for (const row of rows.slice(1)) {
      const cells = within(row).getAllByRole('cell')
      expect(cells.at(-1)).toHaveTextContent('Not published')
      expect(cells.at(-2)).toHaveTextContent('Not published')
    }
  },
)
it.each(locales)(
  'provides translated controls, headings and formatted probabilities in %s',
  (locale) => {
    setLocale(locale)
    show()
    const messages = modifierPoolMessages[locale]
    expect(screen.getByRole('region', { name: messages.title })).toBeVisible()
    expect(
      screen.getByRole('searchbox', { name: messages.search }),
    ).toBeEnabled()
    expect(screen.getByRole('region', { name: messages.prefix })).toBeVisible()
    const percent = new Intl.NumberFormat(locale, {
      style: 'percent',
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    }).format(0.6)
    expect(screen.getByText(percent.replace(/\s/g, ' '))).toBeVisible()
    fireEvent.click(screen.getByRole('button', { name: messages.suffix }))
    expect(screen.getByRole('region', { name: messages.suffix })).toBeVisible()
  },
)
it('clears prior option data when the catalog is missing and distinguishes loading, unavailable and empty pools', () => {
  const { rerender, unmount } = show()
  rerender(
    <ModifierPoolPanel
      catalog={undefined}
      baseName="New base"
      itemLevel={1}
      loading
    />,
  )
  expect(screen.getByRole('status')).toHaveTextContent('Loading modifiers…')
  expect(screen.queryByText('60.00%')).toBeNull()
  rerender(
    <ModifierPoolPanel
      catalog={undefined}
      baseName="New base"
      itemLevel={1}
      loading={false}
    />,
  )
  expect(screen.getByRole('status')).toHaveTextContent(
    'Modifier data is unavailable',
  )
  unmount()
  show({ ...catalog, modifiers: {} })
  expect(screen.getAllByRole('status')).toHaveLength(3)
  expect(screen.getAllByRole('status')[0]).toHaveTextContent(
    'No modifiers at this item level.',
  )
})

it('keeps the completed table and its controls while a newer item is awaiting its own pool', async () => {
  const replies: ((response: Response) => void)[] = []
  const fetchPool = vi.fn(
    () => new Promise<Response>((resolve) => replies.push(resolve)),
  )
  vi.stubGlobal('fetch', fetchPool)
  const { rerender } = show()
  const prefix = screen.getByRole('region', { name: 'Prefixes' })
  const search = screen.getByRole('searchbox')
  const life = [...prefix.querySelectorAll('details')].find((group) =>
    group.textContent?.includes('maximum Life'),
  )!
  fireEvent.click(life.querySelector('summary')!)
  fireEvent.change(search, { target: { value: 'maximum Life' } })
  search.focus()

  const item = concreteInitial(catalog)
  const nextCatalog = {
    ...catalog,
    modifiers: {
      ...catalog.modifiers,
      defence: definition('defence', {
        ...catalog.modifiers.defence,
        weight: 40,
      }),
    },
  }
  const renderState = (rarity: 'MAGIC' | 'RARE') =>
    rerender(
      <ModifierPoolPanel
        catalog={nextCatalog}
        baseName="Solar Amulet"
        itemLevel={82}
        loading={false}
        item={{ ...item, rarity }}
      />,
    )
  const result = (modifierId: string) =>
    jsonResponse({
      entries: [
        {
          modifierId,
          kind: 'ordinary',
          eligible: true,
          reasons: [],
          actions: [],
        },
      ],
    })
  renderState('MAGIC')
  expect(screen.getByText('Updating modifiers…')).toBeVisible()
  await waitFor(() => expect(fetchPool).toHaveBeenCalledTimes(1))
  renderState('RARE')
  await waitFor(() => expect(fetchPool).toHaveBeenCalledTimes(2))
  expect(screen.getByRole('region', { name: 'Prefixes' })).toBe(prefix)
  expect(within(prefix).getByText('Total weight 200')).toBeVisible()
  expect(within(life).getByText('60.00%')).toBeVisible()
  expect(life).toHaveAttribute('open')
  expect(search).toHaveFocus()
  expect(search).toHaveValue('maximum Life')

  await act(async () => replies[1]!(result('low')))
  expect(await within(prefix).findByText('Total weight 100')).toBeVisible()
  expect(within(life).getAllByText('100.00%')).toHaveLength(2)
  expect(life).toHaveAttribute('open')
  expect(search).toHaveFocus()
  expect(screen.queryByText('Updating modifiers…')).toBeNull()

  await act(async () => replies[0]!(result('defence')))
  expect(within(prefix).getByText('Total weight 100')).toBeVisible()
  expect(within(prefix).queryByText('Total weight 40')).toBeNull()
})

it('does not show another mode or base while loading and removes failed refresh probabilities until retry succeeds', async () => {
  const fetchPool = vi
    .fn()
    .mockResolvedValueOnce(jsonResponse({}, 503))
    .mockResolvedValueOnce(
      jsonResponse({
        entries: [
          {
            modifierId: 'defence',
            kind: 'ordinary',
            eligible: true,
            reasons: [],
            actions: [],
          },
        ],
      }),
    )
    .mockImplementation(() => new Promise<Response>(() => {}))
  vi.stubGlobal('fetch', fetchPool)
  const { rerender } = show()
  const state = concreteInitial(catalog)
  const renderItem = (baseItemId: string) =>
    rerender(
      <ModifierPoolPanel
        catalog={{ ...catalog, state: { ...catalog.state, baseItemId } }}
        baseName={baseItemId}
        itemLevel={82}
        loading={false}
        item={{ ...state, baseItemId, rarity: 'MAGIC' }}
      />,
    )
  renderItem(state.baseItemId)
  expect(screen.getByText('Updating modifiers…')).toBeVisible()
  expect(
    await screen.findByText('Modifier data is unavailable for this item.'),
  ).toBeVisible()
  expect(screen.queryByText('Total weight 200')).toBeNull()
  expect(screen.queryByText('Updating modifiers…')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Retry' }))
  expect(await screen.findByText('Total weight 80')).toBeVisible()

  fireEvent.click(
    screen.getByRole('button', { name: modifierPoolMessages.en.static }),
  )
  expect(screen.getByText('Total weight 200')).toBeVisible()
  fireEvent.click(
    screen.getByRole('button', { name: modifierPoolMessages.en.dynamic }),
  )
  expect(screen.getByText('Total weight 80')).toBeVisible()
  renderItem('different-base')
  expect(screen.getByText('Loading modifiers…')).toBeVisible()
  expect(screen.queryByText('Total weight 80')).toBeNull()
  fireEvent.click(
    screen.getByRole('button', { name: modifierPoolMessages.en.static }),
  )
  expect(screen.getByText('Loading modifiers…')).toBeVisible()
  expect(screen.queryByText('Total weight 200')).toBeNull()
})
it('does not link to an unrecognized source host', () => {
  show({
    ...catalog,
    metadata: {
      ...catalog.metadata,
      sourceUrl: 'https://example.com/poe2db.tw/',
    },
  })
  expect(screen.queryByRole('link')).toBeNull()
})

it('sorts dynamic option groups by current eligible probability and keeps static alphabetical order', () => {
  show()
  const prefix = screen.getByRole('region', { name: 'Prefixes' })
  const labels = () =>
    [...prefix.querySelectorAll('summary')].map((row) => row.textContent)
  expect(labels()[0]).toContain('maximum Life')
  expect(labels()[1]).toContain('maximum Energy Shield')
  fireEvent.click(
    screen.getByRole('button', { name: modifierPoolMessages.en.static }),
  )
  expect(labels()[0]).toContain('maximum Energy Shield')
  expect(labels()[1]).toContain('maximum Life')
  fireEvent.click(
    screen.getByRole('button', { name: modifierPoolMessages.en.dynamic }),
  )
  expect(labels()[0]).toContain('maximum Life')
})
