import { startBases } from './startItem'
import hammerCatalog from '../../../../../backend/src/main/resources/catalog/fortified-hammer/catalog.json'
import { startInventoryQuery, startInitialQuery } from './startCatalog'
import { loadProvenance } from '../basic-paths/api'
import { cleanup } from '@testing-library/react'
import {
  readSupport,
  saveSupport,
  validGoal,
} from '../method-search/supportStorage'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act } from '@testing-library/react'
import { useEffect, useState } from 'react'
import { emptyGoal } from './editor'
import type { SearchGoalSnapshot } from './ConnectedGoalFilter'
import { createItemPresentation } from '../path-tree/presentation'
import { AcquisitionRouteResults as MethodSearch } from '../method-search/AcquisitionRouteResults'
import { ItemCard } from '../ItemCard'
import { requestFixture } from '../path-tree/fixtures.test-support'
import { createCraftingRequest } from '../path-tree/request'
import { locales, setLocale } from '../../../shared/i18n/i18n'
import { craftStartMessages } from './craftStartMessages'
import { CraftStart } from './CraftStart'
import { loadStart } from './savedStart'
import { TestQualityControl } from './TestQualityControl'
import { testRouteGoal, type TestQualityEditor } from './testRouteGoal'
import { createPathSearchRequest, type CreateRequest } from '../path-tree'
import {
  initialFixture,
  jsonResponse,
} from '../../../shared/test/craftingFixtures'
import { concreteInitial } from '../workbenchApi'
import { parseItemText } from '../itemTextApi'
import { mapSolarText } from '../workbenchApi'
import type { Item } from '../itemModels'

