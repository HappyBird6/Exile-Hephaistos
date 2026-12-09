import type { ConcreteItem, DesecratedSlot } from '../workbenchApi'

export type Modifier = ConcreteItem['explicits'][number]
export type Slot = Omit<DesecratedSlot, 'modifierId'> & {
  modifier: Modifier | null
  desecrated: boolean
}
export type AbyssState = {
  item: ConcreteItem
  slots: Slot[]
  offer: { slotId: string; candidates: Modifier[] } | null
}
