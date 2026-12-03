import { readFileSync } from 'node:fs'
import { act, fireEvent, render, screen, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { gameName, locales, setLocale } from '../../../shared/i18n/i18n'
import { currencies } from '../currencies'
import { currencyNames } from '../currencyNames'
import { materials, additionalStashCurrencies } from '../materials'
import { MaterialTooltip } from '../MaterialTooltip'
import type { WorkbenchResource } from '../stash/stashTypes'
import type { ChaosRepeatAction } from '../chaos-repeat/chaosRepeatReceipt'
import {
  currentFilm,
  LocalFilmRepository,
  recordCraft,
  viewFrame,
} from '../workbenchHistory'
import { craft, freeze, root, start, twoSteps } from './fixtures.test-support'
import { sessionNotationMessages } from './messages'
import { SessionNotation } from './SessionNotation'

const resources: WorkbenchResource[] = [
  ...currencies.map((currency) => ({
    ...currency,
    name: currencyNames[currency.id]!,
    category: 'Currency' as const,
  })),
  ...materials,
  ...additionalStashCurrencies,
]

async function repeatedFilm(action: ChaosRepeatAction, uses: number) {
  const applied = { ...(await craft()), action }
  const history = recordCraft(start(), root, applied, 'unused')
  const film = currentFilm(history)!
  film.frames[1]!.chaosRepeat = { version: 1, action, uses }
  film.frames[1]!.evidence!.consumedOmens = ['Omen_of_Whittling']
  return film
}

describe('counted Chaos notation', () => {
  it.each(locales)(
    'shows an explicit one-use count and localized screen reader name in %s',
    async (locale) => {
      setLocale(locale)
      const film = await repeatedFilm('CHAOS', 1)
      const onNavigate = vi.fn()
      render(
        <SessionNotation
          film={film}
          cursor={1}
          resources={resources}
          onNavigate={onNavigate}
        />,
      )
      const text = sessionNotationMessages[locale]
      const count = text.repeatUses(new Intl.NumberFormat(locale).format(1))
      const currency = gameName('Chaos_Orb', 'Chaos Orb', locale)
      const label = `${text.step} 1 · ${currency} · ${count}`
      const row = screen.getByRole('listitem', { name: label })
      expect(within(row).getByText(count)).toBeInTheDocument()
      const button = within(row).getByRole('button', { name: label })
      expect(button).not.toHaveAttribute('data-material-tooltip')
      expect(button).toHaveAttribute('aria-current', 'step')
      button.focus()
      expect(button).toHaveFocus()
      expect(button.querySelector('[tabindex]')).toBeNull()
      fireEvent.click(button, { detail: 0 })
      expect(onNavigate).toHaveBeenCalledExactlyOnceWith(1)
    },
  )

  it.each([
    ['CHAOS', 'Chaos_Orb'],
    ['GREATER_CHAOS', 'Greater_Chaos_Orb'],
    ['PERFECT_CHAOS', 'Perfect_Chaos_Orb'],
  ] as const)(
    'shows the exact %s icon, long count and confirmed omen without expanding N rows',
    async (action, id) => {
      const film = await repeatedFilm(action, Number.MAX_SAFE_INTEGER)
      const { rerender } = render(
        <>
          <style>
            {readFileSync(
              'src/features/crafting/session-notation/session-notation.css',
              'utf8',
            )}
          </style>
          <SessionNotation film={film} cursor={1} resources={resources} />
        </>,
      )
      const row = screen.getByRole('listitem')
      expect(screen.getAllByRole('listitem')).toHaveLength(1)
      expect(within(row).getAllByRole('img')).toHaveLength(2)
      expect(
        row.querySelector(`[data-material-tooltip="${id}"] img`),
      ).toHaveAttribute(
        'src',
        resources.find((resource) => resource.id === id)!.image,
      )
      expect(
        row.querySelector('[data-material-tooltip="Omen_of_Whittling"]'),
      ).not.toBeNull()
      expect(row).toHaveTextContent('9,007,199,254,740,991 uses')
      expect(row).toHaveAttribute('aria-current', 'step')
      expect(
        getComputedStyle(screen.getByRole('list')).gridTemplateColumns,
      ).toBe('repeat(2, minmax(0, 1fr))')
      expect(
        getComputedStyle(row.querySelector('.wb-session-notation__resources')!)
          .flexWrap,
      ).toBe('wrap')
      const countStyle = getComputedStyle(
        row.querySelector('.wb-session-notation__uses')!,
      )
      expect(countStyle.minWidth).toBe('0px')
      expect(countStyle.maxWidth).toBe('100%')
      expect(countStyle.overflowWrap).toBe('anywhere')
      rerender(<SessionNotation film={film} cursor={0} resources={resources} />)
      expect(screen.getAllByRole('listitem')).toHaveLength(1)
      expect(screen.getByRole('listitem')).not.toHaveAttribute('aria-current')
    },
  )

  it('keeps counted steps focusable without a currency tooltip', async () => {
    const film = await repeatedFilm('GREATER_CHAOS', 500)
    const onNavigate = vi.fn()
    render(
      <>
        <SessionNotation
          film={film}
          cursor={1}
          resources={resources}
          onNavigate={onNavigate}
        />
        <MaterialTooltip onlyWithin=".wb-session-notation" />
      </>,
    )
    const step = screen.getByRole('button', {
      name: 'Step 1 · Greater Chaos Orb · 500 uses',
    })
    fireEvent.focusIn(step)
    expect(screen.queryByRole('tooltip')).toBeNull()
    expect(onNavigate).not.toHaveBeenCalled()
  })
})

describe('icon-based session notation', () => {
  it.each(locales)(
    'localizes the heading, limits, accessible names and current step in %s',
    async (locale) => {
      const { history } = await twoSteps()
      const film = structuredClone(currentFilm(history)!)
      delete film.frames[1]!.evidence
      // A missing old consumption array is deliberately different from an explicit [].
      Object.assign(film.frames[2]!.evidence!, { consumedOmens: undefined })
      setLocale(locale)
      const text = sessionNotationMessages[locale]
      render(<SessionNotation film={film} cursor={2} resources={resources} />)
      expect(
        screen.getByRole('region', { name: text.title }),
      ).toBeInTheDocument()
      expect(document.querySelector('.wb-session-notation__scope')).toBeNull()
      expect(screen.getByText(text.omitted)).toBeInTheDocument()
      expect(screen.getByText(text.omensMissing)).toBeInTheDocument()
      expect(document.querySelector('.wb-session-notation__current')).toBeNull()
      expect(screen.getByLabelText(text.incomplete)).toBeInTheDocument()
      const label = gameName(
        'Orb_of_Augmentation',
        'Orb of Augmentation',
        locale,
      )
      expect(screen.getByRole('img', { name: label })).toHaveAttribute(
        'data-material-tooltip',
        'Orb_of_Augmentation',
      )
      expect(screen.queryByText(label)).not.toBeInTheDocument()
    },
  )

  it('shows the consumed omens and currency in one numbered row with no visible name list', async () => {
    const result = await craft()
    const consumed = [
      'Omen_of_Greater_Exaltation',
      'Omen_of_Sinistral_Exaltation',
    ]
    const history = recordCraft(
      start(),
      root,
      {
        ...result,
        action: 'EXALTED',
        consumedOmens: consumed,
        remainingOmens: ['Omen_of_Whittling'],
      },
      'unused',
    )
    const { container } = render(
      <SessionNotation
        film={currentFilm(history)}
        cursor={history.cursor}
        resources={resources}
      />,
    )
    const row = screen.getByRole('listitem', { name: 'Step 1' })
    expect(row).toHaveAttribute('aria-current', 'step')
    expect(row).toHaveAttribute('data-frame-index', '1')
    expect(within(row).getAllByRole('img')).toHaveLength(3)
    expect(
      Array.from(row.querySelectorAll('[data-material-tooltip]')).map((icon) =>
        icon.getAttribute('data-material-tooltip'),
      ),
    ).toEqual([...consumed, 'Exalted_Orb'])
    expect(row.textContent).toBe('1.+')
    expect(
      row.querySelector('.wb-session-notation__rank svg'),
    ).toBeInTheDocument()
    expect(
      container.querySelector('[data-material-tooltip="Omen_of_Whittling"]'),
    ).toBeNull()
    expect(container.querySelector('[title]')).toBeNull()
    expect(container.querySelector('[role="tooltip"]')).toBeNull()
    expect(container.querySelector('button')).toBeNull()
  })

  it('reuses the root tooltip delegation for pointer, focus and Escape', async () => {
    const { history } = await twoSteps()
    render(
      <>
        <SessionNotation
          film={currentFilm(history)}
          cursor={1}
          resources={resources}
        />
        <MaterialTooltip />
      </>,
    )
    const icon = screen.getByRole('img', { name: 'Orb of Transmutation' })
    expect(icon).toHaveAttribute('tabindex', '0')
    fireEvent.pointerOver(icon.querySelector('img')!)
    expect(screen.queryByRole('tooltip')).toBeNull()
    fireEvent.focusIn(icon)
    expect(screen.getAllByRole('tooltip')).toHaveLength(1)
    expect(
      within(screen.getByRole('tooltip')).getByText('Orb of Transmutation'),
    ).toBeInTheDocument()
    expect(icon).toHaveAttribute('aria-describedby', 'material-description')
    expect(
      within(screen.getByRole('tooltip')).getByRole('link', { name: 'PoE2DB' }),
    ).toHaveAttribute('href', expect.stringContaining('poe2db.tw'))
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
    expect(icon).not.toHaveAttribute('aria-describedby')
    fireEvent.focusIn(icon)
    expect(screen.getByRole('tooltip')).toBeInTheDocument()
  })

  it('retains all rows and moves only the highlight after undo, redo and restoring saved history', async () => {
    const { history, second } = await twoSteps()
    const repository = new LocalFilmRepository(localStorage)
    repository.save(viewFrame(history, 1))
    const restored = repository.load()
    const { rerender } = render(
      <SessionNotation
        film={currentFilm(restored)}
        cursor={restored.cursor}
        resources={resources}
      />,
    )
    expect(screen.getAllByRole('listitem')).toHaveLength(2)
    expect(screen.getByRole('listitem', { name: 'Step 1' })).toHaveAttribute(
      'aria-current',
      'step',
    )
    expect(
      screen.getByRole('listitem', { name: 'Step 2' }),
    ).not.toHaveAttribute('aria-current')
    rerender(
      <SessionNotation
        film={currentFilm(history)}
        cursor={2}
        resources={resources}
      />,
    )
    expect(screen.getAllByRole('listitem')).toHaveLength(2)
    expect(
      screen.getByRole('listitem', { name: 'Step 1' }),
    ).not.toHaveAttribute('aria-current')
    expect(screen.getByRole('listitem', { name: 'Step 2' })).toHaveAttribute(
      'aria-current',
      'step',
    )
    const branch = recordCraft(viewFrame(history, 0), root, second, 'branch')
    rerender(
      <SessionNotation
        film={currentFilm(branch)}
        cursor={branch.cursor}
        resources={resources}
      />,
    )
    expect(screen.getAllByRole('listitem')).toHaveLength(1)
    expect(
      screen.getByRole('img', { name: 'Orb of Augmentation' }),
    ).toBeInTheDocument()
    rerender(
      <SessionNotation film={undefined} cursor={0} resources={resources} />,
    )
    expect(
      screen.getByText(sessionNotationMessages.en.empty),
    ).toBeInTheDocument()
    expect(screen.queryByRole('listitem')).not.toBeInTheDocument()
  })

  it('uses neutral missing-image glyphs and never creates tooltip IDs outside the supplied registry', async () => {
    const { history } = await twoSteps()
    const film = {
      ...currentFilm(history)!,
      frames: currentFilm(history)!.frames.slice(0, 2),
    }
    const { container, rerender } = render(
      <SessionNotation film={film} cursor={1} resources={resources} />,
    )
    const image = container.querySelector('img')!
    fireEvent.error(image)
    const failed = screen.getByRole('img', {
      name: 'Orb of Transmutation · Image unavailable',
    })
    expect(failed).toHaveAttribute(
      'data-material-tooltip',
      'Orb_of_Transmutation',
    )
    expect(failed).toHaveTextContent('◇')
    expect(container.querySelector('img')).toBeNull()
    rerender(<SessionNotation film={film} cursor={1} resources={[]} />)
    const unknown = screen.getByRole('img', {
      name: 'Unidentified currency · Image unavailable',
    })
    expect(unknown).not.toHaveAttribute('data-material-tooltip')
    expect(container.querySelector('[title]')).toBeNull()
    rerender(
      <SessionNotation
        film={film}
        cursor={1}
        resources={resources.map((resource) => ({ ...resource, image: '' }))}
      />,
    )
    expect(
      screen.getByRole('img', {
        name: 'Orb of Transmutation · Image unavailable',
      }),
    ).toHaveTextContent('◇')
  })

  it('reacts to locale changes without mutating Film or writing storage', async () => {
    const { history } = await twoSteps()
    const original = JSON.stringify(history)
    freeze(history)
    const write = vi.spyOn(Storage.prototype, 'setItem')
    const { rerender } = render(
      <SessionNotation
        film={currentFilm(history)}
        cursor={2}
        resources={resources}
      />,
    )
    expect(write).not.toHaveBeenCalled()
    act(() => setLocale('ko'))
    expect(
      screen.getByRole('heading', { name: sessionNotationMessages.ko.title }),
    ).toBeInTheDocument()
    write.mockClear()
    rerender(
      <SessionNotation
        film={currentFilm(history)}
        cursor={1}
        resources={resources}
      />,
    )
    fireEvent.focusIn(screen.getAllByRole('img')[0]!)
    expect(write).not.toHaveBeenCalled()
    expect(JSON.stringify(history)).toBe(original)
    write.mockRestore()
  })
})

it('lays out six steps in two columns in row order and retains only the current highlight', async () => {
  const { history } = await twoSteps()
  const film = currentFilm(history)!
  const repeated = {
    ...film,
    frames: [
      film.frames[0]!,
      ...Array.from({ length: 6 }, () => film.frames[1]!),
    ],
  }
  const style = document.createElement('style')
  style.textContent = readFileSync(
    'src/features/crafting/session-notation/session-notation.css',
    'utf8',
  )
  document.head.append(style)
  try {
    render(<SessionNotation film={repeated} cursor={6} resources={resources} />)
    expect(screen.getByRole('heading', { name: 'History' })).toBeInTheDocument()
    const rows = screen.getAllByRole('listitem')
    expect(rows.map((row) => row.getAttribute('data-frame-index'))).toEqual([
      '1',
      '2',
      '3',
      '4',
      '5',
      '6',
    ])
    const steps = screen.getByRole('list')
    expect(steps).toHaveClass('wb-scrollbar')
    const layout = getComputedStyle(steps)
    expect(layout.overflowY).toBe('auto')
    expect(layout.gridTemplateColumns).toBe('repeat(2, minmax(0, 1fr))')
    expect(layout.gridAutoFlow).toBe('row')
    expect(rows.filter((row) => row.hasAttribute('aria-current'))).toEqual([
      rows[5],
    ])
    expect(document.querySelector('.wb-session-notation__current')).toBeNull()
  } finally {
    style.remove()
  }
})

it('offers native keyboard buttons for every frame without nesting focusable icons', async () => {
  const { history } = await twoSteps()
  const onNavigate = vi.fn()
  const { rerender } = render(
    <SessionNotation
      film={currentFilm(history)}
      cursor={0}
      resources={resources}
      onNavigate={onNavigate}
    />,
  )
  const future = screen.getByRole('button', { name: 'Step 2' })
  future.focus()
  expect(future).toHaveFocus()
  expect(future).toHaveAttribute('type', 'button')
  expect(future.querySelector('[tabindex]')).toBeNull()
  fireEvent.click(future, { detail: 0 })
  expect(onNavigate).toHaveBeenCalledWith(2)
  expect(screen.getAllByRole('listitem')).toHaveLength(2)
  expect(document.querySelector('li[aria-current]')).toBeNull()
  rerender(
    <SessionNotation
      film={currentFilm(history)}
      cursor={2}
      resources={resources}
      onNavigate={onNavigate}
      disabled
    />,
  )
  expect(screen.getByRole('button', { name: 'Step 2' })).toBeDisabled()
  onNavigate.mockClear()
  fireEvent.click(screen.getByRole('button', { name: 'Step 1' }))
  expect(onNavigate).not.toHaveBeenCalled()
})

it('navigates once when either icon is clicked without opening a material tooltip', async () => {
  const result = await craft()
  const history = recordCraft(
    start(),
    root,
    {
      ...result,
      action: 'EXALTED',
      consumedOmens: ['Omen_of_Greater_Exaltation'],
    },
    'unused',
  )
  const onNavigate = vi.fn()
  render(
    <>
      <SessionNotation
        film={currentFilm(history)}
        cursor={1}
        resources={resources}
        onNavigate={onNavigate}
      />
      <MaterialTooltip onlyWithin=".wb-session-notation" />
    </>,
  )
  const button = screen.getByRole('button', { name: 'Step 1' })
  expect(button.querySelector('[data-material-tooltip]')).toBeNull()
  for (const name of ['Omen of Greater Exaltation', 'Exalted Orb']) {
    onNavigate.mockClear()
    const icon = within(button).getByRole('img', { name })
    fireEvent.pointerDown(icon)
    fireEvent.focusIn(button)
    fireEvent.click(icon)
    expect(screen.queryByRole('tooltip')).toBeNull()
    expect(onNavigate).toHaveBeenCalledExactlyOnceWith(1)
  }
})

it.each(locales)('localizes the crafting record heading in %s', (locale) => {
  const headings = {
    en: 'History',
    ko: '제작 기록',
    'zh-CN': '制作记录',
    'zh-TW': '製作紀錄',
    ja: '製作履歴',
    es: 'Historial',
    ru: 'История',
    th: 'ประวัติ',
  }
  setLocale(locale)
  render(<SessionNotation film={undefined} cursor={0} resources={resources} />)
  expect(screen.getByRole('heading', { name: headings[locale] })).toBeVisible()
})

it('shows the opener and installed rune together with one numbered step', async () => {
  await setLocale('en')
  const film = currentFilm(start())!
  film.frames.push({
    ...film.frames[0]!,
    action: 'SESSION_PLAN',
    projectedCurrencies: [
      { currencyId: 'Artificers_Orb', omenIds: [] },
      { currencyId: 'Astrids_Creativity', omenIds: [] },
    ],
  })
  const onNavigate = vi.fn()
  render(
    <SessionNotation
      film={film}
      cursor={1}
      resources={resources}
      onNavigate={onNavigate}
    />,
  )
  const orb = screen.getByRole('img', { name: "Artificer's Orb" })
  const rune = screen.getByRole('img', { name: "Astrid's Creativity" })
  expect(orb.querySelector('img')).toHaveAttribute('src')
  expect(rune.querySelector('img')).toHaveAttribute('src')
  expect(orb.closest('button')).toBe(rune.closest('button'))
  fireEvent.click(rune)
  expect(onNavigate).toHaveBeenCalledWith(1)
})
