import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { accountScope, useAccount } from '../../account/auth'
import type { Locale } from '../../../shared/i18n/i18n'
import {
  PresetStorageUnavailable,
  UnavailablePresetRows,
  listPresets,
  loadPreset,
  savePreset,
  presetStorageName,
  type PresetStart,
  type SupportPreset,
} from './supportPresetStorage'
import { presetMessages } from './presetMessages'
import type { Catalog, GoalFilter } from './types'

type Props = {
  locale: Locale
  start: PresetStart | null
  goal: GoalFilter
  catalog: Catalog | undefined
  onLoad: (preset: SupportPreset) => Promise<void>
}

export function SupportPresets(props: Props) {
  const auth = useAccount()
  const owner = auth?.user?.id ?? null
  return (
    <PresetControls
      key={owner === null ? 'guest' : 'account:' + owner}
      {...props}
      owner={owner}
      identityReady={auth !== null}
    />
  )
}

function PresetControls({
  owner,
  locale,
  identityReady,
  start,
  goal,
  catalog,
  onLoad,
}: Props & { owner: string | null; identityReady: boolean }) {
  const copy = presetMessages[locale]
  const [name, setName] = useState('')
  const [selected, choose] = useState('')
  const [notice, setNotice] = useState<
    'saved' | 'loaded' | 'duplicate' | 'saveUnavailable' | 'error' | null
  >(null)
  const [rows, setRows] = useState<string[]>([])
  const [loading, setLoading] = useState(false)
  const {
    data: entries,
    refetch,
    isError,
  } = useQuery({
    queryKey: ['support-presets', owner],
    queryFn: () => listPresets(owner),
    networkMode: 'always',
    retry: false,
  })
  const updates = useRef<BroadcastChannel | null>(null)
  useEffect(() => {
    const refresh = () => {
      void refetch()
    }
    const channel =
      typeof window.BroadcastChannel === 'function'
        ? new BroadcastChannel(presetStorageName)
        : null
    updates.current = channel
    channel?.addEventListener('message', refresh)
    const legacyChanged = (event: StorageEvent) => {
      if (event.key === null || event.key.startsWith(presetStorageName + ':'))
        refresh()
    }
    window.addEventListener('storage', legacyChanged)
    return () => {
      channel?.close()
      updates.current = null
      window.removeEventListener('storage', legacyChanged)
    }
  }, [refetch])
  const options = (guest: boolean) =>
    entries
      ?.filter((entry) => entry.guest === guest)
      .map((entry) => (
        <option key={entry.key} value={entry.key}>
          {entry.name}
        </option>
      ))
  return (
    <fieldset className="support-presets" disabled={!identityReady}>
      <legend>{copy.title}</legend>
      <div>
        <input
          aria-label={copy.name}
          placeholder={copy.name}
          value={name}
          disabled={loading}
          onChange={(event) => {
            setName(event.target.value)
            setNotice(null)
          }}
        />
        <button
          type="button"
          disabled={!start || !catalog || !name.trim() || !entries || loading}
          onClick={async () => {
            if (!start || !catalog || owner !== accountScope()) return
            setLoading(true)
            setRows([])
            try {
              const key = await savePreset(
                owner,
                name,
                { start, goal },
                catalog,
                locale,
              )
              await refetch()
              if (!key) {
                setNotice('duplicate')
                return
              }
              updates.current?.postMessage(null)
              choose(key)
              setName('')
              setNotice('saved')
            } catch (error) {
              if (error instanceof UnavailablePresetRows) {
                setRows(error.rows)
                setNotice('error')
              } else {
                setNotice(
                  error instanceof PresetStorageUnavailable
                    ? 'saveUnavailable'
                    : 'error',
                )
              }
            } finally {
              setLoading(false)
            }
          }}
        >
          {copy.save}
        </button>
      </div>
      <div>
        <select
          aria-label={copy.choose}
          value={selected}
          onChange={(e) => {
            choose(e.target.value)
            setNotice(null)
          }}
        >
          <option value="">{copy.choose}</option>
          {owner !== null ? (
            <>
              <optgroup label={copy.account}>{options(false)}</optgroup>
              <optgroup label={copy.guest}>{options(true)}</optgroup>
            </>
          ) : (
            options(true)
          )}
        </select>
        <button
          type="button"
          disabled={
            loading || !entries?.some((entry) => entry.key === selected)
          }
          onClick={async () => {
            if (owner !== accountScope()) return
            setLoading(true)
            try {
              const preset = await loadPreset(owner, selected)
              if (owner !== accountScope()) return
              await onLoad(preset)
              setNotice('loaded')
            } catch (error) {
              setRows(error instanceof UnavailablePresetRows ? error.rows : [])
              setNotice('error')
            } finally {
              setLoading(false)
            }
          }}
        >
          {copy.load}
        </button>
      </div>
      {(isError || notice) && (
        <p
          role={
            isError ||
            notice === 'error' ||
            notice === 'duplicate' ||
            notice === 'saveUnavailable'
              ? 'alert'
              : 'status'
          }
        >
          {notice === 'error' && rows.length
            ? copy.incompatible + ' ' + rows.join(', ')
            : copy[notice ?? 'error']}
        </p>
      )}
    </fieldset>
  )
}
