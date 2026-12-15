import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'

const read = (file) => JSON.parse(fs.readFileSync(file, 'utf8'))

export function catalogRelease(directory) {
  const file = path.join(directory, 'crafting-changes.json')
  if (!fs.existsSync(file)) return null
  const release = read(file)
  const { changedAugmentIds, releaseAudit: audit } = read(path.join(directory, 'patch-evidence.json'))
  validateAugmentReviews(release, changedAugmentIds)
  const ids = rows => [...rows].sort()
  assert.deepEqual(ids(release.pendingCurrencyIds), ids(audit.pendingCurrencyIds), 'Currency evidence mismatch')
  assert.deepEqual(ids(release.fluxes.map(row => row.id)), ids(audit.fluxIds), 'Flux evidence mismatch')
  assert.deepEqual(ids(release.pendingMaterials.map(row => row.name)), ids(audit.pendingMaterialNames), 'Material evidence mismatch')
  assert.deepEqual(release.pendingJewelModifiers, audit.pendingJewelModifiers, 'Jewel evidence mismatch')
  const pools = read(path.join(directory, 'ordinary-pool-evidence.json')).unresolvedRegisteredPools
  const eligible = Object.fromEntries(Object.values(pools).map(row => [row.baseIds[0],
    ids([...row.confirmedDisplayModifierIds, ...row.radiusModifiersRequiringRawStatMapping])]))
  assert.deepEqual(audit.jewels.eligible, eligible, 'Jewel pool source mismatch')
  const liquidIds = release.pendingCurrencyIds.filter(id => id.includes('LIQUID'))
  assert.deepEqual(ids(Object.keys(audit.liquids)), ids(liquidIds), 'Missing liquid evidence')
  const modifiers = new Set(Object.values(eligible).flat())
  for (const [id, liquid] of Object.entries(audit.liquids)) {
    assert(liquid.source.toUpperCase() === id && audit.sources[liquid.source]?.sha256 && liquid.reason, id)
    assert.deepEqual(ids(Object.keys(liquid.displayMatches)), ['Emerald', 'Ruby', 'Sapphire'])
    for (const modifier of Object.values(liquid.displayMatches)) modifiers.add(modifier)
  }
  assert.deepEqual(ids(Object.keys(audit.jewels.modifiers)), ids(modifiers), 'Missing jewel definition')
  return release
}

export function validateAugmentReviews(release, changedIds) {
  const verified = new Set([...Object.keys(release.runeNumbers), ...Object.keys(release.runeEffectText)])
  for (const [id, review] of Object.entries(release.socketReview)) {
    if (!review.verified) {
      assert(release.pendingRuneIds.includes(id), 'Missing pending augment: ' + id)
      continue
    }
    if (id.startsWith('Legacy_of_')) {
      assert.equal(review.socketBound, true, 'Missing socket binding: ' + id)
      assert.equal(review.limitGroup, "Aldur's Legacy", 'Invalid Legacy group: ' + id)
    }
    verified.add(id)
  }
  const classified = [...verified, ...release.pendingRuneIds, ...release.retiredAugments]
  assert.equal(new Set(classified).size, classified.length, 'Conflicting augment status')
  assert.deepEqual(classified.sort(), [...changedIds].sort(), 'Incomplete augment review')
}

export function catalogSourceDirectory(directory, release = catalogRelease(directory)) {
  if (!release) return directory
  assert.match(release.baseVersion, /^\d+(\.\d+)+$/)
  return path.resolve(directory, '..', 'v' + release.baseVersion)
}

