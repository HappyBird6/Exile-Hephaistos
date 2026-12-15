import { idTransport } from './id-transport.mjs'
import assert from 'node:assert/strict'
import { dataFiles as files } from './catalog-data.mjs'
import { catalogRelease, catalogSourceDirectory } from './catalog-release.mjs'
import { gameDataOutputs } from './game-data-outputs.mjs'
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

import { activeCatalogVersion, versionRoot } from './catalog-version.mjs'

export { versionRoot }
export const domains = {
  bases: 'b', modifiers: 'm', stats: 's', materials: 'r', actions: 'c',
  omens: 'o', augments: 'a', tags: 't', families: 'f', pseudos: 'p',
  itemClasses: 'k', terms: 'n', templates: 'x', messages: 'u',
}
const digest = bytes => crypto.createHash('sha256').update(bytes).digest('hex')
const json = value => JSON.stringify(value, null, 2) + '\n'
const read = file => JSON.parse(fs.readFileSync(file, 'utf8'))
// Append-only allocation: removed keys keep their ID and become retired tombstones.
export function allocate(previous, keys, domain) {
  const prefix = domains[domain]
  assert(prefix, `Unknown domain: ${domain}`)
  const active = new Set(keys)
  const used = new Set(), identities = new Set()
  let next = 1
  const entries = (previous?.entries ?? []).map(entry => {
    assert.equal(typeof entry.sourceKey, 'string')
    assert(entry.sourceKey.length && !identities.has(entry.sourceKey), `Duplicate source key: ${entry.sourceKey}`)
    assert.equal(typeof entry.retired, 'boolean', `Missing retirement state: ${entry.id}`)
    assert(new RegExp(`^${prefix}[0-9a-z]{4,}$`).test(entry.id), `Invalid ID: ${entry.id}`)
    const ordinal = parseInt(entry.id.slice(1), 36)
    assert(Number.isSafeInteger(ordinal) && ordinal > 0 && ordinal < Number.MAX_SAFE_INTEGER)
    assert.equal(entry.id, prefix + ordinal.toString(36).padStart(4, '0'), `Noncanonical ID: ${entry.id}`)
    assert(!used.has(entry.id), `Duplicate ID: ${entry.id}`)
    identities.add(entry.sourceKey); used.add(entry.id)
    next = Math.max(next, ordinal + 1)
    return { id: entry.id, sourceKey: entry.sourceKey, retired: !active.has(entry.sourceKey) }
  })
  if (previous) {
    assert.equal(previous.schemaVersion, 1)
    assert.equal(previous.domain, domain)
    assert.equal(previous.prefix, prefix)
  }
  for (const key of [...active].sort()) {
    assert.equal(typeof key, 'string')
    assert(key.length)
    if (!identities.has(key)) {
      entries.push({ id: prefix + (next++).toString(36).padStart(4, '0'), sourceKey: key, retired: false })
    }
  }
  return { schemaVersion: 1, domain, prefix, entries }
}

