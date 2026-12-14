package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.craftingsupport.search.domain.AutomaticCraftingKernel;
import com.poe2craft.craftingsupport.search.domain.AutomaticMethodGraph;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingAction;
import com.poe2craft.shared.crafting.domain.AutomaticCurrencyPolicy;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.probability.Fraction;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 자동·티어·분포 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code fixture}: 검증사례 ({@code GoalDirectedPlannerScenariosTest}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code knownPointBoundariesDoNotSplitOtherwiseIdenticalFutureBehavior()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code flatten(law)}: flatten 처리에서 {@code states.put}, {@code outcome.item}을(를) 사용한다. 입력:
 *       {@code law}(분포). 반환: {@code Map<ItemState, Fraction>}.
 *   <li>{@code groupedTierLawReconstructsEveryScalarWeightAndGoalBoundary()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code additionAndRemovalPreserveTheFullJointLawNotProductsOfUnrelatedMarginals()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code graphAndCheckpointKeepTierLawsInStateIdentity()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다.
 *   <li>{@code fracturedStartingPointSurvivesCompressedChaosAndAdditionLaws()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class AutomaticTierLawTest {
  final GoalDirectedPlannerScenariosTest fixture = new GoalDirectedPlannerScenariosTest();

  @Test
  void knownPointBoundariesDoNotSplitOtherwiseIdenticalFutureBehavior() {
    var root = fixture.lowLifeAndMinionTwo();
    var goal =
        fixture.goal(
            root,
            Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L, "minion_skill_gem_level_+", 3L));
    var kernel = fixture.kernel(root, goal);
    var original = root.explicits().getFirst();
    var life = fixture.catalog.find(original.modifierId()).orElseThrow();
    var range = life.stats().getFirst();
    var differentRoll =
        original.values().get(range.id()) == range.min() ? range.max() : range.min();
    assertThat(differentRoll).isNotEqualTo(original.values().get(range.id()));
    var otherLife =
        fixture.item(
            ItemState.Rarity.RARE,
            82,
            List.of(
                new ModifierInstance(
                    life.id(), Map.of(GoalDirectedPlannerScenariosTest.LIFE, differentRoll)),
                root.explicits().get(1)));
    assertThat(kernel.behaviorKey(root)).isEqualTo(kernel.behaviorKey(otherLife));
    var minion =
        fixture.catalog.modifiers().values().stream()
            .filter(
                d ->
                    d.stats().size() == 1
                        && d.stats().getFirst().id().equals("minion_skill_gem_level_+")
                        && d.stats().getFirst().min() == 3)
            .findFirst()
            .orElseThrow();
    var attained =
        fixture.item(
            ItemState.Rarity.RARE,
            82,
            List.of(
                root.explicits().get(0),
                new ModifierInstance(minion.id(), Map.of("minion_skill_gem_level_+", 3L))));
    assertThat(kernel.behaviorKey(root)).isNotEqualTo(kernel.behaviorKey(attained));
    // Scalar interval encoding still distinguishes the original known point.
    assertThat(kernel.rollBands(root)).doesNotContainKey("amulet:prefix:hale");
  }

  Map<ItemState, Fraction> flatten(List<AutomaticCraftingKernel.Outcome> law) {
    var result = new LinkedHashMap<ItemState, Fraction>();
    for (var outcome : law) {
      var states = new LinkedHashMap<ItemState, Fraction>();
      states.put(outcome.item(), outcome.probability());
      for (var entry : outcome.tiers().entrySet()) {
        var next = new LinkedHashMap<ItemState, Fraction>();
        for (var state : states.entrySet())
          for (var v : entry.getValue().variants()) {
            var mods =
                state.getKey().explicits().stream()
                    .map(
                        m ->
                            m.modifierId().equals(entry.getKey())
                                ? new ModifierInstance(
                                    v.modifierId(), Map.of(v.stat(), v.min()), m.fractured())
                                : m)
                    .toList();
            var i = state.getKey();
            var item =
                new ItemState(
                    i.snapshotId(),
                    i.baseItemId(),
                    i.itemLevel(),
                    i.rarity(),
                    i.implicits(),
                    mods,
                    i.conditions(),
                    i.augmentSockets(),
                    i.catalystQuality());
            next.merge(item, state.getValue().multiply(v.probability()), Fraction::add);
          }
        states = next;
      }
      states.forEach((i, p) -> result.merge(i, p, Fraction::add));
    }
    return result;
  }

  @Test
  void groupedTierLawReconstructsEveryScalarWeightAndGoalBoundary() {
    var root = fixture.item(ItemState.Rarity.RARE, 82, List.of());
    for (long minimum : List.of(1L, 100L, 120L)) {
      var goal = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, minimum));
      var kernel = fixture.kernel(root, goal);
      var action = fixture.action(WorkbenchCurrency.EXALTED);
      var scalar = kernel.expand(root, action, 5000);
      var grouped = kernel.expandDeferred(root, Map.of(), action, 5000);
      assertThat(grouped.status()).isEqualTo(AutomaticCraftingKernel.Status.COMPLETE);
      assertThat(grouped.outcomes().size()).isLessThan(scalar.outcomes().size());
      assertThat(flatten(grouped.outcomes())).isEqualTo(flatten(scalar.outcomes()));
      var evaluate = fixture.evaluation(root, goal);
      for (var outcome : grouped.outcomes())
        for (var item :
            flatten(
                    List.of(
                        new AutomaticCraftingKernel.Outcome(
                            outcome.item(), Fraction.ONE, outcome.tiers())))
                .keySet())
          assertThat(evaluate.apply(item)).isEqualTo(evaluate.apply(outcome.item()));
      System.out.println(
          "TIER_LAW|min="
              + minimum
              + "|scalar="
              + scalar.outcomes().size()
              + "|grouped="
              + grouped.outcomes().size());
    }
  }

  @Test
  void additionAndRemovalPreserveTheFullJointLawNotProductsOfUnrelatedMarginals() {
    var root = fixture.item(ItemState.Rarity.RARE, 82, List.of());
    var goal = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, 100L));
    var kernel = fixture.kernel(root, goal);
    var first =
        kernel
            .expandDeferred(root, Map.of(), fixture.action(WorkbenchCurrency.EXALTED), 5000)
            .outcomes()
            .stream()
            .filter(o -> !o.tiers().isEmpty())
            .findFirst()
            .orElseThrow();
    for (var action :
        List.of(
            new AutomaticCraftingAction(
                WorkbenchCurrency.EXALTED,
                Set.of(WorkbenchOmen.SINISTRAL_EXALTATION),
                AutomaticCurrencyPolicy.Purpose.TEMPORARY_AFFIX_FOR_REMOVAL),
            new AutomaticCraftingAction(
                WorkbenchCurrency.EXALTED,
                Set.of(WorkbenchOmen.DEXTRAL_EXALTATION),
                AutomaticCurrencyPolicy.Purpose.TEMPORARY_AFFIX_FOR_REMOVAL),
            fixture.action(WorkbenchCurrency.CHAOS))) {
      var expected = new LinkedHashMap<ItemState, Fraction>();
      for (var source :
          flatten(
                  List.of(
                      new AutomaticCraftingKernel.Outcome(
                          first.item(), Fraction.ONE, first.tiers())))
              .entrySet()) {
        var law = kernel.expand(source.getKey(), action, 5000);
        assertThat(law.status()).isEqualTo(AutomaticCraftingKernel.Status.COMPLETE);
        flatten(law.outcomes())
            .forEach(
                (item, p) -> expected.merge(item, p.multiply(source.getValue()), Fraction::add));
      }
      var grouped = kernel.expandDeferred(first.item(), first.tiers(), action, 5000);
      assertThat(flatten(grouped.outcomes())).isEqualTo(expected);
    }
  }

  @Test
  void graphAndCheckpointKeepTierLawsInStateIdentity() {
    var root = fixture.item(ItemState.Rarity.NORMAL, 82, List.of());
    var goal = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L));
    try (var graph = fixture.graph(root, goal)) {
      fixture.exhaust(graph);
      assertThat(graph.finished()).isTrue();
      assertThat(graph.nodes()).anyMatch(n -> !n.tiers().isEmpty());
      var saved = graph.checkpoint(goal.toString());
      assertThat(saved.nodes()).anyMatch(n -> !n.tiers().isEmpty());
      try (var restored =
          AutomaticMethodGraph.restore(
              saved,
              goal.toString(),
              fixture.policy,
              fixture.kernel(root, goal),
              fixture.evaluation(root, goal))) {
        assertThat(restored.nodes()).isEqualTo(graph.nodes());
        assertThat(restored.methods()).isEqualTo(graph.methods());
      }
      System.out.println(
          "TIER_GRAPH|nodes="
              + graph.nodes().size()
              + "|laws="
              + graph.nodes().stream().filter(n -> !n.tiers().isEmpty()).count());
    }
  }

  @Test
  void fracturedStartingPointSurvivesCompressedChaosAndAdditionLaws() {
    var original = fixture.lowLifeAndMinionTwo();
    var first = original.explicits().getFirst();
    var locked = new ModifierInstance(first.modifierId(), first.values(), true);
    var root =
        fixture.item(ItemState.Rarity.RARE, 82, List.of(locked, original.explicits().get(1)));
    var goal =
        fixture.goal(
            root,
            Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L, "minion_skill_gem_level_+", 3L));
    var kernel = fixture.kernel(root, goal);
    assertThat(kernel.rollBands(root)).doesNotContainKey(locked.modifierId());
    assertThat(kernel.behaviorKey(root)).isNotEqualTo(kernel.behaviorKey(original));
    var annul = kernel.expand(root, fixture.action(WorkbenchCurrency.ANNULMENT), 20000);
    assertThat(annul.status()).isEqualTo(AutomaticCraftingKernel.Status.COMPLETE);
    assertThat(annul.outcomes())
        .singleElement()
        .satisfies(
            outcome -> {
              assertThat(outcome.item().explicits()).containsExactly(locked);
              assertThat(outcome.probability()).isEqualTo(Fraction.ONE);
            });
    // Expand both legal dummy-addition phase laws; planner successor eligibility has separate
    // tests.
    for (var action :
        List.of(
            new AutomaticCraftingAction(
                WorkbenchCurrency.EXALTED,
                Set.of(WorkbenchOmen.SINISTRAL_EXALTATION),
                AutomaticCurrencyPolicy.Purpose.TEMPORARY_AFFIX_FOR_REMOVAL),
            new AutomaticCraftingAction(
                WorkbenchCurrency.EXALTED,
                Set.of(WorkbenchOmen.DEXTRAL_EXALTATION),
                AutomaticCurrencyPolicy.Purpose.TEMPORARY_AFFIX_FOR_REMOVAL),
            fixture.action(WorkbenchCurrency.CHAOS))) {
      var calculation = kernel;
      var scalar = calculation.expand(root, action, 20000);
      var grouped = calculation.expandDeferred(root, Map.of(), action, 20000);
      assertThat(scalar.status()).isEqualTo(AutomaticCraftingKernel.Status.COMPLETE);
      assertThat(grouped.status()).isEqualTo(AutomaticCraftingKernel.Status.COMPLETE);
      var law = flatten(grouped.outcomes());
      assertThat(law).isEqualTo(flatten(scalar.outcomes()));
      assertThat(law.values().stream().reduce(Fraction.ZERO, Fraction::add))
          .isEqualTo(Fraction.ONE);
      assertThat(law.keySet())
          .allSatisfy(
              item -> {
                assertThat(item.explicits()).contains(locked);
                assertThat(kernel.rollBands(item)).doesNotContainKey(locked.modifierId());
                assertThat(new ItemStateValidator(fixture.catalog).validate(item)).isEmpty();
              });
    }
  }
}
