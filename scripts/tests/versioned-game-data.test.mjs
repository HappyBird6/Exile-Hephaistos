import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { spawnSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { validateAugmentReviews, releaseBaseDisplay, catalogSourceDirectory, verifiedOrdinaryPools } from '../catalog-release.mjs'
import { gameDataOutputs, verifiedDraws } from '../game-data-outputs.mjs'
import { validatePublishedIds, projectedSlotStat, validatePriorIds, allocate, domains, synchronize, validateJewelDefinitions, validateReleaseBindings, versionRoot } from '../versioned-game-data.mjs'

test('IDs survive sorting changes, retirement, restoration and JSON round trips', () => {
  const initial = allocate(null, ['zulu', 'middle'], 'bases')
  const next = allocate(JSON.parse(JSON.stringify(initial)), ['alpha', 'zulu'], 'bases')
  const byKey = value => Object.fromEntries(value.entries.map(row => [row.sourceKey, row]))
  assert.equal(byKey(next).zulu.id, byKey(initial).zulu.id)
  assert.equal(byKey(next).middle.retired, true)
  assert(!initial.entries.some(row => row.id === byKey(next).alpha.id))
  const restored = allocate(next, ['middle', 'alpha', 'zulu'], 'bases')
  assert.equal(byKey(restored).middle.id, byKey(initial).middle.id)
  assert.equal(byKey(restored).middle.retired, false)
  assert.deepEqual(allocate(restored, ['zulu', 'middle', 'alpha'], 'bases'), restored)
})

test('ambiguous or malformed registries fail instead of silently assigning new IDs', () => {
  const registry = allocate(null, ['one', 'two'], 'modifiers')
  const duplicateId = structuredClone(registry)
  duplicateId.entries[1].id = duplicateId.entries[0].id
  assert.throws(() => allocate(duplicateId, ['one', 'two'], 'modifiers'), /Duplicate ID/)
  const duplicateKey = structuredClone(registry)
  duplicateKey.entries[1].sourceKey = duplicateKey.entries[0].sourceKey
  assert.throws(() => allocate(duplicateKey, ['one', 'two'], 'modifiers'), /Duplicate source key/)
  assert.throws(() => allocate(registry, ['one'], 'stats'), /Invalid ID/)
  const malformed = structuredClone(registry)
  malformed.entries[0].id = 'm00001'
  assert.throws(() => allocate(malformed, ['one'], 'modifiers'), /Noncanonical ID/)
  assert.equal(new Set(Object.values(domains)).size, Object.keys(domains).length)
})

const repository = fileURLToPath(new URL('../..', import.meta.url))
function fixture(t) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'versioned-data-'))
  t.after(() => fs.rmSync(root, { recursive: true, force: true }))
  fs.cpSync(path.join(repository, versionRoot), path.join(root, versionRoot), { recursive: true })
  const baseRoot = path.relative(repository, catalogSourceDirectory(path.join(repository, versionRoot)))
  if (baseRoot !== versionRoot)
    fs.cpSync(path.join(repository, baseRoot), path.join(root, baseRoot), { recursive: true })
  const read = name => fs.readFileSync(path.join(root, name))
  const load = name => JSON.parse(read(name))
  const write = (name, value) => {
    const file = path.join(root, name)
    fs.mkdirSync(path.dirname(file), { recursive: true })
    fs.writeFileSync(file, Buffer.isBuffer(value) || typeof value === 'string' ? value : JSON.stringify(value))
  }
  synchronize(root, true)
  return { root, read, load, write, baseRoot }
}

test('read-only checks reject drift and no-op generation leaves file watchers alone', t => {
  const { root, read, write, baseRoot } = fixture(t)
  const mirror = 'backend/src/main/resources/catalog/top-bases.json'
  synchronize(root)
  const readonly = 'crafting/goalfilter/definitions-v5-readonly.json'
  assert.deepEqual(read(`backend/src/main/resources/${readonly}`), read(`${baseRoot}/game-data/${readonly}`))
  const original = read(`${versionRoot}/manifest.json`)
  write(mirror, '{}')
  assert.throws(() => synchronize(root), /Data drift/)
  assert.equal(read(mirror).toString(), '{}')
  assert.deepEqual(read(`${versionRoot}/manifest.json`), original)
  synchronize(root, true)
  fs.utimesSync(path.join(root, mirror), new Date('2000-01-01'), new Date('2000-01-01'))
  synchronize(root, true)
  assert.equal(fs.statSync(path.join(root, mirror)).mtimeMs, new Date('2000-01-01').getTime())
})

test('translation changes preserve IDs and prose needs no generation', t => {
  const { root, load, read, write, baseRoot } = fixture(t)
  const mapping = `${versionRoot}/mappings/bases.json`
  const initial = read(mapping)
  const texts = `${baseRoot}/i18n/catalog/bases.json`
  const names = load(texts)
  const id = load('backend/src/main/resources/catalog/top-bases.json').soldier.id
  names[id].name = 'Changed display name'
  write(texts, names)
  synchronize(root, true)
  assert.equal(load('backend/src/main/resources/catalog/top-bases.json').soldier.name, 'Changed display name')
  assert.deepEqual(read(mapping), initial)
  write(`${versionRoot}/game-rule/currency.md`, '# Changed prose\n')
  synchronize(root)
})

test('missing published mappings fail before runtime writes', t => {
  const { root, read, write } = fixture(t)
  fs.unlinkSync(path.join(root, versionRoot, 'mappings/bases.json'))
  write(`${versionRoot}/game-data/crafting/new-resource.json`, {})
  const original = read('backend/src/main/resources/catalog/top-bases.json')
  assert.throws(() => synchronize(root, true), /Published mapping is missing/)
  assert.deepEqual(read('backend/src/main/resources/catalog/top-bases.json'), original)
  assert(!fs.existsSync(path.join(root, 'backend/src/main/resources/crafting/new-resource.json')))
})

test('generated paths cannot escape the repository and unknown source folders fail', t => {
  const { root, load, write } = fixture(t)
  const name = `${versionRoot}/manifest.json`
  const manifest = load(name)
  manifest.generated[0].runtimePath = 'backend/src/main/resources/../../../../outside.json'
  write(name, manifest)
  assert.throws(() => synchronize(root, true), /Invalid generated resource path/)
  assert(!fs.existsSync(path.join(root, 'outside.json')))
  write(`${versionRoot}/game-data/unknown/new.json`, {})
  assert.throws(() => synchronize(root, true), /Unknown game-data directory/)
})