const restoringSnapshot = vi.hoisted(() => ({ pending: false }))
vi.mock('./ConnectedGoalFilter', () => ({
  ConnectedGoalFilter: ({
    context,
    testQuality,
    savedRequestGoal,
    allowQualityWork,
    onSearchGoalChange,
    onResetGoal,
  }: {
    onResetGoal: () => void
    testQuality?: TestQualityEditor
    savedRequestGoal?: SearchGoalSnapshot['goal']
    allowQualityWork: boolean
    context: { baseItemId: string }
    onSearchGoalChange: (snapshot: SearchGoalSnapshot) => void
  }) => {
    const [pending, setPending] = useState(restoringSnapshot.pending)
    const baseItemId = context.baseItemId
    useEffect(
      () =>
        onSearchGoalChange({
          goal: pending
            ? emptyGoal({ baseItemId }, 'test-catalog')
            : (savedRequestGoal ??
              (testQuality
                ? testRouteGoal(
                    emptyGoal({ baseItemId }, 'test-catalog'),
                    testQuality.choice !== null && allowQualityWork,
                  )
                : emptyGoal({ baseItemId }, 'test-catalog'))),
          catalogVersion: 'test-catalog',
          ready: !pending,
        }),
      [
        baseItemId,
        onSearchGoalChange,
        testQuality,
        allowQualityWork,
        savedRequestGoal,
        pending,
      ],
    )
    return (
      <>
        {pending && (
          <button onClick={() => setPending(false)}>Resolve catalog</button>
        )}
        <label>
          Target draft
          <input defaultValue="preserved" />
        </label>
        {testQuality && (
          <TestQualityControl
            quality={testQuality}
            allowed={allowQualityWork}
            locale="en"
          />
        )}
        <button onClick={onResetGoal}>Reset goal</button>
      </>
    )
  },
}))
vi.mock('../basic-paths/api', async (original) => ({
  ...(await original<typeof import('../basic-paths/api')>()),
  loadProvenance: vi.fn(async () => ({
    ...requestFixture().start.provenance,
    rulesetIdentity: initialFixture.rulesetIdentity,
  })),
}))
vi.mock('../method-search/AcquisitionRouteResults', async (original) => ({
  ...(await original<
    typeof import('../method-search/AcquisitionRouteResults')
  >()),
  AcquisitionRouteResults: vi.fn(
    ({
      request,
      definitions,
      baseName,
    }: React.ComponentProps<typeof MethodSearch>) => (
      <div className="craft-start-root">
        <ItemCard
          item={createItemPresentation(
            { name: baseName, itemClass: '' },
            definitions,
          )(request.start.item, 'en')}
        />
      </div>
    ),
  ),
}))
vi.mock('../itemTextApi', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../itemTextApi')>()),
  parseItemText: vi.fn(),
}))
vi.mock('../workbenchApi', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../workbenchApi')>()),
  mapSolarText: vi.fn(),
}))
const solar = {
  ...initialFixture,
  state: {
    ...initialFixture.state,
    baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
  },
}
const ring = {
  ...initialFixture,
  modifiers: {
    ...initialFixture.modifiers,
    'iron-ring:implicit:added-physical-damage-to-attacks': {
      id: 'iron-ring:implicit:added-physical-damage-to-attacks',
      name: 'Physical damage',
      text: 'Adds 1 to 4 Physical Damage to Attacks',
      tier: 0,
      affixType: 'NONE' as const,
      layer: 'IMPLICIT',
      familyIds: ['PhysicalDamage'],
      stats: [
        { id: 'attack_minimum_added_physical_damage', min: 1, max: 1 },
        { id: 'attack_maximum_added_physical_damage', min: 4, max: 4 },
      ],
    },
  },
  state: {
    ...initialFixture.state,
    baseItemId: 'Metadata/Items/Rings/FourRing1',
    implicits: [
      {
        modifierId: 'iron-ring:implicit:added-physical-damage-to-attacks',
        values: {
          attack_minimum_added_physical_damage: 1,
          attack_maximum_added_physical_damage: 4,
        },
      },
    ],
  },
}
function parsed(base = 'Solar Amulet', itemClass = 'Amulets'): Item {
  return {
    text: { originalText: base, lines: [] },
    locale: 'en',
    itemClass,
    rarity: 'NORMAL',
    rarityText: 'Normal',
    nameLines: [],
    displayName: base,
    displayBase: null,
    itemLevel: 82,
    properties: [],
    requirements: [],
    markedModifiers: [],
    modifiers: [],
    flags: [],
    unparsedLines: [],
    warnings: [],
  }
}
beforeEach(() => {
  vi.mocked(loadProvenance).mockResolvedValue({
    ...requestFixture().start.provenance,
    rulesetIdentity: initialFixture.rulesetIdentity,
  })
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/registry'))
        return jsonResponse({
          workbenchBases: { solar: {}, ring: {} },
          entries: [],
        })
      return jsonResponse(url.includes('base=ring') ? ring : solar)
    }),
  )
  vi.mocked(parseItemText).mockResolvedValue(parsed())
  vi.mocked(mapSolarText).mockResolvedValue({
    mapped: true,
    state: concreteInitial(solar),
    issues: [],
  })
})
afterEach(() => {
  restoringSnapshot.pending = false
  localStorage.removeItem('hephaistos.workbench.bonded.v1')
  vi.unstubAllGlobals()
  vi.clearAllMocks()
})
async function setup(activeOmens: string[] = [], verified = true) {
  const view = render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <CraftStart active activeOmens={activeOmens}>
        <p>Family controls preserved</p>
      </CraftStart>
    </QueryClientProvider>,
  )
  await waitFor(
    () => {
      const start = screen.getByRole('button', { name: 'Start Crafting' })
      if (verified) expect(start).toBeEnabled()
      else expect(start).toBeDisabled()
    },
    { timeout: 4000 },
  )
  return view
}
function chooseLifeGroup() {
  const picker = screen.getByRole('combobox', { name: 'Add modifier' })
  fireEvent.change(picker, { target: { value: 'maximum Life' } })
  fireEvent.keyDown(picker, { key: 'Enter' })
}
describe('Craft Support starting screen', () => {
  it('preserves settings after an unsupported search input without locking the start button', async () => {
    await setup(['unsupported-omen'])
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    expect(screen.getByRole('alert').textContent).toBe(
      'This starting item or goal is not supported yet.',
    )
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeEnabled(),
    )
    expect(vi.mocked(MethodSearch)).not.toHaveBeenCalled()
  })
  it('captures a detached item, existing goal AST and provenance together on start', async () => {
    await setup()
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    const captured = vi.mocked(MethodSearch).mock.lastCall![0].request
    expect(captured.start.item.snapshotId).toBe(solar.state.snapshotId)
    expect(captured.start.item.baseItemId).toBe(solar.state.baseItemId)
    expect(captured.start.provenance.rulesetIdentity).toBe(
      solar.rulesetIdentity,
    )
    expect(captured.goal.catalogVersion).toBe('test-catalog')
    expect(captured.goal.groups[0]!.type).toBe('AND')
    expect(captured.observations).toEqual(['100', '300', '500'])
    const frozen = structuredClone(captured)
    expect(
      screen.getByRole('button', { name: /Hide settings/ }),
    ).toHaveAttribute('aria-expanded', 'true')
    fireEvent.click(screen.getByRole('button', { name: /Hide settings/ }))
    expect(
      screen.getByRole('button', { name: /Edit settings/ }),
    ).toHaveAttribute('aria-expanded', 'false')
    fireEvent.click(screen.getByRole('button', { name: /Edit settings/ }))
    fireEvent.change(screen.getByLabelText('Starting equipment type'), {
      target: { value: 'Rings' },
    })
    await waitFor(() =>
      expect(screen.getByLabelText('Starting rarity')).toBeEnabled(),
    )
    expect(captured).toEqual(frozen)
    expect(
      screen.queryByRole('region', { name: 'Crafting tree preview' }),
    ).not.toBeInTheDocument()
  })
  it('keeps the picker mounted from the first view and places compact import above the preview', async () => {
    await setup()
    const editor = screen.getByRole('region', { name: 'Starting item editor' })
    expect(within(editor).getAllByRole('button')[0]).toHaveAccessibleName(
      'Reset starting item',
    )
    expect(
      screen
        .getByRole('button', { name: 'Import item text' })
        .closest('.craft-start-preview'),
    ).not.toBeNull()
    expect(
      screen.queryByRole('button', { name: 'Add modifier' }),
    ).not.toBeInTheDocument()
    const picker = screen.getByRole('combobox', { name: 'Add modifier' })
    expect(picker).toHaveAttribute(
      'placeholder',
      '+ Add modifier · Prefix ≤0 / Suffix ≤0',
    )
    fireEvent.change(screen.getByLabelText('Starting rarity'), {
      target: { value: 'RARE' },
    })
    const rows = editor.querySelector('.craft-start-modifier-rows')
    for (let i = 0; i < 3; i++) {
      fireEvent.click(picker)
      expect(editor.querySelector('.picker-popover')).toHaveStyle({
        position: 'fixed',
      })
      fireEvent.keyDown(picker, { key: 'Escape' })
      expect(screen.getByRole('combobox', { name: 'Add modifier' })).toBe(
        picker,
      )
      expect(editor.querySelector('.craft-start-modifier-rows')).toBe(rows)
    }
    chooseLifeGroup()
    expect(editor.querySelector('.craft-start-rolls')?.children).toHaveLength(5)
    const remove = screen.getByRole('button', {
      name: 'Remove starting modifier 1',
    })
    act(() => remove.focus())
    expect(remove).toHaveFocus()
    fireEvent.click(remove)
    expect(editor.querySelector('.craft-start-modifier-rows')).toBe(rows)
    expect(picker).toHaveFocus()
  })
  it('selects the highest eligible tier at the edited item level and preserves conflicting rows for correction', async () => {
    const high = { ...solar.modifiers.p!, requiredItemLevel: 80 }
    const low = {
      ...high,
      id: 'low',
      tier: 2,
      requiredItemLevel: 1,
      text: '+(5–15) to maximum Life',
      stats: [{ id: 'life', min: 5, max: 15 }],
    }
    vi.mocked(fetch).mockImplementation(async (input) =>
      String(input).includes('/registry')
        ? jsonResponse({ workbenchBases: { solar: {} }, entries: [] })
        : jsonResponse({
            ...solar,
            modifiers: { ...solar.modifiers, p: high, low },
          }),
    )
    await setup()
    fireEvent.change(screen.getByLabelText('Starting rarity'), {
      target: { value: 'MAGIC' },
    })
    const level = screen.getByRole('spinbutton', { name: 'Item level' })
    fireEvent.change(level, { target: { value: '79' } })
    chooseLifeGroup()
    let tier = screen.getByRole('combobox', { name: /Starting modifier tier:/ })
    expect(tier).toHaveValue('low')
    expect(
      within(tier).queryByRole('option', { name: 'T1' }),
    ).not.toBeInTheDocument()
    fireEvent.change(level, { target: { value: '80' } })
    fireEvent.change(tier, { target: { value: 'p' } })
    expect(
      screen.getByRole('spinbutton', { name: /Value.*maximum Life/ }),
    ).toHaveValue(10)
    fireEvent.change(
      screen.getByRole('spinbutton', { name: /Value.*maximum Life/ }),
      { target: { value: '18' } },
    )
    fireEvent.change(level, { target: { value: '79' } })
    expect(screen.getByRole('alert')).toHaveTextContent(
      'Change its tier or restore the level',
    )
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeDisabled()
    tier = screen.getByRole('combobox', { name: /Starting modifier tier:/ })
    expect(tier).toHaveValue('p')
    expect(
      screen.getByRole('spinbutton', { name: /Value.*maximum Life/ }),
    ).toHaveValue(18)
    fireEvent.change(tier, { target: { value: 'low' } })
    expect(
      screen.getByRole('spinbutton', { name: /Value.*maximum Life/ }),
    ).toHaveValue(15)
    expect(screen.getByRole('button', { name: 'Start Crafting' })).toBeEnabled()
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    expect(
      screen.getByRole('button', { name: /Hide settings/ }),
    ).toHaveAttribute('aria-expanded', 'true')
    fireEvent.click(screen.getByRole('button', { name: /Hide settings/ }))
    expect(
      screen.getByRole('button', { name: /Edit settings/ }),
    ).toHaveAttribute('aria-expanded', 'false')
    fireEvent.click(screen.getByRole('button', { name: /Edit settings/ }))
    expect(level).toHaveValue(79)
    fireEvent.click(
      screen.getByRole('button', { name: 'Remove starting modifier 1' }),
    )
    fireEvent.change(level, { target: { value: '80' } })
    chooseLifeGroup()
    expect(
      screen.getByRole('combobox', { name: /Starting modifier tier:/ }),
    ).toHaveValue('p')
  })
  it('requires an explicit rarity choice, blocks conflicting downgrades and keeps Magic through editing and restart', async () => {
    await setup()
    const rarity = screen.getByRole('combobox', { name: 'Starting rarity' })
    expect(rarity).toHaveValue('NORMAL')
    expect(screen.getByRole('combobox', { name: 'Add modifier' })).toBeEnabled()
    fireEvent.click(screen.getByRole('combobox', { name: 'Add modifier' }))
    expect(
      screen.queryByRole('option', { name: /maximum Life/ }),
    ).not.toBeInTheDocument()
    fireEvent.keyDown(screen.getByRole('combobox', { name: 'Add modifier' }), {
      key: 'Escape',
    })
    fireEvent.change(rarity, { target: { value: 'MAGIC' } })
    chooseLifeGroup()
    expect(rarity).toHaveValue('MAGIC')
    expect(
      within(rarity).getByRole('option', { name: 'Normal' }),
    ).toBeDisabled()
    fireEvent.change(rarity, { target: { value: 'NORMAL' } })
    expect(rarity).toHaveValue('MAGIC')
    const preview = screen.getByRole('region', {
      name: 'Starting item preview',
    })
    expect(preview).toHaveTextContent('+10 to maximum Life')
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    expect(
      (screen.getByLabelText('Starting item text') as HTMLTextAreaElement)
        .value,
    ).toContain('Rarity: Magic')
    fireEvent.click(screen.getByRole('button', { name: 'Check item text' }))
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Check item text' }),
      ).toBeEnabled(),
    )
    fireEvent.click(screen.getByRole('button', { name: 'Close' }))
    expect(rarity).toHaveValue('MAGIC')
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    expect(
      screen.getByRole('region', { name: 'Crafting tree preview' }),
    ).toHaveTextContent('+10 to maximum Life')
    expect(
      screen.getByRole('button', { name: /Hide settings/ }),
    ).toHaveAttribute('aria-expanded', 'true')
    fireEvent.click(screen.getByRole('button', { name: /Hide settings/ }))
    expect(
      screen.getByRole('button', { name: /Edit settings/ }),
    ).toHaveAttribute('aria-expanded', 'false')
    fireEvent.click(screen.getByRole('button', { name: /Edit settings/ }))
    expect(rarity).toHaveValue('MAGIC')
    fireEvent.click(
      screen.getByRole('button', { name: 'Remove starting modifier 1' }),
    )
    fireEvent.change(rarity, { target: { value: 'NORMAL' } })
    expect(rarity).toHaveValue('NORMAL')
  })
  it('synchronizes rarity from verified imported and manually edited text', async () => {
    await setup()
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    const text = screen.getByLabelText('Starting item text')
    const magic = { ...concreteInitial(solar), rarity: 'MAGIC' as const }
    vi.mocked(mapSolarText).mockResolvedValueOnce({
      mapped: true,
      state: magic,
      issues: [],
    })
    fireEvent.paste(text, {
      clipboardData: { getData: () => 'Imported magic text' },
    })
    await waitFor(() =>
      expect(
        screen.getByRole('combobox', { name: 'Starting rarity' }),
      ).toHaveValue('MAGIC'),
    )
    fireEvent.change(text, { target: { value: 'Manually edited rare text' } })
    expect(
      screen.getByRole('combobox', { name: 'Starting rarity' }),
    ).toBeDisabled()
    vi.mocked(mapSolarText).mockResolvedValueOnce({
      mapped: true,
      state: { ...magic, rarity: 'RARE' },
      issues: [],
    })
    fireEvent.click(screen.getByRole('button', { name: 'Check item text' }))
    await waitFor(() =>
      expect(
        screen.getByRole('combobox', { name: 'Starting rarity' }),
      ).toHaveValue('RARE'),
    )
  })
  it('cancels modal parsing on Escape, retains text, restores focus and discards the late result', async () => {
    await setup()
    const opener = screen.getByRole('button', { name: 'Import item text' })
    fireEvent.click(opener)
    let finish!: (value: Item) => void
    let signal: AbortSignal | undefined
    vi.mocked(parseItemText).mockImplementationOnce((_text, requestSignal) => {
      signal = requestSignal
      return new Promise((resolve) => {
        finish = resolve
      })
    })
    fireEvent.paste(screen.getByLabelText('Starting item text'), {
      clipboardData: { getData: () => 'unfinished original' },
    })
    fireEvent(
      screen.getByRole('dialog'),
      new Event('cancel', { cancelable: true }),
    )
    expect(signal?.aborted).toBe(true)
    expect(opener).toHaveFocus()
    await act(async () => finish(parsed()))
    expect(screen.getByLabelText('Starting item text')).toHaveValue(
      'unfinished original',
    )
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeDisabled()
    expect(mapSolarText).not.toHaveBeenCalled()
    fireEvent.click(opener)
    expect(screen.getByRole('dialog')).toBeVisible()
  })
  it.each(locales)(
    'keeps setup controls visible in %s without automatic focus or motion',
    async (locale) => {
      await setup()
      act(() => setLocale(locale))
      const copy = craftStartMessages[locale]
      expect(screen.getByRole('button', { name: copy.import })).toBeVisible()
      expect(
        screen.getByRole('combobox', { name: copy.typeLabel }),
      ).toBeVisible()
      vi.stubGlobal('matchMedia', () => ({ matches: true }))
      const animate = vi.fn()
      const previous = HTMLElement.prototype.animate
      HTMLElement.prototype.animate = animate
      try {
        const start = screen.getByRole('button', { name: copy.start })
        start.focus()
        fireEvent.click(start)
        expect(start).toHaveFocus()
        expect(screen.getByRole('region', { name: copy.tree })).toBeVisible()
        expect(
          screen.getByRole('combobox', { name: copy.typeLabel }),
        ).toBeVisible()
        expect(animate).not.toHaveBeenCalled()
        fireEvent.click(
          screen.getByRole('button', { name: new RegExp(copy.hide) }),
        )
        fireEvent.click(
          screen.getByRole('button', { name: new RegExp(copy.edit) }),
        )
        await act(async () => {})
        expect(screen.getByRole('button', { name: copy.start })).toHaveFocus()
      } finally {
        HTMLElement.prototype.animate = previous
      }
    },
  )
  it('synchronizes base text and commits the tree input without extra mapping or numeric evaluation', async () => {
    await setup()
    fireEvent.change(screen.getByLabelText('Starting equipment type'), {
      target: { value: 'Rings' },
    })
    await waitFor(() =>
      expect(screen.getByLabelText('Starting rarity')).toBeEnabled(),
    )
    expect(screen.getByLabelText('Starting item base')).toHaveValue('ring')
    expect(
      (screen.getByLabelText('Starting item text') as HTMLTextAreaElement)
        .value,
    ).toContain('Iron Ring')
    fireEvent.change(screen.getByLabelText('Target draft'), {
      target: { value: 'Spirit target' },
    })
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeEnabled(),
    )
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    expect(
      screen.getByRole('region', { name: 'Crafting tree preview' }),
    ).toHaveTextContent('Iron Ring')
    expect(screen.getByLabelText('Starting item text')).not.toBeVisible()
    expect(
      screen.getByRole('button', { name: /Hide settings/ }),
    ).toHaveAttribute('aria-expanded', 'true')
    fireEvent.click(screen.getByRole('button', { name: /Hide settings/ }))
    expect(
      screen.getByRole('button', { name: /Edit settings/ }),
    ).toHaveAttribute('aria-expanded', 'false')
    fireEvent.click(screen.getByRole('button', { name: /Edit settings/ }))
    expect(screen.getByLabelText('Target draft')).toHaveValue('Spirit target')
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    expect(
      screen.getAllByRole('region', { name: 'Crafting tree preview' }),
    ).toHaveLength(1)
    expect(mapSolarText).not.toHaveBeenCalled()
    expect(
      vi
        .mocked(fetch)
        .mock.calls.map((c) => String(c[0]))
        .some((u) => /recommend|explore|evaluate/.test(u)),
    ).toBe(false)
  })
  it('auto-selects verified pasted base and rejects unknown or unsupported pasted items', async () => {
    await setup()
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    const text = screen.getByLabelText('Starting item text')
    fireEvent.paste(text, {
      clipboardData: { getData: () => 'valid Solar copy' },
    })
    await waitFor(() => expect(mapSolarText).toHaveBeenCalled())
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeEnabled(),
    )
    expect(text).toHaveValue('valid Solar copy')
    vi.mocked(parseItemText).mockResolvedValueOnce(parsed('Unknown Amulet'))
    fireEvent.paste(text, {
      clipboardData: { getData: () => 'unknown original' },
    })
    await screen.findByText(/This item base is not supported/)
    expect(screen.getByLabelText('Starting item base')).toHaveValue('')
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeDisabled()
    expect(text).toHaveValue('unknown original')
    vi.mocked(parseItemText).mockResolvedValueOnce(parsed('Iron Ring', 'Rings'))
    vi.mocked(mapSolarText).mockResolvedValueOnce({
      mapped: false,
      state: null,
      issues: [{ lineNumber: 4, message: 'Unrecognized item modifier.' }],
    })
    fireEvent.paste(text, { clipboardData: { getData: () => 'copied ring' } })
    await screen.findByText(/Unrecognized item modifier/)
    expect(screen.getByLabelText('Starting item base')).toHaveValue('ring')
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeDisabled()
  })

  it('preserves a wand’s rune slots and retired desecration when rechecking after a reload', async () => {
    const retired = 'reveal:AbyssModWandUlamanPrefixBleedMagnitude'
    const wand = {
      ...initialFixture,
      modifiers: {
        [retired]: {
          ...initialFixture.modifiers.p!,
          id: retired,
          name: "Ulaman's",
          text: '(27-38)% increased Magnitude of Bleeding you inflict',
          requiredItemLevel: 65,
          stats: [{ id: 'display_reveal_value_0', min: 27, max: 38 }],
          tags: ['reveal_only', 'retired_1_0'],
        },
      },
      state: {
        ...initialFixture.state,
        baseItemId: 'Metadata/Items/Weapons/OneHandWeapons/Wands/FourWand13',
        implicits: [],
      },
    }
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input)
        if (url.includes('/registry'))
          return jsonResponse({
            workbenchBases: { solar: {}, dueling: {} },
            entries: [],
          })
        return jsonResponse(url.includes('base=dueling') ? wand : solar)
      }),
    )
    const view = await setup()
    const item = {
      ...concreteInitial(wand),
      rarity: 'RARE' as const,
      augmentSockets: 2,
      installedAugments: [
        { slotIndex: 0, augmentId: 'Perfect_Storm_Rune' },
        { slotIndex: 1, augmentId: 'Lesser_Storm_Rune' },
      ],
      explicits: [
        { modifierId: retired, values: { display_reveal_value_0: 30 } },
      ],
      desecrated: [
        {
          id: 'clipboard-10',
          side: 'PREFIX' as const,
          modifierId: retired,
          minimumModifierLevel: 40 as const,
          revealPool: 'ULAMAN' as const,
        },
      ],
      equipmentQuality: 0,
      observations: {
        socketCount: null,
        augmentEffects: [],
        grantedSkills: [{ name: 'Spellslinger', level: null }],
      },
    }
    vi.mocked(parseItemText).mockResolvedValueOnce(
      parsed('Dueling Wand', 'Wands'),
    )
    vi.mocked(mapSolarText).mockResolvedValueOnce({
      mapped: true,
      state: item,
      issues: [],
    })
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    fireEvent.paste(screen.getByLabelText('Starting item text'), {
      clipboardData: { getData: () => 'verified wand copy' },
    })
    await waitFor(() =>
      expect(mapSolarText).toHaveBeenCalledWith(
        'verified wand copy',
        expect.any(AbortSignal),
        wand.modifiers,
        wand.rulesetIdentity,
        undefined,
      ),
    )
    await waitFor(() =>
      expect(loadStart('support-test-start')?.item).toMatchObject({
        installedAugments: item.installedAugments,
        desecrated: item.desecrated,
        equipmentQuality: 0,
        observations: item.observations,
      }),
    )
    fireEvent.click(screen.getByRole('button', { name: 'Close' }))
    fireEvent.change(screen.getByRole('spinbutton', { name: 'Item level' }), {
      target: { value: '83' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    const text =
      screen.getByLabelText<HTMLTextAreaElement>('Starting item text')
    expect(text.value).toContain('Item Level: 83')
    expect(text.value).toContain('Quality: +0%')
    expect(text.value).toContain('Sockets: S S')
    expect(text.value).toContain(
      'Gain 12% of Damage as Extra Lightning Damage (rune)',
    )
    expect(text.value).toContain('Grants Skill: Spellslinger')
    expect(text.value).toContain(
      '30% increased Magnitude of Bleeding you inflict (desecrated)',
    )

    const edited = text.value.replace('Item Level: 83', 'Item Level: 84')
    fireEvent.change(text, { target: { value: edited } })
    view.unmount()
    const reloaded = await setup([], false)
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    expect(screen.getByLabelText('Starting item text')).toHaveValue(edited)
    const rechecked = { ...item, itemLevel: 84 }
    vi.mocked(parseItemText).mockResolvedValueOnce(
      parsed('Dueling Wand', 'Wands'),
    )
    vi.mocked(mapSolarText).mockResolvedValueOnce({
      mapped: true,
      state: rechecked,
      issues: [],
    })
    fireEvent.click(screen.getByRole('button', { name: 'Check item text' }))
    await waitFor(() =>
      expect(mapSolarText).toHaveBeenLastCalledWith(
        edited,
        expect.any(AbortSignal),
        wand.modifiers,
        wand.rulesetIdentity,
        { ...item, itemLevel: 83 },
      ),
    )
    await waitFor(() =>
      expect(loadStart('support-test-start')?.item).toMatchObject(rechecked),
    )
    reloaded.unmount()
    await setup()
    const preview = within(
      screen.getByRole('region', { name: 'Starting item preview' }),
    )
    expect(preview.getByText('Grants Skill: Spellslinger')).toBeVisible()
    expect(
      preview.getByText('Gain 12% of Damage as Extra Lightning Damage'),
    ).toBeVisible()
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    const submitted = vi.mocked(MethodSearch).mock.lastCall?.[0].request
    expect(submitted?.start.item).toMatchObject({
      itemLevel: 84,
      augmentSockets: 2,
      installedAugments: item.installedAugments,
      desecrated: item.desecrated,
      explicits: item.explicits,
      equipmentQuality: 0,
    })
    expect(submitted?.start.item).not.toHaveProperty('observations')
  })
  it('labels a plain pasted option only after successful catalog mapping', async () => {
    await setup()
    const source = {
      number: 7,
      section: 2,
      kind: 'CONTENT' as const,
      raw: '+17 to maximum Life',
    }
    const parsedItem = {
      ...parsed(),
      modifiers: [
        {
          text: source.raw,
          source,
          type: 'EXPLICIT' as const,
          metadata: null,
          affixName: null,
          affix: null,
          tier: null,
        },
      ],
    }
    vi.mocked(parseItemText).mockResolvedValue(parsedItem)
    vi.mocked(mapSolarText).mockResolvedValueOnce({
      mapped: false,
      state: null,
      issues: [],
    })
    vi.mocked(mapSolarText).mockResolvedValueOnce({
      mapped: true,
      state: {
        ...concreteInitial(solar),
        rarity: 'MAGIC',
        explicits: [{ modifierId: 'p', values: { life: 17 } }],
      },
      issues: [],
    })
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    const input = screen.getByLabelText('Starting item text')
    const preview = screen.getByRole('region', {
      name: 'Starting item preview',
    })
    fireEvent.paste(input, { clipboardData: { getData: () => 'unknown item' } })
    expect(await within(preview).findByText(source.raw)).toBeVisible()
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeDisabled(),
    )
    expect(preview.querySelector('.item-card__affix')).toBeNull()
    fireEvent.paste(input, {
      clipboardData: { getData: () => 'verified item' },
    })
    expect(await within(preview).findByTitle('Prefix')).toHaveTextContent(
      'P T1',
    )
    expect(within(preview).getByText(source.raw)).toBeVisible()
  })
  it('keeps a late validation response from replacing a newly selected base', async () => {
    await setup()
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    let resolve!: (item: Item) => void
    vi.mocked(parseItemText).mockImplementationOnce(
      () =>
        new Promise((r) => {
          resolve = r
        }),
    )
    fireEvent.paste(screen.getByLabelText('Starting item text'), {
      clipboardData: { getData: () => 'old pasted text' },
    })
    fireEvent.change(screen.getByLabelText('Starting equipment type'), {
      target: { value: 'Rings' },
    })
    await waitFor(() =>
      expect(screen.getByLabelText('Starting rarity')).toBeEnabled(),
    )
    resolve(parsed())
    await waitFor(() =>
      expect(screen.getByLabelText('Starting item base')).toHaveValue('ring'),
    )
    expect(
      (screen.getByLabelText('Starting item text') as HTMLTextAreaElement)
        .value,
    ).toContain('Iron Ring')
  })
  it('creates a non-Solar equipment modifier and retains it through start and edit', async () => {
    await setup()
    fireEvent.change(screen.getByLabelText('Starting equipment type'), {
      target: { value: 'Rings' },
    })
    await waitFor(() =>
      expect(screen.getByLabelText('Starting rarity')).toBeEnabled(),
    )
    fireEvent.change(
      screen.getByRole('combobox', { name: 'Starting rarity' }),
      { target: { value: 'MAGIC' } },
    )
    chooseLifeGroup()
    expect(
      screen.getByRole('region', { name: 'Starting item preview' }),
    ).toHaveTextContent('+10 to maximum Life')
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    vi.mocked(parseItemText).mockResolvedValueOnce(parsed('Iron Ring', 'Rings'))
    fireEvent.click(screen.getByRole('button', { name: 'Check item text' }))
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeEnabled(),
    )
    expect(mapSolarText).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Close' }))
    expect(
      screen.getByRole('region', { name: 'Starting item preview' }),
    ).toHaveTextContent('+10 to maximum Life')
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    expect(
      screen.getByRole('region', { name: 'Crafting tree preview' }),
    ).toHaveTextContent('Iron Ring')
    expect(
      screen.getByRole('button', { name: /Hide settings/ }),
    ).toHaveAttribute('aria-expanded', 'true')
    fireEvent.click(screen.getByRole('button', { name: /Hide settings/ }))
    expect(
      screen.getByRole('button', { name: /Edit settings/ }),
    ).toHaveAttribute('aria-expanded', 'false')
    fireEvent.click(screen.getByRole('button', { name: /Edit settings/ }))
    expect(
      screen.getByRole('spinbutton', { name: /Value.*maximum Life/ }),
    ).toHaveValue(10)
  })
  it('accepts the exact Amulet alias for verified pasted Solar text', async () => {
    await setup()
    fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
    vi.mocked(parseItemText).mockResolvedValueOnce(
      parsed('Solar Amulet', 'Amulet'),
    )
    fireEvent.paste(screen.getByLabelText('Starting item text'), {
      clipboardData: { getData: () => 'singular class copy' },
    })
    await waitFor(() => expect(mapSolarText).toHaveBeenCalled())
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeEnabled(),
    )
    expect(screen.getByLabelText('Starting item base')).toHaveValue('solar')
  })
  it('adds and removes catalog modifiers, blocks invalid rolls and preserves the started root', async () => {
    await setup()
    fireEvent.change(
      screen.getByRole('combobox', { name: 'Starting rarity' }),
      { target: { value: 'RARE' } },
    )
    chooseLifeGroup()
    const preview = screen.getByRole('region', {
      name: 'Starting item preview',
    })
    expect(preview).toHaveTextContent('+10 to maximum Life')
    fireEvent.change(
      screen.getByRole('spinbutton', { name: /Value.*maximum Life/ }),
      {
        target: { value: '21' },
      },
    )
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeDisabled()
    fireEvent.change(
      screen.getByRole('spinbutton', { name: /Value.*maximum Life/ }),
      {
        target: { value: '18' },
      },
    )
    expect(preview).toHaveTextContent('+18 to maximum Life')
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    expect(
      screen.getByRole('button', { name: /Hide settings/ }),
    ).toHaveAttribute('aria-expanded', 'true')
    fireEvent.click(screen.getByRole('button', { name: /Hide settings/ }))
    expect(
      screen.getByRole('button', { name: /Edit settings/ }),
    ).toHaveAttribute('aria-expanded', 'false')
    fireEvent.click(screen.getByRole('button', { name: /Edit settings/ }))
    fireEvent.click(
      screen.getByRole('button', { name: 'Remove starting modifier 1' }),
    )
    expect(
      screen.queryByRole('region', { name: 'Crafting tree preview' }),
    ).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    expect(
      screen.getByRole('region', { name: 'Crafting tree preview' }),
    ).not.toHaveTextContent('maximum Life')
  })
})

