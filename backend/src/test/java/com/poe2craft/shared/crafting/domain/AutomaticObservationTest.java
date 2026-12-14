package com.poe2craft.shared.crafting.domain;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.craftingsupport.goal.domain.GoalFilter.Status;
import com.poe2craft.craftingsupport.search.domain.AutomaticCraftingKernel;
import com.poe2craft.craftingsupport.search.domain.AutomaticMethodExecution;
import com.poe2craft.craftingsupport.search.domain.AutomaticMethodGraph;
import com.poe2craft.craftingsupport.search.domain.CertifiedInterval;
import com.poe2craft.craftingsupport.search.domain.ExactMethodRunner;
import com.poe2craft.craftingsupport.search.infrastructure.AutomaticCurrencyPolicyLoader;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.probability.Fraction;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 자동·관측값 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code singleExaltedKeepsFirstPassProbabilityAndOneUseAtEveryHorizon()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code losslessChaosPublishesFirstHitUsageAtEachSupportedHorizon()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 * </ul>
 */
class AutomaticObservationTest {
  @Test
  void singleExaltedKeepsFirstPassProbabilityAndOneUseAtEveryHorizon() {
    var tiny = new BasicCurrencyFixture();
    var policy = AutomaticCurrencyPolicyLoader.load();
    var kernel =
        new AutomaticCraftingKernel(
            policy,
            tiny.catalog,
            new WorkbenchSimulator(tiny.catalog, new CraftingEngine(tiny.catalog)),
            "amulets");
    try (var graph =
        new AutomaticMethodGraph(
            tiny.item(ItemState.Rarity.RARE, List.of()),
            policy,
            kernel,
            item ->
                new AutomaticMethodGraph.Progress(
                    item.explicits().isEmpty() ? Status.NO_MATCH : Status.MATCH,
                    List.of(item.explicits().isEmpty() ? Status.NO_MATCH : Status.MATCH)),
            CertifiedInterval.Precision.standard(),
            64,
            256,
            50000,
            10000)) {
      for (int i = 0; i < 30000 && !graph.finished() && !graph.resourceLimited(); i++) graph.step();
      var method =
          graph.methods().stream()
              .filter(
                  m ->
                      m.source() == 0
                          && m.template().initial().isEmpty()
                          && m.template().cycle().size() == 1
                          && m.template().cycle().getFirst().currency() == WorkbenchCurrency.EXALTED
                          && m.template().cycle().getFirst().omens().isEmpty())
              .findFirst()
              .orElseThrow();
      assertThat(method.executionMode()).isEqualTo("SINGLE_PASS");
      assertThat(method.completeObservations()).contains(1, 100, 300, 500);
      var first = method.points().get(1);
      for (int count : List.of(100, 300, 500)) {
        assertThat(method.points().get(count).exits()).isEqualTo(first.exits());
        assertThat(method.points().get(count).cycleUses()).isEqualTo(first.cycleUses());
      }
      assertThat(
              AutomaticMethodExecution.materialUses(first.cycleUses())
                  .get("EXALTED")
                  .contains(Fraction.ONE))
          .isTrue();
      assertThat(first.initialUses()).isEmpty();
    }
  }

  @Test
  void losslessChaosPublishesFirstHitUsageAtEachSupportedHorizon() {
    var tiny = new BasicCurrencyFixture();
    var policy = AutomaticCurrencyPolicyLoader.load();
    var kernel =
        new AutomaticCraftingKernel(
            policy,
            tiny.catalog,
            new WorkbenchSimulator(tiny.catalog, new CraftingEngine(tiny.catalog)),
            "amulets");
    var root =
        tiny.item(ItemState.Rarity.RARE, List.of(new ModifierInstance("a", Map.of("a", 1L))));
    try (var graph =
        new AutomaticMethodGraph(
            root,
            policy,
            kernel,
            item -> {
              boolean hit = item.explicits().stream().anyMatch(m -> m.modifierId().equals("b"));
              return new AutomaticMethodGraph.Progress(
                  hit ? Status.MATCH : Status.NO_MATCH,
                  List.of(hit ? Status.MATCH : Status.NO_MATCH));
            },
            CertifiedInterval.Precision.standard(),
            64,
            256,
            50000,
            10000)) {
      for (int i = 0; i < 30000 && !graph.finished() && !graph.resourceLimited(); i++) graph.step();
      var method =
          graph.methods().stream()
              .filter(
                  m ->
                      m.source() == 0
                          && m.template().initial().isEmpty()
                          && m.template().cycle().getFirst().currency() == WorkbenchCurrency.CHAOS
                          && m.template().cycle().getFirst().omens().isEmpty())
              .findFirst()
              .orElseThrow();
      assertThat(method.executionMode()).isEqualTo("REPEATABLE");
      // The three units of b weight out of four give a mean of 4/3 rolls.
      assertThat(method.points()).containsOnlyKeys(1, 100, 300, 500);
      for (var point : method.points().values()) {
        assertThat(point.active()).isEmpty();
        assertThat(point.initialUses()).isEmpty();
        assertThat(
                point
                    .cycleUses()
                    .get(method.template().cycle().getFirst())
                    .contains(Fraction.of(4, 3)))
            .isTrue();
        assertThat(point.exits().get(ExactMethodRunner.Exit.GOAL).keySet())
            .isNotEmpty()
            .allSatisfy(state -> assertThat(state.expectedChaos()).isEqualTo(Fraction.of(4, 3)));
        assertThat(point.mass().contains(Fraction.ONE)).isTrue();
      }
    }
  }
}
