package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Chance;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.ProbabilityBounds;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.probability.Fraction;
import java.util.*;
import org.junit.jupiter.api.Test;

/** 한 결정점의 배타적 분열 추첨과 선택 가능한 후속 제작법을 구별하고, 원래 아이템의 무분열 대안까지 대조한다. */
class FractureStrategiesTest {
  /** 검증된 태양 목걸이의 공개 옵션 세 개와 미공개 한 칸이다. */
  private final RecipeTransitionsTest fixture = new RecipeTransitionsTest();

  private final List<String> ids =
      List.of("amulet:prefix:countess", fixture.life, fixture.strength);
  private final ItemState start = fixture.item(ItemState.Rarity.RARE, ids.toArray(String[]::new));
  private final ItemState decision =
      start.withDesecrated(List.of(new ItemState.DesecratedSlot("bone", AffixType.SUFFIX, null)));

  /** 원래 아이템에서 뼈의 성공 방향에 도달할 확률은 1/2이다. */
  private final Step bone = step("Preserved_Collarbone", .5, .5, null);

  private final Step reveal = step("REVEAL", 1, 1, null);

  /** 조건부 행동 확률과 시작점 기준 도달 확률을 별도로 설정한다. */
  private static Step step(String action, double chance, double reached, String hit) {
    return new Step(
        action,
        List.of(),
        List.of(),
        List.of(),
        null,
        new Chance(chance, null),
        null,
        null,
        null,
        null,
        false,
        false,
        null,
        new Chance(reached, null),
        false,
        hit,
        false);
  }

  /** 단계별 상태 번호 중 결정 직전 상태가 res.states의 0번을 가리키게 한다. */
  private Route route(int card, Double chance, ProbabilityBounds bounds, Step... steps) {
    return new Route(
        card,
        List.of(),
        List.of(steps),
        chance,
        Collections.nCopies(steps.length, 0),
        bounds,
        false);
  }

  /** 분열 결과는 동일한 3개 옵션에서 1/3 확률로 나온다. 개별 완주율은 이미 이 확률을 포함한다. */
  private Route branch(String id, double mass) {
    return route(0, mass, null, bone, step("FRACTURING", 1d / 3, .5 / 3, id), reveal);
  }

  /** 분열 결과당 하나의 제작법만 세며, 조건부 후속 확률은 분열 결과까지의 도달 질량으로 나눈다. */
  @Test
  void choosesOneContinuationPerHitAndUsesOriginalReach() {
    var plain = route(0, .21, null, bone, reveal);
    var otherCard = route(1, 1d, null, reveal);
    var first = branch(ids.get(0), .15);
    var alternate = branch(ids.get(0), .11);
    var second = branch(ids.get(1), .12);
    var third = branch(ids.get(2), .08);
    var input = List.of(plain, alternate, second, otherCard, third, first, first);
    var result = FractureStrategies.recommend(start, input, List.of(decision), true);
    assertThat(result).contains(plain, otherCard).hasSize(5);
    var recommended = result.stream().filter(r -> r.fractureStrategy() != null).toList();
    assertThat(recommended).extracting(Route::probability).containsExactlyInAnyOrder(.15, .12, .08);
    assertThat(recommended.stream().map(r -> r.fractureStrategy().decisionId()).distinct())
        .hasSize(1);
    for (var row : recommended) {
      var group = row.fractureStrategy();
      assertThat(group.stepIndex()).isOne();
      assertThat(group.successChance().probability()).isCloseTo(.35, offset(1e-14));
      assertThat(group.baselineChance().probability()).isEqualTo(.21);
      assertThat(group.conditionalChance().probability())
          .isCloseTo(row.probability() * 6, offset(1e-14));
    }
  }