test('removing a source requires explicit archival of its runtime output', t => {
  const { root, write } = fixture(t)
  const source = `${versionRoot}/game-data/crafting/workflow-test.json`
  const runtime = 'backend/src/main/resources/crafting/workflow-test.json'
  write(source, {})
  synchronize(root, true)
  fs.unlinkSync(path.join(root, source))
  assert.throws(() => synchronize(root, true), /review and archive it explicitly/)
  assert(fs.existsSync(path.join(root, runtime)))
  fs.unlinkSync(path.join(root, runtime))
  synchronize(root, true)
  synchronize(root)
})

test('one CLI command updates seals, stable IDs, both mirrors and public policy', t => {
  const { root, load, write, read, baseRoot } = fixture(t)
  for (const file of [
    'README.md', 'backend/src/main/resources/contracts',
    'docs/contracts/workbench-definitions-v1.schema.json', 'docs/contracts/goal-definitions-v1.schema.json',
    'scripts/versioned-game-data.mjs', 'scripts/catalog-version.mjs', 'scripts/id-transport.mjs',
    'scripts/update-ruleset-manifest.mjs', 'scripts/catalog-data.mjs',
    'scripts/game-data-outputs.mjs', 'scripts/catalog-release.mjs', 'scripts/base-catalog-candidate.mjs', 'scripts/modifier-data.mjs', 'scripts/sync-workbench-data.mjs',
    'scripts/sync-public-contracts.mjs', 'scripts/public-contracts.mjs',
  ]) {
    fs.mkdirSync(path.dirname(path.join(root, file)), { recursive: true })
    fs.cpSync(path.join(repository, file), path.join(root, file), { recursive: true })
  }
  for (const folder of ['frontend/src/shared/contracts', 'infra/docker']) fs.mkdirSync(path.join(root, folder), { recursive: true })
  const namesFile = `${baseRoot}/i18n/catalog/bases.json`
  const names = load(namesFile)
  names[load('backend/src/main/resources/catalog/top-bases.json').soldier.id].name = 'Workflow test base'
  write(namesFile, names)
  write(`${versionRoot}/game-data/crafting/workflow-test.json`, { modifiers: [{ id: 'workflow:test', affixType: 'PREFIX', stats: [] }] })
  const policy = 'backend/src/main/resources/contracts/chaos-repeat.json'
  write(policy, { ...load(policy), defaultUses: 700 })
  const templateSource = `${versionRoot}/i18n/modifierTemplates.json`
  const templateMirror = 'frontend/src/shared/i18n/modifierTemplates.json'
  const checksum = 'backend/src/main/resources/chaosrepeat/modifierTemplates.sha256'
  const oldChecksum = read(checksum).toString().trim()
  const templates = load(`${baseRoot}/i18n/modifierTemplates.json`)
  const template = Object.values(templates.templates.en)[0]
  template.name = 'Workflow test template'
  write(templateSource, templates)
  const oldIds = load(`${versionRoot}/mappings/modifiers.json`).entries
  const run = flag => spawnSync(process.execPath, [path.join(root, 'scripts/versioned-game-data.mjs'), flag], {
    cwd: os.tmpdir(), encoding: 'utf8', env: { ...process.env, HEPHAISTOS_CONTRACT_ROOT: root },
  })
  assert.notEqual(run('--check').status, 0)
  const result = run('--write')
  assert.equal(result.status, 0, result.stderr)
  assert.equal(run('--check').status, 0)
  const newChecksum = read(checksum).toString().trim()
  assert.notEqual(newChecksum, oldChecksum)
  assert.equal(newChecksum, createHash('sha256').update(read(templateMirror)).digest('hex'))
  assert.equal(load('backend/src/main/resources/catalog/top-bases.json').soldier.name, 'Workflow test base')
  assert.equal(load('frontend/src/features/crafting/topBases.json').soldier.name, 'Workflow test base')
  assert(load('backend/src/main/resources/crafting/ruleset-v1.json').files['catalog/solar-amulet/catalog.json'])
  const newIds = load(`${versionRoot}/mappings/modifiers.json`).entries
  assert.deepEqual(newIds.slice(0, oldIds.length), oldIds)
  assert.equal(newIds.at(-1).sourceKey, 'workflow:test')
  const transport = load('backend/src/main/resources/contracts/game-ids-v1.json')
  assert.equal(transport.domains.modifiers[newIds.at(-1).id], 'workflow:test')
  assert.deepEqual(read('backend/src/main/resources/contracts/game-ids-v1.json'), read('frontend/src/shared/contracts/gameIds.json'))
  assert.match(read('README.md').toString(), /기본 700/)
  assert.match(read('frontend/src/shared/contracts/public.ts').toString(), /"defaultUses":700/)
  const manifest = read(`${versionRoot}/manifest.json`)
  assert.equal(run('--write').status, 0)
  assert.deepEqual(read(`${versionRoot}/manifest.json`), manifest)
})

test('shared reveal definitions drive both consumers and missing references fail', t => {
  const { root, load, write, baseRoot } = fixture(t)
  const source = `${versionRoot}/game-data/modifiers/reveal.json`
  const registry = load(source.replace(versionRoot, baseRoot))
  const id = Object.keys(registry.desecrated.definitions)[0]
  registry.desecrated.definitions[id].stats[0].max = 42
  write(source, registry)
  const outputs = gameDataOutputs(path.join(root, versionRoot))
  assert.equal(outputs.get('backend/src/main/resources/catalog/manual-reveal.json').value.definitions.find(d => d.id === id).stats[0].max, 42)
  assert.equal(outputs.get('frontend/src/features/crafting/manualRevealDefinitions.json').value.definitions[id].stats[0].max, 42)
  delete registry.desecrated.definitions[id]
  write(source, registry)
  assert.throws(() => gameDataOutputs(path.join(root, versionRoot)), /Unknown modifier reference/)
})