export function collect(resources) {
  const keys = Object.fromEntries(Object.keys(domains).map(domain => [domain, new Set()]))
  const add = (domain, value) => { if (typeof value === 'string' && value) keys[domain].add(value) }
  const walk = value => {
    if (Array.isArray(value)) { value.forEach(walk); return }
    if (!value || typeof value !== 'object') return
    if (value.affixType && Array.isArray(value.stats)) add('modifiers', value.id)
    // API states use metadata identities, while base selectors use aliases. Allocate both without reusing IDs.
    if (Number.isInteger(value.rarePrefixes) && Number.isInteger(value.rareSuffixes)) add('bases', value.id)
    add('bases', value.baseItemId)
    for (const stat of value.stats ?? []) {
      if (stat && typeof stat === 'object') add('stats', stat.id ?? stat.sourceStatId)
    }
    add('stats', value.sourceStatId)
    add('stats', value.stat)
    for (const stat of value.sourceStatIds ?? []) add('stats', stat)
    for (const tag of value.tags ?? []) add('tags', tag)
    for (const family of value.familyIds ?? []) add('families', family)
    add('itemClasses', value.itemClass)
    Object.values(value).forEach(walk)
  }
  for (const [name, value] of resources) {
    // Raw snapshots are evidence, not an additional identity registry.
    if (!name.endsWith('.raw.json')) walk(value)
    if (name === 'game-data/catalog/top-bases.json') Object.keys(value).forEach(key => add('bases', key))
    if (name === 'game-data/catalog/base-policies.json') Object.keys(value.legacy).forEach(key => add('bases', key))
    if (name === 'game-data/catalog/augments.json') value.forEach(row => add('augments', row.id))
    if (name === 'game-data/crafting/registry-v2.json') value.entries.forEach(row => add('materials', row.id))
    if (name === 'game-data/crafting/workbench-definitions-v1.json') {
      value.currencies.forEach(row => add('actions', row.id))
      value.omens.forEach(row => add('omens', row.key))
    }
    if (name.startsWith('game-data/crafting/goalfilter/definitions-')) (value.pseudos ?? []).forEach(row => add('pseudos', row.id))
    if (name === 'i18n/itemClassNames.json') Object.keys(value).forEach(key => add('itemClasses', key))
    if (name === 'i18n/gameTerms.json' || name === 'i18n/messages.json') {
      const domain = name.endsWith('/messages.json') ? 'messages' : 'terms'
      Object.values(value).forEach(locale => Object.keys(locale).forEach(key => add(domain, key)))
    }
    if (name === 'i18n/modifierTemplates.json') {
      Object.keys(value.definitions).forEach(key => add('modifiers', key))
      Object.values(value.templates).forEach(locale => Object.keys(locale).forEach(key => add('templates', key)))
    }
  }
  return keys
}

// The start picker accepts the generated modifier ranges as-is. The goal evaluator
// requires an explicit unit mapping for shared stats, except modifier-specific goal rows.
// Slot changes are already projected into the base and consumed by ItemStateValidator.
// Counting them again as additive goal stats would double-apply the implicit.
export function projectedSlotStat(document, modifier, stat) {
  const side = stat.id === 'local_maximum_prefixes_allowed_+' ? 'Prefixes'
    : stat.id === 'local_maximum_suffixes_allowed_+' ? 'Suffixes' : null
  if (!side || document.base?.implicitModifierId !== modifier.id) return false
  assert.equal(stat.min, stat.max, 'Variable affix limit: ' + modifier.id)
  for (const [rarity, normal] of [['magic', 1], ['rare', 3]])
    assert.equal(document.base[rarity + side], Math.max(0, normal + stat.min),
      'Affix limit mismatch: ' + modifier.id + '/' + rarity + side)
  return true
}

function unreviewedGoalStats(resources) {
  const goal = resources.get('game-data/crafting/goalfilter/definitions-v1.json')
  if (!goal) return []
  const direct = new Set(goal.stats.map(stat => stat.sourceStatId))
  const missing = new Set()
  for (const [name, document] of resources) {
    if (!name.startsWith('game-data/catalog/')) continue
    for (const modifier of document.modifiers ?? []) {
      if (modifier.tags.includes('reveal_only') ||
        modifier.stats.some(stat => stat.id === 'display_source_value' || stat.id === 'display_condition_present')) continue
      for (const stat of modifier.stats)
        if (!projectedSlotStat(document, modifier, stat) && !direct.has(stat.id)) missing.add(stat.id)
    }
  }
  return [...missing].sort()
}

