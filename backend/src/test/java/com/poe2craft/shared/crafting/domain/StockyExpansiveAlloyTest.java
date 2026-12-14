package com.poe2craft.shared.crafting.domain;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * StockyMitts·Expansive·합금 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code f}: f ({@code StockyCraftingFixture}).
 *   <li>{@code action}: 실행할 화폐·제작 행동 ({@code WorkbenchCurrency}).
 *   <li>{@code target}: 대상; 초기값 {@code "stocky-mitts:suffix:alloy-remnant-pickup-range"} ({@code
 *       String}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code sourcedAlloyHasSingleZeroWeightSuffixAndKeepsOrdinaryPool()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code
 *       unrelatedCrystallisationIncludingPairRemainsUnconsumedAndAllRemovalOutcomesReachable()}:
 *       이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code lowerLevelLocksFamilyAndAnyImpossibleSuffixBranchBlockWithoutPruning()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code fracturedTargetSurvivesDivineChaosAndAnnul()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class StockyExpansiveAlloyTest {
  final StockyCraftingFixture f = new StockyCraftingFixture();
  final WorkbenchCurrency action = WorkbenchCurrency.EXPANSIVE_ALLOY;
  final String target = "stocky-mitts:suffix:alloy-remnant-pickup-range";

  @Test
  void sourcedAlloyHasSingleZeroWeightSuffixAndKeepsOrdinaryPool() throws Exception {
    var d = f.catalog.find(target).orElseThrow();
    assertThat(d.affixType()).isEqualTo(ModifierDefinition.AffixType.SUFFIX);
    assertThat(d.requiredItemLevel()).isEqualTo(25);
    assertThat(d.weight()).isZero();
    assertThat(d.familyIds()).containsExactly("RemnantPickupRadius");
    assertThat(d.stats())
        .containsExactly(new ModifierDefinition.StatRange("remnant_pickup_range_+%", 35, 50));
    assertThat(action.isAlloy()).isTrue();
    assertThat(action.replacementEssenceModifiers()).isEmpty();
    try (var raw = getClass().getResourceAsStream("/catalog/stocky-mitts/scalar-alloys.raw.json")) {
      var proof = new com.fasterxml.jackson.databind.ObjectMapper().readTree(raw).get(0);
      assertThat(proof.path("row").path("Code").asText()).isEqualTo("AlloyRemnantPickupRange1");
      assertThat(proof.path("row").path("IsAlloy").asBoolean()).isTrue();
      assertThat(proof.path("row").path("reqlvl").asInt()).isEqualTo(20);
    }
    assertThat(f.catalog.modifiers()).hasSize(204);
    assertThat(f.catalog.modifiers().values().stream().filter(m -> m.weight() > 0)).hasSize(182);
    assertThat(f.catalog.metadata().prefixWeight()).isEqualTo(63700);
    assertThat(f.catalog.metadata().suffixWeight()).isEqualTo(84500);
    assertThat(f.catalog.compatibleSnapshotIds()).hasSize(6);
  }

  @Test
  void unrelatedCrystallisationIncludingPairRemainsUnconsumedAndAllRemovalOutcomesReachable() {
    var before = f.rare(25, "", "stocky-mitts:prefix:sanguine", "stocky-mitts:suffix:of-the-brute");
    var omens =
        Set.of(
            WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id(),
            WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id(),
            WorkbenchOmen.BLESSED.id());
    var values = new HashSet<Long>();
    var removed = new HashSet<String>();
    for (int i = 0; i < 200; i++) {
      var r = f.simulator.apply(before, action, omens, new Random(i * 104729L));
      assertThat(r.applied()).isTrue();
      assertThat(r.consumedOmens()).isEmpty();
      assertThat(r.remainingOmens()).containsExactlyInAnyOrderElementsOf(omens);
      assertThat(r.events()).hasSize(2);
      assertThat(r.events().getFirst().selectionProbability()).isEqualTo(.5);
      assertThat(r.events().getLast().selectionProbability()).isEqualTo(1);
      assertThat(r.events().getLast().modifierId()).isEqualTo(target);
      values.add(r.events().getLast().values().get("remnant_pickup_range_+%"));
      removed.add(r.events().getFirst().modifierId());
      assertThat(r.assumptions())
          .extracting(WorkbenchSimulator.Assumption::id)
          .containsExactly("uniform-removal-v1", "assumed-source-integer-roll-v1");
      assertThat(r.assumptions().getLast().n()).isEqualTo(16);
      assertThat(r.assumptions().getLast().reason()).contains("UNVERIFIED");
      assertThat(new ItemStateValidator(f.catalog).validate(r.state())).isEmpty();
    }
    assertThat(values)
        .containsExactlyInAnyOrder(
            35L, 36L, 37L, 38L, 39L, 40L, 41L, 42L, 43L, 44L, 45L, 46L, 47L, 48L, 49L, 50L);
    assertThat(removed).hasSize(2);
  }

  @Test
  void lowerLevelLocksFamilyAndAnyImpossibleSuffixBranchBlockWithoutPruning() {
    for (var before :
        List.of(
            f.root,
            f.rare(24, "", "stocky-mitts:prefix:sanguine"),
            f.rare(20, "", "stocky-mitts:prefix:sanguine"),
            f.rare(82, target, target),
            f.rare(82, "", target, "stocky-mitts:suffix:of-the-brute"))) {
      var r = f.simulator.apply(before, action, Set.of(), new Random());
      assertThat(r.applied()).isFalse();
      assertThat(r.state()).isEqualTo(before);
      assertThat(r.events()).isEmpty();
    }
    // Fixed-side alloy must remove from its own side when that side is full.
    var full =
        f.rare(
            82,
            "",
            "stocky-mitts:prefix:sanguine",
            "stocky-mitts:suffix:of-the-penguin",
            "stocky-mitts:suffix:of-the-salamander",
            "stocky-mitts:suffix:of-the-brute");
    var result = f.simulator.apply(full, action, Set.of(), new Random(1));
    assertThat(result.applied()).isTrue();
    assertThat(result.events()).hasSize(2);
    var removal = result.events().getFirst();
    assertThat(f.catalog.find(removal.modifierId()).orElseThrow().affixType())
        .isEqualTo(f.catalog.find(target).orElseThrow().affixType());
    assertThat(removal.selectionProbability()).isEqualTo(1.0 / 3);
    assertThat(result.events().getLast().modifierId()).isEqualTo(target);
    assertThat(f.simulator.apply(f.rare(25, "", target), action, Set.of(), new Random()).applied())
        .isFalse();
  }

  @Test
  void fracturedTargetSurvivesDivineChaosAndAnnul() {
    var before =
        f.rare(
            82,
            target,
            target,
            "stocky-mitts:prefix:sanguine",
            "stocky-mitts:suffix:of-the-brute",
            "stocky-mitts:suffix:of-the-penguin");
    var fixed =
        before.explicits().stream().filter(ModifierInstance::fractured).findFirst().orElseThrow();
    for (var currency :
        List.of(WorkbenchCurrency.DIVINE, WorkbenchCurrency.CHAOS, WorkbenchCurrency.ANNULMENT)) {
      var r = f.simulator.apply(before, currency, Set.of(), new Random(3));
      assertThat(r.applied()).isTrue();
      assertThat(r.state().explicits()).contains(fixed);
      if (currency == WorkbenchCurrency.CHAOS)
        assertThat(f.catalog.find(r.events().getLast().modifierId()).orElseThrow().weight())
            .isPositive();
    }
  }
}
