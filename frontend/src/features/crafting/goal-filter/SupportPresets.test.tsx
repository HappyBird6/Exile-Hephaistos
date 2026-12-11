import {
  onlineManager,
  QueryClient,
  QueryClientProvider,
} from '@tanstack/react-query'
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { beforeEach, expect, it, vi } from 'vitest'
import { IDBFactory, IDBObjectStore } from 'fake-indexeddb'
import {
  fixtureFetch,
  initialFixture,
  jsonResponse,
} from '../../../shared/test/craftingFixtures'
import { baseIdForKey } from '../baseRegistry'
import { loadAccount } from '../../account/auth'
import { concreteInitial } from '../workbenchApi'
import { saveSupport } from '../method-search/supportStorage'
import { CraftStart } from './CraftStart'
import { SupportPresets } from './SupportPresets'
import { craftStartMessages } from './craftStartMessages'
import { emptyGoal } from './editor'
import { loadStart } from './savedStart'
import type { Catalog } from './types'
import {
  currentPresetGoal,
  loadPreset,
  listPresets,
  savePreset,
  type SupportPreset,
} from './supportPresetStorage'

const id = baseIdForKey('solar')!
const item = { ...concreteInitial(initialFixture), baseItemId: id }
const goal = emptyGoal(item, 'test-catalog')
const catalog: Catalog = {
  version: 1,
  catalogVersion: goal.catalogVersion,
  context: {
    snapshotId: item.snapshotId,
    baseItemId: id,
    itemLevel: item.itemLevel,
  },
  groupTypes: [
    {
      type: 'AND',
      evaluation: 'SUPPORTED',
      probability: 'UNKNOWN',
      reasonCode: null,
    },
  ],
  issues: [],
  stats: [
    {
      statId: 'direct-cold',
      label: 'Cold resistance',
      unit: 'percent',
      kind: 'EXPLICIT',
      support: {
        evaluation: 'SUPPORTED',
        probability: 'UNKNOWN',
        reasonCode: null,
      },
      eligible: true,
      eligibilityReason: null,
      sourceStatIds: ['cold'],
      contributions: [],
      sourceUrls: [],
    },
  ],
}
goal.groups[0]!.entries.push({
  id: 'cold',
  statId: 'direct-cold',
  unit: 'percent',
  range: { min: 18, max: 32 },
  weight: null,
  disabled: true,
})
function preset(testQualityChoice: string | null = null): SupportPreset {
  return {
    start: {
      base: 'solar',
      text: 'Solar Amulet',
      levelEdited: true,
      item,
      rulesetIdentity: initialFixture.rulesetIdentity,
      testQualityChoice,
    },
    goal,
  }
}
beforeEach(() => {
  localStorage.clear()
  vi.stubGlobal('indexedDB', new IDBFactory())
})

it.each([null, '', 'Eshs_Catalyst'])(
  'preserves the start, every goal row and the quality choice %s as a detached named set',
  async (choice) => {
    const input = preset(choice)
    const key = (await savePreset(
      null,
      '  Solar setup  ',
      input,
      catalog,
      'en',
    ))!
    expect(await listPresets(null)).toEqual([
      { key, name: 'Solar setup', guest: true },
    ])
    expect(await loadPreset(null, key)).toEqual(input)
    const restored = await loadPreset(null, key)
    restored.goal.groups[0]!.entries[0]!.range.min = 99
    expect(
      await savePreset(null, 'Solar setup', restored, catalog, 'en'),
    ).toBeNull()
    expect(await loadPreset(null, key)).toEqual(input)
  },
)

it('restores a one-hand mace quality setup without carrying a jewellery catalyst into it', async () => {
  const base = 'fortified-hammer'
  const baseItemId = baseIdForKey(base)!
  const mace = {
    ...item,
    baseItemId,
    equipmentQuality: 20,
    explicits: [],
    implicits: [],
  }
  const input = {
    start: { ...preset('').start, base, item: mace },
    goal: emptyGoal(mace, catalog.catalogVersion),
  }
  const activeCatalog = {
    ...catalog,
    context: { ...catalog.context, baseItemId },
  }
  const key = await savePreset(null, 'Mace quality', input, activeCatalog, 'en')
  expect(await loadPreset(null, key!)).toEqual(input)
  input.start.testQualityChoice = 'Eshs_Catalyst'
  await expect(
    savePreset(null, 'Invalid catalyst', input, activeCatalog, 'en'),
  ).rejects.toThrow()
})

