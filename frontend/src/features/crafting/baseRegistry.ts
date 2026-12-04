import { socketSuffixBonus } from './augmentRules'
import type { ConcreteItem } from './workbenchApi'
import bases from './topBases.json'
import policies from './basePolicies.json'
export type WorkbenchBaseKey = keyof typeof bases | keyof typeof policies.legacy
export type BasePolicy = {
  rareOnly?: boolean
  newSelection?: boolean
  qualityLimit: boolean
  ordinaryCatalyst: boolean
  refinedCatalyst: boolean
  catalystQuality: boolean
  maximumQualityBreach: boolean
  socketExecutionMaximum: number | null
  divine: boolean
  itemClass?: string
  augmentItemClass?: string
  initialAugmentSockets?: number
  baseCatalystQualityMaximum?: number
  sourcePropertyUnscaled?: boolean
  ruleVersion?: string
  ledgerVersion?: string
  legacyCatalog?: string
}
const familyPolicies: Record<string, BasePolicy> = policies.families
const topOverrides = policies.baseOverrides as Record<
  string,
  Partial<BasePolicy>
>
const topEntries = bases as Record<
  string,
  {
    id: string
    name: string
    slug: string
    family: string
    implicitText?: string
    affixLimits?: {
      magicPrefixes: number
      magicSuffixes: number
      rarePrefixes: number
      rareSuffixes: number
    }
  }
>
const legacyEntries = policies.legacy as Record<
  string,
  BasePolicy & { id: string; slug: string; initialText: string }
>
const policiesById = new Map<string, BasePolicy>()
for (const legacy of Object.values(legacyEntries)) {
  const itemClass =
    legacy.itemClass ?? legacy.initialText.match(/^Item Class: (.+)/)?.[1]
  policiesById.set(legacy.id, {
    ...legacy,
    ...(itemClass ? { itemClass } : {}),
  })
}
for (const [key, base] of Object.entries(topEntries)) {
  policiesById.set(base.id, {
    ...familyPolicies[base.family]!,
    ...topOverrides[key],
  })
}
export const legacyBaseKeys = Object.keys(legacyEntries) as WorkbenchBaseKey[]
export const baseSlugs = Object.fromEntries([
  ...Object.entries(topEntries).map(([key, base]) => [key, base.slug]),
  ...Object.entries(legacyEntries).map(([key, base]) => [key, base.slug]),
]) as Record<WorkbenchBaseKey, string>
export const baseTexts = Object.fromEntries([
  ...Object.entries(topEntries).map(([key, base]) => [
    key,
    `Item Class: ${familyPolicies[base.family]!.itemClass}\nRarity: ${basePolicy(base.id)?.rareOnly ? 'Rare' : 'Normal'}\n${base.name}`,
  ]),
  ...Object.entries(legacyEntries).map(([key, base]) => [
    key,
    base.initialText,
  ]),
]) as Record<WorkbenchBaseKey, string>
export function basePolicy(id: string): BasePolicy | undefined {
  return policiesById.get(id)
}
export function baseClass(key: string): string {
  const top = topEntries[key]
  if (top) return familyPolicies[top.family]!.itemClass!
  if (key === 'solar') return 'Amulet'
  return (
    legacyEntries[key]?.initialText.match(/^Item Class: (.+)/)?.[1] ?? 'Amulet'
  )
}
export function augmentItemClass(baseId: string): string {
  const policy = basePolicy(baseId)
  return policy?.augmentItemClass ?? policy?.itemClass ?? ''
}

export function equipmentQualityTarget(
  baseId: string,
  itemClass = basePolicy(baseId)?.itemClass,
) {
  if (!itemClass) return undefined
  if (baseId.startsWith('Metadata/Items/Armours/')) return 'Armour'
  if (!baseId.startsWith('Metadata/Items/Weapons/')) return undefined
  return ['Wands', 'Staves', 'Sceptres'].includes(itemClass)
    ? 'Caster Weapon'
    : 'Martial Weapon'
}
export function sourcePropertyUnscaled(key: string): boolean {
  const base = topEntries[key]
  return !!base && familyPolicies[base.family]?.sourcePropertyUnscaled === true
}

/** User crafting policy, distinct from the extracted base's engine rarity-enable flags. */
export function baseRarityAllowed(id: string, rarity: string): boolean {
  return basePolicy(id)?.rareOnly !== true || rarity === 'RARE'
}

export function baseIdForKey(key: string) {
  return topEntries[key]?.id ?? legacyEntries[key]?.id
}

export function baseStartingRarity(key: string): 'NORMAL' | 'MAGIC' | 'RARE' {
  const id = baseIdForKey(key)
  return id && basePolicy(id)?.rareOnly ? 'RARE' : 'NORMAL'
}

