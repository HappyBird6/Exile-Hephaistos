import { accountScope, subscribeAccount } from '../account/auth'
import { baseTexts } from './baseRegistry'
import type { WorkbenchBaseKey } from './baseRegistry'
import { create } from 'zustand'

export type ItemTextDocument = { id: string; text: string }
const baseText = 'Item Class: Amulets\nRarity: Normal\nSolar Amulet'
type Draft = {
  source: 'base' | 'text'
  text: string
  textDirty: boolean
  syncText: (text: string) => void
  resetText: (text: string) => void
  currentText: ItemTextDocument
  base: WorkbenchBaseKey
  baseItemLevel: number
  baseRevision: number
  activeOmens: string[]
  setActiveOmens: (ids: string[], expectedRevision?: number) => void
  setBase: (itemLevel?: number, base?: WorkbenchBaseKey) => void
  setText: (text: string) => void
  acceptText: (text: string) => void
}
// Text documents remain replaceable; checkpoint storage and selection are not fixed yet.
// Structured server items are owned only by TanStack Query.
export const useItemDraft = create<Draft>((set) => ({
  source: 'base',
  textDirty: false,
  syncText: (text) =>
    set((old) => (old.textDirty || old.text === text ? old : { text })),
  resetText: (text) => set({ text, textDirty: false }),
  text: baseText,
  currentText: { id: 'current', text: baseText },
  base: 'solar',
  baseItemLevel: 82,
  baseRevision: 0,
  activeOmens: [],
  setActiveOmens: (activeOmens, expectedRevision) =>
    set((current) =>
      expectedRevision === undefined ||
      current.baseRevision === expectedRevision
        ? { activeOmens }
        : current,
    ),
  setBase: (itemLevel = 82, base = 'solar') =>
    set((old) => ({
      source: 'base',
      base,
      text: old.textDirty ? old.text : baseTexts[base],
      currentText: { id: 'current', text: baseTexts[base] },
      baseItemLevel: itemLevel,
      baseRevision: old.baseRevision + 1,
      activeOmens: [],
    })),
  setText: (text) => set({ text, textDirty: true }),
  acceptText: (text) =>
    set((old) => ({
      source: 'text',
      textDirty: false,
      text,
      currentText: { id: 'current', text },
      activeOmens: [],
      baseRevision: old.baseRevision + 1,
    })),
}))

// Imported item text and outstanding edits belong to the principal who entered them.
let draftOwner = accountScope()
subscribeAccount(() => {
  const owner = accountScope()
  if (owner === draftOwner) return
  draftOwner = owner
  useItemDraft.setState({
    ...useItemDraft.getInitialState(),
    baseRevision: useItemDraft.getState().baseRevision + 1,
  })
})
