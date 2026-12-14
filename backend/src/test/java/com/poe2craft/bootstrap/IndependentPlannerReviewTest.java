package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.search.domain.CertifiedInterval;
import com.poe2craft.craftingsupport.search.domain.ExactMethodRunner;
import com.poe2craft.craftingsupport.search.domain.GoalDirectedPlanner;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingAction;
import com.poe2craft.shared.crafting.domain.AutomaticCurrencyPolicy;
import com.poe2craft.shared.crafting.domain.HistoricalAutomaticPolicy;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.probability.Fraction;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.*;

/**
 * 독립·Planner·Review 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code completedProductScenarios()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 반환: {@code
 *       Stream<DynamicTest>}.
 *   <li>{@code rejectedLegacyChaosScenarios()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 반환: {@code
 *       Stream<DynamicTest>}.
 *   <li>{@code reviewedScenarios(rejected)}: 검토된·Scenarios 처리에서 {@code s.id}, {@code
 *       DynamicTest.dynamicTest}을(를) 사용한다. 입력: {@code rejected}(거절된). 반환: {@code
 *       Stream<DynamicTest>}.
 *   <li>{@code tiedRemovalRiskStillAllowsProtectiveTierPreparation()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 * </ul>
 *
 * <p>중첩 타입:
 *
 * <ul>
 *   <li>{@code Scenario}: {@code IndependentPlannerReviewTest}에서 사용하는 Scenario의 불변 값이다.
 * </ul>
 */
class IndependentPlannerReviewTest extends GoalDirectedPlannerScenariosTest {
  /**
   * {@code IndependentPlannerReviewTest}에서 사용하는 Scenario의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code id}: 이 값의 식별자 ({@code String}).
   *   <li>{@code start}: 시작값 ({@code ItemState}).
   *   <li>{@code target}: 대상 ({@code Map<String, Long>}).
   * </ul>
   */
  record Scenario(String id, ItemState start, Map<String, Long> target) {}

  @TestFactory
  Stream<DynamicTest> completedProductScenarios() {
    return reviewedScenarios(false);
  }

  @TestFactory
  Stream<DynamicTest> rejectedLegacyChaosScenarios() {
    return reviewedScenarios(true);
  }