export function validateJewelDefinitions(generated) {
  const browser = generated.get('frontend/src/features/crafting/basicJewelDefinitions.json')?.value
  assert(browser, 'Missing browser jewel definitions')
  const bases = new Set()
  const ids = new Set()
  for (const [file, { value }] of generated) {
    if (!/^backend\/src\/main\/resources\/catalog\/[^/]+\/catalog\.json$/.test(file)) continue
    const baseItemId = value.base?.id
    if (!baseItemId?.startsWith('Metadata/Items/Jewels/')) continue
    assert(!bases.has(baseItemId), `Duplicate server jewel catalog: ${baseItemId}`)
    bases.add(baseItemId)
    const modifiers = value.modifiers.filter(modifier => modifier.layer === 'EXPLICIT')
    assert(modifiers.length, `No explicit jewel definitions for ${baseItemId}`)
    for (const { id, affixType, familyIds, stats, tags } of modifiers) {
      assert(!ids.has(id), `Duplicate server jewel modifier: ${id}`)
      ids.add(id)
      assert.deepEqual(browser[id], {
        baseItemId, affixType, familyIds, stats, crafted: tags.includes('crafted'),
      }, `Jewel definition differs from server catalog: ${id}`)
    }
  }
  assert.equal(bases.size, 8, 'Expected the four basic and four Time-Lost jewel catalogs')
  assert.deepEqual(new Set(Object.keys(browser)), ids, 'Browser has jewel definitions absent from server catalogs')
}

// A missing profile is different from a reviewed class with no published outcomes.
export function validateReleaseBindings(generated, emptyReviews) {
  const get = file => {
    const value = generated.get(file)?.value
    assert(value, 'Missing projection: ' + file)
    return value
  }
  const server = name => get('backend/src/main/resources/catalog/' + name + '.json')
  const ui = name => get('frontend/src/features/crafting/' + name + '.json')
  const tops = server('top-bases')
  const registered = [...Object.values(tops), ...Object.values(server('base-policies').legacy)]
  const ids = new Set(registered.map(row => row.id))
  assert.equal(ids.size, registered.length, 'Duplicate registered base ID')
  const reveal = server('manual-reveal')
  const expectedEmpty = new Set()
  for (const review of emptyReviews) {
    assert(review.poe2db.desecrated === 0 && review.craftOfExile.abyssModifiers === 0 &&
      /^[0-9a-f]{64}$/.test(review.poe2db.sha256), 'Missing empty reveal pool evidence')
    for (const id of review.baseIds) {
      assert(!expectedEmpty.has(id) && registered.some(row => row.id === id && row.family === review.family),
        'Invalid empty reveal exception: ' + id)
      expectedEmpty.add(id)
    }
  }
  const definitions = Object.fromEntries(reveal.definitions.map(row => [row.id, row]))
  assert.equal(Object.keys(definitions).length, reveal.definitions.length, 'Duplicate manual reveal definition')
  assert.deepEqual(new Set(Object.keys(reveal.bases)), ids, 'Reveal base registry mismatch')
  for (const [base, options] of Object.entries(reveal.bases)) {
    assert.equal(options.length === 0, expectedEmpty.has(base), 'Unreviewed reveal coverage change: ' + base)
    assert.equal(options.length, new Set(options).size, 'Duplicate reveal option: ' + base)
    for (const id of options) assert(Object.hasOwn(definitions, id), 'Missing reveal option: ' + id)
  }
  assert.deepEqual(ui('manualRevealDefinitions'), { definitions, bases: reveal.bases }, 'Reveal projection mismatch')
  const release = server('release-availability')
  assert.deepEqual(ui('releaseAvailability'), release, 'Availability projection mismatch')
  for (const { value } of generated.values()) {
    if (!value?.metadata?.weightPolicy || !Array.isArray(value.modifiers)) continue
    const id = value.base.id
    const pending = release.pendingPoolBaseIds.includes(id)
    assert.equal(pending, value.metadata.weightPolicy === 'PENDING_1_0_POOL',
      'Pool status mismatch: ' + id)
    if (!pending) assert(value.modifiers.some(modifier =>
      modifier.layer === 'EXPLICIT' && modifier.weight > 0 &&
      !modifier.tags.includes('retired_1_0')), 'Empty ordinary pool: ' + id)
  }
  const templates = server('augment-effect-templates')
  const augments = server('augments')
  assert.equal(Object.keys(templates).length, augments.length, 'Augment count mismatch')
  const locales = new Set(['en', 'ko', 'zh-CN', 'zh-TW', 'ja', 'es', 'ru', 'th'])
  for (const { id, effects } of augments) {
    const { ordinary, bonded } = templates[id]
    const classes = new Set(ordinary.flatMap(group => group.classes))
    assert.deepEqual(classes, new Set(Object.keys(effects)), 'Augment class mismatch: ' + id)
    for (const target of release.confirmedRuneClasses[id] ?? [])
      assert(classes.has(target), 'Unbound partial augment: ' + id)
    for (const group of [...ordinary, ...bonded]) {
      assert.deepEqual(new Set(Object.keys(group.locales)), locales, 'Incomplete augment locales: ' + id)
      for (const lines of Object.values(group.locales))
        assert(lines.length && lines.every(line => line.template.trim()), 'Empty augment translation: ' + id)
    }
  }
}

