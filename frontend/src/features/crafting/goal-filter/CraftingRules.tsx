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
const searchPolicy = {
  en: [
    'Currency rules',
    'Exalted Orbs that target a modifier come after objectives assigned to other crafting methods.',
    'Preparation comes earlier when it enables the next craft or improves the chance of preserving a goal.',
    'An Exalted finish uses one currency sequence. The search includes the actual orders in which the modifiers can roll.',
    'A sub-session shows a verified alternative whose continuation or result differs.',
  ],
  ko: [
    '화폐 규칙',
    '엑잘티드 오브로 목표 옵션을 노리는 작업은 다른 방식에 배정된 목표 작업을 마친 뒤 진행합니다.',
    '에센스의 교체 대상을 마련하거나 기존 목표의 보존 확률을 높이는 준비 작업은 먼저 할 수 있습니다.',
    '엑잘 마무리의 화폐 사용 순서는 하나로 정하고, 옵션이 붙는 실제 순서의 확률은 모두 계산합니다.',
    '다른 후속 제작이나 결과가 확인된 완주 대안은 서브세션에 표시합니다.',
  ],
  'zh-CN': [
    '通货规则',
    '用崇高石获取目标词缀时，先完成分配给其他制作方式的目标。',
    '能启用下一项制作或提高目标词缀保留概率的准备操作可以先做。',
    '崇高石收尾使用一个通货顺序，并计入词缀出现的实际顺序。',
    '子会话显示后续操作或结果不同且已经验证的完成路线。',
  ],
  'zh-TW': [
    '通貨規則',
    '用崇高石取得目標詞綴時，先完成分配給其他製作方式的目標。',
    '能啟用下一項製作或提高目標詞綴保留機率的準備操作可以先做。',
    '崇高石收尾使用一個通貨順序，並計入詞綴出現的實際順序。',
    '子工作階段顯示後續操作或結果不同且已驗證的完成路線。',
  ],
  ja: [
    '通貨ルール',
    '目標モッドを狙う高貴のオーブは、ほかの手段に割り当てた目標を達成してから使います。',
    '次の加工を可能にしたり、目標モッドを残す確率を高めたりする準備は先に行えます。',
    '仕上げでは通貨の使用順を一つに決め、モッドが付く実際の順序を確率に含めます。',
    '後続の加工や結果が異なることを確認した完了経路をサブセッションに表示します。',
  ],
  es: [
    'Reglas de monedas',
    'Los orbes exaltados que buscan un modificador se usan después de cumplir los objetivos asignados a otros métodos.',
    'La preparación puede ir primero si habilita el siguiente paso o mejora la probabilidad de conservar un objetivo.',
    'El acabado con orbes exaltados fija la secuencia de monedas y cuenta los órdenes reales de aparición de los modificadores.',
    'Una subsesión muestra una alternativa verificada con otros pasos posteriores o un resultado distinto.',
  ],
  ru: [
    'Правила валюты',
    'Сферы возвышения для целевых свойств применяются после достижения целей, назначенных другим способам.',
    'Подготовку можно выполнять раньше, если она открывает следующий шаг или повышает шанс сохранить цель.',
    'На финальном этапе порядок сфер фиксирован. В расчёт входят все возможные порядки появления свойств.',
    'Подсеанс показывает проверенный вариант с другими дальнейшими действиями или итогом.',
  ],
  th: [
    'กฎสกุลเงิน',
    'ใช้ Exalted Orb เพื่อหาเป้าหมายหลังจากทำเป้าหมายของวิธีอื่นเสร็จแล้ว',
    'ทำขั้นเตรียมก่อนได้เมื่อช่วยให้ทำขั้นถัดไปได้หรือเพิ่มโอกาสรักษาม็อดเป้าหมาย',
    'แผนปิดท้ายกำหนดลำดับการใช้สกุลเงินหนึ่งแบบและรวมโอกาสของลำดับม็อดที่เกิดขึ้นจริง',
    'เซสชันย่อยแสดงทางเลือกที่ยืนยันว่าทำสำเร็จได้และมีขั้นถัดไปหรือผลต่างกัน',
  ],
} as const
const qualityPolicy = {
  en: 'An item’s own maximum quality is its base cap plus bonuses, up to 50%.',
  ko: '아이템 자체의 최대 품질은 기본 상한과 보너스를 합산해 계산하며, 합계가 50%를 넘더라도 실제 품질은 50%까지만 올릴 수 있습니다.',
  'zh-CN': '物品自身的最大品质是基础上限与加成之和，最高为 50%。',
  'zh-TW': '物品自身的最大品質是基礎上限與加成之和，最高為 50%。',
  ja: 'アイテム自体の最大品質は基本上限とボーナスの合計で、50%が上限です。',
  es: 'La calidad máxima propia del objeto suma el límite base y las bonificaciones, hasta el 50%.',
  ru: 'Максимальное качество самого предмета равно базовому пределу с бонусами и ограничено 50%.',
  th: 'คุณภาพสูงสุดของไอเทมคือเพดานพื้นฐานรวมกับโบนัส โดยเพิ่มได้ไม่เกิน 50%',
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
  const [tab, setTab] = useState<'search' | 'currency'>('search')
  const [currenciesHeading, ...policy] = searchPolicy[locale]
  const policyLines = [...policy, qualityPolicy[locale]]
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
    fracture: lines[1],
    bone: priceMessages[locale].assumedReveal,
  } as const
  return (
    <footer>
      <button
        type="button"
        ref={opener}
        onClick={() => {
          dialog.current?.showModal()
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
          setTab('search')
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
        <div className="crafting-rules__tabs" role="group" aria-label={heading}>
          <button
            type="button"
            aria-pressed={tab === 'search'}
            onClick={() => {
              setTab('search')
              select(null)
            }}
          >
            {heading}
          </button>
          <button
            type="button"
            aria-pressed={tab === 'currency'}
            onClick={() => {
              setTab('currency')
              requestAnimationFrame(() => search.current?.focus())
            }}
          >
            {currenciesHeading}
          </button>
        </div>
        {tab === 'search' ? (
          <ol className="crafting-rules__policy">
            {policyLines.map((rule) => (
              <li key={rule}>{rule}</li>
            ))}
          </ol>
        ) : (
          <>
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
                          {(meaning.toLowerCase().includes('exalt') ||
                            resource.category === 'Essence') && (
                            <>
                              <li>{policy[0]}</li>
                              <li>{policy[1]}</li>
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
          </>
        )}
      </dialog>
    </footer>
  )
}
