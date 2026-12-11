import type { GoalFilterLanguage } from './i18n'

export const goalTierMessages: Record<
  GoalFilterLanguage,
  { minimum: string; any: string; previous: string; unavailable: string }
> = {
  ko: {
    minimum: '최소 티어',
    any: '티어 제한 없음',
    previous: '이전 수치 조건',
    unavailable: '이 베이스와 옵션에는 선택한 티어가 없습니다.',
  },
  en: {
    minimum: 'Minimum tier',
    any: 'Any tier',
    previous: 'Previous value range',
    unavailable:
      'This tier is not defined for this modifier on the selected base.',
  },
  'zh-CN': {
    minimum: '最低阶级',
    any: '不限阶级',
    previous: '旧数值范围',
    unavailable: '所选基底的此词缀没有该阶级。',
  },
  'zh-TW': {
    minimum: '最低階級',
    any: '不限階級',
    previous: '舊數值範圍',
    unavailable: '所選基底的此詞綴沒有該階級。',
  },
  ja: {
    minimum: '最低ティア',
    any: 'ティア指定なし',
    previous: '以前の数値範囲',
    unavailable: '選択したベースのこのモッドにそのティアはありません。',
  },
  es: {
    minimum: 'Grado mínimo',
    any: 'Cualquier grado',
    previous: 'Rango anterior',
    unavailable:
      'Este grado no está definido para ese modificador en la base seleccionada.',
  },
  ru: {
    minimum: 'Минимальный ранг',
    any: 'Любой ранг',
    previous: 'Прежний диапазон',
    unavailable: 'У этого свойства на выбранной основе нет такого ранга.',
  },
  th: {
    minimum: 'ระดับขั้นต่ำ',
    any: 'ทุกระดับ',
    previous: 'ช่วงค่าเดิม',
    unavailable: 'ม็อดนี้ไม่มีระดับดังกล่าวบนไอเทมพื้นฐานที่เลือก',
  },
}
