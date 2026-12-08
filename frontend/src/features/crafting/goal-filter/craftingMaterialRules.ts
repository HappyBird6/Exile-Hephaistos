import { augmentRule } from '../augmentRules'
import {
  workbenchCurrencyActions,
  workbenchOmens,
} from '../currencyDefinitions'
import routeMaterialKinds from '../routeMaterialKinds.json'
import { visibilityPolicy } from '../stash/visibilityPolicy'
import type { WorkbenchResource } from '../stash/stashTypes'
import { isOrdinaryCatalyst } from './testRouteGoal'

const direct = {
  TRANSMUTATION: 'transmutation',
  AUGMENTATION: 'augmentation',
  REGAL: 'regal',
  EXALTED: 'exalt',
  CHAOS: 'chaos',
} as const
const conditional = {
  PERFECT_EXALTED: 'perfectExalt',
  GREATER_EXALTED: 'previewExalt',
  PERFECT_CHAOS: 'perfectChaos',
  GREATER_CHAOS: 'previewChaos',
  DIVINE: 'divine',
  ANNULMENT: 'annul',
  ARMOURERS_SCRAP: 'quality',
  ARCANISTS_ETCHER: 'quality',
  BLACKSMITHS_WHETSTONE: 'quality',
} as const
const bone = new Set([
  'Preserved_Rib',
  'Preserved_Jawbone',
  'Preserved_Collarbone',
])
const sourcedMaterials: Record<string, string> = routeMaterialKinds
const directionalOmens = new Set<string>([
  'ANNULMENT',
  'EXALTED',
  'ESSENCE_HYSTERIA',
  'DESECRATE',
  'CHAOS',
])

type Meaning =
  | (typeof direct)[keyof typeof direct]
  | (typeof conditional)[keyof typeof conditional]
  | 'bone'
  | 'omen'
  | 'socket'
  | 'rune'
  | 'essenceAdd'
  | 'replacement'
  | 'fracture'
  | 'breach'
  | 'catalyst'
  | 'excluded'
  | 'hold'

export function craftingMaterialRule(resource: WorkbenchResource): {
  status: 0 | 1 | 2 | 3
  meaning: Meaning
} {
  const { id, category } = resource
  const action = workbenchCurrencyActions[id]
  const excluded = { status: 1, meaning: 'excluded' } as const
  if (
    !visibilityPolicy(resource) ||
    action?.startsWith('LESSER_ESSENCE_') ||
    /^(?:Gnawed|Ancient)_(?:Rib|Jawbone|Collarbone)$/.test(id) ||
    ['Omen_of_Light', 'Omen_of_the_Blessed'].includes(id)
  )
    return excluded
  if (action && Object.hasOwn(direct, action))
    return { status: 0, meaning: direct[action as keyof typeof direct] }
  if (action && Object.hasOwn(conditional, action))
    return {
      status: 2,
      meaning: conditional[action as keyof typeof conditional],
    }
  if (action === 'FRACTURING') return { status: 1, meaning: 'fracture' }
  if (action === 'ESSENCE_BREACH') return { status: 2, meaning: 'breach' }
  if (bone.has(id)) return { status: 2, meaning: 'bone' }
  if (isOrdinaryCatalyst(id)) return { status: 2, meaning: 'catalyst' }
  if (id === 'Artificers_Orb') return { status: 2, meaning: 'socket' }
  if (category === 'Augments') {
    const rule = augmentRule(id)
    if (
      rule.pool ||
      rule.suffixBonus ||
      rule.craftedBonus ||
      rule.maximumQuality
    )
      return { status: 2, meaning: 'rune' }
  }
  const omen = workbenchOmens.find((entry) => entry.id === id)
  if (omen && directionalOmens.has(omen.trigger))
    return { status: 2, meaning: 'omen' }
  if (action && Object.hasOwn(sourcedMaterials, action)) {
    return {
      status: 2,
      meaning:
        sourcedMaterials[action] === 'essence-add'
          ? 'essenceAdd'
          : 'replacement',
    }
  }
  return { status: 3, meaning: 'hold' }
}
