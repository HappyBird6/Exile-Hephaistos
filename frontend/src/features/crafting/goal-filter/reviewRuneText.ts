/** Offer a replacement for marked Rune effects only. Keep all other lines and their endings. */
export function reviewRuneText(text: string, renderedEffects: string[]) {
  const isEffect = (line: string) => /\s*\(rune\)\s*$/.test(line)
  const current = renderedEffects
    .flatMap((line) => line.split(/\r\n|\n|\r/))
    .filter(isEffect)
  const lines = text.split(/(\r\n|\n|\r)/)
  const headerEnd = lines.findIndex((line) => /^\s*-{8,}\s*$/.test(line))
  if (headerEnd < 0 || !current.length) return null
  const effects = lines.flatMap((line, index) =>
    index > headerEnd && index % 2 === 0 && isEffect(line) ? [index] : [],
  )
  if (!effects.length) return null

  const previous = effects.map((index) => lines[index]!.trim())
  const normalize = (rows: string[]) =>
    rows.map((row) => row.trim().replace(/\s+/g, ' ')).sort()
  if (
    JSON.stringify(normalize(previous)) === JSON.stringify(normalize(current))
  )
    return null

  const last = effects.at(-1)!
  const ending = lines[last + 1] ?? lines[1] ?? '\n'
  const updated = lines.slice()
  // Replace in place so protected rows can be interleaved with ordinary item text.
  for (let i = effects.length - 1; i >= 0; i--) {
    const index = effects[i]!
    const replacement =
      index === last ? current.slice(i).join(ending) : current[i]
    if (replacement) updated[index] = replacement
    else updated.splice(index, 2)
  }
  return { previous, current, text: updated.join('') }
}
