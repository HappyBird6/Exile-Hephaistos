import { useRef, useState } from 'react'
import { matchesGameName, useI18n } from '../../../shared/i18n/i18n'
import { currencies } from '../currencies'
import { currencyNames } from '../currencyNames'
import {
  additionalStashCurrencies,
  materials,
  materialTabs,
} from '../materials'
import { CurrencyImage } from '../CurrencyImage'
import { MaterialDescription } from '../MaterialTooltip'
import { acquisitionRouteMessages } from '../method-search/acquisitionRouteMessages'
import { priceMessages } from '../currency-prices/messages'
import { craftingMaterialRule } from './craftingMaterialRules'
import { craftingMaterialDescription } from './craftingMaterialMessages'
import type { WorkbenchResource } from '../stash/stashTypes'

const resources: WorkbenchResource[] = [
  ...currencies.map((currency) => ({
    ...currency,
    name: currencyNames[currency.id],
    category: 'Currency' as const,
  })),
  ...materials,
  ...additionalStashCurrencies,
]

const copy = {
  en: ['Crafting rules', 'Used', 'Excluded', 'Conditional', 'On hold', 'Back'],
  ko: ['제작 규칙', '사용', '제외', '조건부 사용', '보류', '뒤로'],
  'zh-CN': ['制作规则', '使用', '排除', '有条件使用', '暂缓', '返回'],
  'zh-TW': ['製作規則', '使用', '排除', '有條件使用', '暫緩', '返回'],
  ja: ['クラフトルール', '使用', '除外', '条件付き', '保留', '戻る'],
  es: [
    'Reglas de fabricación',
    'Se usa',
    'Excluido',
    'Condicional',
    'En espera',
    'Volver',
  ],
  ru: [
    'Правила крафта',
    'Используется',
    'Исключено',
    'Условно',
    'Отложено',
    'Назад',
  ],
  th: ['กฎการคราฟต์', 'ใช้', 'ไม่ใช้', 'ใช้ตามเงื่อนไข', 'พักไว้', 'ย้อนกลับ'],
} as const

const explanations = {
  en: [
    'The search leaves it out when the effect cannot advance the objective or would break a protected condition.',
    'The search does not offer this material in the current policy.',
    'This material has no reviewed automatic crafting rule.',
  ],
  ko: [
    '목표에 도움이 되지 않거나 보호 조건을 깨는 경우 제외합니다.',
    '현재 탐색 정책에서는 이 재료를 후보로 제공하지 않습니다.',
    '이 재료의 자동 제작 규칙은 검증을 기다리고 있습니다.',
  ],
  'zh-CN': [
    '效果无法推进目标或会破坏保护条件时，搜索会排除它。',
    '当前搜索策略不提供此材料。',
    '此材料的自动制作规则仍待验证。',
  ],
  'zh-TW': [
    '效果無法推進目標或會破壞保護條件時，搜尋會排除它。',
    '目前搜尋策略不提供此材料。',
    '此材料的自動製作規則仍待驗證。',
  ],
  ja: [
    '目標に近づけない場合や保護条件を崩す場合は除外します。',
    '現在の探索方針ではこの素材を候補に含めません。',
    'この素材の自動クラフト規則は検証待ちです。',
  ],
  es: [
    'Lo descarta si no acerca al objetivo o rompe una condición protegida.',
    'La política de búsqueda actual no ofrece este material.',
    'La regla de fabricación automática de este material está pendiente de revisión.',
  ],
  ru: [
    'Материал исключается, если он мешает цели или нарушает защищённое условие.',
    'Текущая политика поиска не предлагает этот материал.',
    'Правило автоматического крафта для этого материала ещё проверяется.',
  ],
  th: [
    'ระบบจะข้ามวัสดุที่ไม่ช่วยให้ถึงเป้าหมายหรือละเมิดเงื่อนไขที่ป้องกันไว้',
    'นโยบายค้นหาปัจจุบันไม่เสนอวัสดุนี้',
    'กฎการคราฟต์อัตโนมัติของวัสดุนี้ยังรอการตรวจสอบ',
  ],
} as const
const symbols = ['●', '✕', '△', 'Ⅱ'] as const

