package com.poe2craft.craftingsupport.goal.domain;

import com.poe2craft.shared.item.ModifierDefinition;
import java.util.*;

/**
 * 목표가 실제 카탈로그의 명시 옵션 범위에 속하는지 보수적으로 판정한다.
 *
 * <p>기존 계약: Conservative catalog proof, not a count of filter entries or a reachability claim.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code ExplicitGoalScope()}: 외부 인스턴스 생성이 필요 없는 유틸리티 생성자다.
 *   <li>{@code minimumModifiers(goal, catalog)}: 최소값·옵션목록 처리에서 {@code goal.groups}, {@code
 *       TRUE.equals}을(를) 사용한다. 입력: {@code goal}(목표), {@code catalog}(카탈로그). 반환: {@code int}.
 * </ul>
 */
public final class ExplicitGoalScope {
  private ExplicitGoalScope() {}

  public static int minimumModifiers(GoalFilter goal, GoalCatalog catalog) {
    var groups = goal.groups().stream().filter(g -> !Boolean.TRUE.equals(g.disabled())).toList();
    if (groups.size() != 1 || groups.getFirst().type() != GoalFilter.Type.AND) return 0;
    var required = new HashSet<String>();
    for (var entry : groups.getFirst().entries()) {
      if (Boolean.TRUE.equals(entry.disabled())
          || entry.range() == null
          || entry.range().min() == null
          || entry.range().min().signum() <= 0) continue;
      var stat =
          catalog.stats().stream().filter(s -> s.statId().equals(entry.statId())).findFirst();
      if (stat.isEmpty() || stat.get().kind() != GoalCatalog.Kind.EXPLICIT) continue;
      GoalCatalogIndex.mapping(stat.get()).ifPresent(m -> required.add(m.sourceStatId()));
    }
    if (required.isEmpty() || catalog.sourceModifiers().isEmpty()) return 0;
    int coverage = 0;
    var available = new HashSet<String>();
    // Include every catalog modifier, even currently ineligible ones: overestimating coverage
    // only weakens this lower bound, so it cannot falsely reject a supported target.
    for (var definition : catalog.sourceModifiers().values()) {
      if (definition.layer() != ModifierDefinition.Layer.EXPLICIT) continue;
      var covered = new HashSet<String>();
      for (var stat : definition.stats()) {
        if (required.contains(definition.goalSource(stat)))
          covered.add(definition.goalSource(stat));
        var sided = definition.sidedGoalSource(stat);
        if (required.contains(sided)) covered.add(sided);
      }
      available.addAll(covered);
      coverage = Math.max(coverage, covered.size());
    }
    if (coverage == 0 || !available.containsAll(required)) return 0;
    return (required.size() + coverage - 1) / coverage;
  }
}
