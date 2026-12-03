import { fireEvent, render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { ItemCard } from './ItemCard'
import type { ItemCardData } from './itemCardData'
import { toItemCard } from './itemCardData'
import type { Item } from './itemModels'
import { setLocale } from '../../shared/i18n/i18n'
import { itemCardMessages } from './itemCardMessages'
import { modifierPickerMessages } from './goal-filter/modifierPickerMessages'

const base: ItemCardData = {
  rarity: 'NORMAL',
  name: 'Synthetic Base',
  base: 'Synthetic Base',
  itemClass: 'Synthetic Amulet',
  itemLevel: null,
  properties: [],
  requirements: [],
  modifiers: [],
  flags: [],
}
function card(item: ItemCardData) {
  return <ItemCard item={item} />
}
describe('ItemCard', () => {
  it.each(Object.entries(modifierPickerMessages))(
    'labels explicit sides in %s and keeps implicits separate',
    (locale, messages) => {
      setLocale(locale as keyof typeof modifierPickerMessages)
      const { container } = render(
        card({
          ...base,
          modifiers: [
            {
              id: 'innate',
              text: '+15 to Spirit',
              kind: 'implicit',
              affixType: 'NONE',
            },
            {
              id: 'life',
              text: '+17 to maximum Life',
              kind: 'explicit',
              affixType: 'PREFIX',
              affixLabel: 'T1',
              fractured: true,
            },
            {
              id: 'strength',
              text: '+6 to Strength',
              kind: 'desecrated',
              affixType: 'SUFFIX',
              affixLabel: 'T2',
            },
            { id: 'unknown', text: 'Unresolved attribute', kind: 'unknown' },
          ],
        }),
      )
      expect(
        container.querySelector(
          '.item-card__line[data-fractured] .item-card__affix',
        ),
      ).toHaveTextContent('P T1')
      expect(
        container.querySelector(
          '.item-card__line--desecrated .item-card__affix',
        ),
      ).toHaveTextContent('S T2')
      expect(container.querySelectorAll('.item-card__affix')).toHaveLength(2)
      expect(screen.getByTitle(messages.prefix)).toHaveTextContent(
        messages.prefix,
      )
      expect(screen.getByTitle(messages.suffix)).toHaveTextContent(
        messages.suffix,
      )
    },
  )
  it.each(Object.entries(itemCardMessages))(
    'marks affected options with one accessible red-circle element in %s without changing text',
    (locale, messages) => {
      setLocale(locale as keyof typeof itemCardMessages)
      const item: ItemCardData = {
        ...base,
        modifiers: [
          {
            id: 'changed',
            text: '+17 Life',
            kind: 'explicit',
            lastCurrencyAffected: true,
            affixLabel: 'P1',
            detail: 'Original roll',
          },
          { id: 'kept', text: '+6 Strength', kind: 'explicit' },
        ],
      }
      const view = render(card(item))
      const mark = screen.getByRole('img', {
        name: messages.lastCurrencyAffected,
      })
      expect(mark).toHaveClass('item-card__last-currency-mark')
      expect(mark.closest('.item-card__line')).toHaveAttribute(
        'data-last-currency-affected',
        'changed',
      )
      expect(mark).toBeEmptyDOMElement()
      expect(screen.getByText('+17 Life')).toHaveTextContent('+17 Life')
      expect(
        screen.getByText('+6 Strength').closest('.item-card__line'),
      ).not.toHaveAttribute('data-last-currency-affected')
      view.rerender(
        card({
          ...base,
          modifiers: [{ id: 'kept', text: '+6 Strength', kind: 'explicit' }],
        }),
      )
      expect(
        screen.queryByRole('img', { name: messages.lastCurrencyAffected }),
      ).toBeNull()
    },
  )
  it.each(Object.entries(itemCardMessages))(
    'renders a bottom sanctified flag in %s without changing item values',
    (locale, messages) => {
      setLocale(locale as keyof typeof itemCardMessages)
      const item: ItemCardData = {
        ...base,
        modifiers: [{ id: 'roll', text: '+13', kind: 'explicit' }],
        flags: [{ id: 'sanctified', text: 'SANCTIFIED' }],
      }
      const original = JSON.stringify(item)
      const view = render(card(item))
      const flag = screen.getByText(messages.sanctified)
      expect(flag).toHaveClass('item-card__line--sanctified')
      expect(flag.closest('.item-card__section')).toBe(
        view.container.querySelector('.item-card__content')?.lastElementChild,
      )
      expect(screen.getByText('+13')).toBeVisible()
      expect(JSON.stringify(item)).toBe(original)
      view.rerender(card(base))
      expect(screen.queryByText(messages.sanctified)).not.toBeInTheDocument()
    },
  )
  it('truncates visible attribute spans while retaining details and unknown source lines', () => {
    const data: ItemCardData = {
      ...base,
      properties: [{ id: 'speed', text: 'Attacks per Second: 1.234567' }],
      modifiers: [
        {
          id: 'roll',
          text: '(-1.25—2.35)%',
          kind: 'explicit',
          detail: 'Source: -1.25—2.35%',
        },
        { id: 'unknown', text: 'Unresolved 1.234567', kind: 'unknown' },
      ],
    }
    const source = JSON.stringify(data)
    render(card(data))
    expect(screen.getByText('Attacks per Second: 1.2')).toBeVisible()
    expect(screen.getByText('(-1.2—2.3)%')).toBeVisible()
    expect(screen.getByText('Unresolved 1.234567')).toBeVisible()
    expect(screen.getByText('Source: -1.25—2.35%')).toBeInTheDocument()
    expect(JSON.stringify(data)).toBe(source)
  })
  it('renders server metadata without guessing tiers from modifier sentences', () => {
    const source = {
      number: 10,
      section: 3,
      kind: 'CONTENT' as const,
      raw: 'Synthetic +13 (implicit)',
    }
    const metadata = {
      number: 9,
      section: 3,
      kind: 'CONTENT' as const,
      raw: '{ Fractured Prefix Modifier "Test" (Tier: 1) — Life }',
    }
    const parsed: Item = {
      text: { originalText: 'source', lines: [metadata, source] },
      locale: 'en',
      itemClass: 'Synthetic',
      rarity: 'RARE',
      rarityText: 'Rare',
      nameLines: [],
      displayName: 'Synthetic',
      displayBase: 'Base',
      itemLevel: 42,
      properties: [],
      requirements: [],
      markedModifiers: [],
      flags: [],
      warnings: [],
      unparsedLines: [metadata],
      modifiers: [
        {
          text: 'Synthetic +13',
          type: 'FRACTURED',
          source,
          metadata,
          affix: 'PREFIX',
          tier: 1,
          affixName: 'Test',
        },
      ],
    }
    render(card(toItemCard(parsed)))
    expect(screen.getByTitle('Prefix')).toHaveTextContent('T1')
    expect(screen.getByText('P')).toBeVisible()
    expect(
      screen.getByText('Synthetic +13').closest('.item-card__line'),
    ).toHaveClass('item-card__line--fractured')
    expect(
      screen.queryByText(metadata.raw, { selector: '.item-card__line' }),
    ).not.toBeInTheDocument()
    fireEvent.click(screen.getByText('Synthetic +13'))
    expect(screen.getByText(/Tier: 1/)).toBeVisible()
  })
  it('updates rarity, names, values and flags together when props change', () => {
    const view = render(card(base))
    expect(screen.getByRole('article')).toHaveClass('item-card--normal')
    expect(screen.getByText('Unknown')).toBeVisible()
    view.rerender(
      card({
        ...base,
        rarity: 'MAGIC',
        name: 'Synthetic Magic',
        itemLevel: 42,
        modifiers: [{ id: 'mod', text: 'Synthetic +10', kind: 'explicit' }],
      }),
    )
    expect(screen.getByRole('article')).toHaveClass('item-card--magic')
    expect(screen.queryByText('Synthetic Base')).not.toBeInTheDocument()
    expect(screen.getByText('Synthetic +10')).toBeVisible()
    view.rerender(
      card({
        ...base,
        rarity: 'RARE',
        name: 'Synthetic Rare',
        itemLevel: 82,
        properties: [{ id: 'quality', text: 'Quality: +20%' }],
        modifiers: [
          {
            id: 'mod',
            text: 'Synthetic +25',
            kind: 'fractured',
            detail: 'Verified detail',
          },
        ],
        flags: [{ id: 'corrupted', text: 'Corrupted' }],
      }),
    )
    expect(screen.getByRole('article')).toHaveClass('item-card--rare')
    expect(
      screen.getByRole('heading', { name: 'Synthetic Rare' }),
    ).toBeVisible()
    expect(screen.getByText('Synthetic Base')).toBeVisible()
    expect(screen.queryByText('Synthetic +10')).not.toBeInTheDocument()
    expect(screen.queryByText('42')).not.toBeInTheDocument()
    expect(screen.getByText('82')).toBeVisible()
    expect(screen.getByText('Quality: +20%')).toBeVisible()
    expect(screen.getByText('Corrupted')).toHaveClass(
      'item-card__line--corrupted',
    )
    fireEvent.click(screen.getByText('Synthetic +25'))
    expect(screen.getByText('Verified detail')).toBeVisible()
    expect(
      screen.getByRole('article', { name: 'Item card' }),
    ).toHaveTextContent('Item level: 82')
    expect(screen.getByText('Corrupted')).toBeVisible()
  })
  it('omits sale prices and preserves unresolved source text', () => {
    const input: Item = {
      text: { originalText: '~b/o 888 mirror', lines: [] },
      locale: 'en',
      itemClass: 'Synthetic',
      rarity: 'RARE',
      rarityText: 'Rare',
      nameLines: [],
      displayName: 'Synthetic',
      displayBase: 'Base',
      itemLevel: 42,
      properties: [],
      requirements: [],
      flags: [],
      warnings: [],
      modifiers: [
        {
          text: 'Synthetic +13',
          type: 'IMPLICIT',
          source: {
            number: 4,
            section: 2,
            kind: 'CONTENT',
            raw: 'Synthetic +13 (implicit)',
          },
          metadata: null,
          affix: null,
          tier: null,
          affixName: null,
        },
      ],
      markedModifiers: [
        {
          number: 4,
          section: 2,
          kind: 'CONTENT',
          raw: 'Synthetic +13 (implicit)',
        },
      ],
      unparsedLines: [
        {
          number: 5,
          section: 3,
          kind: 'CONTENT',
          raw: '<script>unknown</script>',
        },
        { number: 6, section: 4, kind: 'CONTENT', raw: '~b/o 888 mirror' },
        { number: 7, section: 4, kind: 'CONTENT', raw: '-B/O 123 MIRROR' },
      ],
    }
    render(card(toItemCard(input)))
    const displayed = within(screen.getByRole('article'))
    expect(displayed.queryByText(/mirror/i)).not.toBeInTheDocument()
    expect(displayed.getByText('<script>unknown</script>')).toHaveClass(
      'item-card__line--unknown',
    )
    expect(
      displayed.getByText('Synthetic +13').closest('.item-card__line'),
    ).toHaveClass('item-card__line--implicit')
    expect(screen.getByRole('article').querySelector('script')).toBeNull()
    expect(input.unparsedLines).toHaveLength(3)
    expect(input.text.originalText).toBe('~b/o 888 mirror')
  })
})