export function verifiedOrdinaryPools(directory) {
  const file = path.join(directory, 'verified-ordinary-pools.json')
  const source = read(file)
  assert(source.weights?.url?.startsWith('https://') && /^[a-f0-9]{64}$/.test(source.weights.sha256),
    'Missing ordinary weight evidence')
  assert(Object.keys(source.profiles).length, 'Missing ordinary pool profiles')
  assert.equal(source.schemaVersion, 1, file)
  const byBase = new Map()
  for (const [key, profile] of Object.entries(source.profiles)) {
    assert(profile.source?.url?.startsWith('https://') && /^[a-f0-9]{64}$/.test(profile.source.sha256),
      'Missing pool evidence: ' + key)
    const weights = new Map()
    const tags = new Map()
    const sourceIds = new Set()
    for (const [sourceId, id, weight] of profile.entries) {
      assert(sourceId && id && !sourceIds.has(sourceId) && !weights.has(id), `${key}:${sourceId}`)
      assert(Number.isSafeInteger(weight) && weight > 0, `${key}:${sourceId}: invalid weight`)
      const publishedTags = source.tagsBySourceId?.[sourceId]
      assert(Array.isArray(publishedTags) &&
        publishedTags.every(tag => typeof tag === 'string' && tag && tag !== 'retired_1_0') &&
        new Set(publishedTags).size === publishedTags.length, `${key}:${sourceId}: invalid tags`)
      sourceIds.add(sourceId)
      weights.set(id, weight)
      tags.set(id, publishedTags)
    }
    assert(weights.size && profile.baseIds.length, key)
    for (const baseId of profile.baseIds) {
      assert(!byBase.has(baseId), `Duplicate reviewed ordinary pool: ${baseId}`)
      byBase.set(baseId, { ...profile, weights, tags })
    }
  }
  return { definitions: source.definitions, byBase }
}

export function applyVerifiedOrdinaryPool(document, profile, definitions) {
  const { weights, tags, source } = profile
  const known = new Set(document.modifiers.map(({ id }) => id))
  document.modifiers = document.modifiers.map((modifier) => {
    if (weights.has(modifier.id)) {
      assert(modifier.layer === 'EXPLICIT' && !modifier.tags.includes('retired_1_0'), modifier.id)
      const published = tags.get(modifier.id)
      const retained = modifier.tags.filter(tag => published.includes(tag))
      return {
        ...modifier,
        weight: weights.get(modifier.id),
        tags: [...retained, ...published.filter(tag => !retained.includes(tag))],
      }
    }
    if (modifier.layer !== 'EXPLICIT' || modifier.weight === 0) return modifier
    return { ...modifier, weight: 0, tags: [...modifier.tags, 'retired_1_0'] }
  })
  for (const [id, weight] of weights) {
    if (known.has(id)) continue
    assert(definitions[id], `Missing verified modifier: ${id}`)
    const { sourceUrl, ...definition } = definitions[id].definition
    document.modifiers.push({ ...definition, tags: tags.get(id), sourceUrl, weight })
  }
  const actual = document.modifiers.filter(({ weight }) => weight > 0)
  assert.equal(actual.length, weights.size, document.base.id)
  assert(actual.some(({ affixType }) => affixType === 'PREFIX'), document.base.id)
  assert(actual.some(({ affixType }) => affixType === 'SUFFIX'), document.base.id)
  // The snapshot hashes still identify the original base inputs. The overlay has its own seal.
  document.metadata = {
    ...document.metadata,
    sourceUrl: source.url,
    weightPolicy: 'VERIFIED_1_0_ORDINARY_WEIGHTS',
  }
}

export function validateReleaseFamilies(release, families) {
  const registered = new Set(families)
  for (const family of [
    ...release.pendingOrdinaryPools,
    ...Object.keys(release.pendingOrdinaryStats),
    ...Object.keys(release.confirmedRanges),
    ...Object.keys(release.spellGemLimits),
  ])
    assert(registered.has(family), `1.0 catalog family has no registered bases: ${family}`)
}

export function releaseImplicit(change, sourceUrl) {
  if (!change?.implicitDefinition) return null
  const { id, name, familyId, stat, value, range, templates, reuseTemplate, hideValue } = change.implicitDefinition
  const [min, max] = range ?? [value, value]
  assert(Number.isSafeInteger(min) && Number.isSafeInteger(max) && min > 0 && max >= min, id)
  const values = hideValue ? [] : [min === max ? String(min) : `(${min}—${max})`]
  if (!reuseTemplate) {
    assert.equal(templates.en.replace('{v0}', min === max ? String(min) : `${min}-${max}`), change.implicitText)
    for (const locale of ['en', 'ko', 'zh-CN', 'zh-TW', 'ja', 'es', 'ru', 'th']) {
      assert.equal(typeof templates[locale], 'string', `${id}:${locale}`)
      assert.equal(templates[locale].match(/\{v0\}/g)?.length ?? 0, values.length, `${id}:${locale}`)
    }
  }
  let text = change.implicitText
  if (min !== max) {
    assert(!hideValue, id)
    const sourceRange = `${min}-${max}`
    assert.equal(text.split(sourceRange).length, 2, id)
    text = text.replace(sourceRange, values[0])
  }
  return {
    definition: {
      id, name, layer: 'IMPLICIT', affixType: 'NONE', familyIds: [familyId],
      requiredItemLevel: 1, weight: 0, tier: 0, text,
      stats: [{ id: stat, min, max }], tags: [], sourceUrl,
    },
    templates,
    reuseTemplate,
    values,
  }
}