test('a confirmed tier leaves pending display without unblocking an unknown draw pool', t => {
  const { root, load, write, baseRoot } = fixture(t)
  const source = path.join(root, versionRoot)
  const browser = 'frontend/src/features/crafting/releaseAvailability.json'
  const server = 'backend/src/main/resources/catalog/dueling-wand/catalog.json'
  const base = gameDataOutputs(source).get(server).value.base.id
  const verifiedFile = `${versionRoot}/verified-ordinary-pools.json`
  const verified = load(verifiedFile)
  for (const [key, profile] of Object.entries(verified.profiles)) {
    if (!profile.baseIds.includes(base)) continue
    profile.baseIds = profile.baseIds.filter(id => id !== base)
    if (!profile.baseIds.length) delete verified.profiles[key]
  }
  write(verifiedFile, verified)
  const before = gameDataOutputs(source)
  const pending = ({ pendingModifierTiers: { rows, byBase } }) => rows[byBase[base]]
  const unavailable = pending(before.get(browser).value)[0]
  assert.deepEqual([unavailable.min, unavailable.max, unavailable.weight], [null, null, null])
  assert(!before.get(server).value.modifiers.some(d => d.id === unavailable.id))
  const { min, max } = gameDataOutputs(path.join(root, baseRoot))
    .get(server).value.modifiers.find(d => d.id === unavailable.id).stats[0]
  const releaseFile = `${versionRoot}/crafting-changes.json`
  const release = load(releaseFile)
  release.confirmedRanges.wands ??= {}
  release.confirmedRanges.wands[unavailable.stat] = [[min, max], [min + 1, max + 1]]
  write(releaseFile, release)
  const after = gameDataOutputs(source)
  const confirmed = after.get(server).value.modifiers.find(d => d.id === unavailable.id)
  assert.deepEqual([confirmed.stats[0].min, confirmed.stats[0].max], [min + 1, max + 1])
  assert(!pending(after.get(browser).value).some(d => d.id === confirmed.id))
  assert(after.get(browser).value.pendingPoolBaseIds.includes(base))
  assert.deepEqual(
    after.get('frontend/src/shared/i18n/modifierTemplates.json').value.definitions[confirmed.id].stats,
    confirmed.stats,
  )
})

test('one base essence patch drives the server and the browser verification row', t => {
  const { root, load, write, baseRoot } = fixture(t)
  const source = `${versionRoot}/game-data/crafting/essences/targets.json`
  const bindings = load(source.replace(versionRoot, baseRoot))
  const base = 'Metadata/Items/Armours/Gloves/FourGlovesStr1'
  const fixed = bindings.groups[bindings.bases[base]].fixed
  const replacement = fixed.ESSENCE_BODY
  assert.notDeepEqual(fixed.LESSER_ESSENCE_BODY, replacement)
  fixed.LESSER_ESSENCE_BODY = replacement
  write(source, bindings)
  const outputs = gameDataOutputs(path.join(root, versionRoot))
  const server = outputs.get('backend/src/main/resources/crafting/workbench-definitions-v1.json').value
  const browser = outputs.get('frontend/src/features/crafting/materialVerification.json').value
  const targets = browser.rows[browser.byBase.stocky].targets
  const verified = load(`${versionRoot}/verified-ordinary-pools.json`)
  const profile = Object.values(verified.profiles).find(row => row.baseIds.includes(base))
  const updated = replacement.map(id => profile.entries.find(([, activeId]) =>
    verified.definitions[activeId]?.previousId === id,
  )?.[1] ?? id)
  assert.deepEqual(server.baseTargets[base].fixed.LESSER_ESSENCE_BODY, updated)
  assert.deepEqual(targets.LESSER_ESSENCE_BODY.ids, updated)
  assert.equal(targets.LESSER_ESSENCE_BODY.level, targets.ESSENCE_BODY.level)
  assert.notDeepEqual(browser.rows[browser.byBase.solar].targets.LESSER_ESSENCE_BODY.ids, updated)
})

test('translated tooltip wording cannot change target eligibility; unknown probability stays explicit', t => {
  const { root, load, write, baseRoot } = fixture(t)
  const texts = `${versionRoot}/i18n/materials/en.json`
  const translated = load(texts.replace(versionRoot, baseRoot))
  for (const item of Object.values(translated)) if (item.lines) item.lines = ['번역된 설명']
  const targets = load('frontend/src/features/crafting/materialTargetClasses.json')
  write(texts, translated)
  const outputs = gameDataOutputs(path.join(root, versionRoot))
  assert.deepEqual(outputs.get('frontend/src/features/crafting/materialTargetClasses.json').value, targets)
  const source = `${versionRoot}/game-data/crafting/reveal/options.json`
  const options = load(source.replace(versionRoot, baseRoot))
  options.selectionPolicy.probability = 0
  write(source, options)
  assert.throws(() => gameDataOutputs(path.join(root, versionRoot)), /no reviewed probability/)
})

test('unhandled files fail instead of becoming unused second sources', t => {
  const { root, write } = fixture(t)
  write(`${versionRoot}/game-data/crafting/essences/unhandled.json`, {})
  assert.throws(() => gameDataOutputs(path.join(root, versionRoot)), /Source has no generation rule/)
})

test('every published essence base has the same guaranteed targets in the workbench material picker', () => {
  const load = file => JSON.parse(fs.readFileSync(path.join(repository, file), 'utf8'))
  const crafting = 'backend/src/main/resources/crafting/'
  const { entries } = load(crafting + 'registry-v2.json')
  const { sets } = load(crafting + 'supported-base-sets-v1.json')
  const { rows, byBase } = load('frontend/src/features/crafting/materialVerification.json')
  const bases = load('backend/src/main/resources/catalog/top-bases.json')
  const policies = load('backend/src/main/resources/catalog/base-policies.json')
  const release = load('backend/src/main/resources/catalog/release-availability.json')
  for (const entry of entries.filter(entry => entry.category === 'ESSENCE' && entry.action)) {
    const published = (entry.supportedBases ?? sets[entry.supportedBaseSet]).filter(key =>
      !release.pendingMaterialByBase[bases[key]?.id ?? policies.legacy[key]?.id]?.includes(entry.action),
    )
    const applicable = Object.keys(byBase).filter(base => rows[byBase[base]].targets[entry.action])
    assert.deepEqual(new Set(published), new Set(applicable), entry.id)
  }
})

