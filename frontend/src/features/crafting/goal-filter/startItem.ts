import type { Definition, Initial } from '../craftingApi'
import type { ConcreteItem, DesecratedSlot } from '../workbenchApi'
import { rolledText } from '../workbenchApi'
import {
  isExplicitOption,
  stateModifierAffix,
  type ItemCardData,
} from '../itemCardData'
import { localizedModifierText } from '../localizedModifiers'
import {
  hasVerifiedClipboardValues,
  modifierClipboardText,
} from '../item-text/modifierClipboardText'
import { grantedSkillLine } from '../itemObservations'
import { augmentEffectText } from '../augmentEffects'
import { bondedEnabled } from '../bonded'
import { supportsConcreteStateShape } from '../workbenchStateShape'
import {
  baseSlugs,
  baseTexts,
  legacyBaseKeys,
  newBaseSelectionAllowed,
} from '../baseRegistry'
import type { WorkbenchBaseKey } from '../baseRegistry'
import {
  isWorkbenchJewel,
  jewelCapacity,
  reviewedBasicJewel,
} from '../basicJewel'

export type StartBase = readonly [WorkbenchBaseKey, string, string]
export const startBases: readonly StartBase[] = [
  ...new Set([
    ...legacyBaseKeys,
    ...(Object.keys(baseSlugs) as WorkbenchBaseKey[]),
  ]),
]
  .filter(newBaseSelectionAllowed)
  .map((key) => {
    const [itemClass, , name] = baseTexts[key].split('\n', 3)
    return [key, itemClass!.slice('Item Class: '.length), name!]
  })
// Exact aliases already accepted by the item parser/mapper contracts. No name guessing.
export function startClassMatches(expected: string, actual: string): boolean {
  return expected === actual || (expected === 'Amulets' && actual === 'Amulet')
}

