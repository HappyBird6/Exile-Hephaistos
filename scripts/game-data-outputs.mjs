import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { isDeepStrictEqual } from 'node:util'
import { catalogResolver, dataFiles, jsonBytes } from './catalog-data.mjs'
import { buildCandidate, applySocketReview, applyVerifiedOrdinaryPool, catalogRelease, catalogSourceDirectory, releaseAugmentText, releaseBaseDisplay, releaseImplicit, releaseModifiers, releasePoolMetadata, releaseReplacement, replaceRuneNumber, validateReleaseFamilies, verifiedOrdinaryPools } from './catalog-release.mjs'
import { expandModifierData } from './modifier-data.mjs'

const own = (value, key) => Object.hasOwn(value, key)
const ordered = (value, keys) =>
  Object.fromEntries(
    [...new Set([...keys, ...Object.keys(value)])]
      .filter((key) => own(value, key))
      .map((key) => [key, value[key]]),
  )
// Only a proven single outcome can use the existing deterministic alloy planner.
// Multi-outcome laws need their own weighted implementation.
export function verifiedDraws(manual, targets, proofs) {
  const draws = {}
  for (const { baseId, action, outcome, source } of proofs) {
    assert(manual?.[baseId]?.includes(action), 'Unbound manual action: ' + action)
    assert(typeof outcome === 'string' && outcome && source?.url?.startsWith('https://') &&
      /^[a-f0-9]{64}$/.test(source.sha256) && source.rule === 'deterministic',
    'Missing deterministic outcome evidence: ' + baseId)
    assert.deepEqual(targets[baseId]?.[action], [outcome], 'Outcome mismatch: ' + baseId)
    const actions = draws[baseId] ??= []
    assert(!actions.includes(action), 'Duplicate draw evidence: ' + baseId)
    actions.push(action)
  }
  return draws
}

const modifierFields = [
  'id',
  'name',
  'layer',
  'affixType',
  'familyIds',
  'requiredItemLevel',
  'weight',
  'tier',
  'text',
  'stats',
  'tags',
  'sourceUrl',
]
const baseFields = [
  'id',
  'name',
  'sourceUrl',
  'implicitModifierId',
  'magicPrefixes',
  'magicSuffixes',
  'rarePrefixes',
  'rareSuffixes',
]
const policyFields = [
  'itemClass',
  'ruleVersion',
  'ledgerVersion',
  'qualityLimit',
  'ordinaryCatalyst',
  'refinedCatalyst',
  'catalystQuality',
  'maximumQualityBreach',
  'initializeImplicit',
  'socketExecutionMaximum',
  'divine',
  'sourcePropertyUnscaled',
  'snapshotDate',
  'snapshotRetrievedAt',
]

