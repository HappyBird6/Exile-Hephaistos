import { useRef, useState } from 'react'
import type { RefObject } from 'react'
import { createPortal } from 'react-dom'
import { useI18n } from '../../../shared/i18n/i18n'
import { historyMessages } from '../session-history/messages'
import { accountScope } from '../../account/auth'
import { readSessionFile } from '../session-history/recoveryTransfer'
import { HistoryCard } from '../session-history/HistoryCard'
import type { SessionDocument } from '../session-history/transfer'
import { SessionFlow } from '../session-history/SessionFlow'
import { historyResources } from '../session-history/resources'
import '../session-history/history.css'

export function SessionImport({
  disabled,
  onImport,
  previewTarget,
}: {
  disabled: boolean
  previewTarget?: RefObject<HTMLDivElement | null>
  onImport: (
    document: SessionDocument,
    recoveryOwner?: string | null,
  ) => boolean | Promise<boolean>
}) {
  const { locale, t } = useI18n()
  const text = historyMessages[locale]
  const input = useRef<HTMLInputElement>(null)
  const [preview, setPreview] = useState<{
    document: SessionDocument
    owner: string | null
    recovery: boolean
  } | null>(null)
  const [cursor, setCursor] = useState(0)
  const [reading, setReading] = useState(false)
  const [error, setError] = useState(false)

  function cancel() {
    setPreview(null)
    input.current?.focus()
  }

  async function read(file: File) {
    setReading(true)
    setError(false)
    setPreview(null)
    try {
      const owner = accountScope()
      const result = await readSessionFile(file, owner)
      if (accountScope() !== owner) return
      setCursor(result.document.film.frames.length - 1)
      setPreview({ ...result, owner })
    } catch {
      setError(true)
    } finally {
      setReading(false)
    }
  }

  const film = preview?.document.film
  const content =
    preview && film && preview.owner === accountScope() ? (
      <section
        className="wb-session-import__preview"
        aria-label={text.preview}
        onKeyDown={(event) => {
          if (event.key === 'Escape' && !reading) {
            event.stopPropagation()
            cancel()
          }
        }}
      >
        <h4>{text.preview}</h4>
        <p>
          {film.title ?? film.id} · {film.frames.length} {text.count}
        </p>
        <div className="wb-session-import__actions">
          <button
            type="button"
            disabled={disabled || reading}
            onClick={async () => {
              setReading(true)
              setError(false)
              try {
                if (accountScope() !== preview.owner) throw Error('account')
                const saved = preview.recovery
                  ? await onImport(preview.document, preview.owner)
                  : await onImport(preview.document)
                if (!saved) throw Error('save')
                setPreview(null)
              } catch {
                setError(true)
              } finally {
                setReading(false)
              }
            }}
          >
            {text.confirm}
          </button>
          <button type="button" disabled={reading} onClick={cancel}>
            {t('ui.cancel_preview')}
          </button>
        </div>
        <div
          className="wb-session-import__flow"
          tabIndex={0}
          aria-label={text.preview}
        >
          {preview.recovery ? (
            <>
              <label>
                {t('ui.step')} {cursor + 1} / {film.frames.length}
                <input
                  type="range"
                  min={0}
                  max={film.frames.length - 1}
                  value={cursor}
                  onChange={(event) =>
                    setCursor(event.currentTarget.valueAsNumber)
                  }
                />
              </label>
              <HistoryCard film={film} frame={film.frames[cursor]!} />
            </>
          ) : (
            <SessionFlow
              film={film}
              resources={historyResources}
              columnCount={1}
            />
          )}
        </div>
      </section>
    ) : null

  return (
    <div className="wb-session-import">
      <label className="wb-session-import__file">
        {text.import}
        <input
          ref={input}
          type="file"
          accept=".json,.ehbackup,application/json"
          disabled={disabled || reading}
          onChange={(event) => {
            const file = event.target.files?.[0]
            event.target.value = ''
            if (file) void read(file)
          }}
        />
      </label>
      {error && <p role="alert">{text.error}</p>}
      {content && previewTarget?.current
        ? createPortal(content, previewTarget.current)
        : content}
    </div>
  )
}