  /** 같은 에센스·징조의 제거 결과 후에만 복구 경로를 합치며 다른 징조·중복 순서의 확률은 더하지 않는다. */
  @Test
  void combinesOnlyExclusiveObservationsOfTheChosenReplacement() {
    var plain = route(0, .29, null, bone, reveal);
    var fracture = step("FRACTURING", 1.0 / 3, .5 / 3, ids.getFirst());
    var removedSlot =
        new Step("PERFECT_ESSENCE_ENHANCEMENT", List.of(), List.of(4), List.of(), null)
            .withConsumedDesecratedSlot(true);
    var removedCold =
        new Step("PERFECT_ESSENCE_ENHANCEMENT", List.of(), List.of(4), List.of(2), null);
    var anotherOmen =
        new Step(
            "PERFECT_ESSENCE_ENHANCEMENT",
            List.of("Omen_of_Dextral_Crystallisation"),
            List.of(4),
            List.of(2),
            null);
    var aSlot = route(0, .075, null, bone, fracture, removedSlot, bone, reveal);
    var aCold = route(0, .05, null, bone, fracture, removedCold, reveal);
    var worse = route(0, .04, null, bone, fracture, removedCold, step("EXALTED", .1, .04, null));
    var separate = route(0, .10, null, bone, fracture, anotherOmen, reveal);
    var b = branch(ids.get(1), .10);
    var c = branch(ids.get(2), .10);
    var result =
        FractureStrategies.recommend(
            start,
            List.of(plain, aSlot, aCold, worse, separate, b, c, aSlot),
            List.of(decision),
            true);
    var chosen = result.stream().filter(r -> r.fractureStrategy() != null).toList();
    assertThat(chosen)
        .extracting(Route::probability)
        .containsExactlyInAnyOrder(.075, .05, .10, .10);
    for (var r : chosen) {
      assertThat(r.fractureStrategy().successChance().probability()).isCloseTo(.325, offset(1e-14));
      if (r.steps().get(1).fracturedModifierId().equals(ids.getFirst()))
        assertThat(r.fractureStrategy().conditionalChance().probability())
            .isCloseTo(.75, offset(1e-14));
    }
    var ordinarySlot = route(0, .20, null, bone, removedSlot, bone, reveal);
    var ordinaryCold = route(0, .13, null, bone, removedCold, reveal);
    assertThat(
            FractureStrategies.recommend(
                start,
                List.of(plain, ordinarySlot, ordinaryCold, aSlot, aCold, b, c),
                List.of(decision),
                true))
        .containsExactly(plain, ordinarySlot, ordinaryCold);
  }

  /** 실제 완성률이 올라도 디바인 한도를 제외하면 동률인 전략은 숨기고, 제거 위험까지 낮춘 전략은 유지한다. */
  @Test
  void requiresAnAdvantageAfterRemovingTheDivineLimit() {
    var plain = route(0, .21, null, bone, reveal);
    var a = branch(ids.get(0), .15);
    var b = branch(ids.get(1), .12);
    var c = branch(ids.get(2), .08);
    var routes = List.of(plain, a, b, c);
    var scores = new IdentityHashMap<Route, Chance>();
    for (var row : List.of(a, b, c)) scores.put(row, new Chance(.16, null));
    scores.put(plain, new Chance(.48, null));
    assertThat(FractureStrategies.recommend(start, routes, List.of(decision), true, scores))
        .containsExactly(plain);
    scores.put(plain, new Chance(.40, null));
    var improved = FractureStrategies.recommend(start, routes, List.of(decision), true, scores);
    assertThat(improved).hasSize(4);
    assertThat(improved.getLast().fractureStrategy().successChance().probability())
        .isCloseTo(.35, offset(1e-14));
  }