it('lists and restores the guest IndexedDB preset after 35 days', async () => {
  try {
    const now = Date.now()
    vi.setSystemTime(now - 35 * 86400000)
    const key = await savePreset(
      null,
      'Old guest setup',
      preset(),
      catalog,
      'en',
    )
    expect(key).toBeTruthy()
    expect(localStorage.getItem(key!)).toBeNull()
    vi.setSystemTime(now)
    expect(await listPresets(null)).toEqual([
      { key, name: 'Old guest setup', guest: true },
    ])
    expect(await loadPreset(null, key!)).toEqual(preset())
  } finally {
    vi.useRealTimers()
  }
})

it('lets a logged-in user load guest setups on this browser and isolates other accounts', async () => {
  const guest = (await savePreset(null, 'Guest', preset(), catalog, 'en'))!
  const alice = (await savePreset(
    'alice',
    'Private',
    preset(''),
    catalog,
    'en',
  ))!
  const bob = (await savePreset(
    'bob',
    'Private',
    preset('Eshs_Catalyst'),
    catalog,
    'en',
  ))!
  expect((await listPresets('alice')).map((p) => p.key)).toEqual([guest, alice])
  expect((await listPresets('bob')).map((p) => p.key)).toEqual([guest, bob])
  expect((await listPresets(null)).map((p) => p.key)).toEqual([guest])
  expect(await loadPreset('alice', guest)).toEqual(preset())
  await expect(loadPreset('bob', alice)).rejects.toThrow()
  await expect(loadPreset(null, bob)).rejects.toThrow()
  localStorage.setItem(alice, '{"start": {}}')
  await expect(loadPreset('alice', alice)).rejects.toThrow()
  expect(await loadPreset('alice', guest)).toEqual(preset())
})

it('allows only one simultaneous insert for the same owner and trimmed name', async () => {
  const owner = 'alice:1'
  const key = 'hephaistos.support-presets.v1:account:alice%3A1:Shared'
  const inputs = [preset('Eshs_Catalyst'), preset()]
  const keys = await Promise.all([
    savePreset(owner, ' Shared ', inputs[0]!, catalog, 'en'),
    savePreset(owner, 'Shared', inputs[1]!, catalog, 'en'),
  ])
  expect(keys.filter((stored) => stored === key)).toHaveLength(1)
  expect(keys.filter((stored) => stored === null)).toHaveLength(1)
  expect(await loadPreset(owner, key)).toEqual(inputs[keys.indexOf(key)])
  expect(
    await savePreset(null, 'Shared', preset(''), catalog, 'en'),
  ).toBeTruthy()
})

it('uses the same eligibility rules for saving and restoring disabled rows, including stats already on the item', async () => {
  const ineligible = {
    ...catalog,
    stats: [{ ...catalog.stats[0]!, eligible: false }],
  }
  const source = structuredClone(preset())
  await expect(
    savePreset(null, 'Cold', source, ineligible, 'en'),
  ).rejects.toMatchObject({
    rows: ['1 · Cold resistance'],
  })
  await expect(
    savePreset(
      null,
      'Stale context',
      source,
      {
        ...catalog,
        context: { ...catalog.context, itemLevel: item.itemLevel - 1 },
      },
      'en',
    ),
  ).rejects.toThrow('Incompatible goal catalog')
  expect(await listPresets(null)).toEqual([])
  source.start.item.rarity = 'MAGIC'
  source.start.item.explicits = [
    { modifierId: 'cold-resistance', values: { cold: 20 } },
  ]
  const key = (await savePreset(null, 'Cold', source, ineligible, 'en'))!
  const stored = await loadPreset(null, key)
  expect(currentPresetGoal(stored, ineligible, 'en')).toEqual(source.goal)
  expect(stored.start.item).toEqual(source.start.item)
})

