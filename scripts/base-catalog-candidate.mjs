import { isDeepStrictEqual } from 'node:util'
import { buildCandidate } from './catalog-release.mjs'
import { synchronize } from './versioned-game-data.mjs'
import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const read = (path) => JSON.parse(readFileSync(path, 'utf8'))

export { buildCandidate }

// A name or page slug does not establish identity when the source groups variants.
export function compareRoster(external, registrations, individualEvidence, classEvidence = {}) {
  const byName = new Map()
  const byId = new Map(Object.values(registrations).map((base) => [base.id, base]))
  for (const base of Object.values(registrations))
    byName.set(base.name, [...(byName.get(base.name) ?? []), base])
  const verifiedIds = new Map(Object.values(individualEvidence).map((entry) => [entry.url, entry.metadataId]))
  const observed = new Set()
  const classes = Object.entries(external).map(([itemClass, page]) => {
    const entries = page.entries.map(([name, slug, occurrences]) => {
      const url = new URL(slug, page.url).href
      const options = byName.get(name) ?? []
      const metadataIds = classEvidence[itemClass]?.[slug]?.variants.map(({ metadataId }) => metadataId)
        ?? (occurrences === 1 && verifiedIds.has(url) ? [verifiedIds.get(url)] : [])
      const matched = metadataIds.length
        ? metadataIds.map((id) => byId.get(id)).filter(Boolean)
        : options.filter((base) => base.sourceUrl === url)
      const status = occurrences > 1 || metadataIds.length > 1 || matched.length > 1 ? 'ambiguous'
        : matched.length === 0 ? 'not-matched'
          : metadataIds.length ? 'matched-id' : 'matched-page'
      if (metadataIds.length || status === 'matched-page')
        for (const base of matched) observed.add(base.id)
      return { name, slug, occurrences, status, metadataIds, registeredIds: matched.map((base) => base.id) }
    })
    return { itemClass, source: page.url, entries }
  })
  return {
    classes,
    registeredNotMatched: Object.values(registrations).filter((base) => !observed.has(base.id))
      .map(({ id, key, name }) => ({ id, key, name })),
  }
}

// Allowed rarity and an entry in a data export do not establish that the item drops.
export function reviewIdentities(published, registrations, evidence, coins, audit) {
  const { pageById, unmodifiableIds } = evidence
  const registered = new Set(Object.values(registrations).map(({ id }) => id))
  const known = new Map()
  const statuses = Object.create(null)
  for (const entry of published) {
    const { metadataId, name, acquisition } = entry
    assert(!known.has(metadataId), `Duplicate published identity: ${metadataId}`)
    const page = pageById[metadataId]
    let status
    const state = audit?.releaseStates[metadataId]
    if (state) {
      assert(['unique_only', 'unreleased'].includes(state) && !registered.has(metadataId), metadataId)
      assert.match(audit.sources.base_items.sha256, /^[a-f0-9]{64}$/)
      assert.equal(audit.sources.base_items.url, 'https://repoe-fork.github.io/poe2/base_items.json')
      status = state
    } else if (acquisition === 'no-longer-obtainable') status = 'historical'
    else if (registered.has(metadataId)) status = 'registered'
    else if (unmodifiableIds.includes(metadataId)) status = 'unmodifiable'
    else if (coins.includes(metadataId)) status = 'ascendancy-coin'
    else if (metadataId.includes('Verisium') && /^Rune(forged|mastered) /.test(name))
      status = 'conditional-upgrade'
    else if (page) status = 'acquisition-unverified'
    else {
      assert(evidence.indexOnly[metadataId], `Unclassified published ID: ${metadataId}`)
      status = 'index-only'
    }
    known.set(metadataId, { status, page, reason: evidence.indexOnly[metadataId] })
    statuses[status] = (statuses[status] ?? 0) + 1
  }
  for (const { id } of Object.values(registrations))
    assert(known.has(id), `Registered ID missing from external index: ${id}`)
  const additional = []
  for (const [id, page] of Object.entries(pageById)) {
    assert.match(page.sha256, /^[a-f0-9]{64}$/, id)
    assert(page.rarities.length > 0 && page.url.startsWith('https://poe2db.tw/us/'), id)
    if (known.has(id)) continue
    assert(id.startsWith('Metadata/Items/Relics/'), `Unexpected source-only item: ${id}`)
    additional.push({ metadataId: id, page, status: 'acquisition-unverified' })
  }
  for (const id of [...unmodifiableIds, ...coins, ...Object.keys(evidence.indexOnly), ...Object.keys(audit?.releaseStates ?? {})])
    assert(known.has(id), `Orphaned classification: ${id}`)
  return { statuses, additional, known }
}

