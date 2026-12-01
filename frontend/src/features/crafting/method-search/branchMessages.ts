export const branchMessages = {
  en: {
    sessions: 'Sub-sessions',
    examplesOmitted:
      'Some sub-session examples were omitted because the calculation limit was reached.',
    unreachable: 'Unreachable',
    missed: 'No target modifier gained',
    remainingSlots: 'Remaining unrevealed slots',
    removedQualityCap: 'Removed temporary maximum quality modifier',
  },
  ko: {
    sessions: '서브세션',
    examplesOmitted: '일부 서브세션 예시는 예산 한도로 생략했습니다.',
    unreachable: '도달불가',
    missed: '목표 옵션 미획득',
    remainingSlots: '남은 미공개 슬롯',
    removedQualityCap: '임시 최대 품질 옵션 제거',
  },
  'zh-CN': {
    sessions: '子会话',
    examplesOmitted: '已达到计算上限，部分子会话示例已省略。',
    unreachable: '无法到达',
    missed: '未获得目标词缀',
    remainingSlots: '剩余未揭示词缀位',
    removedQualityCap: '已移除临时品质上限词缀',
  },
  'zh-TW': {
    sessions: '子工作階段',
    examplesOmitted: '已達計算上限，部分子工作階段範例已省略。',
    unreachable: '無法到達',
    missed: '未獲得目標詞綴',
    remainingSlots: '剩餘未揭露詞綴欄位',
    removedQualityCap: '已移除臨時品質上限詞綴',
  },
  ja: {
    sessions: 'サブセッション',
    examplesOmitted:
      '計算上限に達したため、一部のサブセッションの例を省略しました。',
    unreachable: '到達不可',
    missed: '目標モッドを獲得できず',
    remainingSlots: '残りの未公開スロット',
    removedQualityCap: '一時的な品質上限モッドを除去',
  },
  es: {
    sessions: 'Subsesiones',
    examplesOmitted:
      'Se han omitido algunos ejemplos de subsesiones al alcanzar el límite de cálculo.',
    unreachable: 'Inalcanzable',
    missed: 'No se obtuvo un modificador objetivo',
    remainingSlots: 'Espacios sin revelar restantes',
    removedQualityCap: 'Se eliminó el modificador temporal de calidad máxima',
  },
  ru: {
    sessions: 'Подсессии',
    examplesOmitted:
      'Достигнут лимит расчёта. Некоторые примеры подсессий пропущены.',
    unreachable: 'Недостижимо',
    missed: 'Целевое свойство не получено',
    remainingSlots: 'Оставшиеся нераскрытые ячейки',
    removedQualityCap: 'Удалено временное свойство максимального качества',
  },
  th: {
    sessions: 'เซสชันย่อย',
    examplesOmitted:
      'ละเว้นตัวอย่างเซสชันย่อยบางส่วนเนื่องจากถึงขีดจำกัดการคำนวณแล้ว',
    unreachable: 'ไปต่อไม่ได้',
    missed: 'ไม่ได้รับม็อดเป้าหมาย',
    remainingSlots: 'ช่องที่ยังไม่เปิดเผยที่เหลือ',
    removedQualityCap: 'นำม็อดคุณภาพสูงสุดชั่วคราวออก',
  },
} as const
