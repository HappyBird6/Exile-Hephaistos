import type { ReactNode } from 'react'
import './session-library.css'
/** Personal sessions and public boards share the same rail, heading, list and preview grid. */
export function HistoryWorkspaceLayout({
  headerClass = 'wb-history-heading',
  navigation,
  heading,
  beforeColumns,
  list,
  preview,
}: {
  headerClass?: string
  navigation?: ReactNode
  heading: ReactNode
  beforeColumns?: ReactNode
  list: ReactNode
  preview?: ReactNode
}) {
  return (
    <div
      className="wb-history-workspace"
      style={navigation ? undefined : { gridTemplateColumns: 'minmax(0,1fr)' }}
    >
      {navigation}
      <div className="wb-history-content">
        <header className={headerClass}>{heading}</header>
        {beforeColumns}
        <div
          className={
            'wb-history-columns' + (preview ? '' : ' wb-history-columns--empty')
          }
        >
          <div>{list}</div>
          {preview}
        </div>
      </div>
    </div>
  )
}
