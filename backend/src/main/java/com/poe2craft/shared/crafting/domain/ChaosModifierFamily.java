package com.poe2craft.shared.crafting.domain;

import com.poe2craft.shared.item.ModifierDefinition;
import java.util.Objects;

/** 반복 제작에서 옵션 선택기의 계열과 티어를 구별하는 카탈로그 기준이다. */
public final class ChaosModifierFamily {
  private ChaosModifierFamily() {}

  /** 두 정의의 슬롯, 계열, 스탯이 같을 때만 티어를 무시한다. 단일 결과는 ID가 일치해야 한다. */
  public static boolean matches(ModifierDefinition target, ModifierDefinition result) {
    if (target == null || result == null) return false;
    if (Objects.equals(target.id(), result.id())) return true;
    return rankedFamily(target)
        && rankedFamily(result)
        && target.layer() == result.layer()
        && target.affixType() == result.affixType()
        && target.familyIds().equals(result.familyIds())
        && target.stats().stream()
            .map(ModifierDefinition.StatRange::id)
            .sorted()
            .toList()
            .equals(
                result.stats().stream().map(ModifierDefinition.StatRange::id).sorted().toList());
  }

  /** 티어 순서나 계열을 확인할 수 없는 정의는 개별 결과로만 취급한다. */
  private static boolean rankedFamily(ModifierDefinition d) {
    return d.tier() > 0
        && !d.familyIds().isEmpty()
        && !d.stats().isEmpty()
        && !d.tags().contains("tier_unknown")
        && !d.tags().contains("reveal_only")
        && d.stats().stream()
            .noneMatch(
                s ->
                    s.id().equals("display_source_value")
                        || s.id().equals("display_condition_present"));
  }
}
