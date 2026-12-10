import type { Locale } from '../../../shared/i18n/i18n'

export const specialCraftMessages: Record<
  Locale,
  { grade: string; invalidPattern: string; noReveal: string }
> = {
  en: {
    grade: 'Currency grade',
    invalidPattern: 'Enter a valid, supported regular expression.',
    noReveal: 'There are no modifiers to reveal.',
  },
  ko: {
    grade: '화폐 등급',
    invalidPattern: '지원되는 올바른 정규식을 입력하세요.',
    noReveal: '드러낼 옵션이 없습니다.',
  },
  'zh-CN': {
    grade: '通货等级',
    invalidPattern: '请输入受支持的有效正则表达式。',
    noReveal: '没有可揭示的词缀。',
  },
  'zh-TW': {
    grade: '通貨等級',
    invalidPattern: '請輸入受支援的有效正規表示式。',
    noReveal: '沒有可揭示的詞綴。',
  },
  ja: {
    grade: '通貨の等級',
    invalidPattern: '対応している有効な正規表現を入力してください。',
    noReveal: '明らかにできるモッドがありません。',
  },
  es: {
    grade: 'Grado de moneda',
    invalidPattern: 'Introduce una expresión regular válida y compatible.',
    noReveal: 'No hay modificadores que revelar.',
  },
  ru: {
    grade: 'Ранг валюты',
    invalidPattern: 'Введите допустимое регулярное выражение.',
    noReveal: 'Нет свойств для раскрытия.',
  },
  th: {
    grade: 'ระดับสกุลเงิน',
    invalidPattern: 'ป้อนนิพจน์ทั่วไปที่ถูกต้องและรองรับ',
    noReveal: 'ไม่มีม็อดให้เปิดเผย',
  },
}