export function releaseModifiers(release, family, modifiers) {
  const limits = release.spellGemLimits[family]
  return modifiers.flatMap((modifier) => {
    if (modifier.layer !== 'EXPLICIT') return [modifier]
    const [stat] = modifier.stats
    if (release.removedModifierIds.includes(modifier.id)) return []
    if (release.retiredOrdinaryByFamily?.[family]?.includes(modifier.id))
      return [{ ...modifier, weight: 0, tags: [...modifier.tags, 'retired_1_0'] }]
    const known = release.confirmedRanges[family]?.[stat.id]
    const range = release.jewelRanges[modifier.id] ??
      (modifier.weight > 0 && known && stat.min === known[0][0] && stat.max === known[0][1] ? known[1] : null)
    if (range) {
      assert.equal(modifier.stats.length, 1, modifier.id)
      return [{
        ...modifier,
        text: modifier.text.replace(/\(\d+—\d+\)/, `(${range.join('—')})`),
        stats: [{ ...stat, min: range[0], max: range[1] }],
        sourceUrl: release.source,
      }]
    }
    // The release changes most Jewel ranges without enumerating which old values survive.
    if (family === 'jewels' && modifier.weight > 0) return []
    if (modifier.weight > 0 && modifier.stats.some(({ id }) => release.pendingOrdinaryStats[family]?.includes(id))) return []
    if (!limits || modifier.affixType !== 'SUFFIX' || modifier.weight === 0 ||
        !stat.id.endsWith('spell_skill_gem_level_+')) return [modifier]
    const max = stat.id === 'spell_skill_gem_level_+' ? limits.all : limits.specific
    if (max === undefined) return [modifier]
    if (stat.min > max) return []
    return [{ ...modifier, affixType: 'PREFIX', sourceUrl: release.source }]
  })
}

export function releaseReplacement(previous, change, sourceUrl) {
  const { id, stats, tags, templates, familyIds = previous.familyIds } = change
  assert.notEqual(id, previous.id)
  const values = stats.map(({ min, max }) => {
    assert(Number.isSafeInteger(min) && Number.isSafeInteger(max) && min <= max, id)
    return min === max ? String(min) : `(${min}—${max})`
  })
  assert.equal(Object.keys(templates).length, 8, id)
  for (const template of Object.values(templates))
    assert.deepEqual([...template.matchAll(/\{v(\d+)\}/g)].map((m) => +m[1]).sort(), values.map((_, i) => i), id)
  const text = templates.en.replace(/\{v(\d+)\}/g, (_, i) => values[i])
  return {
    definition: { ...previous, id, familyIds, text, stats, tags, sourceUrl },
    templates,
    values,
  }
}

export function replaceRuneNumber(text, { previous, current }) {
  const pattern = new RegExp(`(?<!\\d)${previous}(?!\\d)`)
  assert.match(text, pattern)
  return text.replace(pattern, String(current))
}

