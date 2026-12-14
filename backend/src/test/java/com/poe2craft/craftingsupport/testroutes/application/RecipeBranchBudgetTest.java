package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.DesecrationCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import com.poe2craft.shared.probability.Fraction;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 실제 분열·뼈 작업대를 통해 요청 전체의 고유 입력 예산과 검증된 상태 사전의 경계를 확인한다. */
class RecipeBranchBudgetTest {
  /** 검토된 목걸이의 카탈로그와 작업대 전이 생성기다. */
  private final RecipeTransitionsTest fixture = new RecipeTransitionsTest();

  /** 첫 단계의 상태 사전 인덱스를 가리키는 확률 화폐 한 번의 제작 기록을 만든다. */
  private static Route route(String action, int stateIndex) {
    var step =
        new RecipeRoutePlanner.Step(
            action,
            List.of(),
            List.of(),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(.5, null),
            null,
            null);
    return new Route(0, List.of(), List.of(step), .5, List.of(stateIndex));
  }

  /** 시작 아이템과 완주 경로 사전에서 생명력을 목표로 주어진 예시 예산만큼 수집한다. */
  private RecipeBranchExamples.Examples collect(
      ItemState before, List<ItemState> states, List<Route> routes, int budget) {
    return collect(fixture.workbench, fixture.life, before, states, routes, budget);
  }

