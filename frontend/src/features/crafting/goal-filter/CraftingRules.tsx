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
  en: ['Crafting rules', 'Used', 'Excluded', 'Conditional', 'On hold', 'Close'],
  ko: ['제작 규칙', '사용', '제외', '조건부 사용', '보류', '닫기'],
  'zh-CN': ['制作规则', '使用', '排除', '有条件使用', '暂缓', '关闭'],
  'zh-TW': ['製作規則', '使用', '排除', '有條件使用', '暫緩', '關閉'],
  ja: ['クラフトルール', '使用', '除外', '条件付き', '保留', '閉じる'],
  es: [
    'Reglas de fabricación',
    'Se usa',
    'Excluido',
    'Condicional',
    'En espera',
    'Cerrar',
  ],
  ru: [
    'Правила крафта',
    'Используется',
    'Исключено',
    'Условно',
    'Отложено',
    'Закрыть',
  ],
  th: ['กฎการคราฟต์', 'ใช้', 'ไม่ใช้', 'ใช้ตามเงื่อนไข', 'พักไว้', 'ปิด'],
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
const searchLabels = {
  en: 'Search currency',
  ko: '화폐 검색',
  'zh-CN': '搜索通货',
  'zh-TW': '搜尋通貨',
  ja: '通貨を検索',
  es: 'Buscar moneda',
  ru: 'Поиск валюты',
  th: 'ค้นหาสกุลเงิน',
} as const
const symbols = ['●', '✕', '△', 'Ⅱ'] as const

export function CraftingRules() {
  const { locale, name, t } = useI18n()
  const [heading, ...labels] = copy[locale]
  const close = labels.pop()
  const lines = explanations[locale]
  const dialog = useRef<HTMLDialogElement>(null)
  const opener = useRef<HTMLButtonElement>(null)
  const search = useRef<HTMLInputElement>(null)
  const [query, setQuery] = useState('')
  const [selected, select] = useState<WorkbenchResource | null>(null)
  const [category, setCategory] = useState<(typeof materialTabs)[number]['id']>(
    materialTabs[0].id,
  )
  const categories = materialTabs.map((tab) => ({
    ...tab,
    rows: resources.filter(
      (resource) =>
        resource.category === tab.id &&
        matchesGameName(resource.id, resource.name, query, locale),
    ),
  }))
  const active =
    categories.find((tab) => tab.id === category && tab.rows.length) ??
    categories.find((tab) => tab.rows.length)
  const routeRules = acquisitionRouteMessages[locale]
  const limitations = {
    exalt: routeRules.ordinaryWeightRule,
    perfectExalt: routeRules.ordinaryWeightRule,
    previewExalt: routeRules.ordinaryWeightRule,
    chaos: routeRules.repeatRule,
    fracture: routeRules.fractureRule,
    bone: priceMessages[locale].assumedReveal,
  } as const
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
          setQuery('')
          setCategory(materialTabs[0]!.id)
          opener.current?.focus()
        }}
      >
        <header>
          <h3>{heading}</h3>
          <button type="button" onClick={() => dialog.current?.close()}>
            {close}
          </button>
        </header>
        <input
          ref={search}
          type="search"
          aria-label={searchLabels[locale]}
          placeholder={searchLabels[locale]}
          value={query}
          onChange={(event) => {
            setQuery(event.target.value)
            select(null)
          }}
        />
        <p className="crafting-rules__legend">
          {symbols.map((symbol, i) => (
            <span data-status={i} key={symbol}>
              {symbol} {labels[i]}
            </span>
          ))}
        </p>
        <div
          className="crafting-rules__categories"
          role="group"
          aria-label={heading}
        >
          {categories.map(({ id, label, rows }) => (
            <button
              key={id}
              type="button"
              aria-pressed={active?.id === id}
              disabled={!rows.length}
              onClick={() => {
                setCategory(id)
                select(null)
              }}
            >
              {id === 'Augments' ? label : t(`stash.${id}`)}
            </button>
          ))}
        </div>
        <ul className="crafting-rules__list" key={active?.id}>
          {active?.rows.map((resource) => {
            const { status: i, meaning } = craftingMaterialRule(resource)
            const open = selected === resource
            const limitation = Object.hasOwn(limitations, meaning)
              ? limitations[meaning as keyof typeof limitations]
              : lines[0]
            return (
              <li key={resource.id}>
                <button
                  type="button"
                  aria-expanded={open}
                  onClick={() => select(open ? null : resource)}
                >
                  <CurrencyImage {...resource} />
                  <span>{name(resource.id, resource.name)}</span>
                  <span data-status={i}>
                    {symbols[i]} {labels[i]}
                  </span>
                </button>
                {open && (
                  <section className="crafting-rules__details">
                    <ol>
                      {meaning === 'excluded' ? (
                        <li>{lines[1]}</li>
                      ) : meaning === 'hold' ? (
                        <li>{lines[2]}</li>
                      ) : (
                        <>
                          <li>
                            {craftingMaterialDescription(meaning, locale)}
                          </li>
                          <li>{limitation}</li>
                        </>
                      )}
                    </ol>
                    <MaterialDescription materialId={resource.id} />
                  </section>
                )}
              </li>
            )
          })}
        </ul>
      </dialog>
    </footer>
  )
}