  /** 결과별 두 기준이 엇갈리면 두 극단 사이의 실제 조합만 무분열을 이길 수 있다. */
  @Test
  void choosesOneImplementablePolicyThatBeatsBothBaselines() {
    var plain = route(0, .29, null, bone, reveal);
    var aCraft = branch(ids.get(0), .05);
    var bCraft = branch(ids.get(1), .05);
    var aActual = branch(ids.get(0), .135);
    var bActual = branch(ids.get(1), .133);
    var c = branch(ids.get(2), .12);
    var routes = List.of(plain, aCraft, bCraft, aActual, bActual, c);
    var crafting = new IdentityHashMap<Route, Chance>();
    crafting.put(plain, new Chance(.445, null));
    crafting.put(aCraft, new Chance(.166, null));
    crafting.put(bCraft, new Chance(.163, null));
    crafting.put(aActual, new Chance(.14, null));
    crafting.put(bActual, new Chance(.14, null));
    crafting.put(c, new Chance(.16, null));
    var result = FractureStrategies.recommend(start, routes, List.of(decision), true, crafting);
    var chosen = result.stream().filter(r -> r.fractureStrategy() != null).toList();
    // 둘 다 실제율 우선이면 한도 제외 .44, 둘 다 한도 제외 우선이면 실제율 .22로 탈락한다.
    assertThat(chosen).hasSize(3);
    assertThat(chosen.stream().map(Route::probability)).containsExactly(.05, .133, .12);
    assertThat(chosen.getFirst().steps().get(1).fracturedModifierId()).isEqualTo(ids.get(0));
    assertThat(chosen.getFirst().fractureStrategy().successChance().probability())
        .isCloseTo(.303, offset(1e-14));
    crafting.put(plain, new Chance(.47, null));
    assertThat(FractureStrategies.recommend(start, routes, List.of(decision), true, crafting))
        .containsExactly(plain);
  }

  /** 같은 교체 에센스가 무엇을 지웠는지 관측한 뒤에는 서로 다른 후속 정책을 선택할 수 있다. */
  @Test
  void retainsTwoDimensionalChoicesInsideExclusiveRemovalObservations() {
    var plain = route(0, .265, null, bone, reveal);
    var fracture = step("FRACTURING", 1d / 3, .5 / 3, ids.getFirst());
    var left = new Step("PERFECT_ESSENCE_ENHANCEMENT", List.of(), List.of(4), List.of(1), null);
    var right = new Step("PERFECT_ESSENCE_ENHANCEMENT", List.of(), List.of(4), List.of(2), null);
    var leftCraft = route(0, .02, null, bone, fracture, left, reveal);
    var leftActual = route(0, .07, null, bone, fracture, left, step("EXALTED", 1, .07, null));
    var rightCraft = route(0, .02, null, bone, fracture, right, reveal);
    var rightActual = route(0, .07, null, bone, fracture, right, step("EXALTED", 1, .07, null));
    var b = branch(ids.get(1), .09);
    var c = branch(ids.get(2), .09);
    var routes = List.of(plain, leftCraft, rightCraft, leftActual, rightActual, b, c);
    var crafting = new IdentityHashMap<Route, Chance>();
    crafting.put(plain, new Chance(.325, null));
    crafting.put(leftCraft, new Chance(.085, null));
    crafting.put(rightCraft, new Chance(.08, null));
    var result = FractureStrategies.recommend(start, routes, List.of(decision), true, crafting);
    var chosen = result.stream().filter(r -> r.fractureStrategy() != null).toList();
    assertThat(chosen).hasSize(4);
    assertThat(chosen.get(0).steps().get(2).lost()).containsExactly(1);
    assertThat(chosen.get(1).steps().get(2).lost()).containsExactly(2);
    assertThat(chosen.get(0).steps().getLast().action()).isEqualTo("REVEAL");
    assertThat(chosen.get(1).steps().getLast().action()).isEqualTo("EXALTED");
    assertThat(chosen.getFirst().fractureStrategy().successChance().probability())
        .isCloseTo(.27, offset(1e-14));
    assertThat(chosen.getFirst().fractureStrategy().conditionalChance().probability())
        .isCloseTo(.54, offset(1e-14));
  }

  /** 일부 결과·비교 기준 또는 예산이 없으면 누락된 확률을 성공이나 영으로 취급하지 않는다. */
  @Test
  void suppressesMissingBranchesMissingComparisonAndUnknownBaseline() {
    var a = branch(ids.get(0), .15);
    var b = branch(ids.get(1), .12);
    var c = branch(ids.get(2), .08);
    var plain = route(0, .21, null, bone, reveal);
    assertThat(
            FractureStrategies.recommend(start, List.of(plain, a, a, b), List.of(decision), true))
        .containsExactly(plain);
    assertThat(FractureStrategies.recommend(start, List.of(a, b, c), List.of(decision), true))
        .isEmpty();
    assertThat(
            FractureStrategies.recommend(start, List.of(plain, a, b, c), List.of(decision), false))
        .containsExactly(plain);
    var unknown = route(0, null, null, bone, reveal);
    assertThat(
            FractureStrategies.recommend(start, List.of(unknown, a, b, c), List.of(decision), true))
        .containsExactly(unknown);
  }