it('resets only the start immediately, preserves base and level, and reloads the cleared item', async () => {
  await setup()
  fireEvent.change(screen.getByLabelText('Starting equipment type'), {
    target: { value: 'Rings' },
  })
  await waitFor(() =>
    expect(screen.getByLabelText('Starting rarity')).toBeEnabled(),
  )
  fireEvent.change(screen.getByLabelText('Starting rarity'), {
    target: { value: 'MAGIC' },
  })
  chooseLifeGroup()
  const goal = emptyGoal({ baseItemId: ring.state.baseItemId }, 'test-catalog')
  goal.general.rarities = ['RARE']
  saveSupport('support-test-flat-goal', goal)
  const level = (screen.getByLabelText('Item level') as HTMLInputElement).value
  fireEvent.change(screen.getByLabelText('Target draft'), {
    target: { value: 'untouched' },
  })
  fireEvent.click(screen.getByRole('button', { name: 'Reset starting item' }))
  expect(screen.getByLabelText('Starting rarity')).toHaveValue('NORMAL')
  expect(screen.getByLabelText('Starting item base')).toHaveValue('ring')
  expect(screen.getByLabelText('Item level')).toHaveValue(Number(level))
  expect(screen.getByLabelText('Target draft')).toHaveValue('untouched')
  expect(readSupport('support-test-flat-goal', validGoal)).toEqual(goal)
  const saved = JSON.parse(
    localStorage.getItem('hephaistos.support.v2:[null,"support-test-start"]')!,
  ).data
  expect(saved.item.explicits).toEqual([])
  expect(saved.searchRequest).toBeNull()
  cleanup()
  await setup()
  expect(screen.getByLabelText('Starting rarity')).toHaveValue('NORMAL')
  expect(screen.getByLabelText('Starting item base')).toHaveValue('ring')
})