export function releaseAugmentText(release, augments, templates) {
  const replacements = new Map()
  for (const [id, classes] of Object.entries(release.runeEffectText ?? {})) {
    const augment = augments.find((row) => row.id === id)
    assert(augment, `Unknown augment: ${id}`)
    const changes = []
    for (const [itemClass, translations] of Object.entries(classes)) {
      const row = templates[id].ordinary.find((row) => row.classes.includes(itemClass))
      assert.deepEqual(row?.classes, [itemClass], `${id}:${itemClass}`)
      assert.deepEqual(Object.keys(translations).sort(), Object.keys(row.locales).sort(), id)
      for (const [locale, current] of Object.entries(translations)) {
        const effects = augment.effects[itemClass]
        const previous = effects[locale] ?? row.locales[locale].map(
          ({ template, values }) => template.replace(/\{v(\d+)\}/g, (_, i) => values[i]),
        ).join('\n')
        changes.push({ itemClass, locale, previous, current })
        if (Object.hasOwn(effects, locale)) {
          effects[locale] = current
          augment.sources[itemClass][locale] = release.source
        }
        // Spend thresholds are part of the sentence, outside the scalable effect values.
        row.locales[locale] = [{ template: current, values: [] }]
      }
    }
    replacements.set(id, changes)
  }
  for (const [id, change] of Object.entries(release.runeNumbers)) {
    const augment = augments.find((row) => row.id === id)
    assert(augment, `Unknown augment: ${id}`)
    for (const itemClass of change.classes) {
      for (const [locale, text] of Object.entries(augment.effects[itemClass])) {
        augment.effects[itemClass][locale] = replaceRuneNumber(text, change)
      }
    }
    for (const row of templates[id].ordinary.filter((row) =>
      row.classes.some((itemClass) => change.classes.includes(itemClass)))) {
      assert(row.classes.every((itemClass) => change.classes.includes(itemClass)))
      for (const effects of Object.values(row.locales)) {
        const [effect] = effects
        assert.deepEqual(effect.values, [String(change.previous)])
        effect.values = [String(change.current)]
      }
    }
    if (change.selectable) {
      augment.selectionEnabled = true
      augment.selectionClasses = change.classes
    }
  }
  for (const id of [...release.pendingRuneIds, ...release.retiredAugments]) {
    const augment = augments.find((row) => row.id === id)
    assert(augment, `Unknown augment: ${id}`)
    if (!release.runeNumbers[id]?.selectable) augment.selectionEnabled = false
  }
  return replacements
}

export function releasePoolMetadata(document) {
  for (const [side, key] of [['PREFIX', 'prefix'], ['SUFFIX', 'suffix']]) {
    const options = document.modifiers.filter((modifier) => modifier.affixType === side)
    document.metadata[key + 'Count'] = options.length
    document.metadata[key + 'Weight'] = options.reduce((total, modifier) => total + modifier.weight, 0)
  }
}

// The patch describes some weapon damage adjustments without giving their new range.
// Match translated property rows by the canonical order; omit a row if its value is unknown.
export function releaseBaseDisplay(display, change, canonical) {
  if (!change) return display
  const next = { ...display }
  if (change.name) next.name = change.name
  if (change.requiredLevel !== undefined) {
    next.requiredLevel = change.requiredLevel
    if (next.requirements) next.requirements = Object.fromEntries(
      Object.entries(next.requirements).map(([locale, requirement]) => [
        locale, requirement.replace(/\d+/, String(change.requiredLevel)),
      ]),
    )
  }
  const fields = [
    ['Attacks per Second:', 'attacksPerSecond', change.attacksPerSecond],
    ['Critical Hit Chance:', 'criticalHitChance', change.criticalHitChance],
    ['Reload Time:', 'reloadTime', change.reloadSeconds],
    ['Physical Damage:', 'physicalDamage', change.baseDamage],
    ['Fire Damage:', 'fireDamage', change.fireDamage],
  ].filter(([, , value]) => value !== undefined)
  if (!fields.length) return next
  const patches = new Map()
  for (const [label, key, value] of fields) {
    if (value === null) delete next[key]
    else next[key] = key === 'physicalDamage' ? `${value.min}-${value.max}` : value
    const index = canonical?.findIndex((line) => line.startsWith(label)) ?? -1
    if (index >= 0) patches.set(index, value)
  }
  if (!next.sourceProperties) return next
  next.sourceProperties = Object.fromEntries(
    Object.entries(next.sourceProperties).map(([locale, lines]) => [
      locale,
      !canonical || lines.length !== canonical.length ? [] : lines.flatMap((line, index) => {
        if (!patches.has(index)) return [line]
        const value = patches.get(index)
        if (value === null) return []
        return [line.replace(/\d+(?:[.,]\d+)?(?:\s*[-–—]\s*\d+)?/, typeof value === 'number'
          ? String(value) : `${value.min}-${value.max}`)]
      }),
    ]),
  )
  return next
}

