import { useState } from 'react'
import { act, fireEvent, render, screen, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import {
  gameName,
  locales,
  setLocale,
  translate,
} from '../../../shared/i18n/i18n'
import { currencies } from '../currencies'
import { currencyNames } from '../currencyNames'
import {
  essenceRows,
  essenceGridRows,
  isSelectableMaterial,
  materials,
} from '../materials'
import type { MaterialTab } from '../materials'
import { WorkbenchStash } from './WorkbenchStash'
import { legacyStashOmenIds, excludedStashOmenIds } from './visibilityPolicy'
import type { WorkbenchResource, WorkbenchStashProps } from './stashTypes'

type SurfaceProps = WorkbenchStashProps
function StashSurface(props: SurfaceProps) {
  return (
    <>
      <span hidden id={`tab-${props.activeTab}`}>
        {props.activeTab.replaceAll('_', ' ')}
      </span>
      <WorkbenchStash {...props} />
    </>
  )
}

const resources: WorkbenchResource[] = [
  ...currencies.map((currency) => ({
    ...currency,
    category: 'Currency' as const,
    name: currencyNames[currency.id],
  })),
  ...materials,
]
const resource = (id: string) => resources.find((entry) => entry.id === id)!
const excludedIds = ['Gnawed_Rib', 'Gnawed_Jawbone', 'Gnawed_Collarbone']
function props(overrides: Partial<SurfaceProps> = {}): SurfaceProps {
  return {
    resources,
    excludedIds,
    activeTab: 'Currency',
    selectedId: null,
    activeOmenIds: [],
    held: null,
    onSelect: vi.fn(),
    onPickUp: vi.fn(),
    onActivateOmen: vi.fn(),
    ...overrides,
  }
}

function ControlledStash() {
  const [activeTab, onTabChange] = useState<MaterialTab>('Currency')
  const [held, setHeld] = useState<WorkbenchResource | null>(null)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  return (
    <>
      <div role="tablist" aria-label="Existing category selector">
        {(
          [
            'Currency',
            'Essence',
            'Alloy',
            'Omen',
            'Catalysts',
            'Liquid_Emotions',
          ] as const
        ).map((tab) => (
          <button
            key={tab}
            role="tab"
            aria-selected={activeTab === tab}
            onClick={() => onTabChange(tab)}
          >
            {tab.replaceAll('_', ' ')}
          </button>
        ))}
      </div>
      <StashSurface
        {...props()}
        activeTab={activeTab}
        held={held}
        selectedId={selectedId}
        onPickUp={(entry) => {
          setHeld(entry)
          setSelectedId(null)
        }}
        onSelect={(entry) => {
          setHeld(null)
          setSelectedId(entry.id)
        }}
      />
    </>
  )
}

describe('right-hand controlled workbench stash', () => {
  it('offers the actual Artificer and every retained abyss currency in its currency tab', () => {
    render(<StashSurface {...props()} />)
    const catalog = within(screen.getByRole('tabpanel', { name: 'Currency' }))
    expect(
      catalog.getByRole('button', { name: "Artificer's Orb" }),
    ).toBeVisible()
    for (const id of [
      'Preserved_Rib',
      'Ancient_Rib',
      'Preserved_Jawbone',
      'Ancient_Jawbone',
      'Preserved_Collarbone',
      'Ancient_Collarbone',
      'Preserved_Cranium',
      'Fracturing_Orb',
    ])
      expect(
        catalog.getByRole('button', { name: resource(id).name }),
      ).toBeVisible()
    for (const id of excludedIds)
      expect(
        catalog.queryByRole('button', { name: resource(id).name }),
      ).toBeNull()
    expect(screen.queryByRole('tablist')).toBeNull()
    expect(screen.getByRole('group').querySelectorAll('button')).toHaveLength(
      10,
    )
    expect(document.querySelector('.workbench-stash')).not.toContainElement(
      screen.getByRole('group'),
    )
    expect(document.querySelector('.workbench-stash__name')).toBeNull()
    for (const locale of locales) {
      act(() => setLocale(locale))
      const localized = gameName('Chaos_Orb', 'Chaos Orb', locale)
      const chaos = screen.getByRole('button', { name: localized })
      expect(chaos.querySelector('img')).toHaveAttribute(
        'src',
        resource('Chaos_Orb').image,
      )
      expect(chaos).not.toHaveTextContent(localized)
      expect(chaos).toHaveAttribute('data-material-tooltip', 'Chaos_Orb')
    }
    act(() => setLocale('ko'))
    expect(screen.getByRole('button', { name: '숙련공의 오브' })).toBeVisible()
  })

  it('shows a generic missing-image notice instead of the item name while retaining its accessible identity', () => {
    const callbacks = props({
      resources: [{ ...resource('Chaos_Orb'), image: '' }],
    })
    const view = render(<StashSurface {...callbacks} />)
    const chaos = screen.getByRole('button', { name: 'Chaos Orb' })
    expect(chaos.querySelector('.currency-name-fallback')).toBeNull()
    expect(chaos.querySelector('.currency-missing')).toHaveTextContent(
      'Image unavailable',
    )
    expect(chaos).not.toHaveTextContent('Chaos Orb')
    expect(chaos).toHaveAccessibleName('Chaos Orb')
    expect(chaos).toHaveAttribute('data-material-tooltip', 'Chaos_Orb')
    expect(chaos.querySelector('.workbench-stash__image')).toContainElement(
      chaos.querySelector('.currency-missing'),
    )
    expect(chaos.querySelector('.workbench-stash__name')).toBeNull()
    for (const locale of locales) {
      act(() => setLocale(locale))
      const localized = gameName('Chaos_Orb', 'Chaos Orb', locale)
      expect(chaos).toHaveAccessibleName(localized)
      expect(chaos).not.toHaveTextContent(localized)
      expect(chaos.querySelector('.currency-missing')).toHaveTextContent(
        translate('ui.image_unavailable', {}, locale),
      )
    }
    act(() => setLocale('en'))
    view.rerender(
      <StashSurface {...callbacks} resources={[resource('Chaos_Orb')]} />,
    )
    expect(chaos.querySelector('img')).toHaveAttribute(
      'src',
      resource('Chaos_Orb').image,
    )
    fireEvent.error(chaos.querySelector('img')!)
    expect(chaos.querySelector('.currency-missing')).toHaveTextContent(
      'Image unavailable',
    )
    expect(chaos.querySelector('.currency-missing')).toHaveAttribute(
      'title',
      'Chaos Orb · Image unavailable',
    )
    expect(chaos).toHaveAccessibleName('Chaos Orb')
    expect(chaos).not.toHaveTextContent('Chaos Orb')
  })

  it('limits new ordinary essence choices to greater/perfect while retaining every source ID', () => {
    const lower = resource('Lesser_Essence_of_the_Body')
    const base = resource('Essence_of_the_Body')
    render(<StashSurface {...props({ activeTab: 'Essence' })} />)
    expect(screen.queryByRole('button', { name: lower.name })).toBeNull()
    expect(screen.queryByRole('button', { name: base.name })).toBeNull()
    expect(
      screen.getByRole('button', { name: 'Greater Essence of the Body' }),
    ).toBeVisible()
    expect(
      screen.getByRole('button', { name: 'Perfect Essence of the Body' }),
    ).toBeVisible()
    expect(
      screen.getByRole('button', { name: 'Essence of Hysteria' }),
    ).toBeVisible()
    expect(materials).toEqual(expect.arrayContaining([lower, base]))
    expect(isSelectableMaterial(lower)).toBe(false)
    expect(isSelectableMaterial(base)).toBe(false)
    expect(essenceRows('')).toHaveLength(19)
    expect(essenceRows('').flat()).toHaveLength(38)
    expect(
      essenceRows('greater essence of the body')[0]?.map((m) => m?.id),
    ).toEqual(['Greater_Essence_of_the_Body', 'Perfect_Essence_of_the_Body'])
  })

  it('keeps search per category controlled by the existing selector', () => {
    render(<ControlledStash />)
    const currency = screen.getByRole('tab', { name: 'Currency' })
    fireEvent.click(screen.getByRole('tab', { name: 'Essence' }))
    fireEvent.change(screen.getByRole('searchbox'), {
      target: { value: 'perfect' },
    })
    expect(
      screen.queryByRole('button', { name: 'Greater Essence of the Body' }),
    ).toBeVisible()
    fireEvent.click(screen.getByRole('tab', { name: 'Alloy' }))
    expect(screen.getByRole('searchbox')).toHaveValue('')
    expect(screen.getByRole('button', { name: 'Runic Alloy' })).toBeVisible()
    fireEvent.click(screen.getByRole('tab', { name: 'Essence' }))
    expect(screen.getByRole('searchbox')).toHaveValue('perfect')
    fireEvent.click(currency)
    fireEvent.change(screen.getByRole('searchbox'), {
      target: { value: 'nonexistent material' },
    })
    expect(screen.getByText('No materials found')).toBeVisible()
  })

  it('selects ordinary materials on click and right-click', () => {
    const callbacks = props({ activeTab: 'Alloy' })
    render(<StashSurface {...callbacks} />)
    const alloy = screen.getByRole('button', { name: 'Runic Alloy' })
    fireEvent.click(alloy)
    expect(callbacks.onSelect).toHaveBeenCalledWith(
      resource('Runic_Alloy'),
      undefined,
    )
    fireEvent.contextMenu(alloy, { clientX: 20, clientY: 30 })
    expect(callbacks.onSelect).toHaveBeenLastCalledWith(
      resource('Runic_Alloy'),
      { x: 20, y: 30 },
    )
    expect(callbacks.onPickUp).not.toHaveBeenCalled()
    expect(alloy).toHaveAttribute('draggable', 'false')
  })
  it('activates an Omen directly by click and context menu', () => {
    const callbacks = props({ activeTab: 'Omen' })
    const view = render(<StashSurface {...callbacks} />)
    const omen = screen.getByRole('button', { name: 'Omen of Whittling' })
    fireEvent.click(omen)
    fireEvent.contextMenu(omen, { clientX: 5, clientY: 10 })
    expect(callbacks.onActivateOmen).toHaveBeenNthCalledWith(
      1,
      resource('Omen_of_Whittling'),
      undefined,
    )
    expect(callbacks.onActivateOmen).toHaveBeenNthCalledWith(
      2,
      resource('Omen_of_Whittling'),
      { x: 5, y: 10 },
    )
    expect(callbacks.onSelect).not.toHaveBeenCalled()
    view.rerender(<StashSurface {...callbacks} disabled />)
    fireEvent.contextMenu(omen)
    expect(callbacks.onActivateOmen).toHaveBeenCalledTimes(2)
  })
  it('keeps excluded Omens unavailable and excludes only the actual fixed currency shelf', () => {
    const callbacks = props({ fixedCurrencyIds: ['Chaos_Orb', 'Runic_Alloy'] })
    const view = render(<StashSurface {...callbacks} />)
    expect(screen.queryByRole('button', { name: 'Chaos Orb' })).toBeNull()
    expect(
      screen.getByRole('button', { name: "Artificer's Orb" }),
    ).toBeVisible()
    view.rerender(<StashSurface {...callbacks} activeTab="Alloy" />)
    expect(screen.getByRole('button', { name: 'Runic Alloy' })).toBeVisible()
    view.rerender(<StashSurface {...callbacks} activeTab="Omen" />)
    for (const id of [...legacyStashOmenIds, ...excludedStashOmenIds])
      expect(
        document.querySelector(`[data-material-tooltip="${id}"]`),
      ).toBeNull()
  })

  it('packs special essences first and then two tier pairs per scroll row', () => {
    render(<StashSurface {...props({ activeTab: 'Essence' })} />)
    expect(essenceGridRows('')).toHaveLength(10)
    expect(essenceGridRows('').flat().filter(Boolean)).toHaveLength(38)
    expect(essenceGridRows('')[9]?.slice(2)).toEqual([null, null])
    expect(document.querySelectorAll('.essence-row')).toHaveLength(11)
    expect(
      document.querySelector('.workbench-stash__resources')!.firstElementChild,
    ).toBe(screen.getByRole('group', { name: 'Special essences' }))
    expect(
      document.querySelector('.essence-row')?.querySelectorAll('button'),
    ).toHaveLength(4)
    expect(
      essenceGridRows('greater essence of the body')[0]?.map(
        (entry) => entry?.id ?? null,
      ),
    ).toEqual([
      'Greater_Essence_of_the_Body',
      'Perfect_Essence_of_the_Body',
      null,
      null,
    ])
    expect(
      within(
        screen.getByRole('group', { name: 'Special essences' }),
      ).getAllByRole('button'),
    ).toHaveLength(4)
  })
})

it('filters a selected base, preserves search and restores the all-material list when cleared', () => {
  const callbacks = props({ activeTab: 'Essence' })
  const view = render(<StashSurface {...callbacks} />)
  const list = document.querySelector('.workbench-stash__resources')!
  expect(list.querySelectorAll('button')).toHaveLength(42)
  view.rerender(
    <StashSurface
      {...callbacks}
      baseItemId="Metadata/Items/Amulets/FourAmulet9"
      baseMaterialActions={['GREATER_ESSENCE_BODY']}
    />,
  )
  expect(list.querySelectorAll('button').length).toBeGreaterThan(1)
  expect(
    screen.getByRole('button', { name: 'Greater Essence of the Body' }),
  ).toBeVisible()
  expect(
    screen.queryByRole('button', { name: 'Perfect Essence of the Body' }),
  ).toBeNull()
  expect(list.querySelectorAll('.essence-row > span')).toHaveLength(0)
  fireEvent.change(screen.getByRole('searchbox'), {
    target: { value: 'nonexistent' },
  })
  expect(screen.getByText('No materials found')).toBeVisible()
  view.rerender(
    <StashSurface
      {...callbacks}
      baseItemId="Metadata/Items/Jewels/JewelStr"
      baseMaterialActions={[]}
    />,
  )
  expect(screen.getByRole('searchbox')).toHaveValue('nonexistent')
  fireEvent.change(screen.getByRole('searchbox'), { target: { value: '' } })
  expect(list.querySelectorAll('button')).toHaveLength(0)
  view.rerender(<StashSurface {...callbacks} />)
  expect(list.querySelectorAll('button')).toHaveLength(42)
  expect(screen.getAllByRole('button', { name: /Favorite slot/ })).toHaveLength(
    10,
  )
})

it.each(locales)(
  'toggles the type filter under search in %s without changing search or global policies',
  (locale) => {
    setLocale(locale)
    const callbacks = props({
      activeTab: 'Augments',
      baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
      baseMaterialActions: [],
    })
    render(<StashSurface {...callbacks} />)
    const search = screen.getByRole('searchbox')
    const checkbox = screen.getByRole('checkbox', {
      name: translate('material.filter_by_item_type', {}, locale),
    })
    expect(checkbox).toBeChecked()
    expect(search.nextElementSibling).toContainElement(checkbox)
    fireEvent.change(search, { target: { value: 'Perfect Desert Rune' } })
    expect(
      document.querySelectorAll('.workbench-stash__resources button'),
    ).toHaveLength(0)
    fireEvent.click(checkbox)
    expect(search).toHaveValue('Perfect Desert Rune')
    expect(
      document.querySelectorAll('.workbench-stash__resources button'),
    ).toHaveLength(1)
    fireEvent.change(search, { target: { value: 'Lesser Desert Rune' } })
    expect(
      document.querySelectorAll('.workbench-stash__resources button'),
    ).toHaveLength(0)
    fireEvent.click(checkbox)
    expect(search).toHaveValue('Lesser Desert Rune')
  },
)