it('goal reset immediately invalidates the committed calculation while preserving the starting item', async () => {
  await setup()
  fireEvent.change(screen.getByLabelText('Starting rarity'), {
    target: { value: 'MAGIC' },
  })
  chooseLifeGroup()
  fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
  fireEvent(window, new Event('pagehide'))
  const before = JSON.parse(
    localStorage.getItem('hephaistos.support.v2:[null,"support-test-start"]')!,
  ).data.item
  expect(screen.getByRole('button', { name: /Hide settings/ })).toHaveAttribute(
    'aria-expanded',
    'true',
  )
  fireEvent.click(screen.getByRole('button', { name: /Hide settings/ }))
  expect(screen.getByRole('button', { name: /Edit settings/ })).toHaveAttribute(
    'aria-expanded',
    'false',
  )
  fireEvent.click(screen.getByRole('button', { name: /Edit settings/ }))
  fireEvent.click(screen.getByRole('button', { name: 'Reset goal' }))
  const saved = JSON.parse(
    localStorage.getItem('hephaistos.support.v2:[null,"support-test-start"]')!,
  ).data
  expect(saved.searchRequest).toBeNull()
  expect(saved.started).toBe(false)
  expect(saved.item).toEqual(before)
  expect(
    screen.queryByRole('region', { name: 'Crafting tree preview' }),
  ).not.toBeInTheDocument()
})

