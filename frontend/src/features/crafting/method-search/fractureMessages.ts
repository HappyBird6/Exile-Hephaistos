import type { Locale } from '../../../shared/i18n/i18n'
type Copy = {
  total: string
  baseline: string
  outcome: string
  removal: string
  removedTarget: (number: number) => string
  consumedSlot: string
  removedNonTarget: string
  roll: string
  completion: string
  branch: string
}
export const fractureMessages: Record<Locale, Copy> = {
  en: {
    total: 'Fracture strategy',
    baseline: 'Without fracturing',
    outcome: 'Fractured modifier',
    removal: 'Observed removal',
    removedTarget: (n) => `Removed target ${n}`,
    consumedSlot: 'Consumed unrevealed desecrated slot',
    removedNonTarget: 'Removed a non-target modifier',
    roll: 'Chance of this fracture',
    completion: 'Completion after this fracture',
    branch: 'Selected branch',
  },
  ko: {
    total: '분열 전략 전체',
    baseline: '분열 미사용',
    outcome: '분열된 옵션',
    removal: '제거된 옵션',
    removedTarget: (n) => `목표 ${n} 제거`,
    consumedSlot: '미공개 훼손 슬롯 소모',
    removedNonTarget: '비목표 옵션 제거',
    roll: '이 옵션의 분열 확률',
    completion: '이 옵션 분열 후 완주 확률',
    branch: '선택한 분기',
  },
  'zh-CN': {
    total: '分裂策略整体',
    baseline: '不使用分裂',
    outcome: '被分裂的词缀',
    removal: '移除的词缀',
    removedTarget: (n) => `移除目标 ${n}`,
    consumedSlot: '消耗未揭示的亵渎词缀槽位',
    removedNonTarget: '移除非目标词缀',
    roll: '此词缀的分裂概率',
    completion: '此词缀分裂后的完成概率',
    branch: '所选分支',
  },
  'zh-TW': {
    total: '破裂策略整體',
    baseline: '不使用破裂',
    outcome: '被破裂的詞綴',
    removal: '移除的詞綴',
    removedTarget: (n) => `移除目標 ${n}`,
    consumedSlot: '消耗未揭示的褻瀆詞綴欄位',
    removedNonTarget: '移除非目標詞綴',
    roll: '此詞綴的破裂機率',
    completion: '此詞綴破裂後的完成機率',
    branch: '所選分支',
  },
  ja: {
    total: 'フラクチャー戦略全体',
    baseline: 'フラクチャーなし',
    outcome: 'フラクチャーされたモッド',
    removal: '取り除かれたモッド',
    removedTarget: (n) => `目標${n}を除去`,
    consumedSlot: '未公開の冒涜スロットを消費',
    removedNonTarget: '目標以外のモッドを除去',
    roll: 'このモッドが選ばれる確率',
    completion: 'このモッドのフラクチャー後の達成率',
    branch: '選択した分岐',
  },
  es: {
    total: 'Estrategia de fractura',
    baseline: 'Sin fracturar',
    outcome: 'Modificador fracturado',
    removal: 'Modificador eliminado',
    removedTarget: (n) => `Objetivo ${n} eliminado`,
    consumedSlot: 'Espacio de modificador profanado sin revelar consumido',
    removedNonTarget: 'Se eliminó un modificador ajeno al objetivo',
    roll: 'Probabilidad de esta fractura',
    completion: 'Probabilidad de completar tras esta fractura',
    branch: 'Rama seleccionada',
  },
  ru: {
    total: 'Стратегия раскола',
    baseline: 'Без раскола',
    outcome: 'Расколотое свойство',
    removal: 'Удалённое свойство',
    removedTarget: (n) => `Цель ${n} удалена`,
    consumedSlot: 'Израсходована ячейка нераскрытого очернённого свойства',
    removedNonTarget: 'Удалено нецелевое свойство',
    roll: 'Шанс раскола этого свойства',
    completion: 'Шанс завершения после такого раскола',
    branch: 'Выбранная ветвь',
  },
  th: {
    total: 'แผนการแตกร้าวโดยรวม',
    baseline: 'เมื่อไม่ใช้การแตกร้าว',
    outcome: 'ม็อดที่แตกร้าว',
    removal: 'ม็อดที่ถูกลบ',
    removedTarget: (n) => `ลบเป้าหมาย ${n}`,
    consumedSlot: 'ใช้ช่องม็อดสามานย์ที่ยังไม่เปิดเผย',
    removedNonTarget: 'ลบม็อดที่ไม่ใช่เป้าหมาย',
    roll: 'โอกาสที่ม็อดนี้จะแตกร้าว',
    completion: 'โอกาสสำเร็จหลังจากม็อดนี้แตกร้าว',
    branch: 'เส้นทางที่เลือก',
  },
}
