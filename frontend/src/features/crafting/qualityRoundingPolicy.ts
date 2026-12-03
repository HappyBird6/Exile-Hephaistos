// User-selected simulator assumption, replaceable after game precision is verified.
// Derived stat values truncate toward zero. Original multi-stat rolls use their own law.
export function roundQualityRatio(
  numerator: bigint,
  denominator: bigint,
): number {
  if (denominator <= 0n) throw new Error('Positive denominator required')
  return Number(numerator / denominator)
}
