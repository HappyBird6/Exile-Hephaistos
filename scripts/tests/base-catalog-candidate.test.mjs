import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { buildCandidate, compareRoster } from '../base-catalog-candidate.mjs'

const read = (relative) => JSON.parse(readFileSync(new URL(relative, import.meta.url), 'utf8'))
const baseline = read('../../docs/v0.5.5/i18n/catalog/bases.json')
const release = read('../../docs/v1.0/base-catalog.json')

test('keeps baseline identities and official changes separate from missing metadata', () => {
  const candidate = buildCandidate(baseline, release)
  const sanctified = candidate.bases.find((base) => base.name === 'Sanctified Staff')
  assert.equal(sanctified.requiredLevel, 58)
  assert.equal(sanctified.status, 'changed')
  assert.equal(baseline[sanctified.metadataId].name, 'Sanctified Staff')
  const staff = candidate.bases.find((base) => base.key === 'rending-staff')
  assert.equal(staff.grantedSkill, 'Soul Rend')
  assert.equal(staff.requiredLevel, 33)
  assert.equal(staff.modifierPool, null)
  const spear = candidate.bases.find((base) => base.name === 'Bladed Spear')
  assert.equal(spear.metadataId, 'Metadata/Items/Weapons/OneHandWeapons/OneHandSpears/FourSpear11')
  assert.equal(candidate.itemClassChanges.find((item) => item.itemClass === 'Targes').grantedSkill, 'Parry')
})

test('promotes a renamed identity in place and rejects duplicate metadata IDs', () => {
  const id = 'Metadata/Items/Weapons/example'
  const known = { [id]: { name: 'Sword Spear' } }
  const candidate = buildCandidate(known, {
    ...release,
    changed: [{ previousName: 'Sword Spear', name: 'Bladed Spear' }],
  })
  assert.equal(candidate.bases.find((base) => base.metadataId === id).name, 'Bladed Spear')
  assert.equal(known[id].name, 'Sword Spear')
  const duplicate = { ...release, added: [{ ...release.added[0], metadataId: id }] }
  assert.throws(() => buildCandidate(known, duplicate), /Duplicate base identity/)
})

test('separates exact ID matches, page matches and unresolved variants', () => {
  const external = { Spears: {
    url: 'https://poe2db.tw/us/Spears',
    entries: [
      ['Bladed Spear', 'Bladed_Spear', 1],
      ['Current Spear', 'Current_Spear', 1],
      ['Variant Spear', 'Variant_Spear', 2],
      ['New Spear', 'New_Spear', 1],
      ['Duplicate Name', 'Duplicate_Name', 1],
    ],
  } }
  const base = (key, id, name, slug) => ({ key, id, name, sourceUrl: 'https://poe2db.tw/us/' + slug })
  const registrations = {
    old: base('old', 'same-id', 'Sword Spear', 'Sword_Spear'),
    current: base('current', 'known-id', 'Current Spear', 'Current_Spear'),
    variant: base('variant', 'variant-id', 'Variant Spear', 'Variant_Spear'),
    duplicate: base('duplicate', 'unrelated-id', 'Duplicate Name', 'Other_Duplicate_Name'),
  }
  const comparison = compareRoster(external, registrations, {
    'Sword Spear': { url: 'https://poe2db.tw/us/Bladed_Spear', metadataId: 'same-id' },
  }, { Spears: {
    Variant_Spear: { variants: [{ metadataId: 'variant-id' }, { metadataId: 'new-variant-id' }] },
  } })
  assert.deepEqual(comparison.classes[0].entries.map(({ status }) => status), [
    'matched-id', 'matched-page', 'ambiguous', 'not-matched', 'not-matched',
  ])
  assert.deepEqual(comparison.registeredNotMatched.map(({ key }) => key), ['duplicate'])
  assert.deepEqual(comparison.classes[0].entries[2].metadataIds, ['variant-id', 'new-variant-id'])
})

test('records the official hotfix series and ties published range additions to an exact item page', () => {
  const patch = read('../../docs/v1.0/patch-evidence.json')
  const evidence = read('../../docs/v1.0/external-roster.json')
  assert.deepEqual(patch.posts.map(({ hotfix }) => hotfix), [0, 1, 2, 3, 4, 5, 6, 7, 8])
  assert.equal(patch.posts.at(-1).hotfix, patch.latestHotfix)
  for (const [index, entry] of patch.posts.entries()) {
    assert.match(entry.sha256, /^[a-f0-9]{64}$/)
    assert(Date.parse(entry.retrievedAt) >= Date.parse(entry.publishedAt))
    if (index) assert(Date.parse(entry.publishedAt) >= Date.parse(patch.posts[index - 1].publishedAt))
  }
  for (const row of release.changed.filter(({ baseDamage }) => baseDamage)) {
    const page = evidence.individualBaseEvidence[row.previousName]
    assert.equal(row.metadataId, page.metadataId, row.previousName)
    assert.deepEqual(row.baseDamage, page.properties.baseDamage, row.previousName)
  }
  for (const { itemClass } of release.announcedClasses) {
    const details = evidence.newClassBaseEvidence.classes[itemClass]
    assert(evidence.equipment[itemClass].entries.every(([, slug]) => details[slug]?.variants.length))
    const pool = evidence.modifierPoolEvidence.classes[itemClass]
    assert.equal(pool.sourceSha256, evidence.equipment[itemClass].sha256)
    const { normal } = pool.publishedDropChanceCounts
    assert.deepEqual(Object.keys(normal), ['1'])
  }
  const published = evidence.pathOfBuildingBaseIndex.files.flatMap(({ entries }) => entries)
  const byId = new Map(published.map(([name, , metadataId]) => [metadataId, name]))
  assert.equal(byId.size, published.length)
  for (const name of ['Rending Staff', 'Sword Spear', 'Stout Crossbow']) {
    const row = evidence.individualBaseEvidence[name]
    assert.equal(byId.get(row.metadataId), row.name)
  }
})

test('keeps published ordinary weights separate from class pages with placeholder weights', () => {
  const pools = read('../../docs/v1.0/ordinary-pool-evidence.json')
  const roster = read('../../docs/v1.0/external-roster.json')
  const sizes = { Daggers: 157, 'One Hand Swords': 161, 'Two Hand Swords': 161, Traps: 149, 'Rending Staff': 118 }
  for (const [name, { ordinaryEntries, matchingNamesLevelsAndSides }] of Object.entries(pools.classes)) {
    assert.equal(ordinaryEntries.length, sizes[name], name)
    assert.equal(new Set(ordinaryEntries.map(([id]) => id)).size, ordinaryEntries.length, name)
    if (roster.modifierPoolEvidence.classes[name]) {
      assert.equal(roster.modifierPoolEvidence.classes[name].publishedDropChanceCounts.normal['1'], sizes[name])
      assert.equal(matchingNamesLevelsAndSides, sizes[name], name)
    }
    for (const [id, , side, minimum, maximum, weight, families, stats] of ordinaryEntries) {
      assert([1, 2].includes(side) && minimum > 0 && maximum >= minimum, id)
      assert(Number.isSafeInteger(weight) && weight > 1, id)
      assert(families.length && stats.every(([stat]) => stat), id)
    }
  }
})
