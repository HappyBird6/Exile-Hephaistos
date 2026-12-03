package com.poe2craft.shared.crafting.domain;

import static com.poe2craft.shared.crafting.domain.AutomaticCurrencyPolicy.*;
import static org.assertj.core.api.Assertions.*;

import com.poe2craft.craftingsupport.search.infrastructure.AutomaticCurrencyPolicyLoader;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 사용자가 승인한 탐색 허용 범위를 표현한다. 게임상 실행 가능성과는 별개다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code policy}: 정책 ({@code AutomaticCurrencyPolicy}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code chaosAcquisitionIsDistinctFromTargetPreparation()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다.
 *   <li>{@code approvedRosterKeepsFrozenCoverageWhenManualOnlyEnumsAreAdded()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code manualQualityEnumsUseAlreadyExcludedSupplementaryEntries()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code transmutationEnablesEquipmentRarityUpgradesAndAlchemyStaysExcluded()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code temporaryAdditionsRequirePurposeAndMatchingOmenCurrency()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code restrictionsUseAllApprovedPartsAndRejectUnreviewedParts()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code qualityExceptionDoesNotEnableCatalystsAndJewelDeferralIsNotExclusion()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class AutomaticCurrencyPolicyTest {
  final AutomaticCurrencyPolicy policy = AutomaticCurrencyPolicyLoader.load();

  @Test
  void chaosAcquisitionIsDistinctFromTargetPreparation() {
    assertThat(
            policy.evaluate(
                "CHAOS", new Context("amulets", Purpose.GOAL_ACQUISITION, WorkbenchCurrency.CHAOS)))
        .isEqualTo(Verdict.PERMITTED);
    assertThat(
            policy.evaluate(
                "CHAOS",
                new Context("amulets", Purpose.TARGET_PREPARATION, WorkbenchCurrency.CHAOS)))
        .isEqualTo(Verdict.CONDITION_NOT_MET);
  }

  @Test
  void approvedRosterKeepsFrozenCoverageWhenManualOnlyEnumsAreAdded() {
    assertThat(policy.document().entries()).hasSize(187);
    var counts = new EnumMap<Decision, Long>(Decision.class);
    for (var entry : policy.document().entries()) counts.merge(entry.decision(), 1L, Long::sum);
    assertThat(counts)
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                Decision.USE,
                33L,
                Decision.CONDITIONAL,
                21L,
                Decision.EXCLUDED,
                104L,
                Decision.DEFERRED,
                29L));
    assertThat(policy.candidates()).hasSize(54);
    assertThat(policy.candidates())
        .extracting(Entry::id)
        .contains(
            "ESSENCE_ABYSS",
            "ESSENCE_HORROR",
            "OMEN:SINISTRAL_CRYSTALLISATION",
            "OMEN:DEXTRAL_CRYSTALLISATION");
    for (var currency : WorkbenchCurrency.values()) {
      if (Set.of(
              "VAAL_ARMOURERS_INFUSER",
              "VAAL_BLACKSMITHS_INFUSER",
              "VAAL_ARCANISTS_INFUSER",
              "VAAL_CATALYSING_INFUSER",
              "PROTECTIVE_ALLOY",
              "CELESTIAL_ALLOY",
              "TRANSCENDENT_ALLOY",
              "THE_RUNEBINDERS_ALLOY",
              "THE_RUNEFATHERS_ALLOY")
          .contains(currency.name())) {
        assertThat(
                policy.evaluate(
                    currency.name(), new Context("bows", Purpose.GOAL_ACQUISITION, currency)))
            .isEqualTo(Verdict.EXCLUDED);
        assertThat(policy.candidates()).noneMatch(e -> e.id().equals(currency.name()));
        continue;
      }
      String sourceId =
          switch (currency) {
            case ARMOURERS_SCRAP -> "EXTRA:Armourers_Scrap";
            case BLACKSMITHS_WHETSTONE -> "EXTRA:Blacksmiths_Whetstone";
            case ARCANISTS_ETCHER -> "EXTRA:Arcanists_Etcher";
            default -> currency.name();
          };
      assertThat(policy.document().entries()).anyMatch(e -> e.id().equals(sourceId));
    }
    for (var omen : WorkbenchOmen.values()) {
      if (omen == WorkbenchOmen.LIGHT) {
        assertThat(
                policy.evaluate(
                    "OMEN:LIGHT",
                    new Context("amulets", Purpose.GOAL_ACQUISITION, WorkbenchCurrency.ANNULMENT)))
            .isEqualTo(Verdict.EXCLUDED);
        continue;
      }
      if (omen == WorkbenchOmen.SANCTIFICATION) {
        assertThat(
                policy.evaluate(
                    "OMEN:SANCTIFICATION",
                    new Context("amulets", Purpose.ORDINARY, WorkbenchCurrency.DIVINE)))
            .isEqualTo(Verdict.UNREVIEWED);
      } else {
        assertThat(policy.document().entries()).anyMatch(e -> e.id().equals("OMEN:" + omen.name()));
      }
    }
  }

  @Test
  void manualQualityEnumsUseAlreadyExcludedSupplementaryEntries() {
    for (var currency :
        List.of(
            WorkbenchCurrency.ARMOURERS_SCRAP,
            WorkbenchCurrency.BLACKSMITHS_WHETSTONE,
            WorkbenchCurrency.ARCANISTS_ETCHER)) {
      assertThat(policy.evaluate(currency.name(), new Context("body", Purpose.ORDINARY, currency)))
          .isEqualTo(Verdict.EXCLUDED);
      assertThat(policy.candidates()).noneMatch(e -> e.id().equals(currency.name()));
    }
    assertThat(policy.candidates()).noneMatch(e -> e.id().equals("OMEN:SANCTIFICATION"));
  }

  @Test
  void transmutationEnablesEquipmentRarityUpgradesAndAlchemyStaysExcluded() {
    assertThat(
            policy.evaluate(
                "TRANSMUTATION",
                new Context("amulets", Purpose.RARITY_UPGRADE, WorkbenchCurrency.TRANSMUTATION)))
        .isEqualTo(Verdict.PERMITTED);
    assertThat(
            policy.evaluate(
                "TRANSMUTATION",
                new Context("amulets", Purpose.ORDINARY, WorkbenchCurrency.TRANSMUTATION)))
        .isEqualTo(Verdict.CONDITION_NOT_MET);
    assertThat(
            policy.evaluate(
                "TRANSMUTATION",
                new Context("rings", Purpose.RARITY_UPGRADE, WorkbenchCurrency.TRANSMUTATION)))
        .isEqualTo(Verdict.PERMITTED);
    for (var id : List.of("ALCHEMY", "GREATER_TRANSMUTATION", "PERFECT_TRANSMUTATION"))
      assertThat(policy.evaluate(id, new Context("amulets", Purpose.RARITY_UPGRADE, null)))
          .isEqualTo(Verdict.EXCLUDED);
  }

  @Test
  void temporaryAdditionsRequirePurposeAndMatchingOmenCurrency() {
    var ordinary = new Context("amulets", Purpose.ORDINARY, WorkbenchCurrency.EXALTED);
    var exalt =
        new Context("amulets", Purpose.TEMPORARY_AFFIX_FOR_REMOVAL, WorkbenchCurrency.EXALTED);
    var regal =
        new Context("amulets", Purpose.TEMPORARY_AFFIX_FOR_REMOVAL, WorkbenchCurrency.REGAL);
    for (var id : List.of("REGAL", "EXALTED")) {
      assertThat(policy.evaluate(id, ordinary)).isEqualTo(Verdict.CONDITION_NOT_MET);
      assertThat(policy.evaluate(id, exalt)).isEqualTo(Verdict.PERMITTED);
    }
    assertThat(policy.evaluate("OMEN:SINISTRAL_CORONATION", exalt))
        .isEqualTo(Verdict.CONDITION_NOT_MET);
    assertThat(policy.evaluate("OMEN:SINISTRAL_CORONATION", regal)).isEqualTo(Verdict.PERMITTED);
    assertThat(policy.evaluate("OMEN:DEXTRAL_EXALTATION", regal))
        .isEqualTo(Verdict.CONDITION_NOT_MET);
    assertThat(policy.evaluate("OMEN:DEXTRAL_EXALTATION", exalt)).isEqualTo(Verdict.PERMITTED);
    assertThat(policy.evaluate("ANNULMENT", exalt)).isEqualTo(Verdict.CONDITION_NOT_MET);
    assertThat(policy.evaluate("OMEN:GREATER_EXALTATION", exalt)).isEqualTo(Verdict.PERMITTED);
    assertThat(policy.evaluate("OMEN:GREATER_EXALTATION", ordinary))
        .isEqualTo(Verdict.CONDITION_NOT_MET);
    assertThat(policy.evaluate("OMEN:HOMOGENISING_EXALTATION", exalt)).isEqualTo(Verdict.EXCLUDED);
  }

  @Test
  void restrictionsUseAllApprovedPartsAndRejectUnreviewedParts() {
    var allowed =
        Map.of(
            "ESSENCE_HYSTERIA", Set.of("gloves", "boots", "quivers"),
            "PRISMATIC_ALLOY", Set.of("gloves"),
            "SWIFT_ALLOY", Set.of("gloves", "rings", "shields", "bucklers", "foci"),
            "SOVEREIGN_ALLOY", Set.of("rings", "amulets", "belts"),
            "EXPANSIVE_ALLOY", Set.of("boots"),
            "CYCLONIC_ALLOY", Set.of("boots", "gloves", "helmet", "helmets"),
            "MYSTIC_ALLOY", Set.of("boots", "gloves", "helmet", "helmets", "quivers"));
    for (var entry : allowed.entrySet())
      for (var family :
          List.of(
              "gloves",
              "boots",
              "quivers",
              "rings",
              "shields",
              "bucklers",
              "foci",
              "amulets",
              "belts",
              "helmet",
              "helmets",
              "body",
              "wands",
              "unknown"))
        assertThat(policy.evaluate(entry.getKey(), new Context(family, Purpose.ORDINARY, null)))
            .as("%s on %s", entry.getKey(), family)
            .isEqualTo(
                entry.getValue().contains(family) ? Verdict.PERMITTED : Verdict.CONDITION_NOT_MET);
  }

  @Test
  void qualityExceptionDoesNotEnableCatalystsAndJewelDeferralIsNotExclusion() {
    var context = new Context("amulets", Purpose.ORDINARY, null);
    assertThat(policy.evaluate("ESSENCE_BREACH", context)).isEqualTo(Verdict.PERMITTED);
    for (var entry : policy.document().entries()) {
      if (entry.number() >= 109 && entry.number() <= 134)
        assertThat(policy.evaluate(entry.id(), context)).isEqualTo(Verdict.EXCLUDED);
      if (entry.number() >= 135 && entry.number() <= 160)
        assertThat(policy.evaluate(entry.id(), context)).isEqualTo(Verdict.DEFERRED);
    }
    assertThat(policy.evaluate("NEW_CURRENCY", context)).isEqualTo(Verdict.UNREVIEWED);
    assertThat(policy.withinExplorationBoundary(4)).isTrue();
    assertThat(policy.withinExplorationBoundary(5)).isTrue();
    assertThat(policy.withinExplorationBoundary(6)).isTrue();
    assertThat(policy.withinExplorationBoundary(7)).isFalse();
    assertThatThrownBy(() -> policy.withinExplorationBoundary(-1))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