export function includeLegacyRegistrations(topBases, legacyPolicies, baseNames) {
  const registrations = { ...topBases }
  const ids = new Set(Object.values(topBases).map(({ id }) => id))
  for (const [key, { id, slug }] of Object.entries(legacyPolicies)) {
    assert(!Object.hasOwn(registrations, key) && !ids.has(id), `Duplicate registered base: ${id}`)
    const name = baseNames[id]?.name
    assert(name, `Missing name for registered base: ${id}`)
    const sourceUrl = new URL(slug.replaceAll(' ', '_'), 'https://poe2db.tw/us/').href
    registrations[key] = { key, id, name, sourceUrl }
    ids.add(id)
  }
  return registrations
}

// These are static bindings, before item level, available slots, conflicts and Omens.
// An empty list records no binding. It is not evidence of in-game impossibility.
export function acquisitionCoverage(registrations, material, reveal, augments, availability) {
  const keys = Object.keys(registrations)
  assert.deepEqual(new Set(Object.keys(material.byBase)), new Set(keys), 'Material registry mismatch')
  const used = new Set()
  const rows = keys.map(key => {
    const { id } = registrations[key]
    const row = material.rows[material.byBase[key]]
    assert(row && Array.isArray(reveal.bases[id]), 'Missing material or reveal row: ' + key)
    const actions = {}
    for (const [action, { ids }] of Object.entries(row.targets)) {
      const policy = material.profiles[material.actions[action]]
      assert(policy && ids.length > 0 && ids.length === new Set(ids).size, 'Invalid material outcomes: ' + key + '/' + action)
      const list = actions[policy.kind] ??= []
      list.push(action)
      used.add(action)
    }
    return {
      key, metadataId: id,
      ordinaryWeightPending: availability.pendingPoolBaseIds.includes(id),
      manualRevealCandidates: reveal.bases[id].length,
      augmentPools: Object.fromEntries(Object.entries(augments.pools[id] ?? {})
        .map(([pool, weights]) => [pool, Object.keys(weights).length])),
      materialBindings: actions,
    }
  })
  assert.deepEqual(used, new Set(Object.keys(material.actions)), 'Registered material without a target')
  return rows
}

// A name can identify multiple result IDs and several unique-only recipes.
// Keep every candidate for review without authorizing any conversion.
export function recipeCandidates(published, recipes) {
  const byName = Map.groupBy(published, row => row.name)
  const ids = name => (byName.get(name) ?? []).map(row => row.metadataId)
  const recipesByName = Map.groupBy(recipes, row => row.result)
  return published.filter(row => row.review.status === 'conditional-upgrade').map(row => ({
    resultId: row.metadataId,
    sameNameIds: ids(row.name),
    candidates: (recipesByName.get(row.name) ?? []).map(recipe => ({
      ...recipe, sourceIds: ids(recipe.base),
    })),
  }))
}

export function verifyPendingPools(availability, ordinary) {
  const pending = Object.values(ordinary.unresolvedRegisteredPools).flatMap(row => row.baseIds)
  assert.deepEqual([...availability.pendingPoolBaseIds].sort(), pending.sort(), 'Unresolved weight evidence mismatch')
}

// An effect in the game files does not prove how to obtain a usable socket.
export function pendingSceptreAugments(augments, policies, evidence = {}) {
  const maximum = policies.families.sceptres.socketExecutionMaximum
  const supported = new Map(augments.map(item => [item.id, item]))
  const ids = new Set([...Object.keys(evidence), ...augments.filter(item =>
    item.selectionEnabled && item.effects.Sceptres).map(item => item.id)])
  return [...ids].filter(id => {
    const proof = evidence[id]
    const item = supported.get(id)
    assert(item?.effects.Sceptres, 'Missing Sceptre effect: ' + id)
    if (!proof || proof.status === 'pending') return true
    assert(proof.url?.startsWith('https://') && /^[a-f0-9]{64}$/.test(proof.sha256) &&
      proof.reason?.trim(), 'Missing Sceptre evidence: ' + id)
    const allowed = maximum > 0 && item.selectionEnabled &&
      (!item.selectionClasses || item.selectionClasses.includes('Sceptres'))
    if (proof.status === 'ineligible') return allowed
    return proof.status !== 'verified' || !allowed || proof.maximum !== maximum ||
      !proof.socketSource?.trim() || !proof.installation?.trim()
  })
}

