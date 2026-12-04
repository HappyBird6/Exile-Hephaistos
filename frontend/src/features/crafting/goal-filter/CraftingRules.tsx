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
import { isOrdinaryCatalyst } from './testRouteGoal'
import { visibilityPolicy } from '../stash/visibilityPolicy'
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
    'The search considers this material when the item and objective allow its effect.',
    'The search leaves it out when the effect cannot advance the objective or would break a protected condition.',
    'The search does not offer this material in the current policy.',
    'The search does not guarantee a route using this material.',
  ],
  ko: [
    '아이템 상태와 목표가 효과를 허용하면 탐색 후보에 넣습니다.',
    '목표에 도움이 되지 않거나 보호 조건을 깨는 경우 제외합니다.',
    '현재 탐색 정책에서는 이 재료를 후보로 제공하지 않습니다.',
    '현재 탐색에서는 이 재료를 사용하는 경로를 보장하지 않습니다.',
  ],
  'zh-CN': [
    '物品状态和目标允许该效果时，搜索会考虑此材料。',
    '效果无法推进目标或会破坏保护条件时，搜索会排除它。',
    '当前搜索策略不提供此材料。',
    '当前搜索不保证提供使用此材料的路线。',
  ],
  'zh-TW': [
    '物品狀態和目標允許此效果時，搜尋會考慮此材料。',
    '效果無法推進目標或會破壞保護條件時，搜尋會排除它。',
    '目前搜尋策略不提供此材料。',
    '目前搜尋不保證提供使用此材料的路線。',
  ],
  ja: [
    'アイテムの状態と目標に合う場合に候補になります。',
    '目標に近づけない場合や保護条件を崩す場合は除外します。',
    '現在の探索方針ではこの素材を候補に含めません。',
    'この素材を使う経路が見つかるとは限りません。',
  ],
  es: [
    'La búsqueda considera el material si el objeto y el objetivo permiten su efecto.',
    'Lo descarta si no acerca al objetivo o rompe una condición protegida.',
    'La política de búsqueda actual no ofrece este material.',
    'La búsqueda no garantiza una ruta que use este material.',
  ],
  ru: [
    'Поиск учитывает материал, когда состояние предмета и цель допускают его эффект.',
    'Материал исключается, если он мешает цели или нарушает защищённое условие.',
    'Текущая политика поиска не предлагает этот материал.',
    'Поиск не гарантирует маршрут с этим материалом.',
  ],
  th: [
    'ระบบจะพิจารณาวัสดุนี้เมื่อสภาพไอเทมและเป้าหมายรองรับผลของมัน',
    'ระบบจะข้ามวัสดุที่ไม่ช่วยให้ถึงเป้าหมายหรือละเมิดเงื่อนไขที่ป้องกันไว้',
    'นโยบายค้นหาปัจจุบันไม่เสนอวัสดุนี้',
    'ระบบไม่รับประกันว่าจะพบเส้นทางที่ใช้วัสดุนี้',
  ],
} as const