export function newBaseSelectionAllowed(key: string): boolean {
  const id = baseIdForKey(key)
  return !!id && basePolicy(id)?.newSelection !== false
}

/** Catalog capacities include the exact sourced prefix/suffix implicit adjustments. */
export function baseAffixCapacity(
  id: string,
  rarity: string,
  installed: ConcreteItem['installedAugments'] = [],
): { prefixes: number; suffixes: number } {
  if (rarity === 'NORMAL') return { prefixes: 0, suffixes: 0 }
  const limits = Object.values(topEntries).find(
    (base) => base.id === id,
  )?.affixLimits
  return rarity === 'MAGIC'
    ? {
        prefixes: limits?.magicPrefixes ?? 1,
        suffixes: (limits?.magicSuffixes ?? 1) + socketSuffixBonus(installed),
      }
    : {
        prefixes: limits?.rarePrefixes ?? 3,
        suffixes: (limits?.rareSuffixes ?? 3) + socketSuffixBonus(installed),
      }
}

// Exact identity only: shared display names (e.g. Shrine Sceptre) stay unresolved.
export function clipboardBase(
  name: string,
  itemClass: string,
  sourceText?: string,
): WorkbenchBaseKey | undefined {
  let matches = (Object.keys(baseTexts) as WorkbenchBaseKey[]).filter((key) => {
    const expectedClass = baseClass(key)
    return (
      baseTexts[key].split('\n').at(-1) === name &&
      (expectedClass === itemClass ||
        (['Amulet', 'Amulets'].includes(expectedClass) &&
          ['Amulet', 'Amulets'].includes(itemClass)))
    )
  })
  if (matches.length > 1 && sourceText) {
    const skills = sourceText
      .split(/\r?\n|\r/)
      .map((line) => line.trim())
      .filter((line) => line.startsWith('Grants Skill: '))
    if (skills.length)
      matches = matches.filter((key) => {
        const base = bases[key as keyof typeof bases] as
          | {
              sourceProperties?: { en?: string[] }
              skillLines?: { en?: string[] }
            }
          | undefined
        const known = [
          ...(base?.sourceProperties?.en ?? []),
          ...(base?.skillLines?.en ?? []),
        ]
          .filter((line) => line.startsWith('Grants Skill: '))
          .map((line) =>
            line.replace(
              /^Grants Skill: (?:Level (?:[0-9]+|\([0-9]+-[0-9]+\)) )?/,
              '',
            ),
          )
        return skills.every((line) => {
          const match = /^Grants Skill: (?:Level ([0-9]+) )?(.+)$/.exec(line)
          return (
            !!match &&
            (!match[1] ||
              (Number(match[1]) >= 1 && Number(match[1]) <= 2147483647)) &&
            known.includes(match[2]!)
          )
        })
      })
  }
  if (
    matches.length > 1 &&
    sourceText &&
    matches.every((key) => topEntries[key]?.implicitText)
  ) {
    const lines = sourceText
      .split(/\r?\n|\r/)
      .map((line) => line.trim().replace(/\s*\(implicit\)$/, ''))
    const escape = (value: string) =>
      value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
    matches = matches.filter((key) =>
      topEntries[key]!.implicitText!.split('\n').every((canonical) => {
        const pattern = canonical
          .split(/(\([+-]?\d+(?:\.\d+)?[—–-][+-]?\d+(?:\.\d+)?\))/g)
          .map((part, index) =>
            index % 2 ? '[+-]?\\d+(?:\\.\\d+)?' : escape(part),
          )
          .join('')
        return lines.some((line) => new RegExp(`^${pattern}$`).test(line))
      }),
    )
  }
  return matches.length === 1 ? matches[0] : undefined
}

// New selections use the reviewed stronger base; saved/imported identities stay intact.
export const supersededBases: Partial<
  Record<WorkbenchBaseKey, WorkbenchBaseKey>
> = {
  stocky: 'massive',
  bow: 'warmonger',
  body: 'soldier',
  helmet: 'imperial',
}
export const selectableBaseKeys = (
  Object.keys(baseTexts) as WorkbenchBaseKey[]
).filter(
  (key) => !Object.hasOwn(supersededBases, key) && newBaseSelectionAllowed(key),
)

export function baseKeyForItem(id: string): WorkbenchBaseKey | undefined {
  return (Object.entries(topEntries).find(([, b]) => b.id === id)?.[0] ??
    Object.entries(legacyEntries).find(([, b]) => b.id === id)?.[0]) as
    WorkbenchBaseKey | undefined
}