it('keeps legacy favorites available without IndexedDB and leaves no name behind after an aborted write', async () => {
  const key = 'hephaistos.support-presets.v1:guest:Existing'
  localStorage.setItem(key, JSON.stringify(preset()))
  expect(
    await savePreset(null, 'Existing', preset(''), catalog, 'en'),
  ).toBeNull()
  const nativeAdd = IDBObjectStore.prototype.add
  const add = vi
    .spyOn(IDBObjectStore.prototype, 'add')
    .mockImplementationOnce(function (this: IDBObjectStore, value, key) {
      const request = nativeAdd.call(this, value, key)
      this.transaction.abort()
      return request
    })
  try {
    await expect(
      savePreset(null, 'New', preset(), catalog, 'en'),
    ).rejects.toThrow()
    expect(await listPresets(null)).toEqual([
      { key, name: 'Existing', guest: true },
    ])
  } finally {
    add.mockRestore()
  }
  expect(await savePreset(null, 'New', preset(), catalog, 'en')).toBeTruthy()
  const blocked = vi.spyOn(indexedDB, 'open').mockImplementation(() => {
    throw new DOMException('Blocked', 'SecurityError')
  })
  expect(await listPresets(null)).toEqual([
    { key, name: 'Existing', guest: true },
  ])
  expect(await loadPreset(null, key)).toEqual(preset())
  await expect(
    savePreset(null, 'Blocked', preset(), catalog, 'en'),
  ).rejects.toThrow()
  blocked.mockRestore()
  vi.stubGlobal('indexedDB', undefined)
  await expect(
    savePreset(null, 'Unavailable', preset(), catalog, 'en'),
  ).rejects.toThrow()
  expect(await loadPreset(null, key)).toEqual(preset())
  expect(await listPresets(null)).toEqual([
    { key, name: 'Existing', guest: true },
  ])
})

it('saves and restores offline using the catalog already in the editor', async () => {
  await loadAccount()
  const onLoad = vi.fn().mockResolvedValue(undefined)
  const client = new QueryClient()
  onlineManager.setOnline(false)
  try {
    render(
      <QueryClientProvider client={client}>
        <SupportPresets
          locale="en"
          start={preset().start}
          goal={goal}
          catalog={catalog}
          onLoad={onLoad}
        />
      </QueryClientProvider>,
    )
    fireEvent.change(screen.getByRole('textbox', { name: 'Favorite name' }), {
      target: { value: 'Offline' },
    })
    const save = screen.getByRole('button', { name: 'Save favorite' })
    await waitFor(() => expect(save).toBeEnabled())
    fireEvent.click(save)
    await screen.findByText('Favorite saved.')
    fireEvent.click(screen.getByRole('button', { name: 'Load favorite' }))
    await screen.findByText('Favorite loaded.')
    expect(onLoad).toHaveBeenCalledWith(preset())
  } finally {
    onlineManager.setOnline(true)
    client.clear()
  }
})