  /** 같은 작업대와 목표에서 각기 다른 예시 예산을 적용한다. */
  private static RecipeBranchExamples.Examples collect(
      WorkbenchSimulator workbench,
      String target,
      ItemState before,
      List<ItemState> states,
      List<Route> routes,
      int budget) {
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        target,
                        List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L))))),
            0);
    return RecipeBranchExamples.collect(
        workbench, before, List.of(card), routes, states, null, budget);
  }

  /** 실제 태양 목걸이에서 개별 수치 확률과 남은 완주 조건을 검증한다. */
  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"threshold", "quality", "fracture", "ordinary", "ordinaryPartial"})
  void exaltUsesExactSpiritRollsAndCompletionConditions(String condition) {
    String spirit = com.poe2craft.shared.item.SolarAmulet.SPIRIT_STAT;
    String tier = "amulet:prefix:countess";
    var start = fixture.item(ItemState.Rarity.RARE, fixture.life);
    boolean partial = condition.equals("ordinaryPartial");
    boolean ordinary = partial || condition.equals("ordinary");
    var donor =
        fixture.item(ItemState.Rarity.RARE, fixture.life, ordinary ? tier : fixture.strength);
    var certain = new RecipeRoutePlanner.Chance(1.0, null);
    var roll =
        new RecipeRoutePlanner.Step(
            "EXALTED",
            List.of(),
            ordinary ? List.of(1) : List.of(),
            List.of(),
            null,
            ordinary ? new RecipeRoutePlanner.Chance(.1, null) : certain,
            null,
            null,
            null,
            null,
            false,
            !ordinary,
            null,
            certain,
            false,
            null,
            false);
    var route = new Route(0, List.of(), List.of(roll), 1.0, List.of(0));
    var quality = route("QUALITY_40", 1).steps().getFirst();
    var partialRoutes =
        List.of(
            new Route(0, List.of(1), List.of(quality, roll), .1, List.of(1, 0)),
            new Route(0, List.of(1), List.of(roll), .1, List.of(0)),
            new Route(0, List.of(1), List.of(quality, quality, roll), .1, List.of(1, 1, 0)));
    var target =
        new RouteCards.Option(
            1, Map.of(tier, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L))));
    var card = new RouteCards.Card(List.of(target), 0);
    Integer requiredQuality = condition.equals("quality") ? 40 : null;
    var request =
        new RecipeRoutePlanner.RecoveryRequest(
            item ->
                item.explicits().stream().anyMatch(m -> m.values().getOrDefault(spirit, 0L) >= 48),
            false,
            requiredQuality,
            Set.of(spirit),
            null,
            ignored -> true,
            condition.equals("fracture") ? tier : null);
    var plan =
        fixture.workbench.recipePlan(
            start, com.poe2craft.shared.crafting.domain.WorkbenchCurrency.EXALTED, Set.of());
    var candidates = plan.branches().getFirst().candidates();
    long denominator =
        candidates.stream().mapToLong(m -> plan.uniformCandidates() ? 1 : m.weight()).sum();
    long weight =
        plan.uniformCandidates()
            ? 1
            : candidates.stream()
                .filter(m -> m.id().equals(tier))
                .findFirst()
                .orElseThrow()
                .weight();
    double massPerRoll = (double) weight / denominator / 4;
    var result =
        RecipeBranchExamples.collect(
            fixture.workbench,
            start,
            List.of(card),
            partial ? partialRoutes : List.of(route),
            partial ? List.of(donor, start) : List.of(donor),
            requiredQuality,
            ordinary && !partial ? 1000 : 4,
            request);
    assertThat(result.states().getFirst()).isEqualTo(donor);
    if (partial)
      assertThat(result.stats()).isEqualTo(new RecipeBranchExamples.Stats(4, 4, 1, 4, true));
    assertThat(result.points())
        .hasSize(partial ? 2 : 1)
        .allSatisfy(
            point -> {
              assertThat(point.stepIndex())
                  .isEqualTo(partial ? (point.routeIndex() == 0 ? 1 : 2) : 0);
              assertThat(point.partial()).isEqualTo(partial || !ordinary);
              var found = new java.util.TreeMap<Long, Boolean>();
              for (var outcome : point.outcomes()) {
                var item = result.states().get(outcome.stateIndex());
                var mod =
                    item.explicits().stream().filter(m -> m.modifierId().equals(tier)).findFirst();
                if (mod.isEmpty()) continue;
                var spiritRoll = mod.orElseThrow().values().get(spirit);
                found.put(spiritRoll, outcome.goalMatched());
                assertThat(outcome.acquired()).containsExactly(1);
                assertThat(outcome.outcomeProbability())
                    .isCloseTo(massPerRoll, org.assertj.core.data.Offset.offset(1e-14));
                if (!ordinary) assertThat(outcome.continuations()).isEmpty();
              }
              assertThat(found).containsEntry(47L, false);
              if (ordinary || condition.equals("threshold")) {
                assertThat(found).containsAllEntriesOf(Map.of(48L, true, 49L, true, 50L, true));
              } else {
                assertThat(found.values()).containsOnly(false);
              }
            });
  }

  @Test
  void partialExaltWitnessUsesTheProbabilityOfLife100RatherThanTheWholeTier() {
    String spirit = com.poe2craft.shared.item.SolarAmulet.SPIRIT_STAT;
    String spiritTier = "amulet:prefix:countess";
    String lifeTier = "ordinary:1.0:amulets:IncreasedLife7";
    var start = fixture.item(ItemState.Rarity.RARE, fixture.strength);
    var planned = fixture.item(ItemState.Rarity.RARE, fixture.strength, spiritTier);
    var currency = WorkbenchCurrency.EXALTED;
    var compact = new RecipeTransitions(fixture.workbench, false, Set.of(spirit));
    var candidates = compact.successors(start, currency.name(), Set.of(), Set.of(spiritTier), 4096);
    int lifeIndex =
        java.util.stream.IntStream.range(0, candidates.outcomes().size())
            .filter(
                i ->
                    candidates.outcomes().get(i).state().explicits().stream()
                        .anyMatch(mod -> mod.modifierId().equals(lifeTier)))
            .findFirst()
            .orElseThrow();
    int budget = lifeIndex + 1;
    var roll =
        new RecipeRoutePlanner.Step(
            currency.name(),
            List.of(),
            List.of(1),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(.1, null),
            null,
            null);
    var route = new Route(0, List.of(1), List.of(roll), .1, List.of(0));
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        spiritTier,
                        List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L))))),
            0);
    var request =
        new RecipeRoutePlanner.RecoveryRequest(
            item ->
                item.explicits().stream()
                    .anyMatch(mod -> mod.values().getOrDefault(spirit, 0L) >= 48),
            false,
            null,
            Set.of(spirit),
            null,
            ignored -> true,
            null);
    var result =
        RecipeBranchExamples.collect(
            fixture.workbench,
            start,
            List.of(card),
            List.of(route),
            List.of(planned),
            null,
            budget,
            request);
    var point = result.points().getFirst();
    assertThat(point.partial()).isTrue();
    assertThat(result.stats().outcomesEnumerated()).isEqualTo(budget);
    var wholeTier = candidates.outcomes().get(lifeIndex);
    var expected = wholeTier.probability().divide(Fraction.of(20, 1));
    assertThat(point.outcomes())
        .filteredOn(outcome -> result.states().get(outcome.stateIndex()).equals(wholeTier.state()))
        .singleElement()
        .satisfies(
            outcome -> {
              var life =
                  result.states().get(outcome.stateIndex()).explicits().stream()
                      .filter(mod -> mod.modifierId().equals(lifeTier))
                      .findFirst()
                      .orElseThrow();
              assertThat(life.values()).containsEntry("base_maximum_life", 100L);
              assertThat(outcome.outcomeProbability())
                  .isEqualTo(RecipeRoutePlanner.decimal(expected));
              assertThat(outcome.outcomeProbabilityBounds()).isNull();
            });
  }

  /** 두 순서가 같은 아이템을 만들 때 부분 응답은 확인된 질량만을 하한으로 보낸다. */
  @Test
  void truncatedDoubleExaltReturnsLowerBoundForTheSameStateReachedInBothOrders() {
    var start =
        fixture.item(
            ItemState.Rarity.RARE, fixture.life, fixture.strength, "amulet:suffix:of-the-penguin");
    var omens = Set.of(WorkbenchOmen.GREATER_EXALTATION, WorkbenchOmen.SINISTRAL_EXALTATION);
    var currency = WorkbenchCurrency.PERFECT_EXALTED;
    var target = fixture.workbench.exaltSequencePool(start, start, currency, omens).getFirst().id();
    var transitions =
        RecipeTransitions.branchExamples(fixture.workbench, false, Set.of(), List.of());
    var limited = transitions.successors(start, currency.name(), omens, Set.of(target), 1);
    var full = transitions.successors(start, currency.name(), omens, Set.of(target), 10000);
    assertThat(limited.complete()).isFalse();
    assertThat(full.complete()).isTrue();
    var first = limited.outcomes().getFirst();
    var sameState = full.outcomes().stream().filter(o -> o.state().equals(first.state())).toList();
    assertThat(sameState).hasSize(2);
    var exact =
        sameState.stream()
            .map(RecipeTransitions.Outcome::probability)
            .reduce(Fraction.ZERO, Fraction::add);
    var roll =
        new RecipeRoutePlanner.Step(
            currency.name(),
            omens.stream().map(WorkbenchOmen::id).sorted().toList(),
            List.of(1),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(.1, null),
            null,
            null);
    var route = new Route(0, List.of(1), List.of(roll), .1, List.of(0));
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        target,
                        List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L))))),
            0);
    var request =
        new RecipeRoutePlanner.RecoveryRequest(
            item -> item.explicits().stream().anyMatch(mod -> mod.modifierId().equals(target)),
            false,
            null,
            Set.of(),
            null,
            ignored -> true,
            null);
    var partial =
        RecipeBranchExamples.collect(
            fixture.workbench,
            start,
            List.of(card),
            List.of(route),
            List.of(first.state()),
            null,
            1,
            request);
    var complete =
        RecipeBranchExamples.collect(
            fixture.workbench,
            start,
            List.of(card),
            List.of(route),
            List.of(first.state()),
            null,
            10000,
            request);
    var partialPoint = partial.points().getFirst();
    assertThat(partialPoint.partial()).isTrue();
    assertThat(partialPoint.outcomes())
        .singleElement()
        .satisfies(
            outcome -> {
              assertThat(outcome.stateIndex()).isZero();
              assertThat(outcome.outcomeProbability()).isNull();
              assertThat(outcome.outcomeProbabilityBounds().upper()).isEqualTo(1);
              assertThat(outcome.outcomeProbabilityBounds().lower())
                  .isCloseTo(
                      RecipeRoutePlanner.decimal(first.probability()),
                      org.assertj.core.data.Offset.offset(1e-14))
                  .isLessThan(RecipeRoutePlanner.decimal(exact));
            });
    assertThat(complete.points().getFirst().partial()).isFalse();
    assertThat(complete.points().getFirst().outcomes())
        .anySatisfy(
            outcome -> {
              assertThat(outcome.stateIndex()).isZero();
              assertThat(outcome.outcomeProbabilityBounds()).isNull();
              assertThat(outcome.outcomeProbability()).isEqualTo(RecipeRoutePlanner.decimal(exact));
            });
  }

  @Test
  void sameOptionSpiritRollsCanSkipDivineWhileAnotherOptionIsStillMissing() {
    String spirit = com.poe2craft.shared.item.SolarAmulet.SPIRIT_STAT;
    String tier = "amulet:prefix:countess";
    var start = fixture.item(ItemState.Rarity.RARE, fixture.life);
    var first = fixture.item(ItemState.Rarity.RARE, fixture.life, tier);
    var last = fixture.item(ItemState.Rarity.RARE, fixture.life, tier, fixture.strength);
    var chance = new RecipeRoutePlanner.Chance(.1, null);
    var roll =
        new RecipeRoutePlanner.Step(
            "EXALTED", List.of(), List.of(1), List.of(), null, chance, null, null);
    var next =
        new RecipeRoutePlanner.Step(
            "EXALTED", List.of(), List.of(2), List.of(), null, chance, null, null);
    var divine =
        new RecipeRoutePlanner.Step(
            "DIVINE", List.of(), List.of(), List.of(), null, chance, null, null);
    var route = new Route(0, List.of(1, 2), List.of(roll, next, divine), .01, List.of(0, 1, 1));
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        tier, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L)))),
                new RouteCards.Option(
                    2,
                    Map.of(
                        fixture.strength,
                        List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))))),
            0);
    java.util.function.ToLongFunction<ItemState> spiritValue =
        item -> item.explicits().stream().mapToLong(m -> m.values().getOrDefault(spirit, 0L)).sum();
    var request =
        new RecipeRoutePlanner.RecoveryRequest(
            item ->
                spiritValue.applyAsLong(item) >= 48
                    && item.explicits().stream()
                        .anyMatch(m -> m.modifierId().equals(fixture.strength)),
            false,
            null,
            Set.of(spirit),
            null,
            item -> spiritValue.applyAsLong(item) == 0 || spiritValue.applyAsLong(item) >= 48,
            null);
    var result =
        RecipeBranchExamples.collect(
            fixture.workbench,
            start,
            List.of(card),
            List.of(route),
            List.of(first, last),
            null,
            4096,
            request);
    var point = result.points().stream().filter(p -> p.stepIndex() == 0).findFirst().orElseThrow();
    var noDivine = new java.util.TreeSet<Long>();
    for (var outcome : point.outcomes()) {
      if (!outcome.acquired().equals(List.of(1))) continue;
      assertThat(outcome.goalMatched()).isFalse();
      var value = spiritValue.applyAsLong(result.states().get(outcome.stateIndex()));
      for (var continuation : outcome.continuations()) {
        assertThat(continuation.route().order()).contains(2);
        if (continuation.route().steps().stream().noneMatch(step -> step.action().equals("DIVINE")))
          noDivine.add(value);
      }
    }
    assertThat(noDivine).containsExactly(48L, 49L, 50L);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
  void sharedExaltDrawUsesTheQualityHistoryOfEachVisit(boolean completedFirst) {
    var start = fixture.item(ItemState.Rarity.RARE, fixture.life);
    var hit = fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength);
    var prefix =
        new RecipeRoutePlanner.Step(
            "CATALYST_REAVER",
            List.of(),
            List.of(),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(1., null),
            null,
            null);
    var quality = route("QUALITY_40", 0).steps().getFirst();
    var draw =
        new RecipeRoutePlanner.Step(
            "EXALTED",
            List.of(),
            List.of(1),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(.1, null),
            null,
            null);
    var pending = new Route(0, List.of(1), List.of(prefix, draw), .1, List.of(0, 1));
    var completed = new Route(0, List.of(1), List.of(prefix, quality, draw), .1, List.of(0, 0, 1));
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        fixture.strength,
                        List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))))),
            0);
    var request =
        new RecipeRoutePlanner.RecoveryRequest(
            state ->
                state.explicits().stream().anyMatch(m -> m.modifierId().equals(fixture.strength)),
            true,
            40,
            Set.of(),
            null,
            ignored -> true,
            null);
    var result =
        RecipeBranchExamples.collect(
            fixture.workbench,
            start,
            List.of(card),
            completedFirst ? List.of(completed, pending) : List.of(pending, completed),
            List.of(start, hit),
            40,
            1000,
            request);
    assertThat(result.stats().inputsEvaluated()).isOne();
    assertThat(result.points())
        .hasSize(2)
        .allSatisfy(
            point ->
                assertThat(point.outcomes().stream().filter(o -> o.acquired().equals(List.of(1))))
                    .isNotEmpty()
                    .allSatisfy(
                        o -> assertThat(o.goalMatched()).isEqualTo(point.stepIndex() == 2)));
  }

  @Test
  void exhaustedRecoveryBudgetReusesObservationsAcrossDistinctQualityHistories() {
    var start = fixture.item(ItemState.Rarity.RARE, fixture.life);
    var hit = fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength);
    var draw =
        new RecipeRoutePlanner.Step(
            "EXALTED",
            List.of(),
            List.of(1),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(.1, null),
            null,
            null);
    var quality = route("QUALITY_40", 0).steps().getFirst();
    var original = List.of(start, hit);
    var routes =
        java.util.stream.IntStream.rangeClosed(1, 20)
            .mapToObj(
                count -> {
                  var steps =
                      new java.util.ArrayList<>(java.util.Collections.nCopies(count, quality));
                  steps.add(draw);
                  var frames = new java.util.ArrayList<>(java.util.Collections.nCopies(count, 0));
                  frames.add(1);
                  return new Route(0, List.of(1), steps, .1, frames);
                })
            .toList();
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        fixture.strength,
                        List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))))),
            0);
    var request =
        new RecipeRoutePlanner.RecoveryRequest(
            state -> state.explicits().containsAll(hit.explicits()),
            true,
            null,
            Set.of(),
            null,
            ignored -> true,
            null);
    int drawBudget =
        collect(
                fixture.workbench,
                fixture.strength,
                start,
                original,
                List.of(routes.getFirst()),
                10000)
            .stats()
            .used();
    var result =
        RecipeBranchExamples.collect(
            fixture.workbench, start, List.of(card), routes, original, null, drawBudget, request);
    assertThat(result.stats().inputsEvaluated()).isOne();
    assertThat(result.stats().used()).isEqualTo(drawBudget);
    assertThat(result.stats().budgetLimited()).isTrue();
    assertThat(result.points())
        .hasSize(20)
        .allSatisfy(
            point -> assertThat(point.outcomes()).isSameAs(result.points().getFirst().outcomes()));
    assertThat(result.points().getFirst().outcomes())
        .anyMatch(RecipeBranchExamples.Outcome::exaltRecovery);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
  void sharesARecoveryProofOnlyAfterOrdinaryEquivalentPreparation(boolean goalMatched) {
    var start = fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength);
    var before = fixture.item(ItemState.Rarity.RARE, fixture.life);
    var withExtra =
        fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength, "amulet:prefix:azure");
    var states = List.of(before, start, withExtra);
    var draw =
        new RecipeRoutePlanner.Step(
            "PERFECT_EXALTED",
            List.of(),
            List.of(1),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(.1, null),
            null,
            null);
    var annul = route("ANNULMENT", 0).steps().getFirst();
    var keep = new Route(0, List.of(1), List.of(annul, draw), .1, List.of(0, 1));
    var ordinary =
        new Route(
            0,
            List.of(1),
            List.of(route("EXALTED", 2).steps().getFirst(), annul, annul, draw),
            .1,
            List.of(2, 1, 0, 1));
    var abstractQuality =
        new Route(
            0,
            List.of(1),
            List.of(route("QUALITY_40", 1).steps().getFirst(), annul, draw),
            .1,
            List.of(1, 0, 1));
    var revealed =
        new Route(
            0,
            List.of(1),
            List.of(route("REVEAL", 1).steps().getFirst(), annul, draw),
            .1,
            List.of(1, 0, 1));
    var event =
        new RecipeBranchExamples.Outcome(
            2,
            List.of(),
            List.of(),
            false,
            false,
            true,
            goalMatched,
            .1,
            goalMatched
                ? List.of()
                : List.of(
                    new RecipeBranchExamples.Continuation(RecipeBranchExamples.Policy.KEEP, keep)));
    var source = new RecipeBranchExamples.Point(0, 1, List.of(event));
    var linked =
        RecipeBranchExamples.linkEquivalentExalts(
            List.of(source), List.of(keep, ordinary, abstractQuality, revealed), start, states);
    assertThat(linked.getFirst().equivalentVisits())
        .containsExactly(new RecipeBranchExamples.Visit(1, 3));
    assertThat(linked.getFirst().outcomes()).isSameAs(source.outcomes());
    // The first appearance of the draw has an abstract preparation. The ordinary
    // histories later in the list must still receive their own recovery witness.
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        fixture.strength,
                        List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))))),
            0);
    var request =
        new RecipeRoutePlanner.RecoveryRequest(
            state ->
                state.explicits().stream().anyMatch(m -> m.modifierId().equals(fixture.strength)),
            true,
            null,
            Set.of(),
            null,
            ignored -> true,
            null);
    var collected =
        RecipeBranchExamples.collect(
            fixture.workbench,
            start,
            List.of(card),
            List.of(abstractQuality, ordinary, keep),
            states,
            null,
            10000,
            request);
    assertThat(collected.points()).anyMatch(p -> p.routeIndex() == 1 && p.stepIndex() == 3);
  }

  /** 예산 0은 검증 상태만 보존하고 정확히 모든 결과를 열거한 한도의 중복 이력은 추가 예산을 쓰지 않는다. */
  @Test
  void zeroAndExactBudgetsPreserveTheDictionaryAndDeduplicateInputs() {
    var before = fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength);
    var keepLife = fixture.item(ItemState.Rarity.RARE, fixture.life);
    var states = List.of(keepLife);
    var annul = route("ANNULMENT", 0);
    var routes = List.of(annul, annul);
    var disabled = collect(before, states, routes, 0);
    assertThat(disabled.stats()).isEqualTo(new RecipeBranchExamples.Stats(0, 0, 0, 0, true));
    assertThat(disabled.states()).isEqualTo(states);
    assertThat(disabled.points()).isEmpty();
    assertThat(collect(before, states, List.of(), 0).stats().budgetLimited()).isFalse();

    var exact = collect(before, states, routes, 2);
    assertThat(exact.stats()).isEqualTo(new RecipeBranchExamples.Stats(2, 2, 1, 2, false));
    assertThat(exact.states().getFirst()).isEqualTo(keepLife);
    assertThat(exact.points()).singleElement().satisfies(p -> assertThat(p.outcomes()).hasSize(2));
  }

  /** 결과가 없는 조회도 한 단위이고, 다음 뼈가 도중에 중단되면 일부 방향만으로 분기를 구성하지 않는다. */
  @Test
  void emptyCurrencyProbeAndBoneShareOneBudgetAcrossRoutes() {
    var before = fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength);
    String bone = "Preserved_Collarbone";
    for (var side : List.of(AffixType.PREFIX, AffixType.SUFFIX)) {
      var directed =
          fixture.law.boneOutcomes(
              before, bone, Set.of(DesecrationCurrency.directionOmen(side)), 1);
      assertThat(directed.complete()).isTrue();
      assertThat(directed.outcomes())
          .singleElement()
          .satisfies(
              outcome -> {
                assertThat(outcome.probability()).isEqualTo(Fraction.ONE);
                assertThat(outcome.state().desecrated().getFirst().side()).isEqualTo(side);
              });
    }
    var full = fixture.law.boneOutcomes(before, bone, Set.of(), 2);
    assertThat(full.complete()).isTrue();
    assertThat(full.outcomes())
        .hasSize(2)
        .allMatch(outcome -> Fraction.of(1, 2).equals(outcome.probability()));
    var partial = fixture.law.boneOutcomes(before, bone, Set.of(), 1);
    assertThat(partial.complete()).isFalse();
    assertThat(partial.outcomes())
        .singleElement()
        .satisfies(outcome -> assertThat(outcome.probability()).isNull());
    var states = List.of(before, full.outcomes().getFirst().state());
    // 분열에는 최소 4옵션이 필요하여 첫 조회는 0건, 같은 조회는 중복이다.
    var fracture = route("FRACTURING", 0);
    var routes = List.of(fracture, fracture, route(bone, 1));
    var emptyOnly = collect(before, states, routes, 1);
    assertThat(emptyOnly.stats()).isEqualTo(new RecipeBranchExamples.Stats(1, 1, 1, 0, true));
    var truncated = collect(before, states, routes, 2);
    assertThat(truncated.stats()).isEqualTo(new RecipeBranchExamples.Stats(2, 2, 2, 1, true));
    assertThat(truncated.points()).isEmpty();
    assertThat(truncated.states()).isEqualTo(states);
    var complete = collect(before, states, routes, 3);
    assertThat(complete.stats()).isEqualTo(new RecipeBranchExamples.Stats(3, 3, 2, 2, false));
    assertThat(complete.points())
        .singleElement()
        .satisfies(
            point -> {
              assertThat(point.routeIndex()).isEqualTo(2);
              assertThat(point.outcomes()).hasSize(2);
            });
  }

  /** 마지막 후보인 접두를 지우면 접미는 여전히 가득 차 있다. 정확한 예산에서도 여섯 결과의 질량과 분기점이 보존된다. */
  @Test
  void exactBoneBudgetKeepsEveryEligibleRemovalOnAFullItem() {
    String bone = "Preserved_Rib";
    var catalog = ItemCatalogLoader.loadTopBase("ancestral");
    var workbench = new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
    var law = new RecipeTransitions(workbench);
    String target = "vile-robe:prefix:dazzling";
    var explicits =
        List.of(
                "amulet:suffix:of-the-pupil", "stocky-mitts:suffix:of-the-whelpling",
                "stocky-mitts:suffix:of-the-seal", "stocky-mitts:prefix:virile",
                "stocky-mitts:prefix:teal", target)
            .stream()
            .map(id -> RecipeTransitionsTest.minimum(catalog.find(id).orElseThrow()))
            .toList();
    var before =
        new ItemState(
            catalog.metadata().snapshotId(),
            catalog.base().id(),
            82,
            ItemState.Rarity.RARE,
            List.of(),
            explicits,
            Set.of());
    assertThat(before.explicits().getLast().modifierId()).isEqualTo(target);
    var full = law.boneOutcomes(before, bone, Set.of(), 7);
    assertThat(full.complete()).isTrue();
    assertThat(full.outcomes())
        .hasSize(6)
        .allSatisfy(
            outcome -> {
              var id = outcome.removedModifierIds().iterator().next();
              assertThat(outcome.probability()).isEqualTo(Fraction.of(1, 6));
              assertThat(outcome.state().desecrated().getFirst().side())
                  .isEqualTo(catalog.find(id).orElseThrow().affixType());
            });
    assertThat(full.outcomes())
        .extracting(RecipeTransitions.Outcome::removedModifierIds)
        .doesNotHaveDuplicates();
    var states = List.of(full.outcomes().getFirst().state());
    var routes = List.of(route(bone, 0));
    var shortBudget = collect(workbench, target, before, states, routes, 5);
    assertThat(shortBudget.stats()).isEqualTo(new RecipeBranchExamples.Stats(5, 5, 1, 5, true));
    assertThat(shortBudget.points()).isEmpty();
    assertThat(law.boneOutcomes(before, bone, Set.of(), 6)).isEqualTo(full);
    var exact = collect(workbench, target, before, states, routes, 6);
    var spare = collect(workbench, target, before, states, routes, 7);
    assertThat(exact.stats()).isEqualTo(new RecipeBranchExamples.Stats(6, 6, 1, 6, false));
    assertThat(spare.stats()).isEqualTo(new RecipeBranchExamples.Stats(7, 6, 1, 6, false));
    assertThat(exact.points()).hasSize(1).isEqualTo(spare.points());
    assertThat(exact.states()).isEqualTo(spare.states());
  }

  /** 예산으로 세 번째 분열 결과를 생략하면 앞서 서로 다르게 관측된 두 결과도 온전한 분기점으로 표시할 수 없다. */
  @Test
  void incompleteEnumerationWithMultipleDistinctOutcomesNeverPublishesAPartialPoint() {
    var before =
        fixture.item(
            ItemState.Rarity.RARE,
            fixture.life,
            fixture.strength,
            fixture.defences,
            "amulet:suffix:of-the-penguin");
    var states =
        List.of(
            fixture
                .law
                .successors(before, "FRACTURING", Set.of(), Set.of(), 4)
                .outcomes()
                .getFirst()
                .state());
    var routes = List.of(route("FRACTURING", 0));
    var truncated = collect(before, states, routes, 2);
    assertThat(truncated.stats()).isEqualTo(new RecipeBranchExamples.Stats(2, 2, 1, 2, true));
    assertThat(truncated.points()).isEmpty();
    assertThat(truncated.states()).isEqualTo(states);
    assertThat(collect(before, states, routes, 4).points())
        .singleElement()
        .satisfies(point -> assertThat(point.outcomes()).hasSize(4));
  }
}