const reloadLabel = 'Refresh catalog'
function restoredRulesDraft() {
  saveSupport('support-test-start', {
    base: 'solar',
    text: 'previous item text',
    item: concreteInitial(solar),
    rulesetIdentity: solar.rulesetIdentity,
    abstractQuality40: false,
    abstractQuality: 0,
    editing: true,
    started: false,
    levelEdited: false,
    searchRequest: null,
  })
  saveSupport('run', {
    request: 'previous-saved-request',
    job: '11111111-1111-4111-8111-111111111111',
    selected: 0,
    cycles: 100,
    route: [],
  })
  return localStorage.getItem('hephaistos.support.v2:[null,"run"]')
}
function recoveryFetch(failCatalog: () => boolean = () => false) {
  const snapshotId = 'refreshed-solar'
  const current = {
    ...solar,
    rulesetIdentity: 'current-rules',
    metadata: { ...solar.metadata, snapshotId },
    state: { ...solar.state, snapshotId },
  }
  const calls: string[] = []
  vi.mocked(loadProvenance).mockResolvedValue({
    ...requestFixture().start.provenance,
    rulesetIdentity: current.rulesetIdentity,
  })
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      calls.push(url)
      if (url.includes('/registry')) {
        expect(init?.cache).toBe('no-store')
        return jsonResponse({ workbenchBases: { solar: {} }, entries: [] })
      }
      if (url.includes('/catalog?')) {
        expect(init?.cache).toBe('no-store')
        if (failCatalog()) return new Response('{}', { status: 503 })
        const q = new URL(url, 'http://localhost').searchParams
        const response = jsonResponse({
          version: 1,
          catalogVersion: 'test-catalog',
          context: {
            snapshotId: q.get('snapshotId'),
            baseItemId: q.get('baseItemId'),
            itemLevel: Number(q.get('itemLevel')),
          },
          groupTypes: [],
          stats: [],
          issues: [],
        })
        response.headers.set('X-Crafting-Ruleset', current.rulesetIdentity)
        return response
      }
      expect(init?.cache).toBe('no-store')
      const response = jsonResponse(current)
      response.headers.set('X-Crafting-Ruleset', current.rulesetIdentity)
      return response
    }),
  )
  return { calls, current }
}
it.each(['restored draft', 'cached inventory'])(
  'reloads the catalog and starts with current provenance from a %s without deleting old results',
  async (mode) => {
    const record = restoredRulesDraft()
    const { calls, current } = recoveryFetch()
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    if (mode === 'cached inventory') {
      client.setQueryData(startInventoryQuery.queryKey, {
        generation: '11111111-1111-4111-8111-111111111111',
        bases: [['solar', 'Amulets', 'Solar Amulet']],
      })
      client.setQueryData(
        startInitialQuery('solar', '11111111-1111-4111-8111-111111111111')
          .queryKey,
        solar,
      )
    }
    render(
      <QueryClientProvider client={client}>
        <CraftStart active />
      </QueryClientProvider>,
    )
    await screen.findByRole('button', { name: reloadLabel })
    await waitFor(() =>
      expect(screen.getByRole('button', { name: reloadLabel })).toBeEnabled(),
    )
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeDisabled()
    if (mode === 'cached inventory') expect(calls).toEqual([])
    fireEvent.click(screen.getByRole('button', { name: reloadLabel }))
    await waitFor(() =>
      expect(screen.getByRole('button', { name: reloadLabel })).toBeEnabled(),
    )
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeDisabled()
    expect(screen.getByLabelText('Starting item text')).toHaveValue(
      'previous item text',
    )
    fireEvent.click(screen.getByRole('button', { name: 'Reset starting item' }))
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeEnabled(),
    )
    expect(calls.some((url) => url.includes('/registry'))).toBe(true)
    expect(calls.some((url) => url.includes('/catalog?'))).toBe(true)
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    const created = vi.mocked(MethodSearch).mock.lastCall![0].request
    expect(created.start.provenance.rulesetIdentity).toBe(
      current.rulesetIdentity,
    )
    expect(created.start.item.snapshotId).toBe(current.state.snapshotId)
    expect(created.start.item.explicits).toEqual([])
    expect(localStorage.getItem('hephaistos.support.v2:[null,"run"]')).toBe(
      record,
    )
  },
)
it('preserves the stale draft and saved result on catalog failure and recovers on retry', async () => {
  const record = restoredRulesDraft()
  let failed = true
  recoveryFetch(() => failed)
  render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <CraftStart active />
    </QueryClientProvider>,
  )
  const reload = await screen.findByRole('button', { name: reloadLabel })
  await waitFor(() => expect(reload).toBeEnabled())
  fireEvent.click(reload)
  await waitFor(() => expect(reload).toBeEnabled())
  expect(screen.getByRole('button', { name: 'Start Crafting' })).toBeDisabled()
  expect(screen.getByLabelText('Starting item text')).toHaveValue(
    'previous item text',
  )
  expect(localStorage.getItem('hephaistos.support.v2:[null,"run"]')).toBe(
    record,
  )
  failed = false
  fireEvent.click(reload)
  await waitFor(() => expect(reload).toBeEnabled())
  expect(screen.getByRole('button', { name: 'Start Crafting' })).toBeDisabled()
  fireEvent.click(screen.getByRole('button', { name: 'Reset starting item' }))
  await waitFor(() =>
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeEnabled(),
  )
  expect(localStorage.getItem('hephaistos.support.v2:[null,"run"]')).toBe(
    record,
  )
})
it('rejects a mixed ruleset bootstrap without relabeling the old item', async () => {
  const record = restoredRulesDraft()
  recoveryFetch()
  vi.mocked(loadProvenance).mockResolvedValue({
    ...requestFixture().start.provenance,
    rulesetIdentity: 'another-ruleset',
  })
  render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <CraftStart active />
    </QueryClientProvider>,
  )
  const reload = await screen.findByRole('button', { name: reloadLabel })
  await waitFor(() => expect(reload).toBeEnabled())
  fireEvent.click(reload)
  await waitFor(() => expect(reload).toBeEnabled())
  expect(screen.getByRole('button', { name: 'Start Crafting' })).toBeDisabled()
  expect(screen.getByLabelText('Starting item text')).toHaveValue(
    'previous item text',
  )
  expect(localStorage.getItem('hephaistos.support.v2:[null,"run"]')).toBe(
    record,
  )
})

