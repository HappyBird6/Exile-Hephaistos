import type { Locale } from '../../../shared/i18n/i18n'

export const startInputMessages = {
  en: {
    value: 'Value',
    invalid: 'Check the item text. Your original text is preserved.',
    unchecked: 'Check the edited text before starting.',
    reviewRuneEffects: 'Review the rune effects for the current catalog.',
    draftRuneEffects: 'In your draft',
    currentRuneEffects: 'Current rune effects',
    applyRuneEffects: 'Use current rune effects',
    base: 'This item base is not supported.',
    range: 'Enter a whole number in this range:',
    large: 'Item text is too long. Your original text is preserved.',
  },
  ko: {
    value: '수치',
    invalid: '아이템 텍스트를 확인하세요. 원문은 보존됩니다.',
    unchecked: '제작 전에 수정한 텍스트를 확인하세요.',
    reviewRuneEffects: '현재 카탈로그의 룬 효과를 확인하세요.',
    draftRuneEffects: '초안의 룬 효과',
    currentRuneEffects: '현재 룬 효과',
    applyRuneEffects: '현재 룬 효과 반영',
    base: '아직 지원하지 않는 아이템 베이스입니다.',
    range: '이 범위 안의 정수를 입력하세요:',
    large: '아이템 텍스트가 너무 깁니다. 원문은 보존됩니다.',
  },
  'zh-CN': {
    value: '数值',
    invalid: '请检查物品文本。原文已保留。',
    unchecked: '开始前请检查修改后的文本。',
    reviewRuneEffects: '请查看当前目录中的符文效果。',
    draftRuneEffects: '草稿中的符文效果',
    currentRuneEffects: '当前符文效果',
    applyRuneEffects: '使用当前符文效果',
    base: '暂不支持此物品底材。',
    mapping: '目前仅能使用Solar Amulet文本进行制作。原文已保留。',
    range: '请输入此范围内的整数：',
    large: '物品文本过长。原文已保留。',
  },
  'zh-TW': {
    value: '數值',
    invalid: '請檢查物品文字。原文已保留。',
    unchecked: '開始前請檢查修改後的文字。',
    reviewRuneEffects: '請查看目前目錄中的符文效果。',
    draftRuneEffects: '草稿中的符文效果',
    currentRuneEffects: '目前符文效果',
    applyRuneEffects: '使用目前符文效果',
    base: '暫不支援此物品基底。',
    mapping: '目前僅能使用Solar Amulet文字進行製作。原文已保留。',
    range: '請輸入此範圍內的整數：',
    large: '物品文字過長。原文已保留。',
  },
  ja: {
    value: '数値',
    invalid: 'アイテムテキストを確認してください。原文は保持されています。',
    unchecked: '開始前に編集したテキストを確認してください。',
    reviewRuneEffects: '現在のカタログのルーン効果を確認してください。',
    draftRuneEffects: '下書きのルーン効果',
    currentRuneEffects: '現在のルーン効果',
    applyRuneEffects: '現在のルーン効果を反映',
    base: 'このアイテムベースは未対応です。',
    range: 'この範囲の整数を入力してください：',
    large: 'アイテムテキストが長すぎます。原文は保持されています。',
  },
  es: {
    value: 'Valor',
    invalid: 'Comprueba el texto del objeto. Se conservó el original.',
    unchecked: 'Comprueba el texto editado antes de empezar.',
    reviewRuneEffects: 'Revisa los efectos de runa del catálogo actual.',
    draftRuneEffects: 'Efectos de runa del borrador',
    currentRuneEffects: 'Efectos de runa actuales',
    applyRuneEffects: 'Usar los efectos de runa actuales',
    base: 'Esta base de objeto aún no es compatible.',
    range: 'Introduce un entero en este rango:',
    large: 'El texto del objeto es demasiado largo. Se conservó el original.',
  },

  ru: {
    value: 'Значение',
    invalid: 'Проверьте текст предмета. Исходный текст сохраняется.',
    unchecked: 'Перед началом работы проверьте отредактированный текст.',
    reviewRuneEffects: 'Проверьте эффекты рун по текущему каталогу.',
    draftRuneEffects: 'Эффекты рун в черновике',
    currentRuneEffects: 'Текущие эффекты рун',
    applyRuneEffects: 'Использовать текущие эффекты рун',
    base: 'Эта база предметов не поддерживается.',
    range: 'Введите целое число в этом диапазоне:',
    large: 'Текст предмета слишком длинный. Исходный текст сохраняется.',
  },
  th: {
    value: 'ความคุ้มค่า',
    invalid: 'ตรวจสอบข้อความไอเทม ข้อความต้นฉบับของคุณจะถูกเก็บรักษาไว้',
    unchecked: 'ตรวจสอบข้อความที่แก้ไขก่อนเริ่ม',
    reviewRuneEffects: 'ตรวจสอบเอฟเฟกต์รูนตามแค็ตตาล็อกปัจจุบัน',
    draftRuneEffects: 'เอฟเฟกต์รูนในฉบับร่าง',
    currentRuneEffects: 'เอฟเฟกต์รูนปัจจุบัน',
    applyRuneEffects: 'ใช้เอฟเฟกต์รูนปัจจุบัน',
    base: 'ไม่รองรับฐานรายการนี้',
    range: 'ป้อนจำนวนเต็มในช่วงนี้:',
    large: 'ข้อความไอเทมยาวเกินไป ข้อความต้นฉบับของคุณจะถูกเก็บรักษาไว้',
  },
}
export function startInputIssue(issue: string, locale: Locale) {
  const t = startInputMessages[locale]
  const range = issue.match(
    /^Roll must be an integer from (-?\d+) to (-?\d+)\.$/,
  )
  if (range) return `${t.range} ${range[1]}–${range[2]}`
  if (issue.startsWith('Unknown or unsupported base.')) return t.base
  if (issue.startsWith('Item text exceeds')) return t.large
  if (issue === 'Check the edited text before starting.') return t.unchecked
  if (/^[A-Z_]+$/.test(issue) || issue.startsWith('Item check failed.'))
    return t.invalid
  return issue
}
