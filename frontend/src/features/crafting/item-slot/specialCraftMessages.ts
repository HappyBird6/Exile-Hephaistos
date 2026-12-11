import type { Locale } from '../../../shared/i18n/i18n'

export const specialCraftMessages: Record<
  Locale,
  {
    grade: string
    invalidPattern: string
    noReveal: string
    changeStep: string
    modifierRanges: string
    exaltHint: string
    repeatHint: string
    revealHint: string
  }
> = {
  en: {
    changeStep: 'Change step',
    modifierRanges: 'Show modifier ranges',
    exaltHint:
      'Click the item, then choose an Exalted Orb grade and the modifier to add.',
    repeatHint:
      'Click the item to choose a Chaos Orb grade and either repeat the craft or select a replacement.',
    revealHint: 'Click the item to choose a hidden modifier and reveal it.',
    grade: 'Currency grade',
    invalidPattern: 'Enter a valid, supported regular expression.',
    noReveal: 'There are no modifiers to reveal.',
  },
  ko: {
    changeStep: '단계 변경',
    modifierRanges: '옵션 범위 표시',
    exaltHint:
      '아이템을 누른 뒤 엑잘티드 오브 등급과 추가할 옵션을 선택하세요.',
    repeatHint:
      '아이템을 누른 뒤 카오스 오브 등급과 반복 사용 또는 옵션 교체를 선택하세요.',
    revealHint: '아이템을 누른 뒤 숨겨진 옵션을 선택해 드러내세요.',
    grade: '화폐 등급',
    invalidPattern: '지원되는 올바른 정규식을 입력하세요.',
    noReveal: '드러낼 옵션이 없습니다.',
  },
  'zh-CN': {
    changeStep: '切换步骤',
    modifierRanges: '显示词缀范围',
    exaltHint: '点击物品，然后选择崇高石等级和要添加的词缀。',
    repeatHint: '点击物品，选择混沌石等级，然后选择重复制作或替换词缀。',
    revealHint: '点击物品，选择一个隐藏词缀并揭示。',
    grade: '通货等级',
    invalidPattern: '请输入受支持的有效正则表达式。',
    noReveal: '没有可揭示的词缀。',
  },
  'zh-TW': {
    changeStep: '切換步驟',
    modifierRanges: '顯示詞綴範圍',
    exaltHint: '點擊物品，再選擇崇高石等級與要新增的詞綴。',
    repeatHint: '點擊物品，選擇混沌石等級，再選擇重複製作或替換詞綴。',
    revealHint: '點擊物品，選擇一個隱藏詞綴並揭示。',
    grade: '通貨等級',
    invalidPattern: '請輸入受支援的有效正規表示式。',
    noReveal: '沒有可揭示的詞綴。',
  },
  ja: {
    changeStep: 'ステップ切り替え',
    modifierRanges: 'モッドの範囲を表示',
    exaltHint:
      'アイテムをクリックし、崇高のオーブの等級と追加するモッドを選択します。',
    repeatHint:
      'アイテムをクリックして混沌のオーブの等級を選び、クラフトの繰り返しかモッドの置換を選びます。',
    revealHint: 'アイテムをクリックし、公開する隠しモッドを選択します。',
    grade: '通貨の等級',
    invalidPattern: '対応している有効な正規表現を入力してください。',
    noReveal: '明らかにできるモッドがありません。',
  },
  es: {
    changeStep: 'Cambiar de paso',
    modifierRanges: 'Mostrar rangos de modificadores',
    exaltHint:
      'Haz clic en el objeto y elige el rango del orbe exaltado y el modificador que quieras añadir.',
    repeatHint:
      'Haz clic en el objeto, elige el rango del orbe de caos y escoge repetir o reemplazar un modificador.',
    revealHint:
      'Haz clic en el objeto y elige un modificador oculto para revelarlo.',
    grade: 'Grado de moneda',
    invalidPattern: 'Introduce una expresión regular válida y compatible.',
    noReveal: 'No hay modificadores que revelar.',
  },
  ru: {
    changeStep: 'Сменить шаг',
    modifierRanges: 'Показать диапазоны свойств',
    exaltHint:
      'Нажмите на предмет, затем выберите ранг сферы возвышения и добавляемое свойство.',
    repeatHint:
      'Нажмите на предмет, выберите ранг сферы хаоса и повторение или замену свойства.',
    revealHint:
      'Нажмите на предмет и выберите скрытое свойство, чтобы раскрыть его.',
    grade: 'Ранг валюты',
    invalidPattern: 'Введите допустимое регулярное выражение.',
    noReveal: 'Нет свойств для раскрытия.',
  },
  th: {
    changeStep: 'เปลี่ยนขั้นตอน',
    modifierRanges: 'แสดงช่วงค่าของม็อด',
    exaltHint: 'คลิกไอเทม แล้วเลือกระดับ Exalted Orb และม็อดที่ต้องการเพิ่ม',
    repeatHint:
      'คลิกไอเทมเพื่อเลือกระดับ Chaos Orb แล้วเลือกทำซ้ำหรือแทนที่ม็อด',
    revealHint: 'คลิกไอเทม แล้วเลือกม็อดที่ซ่อนอยู่เพื่อเปิดเผย',
    grade: 'ระดับสกุลเงิน',
    invalidPattern: 'ป้อนนิพจน์ทั่วไปที่ถูกต้องและรองรับ',
    noReveal: 'ไม่มีม็อดให้เปิดเผย',
  },
}