test('a new compound tier enters only the catalog pools that reference it', t => {
  const { root, load, write, baseRoot } = fixture(t)
  const source = `${versionRoot}/game-data/modifiers/bows.json`
  const textSource = `${versionRoot}/i18n/catalog/modifiers.en.json`
  const poolSource = `${versionRoot}/game-data/catalog/bows/modifier-pools.json`
  const mappings = `${versionRoot}/mappings/modifiers.json`
  const bowCatalog = 'backend/src/main/resources/catalog/cavalry-bow/catalog.json'
  const amuletCatalog = 'backend/src/main/resources/catalog/solar-amulet/catalog.json'
  const oldIds = load(mappings).entries
  const modifiers = load(source.replace(versionRoot, baseRoot))
  const names = load(textSource.replace(versionRoot, baseRoot))
  const pools = load(poolSource.replace(versionRoot, baseRoot))
  const group = modifiers.normal.groups['crude-bow:prefix:LocalIncreasedPhysicalDamagePercentAndAccuracyRating']
  const example = group.tiers['crude-bow:prefix:squire-s']
  const id = 'fixture:compound-bow-tier'
  const ranges = [[501, 550], [181, 190]]
  group.tiers[id] = { ...example, tier: Math.max(...Object.values(group.tiers).map(row => row.tier)) + 1, requiredItemLevel: 82, ranges }
  names[id] = { ...names['crude-bow:prefix:squire-s'], name: 'Fixture compound tier' }
  pools.default.push(id)
  write(source, modifiers)
  write(textSource, names)
  write(poolSource, pools)

  synchronize(root, true)
  synchronize(root)
  const compound = load(bowCatalog).modifiers.find(row => row.id === id)
  assert.equal(compound.requiredItemLevel, 82)
  assert.deepEqual(compound.stats, [
    { id: 'local_accuracy_rating', min: 501, max: 550 },
    { id: 'local_physical_damage_+%', min: 181, max: 190 },
  ])
  assert(!load(amuletCatalog).modifiers.some(row => row.id === id))
  const newEntries = new Map(load(mappings).entries.map(row => [row.sourceKey, row.id]))
  assert(newEntries.has(id))
  for (const { sourceKey, id: stableId } of oldIds) assert.equal(newEntries.get(sourceKey), stableId)
})

test('reviewed crossbows reach both pickers and use the validated ordinary pool', () => {
  const load = file => JSON.parse(fs.readFileSync(path.join(repository, file), 'utf8'))
  const server = load('backend/src/main/resources/catalog/top-bases.json')
  const browser = load('frontend/src/features/crafting/topBases.json')
  const catalog = key => load(`backend/src/main/resources/catalog/${key}/catalog.json`)
  const augments = load('frontend/src/features/crafting/augmentCrafting.json')
  const assets = load('frontend/src/features/crafting/base-picker/baseImageSources.json')
  const verification = load('frontend/src/features/crafting/materialVerification.json')
  const parent = catalog('engraved-crossbow')
  for (const key of [
    'bleak-crossbow', 'dedalian-crossbow', 'esoteric-crossbow',
    'painted-crossbow', 'robust-crossbow', 'stout-crossbow',
  ]) {
    const source = load(`docs/legacy/raw-data/catalog/${key}/base-source.json`)
    assert.equal(source.verifiedOrdinaryRows, 146)
    const id = source.localized.en.fields.Type
    assert.equal(server[key].id, id)
    assert.deepEqual(browser[key], server[key])
    assert.equal(catalog(key).base.id, id)
    const child = catalog(key)
    assert.equal(child.base.implicitModifierId, key === 'bleak-crossbow' ? 'bleak-crossbow:implicit:extra-bolt' : '')
    assert.deepEqual(child.modifiers.filter(mod => mod.layer !== 'IMPLICIT'), parent.modifiers)
    assert.deepEqual(augments.pools[id], augments.pools[parent.base.id])
    assert.equal(verification.byBase[key], verification.byBase['engraved-crossbow'])
    assert.equal(assets[id].sourceSha256, source.localized.en.sha256)
    assert.equal(Object.keys(source.localized).length, 8)
  }
})

test('expanded bases retain reviewed catalog and material behavior in both projections', () => {
  const bytes = file => fs.readFileSync(path.join(repository, file))
  const load = file => JSON.parse(bytes(file))
  const sha256 = file => createHash('sha256').update(bytes(file)).digest('hex')
  const server = load('backend/src/main/resources/catalog/top-bases.json')
  const browser = load('frontend/src/features/crafting/topBases.json')
  const assets = load('frontend/src/features/crafting/base-picker/baseImageSources.json')
  const registry = load('backend/src/main/resources/crafting/registry-v2.json')
  const verification = load('frontend/src/features/crafting/materialVerification.json')
  const augments = load('frontend/src/features/crafting/augmentCrafting.json')
  const catalogs = new Map()
  function catalog(pool) {
    if (!catalogs.has(pool)) {
      catalogs.set(pool, load(`backend/src/main/resources/catalog/${pool}/catalog.json`))
    }
    return catalogs.get(pool)
  }
  const release = load('backend/src/main/resources/catalog/release-availability.json')
  const changes = new Map(release.baseChanges.map(row => [row.metadataId, row]))
  const tested = []
  for (const base of Object.values(server)) {
    const image = assets[base.id]
    if (!image?.source.endsWith('/base-source.json')) continue
    const proof = load(image.source)
    if (!proof.reviewedOrdinaryEvidence) continue

    const parent = server[proof.reviewedPool]
    const sources = Object.values(proof.localized)
    const newCatalog = catalog(base.pool)
    const parentCatalog = catalog(parent.pool)
    assert.deepEqual(browser[base.key], base, base.key)
    assert.equal(registry.workbenchBases[base.key].baseItemId, base.id, base.key)
    assert.equal(newCatalog.base.id, base.id, base.key)
    assert.notEqual(newCatalog.metadata.snapshotId, parentCatalog.metadata.snapshotId, base.key)
    const implicit = changes.get(base.id)?.implicitDefinition
    if (implicit) {
      assert.equal(newCatalog.base.implicitModifierId, implicit.id, base.key)
      assert.deepEqual(newCatalog.modifiers.filter(mod => mod.layer !== 'IMPLICIT'),
        parentCatalog.modifiers.filter(mod => mod.layer !== 'IMPLICIT'), base.key)
    } else if (proof.withoutParentImplicit) {
      assert.equal(newCatalog.base.implicitModifierId, '', base.key)
      assert(sources.every(source => !source.fixedTraits?.length), base.key)
      assert.deepEqual(newCatalog.modifiers, parentCatalog.modifiers.filter(modifier => modifier.layer !== 'IMPLICIT'), base.key)
    } else {
      assert.equal(newCatalog.base.implicitModifierId, parentCatalog.base.implicitModifierId, base.key)
      assert.deepEqual(newCatalog.modifiers, parentCatalog.modifiers, base.key)
    }
    assert.equal(verification.byBase[base.key], verification.byBase[parent.key], base.key)
    assert.deepEqual(augments.pools[base.id], augments.pools[parent.id], base.key)
    assert.equal(proof.reviewedOrdinaryEvidenceSha256, sha256(proof.reviewedOrdinaryEvidence), base.key)
    assert.equal(image.sourceSha256, proof.localized.en.sha256, base.key)
    assert.equal(image.sha256, sha256(`frontend/src/features/crafting/base-picker/images/${image.file}`), base.key)
    assert.equal(sources.length, 8, base.key)
    for (const [locale, source] of Object.entries(proof.localized)) {
      assert.equal(source.fields.Type, base.id, `${base.key}/${locale}`)
      const adjusted = releaseBaseDisplay(
        { sourceProperties: { [locale]: source.properties } },
        changes.get(base.id),
        proof.localized.en.properties,
      )
      assert.deepEqual(base.sourceProperties[locale], adjusted.sourceProperties[locale], `${base.key}/${locale}`)
    }
    const differingTags = new Set(base.sourceTags).symmetricDifference(new Set(parent.sourceTags))
    assert.deepEqual([...differingTags].sort(), proof.livePool?.irrelevantBaseTags ?? [], base.key)
    if (proof.livePool) {
      assert.equal(proof.livePool.normalRows, proof.verifiedOrdinaryRows, base.key)
      assert(proof.livePool.allModifierRows >= proof.livePool.normalRows, base.key)
    }
    tested.push(base.key)
  }
  assert(tested.includes('strider-vest'))
  assert(tested.includes('rough-greaves'))
})

