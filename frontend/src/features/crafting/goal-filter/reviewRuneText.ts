import type { Item } from '../itemModels'

const runeMarker = /\s*\(rune\)\s*$/
const withoutMarker = (line: string) => line.replace(runeMarker, '')

/** Refresh installed Rune rows without changing unidentified effects or original line endings. */
export function reviewRuneText(
  parsed: Pick<Item, 'text' | 'modifiers'>,
  installedEffects: string[],
  observedEffects: string[],
) {
  const current = installedEffects
    .flatMap((line) => line.split(/\r\n|\n|\r/))
    .map((line) => `${line} (rune)`)
  const lines = parsed.text.originalText.split(/(\r\n|\n|\r)/)
  const effects = parsed.modifiers
    .filter((modifier) => modifier.type === 'RUNE')
    .sort((a, b) => a.source.number - b.source.number)
  if (!effects.length || !current.length) return null
  if (
    effects.some(({ source }) => lines[(source.number - 1) * 2] !== source.raw)
  )
    return null

  const normalize = (row: string) =>
    withoutMarker(row).trim().replace(/\s+/g, ' ')
  for (const observation of observedEffects) {
    // Rune name properties are parsed separately and can never be replacement targets.
    if (observation.trimStart().startsWith('Rune:')) continue
    const rows = observation.split(/\r\n|\n|\r/)
    const observedRow = rows.at(-1)!
    const header = rows.slice(0, -1).join('\n')
    // Prefer the exact saved text when several rows have the same effect.
    const exact = effects.findIndex(
      ({ metadata, source }) =>
        (metadata?.raw ?? '') === header && source.raw === observedRow,
    )
    const match =
      exact < 0
        ? effects.findIndex(
            ({ source }) => normalize(source.raw) === normalize(observedRow),
          )
        : exact
    // Without a match it is unsafe to treat the remaining rows as installed effects.
    if (match < 0) return null
    effects.splice(match, 1)
  }
  if (!effects.length) return null
  const previous = effects.map(({ source }) => source.raw.trim())
  const remaining = current.slice()
  const changed: typeof effects = []
  for (const effect of effects) {
    const match = remaining.findIndex(
      (row) => normalize(row) === normalize(effect.source.raw),
    )
    if (match < 0) changed.push(effect)
    else remaining.splice(match, 1)
  }
  if (!changed.length && !remaining.length) return null

  const replacements = new Map<number, string[]>()
  const targets = changed.length ? changed : [effects.at(-1)!]
  for (const [i, { source, metadata }] of targets.entries()) {
    const rows =
      i === targets.length - 1 ? remaining.slice(i) : remaining.slice(i, i + 1)
    // An existing Rune header still marks these rows, including any new rows in the same block.
    const formatted =
      metadata && !runeMarker.test(source.raw) ? rows.map(withoutMarker) : rows
    replacements.set(
      source.number,
      changed.length ? formatted : [source.raw, ...formatted],
    )
  }
  const retainedHeaders = new Set(
    parsed.modifiers
      .filter(({ source }) => replacements.get(source.number)?.length !== 0)
      .map(({ metadata }) => metadata?.number),
  )
  for (const { metadata } of effects) {
    if (metadata && !retainedHeaders.has(metadata.number))
      replacements.set(metadata.number, [])
  }

  const updated = lines.slice()
  for (const [number, rows] of [...replacements].sort(([a], [b]) => b - a)) {
    const index = (number - 1) * 2
    if (rows.length)
      updated[index] = rows.join(lines[index + 1] ?? lines[1] ?? '\n')
    else updated.splice(index, 2)
  }
  return { previous, current, text: updated.join('') }
}