  /** 보유 목표 셋과 마지막 미공개 슬롯에서는 절사할 자리가 없다. 비목표를 더하면 그 자리를 바꿀 확률만 무분열 비교에 들어간다. */
  @Test
  void hiddenRemovalCannotBlockAFractureButAnExpendableAffixCan() {
    var moves = new RecipeMoves(fixture.workbench);
    var trace = new RecipeRoutePlanner.SearchTrace();
    var target = Set.of("amulet:suffix:of-haast");
    var unavailable = moves.whittlingHitUpperBound(decision, ids, target, false, trace);
    assertThat(unavailable).isEqualTo(Fraction.ZERO);
    assertThat(moves.whittlingHitUpperBound(decision, ids, target, true, trace))
        .isEqualTo(Fraction.ZERO);
    assertThat(trace.whittlingBoundPoolReads).isZero();

    var withExpendable =
        fixture
            .item(ItemState.Rarity.RARE, ids.get(0), ids.get(1), ids.get(2), "amulet:prefix:azure")
            .withDesecrated(decision.desecrated());
    var available = moves.whittlingHitUpperBound(withExpendable, ids, target, false, trace);
    assertThat(trace.whittlingBoundPoolReads).isOne();
    assertThat(available.numerator()).isPositive();
    // 뼈까지 도달할 확률 1/2을 반영해, 허용·불허 두 상한 사이에 있는 분열 전략을 비교한다.
    var cap = .5 * available.numerator().doubleValue() / available.denominator().doubleValue();
    var plain = route(0, cap / 4, null, bone, reveal);
    var routes =
        List.of(
            plain,
            branch(ids.get(0), cap / 6),
            branch(ids.get(1), cap / 6),
            branch(ids.get(2), cap / 6));
    var noChance =
        route(0, null, new ProbabilityBounds(0, unavailable.numerator().doubleValue()), bone);
    assertThat(
            FractureStrategies.recommend(
                start, routes, List.of(decision), true, Map.of(), List.of(noChance)))
        .filteredOn(r -> r.fractureStrategy() != null)
        .hasSize(3);
    var possible = route(0, null, new ProbabilityBounds(0, cap), bone);
    assertThat(
            FractureStrategies.recommend(
                start, routes, List.of(decision), true, Map.of(), List.of(possible)))
        .containsExactly(plain);
  }

  /** 같은 카드에서 생략한 미확정 행동이 비교 상한을 바꿀 때에만 분열 추천을 보류한다. */
  @Test
  void boundsTheMissingOrdinaryPolicyOnItsOwnCard() {
    var plain = route(0, .21, null, bone, reveal);
    var routes =
        List.of(plain, branch(ids.get(0), .15), branch(ids.get(1), .12), branch(ids.get(2), .08));
    var other = route(1, null, new ProbabilityBounds(0, 1), bone);
    var weaker = route(0, null, new ProbabilityBounds(0, .3), bone);
    var stronger = route(0, null, new ProbabilityBounds(0, .4), bone);
    var improved =
        FractureStrategies.recommend(
            start, routes, List.of(decision), true, Map.of(), List.of(other, weaker));
    assertThat(improved).hasSize(4);
    assertThat(improved.getLast().fractureStrategy().baselineChance().probabilityBounds())
        .isEqualTo(new ProbabilityBounds(.21, .3));
    assertThat(
            FractureStrategies.recommend(
                start, routes, List.of(decision), true, Map.of(), List.of(stronger)))
        .containsExactly(plain);
  }