it(
  'loads the live starting item, disabled row values and catalyst into the test editor across bases without running a search',
  { timeout: 15000 },
  async () => {
    const legacy = structuredClone(goal)
    legacy.groups[0]!.entries[0]!.range.min = 23
    saveSupport('support-test-flat-goal', legacy)
    let removeCold = false
    const fetcher = vi.fn(
      async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = new URL(String(input), 'http://localhost')
        if (url.pathname.endsWith('/registry'))
          return jsonResponse({
            workbenchBases: { solar: {}, stocky: {} },
            entries: [],
          })
        if (url.pathname.endsWith('/initial')) {
          const base =
            url.searchParams.get('base') === 'stocky' ? 'stocky' : 'solar'
          return jsonResponse({
            ...initialFixture,
            state: {
              ...initialFixture.state,
              baseItemId: baseIdForKey(base),
              implicits: base === 'solar' ? initialFixture.state.implicits : [],
            },
          })
        }
        if (url.pathname.endsWith('/goal-filters/catalog'))
          return jsonResponse({
            version: 1,
            catalogVersion: 'test-catalog',
            context: {
              baseItemId: url.searchParams.get('baseItemId'),
              snapshotId: url.searchParams.get('snapshotId'),
              itemLevel: Number(url.searchParams.get('itemLevel')),
            },
            groupTypes: catalog.groupTypes,
            issues: [],
            minimumTiers: { 'direct-cold': [1, 2, 3, 4] },
            stats: removeCold
              ? []
              : [
                  {
                    ...catalog.stats[0]!,
                    eligible: Number(url.searchParams.get('itemLevel')) >= 75,
                  },
                ],
          })
        return fixtureFetch(input, init)
      },
    )
    vi.stubGlobal('fetch', fetcher)
    await loadAccount()
    const results = vi.fn(() => null)
    const mount = () =>
      render(
        <QueryClientProvider
          client={
            new QueryClient({ defaultOptions: { queries: { retry: false } } })
          }
        >
          <CraftStart active results={results} />
        </QueryClientProvider>,
      )

    const first = mount()
    const favorite = await screen.findByRole('group', {
      name: 'Favorite setups',
    })
    expect(favorite.parentElement).toBe(
      document.querySelector('.craft-start-stats > footer:last-child'),
    )
    expect(favorite.closest('.goal-filter-connected')).toBeNull()
    fireEvent.change(
      screen.getByRole('spinbutton', { name: 'Empty prefixes' }),
      {
        target: { value: '1' },
      },
    )
    fireEvent.click(
      within(
        screen.getByRole('group', { name: 'Crafted modifiers' }),
      ).getByRole('button', { name: 'Exclude' }),
    )
    const level = screen.getByRole('spinbutton', { name: 'Item level' })
    fireEvent.change(level, { target: { value: '76' } })
    const source = await screen.findByRole('group', { name: 'Cold resistance' })
    expect(source).toHaveTextContent('Previous value range 23 ~ 32')
    fireEvent.click(screen.getByRole('button', { name: 'Quality 40' }))
    fireEvent.change(screen.getByRole('combobox', { name: 'Catalyst' }), {
      target: { value: 'Eshs_Catalyst' },
    })
    fireEvent.change(within(favorite).getByRole('textbox'), {
      target: { value: 'Cold jewellery' },
    })
    const save = within(favorite).getByRole('button', { name: 'Save favorite' })
    await waitFor(() => expect(save).toBeEnabled())
    fireEvent.click(save)
    expect(await within(favorite).findByText('Favorite saved.')).toBeVisible()
    const key = (await listPresets(null))[0]!.key
    expect(await loadPreset(null, key)).toMatchObject({
      start: {
        base: 'solar',
        item: { itemLevel: 76 },
        testQualityChoice: 'Eshs_Catalyst',
      },
      goal: {
        general: { layout: { minFreePrefixes: 1, allowCrafted: false } },
        groups: [
          { entries: [{ disabled: true, range: { min: 23, max: 32 } }] },
        ],
      },
    })
    const older = await loadPreset(null, key)
    older.start.rulesetIdentity = 'previous-ruleset'
    localStorage.setItem(key, JSON.stringify(older))
    fireEvent.click(screen.getByRole('button', { name: 'Reset goal' }))
    fireEvent.change(
      screen.getByRole('combobox', { name: craftStartMessages.en.typeLabel }),
      { target: { value: 'Gloves' } },
    )
    await waitFor(() =>
      expect(
        screen.getByRole('combobox', { name: craftStartMessages.en.baseLabel }),
      ).toHaveValue('stocky'),
    )
    await screen.findByRole('combobox', { name: 'Select a favorite' })
    window.dispatchEvent(new Event('pagehide'))
    first.unmount()
    mount()
    await screen.findByRole('option', { name: 'Cold jewellery' })
    fireEvent.change(
      await screen.findByRole('combobox', { name: 'Select a favorite' }),
      { target: { value: key } },
    )
    fireEvent.click(screen.getByRole('button', { name: 'Load favorite' }))
    expect(await screen.findByText('Favorite loaded.')).toBeVisible()
    expect(loadStart('support-test-start')?.rulesetIdentity).toBe(
      initialFixture.rulesetIdentity,
    )
    expect((await loadPreset(null, key)).start.rulesetIdentity).toBe(
      'previous-ruleset',
    )
    expect(
      screen.getByRole('combobox', { name: craftStartMessages.en.baseLabel }),
    ).toHaveValue('solar')
    expect(screen.getByRole('combobox', { name: 'Catalyst' })).toHaveValue(
      'Eshs_Catalyst',
    )
    expect(
      screen.getByRole('spinbutton', { name: 'Empty prefixes' }),
    ).toHaveValue(1)
    expect(
      within(
        screen.getByRole('group', { name: 'Crafted modifiers' }),
      ).getByRole('button', { name: 'Exclude' }),
    ).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('spinbutton', { name: 'Item level' })).toHaveValue(
      76,
    )
    const row = within(screen.getByRole('group', { name: 'Cold resistance' }))
    expect(row.getByRole('checkbox')).not.toBeChecked()
    expect(
      screen.getByRole('group', { name: 'Cold resistance' }),
    ).toHaveTextContent('Previous value range 23 ~ 32')
    expect(results).not.toHaveBeenCalled()
    expect(
      fetcher.mock.calls.some(([url]) => String(url).includes('test-routes')),
    ).toBe(false)
    // A previous result cannot replace the newly loaded draft or launch the saved search again.
    fireEvent.click(row.getByRole('checkbox'))
    const startButton = screen.getByRole('button', { name: 'Start Crafting' })
    expect(startButton).toBeDisabled()
    fireEvent.change(row.getByRole('combobox', { name: 'Minimum tier' }), {
      target: { value: '3' },
    })
    await waitFor(() => expect(startButton).toBeEnabled())
    fireEvent.click(startButton)
    await waitFor(() => expect(results).toHaveBeenCalled())
    await waitFor(() =>
      expect(
        loadStart('support-test-start')?.searchRequest?.goal.groups[0]
          ?.entries[0],
      ).toMatchObject({
        disabled: false,
        minimumTier: 3,
        range: { min: null, max: null },
      }),
    )
    expect(
      (await loadPreset(null, key)).goal.groups[0]!.entries[0]!.range,
    ).toEqual({ min: 23, max: 32 })
    fireEvent.click(screen.getByRole('button', { name: 'Load favorite' }))
    await waitFor(() =>
      expect(loadStart('support-test-start')?.searchRequest).toBeNull(),
    )

    const loadedRow = within(
      screen.getByRole('group', { name: 'Cold resistance' }),
    )
    expect(loadedRow.getByRole('checkbox')).not.toBeChecked()
    expect(
      loadedRow.getByRole('combobox', { name: 'Minimum tier' }),
    ).toHaveValue('')
    fireEvent.change(screen.getByRole('spinbutton', { name: 'Item level' }), {
      target: { value: '72' },
    })
    fireEvent.change(screen.getByRole('textbox', { name: 'Favorite name' }), {
      target: { value: 'Unusable at 72' },
    })
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Save favorite' }),
      ).toBeEnabled(),
    )
    fireEvent.click(screen.getByRole('button', { name: 'Save favorite' }))
    expect(
      await screen.findByText(
        /These goal rows are unavailable.*1 · Cold resistance/,
      ),
    ).toBeVisible()
    expect((await listPresets(null)).map((entry) => entry.name)).toEqual([
      'Cold jewellery',
    ])
    const raw = localStorage.getItem(key)
    removeCold = true
    fireEvent.click(screen.getByRole('button', { name: 'Load favorite' }))
    expect(
      await screen.findByText(
        /These goal rows are unavailable.*1 · direct-cold/,
      ),
    ).toBeVisible()
    expect(screen.getByRole('spinbutton', { name: 'Item level' })).toHaveValue(
      72,
    )
    expect(localStorage.getItem(key)).toBe(raw)
  },
)

