package com.poe2craft.craftingsupport.recommendation.domain;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.domain.StateBucket;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.SolarAmulet;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 옵션 계열·티어 목표의 현재 달성과 추가 가능성을 판정한다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code catalog}: 이 인스턴스가 사용하는 검증된 카탈로그 ({@code ItemCatalog}).
 *   <li>{@code goals}: 목표목록 ({@code SupportGoals}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code state(level, family, tier)}: 현재 상태 표현을 조회한다. 입력: {@code level}(레벨), {@code
 *       family}(옵션계열), {@code tier}(티어). 반환: {@code StateBucket}.
 *   <li>{@code c(family, tier)}: c 처리에서 {@code SupportGoals.Condition}을(를) 사용한다. 입력: {@code
 *       family}(옵션계열), {@code tier}(티어). 반환: {@code SupportGoals.Condition}.
 *   <li>{@code skillFamilyPublishesAllEffectAlternativesAndCountsAnyVariantOnce()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code tierTwoOrBetterMeansTierOneAndTwoButNotThree()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다.
 *   <li>{@code requiredAndCandidatesUseDistinctFamiliesAndTheirOwnThresholds()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code duplicatesAcrossRequiredAndCandidateSetsAreInvalidRatherThanCountedTwice()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code nonexistentTiersAndInvalidNAndEmptyGoalsAreRejected()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 *   <li>{@code itemLevelAndAffixCapacityCanMakeAWellFormedGoalImpossible()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code validNormalRootIsReadyAndMalformedStatesAreNotTreatedAsImpossibleGoals()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class SupportGoalsTest {
  private final ItemCatalog catalog = ItemCatalogLoader.loadDefault();
  private final SupportGoals goals = new SupportGoals(catalog);

  private StateBucket state(int level, String family, int tier) {
    var root = StateBucket.from(SolarAmulet.initial(catalog, level, 15));
    if (family == null) return root;
    var d =
        catalog.modifiers().values().stream()
            .filter(m -> m.familyIds().contains(family) && m.tier() == tier)
            .findFirst()
            .orElseThrow();
    return root.with(ItemState.Rarity.RARE, List.of(d.id()));
  }

  private SupportGoals.Condition c(String family, int tier) {
    return new SupportGoals.Condition(family, tier);
  }

  @Test
  void skillFamilyPublishesAllEffectAlternativesAndCountsAnyVariantOnce() {
    var family =
        goals.families().stream()
            .filter(f -> f.id().equals("IncreaseSocketedGemLevel"))
            .findFirst()
            .orElseThrow();
    assertThat(family.tiers()).hasSize(15);
    assertThat(family.effectExamples()).hasSize(5);
    assertThat(family.effectExamples()).anyMatch(s -> s.contains("Melee"));
    assertThat(family.effectExamples()).anyMatch(s -> s.contains("Projectile"));
    assertThat(family.effectExamples()).anyMatch(s -> s.contains("Minion"));
    assertThat(family.effectExamples()).anyMatch(s -> s.contains("Spell"));
    assertThat(family.effectExamples()).anyMatch(s -> s.contains("Trap"));
    var goal = new SupportGoals.Goal(List.of(c(family.id(), 2)), List.of(), 0);
    for (var d : catalog.modifiers().values()) {
      if (!d.familyIds().contains(family.id())) continue;
      var root = state(82, null, 0).with(ItemState.Rarity.RARE, List.of(d.id()));
      var assessment = goals.assess(root, goal);
      assertThat(assessment.achieved()).as(d.text()).isEqualTo(d.tier() <= 2);
      assertThat(assessment.requiredMatched()).isEqualTo(d.tier() <= 2 ? 1 : 0);
    }
  }

  @Test
  void tierTwoOrBetterMeansTierOneAndTwoButNotThree() {
    var goal = new SupportGoals.Goal(List.of(c("IncreasedLife", 2)), List.of(), 0);
    assertThat(goals.assess(state(82, "IncreasedLife", 1), goal).achieved()).isTrue();
    assertThat(goals.assess(state(82, "IncreasedLife", 2), goal).achieved()).isTrue();
    var low = goals.assess(state(82, "IncreasedLife", 3), goal);
    assertThat(low.achieved()).isFalse();
    assertThat(low.status()).isEqualTo("IMPOSSIBLE");
  }

  @Test
  void requiredAndCandidatesUseDistinctFamiliesAndTheirOwnThresholds() {
    var goal =
        new SupportGoals.Goal(
            List.of(c("IncreasedLife", 2)),
            List.of(c("BaseSpirit", 2), c("IncreasedCastSpeed", 1)),
            1);
    var root = state(82, "IncreasedLife", 2);
    var spirit =
        catalog.modifiers().values().stream()
            .filter(d -> d.familyIds().contains("BaseSpirit") && d.tier() == 2)
            .findFirst()
            .orElseThrow();
    var ids = new ArrayList<>(root.modifierIds());
    ids.add(spirit.id());
    var r = goals.assess(root.with(ItemState.Rarity.RARE, ids), goal);
    assertThat(r.achieved()).isTrue();
    assertThat(r.requiredMatched()).isEqualTo(1);
    assertThat(r.candidatesMatched()).isEqualTo(1);
    assertThat(goals.assess(state(82, "BaseSpirit", 2), goal).achieved()).isFalse();
  }

  @Test
  void duplicatesAcrossRequiredAndCandidateSetsAreInvalidRatherThanCountedTwice() {
    var r =
        goals.assess(
            state(82, null, 0),
            new SupportGoals.Goal(
                List.of(c("IncreasedLife", 2)), List.of(c("IncreasedLife", 3)), 1));
    assertThat(r.status()).isEqualTo("INVALID_GOAL");
    assertThat(r.issues()).anyMatch(s -> s.contains("once"));
  }

  @Test
  void nonexistentTiersAndInvalidNAndEmptyGoalsAreRejected() {
    var state = state(82, null, 0);
    assertThat(
            goals
                .assess(state, new SupportGoals.Goal(List.of(c("IncreasedLife", 90)), List.of(), 0))
                .valid())
        .isFalse();
    assertThat(
            goals
                .assess(state, new SupportGoals.Goal(List.of(), List.of(c("IncreasedLife", 2)), 2))
                .valid())
        .isFalse();
    assertThat(goals.assess(state, new SupportGoals.Goal(List.of(), List.of(), 0)).valid())
        .isFalse();
  }

  @Test
  void itemLevelAndAffixCapacityCanMakeAWellFormedGoalImpossible() {
    var goal = new SupportGoals.Goal(List.of(c("IncreasedLife", 1)), List.of(), 0);
    assertThat(goals.assess(state(50, null, 0), goal).status()).isEqualTo("IMPOSSIBLE");
    var prefixes =
        goals.families().stream()
            .filter(f -> f.affix() == ModifierDefinition.AffixType.PREFIX)
            .limit(4)
            .map(f -> c(f.id(), f.tiers().getLast().tier()))
            .toList();
    assertThat(
            goals
                .assess(state(82, null, 0), new SupportGoals.Goal(prefixes, List.of(), 0))
                .status())
        .isEqualTo("IMPOSSIBLE");
  }

  @Test
  void validNormalRootIsReadyAndMalformedStatesAreNotTreatedAsImpossibleGoals() {
    assertThat(
            goals
                .assess(
                    state(82, null, 0),
                    new SupportGoals.Goal(List.of(c("IncreasedLife", 2)), List.of(), 0))
                .status())
        .isEqualTo("READY");
    var invalid = state(82, null, 0).with(ItemState.Rarity.NORMAL, List.of("unknown"));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> goals.assess(invalid, new SupportGoals.Goal(List.of(), List.of(), 0)));
  }
}