  /** 같은 시작점에서 준비를 우회하는 무분열 경로, 준비 방향의 대표 수치가 다른 무분열 경로도 비교한다. */
  @Test
  void considersBypassAndDoesNotMatchOnDisplayAnnotations() {
    var a = branch(ids.get(0), .1);
    var b = branch(ids.get(1), .1);
    var c = branch(ids.get(2), .1);
    var plain = route(0, .11, null, step("Preserved_Collarbone", .45, .45, null), reveal);
    var winning =
        FractureStrategies.recommend(start, List.of(plain, a, b, c), List.of(decision), true);
    assertThat(winning).hasSize(4);
    var bypass = route(0, .35, null, step("EXALTED", .35, .35, null));
    assertThat(
            FractureStrategies.recommend(
                start, List.of(plain, bypass, a, b, c), List.of(decision), true))
        .containsExactly(plain, bypass);
    var tied = route(0, .3, null, bone, reveal);
    assertThat(FractureStrategies.recommend(start, List.of(tied, a, b, c), List.of(decision), true))
        .containsExactly(tied);
  }

  /** 서로 다른 실제 아이템이나 다른 비율로 도달했던 뼈의 결과는 하나의 분열 추첨으로 합치지 않는다. */
  @Test
  void doesNotCombineDistinctIncomingStatesOrMasses() {
    var plain = route(0, .2, null, bone, reveal);
    var a = branch(ids.get(0), .1);
    var b = branch(ids.get(1), .1);
    var c = branch(ids.get(2), .1);
    var otherState =
        decision.withDesecrated(
            List.of(new ItemState.DesecratedSlot("bone", AffixType.PREFIX, null)));
    var elsewhere =
        new Route(0, c.order(), c.steps(), c.probability(), List.of(1, 1, 1), null, false);
    assertThat(
            FractureStrategies.recommend(
                start, List.of(plain, a, b, elsewhere), List.of(decision, otherState), true))
        .containsExactly(plain);
    var otherMass = route(0, .1, null, bone, step("FRACTURING", 1d / 3, .11, ids.get(2)), reveal);
    assertThat(
            FractureStrategies.recommend(
                start, List.of(plain, a, b, otherMass), List.of(decision), true))
        .containsExactly(plain);
  }

  /** 분열 하한이 무분열 상한을 넘을 때만 권고하고 구간을 정확한 확률처럼 표시하지 않는다. */
  @Test
  void boundsMustProveStrictImprovement() {
    var weak =
        route(
            0,
            null,
            new ProbabilityBounds(.10, .14),
            bone,
            step("FRACTURING", 1d / 3, .5 / 3, ids.getFirst()),
            reveal);
    var b = branch(ids.get(1), .12);
    var c = branch(ids.get(2), .08);
    var plain = route(0, null, new ProbabilityBounds(.2, .29), bone, reveal);
    var result =
        FractureStrategies.recommend(start, List.of(plain, weak, b, c), List.of(decision), true);
    var rec = result.get(1).fractureStrategy();
    assertThat(rec.successChance().probability()).isNull();
    assertThat(rec.successChance().probabilityBounds().lower()).isCloseTo(.30, offset(1e-14));
    assertThat(rec.successChance().probabilityBounds().upper()).isCloseTo(.34, offset(1e-14));
    assertThat(rec.conditionalChance().probabilityBounds().lower()).isCloseTo(.6, offset(1e-14));
    var overlaps = route(0, null, new ProbabilityBounds(.21, .31), bone, reveal);
    assertThat(
            FractureStrategies.recommend(
                start, List.of(overlaps, weak, b, c), List.of(decision), true))
        .containsExactly(overlaps);
    var narrow =
        route(
            0,
            null,
            new ProbabilityBounds(.0125, Math.nextUp(.0125)),
            bone,
            step("FRACTURING", 1d / 3, .5 / 3, ids.getFirst()),
            reveal);
    var weaker = route(0, .1, null, bone, reveal);
    var rounded =
        FractureStrategies.recommend(start, List.of(weaker, narrow, b, c), List.of(decision), true)
            .getLast()
            .fractureStrategy()
            .successChance();
    assertThat(rounded.probability()).isNull();
    assertThat(rounded.probabilityBounds().lower()).isLessThan(rounded.probabilityBounds().upper());
  }
}
