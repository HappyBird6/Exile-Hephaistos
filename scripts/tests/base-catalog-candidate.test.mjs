import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { buildCandidate } from '../base-catalog-candidate.mjs'

const read = (relative) => JSON.parse(readFileSync(new URL(relative, import.meta.url), 'utf8'))
const baseline = read('../../docs/v0.5.5/i18n/catalog/bases.json')
const release = read('../../docs/v1.0/base-catalog.json')

test('keeps baseline identities and official changes separate from missing metadata', () => {
  const candidate = buildCandidate(baseline, release)
  const sanctified = candidate.bases.find((base) => base.name === 'Sanctified Staff')
  assert.equal(sanctified.requiredLevel, 58)
  assert.equal(sanctified.status, 'changed')
  assert.equal(baseline[sanctified.metadataId].name, 'Sanctified Staff')
  assert.equal(candidate.pending.find((base) => base.key === 'rending-staff').grantedSkill, 'Soul Rend')
  assert.equal(candidate.pending.find((base) => base.key === 'rending-staff').modifierPool, null)
  const spear = candidate.pending.find((base) => base.name === 'Bladed Spear')
  assert.equal(spear.previousName, 'Sword Spear')
  assert.equal(spear.metadataId, null)
  assert.equal(candidate.itemClassChanges.find((item) => item.itemClass === 'Targes').grantedSkill, 'Parry')
})

test('promotes a renamed identity in place and rejects duplicate metadata IDs', () => {
  const id = 'Metadata/Items/Weapons/example'
  const known = { [id]: { name: 'Sword Spear' } }
  const candidate = buildCandidate(known, release)
  assert.equal(candidate.bases.find((base) => base.metadataId === id).name, 'Bladed Spear')
  assert.equal(known[id].name, 'Sword Spear')
  const duplicate = { ...release, added: [{ ...release.added[0], metadataId: id }] }
  assert.throws(() => buildCandidate(known, duplicate), /Duplicate base identity/)
})
