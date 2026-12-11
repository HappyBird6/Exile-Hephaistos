import { readFileSync } from 'node:fs'
import type { AbyssState } from '../../features/crafting/AbyssPanel'
import type { WorkbenchBaseKey } from '../../features/crafting/baseRegistry'
import type { ChaosRepeatRequest } from '../../features/crafting/chaos-repeat/api/types'
import type { SessionCompatibility } from '../../features/crafting/workbenchReferenceApi'
import type { Initial } from '../../features/crafting/craftingApi'
import type {
  AppliedItem,
  ConcreteItem,
  WorkbenchAction,
} from '../../features/crafting/workbenchApi'

export type Http<T> = { status: number; rulesetHeader: string; body: T }
type Case = {
  base: WorkbenchBaseKey
  label: string
  before: ConcreteItem
  action: WorkbenchAction
  activeOmens: string[]
  response: Http<AppliedItem>
}
type Repeat = {
  base: WorkbenchBaseKey
  request: ChaosRepeatRequest
  response: Http<{
    actualUses: number
    finalState: ChaosRepeatRequest['state']
  }>
}
type Reveal = {
  base: WorkbenchBaseKey
  before: ConcreteItem
  hidden: Http<AbyssState>
  eligible: Http<string[]>
  candidate: NonNullable<AbyssState['slots'][number]['modifier']>
  selected: Http<AbyssState>
}
export const releaseFixture: {
  initials: Partial<Record<WorkbenchBaseKey, Http<Initial>>>
  cases: Case[]
  repeats: Repeat[]
  reveals: Reveal[]
  unconfirmedFlux: Http<{ code: string }>
  sapphireCompatibility: Record<string, Http<SessionCompatibility>>
} = JSON.parse(
  readFileSync(
    '../docs/contracts/workbench-1.0/crafting-responses.json',
    'utf8',
  ),
)