  private Stream<DynamicTest> reviewedScenarios(boolean rejected) {
    var cold = new ModifierInstance("amulet:suffix:of-the-seal", Map.of(COLD, 6L));
    var chaos = new ModifierInstance("amulet:suffix:of-expulsion", Map.of(CHAOS, 16L));
    var minion =
        new ModifierInstance("amulet:suffix:of-the-despot", Map.of("minion_skill_gem_level_+", 2L));
    return List.of(
            new Scenario(
                "01-original-two",
                item(ItemState.Rarity.MAGIC, 82, List.of(life())),
                Map.of(LIFE, 1L, CHAOS, 1L)),
            new Scenario(
                "02-original-three",
                item(ItemState.Rarity.MAGIC, 82, List.of(life())),
                Map.of(LIFE, 1L, CHAOS, 1L, COLD, 1L)),
            new Scenario(
                "03-minion-three",
                item(ItemState.Rarity.RARE, 82, List.of(life())),
                Map.of("minion_skill_gem_level_+", 3L)),
            new Scenario(
                "04-empty-strength-percent",
                item(ItemState.Rarity.RARE, 82, List.of()),
                Map.of("strength_+%", 7L)),
            new Scenario(
                "05-whittling-preserve-life",
                item(ItemState.Rarity.RARE, 82, List.of(life(), cold)),
                Map.of(LIFE, 120L, CHAOS, 1L)),
            new Scenario(
                "06-tier-preparation",
                lowLifeAndMinionTwo(),
                Map.of(LIFE, 1L, "minion_skill_gem_level_+", 3L)),
            new Scenario(
                "07-rarity-preparation",
                item(ItemState.Rarity.MAGIC, 82, List.of(minion)),
                Map.of("minion_skill_gem_level_+", 3L)),
            new Scenario(
                "08-exalted-third",
                item(ItemState.Rarity.RARE, 82, List.of(life(), chaos)),
                Map.of(LIFE, 120L, CHAOS, 16L, COLD, 1L)),
            new Scenario(
                "09-rarity-only",
                item(ItemState.Rarity.MAGIC, 82, List.of(life())),
                Map.of(LIFE, 120L)),
            new Scenario(
                "10-cold-start",
                item(ItemState.Rarity.MAGIC, 82, List.of(cold)),
                Map.of(COLD, 6L, CHAOS, 1L)),
            new Scenario(
                "11-chaos-start",
                item(ItemState.Rarity.MAGIC, 82, List.of(chaos)),
                Map.of(CHAOS, 16L, LIFE, 1L)),
            new Scenario(
                "12-fractured-preservation",
                item(
                    ItemState.Rarity.RARE,
                    82,
                    List.of(new ModifierInstance(life().modifierId(), life().values(), true))),
                Map.of(LIFE, 120L, CHAOS, 1L)))
        .stream()
        .filter(
            s ->
                rejected == Set.of("06-tier-preparation", "07-rarity-preparation").contains(s.id()))
        .map(
            s ->
                DynamicTest.dynamicTest(
                    s.id(),
                    () -> {
                      long started = System.nanoTime();
                      var target = goal(s.start(), s.target());
                      try (var graph = graph(s.start(), target)) {
                        exhaust(graph);
                        if (s.id().equals("04-empty-strength-percent") && graph.resourceLimited()) {
                          // Common desecrated states enlarge the search; exercise the production
                          // resume budget.
                          assertThat(graph.canResume()).isTrue();
                          graph.increaseLimits(128, 256, 50000, 10000);
                          exhaust(graph);
                        }
                        var goalCount =
                            graph.nodes().stream()
                                .filter(n -> n.progress().goal() == GoalFilter.Status.MATCH)
                                .count();
                        System.out.println(
                            "REVIEW_SCENARIO|"
                                + s.id()
                                + "|finished="
                                + graph.finished()
                                + "|complete="
                                + graph.complete()
                                + "|limited="
                                + graph.resourceLimited()
                                + "|goals="
                                + goalCount
                                + "|nodes="
                                + graph.nodes().size()
                                + "|methods="
                                + graph.methods().size()
                                + "|computationStates="
                                + graph.computationStates()
                                + "|executions="
                                + graph.executionCount()
                                + "|proofRows="
                                + graph.proofRows()
                                + "|proofMs="
                                + graph.proofNanos() / 1000000
                                + "|operations="
                                + graph.operations()
                                + "|retained="
                                + graph.retainedStates()
                                + "|ms="
                                + (System.nanoTime() - started) / 1000000);
                        for (var method : graph.methods())
                          if (method.source() == 0 && method.points().containsKey(100)) {
                            var point = method.points().get(100);
                            var p = CertifiedInterval.zero(64);
                            for (var mass : point.exits().get(ExactMethodRunner.Exit.GOAL).values())
                              p = p.add(mass);
                            System.out.println(
                                "REVIEW_METHOD|"
                                    + s.id()
                                    + "|"
                                    + method.template()
                                    + "|goal100="
                                    + p.lower()
                                    + ".."
                                    + p.upper());
                            assertThat(point.mass().contains(Fraction.ONE)).isTrue();
                          }
                        var strategy = graph.strategy(100);
                        for (int iteration = 0; iteration < 128; iteration++) strategy.refine();
                        var reachability = strategy.result(0);
                        System.out.println(
                            "REVIEW_STRATEGY|"
                                + s.id()
                                + "|lower="
                                + reachability.value().lower()
                                + "|upper="
                                + reachability.value().upper()
                                + "|status="
                                + reachability.status());
                        if (s.id().equals("04-empty-strength-percent")) {
                          // Newly reachable common slot states exceed the fixed production ceiling.
                          // This is an explicit bounded-search limitation, never a completed/zero
                          // result.
                          assertThat(graph.resourceLimited()).isTrue();
                          assertThat(graph.complete()).isFalse();
                          assertThat(graph.hasPendingObservation()).isTrue();
                          assertThat(graph.resources().stateLimit()).isEqualTo(128);
                          assertThat(graph.resources().methodLimit()).isEqualTo(256);
                          assertThat(graph.retainedStates()).isLessThanOrEqualTo(50000);
                          assertThat(reachability.status()).isEqualTo("PENDING");
                          assertThat(reachability.value().lower().numerator().signum())
                              .isPositive();
                          assertThat(graph.nodes()).anyMatch(n -> !n.item().desecrated().isEmpty());
                        } else {
                          assertThat(graph.finished())
                              .as(s.id() + " must exhaust supported plans")
                              .isTrue();
                        }
                        if (rejected && s.id().equals("06-tier-preparation")) {
                          // Multi-affix Chaos remains excluded. Remove the low suffix and
                          // refill with an Exalted Orb while preserving the life prefix.
                          assertThat(graph.complete()).isTrue();
                          assertThat(graph.hasPendingObservation()).isTrue();
                          assertThat(graph.methods())
                              .anyMatch(
                                  m ->
                                      m.template().initial().size() == 1
                                          && m.template().initial().getFirst().currency()
                                              == WorkbenchCurrency.ANNULMENT
                                          && m.template().cycle().getFirst().currency()
                                              == WorkbenchCurrency.EXALTED);
                          assertThat(graph.methods())
                              .filteredOn(m -> m.source() == 0)
                              .noneMatch(
                                  m ->
                                      m.template().cycle().getFirst().currency()
                                          == WorkbenchCurrency.CHAOS);
                          assertThat(goalCount).isOne();
                          assertThat(reachability.status()).isEqualTo("ACTION_CERTIFIED");
                          assertThat(reachability.value().lower().numerator().signum())
                              .isPositive();
                          assertThat(reachability.value().upper()).isNotEqualTo(Fraction.ONE);
                        } else if (rejected) {
                          // These unchanged goals previously depended on now-forbidden multi-affix
                          // Chaos.
                          assertThat(graph.complete()).isTrue();
                          assertThat(graph.resourceLimited()).isFalse();
                          assertThat(graph.methods())
                              .as("no forbidden acquisition route")
                              .isEmpty();
                          assertThat(graph.nodes()).hasSize(1);
                          assertThat(goalCount).isZero();
                          assertThat(reachability.value().lower()).isEqualTo(Fraction.ZERO);
                          assertThat(reachability.value().upper()).isEqualTo(Fraction.ZERO);
                          assertThat(reachability.status()).isEqualTo("PROVEN_ZERO");
                        } else if (Set.of(
                                "02-original-three",
                                "05-whittling-preserve-life",
                                "08-exalted-third")
                            .contains(s.id())) {
                          // Verified ordinary pools make these goals reachable through legal
                          // preparation.
                          assertThat(graph.nodes().size()).isGreaterThan(1);
                          assertThat(goalCount).isPositive();
                          assertThat(graph.methods())
                              .noneMatch(
                                  m ->
                                      m.source() == 0
                                          && m.template().initial().isEmpty()
                                          && m.template().cycle().getFirst().currency()
                                              == WorkbenchCurrency.EXALTED
                                          && m.template().cycle().getFirst().purpose()
                                              == AutomaticCurrencyPolicy.Purpose.GOAL_ACQUISITION);
                          if (graph.resourceLimited()) assertThat(graph.complete()).isFalse();
                        } else {
                          assertThat(goalCount)
                              .as(s.id() + " must reach unchanged goal")
                              .isPositive();
                        }
                      }
                    }));
  }

