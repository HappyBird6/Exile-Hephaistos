package com.poe2craft.shared.crafting.domain;

import com.poe2craft.shared.item.AugmentCraftingRules;
import com.poe2craft.shared.item.BaseRegistry;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierInstance;

/**
 * 출처로 검증된 품질 상한을 계산한다. 실제 품질과 표시 계산은 별도다.
 *
 * <p>기존 계약: Source-verified maximum only; applied quality and derived display use separate item
 * models.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code VERSION}: 버전; 초기값 {@code "quality-limit-v1"} ({@code String}).
 *   <li>{@code BREACH_ID}: 식별자; 초기값 {@code "amulet:prefix:essence-maximum-quality"} ({@code
 *       String}).
 *   <li>{@code STAT_ID}: 식별자; 초기값 {@code "local_maximum_quality_+"} ({@code String}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code QualityLimitRules()}: 외부 인스턴스 생성이 필요 없는 유틸리티 생성자다.
 *   <li>{@code describe(state, catalog)}: describe 처리에서 {@code BaseRegistry.qualityLimit}, {@code
 *       state.baseItemId}을(를) 사용한다. 입력: {@code state}(상태), {@code catalog}(카탈로그). 반환: {@code
 *       Limit}. 사용하는 예외: {@code IllegalArgumentException}.
 * </ul>
 *
 * <p>중첩 타입:
 *
 * <ul>
 *   <li>{@code Limit}: {@code QualityLimitRules}에서 사용하는 한도의 불변 값이다.
 * </ul>
 */
public final class QualityLimitRules {
  public static final int HARD_CAP = ItemState.MAXIMUM_QUALITY;
  public static final String VERSION = "quality-limit-v1";
  public static final String BREACH_ID = "amulet:prefix:essence-maximum-quality";
  public static final String STAT_ID = "local_maximum_quality_+";

  private QualityLimitRules() {}

  /** 실제 명시 옵션에 최대 품질을 20% 올리는 균열 접두가 있는지 확인한다. */
  public static boolean hasBreach(ItemState state) {
    return state.explicits().stream().anyMatch(modifier -> BREACH_ID.equals(modifier.modifierId()));
  }

  public static Limit describe(ItemState state, ItemCatalog catalog) {
    if (state == null || !new ItemStateValidator(catalog).validate(state).isEmpty())
      throw new IllegalArgumentException("Unsupported state for quality limit");
    if (!BaseRegistry.qualityLimit(state.baseItemId())) return null;
    return new Limit(VERSION, maximum(state));
  }

  /** 카탈로그로 검증된 상태의 실제 품질 상한. 증강물의 절대 상한은 20을 뺀 보너스로 계산한다. */
  public static int maximum(ItemState state) {
    long cap = 20L + Math.max(0, AugmentCraftingRules.maximumQuality(state) - 20);
    for (var modifier : state.implicits()) cap += modifier.values().getOrDefault(STAT_ID, 0L);
    for (var modifier : state.explicits()) cap += modifier.values().getOrDefault(STAT_ID, 0L);
    if (state.qualityInfused()) cap += QualityInfuserRules.INCREASE;
    return (int) Math.clamp(cap, 0, HARD_CAP);
  }

  /** 균열의 에센스로 생성된 교체 옵션은 생성 시점부터 분열된다. */
  public static ModifierInstance replacement(WorkbenchCurrency currency, ModifierInstance roll) {
    return currency == WorkbenchCurrency.ESSENCE_BREACH
        ? new ModifierInstance(roll.modifierId(), roll.values(), true, true)
        : roll.asCrafted();
  }

  /**
   * {@code QualityLimitRules}에서 사용하는 한도의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code ruleVersion}: 규칙·버전 ({@code String}).
   *   <li>{@code maximumQuality}: 최대값·품질 ({@code int}).
   * </ul>
   */
  public record Limit(String ruleVersion, int maximumQuality) {}
}
