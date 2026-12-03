import type { Locale } from '../../../shared/i18n/i18n'

export const acquisitionRouteMessages: Record<
  Locale,
  {
    variants: string
    card: string
    order: string
    save: string
    transferError: string
    chance: string
    example: string
    minimumChance: string
    maximumPrice: string
    unlimited: string
    ordinaryWeightRule: string
    repeatRule: string
    fractureRule: string
    rules: string
    costs: string
    fracture: string
    showLucky: string
    noFilteredRoutes: string
    empty: string
  }
> = {
  en: {
    variants: 'Version',
    minimumChance: 'Minimum success chance',
    maximumPrice: 'Maximum cost (ex)',
    unlimited: 'No limit',
    ordinaryWeightRule:
      'Natural modifiers with a published weight of 1 use an estimated weight of 250 per tier.',
    repeatRule: 'Repeat costs use the expected number of attempts.',
    fractureRule: 'The strategy combines mutually exclusive fracture outcomes.',
    rules: 'Calculation rules',
    costs: 'Cost breakdown',
    fracture: 'Fracture',
    showLucky: 'Chance routes',
    noFilteredRoutes: 'No routes match these filters.',
    save: 'Save to session library',
    transferError: 'Could not open this session. Please try again.',
    card: 'Target {n}',
    order: 'Modifier acquisition order',
    example: 'Example item',
    chance: 'Route success chance',
    empty: 'No matching crafting route found.',
  },
  ko: {
    variants: '버전',
    minimumChance: '최소 성공 확률',
    maximumPrice: '최대 비용 (ex)',
    unlimited: '제한 없음',
    ordinaryWeightRule:
      '일반 옵션의 공개 가중치가 1인 경우 각 티어의 가중치를 250으로 가정합니다.',
    repeatRule: '반복 화폐 비용은 기대 사용 횟수로 계산합니다.',
    fractureRule:
      '분열 전략 전체 확률은 서로 배타적인 결과의 완주 확률을 합산합니다.',
    rules: '계산 규칙',
    costs: '비용 세부사항',
    fracture: '분열',
    showLucky: '우연성',
    noFilteredRoutes: '필터에 맞는 경로가 없습니다.',
    save: '세션 보관함에 저장',
    transferError: '세션을 열 수 없습니다. 다시 시도해 주세요.',
    card: '목표 {n}',
    order: '옵션 획득 순서',
    example: '아이템 예시',
    chance: '경로 성공 확률',
    empty: '조건에 맞는 제작 경로를 찾지 못했습니다.',
  },
  'zh-CN': {
    variants: '版本',
    minimumChance: '最低成功率',
    maximumPrice: '最高费用（ex）',
    unlimited: '不限',
    ordinaryWeightRule:
      '普通词缀的公开权重为 1 时，每个阶级按估算权重 250 计算。',
    repeatRule: '重复制作费用按预期次数计算。',
    fractureRule: '分裂策略合计互斥结果的完成概率。',
    rules: '计算规则',
    costs: '费用明细',
    fracture: '分裂',
    showLucky: '偶然性',
    noFilteredRoutes: '没有符合筛选条件的路线。',
    save: '保存到会话库',
    transferError: '无法打开会话，请重试。',
    card: '目标 {n}',
    order: '词缀获取顺序',
    example: '物品示例',
    chance: '路线成功率',
    empty: '未找到符合条件的制作路线。',
  },
  'zh-TW': {
    variants: '版本',
    minimumChance: '最低成功率',
    maximumPrice: '最高費用（ex）',
    unlimited: '不限',
    ordinaryWeightRule:
      '一般詞綴的公開權重為 1 時，每個階級按估計權重 250 計算。',
    repeatRule: '重複製作費用按預期次數計算。',
    fractureRule: '分裂策略合計互斥結果的完成機率。',
    rules: '計算規則',
    costs: '費用明細',
    fracture: '分裂',
    showLucky: '偶然性',
    noFilteredRoutes: '沒有符合篩選條件的路線。',
    save: '儲存至工作階段庫',
    transferError: '無法開啟工作階段，請再試一次。',
    card: '目標 {n}',
    order: '詞綴取得順序',
    example: '物品範例',
    chance: '路線成功率',
    empty: '未找到符合條件的製作路線。',
  },
  ja: {
    variants: 'バージョン',
    minimumChance: '最低成功率',
    maximumPrice: '費用の上限（ex）',
    unlimited: '制限なし',
    ordinaryWeightRule:
      '通常モッドの公開ウェイトが 1 の場合、各ティアのウェイトを 250 と仮定します。',
    repeatRule: '反復の費用には期待使用回数を使います。',
    fractureRule: '戦略全体では排他的な分岐の完成確率を合計します。',
    rules: '計算ルール',
    costs: '費用内訳',
    fracture: 'フラクチャー',
    showLucky: '偶然性',
    noFilteredRoutes: '条件に合う経路がありません。',
    save: 'セッション一覧に保存',
    transferError: 'セッションを開けませんでした。もう一度お試しください。',
    card: '目標 {n}',
    order: 'モッドの獲得順',
    example: 'アイテム例',
    chance: '経路の成功率',
    empty: '条件に合う製作経路が見つかりませんでした。',
  },
  es: {
    variants: 'Versión',
    minimumChance: 'Probabilidad mínima de éxito',
    maximumPrice: 'Coste máximo (ex)',
    unlimited: 'Sin límite',
    ordinaryWeightRule:
      'Para los modificadores normales con peso publicado de 1, se estima un peso de 250 por nivel.',
    repeatRule:
      'El coste de las repeticiones usa el número esperado de intentos.',
    fractureRule:
      'La estrategia suma las probabilidades de completar ramas excluyentes.',
    rules: 'Reglas de cálculo',
    costs: 'Desglose de costes',
    fracture: 'Fractura',
    showLucky: 'Azar',
    noFilteredRoutes: 'Ninguna ruta coincide con estos filtros.',
    save: 'Guardar en la biblioteca de sesiones',
    transferError: 'No se pudo abrir la sesión. Vuelve a intentarlo.',
    card: 'Objetivo {n}',
    order: 'Orden de obtención de modificadores',
    example: 'Objeto de ejemplo',
    chance: 'Probabilidad de éxito de la ruta',
    empty:
      'No se ha encontrado ninguna ruta de fabricación para estos criterios.',
  },
  ru: {
    variants: 'Версия',
    minimumChance: 'Минимальный шанс успеха',
    maximumPrice: 'Максимальная стоимость (ex)',
    unlimited: 'Без ограничения',
    ordinaryWeightRule:
      'Для обычных свойств с опубликованным весом 1 используется оценочный вес 250 на каждом тире.',
    repeatRule: 'Расход повторных попыток рассчитан по их ожидаемому числу.',
    fractureRule:
      'Стратегия суммирует шансы завершения взаимоисключающих ветвей.',
    rules: 'Правила расчёта',
    costs: 'Расходы по этапам',
    fracture: 'Раскол',
    showLucky: 'Случайность',
    noFilteredRoutes: 'Нет путей, соответствующих фильтрам.',
    save: 'Сохранить в библиотеку сессий',
    transferError: 'Не удалось открыть сессию. Попробуйте ещё раз.',
    card: 'Цель {n}',
    order: 'Порядок получения свойств',
    example: 'Пример предмета',
    chance: 'Вероятность успеха пути',
    empty: 'Подходящий путь создания не найден.',
  },
  th: {
    variants: 'เวอร์ชัน',
    minimumChance: 'โอกาสสำเร็จขั้นต่ำ',
    maximumPrice: 'ค่าใช้จ่ายสูงสุด (ex)',
    unlimited: 'ไม่จำกัด',
    ordinaryWeightRule:
      'ม็อดปกติที่มีค่าน้ำหนักเผยแพร่เป็น 1 จะใช้ค่าน้ำหนักประมาณ 250 ต่อเทียร์',
    repeatRule: 'ค่าใช้จ่ายในการทำซ้ำคำนวณจากจำนวนครั้งที่คาดไว้',
    fractureRule: 'กลยุทธ์รวมโอกาสสำเร็จของผลลัพธ์ที่เกิดพร้อมกันไม่ได้',
    rules: 'กฎการคำนวณ',
    costs: 'รายละเอียดค่าใช้จ่าย',
    fracture: 'แตกหัก',
    showLucky: 'ความบังเอิญ',
    noFilteredRoutes: 'ไม่มีเส้นทางที่ตรงกับตัวกรองเหล่านี้',
    save: 'บันทึกลงคลังเซสชัน',
    transferError: 'เปิดเซสชันไม่ได้ โปรดลองอีกครั้ง',
    card: 'เป้าหมาย {n}',
    order: 'ลำดับการได้รับม็อด',
    example: 'ตัวอย่างไอเทม',
    chance: 'โอกาสสำเร็จของเส้นทาง',
    empty: 'ไม่พบเส้นทางการคราฟต์ตามเงื่อนไข',
  },
}