// Concrete compatibility projections. Files under docs are the only editable source.
export function gameDataOutputs(versionDirectory) {
  const release = catalogRelease(versionDirectory)
  const ordinary = release ? verifiedOrdinaryPools(versionDirectory) : { byBase: new Map(), definitions: {} }
  const manual = release
    ? JSON.parse(fs.readFileSync(path.join(versionDirectory, 'verified-reveal-pools.json'), 'utf8'))
    : { profiles: {}, definitions: {} }
  const directory = catalogSourceDirectory(versionDirectory, release)
  const outputs = new Map()
  const consumed = new Set()
  // Keep logical paths stable so an override can replace an inherited source or add a new one.
  const override = (file) => path.join(versionDirectory, path.relative(directory, file))
  const sourceFile = (file) => release && fs.existsSync(override(file)) ? override(file) : file
  const allFiles = (folder) => [...new Set([
    ...dataFiles(folder),
    ...(release ? dataFiles(override(folder)).map(file =>
      path.join(directory, path.relative(versionDirectory, file))) : []),
  ])].sort()
  const document = (file) => {
    consumed.add(file)
    return JSON.parse(fs.readFileSync(sourceFile(file), 'utf8'))
  }
  const raw = (relative) => document(path.join(directory, relative))
  // These indexes accept release additions while retaining inherited entries.
  const extendedIndex = (relative) => {
    const file = path.join(directory, relative)
    const value = document(file)
    if (sourceFile(file) === file) return value
    const inherited = JSON.parse(fs.readFileSync(file, 'utf8'))
    for (const key of Object.keys(value))
      assert(!own(inherited, key), `Duplicate ${relative} entry: ${key}`)
    return { ...inherited, ...value }
  }
  const sources = extendedIndex('game-data/sources.json')
  const knownRoots = new Set([
    'catalog',
    'modifiers',
    'crafting',
    'assets',
    'sources.json',
  ])
  for (const file of allFiles(path.join(directory, 'game-data'))) {
    const entry = path.relative(path.join(directory, 'game-data'), file).split(path.sep)[0]
    assert(knownRoots.has(entry), `Unknown game-data directory: ${entry}`)
  }
  const hydrate = (value) => {
    if (Array.isArray(value)) return value.map(hydrate)
    if (!value || typeof value !== 'object') return value
    return Object.fromEntries(
      Object.entries(value).map(([key, child]) => {
        if (key !== 'sourceRef') return [key, hydrate(child)]
        assert(own(sources, child), `Unknown source reference: ${child}`)
        return ['sourceUrl', sources[child].url]
      }),
    )
  }
  const read = (relative) => hydrate(raw(relative))
  const emit = (file, value, bytes = jsonBytes(value)) => {
    assert(!outputs.has(file), `Duplicate generated resource: ${file}`)
    outputs.set(file, { value, bytes })
  }
  const backend = (file, value) =>
    emit('backend/src/main/resources/' + file, value)
  const browser = (file, value) =>
    emit('frontend/src/features/crafting/' + file, value)

  const text = raw('i18n/catalog/modifiers.en.json')
  const registry = { definitions: {}, variants: {} }
  for (const file of allFiles(path.join(directory, 'game-data/modifiers'))) {
    const data = hydrate(expandModifierData(document(file)))
    for (const [id, definition] of Object.entries(data.definitions)) {
      assert(
        !own(registry.definitions, id),
        `Duplicate modifier definition: ${id}`,
      )
      assert(
        own(text, id) &&
          typeof text[id].name === 'string' &&
          typeof text[id].text === 'string',
        `Missing modifier text: ${id}`,
      )
      registry.definitions[id] = ordered(
        { ...definition, ...text[id] },
        modifierFields,
      )
    }
    for (const [ref, variant] of Object.entries(data.variants)) {
      assert(!own(registry.variants, ref), `Duplicate modifier variant: ${ref}`)
      registry.variants[ref] = { ...variant, ...(text[ref] ?? {}) }
    }
  }
  const catalogRoot = path.join(directory, 'game-data/catalog')
  const catalogFamily = (file) => path.relative(catalogRoot, file).split(path.sep)[0]
  const expand = catalogResolver(catalogRoot, registry, (file) =>
    hydrate(document(file)),
  )
  const resolve = (ref) => {
    if (own(registry.definitions, ref)) return registry.definitions[ref]
    assert(own(registry.variants, ref), `Unknown modifier reference: ${ref}`)
    const { modifierId, ...changes } = registry.variants[ref]
    return { ...registry.definitions[modifierId], ...changes }
  }
  const refs = (ids) => {
    assert(Array.isArray(ids), 'Modifier reference list is required')
    const definitions = ids.map(resolve)
    assert.equal(
      new Set(definitions.map((d) => d.id)).size,
      definitions.length,
      'Duplicate modifier ID in projection',
    )
    return definitions
  }

  const names = extendedIndex('i18n/catalog/bases.json')
  const termAdditionsFile = path.join(directory, 'i18n/catalog/base-terms.json')
  const termAdditions = release && fs.existsSync(sourceFile(termAdditionsFile))
    ? document(termAdditionsFile) : {}
  const candidates = release && buildCandidate(
    JSON.parse(fs.readFileSync(path.join(directory, 'i18n/catalog/bases.json'), 'utf8')),
    JSON.parse(fs.readFileSync(path.join(versionDirectory, 'base-catalog.json'), 'utf8')),
  )
  const baseChanges = candidates?.bases.filter((row) => row.status !== 'baseline') ?? []
  const changeById = new Map(baseChanges.map((row) => [row.metadataId, row]))
  const baseDisplayChanges = new Map()
  const implicitChanges = new Map()
  const implicitTemplates = new Map()
  const replacementTemplates = new Map()
  const initials = raw('i18n/catalog/legacy-initial-text.json')
  const classes = hydrate(extendedIndex('game-data/catalog/classes.json'))
  const support = read('game-data/crafting/policies/base-support.json')
  const compatibility = read(
    'game-data/crafting/policies/catalog-compatibility.json',
  )
  const bases = new Map(),
    registrations = [],
    legacy = []
  for (const file of allFiles(catalogRoot).filter((file) =>
    file.endsWith('/base.json'),
  )) {
    const { registration, legacy: old, ...identity } = hydrate(document(file))
    assert(!bases.has(identity.id), `Duplicate base: ${identity.id}`)
    assert(own(names, identity.id), `Missing base text: ${identity.id}`)
    const original = names[identity.id]
    const change = changeById.get(identity.id)
    const display = releaseBaseDisplay(original, change, original.sourceProperties?.en)
    const base = ordered({ ...identity, name: display.name }, baseFields)
    const implicit = releaseImplicit(change, change?.implicitDefinition?.sourceUrl ?? release?.source)
    assert(!change?.implicitText || implicit, `Missing 1.0 implicit definition: ${identity.id}`)
    if (implicit) {
      const { definition } = implicit
      assert(!implicitTemplates.has(definition.id), definition.id)
      implicitChanges.set(identity.id, { ...implicit, previous: base.implicitModifierId })
      implicitTemplates.set(definition.id, implicit)
      base.implicitModifierId = definition.id
    }
    bases.set(identity.id, { file, base })
    if (registration) {
      if (change) baseDisplayChanges.set(registration.key, { change, source: original.sourceProperties?.en })
      const { order, catalogPool, ...entry } = registration
      assert(Number.isInteger(order), `Missing base order: ${identity.id}`)
      assert(own(classes, entry.family), `Unknown item class: ${entry.family}`)
      if (entry.implicitModifierId?.fromBase)
        entry.implicitModifierId = base.implicitModifierId
      if (entry.affixLimits?.fromBase)
        entry.affixLimits = Object.fromEntries(
          baseFields.slice(4).map((key) => [key, base[key]]),
        )
      if (implicit) {
        entry.implicitModifierId = base.implicitModifierId
        entry.implicitStats = implicit.definition.stats
        entry.implicitLocalities = []
        entry.implicitText = implicit.definition.text
      }
      const { name, ...localized } = display
      registrations.push({
        order,
        entry: ordered(
          {
            ...entry,
            pool: catalogPool ?? path.basename(path.dirname(file)),
            id: base.id,
            name,
            sourceUrl: entry.sourceUrl ?? base.sourceUrl,
            ...localized,
          },
          ['key', 'family', 'pool', 'slug', 'id', 'name', 'sourceUrl'],
        ),
      })
    }
    if (old) {
      assert(own(initials, old.key), `Missing legacy initial text: ${old.key}`)
      legacy.push({
        order: old.order,
        key: old.key,
        value: {
          id: base.id,
          slug: old.slug,
          initialText: initials[old.key],
          ...support.legacy[old.key],
          ...compatibility.legacy[old.key],
        },
      })
    }
  }
  const top = Object.fromEntries(
    registrations
      .sort((a, b) => a.order - b.order)
      .map(({ entry }) => [entry.key, entry]),
  )
  assert.equal(
    Object.keys(top).length,
    registrations.length,
    'Duplicate base registration key',
  )
  const oldBases = Object.fromEntries(
    legacy.sort((a, b) => a.order - b.order).map((row) => [row.key, row.value]),
  )
  const unavailableNewBases = new Set(Object.entries(top)
    .filter(([, base]) => changeById.get(base.id)?.acquisition === 'no-longer-obtainable')
    .map(([key]) => key))
  const baseKeys = Object.fromEntries(
    [...Object.entries(top), ...Object.entries(oldBases)].map(([key, base]) => [
      base.id,
      key,
    ]),
  )
  const policies = {
    schemaVersion: support.schemaVersion,
    families: Object.fromEntries(
      Object.entries(classes).map(([key, facts]) => [
        key,
        ordered(
          {
            ...facts,
            ...support.families[key],
            ...compatibility.families[key],
          },
          policyFields,
        ),
      ]),
    ),
    baseOverrides: Object.fromEntries(
      [
        ...new Set([
          ...Object.keys(support.baseOverrides),
          ...Object.keys(compatibility.baseOverrides),
          ...unavailableNewBases,
        ]),
      ].map((key) => [
        key,
        {
          ...support.baseOverrides[key],
          ...compatibility.baseOverrides[key],
          ...(unavailableNewBases.has(key) ? { newSelection: false } : {}),
        },
      ]),
    ),
    legacy: oldBases,
  }
  backend('catalog/top-bases.json', top)
  backend('catalog/base-policies.json', policies)

  const craftingRegistry = raw('game-data/crafting/registry-v2.json')
  const fallback = craftingRegistry.ordinaryWeightFallback
  const verifiedEssenceDescriptions = new Map(
    Object.entries(release?.verifiedEssenceSources ?? {}).map(([action, source]) => {
      const entry = craftingRegistry.entries.find(row => row.action === action)
      assert(entry && source.url.endsWith('/' + entry.id), `Essence description identity: ${action}`)
      return [entry.id, source.locales]
    }),
  )
  let availability
  if (release) {
    validateReleaseFamilies(release, [...bases.values()].map(({ file }) => catalogFamily(file)))
    for (const id of ordinary.byBase.keys()) {
      assert(bases.has(id) && release.pendingOrdinaryPools.includes(catalogFamily(bases.get(id).file)), id)
    }
    const { baseVersion, source, pendingRuneIds, pendingCurrencyIds, fluxes } = release
    availability = {
      dataVersion: path.basename(versionDirectory).slice(1),
      baseVersion, source, pendingRuneIds, pendingCurrencyIds, fluxes,
      confirmedRuneClasses: Object.fromEntries(Object.entries(release.runeNumbers)
        .filter(([id, change]) => pendingRuneIds.includes(id) && change.selectable)
        .map(([id, change]) => [id, change.classes])),
      pendingJewelModifiers: release.pendingJewelModifiers,
      pendingModifierTiers: { byBase: {}, rows: [] },
      pendingMaterials: release.pendingMaterials ?? [],
      baseChanges: baseChanges.filter((row) => own(baseKeys, row.metadataId)),
      pendingBases: [
        ...candidates.pending,
        ...baseChanges.filter((row) => !own(baseKeys, row.metadataId)),
      ],
      pendingMaterialByBase: {},
      pendingPoolBaseIds: [...bases].filter(([id, { file }]) =>
        release.pendingOrdinaryPools.includes(catalogFamily(file)) && !ordinary.byBase.has(id),
      ).map(([id]) => id),
    }
  }
  const rangeUpdates = new Map()
  const pendingTierRows = new Map()
  const removedByPool = new Map()
  const poolModifiers = new Map()
  const verifiedEssencesByBase = new Map()
  const jewelDefinitions = {}
  for (const file of allFiles(catalogRoot)) {
    const relative = path.relative(catalogRoot, file).replaceAll('\\', '/')
    if (
      relative === 'classes.json' ||
      file.endsWith('/base.json') ||
      file.endsWith('/modifier-pools.json')
    )
      continue
    assert(
      relative.split('/').length === 3 &&
        (path.basename(file) === 'catalog.json' ||
          file.endsWith('.catalog.json')),
      `Unexpected catalog source; archive evidence separately: ${relative}`,
    )
    let value = hydrate(document(file))
    if (path.basename(file) === 'catalog.json') {
      const identity = [...bases.values()].find(
        (row) => path.dirname(row.file) === path.dirname(file),
      )
      assert(identity, `Missing base identity: ${relative}`)
      value = {
        metadata: value.metadata,
        base: identity.base,
        ...Object.fromEntries(
          Object.entries(value).filter(([key]) => key !== 'metadata'),
        ),
      }
    }
    value = expand(relative, value)
    if (release && value.base) {
      const original = value.modifiers
      const reviewedPool = ordinary.byBase.get(value.base.id)
      value.modifiers = releaseModifiers(release, catalogFamily(file), original)
      if (reviewedPool) {
        // Older definitions still identify real saved rolls, including the previous critical tiers.
        const remainingIds = new Set(value.modifiers.map(({ id }) => id))
        value.modifiers.push(...original.filter(({ id, weight }) => weight > 0 && !remainingIds.has(id)))
        applyVerifiedOrdinaryPool(value, reviewedPool, ordinary.definitions)
      }
      const reviewedEssences = release.verifiedEssenceTargets?.[catalogFamily(file)]
      if (reviewedEssences) {
        const targets = {}
        for (const [kind, actions] of Object.entries(reviewedEssences)) {
          assert(kind === 'fixed' || kind === 'replacements', kind)
          targets[kind] = {}
          for (const [action, { modifierId, stats, materialOnly }] of Object.entries(actions)) {
            const evidence = release.verifiedEssenceSources?.[action]
            assert(evidence?.observed.length && evidence?.sha256, `Missing reviewed material evidence: ${action}`)
            const result = value.modifiers.find(({ id }) => id === modifierId)
            assert(result?.layer === 'EXPLICIT', `${value.base.id}:${action}:${modifierId}`)
            assert.deepEqual(result.stats, stats, `${value.base.id}:${action}`)
            if (materialOnly) {
              assert.equal(result.weight, 0, modifierId)
              // This roll remains possible through its verified essence alone.
              result.tags = result.tags.filter(tag => tag !== 'retired_1_0')
            } else {
              assert(result.weight > 0, `Expected an active ordinary result: ${modifierId}`)
            }
            targets[kind][action] = [modifierId]
          }
        }
        verifiedEssencesByBase.set(value.base.id, targets)
      }
      const previous = new Map(original.map((modifier) => [modifier.id, modifier]))
      for (const modifier of value.modifiers) {
        const before = previous.get(modifier.id)
        if (!before || modifier.text === before.text) continue
        if (rangeUpdates.has(modifier.id))
          assert.deepEqual(rangeUpdates.get(modifier.id).stats, modifier.stats, modifier.id)
        rangeUpdates.set(modifier.id, modifier)
      }
      const remaining = new Set(value.modifiers.filter(d => !d.tags.includes('retired_1_0')).map(d => d.id))
      const namedStats = reviewedPool ? [] : release.pendingNamedStats?.[catalogFamily(file)] ?? []
      const pending = original.filter(d => !remaining.has(d.id) && d.weight > 0
        && d.stats.length === 1 && namedStats.includes(d.stats[0].id))
      if (pending.length) {
        const rows = pending.map(({ id, name, affixType, tier, stats }) =>
          ({ id, name, affixType, tier, stat: stats[0].id, min: null, max: null, weight: null }))
        const key = JSON.stringify(rows)
        const index = pendingTierRows.get(key) ?? availability.pendingModifierTiers.rows.length
        if (!pendingTierRows.has(key)) {
          pendingTierRows.set(key, index)
          availability.pendingModifierTiers.rows.push(rows)
        }
        availability.pendingModifierTiers.byBase[value.base.id] = index
      }
      removedByPool.set(path.basename(path.dirname(file)), new Set(original.filter(modifier => !remaining.has(modifier.id)).map(modifier => modifier.id)))
      releasePoolMetadata(value)
      if (!reviewedPool && relative.startsWith('jewels/') &&
          release.pendingOrdinaryPools.includes('jewels'))
        value.metadata.weightPolicy = 'PENDING_1_0_POOL'
    }
    const implicit = implicitChanges.get(value.base?.id)
    if (implicit) {
      if (implicit.previous) {
        assert.equal(value.modifiers.filter((m) => m.id === implicit.previous && m.layer === 'IMPLICIT').length, 1)
        value.modifiers = value.modifiers.map((m) => m.id !== implicit.previous ? m
          : m.id === implicit.definition.id
            ? { ...m, text: implicit.definition.text, stats: implicit.definition.stats, sourceUrl: implicit.definition.sourceUrl }
            : implicit.definition)
      } else {
        value.modifiers.unshift(implicit.definition)
      }
      value.metadata.snapshotId += '-1.0-implicit'
    }
    // Estimate only natural roll weights in the published pool. Leave source modifiers,
    // uniform jewel pools and separately projected special results intact.
    if (value.base && value.metadata.weightPolicy === fallback.sourcePolicy) {
      const missing = value.modifiers.filter(d => d.layer === 'EXPLICIT' && d.weight === fallback.placeholder)
      if (missing.length) {
        const affected = new Set(missing)
        value.modifiers = value.modifiers.map(d => affected.has(d) ? { ...d, weight: fallback.effectiveWeight } : d)
        const delta = fallback.effectiveWeight - fallback.placeholder
        value.metadata.weightPolicy = craftingRegistry.modifierWeightPolicy
        value.metadata.prefixWeight += delta * missing.filter(d => d.affixType === 'PREFIX').length
        value.metadata.suffixWeight += delta * missing.filter(d => d.affixType === 'SUFFIX').length
      }
    }
    const pool = path.basename(path.dirname(file))
    if (!poolModifiers.has(pool)) poolModifiers.set(pool, new Map())
    for (const definition of value.modifiers)
      poolModifiers.get(pool).set(definition.id, definition)
    backend('catalog/' + relative.split('/').slice(1).join('/'), value)
    if (value.base?.id?.includes('/Jewels/')) {
      for (const modifier of value.modifiers.filter(
        (d) => d.layer === 'EXPLICIT',
      ))
        jewelDefinitions[modifier.id] = {
          baseItemId: value.base.id,
          affixType: modifier.affixType,
          familyIds: modifier.familyIds,
          stats: modifier.stats,
          crafted: modifier.tags.includes('crafted'),
        }
    }
  }
  for (const base of Object.values(top))
    assert(
      outputs.has(
        `backend/src/main/resources/catalog/${base.pool}/catalog.json`,
      ),
      `Unknown base catalog: ${base.pool}`,
    )

  // The same groups/bases representation serves essences, alloys, liquids and manual reveal.
  const bindings = (file) => {
    const { groups, bases: membership } = read(file)
    for (const [group, actions] of Object.entries(groups)) {
      for (const table of Object.values(actions))
        for (const ids of Object.values(table)) refs(ids)
      assert(
        Object.values(membership).includes(group),
        `Unused material binding group: ${group}`,
      )
    }
    return Object.fromEntries(
      Object.entries(membership).map(([base, group]) => {
        assert(bases.has(base), `Unknown binding base: ${base}`)
        assert(own(groups, group), `Unknown binding group: ${group}`)
        return [base, groups[group]]
      }),
    )
  }
  const essenceBindings = bindings('game-data/crafting/essences/targets.json')
  for (const [base, targets] of verifiedEssencesByBase) {
    const previous = essenceBindings[base] ?? {}
    essenceBindings[base] = { ...previous }
    for (const [kind, actions] of Object.entries(targets))
      essenceBindings[base][kind] = { ...previous[kind], ...actions }
  }
  const alloyBindings = bindings('game-data/crafting/alloys/targets.json')
  const alloyReplacements = new Map()
  const retainedAlloyDefinitions = []
  const replacedEquipmentIds = {}
  for (const [previous, change] of Object.entries(release?.replacedAlloyModifiers ?? {})) {
    const replacement = releaseReplacement(resolve(previous), change, release.source)
    alloyReplacements.set(previous, { action: change.action, ...replacement })
    let predecessor = previous
    for (const retained of change.retained ?? []) {
      const archived = releaseReplacement(resolve(previous), retained, release.source)
      archived.definition.tags = [...archived.definition.tags, 'retired_1_0']
      retainedAlloyDefinitions.push(archived.definition)
      replacementTemplates.set(archived.definition.id, archived)
      replacedEquipmentIds[archived.definition.id] = predecessor
      predecessor = archived.definition.id
    }
    replacedEquipmentIds[replacement.definition.id] = predecessor
    replacementTemplates.set(replacement.definition.id, replacement)
  }
  const confirmedAlloys = new Map()
  for (const { action, outcomes } of release?.verifiedAlloyTargets ?? []) {
    for (const { binding, baseIds } of outcomes) {
      resolve(binding)
      for (const base of baseIds) {
        assert(bases.has(base), `Unknown verified alloy base: ${base}`)
        const bindings = alloyBindings[base] ??= {}
        const actions = bindings.additional ??= {}
        if (own(actions, action)) assert.deepEqual(actions[action], [binding], `${base}:${action}`)
        actions[action] = [binding]
        const confirmed = confirmedAlloys.get(base) ?? new Set()
        assert(!confirmed.has(action), `Duplicate verified alloy: ${base}:${action}`)
        confirmed.add(action)
        confirmedAlloys.set(base, confirmed)
      }
    }
  }
  if (availability) {
    const defaultFixed = read('game-data/crafting/workbench-definitions-v1.json').currencies
      .filter(({ essenceModifierIds }) => essenceModifierIds.length)
    for (const [base, key] of Object.entries(baseKeys)) {
      const pool = top[key]?.pool ?? path.basename(path.dirname(bases.get(base).file))
      const removed = removedByPool.get(pool)
      if (!removed?.size) continue
      const verified = ordinary.byBase.get(base)
      if (verified) {
        const replacements = new Map()
        for (const id of verified.weights.keys()) {
          const previous = ordinary.definitions[id]?.previousId
          if (!previous || !removed.has(previous)) continue
          assert(!replacements.has(previous), `${base}:${previous}: ambiguous ordinary replacement`)
          replacements.set(previous, id)
        }
        if (replacements.size) {
          const fixed = { ...essenceBindings[base]?.fixed }
          for (const { id, essenceModifierIds } of defaultFixed) {
            if (!own(fixed, id) && essenceModifierIds.some(target => replacements.has(target)) &&
                essenceModifierIds.every(target => verified.weights.has(replacements.get(target) ?? target)))
              fixed[id] = essenceModifierIds
          }
          essenceBindings[base] = {
            ...essenceBindings[base],
            fixed: Object.fromEntries(Object.entries(fixed).map(
              ([action, ids]) => [action, ids.map(id => replacements.get(id) ?? id)],
            )),
          }
        }
      }
      const materials = [essenceBindings[base], alloyBindings[base]].flatMap(
        row => Object.values(row ?? {}).flatMap(table => Object.entries(table)),
      )
      const unavailable = materials.filter(([, ids]) => ids.some(id => removed.has(id))).map(([action]) => action)
      if (!unavailable.length) continue
      availability.pendingMaterialByBase[base] = [...new Set(unavailable)]
      for (const bindings of [essenceBindings, alloyBindings]) {
        if (!bindings[base]) continue
        bindings[base] = Object.fromEntries(Object.entries(bindings[base]).map(([kind, table]) => [
          kind, Object.fromEntries(Object.entries(table).filter(([action]) => !unavailable.includes(action))),
        ]))
      }
    }
  }
  const essences = Object.fromEntries(
    Object.entries(essenceBindings)
      .filter(
        ([id, row]) =>
          row.fixed &&
          Object.values(top).some(
            (base) =>
              base.id === id &&
              !(
                compatibility.baseOverrides[base.key]?.legacyCatalog ??
                compatibility.families[base.family]?.legacyCatalog
              ),
          ),
      )
      .map(([id, row]) => [
        baseKeys[id],
        { fixed: row.fixed, replacements: row.replacements ?? {} },
      ]),
  )
  for (const base of Object.values(top)) {
    const legacyCatalog =
      compatibility.baseOverrides[base.key]?.legacyCatalog ??
      compatibility.families[base.family]?.legacyCatalog
    if (!legacyCatalog && !own(essences, base.key))
      essences[base.key] = {
        fixed: {},
        replacements: essenceBindings[base.id]?.replacements ?? {},
      }
  }
  backend('catalog/top-base-essences.json', essences)
  const equipmentTargets = {}
  const equipmentDefinitions = new Map()
  // Essence entries precede alloys: the legacy loader hashes their insertion order.
  for (const data of [essenceBindings, alloyBindings])
    for (const [id, row] of Object.entries(data))
      for (const [action, options] of Object.entries(row.additional ?? {})) {
        const outcomes = refs(options).map((definition) => {
          const replacement = alloyReplacements.get(definition.id)
          if (data !== alloyBindings || replacement?.action !== action) return definition
          return replacement.definition
        })
        equipmentTargets[id] ??= {}
        equipmentTargets[id][action] = outcomes.map((d) => d.id)
        for (const d of outcomes) {
          if (equipmentDefinitions.has(d.id))
            assert.deepEqual(equipmentDefinitions.get(d.id), d)
          equipmentDefinitions.set(d.id, d)
        }
      }
  if (availability)
    for (const [base, actions] of Object.entries(equipmentTargets))
      for (const [action, ids] of Object.entries(actions))
        if (availability.pendingCurrencyIds.includes(action) &&
            (confirmedAlloys.get(base)?.has(action) || ids.every(id => own(replacedEquipmentIds, id)))) {
          const confirmed = (availability.confirmedMaterialByBase ??= {})[base] ??= []
          confirmed.push(action)
        }
  if (release) {
    const audit = JSON.parse(fs.readFileSync(path.join(versionDirectory, 'patch-evidence.json'))).releaseAudit
    const proof = audit.celestialAlloy
    const source = audit.sources[proof.source]
    const alloy = release.verifiedAlloyTargets.find(row => row.action === 'CELESTIAL_ALLOY')
    assert.equal(source.url, alloy.source.url)
    assert(proof.text.includes('new guaranteed modifier') && proof.rule === 'deterministic')
    assert.deepEqual(alloy.outcomes.map(row => row.sourceModifierId).sort(), Object.keys(proof.bases).sort())
    const draws = alloy.outcomes.flatMap(({ sourceModifierId, binding, baseIds }) => {
      assert.equal(proof.outcomes[sourceModifierId], binding)
      assert.deepEqual([...baseIds].sort(), proof.bases[sourceModifierId], 'Incomplete guaranteed alloy outcomes')
      const outcome = alloyReplacements.get(binding)?.definition.id ?? binding
      return baseIds.map(baseId => ({ baseId, action: alloy.action, outcome, source: { ...source, rule: proof.rule } }))
    })
    availability.verifiedDrawsByBase = verifiedDraws(
      availability.confirmedMaterialByBase, equipmentTargets, draws)
  }
  backend('catalog/equipment-currencies.json', {
    definitions: [...refs([
      ...new Set([
        ...read('game-data/crafting/alloys/modifier-refs.json'),
        ...Object.values(essenceBindings).flatMap((row) =>
          Object.values(row.additional ?? {}).flat(),
        ),
      ]),
    ]).map(d => alloyReplacements.has(d.id) ? { ...d, tags: [...d.tags, 'retired_1_0'] } : d),
    ...retainedAlloyDefinitions,
    ...[...alloyReplacements.values()].map(({ definition }) => definition)],
    targets: equipmentTargets,
    previousSnapshots: compatibility.previousEquipmentSnapshots,
    ...(alloyReplacements.size ? { replacedEquipmentIds } : {}),
  })
  browser(
    'basicJewelLiquidTargets.json',
    Object.fromEntries(
      Object.entries(bindings('game-data/crafting/liquids/targets.json')).map(
        ([id, row]) => [baseKeys[id], row.fixed],
      ),
    ),
  )

  const augmentText = raw('i18n/augments/items.json')
  const augments = read('game-data/crafting/augments/items.json').map(
    (item) => {
      assert(own(augmentText, item.id), `Missing augment text: ${item.id}`)
      return ordered({ ...item, ...augmentText[item.id] }, [
        'id',
        'names',
        'effects',
        'sources',
        'image',
        'selectionEnabled',
        'kind',
        'properties',
        'sourceUrl',
        'limit',
        'legacyLimitExempt',
      ])
    },
  )
  const augmentTemplates = raw('i18n/augments/effect-templates.json')
  const priorRunes = release ? Object.fromEntries(
    [...new Set([...Object.keys(release.runeNumbers), ...Object.keys(release.runeEffectText)])]
      .map(id => [id, structuredClone(augmentTemplates[id])])) : {}
  const augmentEffectReplacements = release
    ? releaseAugmentText(release, augments, augmentTemplates)
    : new Map()
  const socketTerms = new Map()
  if (release) {
    browser('priorAugmentNames.json', Object.fromEntries(augments
      .filter(item => release.socketReview[item.id]?.names)
      .map(item => [item.id, item.names])))
    const previous = applySocketReview(release, augments, augmentTemplates)
    browser('augmentHistory.json', raw('i18n/augments/history.json'))
    browser('priorAugmentTemplates.json', { ...previous, ...priorRunes })
    for (const item of augments) {
      const review = release.socketReview[item.id]
      if (!review?.verified) continue
      if (item.selectionClasses) availability.confirmedRuneClasses[item.id] = item.selectionClasses
      const texts = {}
      for (const row of augmentTemplates[item.id].ordinary) {
        for (const [locale, effects] of Object.entries(row.locales)) {
          const text = effects.map(({ template, values }) =>
            template.replace(/\{v(\d+)\}/g, (_, i) => values[i])).join('\n')
          for (const target of row.classes) (texts[locale] ??= {})[target] = text
        }
      }
      socketTerms.set(item.id, texts)
    }
  }
  const updateSocketLines = (id, term, locale) => {
    const texts = socketTerms.get(id)[locale]
    const review = release.socketReview[id]
    if (review.names) {
      term.name = review.names[locale]
      term.sourceUrl = review.url
    }
    // The two reviewed entries retain the same target order in every locale.
    if (id === 'Fox_Idol' || id === 'Rune_of_Acrobatics') {
      const targets = id === 'Fox_Idol' ? ['Body Armours', 'Sceptres'] : ['Bows', 'Boots']
      term.lines = targets.map((target, index) => {
        // Translation overrides may replace every description with a single line.
        const label = term.lines[index]?.match(/^([^:]+): /)?.[1] ??
          (target === 'Bows' ? 'Weapon' : target)
        assert(texts[target], id)
        return label + ': ' + texts[target]
      })
      return
    }
    const lines = term.lines
    for (const [target, text] of Object.entries(texts)) {
      const index = lines.findIndex(line => line.startsWith(target + ': '))
      lines[index < 0 ? lines.length : index] = target + ': ' + text
    }
  }
  const replaceAugmentDescription = (description, { previous, current }) => {
    const index = description.lines.findIndex(line => line.endsWith(`: ${previous}`))
    assert(index >= 0, `Missing augment description: ${description.name}`)
    const line = description.lines[index]
    description.lines[index] = line.slice(0, -previous.length) + current
    description.sourceUrl = release.source
    return [line, description.lines[index]]
  }
  backend('catalog/augments.json', augments)
  backend('catalog/augment-effect-templates.json', augmentTemplates)
  const { modifierRefs, ...augmentRules } = read(
    'game-data/crafting/augments/rules.json',
  )
  const ruleText = raw('i18n/augments/rule-descriptions.en.json')
  augmentRules.modifiers = refs(modifierRefs)
  if (release) {
    for (const [id, evidence] of Object.entries(release.socketReview)) {
      if (!evidence.verified || !evidence.socketBound) continue
      const item = augments.find(row => row.id === id)
      assert.deepEqual(item.limit, { count: 1, group: evidence.limitGroup }, id)
      assert(!augmentRules.socketBound.includes(id), id)
      augmentRules.socketBound.push(id)
      if (evidence.runeEffectPercent !== undefined) {
        const effect = augmentRules.effects[id]
        assert.deepEqual(evidence.changes.Wands, [effect.runeEffectPercent, evidence.runeEffectPercent])
        effect.runeEffectPercent = evidence.runeEffectPercent
      }
    }
    // The inherited pool values are eligibility markers. Store published weights
    // separately so that a marker can never enter a sampling denominator.
    const verified = {}
    const known = new Set(augmentRules.modifiers.map(row => row.id))
    for (const { baseIds, weights } of Object.values(release.socketReview.Thruds_Might.profiles)) {
      const eligibility = {}
      for (const [id, weight] of Object.entries(weights)) {
        assert(known.has(id) && id.startsWith('augment:destruction:') && Number.isSafeInteger(weight) && weight > 1, id)
        eligibility[id] = 1
      }
      for (const base of baseIds) {
        assert(bases.has(base) && !verified[base], base)
        verified[base] = weights
        ;(augmentRules.pools[base] ??= {}).destruction = eligibility
      }
    }
    assert.equal(Object.keys(verified).length, 191)
    augmentRules.verifiedWeights = verified
  }
  augmentRules.magnitudeRules = augmentRules.magnitudeRules.map((rule) => {
    assert(
      own(ruleText, rule.stat),
      `Missing magnitude description: ${rule.stat}`,
    )
    return ordered({ ...rule, description: ruleText[rule.stat] }, [
      'stat',
      'tags',
      'description',
      'consumers',
    ])
  })
  backend(
    'catalog/augment-crafting.json',
    ordered(augmentRules, [
      'schemaVersion',
      'socketBound',
      'craftedModifierIds',
      'modifiers',
      'pools',
      'verifiedWeights',
      'effects',
      'magnitudeRules',
      'poolWeightPolicy',
    ]),
  )

  const {
    modifierRefs: revealRefs,
    selectionPolicy,
    groups,
    bases: membership,
    ...revealSource
  } = read('game-data/crafting/reveal/options.json')
  assert.equal(selectionPolicy.mode, 'manual-only')
  assert.equal(
    selectionPolicy.probability,
    null,
    'Manual reveal has no reviewed probability distribution',
  )
  const reveal = {
    ...revealSource,
    selectionPolicy: selectionPolicy.eligibilityNote,
    definitions: refs(revealRefs),
    bases: Object.fromEntries(
      Object.entries(bindings('game-data/crafting/reveal/options.json')).map(
        ([id, row]) => [id, row.reveal.modifierRefs],
      ),
    ),
  }
  // Ordinary pool verification does not establish eligibility for manual reveal.
  for (const base of bases.keys()) reveal.bases[base] ??= []
  if (release) {
    const replacements = release.replacedRevealModifiers ?? {}
    const retired = new Set([...Object.keys(replacements), ...(release.removedRevealModifierIds ?? [])])
    const definitions = reveal.definitions.filter(({ id }) => retired.has(id))
    assert.equal(definitions.length, retired.size, 'Retired reveal IDs must match the source')
    const bases = {}
    for (const [base, ids] of Object.entries(reveal.bases)) {
      const old = ids.filter(id => retired.has(id))
      if (old.length) bases[base] = old
      reveal.bases[base] = ids.flatMap(id => own(replacements, id)
        ? [replacements[id].id]
        : retired.has(id) ? [] : [id])
    }
    reveal.definitions = reveal.definitions.flatMap((definition) => {
      const change = replacements[definition.id]
      if (!change) return retired.has(definition.id) ? [] : [definition]
      const replacement = releaseReplacement(definition, change, release.source)
      replacementTemplates.set(change.id, replacement)
      return [replacement.definition]
    })
    reveal.retired = {
      definitions: definitions.map(d => ({ ...d, tags: [...d.tags, 'retired_1_0'] })),
      bases,
    }
  }
  // Match the separately reviewed desecrated classes only. Published eligibility
  // flags are not weights and must never be included in the ordinary distribution.
  const used = new Set()
  const existing = new Set(reveal.definitions.map(({ id }) => id))
  for (const [key, profile] of Object.entries(manual.profiles)) {
    const ids = profile.modifierRefs
    assert(ids.length && ids.length === new Set(ids).size, `Missing or duplicate reveal rows: ${key}`)
    for (const id of ids) {
      assert(own(manual.definitions, id) && !existing.has(id) &&
        !own(ordinary.definitions, id), `Invalid release reveal: ${id}`)
      used.add(id)
    }
    const targets = baseChanges.filter(row => row.modifierPool === key)
    assert(targets.length, `Missing reveal target: ${key}`)
    for (const { metadataId } of targets) {
      assert(bases.has(metadataId) && reveal.bases[metadataId].length === 0,
        `Invalid or overlapping reveal binding: ${metadataId}`)
      reveal.bases[metadataId] = ids
    }
  }
  for (const [id, { definition }] of Object.entries(manual.definitions)) {
    assert(used.has(id) && definition.id === id && definition.tier === 0 &&
      definition.familyIds.length && definition.stats.length && definition.tags.includes('tier_unknown'), `Invalid reveal definition: ${id}`)
    reveal.definitions.push(definition)
  }
  assert(
    reveal.definitions.every(
      (row) => row.weight === 0 && row.tags.includes('reveal_only'),
    ),
    'Invalid manual reveal definition',
  )
  const held = read('game-data/crafting/reveal/held-options.json')
  assert(
    held.definitions.every(
      (row) => row.weight === 0 && row.tags.includes('held_only'),
    ),
    'Held modifiers cannot enter the ordinary or reveal draw pools',
  )
  backend('catalog/manual-reveal.json', { ...reveal, held })
  browser('manualRevealDefinitions.json', {
    definitions: Object.fromEntries(reveal.definitions.map((d) => [d.id, d])),
    bases: reveal.bases,
  })
  browser('basicJewelDefinitions.json', jewelDefinitions)

  const materialText = raw('i18n/materials/en.json')
  browser(
    'materialTooltips.json',
    Object.fromEntries(
      Object.entries(read('game-data/crafting/materials/items.json')).map(
        ([id, facts]) => {
          assert(
            own(materialText, id) && Array.isArray(materialText[id].lines),
            `Missing material text: ${id}`,
          )
          const tooltip = { ...materialText[id], ...facts }
          const verified = verifiedEssenceDescriptions.get(id)?.en
          if (verified) {
            tooltip.lines = verified.lines
            tooltip.sourceUrl = verified.url
          }
          for (const { itemClass, locale, current } of augmentEffectReplacements.get(id) ?? []) {
            if (locale !== 'en') continue
            const prefix = `${itemClass}: `
            const index = tooltip.lines.findIndex(line => line.startsWith(prefix))
            tooltip.lines[index < 0 ? tooltip.lines.length : index] = prefix + current
            tooltip.sourceUrl = release.source
          }
          if (socketTerms.has(id)) updateSocketLines(id, tooltip, 'en')
          return [id, tooltip]
        },
      ),
    ),
  )
  browser(
    'materialTargetClasses.json',
    read('game-data/crafting/materials/target-classes.json'),
  )
  browser(
    'base-picker/baseImageSources.json',
    hydrate(extendedIndex('game-data/assets/base-images.json')),
  )

  const materialPolicies = read('game-data/crafting/materials/execution.json')
  const sourceOnly = new Set([
    'policies',
    'essences',
    'alloys',
    'liquids',
    'augments',
    'reveal',
    'materials',
  ])
  for (const file of allFiles(path.join(directory, 'game-data/crafting'))) {
    const relative = path
      .relative(path.join(directory, 'game-data/crafting'), file)
      .replaceAll('\\', '/')
    if (sourceOnly.has(relative.split('/')[0]) || relative === 'goalfilter/release-stat-units.json') continue
    const value = relative === 'ruleset-v1.json' && release
      ? JSON.parse(fs.readFileSync(path.join(versionDirectory, 'ruleset-v1.json'), 'utf8'))
      : read('game-data/crafting/' + relative)
    if (relative === 'ruleset-v1.json' && release) consumed.add(file)
    if (relative === 'goalfilter/definitions-v1.json' && release) {
      const units = path.join(directory, 'game-data/crafting/goalfilter/release-stat-units.json')
      if (fs.existsSync(sourceFile(units))) {
        const modifiers = new Map([...poolModifiers.values()].flatMap(pool => [...pool]))
        for (const [name, entry] of outputs) {
          if (!name.startsWith('backend/src/main/resources/catalog/')) continue
          for (const modifier of entry.value?.modifiers ?? []) modifiers.set(modifier.id, modifier)
        }
        const reviewed = new Set(value.stats.map(stat => stat.sourceStatId))
        for (const { sourceModifierId, ...stat } of document(units)) {
          assert(!reviewed.has(stat.sourceStatId), `Duplicate goal unit: ${stat.sourceStatId}`)
          assert(modifiers.get(sourceModifierId)?.stats.some(({ id }) => id === stat.sourceStatId),
            `Goal unit source ${sourceModifierId} lacks ${stat.sourceStatId}`)
          reviewed.add(stat.sourceStatId)
          value.stats.push(stat)
        }
      }
    }
    if (relative === 'workbench-definitions-v1.json') {
      assert.deepEqual(
        Object.keys(materialPolicies.actions).sort(),
        value.currencies.map((c) => c.id).sort(),
        'Material policies must cover registered actions',
      )
      const removed = new Set([...removedByPool.values()].flatMap((ids) => [...ids]))
      const activeIds = new Set([...poolModifiers.values()].flatMap((modifiers) =>
        [...modifiers.values()].filter(d => !d.tags.includes('retired_1_0')).map(d => d.id),
      ))
      for (const currency of value.currencies) {
        const missing = (ids) => release && ids.some(id =>
          removed.has(id) && !activeIds.has(id) && !equipmentDefinitions.has(id),
        )
        if (missing(currency.essenceModifierIds)) {
          currency.essenceModifierIds = []
          currency.fixedModifierId = null
          currency.essenceChoiceSource = null
        }
        if (missing(currency.replacementModifiers)) {
          currency.replacementModifiers = []
          currency.replacementEssenceSource = null
        }
        const profile = materialPolicies.actions[currency.id]
        assert(
          own(materialPolicies.profiles, profile),
          `Unknown material profile: ${profile}`,
        )
        currency.materialPolicy = materialPolicies.profiles[profile]
      }
      // Resolve the same base overrides and catalog membership as WorkbenchMaterials.
      // The browser loads just the selected base's row through catalogDataPlugin.
      const actions = Object.fromEntries(
        Object.entries(materialPolicies.actions).filter(
          ([, profile]) => materialPolicies.profiles[profile].mode !== 'NONE',
        ),
      )
      const rows = [],
        byBase = {},
        rowIds = new Map()
      for (const [id, key] of Object.entries(baseKeys)) {
        const pool =
          top[key]?.pool ?? path.basename(path.dirname(bases.get(id).file))
        const catalog = new Map(poolModifiers.get(pool))
        const equipment = Object.values(equipmentTargets[id] ?? {}).flat()
        const augments = Object.values(augmentRules.pools[id] ?? {}).flatMap(
          Object.keys,
        )
        for (const option of equipment)
          if (!catalog.has(option)) catalog.set(option, equipmentDefinitions.get(option))
        for (const option of augments)
          if (!catalog.has(option)) catalog.set(option, resolve(option))
        const liquidTargets = new Map()
        for (const d of catalog.values()) {
          if (!d.tags.includes('crafted')) continue
          if (!liquidTargets.has(d.sourceUrl))
            liquidTargets.set(d.sourceUrl, [])
          liquidTargets.get(d.sourceUrl).push(d.id)
        }
        const targets = {},
          details = {}
        const row = {
          targets,
          details,
          coupled: [...catalog.values()].some(
            (d) =>
              (own(top, key) || d.layer === 'EXPLICIT') && d.stats.length > 1,
          ),
        }
        for (const currency of value.currencies) {
          const action = currency.id
          if (!own(actions, action)) continue
          const policy = currency.materialPolicy
          const additional = equipmentTargets[id]?.[action]
          const ids =
            policy.kind === 'LIQUID'
              ? (liquidTargets.get(currency.replacementSource) ?? [])
              : policy.mode === 'ADD'
                ? (additional ?? essenceBindings[id]?.fixed?.[action] ??
                  currency.essenceModifierIds)
                : (additional ??
                  essenceBindings[id]?.replacements?.[action] ??
                  currency.replacementModifiers)
          if (!ids.length) continue
          const options = ids.map((option) => catalog.get(option))
          if (!options.every(Boolean)) continue
          targets[action] = {
            ids,
            level: Math.max(
              currency.minimumModifierLevel,
              ...options.map((d) => d.requiredItemLevel),
            ),
          }
          for (const d of options) {
            if (additional || d.weight === 0)
              details[d.id] = { sourceUrl: d.sourceUrl, stats: d.stats }
          }
        }
        const signature = JSON.stringify(row)
        if (!rowIds.has(signature)) {
          rowIds.set(signature, rows.length)
          rows.push(row)
        }
        byBase[key] = rowIds.get(signature)
      }
      const supportedActions = new Set(rows.flatMap(({ targets }) => Object.keys(targets)))
      browser(
        'routeMaterialKinds.json',
        Object.fromEntries(Object.entries(actions).filter(([action]) => supportedActions.has(action))),
      )
      browser('materialVerification.json', {
        actions,
        profiles: materialPolicies.profiles,
        byBase,
        rows,
      })
      value.baseTargets = Object.fromEntries(
        Object.entries(essenceBindings)
          .filter(([, row]) => row.fixed || row.replacements)
          .map(([id, row]) => [
            id,
            { fixed: row.fixed ?? {}, replacements: row.replacements ?? {} },
          ]),
      )
    }
    if (relative === 'registry-v2.json')
      for (const entry of value.entries) {
        assert(
          own(materialText, entry.id),
          `Missing registry name: ${entry.id}`,
        )
        entry.name = materialText[entry.id].name
      }
    if (relative === 'registry-v2.json' && release) {
      // The inherited ledger counts a hidden slot, but the current simulator and
      // the registered Orb both require four visible non-desecrated candidates.
      const fracture = value.entries.find(entry => entry.id === 'Fracturing_Orb')
      const assumption = value.assumptionLedger.find(row => row.id === 'uniform-fracture-v1')
      assert(fracture?.interactionScope && assumption, 'Missing fracture eligibility')
      assumption.eligibility = fracture.interactionScope
      const { sets } = read('game-data/crafting/supported-base-sets-v1.json')
      for (const entry of value.entries) {
        if (entry.category !== 'ESSENCE' || !entry.action) continue
        const verified = [...verifiedEssencesByBase.entries()]
          .filter(([, rows]) => Object.values(rows).some(actions => own(actions, entry.action)))
          .map(([id]) => baseKeys[id])
        if (!verified.length) continue
        const previous = entry.supportedBases ?? sets[entry.supportedBaseSet]
        if (verified.every(key => previous.includes(key))) continue
        entry.supportedBases = [...new Set([...previous, ...verified])]
        delete entry.supportedBaseSet
      }
      for (const [key, base] of Object.entries(top)) {
        const registered = value.workbenchBases[key]
        if (registered && changeById.has(base.id)) {
          if (implicitChanges.has(base.id))
            registered.implicit = base.implicitModifierId
          if (registered.weaponProperties)
            registered.weaponProperties = base.sourceProperties?.en ?? []
          if (registered.requiredCharacterLevel !== undefined)
            registered.requiredCharacterLevel = base.requiredLevel
        } else if (!registered && !fs.existsSync(bases.get(base.id).file)) {
          value.workbenchBases[key] = {
            baseItemId: base.id,
            source: base.sourceUrl,
            numericModelStatus: 'UNVERIFIED',
          }
        }
      }
      for (const { id, name } of release.fluxes) {
        value.entries.push({ id, name, category: 'CURRENCY', sourceUrl: release.source,
          registrationStatus: 'REGISTERED', effectStatus: 'PENDING_RULE_VERIFICATION',
          solarStatus: 'NOT_VALIDATED', action: null,
          reason: 'Unavailable · 1.0 eligible targets and outcome weights unconfirmed.',
          serviceScope: 'DEFERRED' })
        value.serviceScope.registered++
        value.serviceScope.deferred++
      }
    }
    // Historical readonly resources retain their original bytes and digests.
    const sourceBytes = fs.readFileSync(sourceFile(file))
    emit(
      'backend/src/main/resources/crafting/' + relative,
      value,
      isDeepStrictEqual(JSON.parse(sourceBytes), value)
        ? sourceBytes
        : jsonBytes(value),
    )
  }
  if (availability) {
    const ordinaryModifierReplacements = {}
    for (const [id, { previousId }] of Object.entries(ordinary.definitions)) {
      if (previousId) (ordinaryModifierReplacements[previousId] ??= []).push(id)
    }
    backend('catalog/ordinary-modifier-replacements.json', ordinaryModifierReplacements)
    backend('catalog/release-availability.json', availability)
    browser('releaseAvailability.json', availability)
  }
  for (const file of allFiles(path.join(directory, 'i18n'))) {
    const relative = path
      .relative(path.join(directory, 'i18n'), file)
      .replaceAll('\\', '/')
    if (['catalog', 'augments', 'materials'].includes(relative.split('/')[0]))
      continue
    consumed.add(file)
    const bytes = fs.readFileSync(sourceFile(file))
    const value = JSON.parse(bytes)
    if (release && relative === 'baseDisplay.json') {
      for (const [key, { change, source }] of baseDisplayChanges) {
        if (!value[key]) continue
        for (const row of Object.values(value[key])) {
          const adjusted = releaseBaseDisplay({ sourceProperties: { row: row.sourceProperties } }, change, source)
          row.sourceProperties = adjusted.sourceProperties.row
          if (row.requirements && change.requiredLevel !== undefined)
            row.requirements = row.requirements.replace(/\d+/, String(change.requiredLevel))
        }
      }
      emit('frontend/src/shared/i18n/' + relative, value)
    } else if (release && relative === 'modifierTemplates.json') {
      for (const [id, { definition, display }] of Object.entries({ ...ordinary.definitions, ...manual.definitions })) {
        assert(!value.definitions[id], `Duplicate verified modifier template: ${id}`)
        const { locales, ...binding } = display
        assert.deepEqual(Object.keys(locales).sort(), Object.keys(value.templates).sort(), id)
        const template = `release.${id}`
        value.definitions[id] = { ...binding, template, stats: definition.stats, englishText: definition.text }
        for (const [locale, text] of Object.entries(locales)) value.templates[locale][template] = text
      }
      for (const [id, modifier] of rangeUpdates) {
        const definition = value.definitions[id]
        assert(definition && definition.values.length === 1 && modifier.stats.length === 1, id)
        const [{ min, max }] = modifier.stats
        definition.englishText = modifier.text
        definition.stats = modifier.stats
        definition.values = [`(${min}—${max})`]
      }
      for (const [id, { definition, templates, reuseTemplate, values }] of [...implicitTemplates, ...replacementTemplates]) {
        const original = reuseTemplate ? value.definitions[reuseTemplate] : null
        assert(!reuseTemplate || original, id)
        assert(!value.definitions[id] || id === reuseTemplate, id)
        const template = original?.template ?? `release.${id}`
        value.definitions[id] = {
          ...original, stats: definition.stats, englishText: definition.text, values,
          template, sourceCode: original?.sourceCode ?? null,
        }
        if (!reuseTemplate)
          for (const [locale, text] of Object.entries(templates))
            value.templates[locale][template] = { name: definition.name, template: text }
      }
      emit('frontend/src/shared/i18n/' + relative, value)
    } else if (release && relative === 'augmentDisplay.json') {
      for (const [id, change] of Object.entries(release.runeNumbers))
        for (const row of Object.values(value[id] ?? {}))
          for (const itemClass of change.classes)
            if (row.effects[itemClass])
              row.effects[itemClass] = replaceRuneNumber(row.effects[itemClass], change)
      for (const [id, texts] of socketTerms)
        for (const [locale, row] of Object.entries(value[id] ?? {}))
          for (const [target, text] of Object.entries(texts[locale])) {
            if (release.socketReview[id].names) row.name = release.socketReview[id].names[locale]
            const group = augmentTemplates[id].ordinary.find(row => row.classes.includes(target))
            const pair = release.socketReview[id].changes?.[group.classes[0]]
            if (!row.effects[target] || release.socketReview[id].localizedGroups) row.effects[target] = text
            else if (pair) row.effects[target] = replaceRuneNumber(row.effects[target], { previous: pair[0], current: pair[1] })
          }
      for (const [id, changes] of augmentEffectReplacements)
        for (const { itemClass, locale, current } of changes)
          if (value[id]?.[locale]?.effects?.[itemClass])
            value[id][locale].effects[itemClass] = current
      emit('frontend/src/shared/i18n/' + relative, value)
    } else if (relative === 'gameTerms.json' &&
        (augmentEffectReplacements.size || verifiedEssenceDescriptions.size ||
          Object.keys(termAdditions).length)) {
      let projected = bytes.toString('utf8')
      for (const [id, changes] of augmentEffectReplacements)
        for (const change of changes) {
          const term = value[change.locale][id]
          const previousUrl = term.sourceUrl
          const lineChange = replaceAugmentDescription(term, change)
          for (const [previous, current] of [lineChange, [previousUrl, term.sourceUrl]]) {
            const token = JSON.stringify(previous)
            assert.equal(projected.split(token).length, 2, `${id}:${change.locale}:${previous}`)
            projected = projected.replace(token, () => JSON.stringify(current))
          }
        }
      for (const [id, localized] of verifiedEssenceDescriptions)
        for (const [locale, proof] of Object.entries(localized)) {
          const term = value[locale]?.[id]
          assert(term && proof.sha256 && proof.lines.length, `Missing reviewed essence text: ${locale}:${id}`)
          const section = `  ${JSON.stringify(locale)}: {\n`
          const key = `    ${JSON.stringify(id)}: `
          const from = projected.indexOf(section)
          const start = projected.indexOf(key, from + section.length)
          const end = projected.indexOf('\n    }', start) + '\n    }'.length
          assert(from >= 0 && start > from && end > start, `Missing essence term bytes: ${locale}:${id}`)
          assert.deepEqual(JSON.parse(projected.slice(start + key.length, end)), term)
          Object.assign(term, { lines: proof.lines, sourceUrl: proof.url })
          const block = JSON.stringify(term, null, 2).replaceAll('\n', '\n    ')
          projected = projected.slice(0, start) + key + block + projected.slice(end)
        }
      for (const [locale, terms] of Object.entries(value)) {
        for (const [id, texts] of socketTerms) {
          if (!terms[id]) continue
          updateSocketLines(id, terms[id], locale)
        }
      }
      // Rebuild only the affected term blocks, preserving the inherited formatting.
      projected = projected.replace(/^  "([^"]+)": \{\n([\s\S]*?)^  \}/gm, (section, locale) =>
        section.replace(/^    "([^"]+)": \{\n[\s\S]*?^    \}/gm, (block, id) => socketTerms.has(id)
          ? '    ' + JSON.stringify(id) + ': ' + JSON.stringify(value[locale][id], null, 2).replaceAll('\n', '\n    ')
          : block))
      for (const [locale, terms] of Object.entries(termAdditions)) {
        assert(own(value, locale), `Unrecognized base term locale: ${locale}`)
        for (const [key, term] of Object.entries(terms)) {
          assert(!own(value[locale], key), `Duplicate base term: ${locale}:${key}`)
          value[locale][key] = term
        }
        if (!Object.keys(terms).length) continue
        const additions = Object.entries(terms).map(([key, term]) =>
          `    ${JSON.stringify(key)}: ${JSON.stringify(term, null, 2).replaceAll('\n', '\n    ')}`,
        ).join(',\n')
        const anchor = `  ${JSON.stringify(locale)}: {\n`
        assert.equal(projected.split(anchor).length, 2, locale)
        projected = projected.replace(anchor, () => `${anchor}${additions},\n`)
      }
      // Preserve the inherited display formatting while changing only the reviewed entries.
      assert.deepEqual(JSON.parse(projected), value)
      emit('frontend/src/shared/i18n/' + relative, value, Buffer.from(projected))
    } else emit('frontend/src/shared/i18n/' + relative, value, bytes)
  }
  for (const folder of ['game-data', 'i18n']) {
    for (const file of allFiles(path.join(directory, folder)))
      assert(
        consumed.has(file),
        `Source has no generation rule: ${path.relative(directory, file)}`,
      )
  }
  return outputs
}