it.each([
  { compatible: true, switchTabs: false, runePatch: false },
  { compatible: false, switchTabs: false, runePatch: false },
  { compatible: true, switchTabs: true, runePatch: false },
  { compatible: true, switchTabs: false, runePatch: true },
])(
  'refreshes an unverified saved draft only when its original item is compatible (%s)',
  async ({ compatible, switchTabs, runePatch }) => {
    const augmentStrength = 'augment-strength'
    const augmentStrengthStat = 'local_socketed_items_effect_+%'
    const current = {
      ...initialFixture,
      rulesetIdentity: 'current-rules',
      metadata: { ...initialFixture.metadata, snapshotId: 'current-wand' },
      state: {
        ...initialFixture.state,
        snapshotId: 'current-wand',
        baseItemId: 'Metadata/Items/Weapons/OneHandWeapons/Wands/FourWand13',
        implicits: [],
      },
      modifiers: {
        ...initialFixture.modifiers,
        [augmentStrength]: {
          ...initialFixture.modifiers.s!,
          id: augmentStrength,
          text: '30% increased effect of Socketed Augment Items',
          stats: [{ id: augmentStrengthStat, min: 30, max: 30 }],
        },
      },
    }
    const slot = {
      id: 'original-slot',
      side: 'PREFIX' as const,
      modifierId: null,
      minimumModifierLevel: 40 as const,
      revealPool: 'ULAMAN',
    }
    const runeHeader = '{ Rune Modifier }'
    const originalUnidentified = '4% increased Damage while stationary'
    const unidentified = '5% increased Damage while stationary'
    const rebased = {
      ...concreteInitial(current),
      rarity: 'RARE' as const,
      augmentSockets: 2,
      installedAugments: [
        ...(runePatch
          ? [{ slotIndex: 0, augmentId: 'Perfect_Robust_Rune' }]
          : []),
        {
          slotIndex: 1,
          augmentId: runePatch ? 'Lesser_Desert_Rune' : 'Lesser_Storm_Rune',
        },
      ],
      ...(runePatch
        ? {
            observations: {
              socketCount: null,
              augmentEffects: [`${runeHeader}\n${originalUnidentified}`],
              grantedSkills: [],
            },
            explicits: [
              {
                modifierId: augmentStrength,
                values: { [augmentStrengthStat]: 30 },
              },
            ],
          }
        : {}),
      equipmentQuality: 0,
      desecrated: [slot],
    }
    const oldSource = {
      item: { ...rebased, snapshotId: 'previous-wand' },
      rulesetIdentity: 'previous-rules',
    }
    const oldEffect = 'Gain 7% of Damage as Extra Fire Damage'
    const currentEffect = oldEffect.replace('7%', '15%')
    const text = runePatch
      ? `Item Class: Wands\nRarity: Rare\nEdited Wand\nDueling Wand\n--------\nItem Level: 84\n--------\nSockets: S S\n--------\n${runeHeader}\n+19 to Strength\n${unidentified}\n${oldEffect}\n--------\nGrants Skill: Spellslinger\nDesecrated Prefix (Minimum Modifier Level: 40) (Reveal Pool: ULAMAN)`
      : 'Edited text that must stay exactly as entered'
    if (runePatch) {
      localStorage.setItem('hephaistos.workbench.bonded.v1', 'false')
      vi.mocked(parseItemText).mockImplementation(async (input) => {
        const rawLines = input.split('\n')
        const header = rawLines.indexOf(runeHeader)
        return {
          ...parsed('Dueling Wand', 'Wands'),
          text: { originalText: input, lines: [] },
          modifiers: [header + 1, header + 2, header + 3].map((index) => ({
            text: rawLines[index]!,
            type: 'RUNE',
            source: {
              number: index + 1,
              raw: rawLines[index]!,
              kind: 'CONTENT',
              section: 3,
            },
            metadata: {
              number: header + 1,
              raw: runeHeader,
              kind: 'CONTENT',
              section: 3,
            },
            affix: null,
            tier: null,
            affixName: null,
          })),
        }
      })
    }
    saveSupport('support-test-start', {
      base: 'dueling',
      text,
      item: null,
      rulesetIdentity: null,
      textEditSource: oldSource,
      abstractQuality40: false,
      editing: true,
      started: false,
      levelEdited: false,
      searchRequest: null,
    })
    const check = vi.fn()
    let firstResponse: (() => void) | undefined
    let firstSignal: AbortSignal | null | undefined
    vi.mocked(loadProvenance).mockResolvedValue({
      ...requestFixture().start.provenance,
      rulesetIdentity: current.rulesetIdentity,
    })
    const reply = (body: unknown) => {
      const response = jsonResponse(body)
      response.headers.set('X-Crafting-Ruleset', current.rulesetIdentity)
      return response
    }
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input)
        if (url.includes('/registry'))
          return reply({ workbenchBases: { dueling: {} }, entries: [] })
        if (url.includes('/catalog?'))
          return reply({
            catalogVersion: 'test-catalog',
            context: {
              snapshotId: rebased.snapshotId,
              baseItemId: rebased.baseItemId,
              itemLevel: rebased.itemLevel,
            },
          })
        if (!url.endsWith('/session-compatibility')) return reply(current)
        check(
          new Headers(init?.headers).get('X-Crafting-Ruleset'),
          JSON.parse(String(init?.body)),
        )
        if (switchTabs && check.mock.calls.length === 1) {
          firstSignal = init?.signal
          await new Promise<void>((resolve) => {
            firstResponse = resolve
          })
        }
        return reply({
          compatible,
          sameRules: false,
          compatibilityId: compatible ? 'wand-rules' : null,
          baseCompatibilityId: compatible ? 'wand-rules' : null,
          state: compatible ? rebased : null,
          reasons: compatible ? [] : ['INVALID_STATE'],
          abyss:
            compatible && !runePatch
              ? {
                  item: { ...rebased, desecrated: [] },
                  slots: [{ ...slot, modifier: null, desecrated: true }],
                  offer: null,
                }
              : null,
        })
      }),
    )
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    const screenAt = (active: boolean) => (
      <QueryClientProvider client={client}>
        <CraftStart active={active} />
      </QueryClientProvider>
    )
    const view = render(screenAt(true))
    async function openEditor() {
      fireEvent.click(screen.getByRole('button', { name: 'Import item text' }))
      return within(
        await screen.findByRole('dialog', { name: 'Import item text' }),
      )
    }
    let dialog = await openEditor()
    const refresh = await dialog.findByRole('button', { name: reloadLabel })
    await waitFor(() => expect(refresh).toBeEnabled())
    fireEvent.click(refresh)
    await waitFor(() =>
      expect(check).toHaveBeenCalledWith(current.rulesetIdentity, {
        state: oldSource.item,
      }),
    )
    if (switchTabs) {
      expect(refresh).toBeDisabled()
      view.rerender(screenAt(false))
      expect(firstSignal?.aborted).toBe(true)
      view.rerender(screenAt(true))
      dialog = await openEditor()
      const retry = dialog.getByRole('button', { name: reloadLabel })
      expect(retry).toBeEnabled()
      expect(
        dialog.getByRole('button', { name: 'Check item text' }),
      ).toBeEnabled()
      await act(async () => firstResponse?.())
      expect(loadStart('support-test-start')?.textEditSource).toEqual(oldSource)
      fireEvent.click(retry)
    }
    if (!compatible) {
      await waitFor(() => expect(refresh).toBeEnabled())
      expect(loadStart('support-test-start')?.textEditSource).toEqual(oldSource)
      expect(dialog.getByLabelText('Starting item text')).toHaveValue(text)
      expect(mapSolarText).not.toHaveBeenCalled()
      return
    }
    await waitFor(() =>
      expect(loadStart('support-test-start')).toMatchObject({
        text,
        item: null,
        rulesetIdentity: null,
        textEditSource: {
          item: rebased,
          rulesetIdentity: current.rulesetIdentity,
        },
      }),
    )
    expect(dialog.getByLabelText('Starting item text')).toHaveValue(text)
    const submitted = runePatch ? text.replace(oldEffect, currentEffect) : text
    if (runePatch) {
      expect(await dialog.findByText(oldEffect)).toBeVisible()
      expect(dialog.getByText(`${currentEffect} (rune)`)).toBeVisible()
      expect(dialog.queryByText(unidentified)).not.toBeInTheDocument()
      expect(
        dialog.queryByText('+100 to Armour (rune)'),
      ).not.toBeInTheDocument()
      view.unmount()
      render(screenAt(true))
      dialog = await openEditor()
      expect(dialog.getByLabelText('Starting item text')).toHaveValue(text)
      fireEvent.click(
        await dialog.findByRole('button', { name: 'Use current rune effects' }),
      )
      expect(dialog.getByLabelText('Starting item text')).toHaveValue(submitted)
    }
    if (!runePatch)
      vi.mocked(parseItemText).mockResolvedValueOnce(
        parsed('Dueling Wand', 'Wands'),
      )
    vi.mocked(mapSolarText).mockResolvedValueOnce({
      mapped: true,
      state: { ...rebased, itemLevel: 84 },
      issues: [],
    })
    fireEvent.click(dialog.getByRole('button', { name: 'Check item text' }))
    await waitFor(() =>
      expect(mapSolarText).toHaveBeenCalledWith(
        submitted,
        expect.any(AbortSignal),
        current.modifiers,
        current.rulesetIdentity,
        rebased,
      ),
    )
    await waitFor(() =>
      expect(loadStart('support-test-start')?.item).toMatchObject({
        ...rebased,
        itemLevel: 84,
      }),
    )
  },
)