  @Test
  void tiedRemovalRiskStillAllowsProtectiveTierPreparation() {
    var root =
        item(
            ItemState.Rarity.RARE,
            82,
            List.of(
                new ModifierInstance("amulet:prefix:hale", Map.of(LIFE, 10L)),
                new ModifierInstance("amulet:suffix:of-the-seal", Map.of(COLD, 6L))));
    var target = goal(root, Map.of(LIFE, 1L, CHAOS, 1L));
    var k = historicalKernel(root, target);
    var direct = k.plan(root, action(WorkbenchCurrency.CHAOS, WorkbenchOmen.WHITTLING));
    assertThat(direct.branches())
        .anyMatch(
            b -> b.remaining().explicits().stream().noneMatch(m -> m.values().containsKey(LIFE)));
    assertThat(direct.branches())
        .anyMatch(
            b -> b.remaining().explicits().stream().anyMatch(m -> m.values().containsKey(LIFE)));
    var choices =
        new GoalDirectedPlanner(
                k,
                evaluation(root, target),
                AutomaticCraftingAction.candidates(HistoricalAutomaticPolicy.beforeDeferrals()))
            .choices(root);
    assertThat(choices)
        .anyMatch(
            c ->
                c.initial().stream()
                        .anyMatch(
                            a -> a.purpose() == AutomaticCurrencyPolicy.Purpose.TARGET_PREPARATION)
                    && c.cycle().getFirst().omens().equals(Set.of(WorkbenchOmen.WHITTLING)));
  }
}
