import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { cleanSource } from '../armour-source.mjs'

const fields = {
  'Attacks per Second': 'attacksPerSecond',
  'Critical Hit Chance': 'criticalHitChance',
  'Reload Time': 'reloadSeconds',
  'Physical Damage': 'baseDamage',
  'Fire Damage': 'fireDamage',
}

// PoE2DB puts the normal popup and its Type record in the same item tab.
// The tab can also contain Runeforging previews that use the same property labels.
export function readBaseCard(source, metadataId) {
  const html = source.replace(/<!--[^]*?-->|<(script|style)\b[^>]*>[^]*?<\/\1\s*>/gi, '')
  const divs = []
  let parent
  for (const match of html.matchAll(/<div\b((?:"[^"]*"|'[^']*'|[^"'<>])*)>|<\/div\s*>/gi)) {
    if (match[1] === undefined) {
      if (parent) {
        parent.end = match.index
        parent = parent.parent
      }
      continue
    }
    const attributes = match[1]
    const classes = attributes.match(/\bclass\s*=\s*(?:"([^"]*)"|'([^']*)')/i)
    const div = {
      classes: new Set((classes?.[1] ?? classes?.[2] ?? '').split(/\s+/)),
      start: match.index + match[0].length,
      end: null,
      parent,
      children: [],
    }
    parent?.children.push(div)
    divs.push(div)
    parent = div
  }
  const content = (node) => cleanSource(html.slice(node.start, node.end))
  const records = divs.filter((node) => node.classes.has('card') && node.classes.has('name-value')
    && node.children.some((child) => child.classes.has('name') && content(child) === 'Type'))
  const candidates = records.filter((node) =>
    node.children.some((child) => child.classes.has('value') && content(child) === metadataId))
  assert.equal(candidates.length, 1, `Expected one Type record for ${metadataId}`)
  let section = candidates[0].parent
  while (section && !section.classes.has('tab-pane') && !section.classes.has('page-content'))
    section = section.parent
  assert(section?.end, `Missing item section for ${metadataId}`)
  const inSection = (node) => node.start > section.start && node.end !== null && node.end < section.end
  assert.equal(records.filter(inSection).length, 1, `Ambiguous item section for ${metadataId}`)
  const popups = divs.filter((node) => inSection(node)
    && node.classes.has('newItemPopup') && node.classes.has('NormalPopup'))
  assert.equal(popups.length, 1, `Expected one normal popup for ${metadataId}`)
  const popup = popups[0]
  const properties = {}
  for (const node of divs) {
    if (node.start <= popup.start || node.end === null || node.end >= popup.end) continue
    if (node.classes.has('requirements')) {
      const level = content(node).match(/\bLevel (\d+)/)
      if (level) properties.requiredLevel = Number(level[1])
    }
    if (!node.classes.has('property')) continue
    const [label, value] = content(node).split(/:\s+/, 2)
    if (!Object.hasOwn(fields, label)) continue
    const key = fields[label]
    assert(!Object.hasOwn(properties, key), `Duplicate ${label} for ${metadataId}`)
    const range = value?.match(/^(\d+(?:\.\d+)?)[-–—](\d+(?:\.\d+)?)$/)
    const scalar = value?.match(/^(\d+(?:\.\d+)?)%?$/)
    const damage = key === 'baseDamage' || key === 'fireDamage'
    assert(damage ? range : scalar, `Invalid ${label} for ${metadataId}`)
    properties[key] = damage
      ? { min: Number(range[1]), max: Number(range[2]) }
      : Number(scalar[1])
  }
  return properties
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const [file, metadataId, ...extra] = process.argv.slice(2)
  assert(file && metadataId && extra.length === 0, 'Use <item-page.html> <metadata-id>')
  console.log(JSON.stringify(readBaseCard(readFileSync(file, 'utf8'), metadataId), null, 2))
}
