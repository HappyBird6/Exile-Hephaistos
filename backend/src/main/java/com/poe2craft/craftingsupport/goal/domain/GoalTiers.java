package com.poe2craft.craftingsupport.goal.domain;

import com.poe2craft.shared.item.ModifierDefinition;

/** Uses reviewed modifier tiers with the goal catalog's existing source and affix matching. */
public final class GoalTiers {
  private GoalTiers() {}

  public static boolean ranked(ModifierDefinition modifier) {
    return modifier.layer() == ModifierDefinition.Layer.EXPLICIT
        && modifier.tier() > 0
        && !modifier.tags().contains("retired_1_0")
        && !modifier.tags().contains("tier_unknown")
        && !modifier.individualGoal();
  }

  public static boolean supplies(GoalCatalog.Stat stat, ModifierDefinition modifier) {
    return stat != null
        && stat.kind() == GoalCatalog.Kind.EXPLICIT
        && modifier.layer() == ModifierDefinition.Layer.EXPLICIT
        && !modifier.tags().contains("retired_1_0")
        && modifier.stats().stream()
            .anyMatch(
                range ->
                    stat.sourceStatIds().stream()
                        .anyMatch(source -> modifier.supplies(range, source)));
  }

  public static boolean matches(
      GoalCatalog.Stat stat, ModifierDefinition modifier, int minimumTier) {
    return ranked(modifier) && modifier.tier() <= minimumTier && supplies(stat, modifier);
  }
}
