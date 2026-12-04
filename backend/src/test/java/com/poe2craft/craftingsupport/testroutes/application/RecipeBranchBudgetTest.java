package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.DesecrationCurrency;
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

  /** 실제 태양 목걸이에서 교체용 엑잘이 정신력 47을 굴린 상태와 후속 완주를 구분한다. */
  @Test
  void certainDonorExaltEnumeratesTheRealSpirit47Roll() {
    String spirit = com.poe2craft.shared.item.SolarAmulet.SPIRIT_STAT;
    String tier = "amulet:prefix:countess";
    String breach = com.poe2craft.shared.crafting.domain.QualityLimitRules.BREACH_ID;
    var start = fixture.item(ItemState.Rarity.RARE, fixture.life);
    var donor = fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength);
    var finished = fixture.item(ItemState.Rarity.RARE, fixture.life, breach);
    var certain = new RecipeRoutePlanner.Chance(1.0, null);
    var roll =
        new RecipeRoutePlanner.Step(
            "EXALTED", List.of(), List.of(), List.of(), null, certain, null, null, null, null,
            false, true, null, certain, false, null, false);
    var essence =
        new RecipeRoutePlanner.Step(
            "ESSENCE_BREACH", List.of(), List.of(2), List.of(), null, certain, null, null);
    var route = new Route(0, List.of(2), List.of(roll, essence), 1.0, List.of(0, 1));
    var spiritOnly =
        new RouteCards.Option(
            1, Map.of(tier, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L))));
    var cap =
        new RouteCards.Option(
            2,
            Map.of(
                breach,
                List.of(new RouteCards.Source("C", "ESSENCE_BREACH", RouteCards.Frequency.H))));
    var card = new RouteCards.Card(List.of(spiritOnly, cap), 0);
    var request =
        new RecipeRoutePlanner.RecoveryRequest(
            item ->
                item.explicits().stream().anyMatch(m -> m.modifierId().equals(breach))
                    && item.explicits().stream()
                        .anyMatch(m -> m.values().getOrDefault(spirit, 0L) >= 47),
            false,
            null,
            Set.of(spirit),
            null,
            ignored -> true,
            null);
    var draws =
        new RecipeTransitions(fixture.workbench, false, Set.of(spirit), card.options())
            .successors(start, "EXALTED", Set.of(), Set.of(), 10_000);
    assertThat(draws.complete()).isTrue();
    var result =
        RecipeBranchExamples.collect(
            fixture.workbench,
            start,
            List.of(card),
            List.of(route),
            List.of(donor, finished),
            null,
            draws.outcomes().size(),
            request);
    assertThat(result.states().subList(0, 2)).containsExactly(donor, finished);
    assertThat(result.points())
        .singleElement()
        .satisfies(
            point -> {
              assertThat(point.stepIndex()).isZero();
              assertThat(point.outcomes())
                  .anySatisfy(
                      outcome -> {
                        assertThat(result.states().get(outcome.stateIndex()).explicits())
                            .anyMatch(
                                m ->
                                    m.modifierId().equals(tier)
                                        && m.values().getOrDefault(spirit, 0L) == 47);
                        assertThat(outcome.acquired()).containsExactly(1);
                        assertThat(outcome.outcomeProbability()).isPositive();
                        assertThat(outcome.goalMatched()).isFalse();
                        assertThat(outcome.continuations()).isEmpty();
                      });
            });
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

  @Test
  void sharesARecoveryProofOnlyAfterOrdinaryEquivalentPreparation() {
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
            .1,
            List.of(new RecipeBranchExamples.Continuation(RecipeBranchExamples.Policy.KEEP, keep)));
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