const conditions = {
  en: [
    'Adds a needed affix or a sacrificial affix when a Rare item has a free slot.',
    'Looks for a target on a Rare item with an eligible modifier to replace.',
    'Rerolls values when the current tiers can reach the target range.',
  ],
  ko: [
    '희귀 아이템에 빈자리가 있으면 목표 옵션을 노리거나, 다음 에센스로 교체할 더미를 추가합니다.',
    '희귀 아이템에 교체할 수 있는 옵션이 있으면 그 자리에 목표 옵션을 노립니다.',
    '현재 티어의 수치 범위에서 목표에 도달할 수 있으면 수치를 다시 굴립니다.',
  ],
  'zh-CN': [
    '稀有物品有空位时，尝试添加目标词缀或供后续替换的词缀。',
    '稀有物品有可替换词缀时，尝试获得目标词缀。',
    '当前阶级的数值可达到目标范围时，重骰数值。',
  ],
  'zh-TW': [
    '稀有物品有空位時，嘗試加入目標詞綴或供後續替換的詞綴。',
    '稀有物品有可替換詞綴時，嘗試取得目標詞綴。',
    '目前階級的數值可達到目標範圍時，重骰數值。',
  ],
  ja: [
    'レアアイテムに空きがあれば、目標のモッドや後で置換するモッドを追加します。',
    'レアアイテムに置換できるモッドがあれば、目標のモッドを狙います。',
    '現在のティアが目標範囲に届く場合に数値を振り直します。',
  ],
  es: [
    'Añade un modificador objetivo o de sacrificio si un objeto raro tiene espacio.',
    'Busca el modificador objetivo si el objeto raro tiene uno que se pueda sustituir.',
    'Vuelve a tirar los valores si los rangos actuales alcanzan el objetivo.',
  ],
  ru: [
    'Добавляет целевое или расходное свойство, если на редком предмете есть место.',
    'Ищет целевое свойство, когда у редкого предмета есть заменяемое свойство.',
    'Перебрасывает значения, если текущие уровни свойств позволяют достичь цели.',
  ],
  th: [
    'เพิ่มม็อดเป้าหมายหรือม็อดสำหรับสละเมื่อไอเทมแรร์มีช่องว่าง',
    'ค้นหาม็อดเป้าหมายเมื่อไอเทมแรร์มีม็อดที่แทนที่ได้',
    'สุ่มค่าใหม่เมื่อระดับม็อดปัจจุบันไปถึงช่วงเป้าหมายได้',
  ],
} as const

const symbols = ['●', '✕', '△', 'Ⅱ'] as const
const used = new Set([
  'Exalted_Orb',
  'Chaos_Orb',
  'Regal_Orb',
  'Orb_of_Transmutation',
  'Orb_of_Augmentation',
])
const conditional =
  /^(Greater_(Exalted|Chaos|Regal)_Orb|Perfect_(Exalted|Chaos|Regal)_Orb|Divine_Orb|Orb_of_Annulment|Fracturing_Orb|Preserved_(?:Rib|Jawbone|Collarbone))$/
// Synchronize the material families with the supported paths in RecipeMoves.
function status(resource: WorkbenchResource) {
  const { id, category } = resource
  if (
    !visibilityPolicy(resource) ||
    /^(Lesser_Essence_|Gnawed_|Ancient_)/.test(id)
  )
    return 1
  if (used.has(id)) return 0
  if (
    conditional.test(id) ||
    ['Essence', 'Alloy', 'Liquid_Emotions', 'Augments'].includes(category) ||
    isOrdinaryCatalyst(id) ||
    (category === 'Omen' &&
      /Annulment|Exaltation|Whittling|Crystallisation|Necromancy|Dextral|Sinistral|Light/.test(
        id,
      ))
  )
    return 2
  return 3
}

function selectedRule(id: string | undefined, copy: readonly string[]) {
  if (id?.endsWith('Exalted_Orb')) return copy[0]
  if (id?.endsWith('Chaos_Orb')) return copy[1]
  if (id === 'Divine_Orb') return copy[2]
}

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
  const useCondition =
    selectedRule(selected?.id, conditions[locale]) ?? lines[0]
  const routeRules = acquisitionRouteMessages[locale]
  const id = selected?.id
  const limitation = id?.endsWith('Exalted_Orb')
    ? routeRules.ordinaryWeightRule
    : id?.endsWith('Chaos_Orb')
      ? routeRules.repeatRule
      : id === 'Fracturing_Orb'
        ? routeRules.fractureRule
        : id?.startsWith('Preserved_')
          ? priceMessages[locale].assumedReveal
          : lines[1]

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
                      const i = status(resource)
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
        {selected && (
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
              {status(selected) === 1 ? (
                <li>{lines[2]}</li>
              ) : status(selected) === 3 ? (
                <li>{lines[3]}</li>
              ) : (
                <>
                  <li>{useCondition}</li>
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