// Each change refers to the anchor class of an identical localized effect group.
// Never infer a second effect, a drop weight or a new socket type from the name.
export function applySocketReview(release, augments, templates) {
  const extra = ['One Hand Swords', 'Two Hand Swords', 'Daggers', 'Traps']
  const previous = {}
  const render = effects => effects.map(({ template, values }) =>
    template.replace(/\{v(\d+)\}/g, (_, i) => values[i])).join('\n')
  const adjust = (row, [before, after]) => {
    for (const effects of Object.values(row.locales)) {
      assert.equal(effects.length, 1)
      const [effect] = effects
      assert.equal(effect.values.length, 1)
      assert.equal(Number(effect.values[0]), before)
      effect.values[0] = replaceRuneNumber(effect.values[0], { previous: before, current: after })
    }
  }
  for (const [id, evidence] of Object.entries(release.socketReview)) {
    const item = augments.find(a => a.id === id)
    if (evidence.previousUrl) {
      assert.equal(item.sourceUrl, evidence.previousUrl, id)
      assert.equal(evidence.exchangeCode, 'rune-of-acrobatics')
      for (const locale of Object.keys(item.names)) item.names[locale] = evidence.names[locale]
      item.sourceUrl = evidence.url
    }
    assert(item && evidence.url === item.sourceUrl && /^[a-f0-9]{64}$/.test(evidence.sha256), id)
    if (!evidence.verified) {
      assert(release.pendingRuneIds.includes(id), id)
      continue
    }
    const data = templates[id]
    if (evidence.changes || evidence.localizedGroups) previous[id] = structuredClone(data)
    if (evidence.localizedGroups) {
      assert.equal(evidence.localeHashes.en, evidence.sha256, id)
      for (const kind of ['ordinary', 'bonded']) {
        for (const [anchor, effects] of Object.entries(evidence.localizedGroups)) {
          let group = data[kind].find(row => row.classes.includes(anchor))
          if (!group) {
            assert.equal(anchor, 'Sceptres', id)
            group = { classes: [anchor], locales: {} }
            data[kind].push(group)
          }
          const locales = effects[kind]
          assert.deepEqual(Object.keys(locales).sort(), Object.keys(evidence.localeHashes).sort(), id)
          for (const [locale, lines] of Object.entries(locales)) {
            assert.match(evidence.localeHashes[locale], /^[a-f0-9]{64}$/, id)
            assert(lines.length && lines.every(line => line.template.trim() &&
              !render([line]).includes('undefined')), id)
          }
          group.locales = structuredClone(locales)
        }
        assert.equal(data[kind].length, Object.keys(evidence.localizedGroups).length, id)
      }
    }
    if (evidence.changes?.Wands) {
      const shared = data.ordinary.find(row => row.classes.includes('Wands') && row.classes.includes('Bows'))
      if (shared) {
        const caster = ['Wands', 'Staves']
        shared.classes = shared.classes.filter(c => !caster.includes(c))
        data.ordinary.push({ ...structuredClone(shared), classes: caster })
      }
    }
    for (const [anchor, pair] of Object.entries(evidence.changes ?? {}))
      adjust(data.ordinary.find(row => row.classes.includes(anchor)), pair)
    for (const [anchor, change] of Object.entries(evidence.bondedFrom ?? {})) {
      const donor = templates[change.id].bonded.find(row => row.classes.includes(anchor))
      const row = data.bonded.find(row => row.classes.includes(anchor))
      assert.deepEqual(row.classes, donor.classes)
      row.locales = structuredClone(donor.locales)
      adjust(row, [change.previous, change.current])
    }
    for (const [group, field] of [['ordinary', 'socketable'], ['bonded', 'bonded']]) {
      if (!evidence[field]) continue
      const row = data[group].find(row => row.classes.includes('Bows'))
      assert.equal(render(row.locales.en), evidence[field], id)
      row.classes.push(...extra)
    }
    item.selectionEnabled = true
    delete item.selectionClasses
    if (evidence.verifiedGroups) item.selectionClasses = evidence.verifiedGroups.flatMap(anchor =>
      data.ordinary.find(row => row.classes.includes(anchor)).classes)
    for (const row of data.ordinary) {
      for (const target of row.classes) {
        const original = item.effects[target]
        const pair = evidence.changes?.[row.classes[0]]
        const locales = Object.keys(original ?? Object.values(item.effects)[0])
        item.effects[target] = Object.fromEntries(locales.map(locale => {
          if (!original || id !== 'Warding_Rune_of_Equinox') return [locale, render(row.locales[locale])]
          return [locale, pair ? replaceRuneNumber(original[locale], {
            previous: pair[0], current: pair[1],
          }) : original[locale]]
        }))
        item.sources[target] = Object.fromEntries(locales.map(l => [l, evidence.url]))
      }
    }
  }
  return previous
}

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