test('1.0 publishes matching availability, confirmed ranges and blocked Flux entries', () => {
  const load = file => JSON.parse(fs.readFileSync(path.join(repository, file), 'utf8'))
  const server = load('backend/src/main/resources/catalog/release-availability.json')
  const browser = load('frontend/src/features/crafting/releaseAvailability.json')
  assert.deepEqual(server, browser)
  assert.equal(server.dataVersion, '1.0')
  assert.equal(server.pendingBases.length, 65)
  assert(server.pendingBases.every(row => row.metadataId?.startsWith('Metadata/Items/')))
  const trarthan = server.pendingBases.find(row => row.name === 'Trarthan Cannon')
  assert.equal(trarthan.metadataId, 'Metadata/Items/Weapons/TwoHandWeapons/Crossbows/FourCrossbow14Endgame')
  assert.equal(trarthan.additionalImplicitText, '25-35% increased Cooldown Recovery Rate for Grenade Skills')
  assert.equal(trarthan.affectsExistingItems, false)
  const wand = load('backend/src/main/resources/catalog/attuned-wand/catalog.json')
  const spellLevels = wand.modifiers.filter(row => row.weight > 0 && row.stats[0]?.id === 'spell_skill_gem_level_+')
  assert(spellLevels.every(row => row.affixType === 'PREFIX'))
  assert.equal(Math.max(...spellLevels.map(row => row.stats[0].max)), 3)
  assert(!server.pendingPoolBaseIds.includes(wand.base.id))
  assert(wand.modifiers.some(row => row.stats[0]?.id === 'wand_mod_all_spell_damage_+%_final' && row.weight > 0))
  assert(!wand.modifiers.some(row => row.stats[0]?.id === 'spell_damage_+%' && row.weight > 0))
  const jewel = load('frontend/src/features/crafting/basicJewelDefinitions.json')
  const bolting = jewel['time-lost-diamond:prefix:bolting'].stats[0]
  assert.deepEqual([bolting.min, bolting.max], [1, 2])
  assert.equal(jewel['time-lost-diamond:prefix:bleeding'], undefined)
  const runes = load('frontend/src/features/crafting/augments.json')
  const rune = runes.find(row => row.id === 'Lesser_Desert_Rune')
  assert.equal(rune.effects.Wands.en, 'Gain 12% of Damage as Extra Fire Damage')
  assert(rune.selectionEnabled)
  const { entries } = load('backend/src/main/resources/crafting/registry-v2.json')
  assert.equal(server.fluxes.length, 4)
  for (const { id } of server.fluxes) {
    const entry = entries.find(row => row.id === id)
    assert.equal(entry.effectStatus, 'PENDING_RULE_VERIFICATION')
    assert.match(entry.reason, /outcome weights unconfirmed/)
  }
})

test('a reviewed base authored under 1.0 reaches the registry and both base pickers', t => {
  const { root, load, write, baseRoot } = fixture(t)
  const original = 'game-data/catalog/crossbows/bleak-crossbow'
  const base = load(`${baseRoot}/${original}/base.json`)
  const catalog = load(`${baseRoot}/${original}/catalog.json`)
  const previousId = base.id
  const id = 'Metadata/Items/Weapons/TwoHandWeapons/Crossbows/FixtureReviewedBase'
  const name = 'Fixture Reviewed Crossbow'
  base.id = id
  base.registration.key = 'fixture-reviewed-crossbow'
  base.registration.slug = 'Fixture_Reviewed_Crossbow'
  base.registration.order = 100000
  delete base.registration.catalogPool
  catalog.metadata.snapshotId += '-fixture'
  const target = versionRoot + '/game-data/catalog/crossbows/fixture-reviewed-crossbow'
  write(target + '/base.json', base)
  write(target + '/catalog.json', catalog)
  const names = load(`${baseRoot}/i18n/catalog/bases.json`)
  const targetNames = `${versionRoot}/i18n/catalog/bases.json`
  write(targetNames, { ...load(targetNames), [id]: { ...names[previousId], name } })

  const outputs = gameDataOutputs(path.join(root, versionRoot))
  const tops = outputs.get('backend/src/main/resources/catalog/top-bases.json').value
  const registry = outputs.get('backend/src/main/resources/crafting/registry-v2.json').value
  assert.equal(tops['fixture-reviewed-crossbow'].name, name)
  assert.equal(tops['fixture-reviewed-crossbow'].id, id)
  assert.equal(registry.workbenchBases['fixture-reviewed-crossbow'].baseItemId, id)
  assert.equal(outputs.get('backend/src/main/resources/catalog/fixture-reviewed-crossbow/catalog.json').value.base.id, id)
})

test('1.0 body armour has the confirmed life range and can draw from its verified pool', () => {
  const load = file => JSON.parse(fs.readFileSync(path.join(repository, file), 'utf8'))
  const armour = load('backend/src/main/resources/catalog/abyssal-cuirass/catalog.json')
  const availability = load('frontend/src/features/crafting/releaseAvailability.json')
  assert(!availability.pendingPoolBaseIds.includes(armour.base.id))
  const life = armour.modifiers.flatMap(modifier =>
    modifier.layer === 'EXPLICIT' && modifier.weight > 0
      ? modifier.stats.filter(stat => stat.id === 'base_maximum_life') : [],
  )
  assert(life.some(stat => stat.min === 225 && stat.max === 250))
  assert(!life.some(stat => stat.min === 200 && stat.max === 214))
})

