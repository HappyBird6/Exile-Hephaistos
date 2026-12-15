import assert from 'node:assert/strict'
import { readdirSync, readFileSync } from 'node:fs'
import { test } from 'node:test'
import { verifyTransitions, pendingSceptreAugments, recipeCandidates, verifyPendingPools, acquisitionCoverage, releaseBlockers, buildCandidate, compareRoster, includeLegacyRegistrations, reviewIdentities } from '../base-catalog-candidate.mjs'
import { readBaseCard } from '../base-audit/poe2db-base-card.mjs'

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
  assert.equal(staff.modifierPool, 'Staves:64')
  const verified = read('../../docs/v1.0/verified-ordinary-pools.json')
  assert.deepEqual(verified.profiles[staff.modifierPool].baseIds, [staff.metadataId])
  assert.equal(verified.profiles[staff.modifierPool].entries.length, 118)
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
      ['Unknown Variant', 'Unknown_Variant', 2],
      ['New Spear', 'New_Spear', 1],
      ['Duplicate Name', 'Duplicate_Name', 1],
    ],
  } }
  const base = (key, id, name, slug) => ({ key, id, name, sourceUrl: 'https://poe2db.tw/us/' + slug })
  const registrations = {
    old: base('old', 'same-id', 'Sword Spear', 'Sword_Spear'),
    current: base('current', 'known-id', 'Current Spear', 'Current_Spear'),
    variant: base('variant', 'variant-id', 'Variant Spear', 'Variant_Spear'),
    unknown: base('unknown', 'unverified-id', 'Unknown Variant', 'Unknown_Variant'),
    duplicate: base('duplicate', 'unrelated-id', 'Duplicate Name', 'Other_Duplicate_Name'),
  }
  const comparison = compareRoster(external, registrations, {
    'Sword Spear': { url: 'https://poe2db.tw/us/Bladed_Spear', metadataId: 'same-id' },
  }, { Spears: {
    Variant_Spear: { variants: [{ metadataId: 'variant-id' }, { metadataId: 'new-variant-id' }] },
  } })
  assert.deepEqual(comparison.classes[0].entries.map(({ status }) => status), [
    'matched-id', 'matched-page', 'ambiguous', 'ambiguous', 'not-matched', 'not-matched',
  ])
  assert.deepEqual(comparison.registeredNotMatched.map(({ key }) => key), ['unknown', 'duplicate'])
  assert.deepEqual(comparison.classes[0].entries[2].metadataIds, ['variant-id', 'new-variant-id'])
  assert.deepEqual(comparison.classes[0].entries[3].registeredIds, ['unverified-id'])
})

test('also compares registered bases served through legacy keys', () => {
  const { legacy } = read('../../backend/src/main/resources/catalog/base-policies.json')
  const registrations = includeLegacyRegistrations({}, legacy, baseline)
  const { equipment } = read('../../docs/v1.0/external-roster.json')
  const results = compareRoster(equipment, registrations, {})
  assert.equal(registrations['time-lost-ruby'].id, legacy['time-lost-ruby'].id)
  assert.equal(registrations['time-lost-ruby'].sourceUrl, 'https://poe2db.tw/us/Time-Lost_Ruby')
  assert.equal(results.classes.find(({ itemClass }) => itemClass === 'Jewels').entries
    .filter(({ registeredIds }) => registeredIds.length).length, 8)
  assert.deepEqual(results.registeredNotMatched, [])
})

test('reads the popup that owns the requested Type and ignores Runeforging previews', () => {
  const ordinary = 'Metadata/Items/Weapons/OneHandWeapons/OneHandMaces/FourOneHandMace3'
  const runeforged = 'Metadata/Items/Weapons/OneHandWeapons/OneHandMaces/FourOneHandMaceVerisium3'
  const property = (range) => `<div class="property"><span>Physical</span> Damage: <span>${range}</span></div>`
  const tab = (id, range, preview) => `<div class="tab-pane fade">
    <div class="py-2"><div class="newItemPopup NormalPopup item-popup--poe2">
      <div class="Stats">${property(range)}</div>
    </div></div>
    <div class="row"><div class="card name-value p-1">
      <div class="name">Type</div><div class="value">${id}</div>
    </div></div>
    <div class="card">${property(preview)}</div>
  </div>`
  const source = `<div class="page-content">
    ${tab(ordinary, '12-18', '51.5-77.5')}
    ${tab(runeforged, '51.5-77.5', '98-147')}
    <div class="tab-pane">${property('98-147')}</div>
  </div>`
  assert.deepEqual(readBaseCard(source, ordinary).baseDamage, { min: 12, max: 18 })
  assert.deepEqual(readBaseCard(source, runeforged).baseDamage, { min: 51.5, max: 77.5 })
  assert.throws(() => readBaseCard(source, 'Metadata/Items/Other'), /Expected one Type record/)
  const ambiguous = tab(ordinary, '12-18', '51.5-77.5').replace(
    '<div class="row">', `<div class="row"><div class="card name-value p-1">
      <div class="name">Type</div><div class="value">${runeforged}</div>
    </div>`,
  )
  assert.throws(() => readBaseCard(ambiguous, ordinary), /Ambiguous item section/)
})

