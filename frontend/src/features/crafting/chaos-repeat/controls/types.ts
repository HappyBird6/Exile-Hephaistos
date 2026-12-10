import { repeatContract } from '../../../../shared/contracts/public'
export const chaosRepeatCurrencyIds = [
  'Chaos_Orb',
  'Greater_Chaos_Orb',
  'Perfect_Chaos_Orb',
] as const

export type ChaosRepeatCurrencyId = (typeof chaosRepeatCurrencyIds)[number]

/** API fallback for omitted maximumUses, generated from the shared public contract. */
export const defaultChaosRepeatMaximumUses = String(repeatContract.defaultUses)

/** UI request limit from the same source as server validation. */
export const chaosRepeatMaximumUsesLimit = repeatContract.maximumUses