test('bad 1.0 equipment family names fail generation before data is written', t => {
  const { root, load, write } = fixture(t)
  const source = `${versionRoot}/crafting-changes.json`
  const release = load(source)
  release.pendingOrdinaryPools.push('body-armour-typo')
  write(source, release)
  assert.throws(() => synchronize(root, true), /no registered bases: body-armour-typo/)
})

test('1.0 hammer carries the published implicit through server and browser projections', () => {
  const load = file => JSON.parse(fs.readFileSync(path.join(repository, file), 'utf8'))
  const hammer = load('backend/src/main/resources/catalog/fortified-hammer/catalog.json')
  const implicit = hammer.modifiers.find(m => m.id === hammer.base.implicitModifierId)
  const top = load('frontend/src/features/crafting/topBases.json')['fortified-hammer']
  const definition = load('frontend/src/shared/i18n/modifierTemplates.json').definitions[implicit.id]
  assert.equal(implicit.text, '25% chance for Slam Skills to create Jagged Ground')
  assert.equal(implicit.weight, 0)
  assert(!hammer.modifiers.some(m => m.id === 'fortified-hammer:implicit:base'))
  assert.equal(top.implicitModifierId, implicit.id)
  assert.deepEqual(top.implicitStats, implicit.stats)
  assert.deepEqual(definition.stats, implicit.stats)
  assert.equal(definition.englishText, implicit.text)
})

test('every linked 1.0 fixed modifier reaches the workbench and its localized picker', () => {
  const load = file => JSON.parse(fs.readFileSync(path.join(repository, file), 'utf8'))
  const release = load('backend/src/main/resources/catalog/release-availability.json')
  const bases = load('frontend/src/features/crafting/topBases.json')
  const i18n = load('frontend/src/shared/i18n/modifierTemplates.json')
  const byId = new Map(Object.values(bases).map(base => [base.id, base]))
  for (const change of release.baseChanges.filter(row => row.implicitText)) {
    const base = byId.get(change.metadataId)
    const legacyRawhide = change.metadataId === 'Metadata/Items/Belts/FourBelt1'
    assert(base || legacyRawhide, change.name)
    const catalog = load(`backend/src/main/resources/catalog/${base?.pool ?? 'rawhide-belt'}/catalog.json`)
    const implicits = catalog.modifiers.filter(mod => mod.layer === 'IMPLICIT')
    assert.deepEqual(implicits.map(mod => mod.id), [catalog.base.implicitModifierId])
    const [implicit] = implicits
    const [{ min, max }] = implicit.stats
    assert.equal(implicit.text, min === max
      ? change.implicitText
      : change.implicitText.replace(`${min}-${max}`, `(${min}—${max})`))
    const binding = i18n.definitions[implicit.id]
    assert.deepEqual(binding.stats, implicit.stats)
    if (base) {
      assert.equal(base.implicitModifierId, implicit.id)
      assert.deepEqual(base.implicitStats, implicit.stats)
    }
    for (const locale of Object.keys(i18n.templates))
      assert.ok(i18n.templates[locale][binding.template]?.template, `${change.name} ${locale}`)
  }
})

test('jewel parity rejects missing, extra and changed browser definitions', () => {
  const generated = gameDataOutputs(path.join(repository, versionRoot))
  const mirror = 'frontend/src/features/crafting/basicJewelDefinitions.json'
  const { value } = generated.get(mirror)
  validateJewelDefinitions(generated)
  const [id] = Object.keys(value)
  const changed = structuredClone(value)
  generated.set(mirror, { value: changed })

  delete changed[id]
  assert.throws(() => validateJewelDefinitions(generated), /Jewel definition differs/)
  changed[id] = { ...value[id], crafted: !value[id].crafted }
  assert.throws(() => validateJewelDefinitions(generated), /Jewel definition differs/)
  changed[id] = value[id]
  changed.unregistered = value[id]
  assert.throws(() => validateJewelDefinitions(generated), /absent from server catalogs/)
})

test('every new weapon binds its reviewed manual reveal list, without weighted rolls', () => {
  const load = name => JSON.parse(fs.readFileSync(path.join(repository, name)))
  const source = load('docs/v1.0/verified-reveal-pools.json')
  const release = load('backend/src/main/resources/catalog/release-availability.json')
  const reveal = load('backend/src/main/resources/catalog/manual-reveal.json')
  const ui = load('frontend/src/features/crafting/manualRevealDefinitions.json')
  const defs = new Map(reveal.definitions.map(row => [row.id, row]))
  const weapons = release.baseChanges.filter(row => row.modifierPool)
  assert.equal(weapons.length, 72)
  const used = new Set()
  for (const { metadataId, modifierPool } of weapons) {
    const ids = source.profiles[modifierPool].modifierRefs
    assert.equal(ids.length, modifierPool === 'Staves:64' ? 14 : 18)
    assert.deepEqual(reveal.bases[metadataId], ids)
    assert.deepEqual(ui.bases[metadataId], ids)
    for (const id of ids) {
      used.add(id)
      const row = defs.get(id)
      assert.equal(row.weight, 0)
      assert.ok(row.familyIds.length && row.tags.includes('reveal_only'))
      assert.deepEqual(row, source.definitions[id].definition)
      assert.deepEqual(ui.definitions[id].stats, row.stats)
    }
  }
  assert.equal(used.size, 68)
})

test('numeric goal units use the source scaling without authorizing new probability laws', () => {
  const rows = JSON.parse(fs.readFileSync(path.join(repository, 'backend/src/main/resources/crafting/goalfilter/definitions-v1.json'))).stats
  for (const [id, unit, raw, displayed] of [
    ['local_life_leech_from_physical_damage_permyriad', 'percent', 690, 6.9],
    ['local_mana_leech_from_physical_damage_permyriad', 'percent', 590, 5.9],
    ['generate_x_charges_for_any_flask_per_minute', 'flat', 21, 0.35],
    ['life_regeneration_rate_per_minute_%', 'percent', 90, 1.5],
    ['local_attribute_requirements_+%', 'percent', -15, 15],
    ['flask_charges_used_+%', 'percent', -10, 10],
    ['local_base_evasion_rating', 'flat', 8, 8],
  ]) {
    const stat = rows.find(row => row.sourceStatId === id)
    assert.equal(stat.evaluationOnly, true)
    assert.equal(stat.unit, unit)
    assert.equal(raw / (stat.sourceDivisor ?? 1), displayed)
  }
})

