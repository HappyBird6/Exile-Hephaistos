import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const read = (path) => JSON.parse(readFileSync(path, 'utf8'))

// Published changes carry their own fields. Baseline names and IDs are for
// matching and do not assert that their bases still drop in the new release.
export function buildCandidate(baseline, release) {
  assert.equal(release.schemaVersion, 1)
  assert.equal(release.dataVersion, '1.0')
  const byName = new Map()
  const byId = new Map()
  const pending = []
  for (const [metadataId, { name }] of Object.entries(baseline)) {
    byName.set(name, [...(byName.get(name) ?? []), metadataId])
    byId.set(metadataId, { metadataId, name, status: 'baseline' })
  }

  const claimed = new Set()
  for (const { previousName, metadataId, ...published } of release.changed) {
    assert(typeof previousName === 'string' && previousName.trim())
    assert(Object.keys(published).length > 0, `No changes for ${previousName}`)
    const matches = metadataId ? [metadataId] : (byName.get(previousName) ?? [])
    const id = matches.length === 1 ? matches[0] : null
    if (id) assert.match(id, /^Metadata\/Items\//)
    const key = id ?? previousName
    assert(!claimed.has(key), `Duplicate changed base: ${key}`)
    claimed.add(key)
    if (!id) {
      pending.push({ previousName, metadataId: null, status: 'unmatched', ...published })
      continue
    }
    byId.set(id, { metadataId: id, name: previousName, status: 'changed', ...published })
  }

  const addedKeys = new Set()
  for (const { key, metadataId, ...published } of release.added) {
    assert.match(key, /^[a-z0-9]+(?:-[a-z0-9]+)*$/)
    assert(!addedKeys.has(key), `Duplicate staged base: ${key}`)
    addedKeys.add(key)
    assert(published.name && published.itemClass, `Incomplete identity: ${key}`)
    const entry = { key, metadataId, status: 'added', ...published }
    if (metadataId === null) {
      pending.push(entry)
    } else {
      assert.match(metadataId, /^Metadata\/Items\//)
      assert(!byId.has(metadataId), `Duplicate base identity: ${metadataId}`)
      byId.set(metadataId, entry)
    }
  }

  return {
    schemaVersion: release.schemaVersion,
    dataVersion: release.dataVersion,
    patchNotesUrl: release.patchNotesUrl,
    rosterStatus: release.rosterStatus,
    announcedMinimumCount: release.announcedMinimumCount,
    announcedClasses: release.announcedClasses,
    itemClassChanges: release.itemClassChanges,
    bases: [...byId.values()],
    pending,
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const [mode, output] = process.argv.slice(2)
  assert((mode === '--check' && !output) || (mode === '--write' && output),
    'Use --check or --write <output.json>')
  const candidate = buildCandidate(
    read(new URL('../docs/v0.5.5/i18n/catalog/bases.json', import.meta.url)),
    read(new URL('../docs/v1.0/base-catalog.json', import.meta.url)),
  )
  if (mode === '--write') writeFileSync(output, JSON.stringify(candidate, null, 2) + '\n', { flag: 'wx' })
  const matched = candidate.bases.filter((base) => base.status === 'changed').length
  const unmatched = candidate.pending.filter((base) => base.status === 'unmatched').length
  const added = [...candidate.bases, ...candidate.pending].filter((base) => base.status === 'added').length
  console.log(`1.0 base candidate: ${added} added, ${matched} linked changes, ${unmatched} changes pending metadata ID`)
}