it('reuses compatible older goal catalogs and reports a changed or missing disabled option without changing the preset', () => {
  const sample = structuredClone(preset())
  const statId = 'hephaistos:v1:explicit:cold'
  sample.goal.groups[0]!.entries[0]!.statId = statId
  const catalog: Catalog = {
    version: 1,
    catalogVersion: 'new',
    context: {
      snapshotId: item.snapshotId,
      baseItemId: item.baseItemId,
      itemLevel: item.itemLevel,
    },
    groupTypes: [
      {
        type: 'AND',
        evaluation: 'SUPPORTED',
        probability: 'UNKNOWN',
        reasonCode: null,
      },
    ],
    issues: [],
    stats: [
      {
        statId,
        label: 'Cold resistance',
        unit: 'percent',
        kind: 'EXPLICIT',
        support: {
          evaluation: 'SUPPORTED',
          probability: 'UNKNOWN',
          reasonCode: null,
        },
        eligible: true,
        eligibilityReason: null,
        sourceStatIds: ['cold'],
        contributions: [],
        sourceUrls: [],
      },
    ],
  }
  expect(currentPresetGoal(sample, catalog, 'en')).toEqual({
    ...sample.goal,
    catalogVersion: 'new',
  })
  expect(sample.goal.catalogVersion).toBe('test-catalog')
  const changed = {
    ...catalog,
    stats: [{ ...catalog.stats[0]!, unit: 'flat' }],
  }
  expect(() => currentPresetGoal(sample, changed, 'en')).toThrow(
    expect.objectContaining({ rows: ['1 · Cold resistance'] }),
  )
  expect(() =>
    currentPresetGoal(sample, { ...catalog, stats: [] }, 'en'),
  ).toThrow(expect.objectContaining({ rows: ['1 · ' + statId] }))
})