test('destruction uses verified per-base weights independently of eligibility flags', () => {
  const load = name => JSON.parse(fs.readFileSync(path.join(repository, name)))
  const server = load('backend/src/main/resources/catalog/augment-crafting.json')
  const client = load('frontend/src/features/crafting/augmentCrafting.json')
  assert.deepEqual(client.verifiedWeights, server.verifiedWeights)
  const rows = Object.entries(server.verifiedWeights)
  assert.equal(rows.length, 191)
  for (const [base, weights] of rows) {
    const ids = Object.keys(weights)
    assert.ok([8, 9].includes(ids.length), base)
    assert.deepEqual(client.pools[base].destruction, server.pools[base].destruction)
    assert.deepEqual(ids.sort(), Object.keys(server.pools[base].destruction).sort())
    for (const id of ids) {
      assert.equal(server.pools[base].destruction[id], 1)
      assert.equal(weights[id], id.endsWith('DestructionInfluenceElementalModifierEffect') ? 250 : 500)
    }
  }
})

test('release rejects dropped reveal pools, unknown outcomes and incomplete augment effects', () => {
  const read = file => JSON.parse(fs.readFileSync(path.join(repository, file)))
  const { reviewedEmpty } = read('docs/v1.0/verified-reveal-pools.json')
  const generated = new Map()
  const catalog = 'backend/src/main/resources/catalog/'
  const browser = 'frontend/src/features/crafting/'
  for (const file of [
    ...['top-bases', 'base-policies', 'manual-reveal', 'release-availability', 'augment-effect-templates', 'augments'].map(name => catalog + name + '.json'),
    browser + 'manualRevealDefinitions.json', browser + 'releaseAvailability.json',
  ]) generated.set(file, { value: read(file) })
  const validate = () => validateReleaseBindings(generated, reviewedEmpty)
  validate()
  const pools = generated.get(catalog + 'manual-reveal.json').value.bases
  assert.equal(Object.keys(pools).length, 805)
  assert.equal(Object.values(pools).filter(ids => !ids.length).length, 8)
  const key = Object.keys(pools).find(k => pools[k].length)
  const original = pools[key]
  pools[key] = []
  assert.throws(validate, /Unreviewed reveal coverage change/)
  pools[key] = ['missing']
  assert.throws(validate, /Missing reveal option/)
  pools[key] = original
  const templates = generated.get(catalog + 'augment-effect-templates.json').value
  assert.deepEqual(templates, read(browser + 'augmentEffectTemplates.json'))
  const rune = templates.Perfect_Iron_Rune.ordinary[0]
  const target = rune.classes.pop()
  assert.throws(validate, /Augment class mismatch/)
  rune.classes.push(target)
  delete rune.locales.th
  assert.throws(validate, /Incomplete augment locales/)
})

test('prior mappings cannot be lost or reassigned even after retirement', () => {
  const prior = { domain: 'bases', entries: [{ id: 'b0001', sourceKey: 'old' }] }
  validatePriorIds(prior, { entries: [{ ...prior.entries[0], retired: true }] })
  for (const entries of [[], [{ id: 'b0001', sourceKey: 'new' }]])
    assert.throws(() => validatePriorIds(prior, { entries }), /prior ID/)
})

test('manual alloy availability alone never verifies an automatic draw', () => {
  const manual = { a: ['alloy'], b: ['alloy'] }
  const targets = { a: { alloy: ['one'] }, b: { alloy: ['one', 'two'] } }
  const proof = { baseId: 'a', action: 'alloy', outcome: 'one',
    source: { url: 'https://example.org/rules', sha256: 'a'.repeat(64), rule: 'deterministic' } }
  assert.deepEqual(verifiedDraws(manual, targets, []), {})
  assert.deepEqual(verifiedDraws(manual, targets, [proof]), { a: ['alloy'] })
  assert.throws(() => verifiedDraws(manual, targets, [{ ...proof, source: null }]), /evidence/)
  assert.throws(() => verifiedDraws(manual, targets, [{ ...proof, baseId: 'b' }]), /mismatch/)
})

test('verified ordinary pools require both weight and class evidence', t => {
  const folder = fs.mkdtempSync(path.join(os.tmpdir(), 'ordinary-proof-'))
  t.after(() => fs.rmSync(folder, { recursive: true, force: true }))
  const file = 'verified-ordinary-pools.json'
  const data = JSON.parse(fs.readFileSync(path.join(repository, versionRoot, file)))
  const validate = () => {
    fs.writeFileSync(path.join(folder, file), JSON.stringify(data))
    verifiedOrdinaryPools(folder)
  }
  validate()
  const weights = data.weights
  delete data.weights
  assert.throws(validate, /weight evidence/)
  data.weights = weights
  delete Object.values(data.profiles)[0].source
  assert.throws(validate, /pool evidence/)
})

test('Legacy updates preserve earlier values and separate ordinary and bonded scaling', () => {
  const load = name => JSON.parse(fs.readFileSync(path.join(repository,
    'frontend/src/features/crafting', name + '.json')))
  const before = load('priorAugmentTemplates')
  const after = load('augmentEffectTemplates')
  const id = 'Legacy_of_The_Blood_Thorn'
  assert.deepEqual(before[id].ordinary[0].locales.en[0].values, ['4', '8'])
  assert.deepEqual(after[id].ordinary[0].locales.en[0].values, ['10', '17'])
  assert.deepEqual(after[id].bonded[0].locales.en[0].values, ['+5'])
  assert(!load('releaseAvailability').pendingRuneIds.includes(id))
})

test('special affix limits must agree with the implicit before leaving the goal audit', () => {
  const document = JSON.parse(fs.readFileSync(path.join(repository,
    'backend/src/main/resources/catalog/penumbra-ring/catalog.json')))
  const implicit = document.modifiers.find(m => m.id === document.base.implicitModifierId)
  for (const stat of implicit.stats) assert(projectedSlotStat(document, implicit, stat))
  document.base.rareSuffixes++
  assert.throws(() => implicit.stats.forEach(stat => projectedSlotStat(document, implicit, stat)),
    /Affix limit mismatch/)
})