export function CraftingRules() {
  const { locale, name, t } = useI18n()
  const [heading, ...labels] = copy[locale]
  const back = labels.pop()
  const lines = explanations[locale]
  const dialog = useRef<HTMLDialogElement>(null)
  const opener = useRef<HTMLButtonElement>(null)
  const search = useRef<HTMLInputElement>(null)
  const source = useRef<HTMLButtonElement>(null)
  const [query, setQuery] = useState('')
  const [selected, select] = useState<WorkbenchResource | null>(null)
  const rule = selected && craftingMaterialRule(selected)
  const routeRules = acquisitionRouteMessages[locale]
  const limitations = {
    exalt: routeRules.ordinaryWeightRule,
    perfectExalt: routeRules.ordinaryWeightRule,
    previewExalt: routeRules.ordinaryWeightRule,
    chaos: routeRules.repeatRule,
    fracture: routeRules.fractureRule,
    bone: priceMessages[locale].assumedReveal,
  } as const
  const meaning = rule && rule.meaning
  const limitation =
    meaning && Object.hasOwn(limitations, meaning)
      ? limitations[meaning as keyof typeof limitations]
      : lines[0]

  const [expanded, setExpanded] = useState(new Set<string>())
  function returnToList() {
    select(null)
    requestAnimationFrame(() => source.current?.focus())
  }
  return (
    <footer>
      <button
        type="button"
        ref={opener}
        onClick={() => {
          dialog.current?.showModal()
          search.current?.focus()
        }}
      >
        {heading}
      </button>
      <dialog
        ref={dialog}
        className="crafting-rules"
        aria-label={heading}
        onClose={() => {
          select(null)
          opener.current?.focus()
        }}
        onCancel={(event) => {
          if (selected) {
            event.preventDefault()
            returnToList()
          }
        }}
      >
        <header>
          <h3>{heading}</h3>
          <button type="button" onClick={() => dialog.current?.close()}>
            {back}
          </button>
        </header>
        <div hidden={!!selected}>
          <p className="crafting-rules__legend">
            {symbols.map((symbol, i) => (
              <span data-status={i} key={symbol}>
                {symbol} {labels[i]}
              </span>
            ))}
          </p>
          <input
            ref={search}
            type="search"
            aria-label={t('ui.search')}
            value={query}
            onChange={(event) => {
              setQuery(event.target.value)
              setExpanded(new Set())
            }}
          />
          {materialTabs.map(({ id, label }) => {
            const rows = resources.filter(
              (resource) =>
                resource.category === id &&
                matchesGameName(resource.id, resource.name, query, locale),
            )
            if (!rows.length) return null
            const open = expanded.has(id) !== !!query.trim()
            return (
              <section key={id}>
                <button
                  type="button"
                  aria-expanded={open}
                  onClick={() =>
                    setExpanded((current) => {
                      const next = new Set(current)
                      if (next.has(id)) next.delete(id)
                      else next.add(id)
                      return next
                    })
                  }
                >
                  {id === 'Augments' ? label : t(`stash.${id}`)}
                </button>
                {open && (
                  <ul>
                    {rows.map((resource) => {
                      const { status: i } = craftingMaterialRule(resource)
                      return (
                        <li key={resource.id}>
                          <button
                            type="button"
                            onClick={(event) => {
                              source.current = event.currentTarget
                              select(resource)
                            }}
                          >
                            <CurrencyImage {...resource} />
                            {name(resource.id, resource.name)}
                            <span data-status={i}>
                              {symbols[i]} {labels[i]}
                            </span>
                          </button>
                        </li>
                      )
                    })}
                  </ul>
                )}
              </section>
            )
          })}
        </div>
        {selected && rule && (
          <section>
            <button
              type="button"
              ref={(node) => node?.focus()}
              onClick={returnToList}
            >
              {back}
            </button>
            <h4>{name(selected.id, selected.name)}</h4>
            <ol>
              {rule.meaning === 'excluded' ? (
                <li>{lines[1]}</li>
              ) : rule.meaning === 'hold' ? (
                <li>{lines[2]}</li>
              ) : (
                <>
                  <li>{craftingMaterialDescription(rule.meaning, locale)}</li>
                  <li>{limitation}</li>
                </>
              )}
            </ol>
            <footer>
              <MaterialDescription materialId={selected.id} />
            </footer>
          </section>
        )}
      </dialog>
    </footer>
  )
}