export function verifyTransitions(published, evidence, recipes) {
  const { upgrades, bases } = evidence
  const index = new Map(published.map(row => [row.metadataId, row]))
  const expected = published.filter(row => row.review.status === 'conditional-upgrade')
  assert.deepEqual(Object.keys(upgrades).sort(), expected.map(row => row.metadataId).sort(), 'Upgrade roster mismatch')
  const byResult = Map.groupBy(recipes, recipe => recipe.result)
  const reviews = {}
  for (const { metadataId: id, name } of expected) {
    const result = bases[id]
    const page = upgrades[id]
    assert(result && result.name === name && page.slug && /^[a-f0-9]{64}$/.test(page.sha256), id)
    const cards = byResult.get(name) ?? []
    for (const row of page.recipes) {
      assert(page.transformSources.includes(row.base) && row.sourceIds.length, id)
      assert(Object.keys(row.materials).some(key => ['Exceptional_Verisium', 'Verisium'].includes(key)) &&
        Object.values(row.materials).every(n => Number.isSafeInteger(n) && n > 0), 'Invalid recipe cost: ' + id)
      for (const sourceId of row.sourceIds) {
        const source = bases[sourceId]
        assert(sourceId !== id && index.get(sourceId)?.name === row.base && source?.name === row.base &&
          source.itemClass === result.itemClass && Array.isArray(source.implicits) &&
          Array.isArray(result.implicits), 'Invalid transformation: ' + id)
      }
    }
    const [row] = page.recipes
    const status = !row ? 'missing-recipe' : page.recipes.length > 1 ? 'multiple-recipes'
      : row.sourceIds.length > 1 ? 'multiple-sources'
        : cards.length && !cards.some(card => card.base === row.base && card.unique === row.unique &&
          isDeepStrictEqual(card.materials, row.materials)) ? 'conflict' : 'linked'
    reviews[id] = { status, ...page }
  }
  return reviews
}