test('records the official hotfix series and ties published range additions to an exact item page', () => {
  const patch = read('../../docs/v1.0/patch-evidence.json')
  const evidence = read('../../docs/v1.0/external-roster.json')
  assert.deepEqual(patch.posts.map(({ patch, hotfix }) => [patch, hotfix]), [
    ...Array.from({ length: 10 }, (_, i) => ['1.0.0', i]), ['1.0.0b', 0], ['1.0.0b', 1], ['1.0.0b', 2],
  ])
  assert.equal(patch.posts.at(-1).patch, patch.latestPatch)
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

test('uses verified ordinary weights and tags in the server catalog and unblocks the exact bases', () => {
  const { profiles, tagsBySourceId, definitions } = read('../../docs/v1.0/verified-ordinary-pools.json')
  const catalog = '../../backend/src/main/resources/catalog/'
  const { pendingPoolBaseIds } = read(`${catalog}release-availability.json`)
  const ordinaryModifierReplacements = read(`${catalog}ordinary-modifier-replacements.json`)
  const pending = new Set(pendingPoolBaseIds)
  const expectedReplacements = new Map()
  for (const [id, { previousId }] of Object.entries(definitions)) {
    if (previousId) expectedReplacements.set(previousId, [...(expectedReplacements.get(previousId) ?? []), id])
  }
  assert.deepEqual(ordinaryModifierReplacements, Object.fromEntries(expectedReplacements))
  const registeredPools = new Map(Object.values(read(`${catalog}top-bases.json`))
    .map(base => [base.id, base.pool]))
  const bases = new Map(readdirSync(new URL(catalog, import.meta.url), { withFileTypes: true })
    .filter(entry => entry.isDirectory())
    .map(entry => read(`${catalog}${entry.name}/catalog.json`))
    .map(value => [value.base.id, value]))
  for (const { baseIds, entries, source } of Object.values(profiles)) {
    const expected = new Map(entries.map(([sourceId, id, weight]) =>
      [id, { weight, tags: new Set(tagsBySourceId[sourceId]) }]))
    for (const id of baseIds) {
      assert(!pending.has(id), id)
      const { metadata, modifiers } = bases.get(id) ?? read(`${catalog}${registeredPools.get(id)}/catalog.json`)
      assert.equal(metadata.sourceUrl, source.url, id)
      assert.equal(metadata.weightPolicy, 'VERIFIED_1_0_ORDINARY_WEIGHTS', id)
      const actual = new Map(modifiers.filter(d => d.weight > 0).map(d =>
        [d.id, { weight: d.weight, tags: new Set(d.tags) }]))
      assert.deepEqual(actual, expected, id)
    }
  }
})

test('retains the ordinary gate for each Jewel with unresolved game weights', () => {
  const evidence = read('../../docs/v1.0/ordinary-pool-evidence.json').unresolvedRegisteredPools
  const { pendingPoolBaseIds } = read('../../backend/src/main/resources/catalog/release-availability.json')
  const expected = []
  for (const row of Object.values(evidence)) {
    assert.deepEqual(row.observedWeights, { poe2db: [1], craftOfExile: [1] })
    assert(row.confirmedDisplayModifierIds.length > 0)
    expected.push(...row.baseIds)
  }
  assert.equal(expected.length, 8)
  assert.deepEqual(new Set(pendingPoolBaseIds), new Set(expected))
})

test('accounts for primary, upgraded, source-only and unmodifiable IDs separately', () => {
  const evidence = read('../../docs/v1.0/external-roster.json')
  const { observed } = read('../../docs/v1.0/patch-evidence.json').externalChecks.prosperosCoin
  const entries = evidence.pathOfBuildingBaseIndex.files.flatMap(({ entries }) =>
    entries.map(([name, , metadataId]) => ({ name, metadataId })))
  const { legacy } = read('../../backend/src/main/resources/catalog/base-policies.json')
  const registered = includeLegacyRegistrations(
    read('../../backend/src/main/resources/catalog/top-bases.json'), legacy, baseline)
  const review = (rows) => reviewIdentities(rows, registered, evidence.variantReview, observed.metadataIds)
  const result = review(entries)
  assert.equal(result.known.size, entries.length)
  assert.equal(result.statuses['ascendancy-coin'], 2)
  const recipes = read('../../docs/v1.0/patch-evidence.json').externalChecks.runeforging.recipes
  const upgrades = recipeCandidates(entries.map(row => ({ ...row, review: result.known.get(row.metadataId) })), recipes)
  assert.equal(upgrades.length, result.statuses['conditional-upgrade'] ?? 0)
  const lace = recipes.find(row => row.unique === 'Radiant Grief')
  assert.equal(lace.base, 'Lace Hood')
  assert.equal(lace.result, 'Runemastered Lace Hood')
  assert(recipes.every(row => row.materials.Verisium > 0))
  assert.equal(result.statuses.unmodifiable, 2)
  assert.equal(result.additional.length, 7)
  assert.throws(() => review([...entries, entries[0]]), /Duplicate published/)
  assert.throws(() => review([...entries, { ...entries[0], metadataId: 'unknown' }]), /Unclassified/)
  const cannon = buildCandidate(baseline, release).bases.find(({ name }) => name === 'Trarthan Cannon')
  const page = evidence.individualBaseEvidence['Trarthan Cannon Crossbow']
  assert.equal(cannon.metadataId, page.metadataId)
  assert.equal(cannon.affectsExistingItems, false)
  assert.equal(cannon.additionalImplicitText, page.properties.implicitText[1].replace('(25—35)', '25-35'))
})

test('distinguishes static material bindings from pending draw weights and rejects orphan actions', () => {
  const material = {
    actions: { LIQUID: 'liquid' }, profiles: { liquid: { kind: 'LIQUID' } },
    byBase: { ruby: 0 }, rows: [{ targets: { LIQUID: { ids: ['mod'] } } }],
  }
  const run = () => acquisitionCoverage({ ruby: { id: 'R' } }, material, { bases: { R: ['reveal'] } },
    { pools: {} }, { pendingPoolBaseIds: ['R'] })
  assert.deepEqual(run()[0], {
    key: 'ruby', metadataId: 'R', ordinaryWeightPending: true, manualRevealCandidates: 1,
    augmentPools: {}, materialBindings: { LIQUID: ['LIQUID'] },
  })
  material.actions.ORPHAN = 'liquid'
  assert.throws(run, /without a target/)
  material.rows[0].targets.LIQUID.ids.push('mod')
  assert.throws(run, /Invalid material outcomes/)
})

test('the release check distinguishes classified evidence gaps from completed work', () => {
  const review = { statuses: { registered: 10, historical: 1 }, additional: [] }
  const data = { pendingBases: [], pendingPoolBaseIds: [], pendingRuneIds: [], pendingCurrencyIds: [], pendingMaterials: [], fluxes: [] }
  assert.deepEqual(releaseBlockers(review, data, []), {})
  data.pendingPoolBaseIds.push('unverified')
  review.statuses['index-only'] = 2
  assert.deepEqual(releaseBlockers(review, data, []), { indexOnly: 2, pendingPoolWeights: 1 })
})

test('rune name transitions retain the historical source key and never infer seven drops by count', () => {
  const { runeIndexComparison: review } = read('../../docs/v1.0/patch-evidence.json').externalChecks
  const rows = Object.entries(review.candidates)
  assert.equal(review.observedLegacyCount, 73)
  assert.equal(rows.length, 16)
  assert.equal(new Set(rows.map(([, row]) => row.metadataId)).size, rows.length)
  assert.equal(rows.filter(([key, row]) => key.startsWith('Legacy_of_') && !row.previous).length, 10)
  for (const [key, row] of rows) {
    assert.equal(row.url, 'https://poe2db.tw/us/' + key)
    assert.match(row.sha256, /^[a-f0-9]{64}$/)
    assert.ok(Object.values(row.byType).every(group => group.ordinary.length && group.bonded.length))
    if (!row.previous) {
      assert.equal(row.status, 'unverified-acquisition')
      continue
    }
    assert.equal(row.status, 'history-review')
    assert.ok(row.previous.source.startsWith('docs/legacy/evidence/0.5.5/'))
    const old = readFileSync(new URL('../../' + row.previous.source, import.meta.url), 'utf8')
    const token = row.previous.matchedBy === 'metadataId'
      ? row.metadataId.split('/').at(-1) : 'LegacyofHornsofBynden'
    assert.ok(old.split(row.previous.id).slice(0, -1).some(chunk => chunk.slice(-300).includes(token)) ||
      old.split(row.previous.id).slice(1).some(chunk => chunk.slice(0, 300).includes(token)), key)
  }
})

test('release refuses erased weight gaps and separates evidence from ineligibility', () => {
  const review = { statuses: {}, additional: [] }
  const data = { pendingBases: [], pendingPoolBaseIds: [], pendingRuneIds: [],
    pendingCurrencyIds: [], pendingMaterials: [], fluxes: [] }
  assert.throws(() => verifyPendingPools(data, {
    unresolvedRegisteredPools: { jewel: { baseIds: ['j'] } },
  }), /weight evidence/)
  const empty = { baseIds: ['s'], status: 'noPublishedCandidates' }
  assert.deepEqual(releaseBlockers(review, data, [], ['stat'], [empty]),
    { unreviewedGoalStats: 1, pendingRevealRules: 1 })
  empty.status = 'confirmedIneligible'
  assert.equal(releaseBlockers(review, data, [], [], [empty]).pendingRevealRules, 1)
  empty.ineligibilityEvidence = { url: 'https://example.org/rules', reason: 'cannot be modified' }
  assert.deepEqual(releaseBlockers(review, data, [], [], [empty]), {})
})

test('sceptre Idol effects remain blocked independently of the pending rune list', () => {
  const augments = read('../../frontend/src/features/crafting/augments.json')
  const policies = read('../../backend/src/main/resources/catalog/base-policies.json')
  const { sceptreIdols } = read('../../docs/v1.0/patch-evidence.json').releaseAudit
  const pending = pendingSceptreAugments(augments, policies, sceptreIdols)
  assert.deepEqual(pending.sort(), ['Fox_Idol', 'Idol_of_Maxarius', 'Idol_of_Thruldana'])
  const data = { pendingBases: [], pendingPoolBaseIds: [], pendingRuneIds: [], pendingCurrencyIds: [], pendingMaterials: [], fluxes: [] }
  assert.deepEqual(releaseBlockers({ statuses: {}, additional: [] }, data, [], [], [], pending), { pendingSceptreAugments: pending.length })
  policies.families.sceptres.socketExecutionMaximum = 1
  assert.deepEqual(pendingSceptreAugments(augments, policies, sceptreIdols).sort(), pending)
  sceptreIdols.Fox_Idol = { status: 'verified', maximum: 1 }
  assert.throws(() => pendingSceptreAugments(augments, policies, sceptreIdols), /Missing Sceptre evidence/)
  Object.assign(sceptreIdols.Fox_Idol, { url: 'https://example.org', sha256: 'a'.repeat(64),
    reason: 'fixture', socketSource: 'fixture', installation: 'fixture' })
  assert.deepEqual(pendingSceptreAugments(augments, policies, sceptreIdols).sort(), pending.slice(1))
})

test('a result ID must have its own page, class-compatible source and positive costs', () => {
  const data = read('../../docs/v1.0/base-transitions.json')
  const published = Object.entries(data.bases).map(([metadataId, row]) =>
    ({ metadataId, name: row.name, review: { status: data.upgrades[metadataId] ? 'conditional-upgrade' : 'registered' } }))
  const { recipes } = read('../../docs/v1.0/patch-evidence.json').externalChecks.runeforging
  const check = () => verifyTransitions(published, data, recipes)
  const result = check()
  const id = 'Metadata/Items/Armours/BodyArmours/FourBodyStr1Verisium'
  assert.equal(result[id].status, 'linked')
  const entry = data.upgrades[id]
  const [row] = entry.recipes
  assert.equal(row.materials.Verisium, 20)
  assert.deepEqual(row.sourceIds, ['Metadata/Items/Armours/BodyArmours/FourBodyStr1'])
  row.materials.Verisium = 0
  assert.throws(check, /Invalid recipe cost/)
  row.materials.Verisium = 20
  row.sourceIds = [id]
  assert.throws(check, /Invalid transformation/)
  delete data.upgrades[id]
  assert.throws(check, /Upgrade roster mismatch/)
})

test('explicit release states take precedence and cannot mask active registrations', () => {
  const { releaseAudit } = read('../../docs/v1.0/patch-evidence.json')
  const published = Object.keys(releaseAudit.releaseStates).map(metadataId => ({ metadataId, name: metadataId }))
  const review = registrations => reviewIdentities(published, registrations,
    { pageById: {}, unmodifiableIds: [], indexOnly: {} }, [], releaseAudit)
  const result = review({})
  for (const [id, status] of Object.entries(releaseAudit.releaseStates))
    assert.equal(result.known.get(id).status, status)
  assert.throws(() => review({ forged: { id: published[0].metadataId } }))
  delete releaseAudit.sources.base_items.sha256
  assert.throws(() => review({}))
})