test('Stone and Idol targets retain separate effects and localized values', () => {
  const load = name => JSON.parse(fs.readFileSync(path.join(repository,
    'backend/src/main/resources/catalog', name + '.json')))
  const templates = load('augment-effect-templates')
  const augments = load('augments')
  for (const [id, caster, armour] of [
    ['Lesser_Stone_Rune', '10', '+50'], ['Stone_Rune', '12', '+80'],
    ['Greater_Stone_Rune', '14', '+110'], ['Perfect_Stone_Rune', '16', '+140'],
  ]) {
    const stone = augments.find(row => row.id === id)
    assert(stone.selectionEnabled && !stone.selectionClasses)
    assert.equal(stone.effects.Wands.en, 'Add ' + caster + '% of maximum Energy Shield to your Stun Threshold')
    assert.equal(stone.effects.Helmets.en, armour + ' to Stun and Ailment Threshold')
    assert.deepEqual(templates[id].bonded.find(row => row.classes.includes('Gloves'))
      .locales.ko[0].values, ['+20', '+20'])
  }
  assert.deepEqual(templates.Idol_of_Thruldana.ordinary.find(row => row.classes.includes('Sceptres'))
    .locales.en[0].values, ['13', '27'])
  assert.equal(augments.find(row => row.id === 'Idol_of_Maxarius').effects.Sceptres.en,
    'Flasks gain 0.3 charges per Second')
})

test('published 1.0 IDs cannot be swapped even when both keys are new since 0.5.5', () => {
  const read = file => JSON.parse(fs.readFileSync(path.join(repository, versionRoot, file)))
  const lock = read('patch-evidence.json').publishedMappings.domains.bases
  const mapping = read('mappings/bases.json')
  const [a, b] = mapping.entries.filter(row => ['b014r', 'b014s'].includes(row.id))
  a.retired = true
  mapping.entries.push({ id: 'bzzzz', sourceKey: 'future' })
  validatePublishedIds(mapping, lock)
  const key = a.sourceKey
  a.sourceKey = b.sourceKey
  b.sourceKey = key
  assert.throws(() => validatePublishedIds(mapping, lock), /Changed published ID/)
})

test('changed augments require one status and verified Legacies require a binding and group', () => {
  const read = file => JSON.parse(fs.readFileSync(path.join(repository, versionRoot, file)))
  const release = read('crafting-changes.json')
  const ids = read('patch-evidence.json').changedAugmentIds
  const validate = () => validateAugmentReviews(release, ids)
  validate()
  const reviewed = release.socketReview.Rune_of_Acrobatics
  delete release.socketReview.Rune_of_Acrobatics
  assert.throws(validate, /Incomplete augment review/)
  release.pendingRuneIds.push('Rune_of_Acrobatics')
  validate()
  release.socketReview.Rune_of_Acrobatics = reviewed
  assert.throws(validate, /Conflicting augment status/)
  release.pendingRuneIds.pop()
  for (const [id, row] of Object.entries(release.socketReview)) {
    if (!id.startsWith('Legacy_of_') || !row.verified) continue
    delete row.socketBound
    assert.throws(validate, /Missing socket binding/)
    row.socketBound = true
    const group = row.limitGroup
    delete row.limitGroup
    assert.throws(validate, /Invalid Legacy group/)
    row.limitGroup = group
  }
})

test('saved 1.0 effects reconstruct the full published 98edb8c9 and 960ad67f template sets', () => {
  const read = file => JSON.parse(fs.readFileSync(path.join(repository, 'frontend/src/features/crafting', file)))
  const current = read('augmentEffectTemplates.json')
  const history = read('augmentHistory.json')
  for (const [identity, expected] of Object.entries({
    'reviewed-equipment-1.0-v3-95041964ecce6682582f735a4f6ae9d548d76e6c8d4ea4c508904a4659614cf5': '1364117d618b2aecac92465d925c71d4f63520dccfe90b788f29075588edf482',
    'reviewed-equipment-1.0-v3-f1d4dbc88e3a85bc84377ec0860512630a1d586c2c254a3033a0098b7cc0d318': 'dbe2ef3df279a73bf69803f7b5dc81b6c9742587f5c376d82feec8c6411ace5b',
    'reviewed-equipment-1.0-v3-c320c8dec03e61e3db02e525a6be3413ce6692fbc543b79fbb0580d8456a0e14': 'dbe2ef3df279a73bf69803f7b5dc81b6c9742587f5c376d82feec8c6411ace5b',
  })) {
    assert(Object.hasOwn(history, identity))
    const restored = { ...current, ...history[identity] }
    assert.equal(createHash('sha256').update(JSON.stringify(Object.entries(restored).sort())).digest('hex'), expected)
  }
})

test('reviewed equipment effects keep their units and evaluation-only scope', () => {
  const rows = JSON.parse(fs.readFileSync(path.join(repository, versionRoot, 'game-data/crafting/goalfilter/release-stat-units.json')))
  const reviewed = [
    "local_display_grants_spear_throw_skill",
    "local_weapon_implicit_hidden_added_maximum_lightning_damage",
    "local_weapon_implicit_hidden_added_minimum_lightning_damage",
    "local_item_benefit_socketable_as_if_helmet",
    "local_weapon_implicit_hidden_added_maximum_chaos_damage",
    "local_weapon_implicit_hidden_added_minimum_chaos_damage",
    "melee_splash",
    "local_socketed_items_effect_+%",
    "reduce_enemy_elemental_resistance_%",
    "attack_speed_+%_while_missing_ward",
    "local_ward_+%",
    "chance_to_intimidate_enemies_in_presence_on_killing_blow_%",
    "local_weapon_purifies_corpse_on_killing_blow_chance_%",
    "local_apply_snare_on_hit",
    "base_physical_damage_can_pin",
    "local_damage_lucky_with_ambushing_skills",
    "local_chance_to_inflict_bleeding_%_with_ambushing_skills",
    "local_item_benefit_socketable_as_if_boots",
    "local_item_benefit_socketable_as_if_gloves",
    "local_weapon_implicit_strikes_are_vampirically_boosted_once_every_x_ms",
    "buried_blade_is_ancestrally_boosted",
    "ambushing_strikes_are_lunaris_boosted",
    "local_culling_strike_vs_unique_enemy"
]
  for (const id of reviewed) {
    const found = rows.filter(row => row.sourceStatId === id)
    assert.equal(found.length, 1, id)
    assert.equal(found[0].unit, id.includes('%') ? 'percent' : 'flat', id)
    assert.equal(found[0].evaluationOnly, true, id)
    assert.ok(found[0].sourceModifierId, id)
    if (id.endsWith('_ms')) assert.match(found[0].label, /Seconds/)
  }
})