export function releaseBlockers(review, availability, coinGaps, unreviewed = [], emptyReviews = [], sceptreAugments = []) {
  const counts = {
    acquisitionUnverified: (review.statuses['acquisition-unverified'] ?? 0) + review.additional.length,
    indexOnly: review.statuses['index-only'] ?? 0,
    conditionalUpgrades: review.statuses['conditional-upgrade'] ?? 0,
    unregisteredChanges: availability.pendingBases.length,
    pendingPoolWeights: availability.pendingPoolBaseIds.length,
    pendingSceptreAugments: sceptreAugments.length,
    pendingAugments: availability.pendingRuneIds.length,
    pendingCurrencyRules: availability.pendingCurrencyIds.length,
    pendingMaterials: availability.pendingMaterials.length,
    pendingFluxRules: availability.fluxes.length,
    pendingCoinRules: coinGaps.length ? review.statuses['ascendancy-coin'] ?? coinGaps.length : 0,
    unreviewedGoalStats: unreviewed.length,
    pendingRevealRules: emptyReviews.filter(row => row.status !== 'confirmedIneligible' ||
      !row.ineligibilityEvidence?.url || !row.ineligibilityEvidence?.reason?.trim())
      .reduce((n, row) => n + row.baseIds.length, 0),
    pendingManualProbabilities: Object.entries(availability.confirmedMaterialByBase ?? {})
      .reduce((n, [id, actions]) => n + actions.filter(action =>
        !availability.verifiedDrawsByBase?.[id]?.includes(action)).length, 0),
    pendingModifierTiers: availability.pendingModifierTiers?.rows.flat().length ?? 0,
    pendingJewelModifiers: Object.values(availability.pendingJewelModifiers ?? {}).reduce((n, v) => n + v, 0),
  }
  return Object.fromEntries(Object.entries(counts).filter(([, count]) => count > 0))
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const [mode, output] = process.argv.slice(2)
  assert((['--check', '--release-check'].includes(mode) && !output) || (mode === '--write' && output),
    'Use --check, --release-check or --write <output.json>')
  const baseNames = read(new URL('../docs/v0.5.5/i18n/catalog/bases.json', import.meta.url))
  const candidate = buildCandidate(baseNames, read(new URL('../docs/v1.0/base-catalog.json', import.meta.url)))
  const evidence = read(new URL('../docs/v1.0/external-roster.json', import.meta.url))
  const ordinaryPoolEvidence = read(new URL('../docs/v1.0/ordinary-pool-evidence.json', import.meta.url))
  const topBases = read(new URL('../backend/src/main/resources/catalog/top-bases.json', import.meta.url))
  const policies = read(new URL('../backend/src/main/resources/catalog/base-policies.json', import.meta.url))
  const registrations = includeLegacyRegistrations(topBases, policies.legacy, baseNames)
  const rosterComparison = compareRoster(
    evidence.equipment, registrations, evidence.individualBaseEvidence, evidence.newClassBaseEvidence.classes,
  )
  const registry = read(new URL('../backend/src/main/resources/crafting/registry-v2.json', import.meta.url))
  const tooltips = read(new URL('../frontend/src/features/crafting/materialTooltips.json', import.meta.url))
  const augments = read(new URL('../frontend/src/features/crafting/augments.json', import.meta.url))
  const materialByUrl = new Map()
  for (const [id, { sourceUrl }] of Object.entries(tooltips))
    materialByUrl.set(sourceUrl, { id, status: 'display' })
  for (const { id, selectionEnabled, sourceUrl } of augments)
    materialByUrl.set(sourceUrl, { id, status: selectionEnabled ? 'socketable' : 'display' })
  for (const { id, sourceUrl, serviceScope } of registry.entries)
    materialByUrl.set(sourceUrl, { id, status: serviceScope === 'ACTIVE' ? 'active' : 'deferred' })
  const materialComparison = Object.entries(evidence.materials).map(([itemClass, page]) => ({
    itemClass,
    source: page.url,
    entries: page.entries.map(([name, slug, occurrences]) => ({
      name, slug, occurrences,
      ...(occurrences === 1 ? materialByUrl.get(new URL(slug, page.url).href) ?? { status: 'not-matched' }
        : { status: 'ambiguous' }),
    })),
  }))
  const candidateById = new Map(candidate.bases.map((base) => [base.metadataId, base]))
  const registrationById = new Map(Object.values(registrations).map((base) => [base.id, base]))
  const publishedIdComparison = evidence.pathOfBuildingBaseIndex.files.map(({ source, entries }) => ({
    source,
    entries: entries.map(([name, sourceType, metadataId]) => {
      const staged = candidateById.get(metadataId)
      const registration = registrationById.get(metadataId)
      return {
        name, sourceType, metadataId,
        registeredKey: registration?.key ?? null,
        releaseStatus: staged?.status ?? 'not-matched',
        acquisition: staged?.acquisition ?? null,
      }
    }),
  }))
  const published = publishedIdComparison.flatMap(({ entries }) => entries)
  const patch = read(new URL('../docs/v1.0/patch-evidence.json', import.meta.url))
  const review = reviewIdentities(published, registrations, evidence.variantReview,
    patch.externalChecks.prosperosCoin.observed.metadataIds, patch.releaseAudit)
  for (const entry of published) entry.review = review.known.get(entry.metadataId)
  const externalIds = new Set(published.map(({ metadataId }) => metadataId))
  const registeredWithoutPublishedId = Object.values(registrations)
    .filter(({ id }) => !externalIds.has(id)).map(({ key, id, name }) => ({ key, id, name }))
  for (const { itemClass, minimumCount } of candidate.announcedClasses) {
    const page = rosterComparison.classes.find((entry) => entry.itemClass === itemClass)
    assert(page, `Missing external class: ${itemClass}`)
    assert(page.entries.reduce((count, entry) => count + entry.occurrences, 0) >= minimumCount,
      `External listing has fewer entries than the patch announced for ${itemClass}`)
  }
  const catalog = name => read(new URL('../backend/src/main/resources/catalog/' + name + '.json', import.meta.url))
  const availability = catalog('release-availability')
  const bindings = acquisitionCoverage(registrations,
    read(new URL('../frontend/src/features/crafting/materialVerification.json', import.meta.url)),
    catalog('manual-reveal'), catalog('augment-crafting'), availability)
  const { elementalFluxConversions, prosperosCoin } = patch.externalChecks
  if (elementalFluxConversions.missingExecutionEvidence.length)
    assert.deepEqual(new Set(availability.fluxes.map(row => row.name)),
      new Set(Object.keys(elementalFluxConversions.items)), 'Unaccounted Flux evidence')
  const pendingIds = new Set(availability.pendingBases.map(row => row.metadataId))
  for (const row of candidate.bases)
    if (row.status === 'changed' && !registrationById.has(row.metadataId))
      assert(pendingIds.has(row.metadataId), 'Unregistered change missing: ' + row.metadataId)
  const changes = new Set([...availability.baseChanges, ...availability.pendingBases].map(row => row.metadataId))
  for (const row of [...candidate.bases, ...candidate.pending])
    if (row.status === 'changed') assert(changes.has(row.metadataId), 'Unaccounted change: ' + row.metadataId)
  verifyPendingPools(availability, ordinaryPoolEvidence)
  const upgrades = recipeCandidates(published, patch.externalChecks.runeforging.recipes)
  const transitions = read(new URL('../docs/v1.0/base-transitions.json', import.meta.url))
  const relations = verifyTransitions(published, transitions, patch.externalChecks.runeforging.recipes)
  for (const row of upgrades) row.relation = relations[row.resultId]
  console.log('Upgrade evidence:', JSON.stringify(Object.fromEntries(Object.entries(
    Object.groupBy(Object.values(relations), row => row.status)).map(([key, rows]) => [key, rows.length]))))
  const emptyReviews = read(new URL('../docs/v1.0/verified-reveal-pools.json', import.meta.url)).reviewedEmpty
  const unreviewed = synchronize(fileURLToPath(new URL('..', import.meta.url)))
  const sceptreAugments = pendingSceptreAugments(augments, policies, patch.releaseAudit.sceptreIdols)
  const blockers = releaseBlockers(review, availability, patch.externalChecks.prosperosCoin.executionGaps,
    unreviewed, emptyReviews, sceptreAugments)
  console.log('Unresolved release evidence:', JSON.stringify(blockers))
  if (mode === '--release-check') assert.equal(Object.keys(blockers).length, 0, 'Release evidence is incomplete')
  if (mode === '--write') writeFileSync(output, JSON.stringify({
    ...candidate, rosterComparison, materialComparison, publishedIdComparison,
    registeredWithoutPublishedId, ordinaryPoolEvidence,
    bindings, upgrades, unreviewed, emptyReviews, sceptreAugments, availability, elementalFluxConversions, prosperosCoin,
    blockers, identityStatus: review.statuses, outsideIndex: review.additional,
  }, null, 2) + '\n', { flag: 'wx' })
  const matched = candidate.bases.filter((base) => base.status === 'changed').length
  const unmatched = candidate.pending.filter((base) => base.status === 'unmatched').length
  const added = [...candidate.bases, ...candidate.pending].filter((base) => base.status === 'added').length
  console.log(`1.0 base candidate: ${added} added, ${matched} linked changes, ${unmatched} changes pending metadata ID`)
  console.log('Published identities by assessment:', JSON.stringify(review.statuses))
  console.log('Additional sources outside the published index:', review.additional.length)
  const counts = Object.create(null)
  for (const { entries } of rosterComparison.classes)
    for (const { status, occurrences } of entries)
      counts[status] = (counts[status] ?? 0) + occurrences
  console.log('External equipment listing rows by match:', JSON.stringify(counts))
  console.log(`Registered bases without a matching external entry: ${rosterComparison.registeredNotMatched.length}`)
  const materials = Object.create(null)
  for (const { entries } of materialComparison)
    for (const { status, occurrences } of entries)
      materials[status] = (materials[status] ?? 0) + occurrences
  console.log('External material listing rows by match:', JSON.stringify(materials))
  console.log(`Published source IDs: ${published.length}; ${published.filter(({ registeredKey }) => registeredKey).length} in the current registry`)
  console.log(`Registered bases without an ID in the published source index: ${registeredWithoutPublishedId.length}`)
  for (const [name, { ordinaryEntries, matchingNamesLevelsAndSides }] of Object.entries(ordinaryPoolEvidence.classes))
    console.log(`${name}: ${ordinaryEntries.length} ordinary weight rows; cross-source matches: ${matchingNamesLevelsAndSides ?? 'not compared'}`)
}
