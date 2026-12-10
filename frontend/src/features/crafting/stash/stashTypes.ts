import type { ReactNode } from 'react'
import type { MaterialTab } from '../materials'

export type WorkbenchResource = {
  id: string
  name: string
  image: string
  category: MaterialTab
}

export type StashPointer = { x: number; y: number }

export type WorkbenchStashProps = {
  resources: readonly WorkbenchResource[]
  /** Undefined until an actual base/item is selected. */
  baseItemId?: string | undefined
  baseMaterialActions?: readonly string[] | undefined
  excludedIds?: readonly string[] | ReadonlySet<string>
  /** Existing page tablist, moved into the upper-right stash panel. */
  tabs?: ReactNode
  /** Only IDs actually rendered in the fixed left currency shelf. */
  fixedCurrencyIds?: readonly string[] | ReadonlySet<string>
  activeTab: MaterialTab
  selectedId: string | null
  activeOmenIds: readonly string[]
  held: WorkbenchResource | null
  disabled?: boolean
  /** @deprecated Ignored: legacy materials cannot be newly selected. */
  showLegacyOmens?: boolean
  /** @deprecated Ignored; retained until the common page patch is applied. */
  onShowLegacyOmensChange?: (show: boolean) => void
  onActivateOmen?: (resource: WorkbenchResource, pointer?: StashPointer) => void
  onSelect: (resource: WorkbenchResource, pointer?: StashPointer) => void
  onPickUp: (resource: WorkbenchResource, pointer?: StashPointer) => void
}
