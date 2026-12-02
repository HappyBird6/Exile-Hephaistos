import { useMutation, useQueryClient } from '@tanstack/react-query'
import { accountScope } from '../../account/auth'
import { useI18n } from '../../../shared/i18n/i18n'
import { historyMessages } from '../session-history/messages'
import { exportRecoverySession } from '../session-history/recoveryTransfer'
import { releaseRecovery, type Recovery } from './recoveryFilms'
import { restoreRecoverySession } from './restoreRecoverySession'
import { sessionTitle } from './sessionTitle'

export function RecoveryActions({ entry }: { entry: Recovery }) {
  const { locale } = useI18n()
  const text = historyMessages[locale]
  const title = sessionTitle(entry.film, locale)
  const client = useQueryClient()
  const download = useMutation({
    networkMode: 'always',
    mutationFn: () => exportRecoverySession(entry.film, entry.owner),
  })
  const restore = useMutation({
    networkMode: 'always',
    mutationFn: () => restoreRecoverySession(entry.film, entry.owner),
    onSuccess: async () => {
      if (entry.owner !== accountScope()) return
      await Promise.all([
        client.invalidateQueries({
          queryKey: ['workbench-history-bootstrap', entry.owner],
          exact: true,
        }),
        client.invalidateQueries({
          queryKey: ['community', 'local-sessions', entry.owner],
          exact: true,
        }),
      ])
    },
  })
  return (
    <div>
      <button
        type="button"
        disabled={download.isPending}
        onClick={() => {
          if (entry.owner === accountScope()) download.mutate()
        }}
      >
        {text.export} · {title}
      </button>
      <button
        type="button"
        disabled={restore.isPending}
        aria-label={text.restoreRecovery + ' · ' + title}
        onClick={() => {
          if (entry.owner === accountScope()) restore.mutate()
        }}
      >
        {text.restoreRecovery}
      </button>
      <button
        type="button"
        disabled={restore.isPending}
        aria-label={text.discardRecovery + ' · ' + title}
        onClick={() => {
          if (
            entry.owner === accountScope() &&
            window.confirm(text.confirmDiscard.replace('{title}', () => title))
          )
            releaseRecovery(entry)
        }}
      >
        {text.discardRecovery}
      </button>
      {restore.isSuccess && <span role="status">{text.ready}</span>}
      {download.isSuccess && !download.data && !restore.isSuccess && (
        <span role="status">{text.restoreBeforeClose}</span>
      )}
      {(download.isError || restore.isError) && <span>{text.error}</span>}
    </div>
  )
}