export function startItemIssues(
  initial: Initial,
  item: ConcreteItem,
): string[] {
  const issues: string[] = []
  if (
    !supportsConcreteStateShape(item) ||
    item.conditions.length ||
    item.catalystQuality != null
  )
    issues.push(
      'Special conditions and quality are not supported by this editor.',
    )
  if (
    item.baseItemId !== initial.state.baseItemId ||
    item.snapshotId !== initial.state.snapshotId
  )
    issues.push(
      'Item and selected catalog must have the same base and snapshot.',
    )
  if (
    !Number.isInteger(item.itemLevel) ||
    item.itemLevel < 1 ||
    item.itemLevel > 100
  )
    issues.push('Item level must be an integer from 1 to 100.')
  if (
    item.implicits.length !== initial.state.implicits.length ||
    item.implicits.some(
      (m, i) => m.modifierId !== initial.state.implicits[i]?.modifierId,
    )
  )
    issues.push('Implicits must match the selected server base.')
  if (
    item.implicits.some((m) => m.fractured) ||
    item.explicits.filter((m) => m.fractured).length > 1 ||
    (item.explicits.some((m) => m.fractured) &&
      (item.rarity !== 'RARE' || isWorkbenchJewel(item.baseItemId)))
  )
    issues.push(
      'Only one fractured explicit on a supported Rare equipment item is allowed.',
    )
  if (
    item.desecrated?.length &&
    (item.rarity !== 'RARE' ||
      item.desecrated.some(
        (slot) =>
          slot.modifierId !== null &&
          !item.explicits.some(
            (m) =>
              m.modifierId === slot.modifierId &&
              !m.fractured &&
              initial.modifiers[m.modifierId]?.affixType === slot.side,
          ),
      ))
  )
    issues.push('Desecrated slots must match the Rare item.')
  const families = new Set<string>(),
    ids = new Set<string>()
  for (const [layer, rows] of [
    ['IMPLICIT', item.implicits],
    ['EXPLICIT', item.explicits],
  ] as const) {
    for (const row of rows) {
      const definition = initial.modifiers[row.modifierId]
      if (
        !definition ||
        !definition.stats ||
        (definition.layer && definition.layer !== layer)
      ) {
        issues.push(
          `Modifier is not supported in this catalog layer: ${row.modifierId}`,
        )
        continue
      }
      if (
        Object.keys(row.values).length !== definition.stats.length ||
        !definition.stats.every(
          (s) =>
            Number.isSafeInteger(row.values[s.id]) &&
            row.values[s.id]! >= s.min &&
            row.values[s.id]! <= s.max,
        )
      )
        issues.push(
          `Modifier values must match the catalog stat set and ranges: ${row.modifierId}`,
        )
      if (layer === 'EXPLICIT') {
        if (
          ids.has(row.modifierId) ||
          definition.familyIds.some((f) => families.has(f))
        )
          issues.push(
            'Explicit modifiers cannot duplicate IDs or overlap families.',
          )
        ids.add(row.modifierId)
        definition.familyIds.forEach((f) => families.add(f))
        if (
          definition.affixType !== 'PREFIX' &&
          definition.affixType !== 'SUFFIX'
        )
          issues.push(
            'An explicit modifier requires a reviewed prefix or suffix.',
          )
      }
    }
  }
  if (isWorkbenchJewel(item.baseItemId)) {
    if (!reviewedBasicJewel(item))
      issues.push(
        'Jewel state violates reviewed affix, Crafted, implicit or stat rules.',
      )
  } else {
    // Use the same catalog capacities as ItemStateValidator.slots.
    if (
      ['PREFIX', 'SUFFIX'].some(
        (side) =>
          item.explicits.filter(
            (m) => initial.modifiers[m.modifierId]?.affixType === side,
          ).length > startCapacity(initial, item, side),
      )
    )
      issues.push('The selected rarity cannot hold these modifiers.')
    if (!initial.baseRules && item.rarity !== 'NORMAL')
      issues.push('Rarity limits are unavailable for this base.')
  }
  return [...new Set(issues)]
}
export function startCapacity(
  initial: Initial,
  item: ConcreteItem,
  side: string,
): number {
  if (isWorkbenchJewel(item.baseItemId)) return jewelCapacity(item, side)
  if (item.rarity === 'NORMAL') return 0
  const rules = initial.baseRules
  if (!rules) return 0
  return item.rarity === 'MAGIC'
    ? side === 'PREFIX'
      ? rules.magicPrefixes
      : rules.magicSuffixes
    : side === 'PREFIX'
      ? rules.rarePrefixes
      : rules.rareSuffixes
}
export function startCard(
  base: StartBase,
  item: ConcreteItem,
  definitions: Initial['modifiers'],
): ItemCardData {
  return {
    name: base[2],
    base: base[2],
    itemClass: base[1],
    rarity: item.rarity,
    itemLevel: item.itemLevel,
    properties: (item.observations?.grantedSkills ?? []).map((skill) => ({
      id: `granted-skill-${skill.name}`,
      text: grantedSkillLine(skill),
    })),
    requirements: [],
    flags: [],
    modifiers: [
      ...[...item.implicits, ...item.explicits].map((m, i) => {
        const definition = definitions[m.modifierId]
        return {
          id: m.modifierId,
          ...stateModifierAffix(item, m, definition, i < item.implicits.length),
          fractured: Boolean(m.fractured),
          text: definition ? rolledText(definition, m.values) : m.modifierId,
        }
      }),
      ...(item.desecrated ?? [])
        .filter((slot) => slot.modifierId === null)
        .map((slot) => ({
          id: slot.id,
          kind: 'desecrated' as const,
          affixType: slot.side,
          unrevealedDesecrated: true,
          text: slot.side,
        })),
    ],
  }
}
/** Keep original pasted rows, including their metadata. Fill missing side and tier labels only when the matching catalog lines agree. */
export function mappedStartCard(
  card: ItemCardData,
  item: ConcreteItem,
  definitions: Initial['modifiers'],
): ItemCardData {
  const options = item.explicits.flatMap((m) => {
    const definition = definitions[m.modifierId]
    if (!definition) return []
    return [
      {
        ...stateModifierAffix(item, m, definition, false),
        lines: localizedModifierText(definition, m.values, 'en').split('\n'),
      },
    ]
  })
  return {
    ...card,
    modifiers: card.modifiers.map((line) => {
      if (!isExplicitOption(line.kind) || (line.affixType && line.affixLabel))
        return line
      const matches = options.filter(
        (option) =>
          (!line.affixType || line.affixType === option.affixType) &&
          option.lines.includes(line.text),
      )
      const first = matches[0]
      if (
        !first?.affixType ||
        !matches.every((option) => option.affixType === first.affixType)
      )
        return line
      return {
        ...line,
        affixType: first.affixType,
        affixLabel:
          line.affixLabel ??
          (matches.every((option) => option.affixLabel === first.affixLabel)
            ? first.affixLabel
            : undefined),
      }
    }),
  }
}
export function startText(
  base: StartBase,
  item: ConcreteItem,
  definitions: Initial['modifiers'],
) {
  const sockets = item.augmentSockets ?? item.observations?.socketCount
  const effects = augmentEffectText(item, bondedEnabled(), definitions)
  const skills = (item.observations?.grantedSkills ?? []).map(grantedSkillLine)
  const slots = item.desecrated ?? []
  const grouped = slots.some((slot) => slot.modifierId !== null)
  return [
    `Item Class: ${base[1]}`,
    `Rarity: ${item.rarity === 'NORMAL' ? 'Normal' : item.rarity === 'MAGIC' ? 'Magic' : 'Rare'}`,
    ...(item.rarity === 'RARE' ? ['Crafting Preview'] : []),
    base[2],
    '--------',
    `Item Level: ${item.itemLevel}`,
    ...(item.equipmentQuality != null
      ? [`Quality: +${item.equipmentQuality}%`]
      : []),
    ...(sockets
      ? ['--------', `Sockets: ${Array(sockets).fill('S').join(' ')}`]
      : []),
    ...(effects.length ? ['--------', ...effects] : []),
    ...(skills.length ? ['--------', ...skills] : []),
    '--------',
    ...item.implicits.map((m) => {
      const definition = definitions[m.modifierId]
      return `${definition ? rolledText(definition, m.values) : m.modifierId} (implicit)`
    }),
    ...(item.implicits.length && item.explicits.length ? ['--------'] : []),
    ...item.explicits.flatMap((m) => {
      const definition = definitions[m.modifierId]
      const slot = slots.find((s) => s.modifierId === m.modifierId)
      const layer = slot
        ? 'Desecrated'
        : m.fractured
          ? 'Fractured'
          : m.crafted
            ? 'Crafted'
            : ''
      const text = definition
        ? grouped && hasVerifiedClipboardValues(definition)
          ? modifierClipboardText(definition, m.values, true)
          : rolledText(definition, m.values)
        : m.modifierId
      const header =
        grouped &&
        (definition?.affixType === 'PREFIX' ||
          definition?.affixType === 'SUFFIX')
          ? [
              `{ ${layer ? `${layer} ` : ''}${definition.affixType === 'PREFIX' ? 'Prefix' : 'Suffix'} Modifier "${definition.name}"${definition.tier > 0 ? ` (Tier: ${definition.tier})` : ''}${slot ? slotConstraints(slot) : ''} }`,
            ]
          : []
      const marker = layer ? ` (${layer.toLowerCase()})` : ''
      return [...header, ...text.split('\n').map((line) => line + marker)]
    }),
    ...slots
      .filter((slot) => slot.modifierId === null)
      .map(
        (slot) =>
          `Desecrated ${slot.side === 'PREFIX' ? 'Prefix' : 'Suffix'}${slotConstraints(slot)}`,
      ),
  ].join('\n')
}
function slotConstraints(slot: DesecratedSlot) {
  const level = slot.minimumModifierLevel
    ? ` (Minimum Modifier Level: ${slot.minimumModifierLevel})`
    : ''
  return level + (slot.revealPool ? ` (Reveal Pool: ${slot.revealPool})` : '')
}
/** Store a manually selected revealed effect in the same slot form as an imported item. */
export function appendStartModifier(
  item: ConcreteItem,
  definition: Definition,
): ConcreteItem {
  const explicits = [
    ...item.explicits,
    {
      modifierId: definition.id,
      values: Object.fromEntries(
        (definition.stats ?? []).map((stat) => [stat.id, stat.min]),
      ),
    },
  ]
  if (
    !definition.tags?.includes('reveal_only') ||
    (definition.affixType !== 'PREFIX' && definition.affixType !== 'SUFFIX')
  )
    return { ...item, explicits }
  const slots = item.desecrated ?? []
  let index = 0
  while (slots.some((s) => s.id === 'selected-' + index)) index++
  return {
    ...item,
    explicits,
    desecrated: [
      ...slots,
      {
        id: 'selected-' + index,
        side: definition.affixType,
        modifierId: definition.id,
        ...(definition.tags.includes('otherworldly')
          ? { revealPool: 'ALTERED' }
          : {}),
      },
    ],
  }
}
export function eligibleStartModifiers(
  initial: Initial,
  item: ConcreteItem,
): Definition[] {
  if (startItemIssues(initial, item).length) return []
  const used = item.explicits.flatMap(
    (m) => initial.modifiers[m.modifierId]?.familyIds ?? [],
  )
  return Object.values(initial.modifiers).filter(
    (m) =>
      (m.affixType === 'PREFIX' || m.affixType === 'SUFFIX') &&
      m.stats?.length &&
      !m.tags?.includes('retired_1_0') &&
      (!m.layer || m.layer === 'EXPLICIT') &&
      (m.requiredItemLevel ?? 1) <= item.itemLevel &&
      item.explicits.filter(
        (e) => initial.modifiers[e.modifierId]?.affixType === m.affixType,
      ).length +
        (item.desecrated ?? []).filter(
          (slot) => !slot.modifierId && slot.side === m.affixType,
        ).length <
        startCapacity(initial, item, m.affixType) &&
      !m.familyIds.some((f) => used.includes(f)) &&
      !startItemIssues(initial, appendStartModifier(item, m)).length,
  )
}