it('allows exactly one explicit fracture and prevents rarity loss until it is switched off', async () => {
  await setup()
  const rarity = screen.getByLabelText('Starting rarity')
  fireEvent.change(rarity, { target: { value: 'RARE' } })
  chooseLifeGroup()
  const lock = screen.getByRole('button', { name: /Fractured:/ })
  fireEvent.click(lock)
  expect(lock).toHaveAttribute('aria-pressed', 'true')
  const preview = screen.getByRole('region', { name: 'Starting item preview' })
  expect(
    preview.querySelector('[data-fractured] .item-card__affix'),
  ).toHaveTextContent('P T1')
  expect(
    preview.querySelector('.item-card__line--implicit .item-card__affix'),
  ).toBeNull()
  expect(within(rarity).getByRole('option', { name: 'Magic' })).toBeDisabled()
  fireEvent.change(rarity, { target: { value: 'MAGIC' } })
  expect(rarity).toHaveValue('RARE')
  expect(lock).toHaveAttribute('aria-pressed', 'true')
  fireEvent.click(lock)
  expect(within(rarity).getByRole('option', { name: 'Magic' })).toBeEnabled()
  fireEvent.change(rarity, { target: { value: 'MAGIC' } })
  expect(lock).toBeDisabled()
})

it('loads only the chosen catalog with a full registry and reuses it when switching back', async () => {
  const calls: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      calls.push(url)
      if (url.includes('/registry'))
        return jsonResponse({
          workbenchBases: Object.fromEntries(
            startBases.map((base) => [base[0], {}]),
          ),
          entries: [],
        })
      if (url.includes('base=ring')) return jsonResponse(ring)
      if (url.includes('/crafting/initial?')) return jsonResponse(solar)
      throw new Error('Unselected catalog was requested: ' + url)
    }),
  )
  await setup()
  expect(calls.filter((url) => url.includes('/initial?'))).toHaveLength(1)
  expect(
    screen.getByLabelText('Starting equipment type').querySelectorAll('option')
      .length,
  ).toBeGreaterThan(10)
  fireEvent.change(screen.getByLabelText('Starting equipment type'), {
    target: { value: 'Rings' },
  })
  await waitFor(() =>
    expect(screen.getByLabelText('Starting rarity')).toBeEnabled(),
  )
  expect(calls.filter((url) => url.includes('/initial?'))).toHaveLength(2)
  fireEvent.change(screen.getByLabelText('Starting equipment type'), {
    target: { value: 'Amulets' },
  })
  await waitFor(() =>
    expect(screen.getByLabelText('Starting rarity')).toBeEnabled(),
  )
  expect(calls.filter((url) => url.includes('/initial?'))).toHaveLength(2)
  expect(screen.queryByRole('alert')).not.toBeInTheDocument()
})

it('keeps the base list usable after a selected catalog fails and retries only on request', async () => {
  let failRing = true
  const fetcher = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input)
    if (url.includes('/registry'))
      return jsonResponse({
        workbenchBases: { solar: {}, ring: {} },
        entries: [],
      })
    return url.includes('base=ring') && failRing
      ? new Response('', { status: 429 })
      : jsonResponse(url.includes('base=ring') ? ring : solar)
  })
  vi.stubGlobal('fetch', fetcher)
  await setup()
  fireEvent.change(screen.getByLabelText('Starting equipment type'), {
    target: { value: 'Rings' },
  })
  await screen.findByRole('alert')
  expect(screen.getByLabelText('Starting equipment type')).toHaveValue('Rings')
  expect(screen.getByRole('button', { name: 'Start Crafting' })).toBeDisabled()
  const count = fetcher.mock.calls.length
  fireEvent(window, new Event('focus'))
  expect(fetcher).toHaveBeenCalledTimes(count)
  failRing = false
  fireEvent.click(within(screen.getByRole('alert')).getByRole('button'))
  await waitFor(() =>
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeEnabled(),
  )
  expect(fetcher).toHaveBeenCalledTimes(count + 1)
})

