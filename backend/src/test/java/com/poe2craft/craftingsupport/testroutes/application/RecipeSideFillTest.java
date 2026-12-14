package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.shared.crafting.domain.QualityLimitRules;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.probability.Fraction;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RecipeSideFillTest {
  private final RecipeTransitionsTest fixture = new RecipeTransitionsTest();

  private RouteCards.Option ordinary(int number, String id) {
    return new RouteCards.Option(
        number, Map.of(id, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))));
  }

  private final RouteCards.Option cap =
      new RouteCards.Option(
          2,
          Map.of(
              QualityLimitRules.BREACH_ID,
              List.of(new RouteCards.Source("C", "ESSENCE_BREACH", null))));

  @Test
  void fillsLastPrefixBeforeUndirectedEssenceAndPreservesOppositeGoal() {
    var start =
        fixture.item(ItemState.Rarity.RARE, fixture.life, "amulet:prefix:azure", fixture.strength);
    var card = new RouteCards.Card(List.of(ordinary(1, fixture.strength), cap), 0);
    var draw =
        new RecipeRoutePlanner.Step(
            "EXALTED",
            List.of(WorkbenchOmen.SINISTRAL_EXALTATION.id()),
            List.of(),
            List.of(),
            null);
    var essence =
        new RecipeRoutePlanner.Step("ESSENCE_BREACH", List.of(), List.of(2), List.of(), null);
    var found =
        RecipeRoutePlanner.calculate(
            fixture.workbench, start, List.of(card), s -> true, 100000, true, null);
    var route =
        found.routes().stream()
            .filter(
                r ->
                    r.steps().size() == 2
                        && r.steps().getFirst().action().equals(draw.action())
                        && r.steps().getFirst().omens().equals(draw.omens())
                        && r.steps().getLast().action().equals(essence.action())
                        && r.steps().getLast().omens().isEmpty())
            .findFirst()
            .orElseThrow();
    assertThat(route.probability()).isOne();
    assertThat(route.steps()).allSatisfy(step -> assertThat(step.chance().probability()).isOne());
    assertThat(found.states().get(route.stateIndices().getLast()).explicits())
        .extracting(ModifierInstance::modifierId)
        .contains(fixture.strength, QualityLimitRules.BREACH_ID);
    var replay =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench, start, card, s -> true, 100000, true, null, List.of(draw, essence));
    assertThat(replay.routes().getFirst().probability()).isEqualTo(route.probability());
  }

  @Test
  void hittingAnotherTargetDuringFillKeepsBothTheDrawAndItsRemovalRisk() {
    var start =
        fixture.item(ItemState.Rarity.RARE, fixture.life, "amulet:prefix:azure", fixture.strength);
    var direction = WorkbenchOmen.SINISTRAL_EXALTATION;
    var pool = fixture.workbench.pool(start, WorkbenchCurrency.EXALTED, direction);
    String spirit = "amulet:prefix:countess";
    var definition = pool.stream().filter(d -> d.id().equals(spirit)).findFirst().orElseThrow();
    double hit =
        definition.weight() / (double) pool.stream().mapToLong(ModifierDefinition::weight).sum();
    var card =
        new RouteCards.Card(List.of(ordinary(1, fixture.strength), cap, ordinary(3, spirit)), 0);
    var draw =
        new RecipeRoutePlanner.Step(
            "EXALTED", List.of(direction.id()), List.of(3), List.of(), null);
    var replace =
        new RecipeRoutePlanner.Step("ESSENCE_BREACH", List.of(), List.of(2), List.of(), null);
    var replay =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench, start, card, s -> true, 100000, true, null, List.of(draw, replace));
    assertThat(replay.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.probability())
                  .isCloseTo(hit * 2 / 3, org.assertj.core.data.Offset.offset(1e-12));
              assertThat(route.lucky()).isFalse();
              assertThat(replay.states().get(route.stateIndices().getLast()).explicits())
                  .extracting(ModifierInstance::modifierId)
                  .contains(fixture.strength, spirit, QualityLimitRules.BREACH_ID);
            });
  }

  @Test
  void doesNotFillNewRemovalCandidatesWhenTheCraftedLimitIsOccupied() {
    var board = fixture.item(ItemState.Rarity.RARE, QualityLimitRules.BREACH_ID, fixture.strength);
    var defence =
        new RouteCards.Option(
            2,
            Map.of(
                fixture.defences,
                List.of(new RouteCards.Source("C", "PERFECT_ESSENCE_ENHANCEMENT", null))));
    var card = new RouteCards.Card(List.of(ordinary(1, fixture.strength), defence), 0);
    var fill =
        new RecipeMoves(fixture.workbench)
            .choices(board, card, Map.of(1, fixture.strength), false, false);
    assertThat(fill).noneMatch(c -> c.purpose() == RecipeMoves.Purpose.FILL_REPLACEMENT_SIDE);
  }

  @Test
  void fullResultSideHasIdenticalDirectedRemovalWeightsAndReplaysEitherChoice() {
    var start =
        fixture.item(
            ItemState.Rarity.RARE,
            fixture.life,
            "amulet:prefix:azure",
            "amulet:prefix:countess",
            fixture.strength);
    var goals = Set.of(QualityLimitRules.BREACH_ID);
    var direction = WorkbenchOmen.SINISTRAL_CRYSTALLISATION;
    var material = "ESSENCE_BREACH";
    var draw = new RecipeTransitions(fixture.workbench, true);
    var plain = draw.successors(start, material, Set.of(), goals, 100);
    assertThat(plain.complete()).isTrue();
    assertThat(plain.outcomes()).hasSize(3);
    assertThat(draw.successors(start, material, Set.of(direction), goals, 100)).isEqualTo(plain);
    assertThat(
            draw.successors(
                    start, material, Set.of(WorkbenchOmen.DEXTRAL_CRYSTALLISATION), goals, 100)
                .outcomes())
        .isEmpty();
    var card = new RouteCards.Card(List.of(ordinary(1, fixture.strength), cap), 0);
    for (var omens : List.of(List.<String>of(), List.of(direction.id()))) {
      var step = new RecipeRoutePlanner.Step(material, omens, List.of(2), List.of(), null);
      var replay =
          RecipeRoutePlanner.evaluateFixed(
              fixture.workbench, start, card, s0 -> true, 100000, true, null, List.of(step));
      assertThat(replay.routes())
          .singleElement()
          .satisfies(r -> assertThat(r.probability()).isOne());
    }
  }

  @Test
  void finishingFillPreservesTheExactMassForEachObservableBoard() {
    var start = fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength);
    var goals = Set.of(fixture.life, fixture.strength, QualityLimitRules.BREACH_ID);
    var card =
        new RouteCards.Card(
            List.of(ordinary(1, fixture.strength), cap, ordinary(3, fixture.life)), 0);
    var groups = new RecipeStateGroups(fixture.catalog, card, goals, true, Set.of(), false);
    var omens = Set.of(WorkbenchOmen.GREATER_EXALTATION, WorkbenchOmen.SINISTRAL_EXALTATION);
    var draws = new RecipeTransitions(fixture.workbench, true);
    var raw = draws.successors(start, "EXALTED", omens, goals, 100000);
    var folded =
        draws.finishingFill(start, WorkbenchCurrency.EXALTED, omens, goals, 100000, groups);
    assertThat(raw.complete()).isTrue();
    assertThat(folded.complete()).isTrue();
    assertThat(folded.outcomes()).hasSizeLessThan(raw.outcomes().size());
    var expected = new HashMap<ItemState, Fraction>();
    for (var o : raw.outcomes()) {
      var key = groups.terminalKey(o.state());
      expected.merge(key == null ? o.state() : key, o.probability(), Fraction::add);
    }
    var actual = new HashMap<ItemState, Fraction>();
    for (var o : folded.outcomes()) {
      var key = groups.terminalKey(o.state());
      actual.put(key == null ? o.state() : key, o.probability());
    }
    assertThat(actual).isEqualTo(expected);
  }

  @Test
  void combinesTwoDrawsOnlyWhenFillingProtectsAnActualGoal() {
    String cold = "amulet:suffix:of-the-penguin";
    var board = fixture.item(ItemState.Rarity.RARE, fixture.life, fixture.strength, cold);
    var start =
        RecipeStateGroups.withAffixes(
            board,
            board.rarity(),
            board.explicits().stream()
                .map(
                    mod ->
                        mod.modifierId().equals(fixture.life)
                            ? new ModifierInstance(mod.modifierId(), mod.values(), true)
                            : mod)
                .toList());
    var moves = new RecipeMoves(fixture.workbench);
    // 1.0 균열의 에센스는 새 분열을 부여하므로 이미 분열된 생명력과 공존할 수 없다.
    var held = Map.of(1, fixture.strength, 3, fixture.life, 4, cold);
    assertThat(
            new RecipeTransitions(fixture.workbench, true)
                .successors(
                    start, "ESSENCE_BREACH", Set.of(), Set.of(QualityLimitRules.BREACH_ID), 100)
                .outcomes())
        .isEmpty();
    var material = "PERFECT_ESSENCE_ENHANCEMENT";
    var enhancement =
        new RouteCards.Option(
            2, Map.of(fixture.defences, List.of(new RouteCards.Source("C", material, null))));
    var card =
        new RouteCards.Card(
            List.of(
                ordinary(1, fixture.strength),
                enhancement,
                ordinary(3, fixture.life),
                ordinary(4, cold)),
            0);
    var fill = moves.choices(start, card, held, false, false);
    assertThat(fill)
        .anyMatch(
            c ->
                c.purpose() == RecipeMoves.Purpose.FILL_REPLACEMENT_SIDE
                    && c.move()
                        .omens()
                        .containsAll(
                            List.of(
                                WorkbenchOmen.SINISTRAL_EXALTATION,
                                WorkbenchOmen.GREATER_EXALTATION)));
    var draw =
        new RecipeRoutePlanner.Step(
            "EXALTED",
            List.of(WorkbenchOmen.GREATER_EXALTATION.id(), WorkbenchOmen.SINISTRAL_EXALTATION.id())
                .stream()
                .sorted()
                .toList(),
            List.of(),
            List.of(),
            null);
    var replace = new RecipeRoutePlanner.Step(material, List.of(), List.of(2), List.of(), null);
    var replay =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench, start, card, s -> true, 100000, true, null, List.of(draw, replace));
    assertThat(replay.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.probability()).isOne();
              assertThat(replay.states().get(route.stateIndices().getLast()).explicits())
                  .hasSize(5)
                  .extracting(ModifierInstance::modifierId)
                  .contains(fixture.strength, fixture.life, cold, fixture.defences);
            });
    var found =
        RecipeRoutePlanner.calculate(
            fixture.workbench, start, List.of(card), s -> true, 100000, true, null);
    assertThat(found.complete()).isTrue();
    assertThat(found.routes())
        .anyMatch(
            route ->
                route.steps().size() == 2
                    && route.steps().getFirst().omens().equals(draw.omens())
                    && route.steps().getLast().action().equals(replace.action())
                    && route.steps().getLast().omens().isEmpty()
                    && route.probability().equals(1.0));
    var withoutGoal =
        moves.choices(start, new RouteCards.Card(List.of(enhancement), 0), Map.of(), false, false);
    assertThat(withoutGoal)
        .noneMatch(c -> c.purpose() == RecipeMoves.Purpose.FILL_REPLACEMENT_SIDE);
  }
}
