import type { Locale } from '../../shared/i18n/i18n'

export const releaseMessages: Record<
  Locale,
  { rune: string; pool: string; option: string }
> = {
  en: {
    rune: 'The installed rune’s 1.0 effect is unconfirmed.',
    pool: 'Ordinary modifier rolls unavailable · 1.0 values unconfirmed',
    option: 'Unavailable · 1.0 values unconfirmed',
  },
  ko: {
    rune: '해당 룬의 1.0 효과 미확정',
    pool: '일반 옵션 추첨 사용 불가 · 1.0 수치 미확정',
    option: '1.0 수치 미확정 · 사용 불가',
  },
  'zh-CN': {
    rune: '已镶嵌符文的 1.0 效果尚未确认。',
    pool: '普通词缀无法随机生成 · 1.0 数值尚未确认',
    option: '无法使用 · 1.0 数值尚未确认',
  },
  'zh-TW': {
    rune: '已鑲嵌符文的 1.0 效果尚未確認。',
    pool: '普通詞綴無法隨機生成 · 1.0 數值尚未確認',
    option: '無法使用 · 1.0 數值尚未確認',
  },
  ja: {
    rune: '装着したルーンの1.0での効果は未確認です。',
    pool: '通常モッドの抽選不可 · 1.0の数値は未確認',
    option: '使用不可 · 1.0の数値は未確認',
  },
  es: {
    rune: 'El efecto de la runa engarzada en 1.0 aún no se ha confirmado.',
    pool: 'Sorteo de modificadores normales no disponible · Valores de 1.0 sin confirmar',
    option: 'No disponible · Valores de 1.0 sin confirmar',
  },
  ru: {
    rune: 'Эффект установленной руны в 1.0 не подтверждён.',
    pool: 'Выбор обычных свойств недоступен · Значения в 1.0 не подтверждены',
    option: 'Недоступно · Значения в 1.0 не подтверждены',
  },
  th: {
    rune: 'ยังไม่ยืนยันผลของรูนที่ใส่ในเวอร์ชัน 1.0',
    pool: 'สุ่มม็อดทั่วไปไม่ได้ · ยังไม่ยืนยันค่าในเวอร์ชัน 1.0',
    option: 'ใช้ไม่ได้ · ยังไม่ยืนยันค่าในเวอร์ชัน 1.0',
  },
}