it('sends the chosen catalyst only with Quality 40 and clears the choice when switching bases', async () => {
  const receive = vi.fn(({ request }: { request: CreateRequest }) => (
    <output>{request.qualityCatalyst}</output>
  ))
  render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <CraftStart active results={receive} />
    </QueryClientProvider>,
  )
  const toggle = await screen.findByRole('button', { name: 'Quality 40' })
  await waitFor(() => expect(toggle).toBeEnabled())
  fireEvent.click(toggle)
  fireEvent.change(screen.getByRole('combobox', { name: 'Catalyst' }), {
    target: { value: 'Flesh_Catalyst' },
  })
  const start = screen.getByRole('button', { name: 'Start Crafting' })
  await waitFor(() => expect(start).toBeEnabled())
  fireEvent.click(start)
  await waitFor(() => expect(receive).toHaveBeenCalled())
  const request = receive.mock.lastCall![0].request
  expect(request.goal.groups).toMatchObject([
    { type: 'AND', disabled: true, entries: [] },
  ])
  expect(request).toMatchObject({
    qualityCatalyst: 'Flesh_Catalyst',
    goal: { general: { quality: 40 } },
  })
  fireEvent.change(screen.getByLabelText('Starting equipment type'), {
    target: { value: 'Rings' },
  })
  await waitFor(() =>
    expect(screen.getByLabelText('Starting item base')).toHaveValue('ring'),
  )
  expect(
    await screen.findByRole('button', { name: 'Quality 40' }),
  ).toHaveAttribute('aria-pressed', 'false')
  expect(screen.queryByRole('combobox', { name: 'Catalyst' })).toBeNull()
  fireEvent.change(screen.getByLabelText('Starting equipment type'), {
    target: { value: 'Amulets' },
  })
  await waitFor(() =>
    expect(screen.getByRole('button', { name: 'Quality 40' })).toBeEnabled(),
  )
  fireEvent.click(screen.getByRole('button', { name: 'Quality 40' }))
  expect(screen.getByRole('combobox', { name: 'Catalyst' })).toHaveDisplayValue(
    'Any catalyst',
  )
  await waitFor(() => expect(start).toBeEnabled())
  fireEvent.click(start)
  await waitFor(() =>
    expect(receive.mock.lastCall![0].request.clientRequestId).not.toBe(
      request.clientRequestId,
    ),
  )
  expect(receive.mock.lastCall![0].request.goal.general.quality).toBe(40)
  expect(receive.mock.lastCall![0].request).not.toHaveProperty(
    'qualityCatalyst',
  )
})

it.each([
  { quality: 0, rune: false },
  { quality: 0, rune: true },
  { quality: 50, rune: true },
])(
  'posts a quality $quality hammer with rune equipped: $rune',
  async ({ quality, rune }) => {
    const base = 'fortified-hammer'
    const implicits = [
      {
        modifierId: hammerCatalog.base.implicitModifierId,
        values: { 'slam_skill_jagged_ground_chance_%': 25 },
        fractured: false,
      },
    ]
    const hammer = {
      ...solar,
      metadata: hammerCatalog.metadata,
      modifiers: Object.fromEntries(
        hammerCatalog.modifiers.map((modifier) => [modifier.id, modifier]),
      ),
      state: {
        ...solar.state,
        snapshotId: hammerCatalog.metadata.snapshotId,
        baseItemId: hammerCatalog.base.id,
        implicits,
      },
    }
    const fixture = requestFixture()
    const item: CreateRequest['start']['item'] = {
      ...fixture.start.item,
      snapshotId: hammer.state.snapshotId,
      baseItemId: hammer.state.baseItemId,
      implicits,
      explicits: [],
      rarity: 'RARE' as const,
      augmentSockets: 1,
      equipmentQuality: quality,
      qualityInfused: quality === 50,
      installedAugments: rune
        ? [{ slotIndex: 0, augmentId: 'Legacy_of_Serles_Grit' }]
        : [],
    }
    const goal = testRouteGoal(emptyGoal(item, 'test-catalog'), true)
    goal.general.quality = 50
    const request = createCraftingRequest(item, goal, {
      ...fixture.start.provenance,
      rulesetIdentity: solar.rulesetIdentity,
    })
    saveSupport('support-test-start', {
      base,
      text: 'Fortified Hammer',
      item,
      rulesetIdentity: solar.rulesetIdentity,
      abstractQuality40: false,
      editing: true,
      started: false,
      levelEdited: false,
      testQualityChoice: '',
      searchRequest: request,
    })

    const posted = vi.fn()
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input)
        if (url.includes('/registry'))
          return jsonResponse({ workbenchBases: { [base]: {} }, entries: [] })
        if (url.endsWith('/goal-filters/routes')) {
          posted(init?.method, JSON.parse(String(init?.body)))
          return new Response(
            JSON.stringify({
              routes: [],
              cards: [],
              states: [],
              complete: true,
            }),
            {
              headers: {
                'Content-Type': 'application/json',
                'X-Crafting-Ruleset': solar.rulesetIdentity,
              },
            },
          )
        }
        return jsonResponse(hammer)
      }),
    )
    const { AcquisitionRouteResults: Results } = await vi.importActual<
      typeof import('../method-search/AcquisitionRouteResults')
    >('../method-search/AcquisitionRouteResults')
    const openStart = () =>
      render(
        <QueryClientProvider
          client={
            new QueryClient({ defaultOptions: { queries: { retry: false } } })
          }
        >
          <CraftStart active results={Results} />
        </QueryClientProvider>,
      )
    // Wait for inventory, base details and provenance to settle after each mount.
    async function readyStart() {
      const button = await screen.findByRole('button', {
        name: 'Start Crafting',
      })
      await waitFor(() => expect(button).toBeEnabled(), { timeout: 10000 })
      return button
    }
    const opened = openStart()
    let start = await readyStart()
    if (rune) {
      fireEvent(window, new Event('pagehide'))
      opened.unmount()
      openStart()
      start = await readyStart()
    }
    expect(
      screen.getByText('25% chance for Slam Skills to create Jagged Ground'),
    ).toBeVisible()
    expect(screen.queryByText(/chance to Daze on Hit/i)).not.toBeInTheDocument()
    if (rune) {
      expect(
        screen.getAllByText(/Maximum Quality is 40%/i).length,
      ).toBeGreaterThan(0)
    }
    fireEvent.click(start)
    await waitFor(() =>
      expect(posted).toHaveBeenCalledWith(
        'POST',
        expect.objectContaining({
          item: expect.objectContaining({
            baseItemId: item.baseItemId,
            equipmentQuality: quality,
            qualityInfused: quality === 50,
            installedAugments: item.installedAugments,
          }),
          goal: expect.objectContaining({
            general: expect.objectContaining({ quality: 50 }),
          }),
        }),
      ),
    )
    if (rune)
      expect(() =>
        createPathSearchRequest(item, request.goal, request.start.provenance),
      ).toThrow()
  },
  30000,
)

it('keeps the restored quality route through an unfinished catalog snapshot and invalidates it on explicit edit', async () => {
  restoringSnapshot.pending = true
  const item = concreteInitial(solar)
  const request = createPathSearchRequest(
    item,
    testRouteGoal(emptyGoal(item, 'test-catalog'), true),
    {
      ...requestFixture().start.provenance,
      rulesetIdentity: solar.rulesetIdentity,
    },
  )
  request.qualityCatalyst = 'Eshs_Catalyst'
  saveSupport('support-test-start', {
    base: 'solar',
    text: 'Solar Amulet',
    item,
    rulesetIdentity: solar.rulesetIdentity,
    abstractQuality40: false,
    abstractQuality: 0,
    editing: false,
    started: true,
    levelEdited: false,
    testQualityChoice: 'Eshs_Catalyst',
    searchRequest: request,
  })
  const Results = ({ request }: { request: CreateRequest }) => (
    <output>{request.clientRequestId}</output>
  )
  render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <CraftStart active results={Results} />
    </QueryClientProvider>,
  )
  expect(await screen.findByText(request.clientRequestId)).toBeVisible()
  fireEvent.click(screen.getByRole('button', { name: 'Resolve catalog' }))
  expect(screen.getByText(request.clientRequestId)).toBeVisible()
  fireEvent.click(screen.getByRole('button', { name: 'Quality 40' }))
  expect(screen.queryByText(request.clientRequestId)).toBeNull()
})