export function validatePriorIds(prior, current) {
  const keys = new Map(current.entries.map(({ id, sourceKey }) => [id, sourceKey]))
  for (const { id, sourceKey } of prior.entries)
    assert.equal(keys.get(id), sourceKey, 'Missing or reassigned prior ID: ' + prior.domain + '/' + id)
}

// Lock published pairs only. A key can retire and new IDs can still be appended.
export function validatePublishedIds(mapping, lock) {
  const pairs = mapping.entries.slice(0, lock.count).map(({ id, sourceKey }) => [id, sourceKey])
  assert.equal(digest(JSON.stringify(pairs)), lock.sha256, 'Changed published ID: ' + mapping.domain)
}

export function synchronize(root, write = false) {
  const directory = path.join(root, versionRoot)
  const target = path.join(directory, 'manifest.json')
  const manifest = read(target)
  assert([1, 2].includes(manifest.schemaVersion), 'Unknown source manifest version')
  assert.equal(manifest.dataVersion, activeCatalogVersion)
  const emit = (file, contents) => {
    const unchanged = fs.existsSync(file) && fs.readFileSync(file).equals(Buffer.from(contents))
    if (write) {
      if (!unchanged) { fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file, contents) }
    } else assert(unchanged, `Data drift: ${path.relative(root, file)}; review source and run node scripts/versioned-game-data.mjs --write`)
  }
  const generated = gameDataOutputs(directory)
  validateJewelDefinitions(generated)
  validateReleaseBindings(generated, read(path.join(directory, 'verified-reveal-pools.json')).reviewedEmpty)
  const template = generated.get('frontend/src/shared/i18n/modifierTemplates.json')
  assert(template, 'Missing generated modifier display templates')
  generated.set('backend/src/main/resources/chaosrepeat/modifierTemplates.sha256', {
    bytes: Buffer.from(digest(template.bytes) + '\n'), value: null,
  })
  const runtimePaths = new Set(generated.keys())
  const release = catalogRelease(directory)
  const source = catalogSourceDirectory(directory, release)
  const sourceFiles = ['game-data', 'i18n'].flatMap(folder => files(path.join(source, folder)))
  if (release) sourceFiles.push(
    ...['base-transitions.json', 'base-catalog.json', 'crafting-changes.json', 'external-roster.json', 'ordinary-pool-evidence.json', 'patch-evidence.json', 'ruleset-v1.json', 'verified-ordinary-pools.json', 'verified-reveal-pools.json']
      .map(file => path.join(directory, file)),
    ...['game-data', 'i18n'].flatMap(folder => files(path.join(directory, folder))),
  )
  const entries = sourceFiles.map(file => ({ path: path.relative(directory, file).replaceAll('\\', '/'), sha256: digest(fs.readFileSync(file)) })).sort((a, b) => a.path.localeCompare(b.path, 'en'))
  // Stable IDs are collected from the executable projections, independent of source layout.
  const resources = new Map([...generated].map(([file, { value }]) => [
    file.startsWith('backend/src/main/resources/') ? 'game-data/' + file.slice('backend/src/main/resources/'.length)
      : file.startsWith('frontend/src/shared/i18n/') ? 'i18n/' + file.slice('frontend/src/shared/i18n/'.length)
      : 'game-data/display/' + file.slice('frontend/src/features/crafting/'.length), value,
  ]))
  const runtimeGameFiles = ['catalog', 'crafting'].flatMap(folder => files(path.join(root, 'backend/src/main/resources', folder))).filter(file => file.endsWith('.json')).map(file => path.relative(root, file).replaceAll('\\', '/'))
  const previousMirrors = (manifest.generated ?? manifest.resources ?? []).map(entry => entry.runtimePath).filter(file => {
    if (file == null) return false
    assert(typeof file === 'string' && !file.includes('\\') && file.split('/').every(part => part && part !== '.' && part !== '..'), 'Invalid generated resource path')
    assert(file.startsWith('backend/src/main/resources/') || file.startsWith('frontend/src/'), 'Invalid generated resource directory')
    return fs.existsSync(path.join(root, file))
  })
  const orphaned = [...runtimeGameFiles, ...previousMirrors].filter(file => !runtimePaths.has(file))
  assert.deepEqual([...new Set(orphaned)], [], 'Source data was removed or a runtime file has no canonical source; review and archive it explicitly')
  const unreviewed = unreviewedGoalStats(resources)
  if (unreviewed.length) console.log(`Goal stats requiring a unit or evaluation rule (${unreviewed.length}): ${unreviewed.join(', ')}`)
  const published = release && read(path.join(directory, 'patch-evidence.json')).publishedMappings.domains
  const keys = collect(resources), mappings = []
  // Validate every mapping before writing any runtime mirrors.
  const outputs = []
  for (const domain of Object.keys(domains)) {
    const relative = `mappings/${domain}.json`, file = path.join(directory, relative)
    assert(fs.existsSync(file) || !manifest.mappings?.some(row => row.path === relative), `Published mapping is missing: ${relative}; restore it, never reassign IDs`)
    const previous = fs.existsSync(file) ? file : path.join(source, relative)
    const value = allocate(fs.existsSync(previous) ? read(previous) : null, keys[domain], domain)
    const baseline = path.join(root, 'docs/v0.5.5', relative)
    if (release) {
      assert(fs.existsSync(baseline), 'Missing historical mapping: ' + relative)
      validatePriorIds(read(baseline), value)
      validatePublishedIds(value, published[domain])
    }
    const contents = json(value)
    outputs.push([file, contents])
    mappings.push({ path: relative, domain, count: value.entries.length, sha256: digest(contents) })
  }
  assert.deepEqual(files(path.join(directory, 'mappings')).map(file => path.relative(directory, file).replaceAll('\\', '/')).sort(), mappings.filter(row => fs.existsSync(path.join(directory, row.path))).map(row => row.path).sort(), 'Unexpected mapping file')
  for (const [file, { bytes }] of generated) emit(path.join(root, file), bytes)
  for (const [file, contents] of outputs) emit(file, contents)
  const transport = json(idTransport(outputs.map(([, contents]) => JSON.parse(contents))))
  emit(path.join(root, 'backend/src/main/resources/contracts/game-ids-v1.json'), transport)
  emit(path.join(root, 'frontend/src/shared/contracts/gameIds.json'), transport)
  const { rules, resources: previousResources, generated: previousGenerated, ...metadata } = manifest
  emit(target, json({ ...metadata, schemaVersion: 2, resources: entries, generated: [...generated].map(([runtimePath, { bytes }]) => ({ runtimePath, sha256: digest(bytes) })).sort((a, b) => a.runtimePath.localeCompare(b.runtimePath, 'en')), mappings }))
  console.log(`Versioned data verified: ${entries.length} resources, ${mappings.reduce((n, row) => n + row.count, 0)} IDs`)
  return unreviewed
}

export function synchronizeAll(root, write = false) {
  const flag = write ? '--write' : '--check'
  const run = script => execFileSync(process.execPath, [path.join(root, 'scripts', script), flag], { cwd: root, stdio: 'inherit' })
  // Seal the generated runtime data, then write mirrors from the same canonical source.
  // --check never updates seals, mirrors or generated documentation.
  run('update-ruleset-manifest.mjs')
  synchronize(root, write)
  run('sync-workbench-data.mjs')
  run('sync-public-contracts.mjs')
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  assert(process.argv.length === 3 && ['--write', '--check'].includes(process.argv[2]), 'Use --check or --write')
  synchronizeAll(fileURLToPath(new URL('..', import.meta.url)), process.argv[2] === '--write')
}
