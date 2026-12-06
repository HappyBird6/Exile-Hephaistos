package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import com.poe2craft.shared.crafting.domain.BasicCurrencyFixture;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RecipeExaltFinishTest {
  private final BasicCurrencyFixture fixture = new BasicCurrencyFixture();

  @Test
  void countsBothOrdersAgainstTheFullWeightedPool() {
    var card = card("a", "b");
    var start = fixture.item(ItemState.Rarity.RARE, List.of());
    var simulator = workbench();
    var result =
        RecipeRoutePlanner.calculate(
            simulator, start, List.of(card), this::goal, 10000, true, null);
    var routes =
        result.routes().stream()
            .filter(r -> Integer.valueOf(0).equals(r.exaltFinishFrom()))
            .filter(r -> r.steps().stream().allMatch(step -> step.omens().isEmpty()))
            .toList();
    assertThat(routes).hasSize(1);
    var finish = routes.getFirst();
    assertThat(finish.steps())
        .extracting(RecipeRoutePlanner.Step::action)
        .containsExactly("EXALTED", "EXALTED");
    // Initial weights a=1, b=3, p=2, s=4. The first hit removes its own group.
    double expected = (1.0 / 10) * (3.0 / 9) + (3.0 / 10) * (1.0 / 7);
    assertThat(finish.probability()).isCloseTo(expected, offset(1e-15));

    var replay =
        RecipeRoutePlanner.evaluateFixed(
            simulator,
            start,
            card,
            this::goal,
            10000,
            true,
            null,
            finish.steps(),
            null,
            null,
            ignored -> true,
            0);
    assertThat(replay.routes())
        .singleElement()
        .satisfies(route -> assertThat(route.probability()).isCloseTo(expected, offset(1e-15)));
  }

  @Test
  void usesOneDoubleExaltWithTheActualLastSlotDistribution() {
    var card = card("a", "b");
    var start =
        fixture.item(
            ItemState.Rarity.RARE,
            List.of(
                fixture.mod("p1", 1),
                fixture.mod("p2", 1),
                fixture.mod("s1", 1),
                fixture.mod("s2", 1)));
    var result =
        RecipeRoutePlanner.calculate(
            workbench(), start, List.of(card), this::goal, 10000, true, null);
    assertThat(result.routes())
        .filteredOn(r -> Integer.valueOf(0).equals(r.exaltFinishFrom()))
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.steps())
                  .singleElement()
                  .satisfies(
                      step -> {
                        assertThat(step.action()).isEqualTo("EXALTED");
                        assertThat(step.omens())
                            .containsExactly(WorkbenchOmen.GREATER_EXALTATION.id());
                      });
              // Each direction has exactly one free slot and independently admits one hit.
              assertThat(route.probability()).isCloseTo((1.0 / 3) * (3.0 / 7), offset(1e-15));
            });
  }

  @Test
  void enumeratesNumericRollsAndReplaysTheDivinePlanForMisses() {
    var start = fixture.item(ItemState.Rarity.RARE, List.of());
    var simulator = workbench(fixture.definition("a", AffixType.PREFIX, 47, 50, 1));
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of("a", List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))),
                    true,
                    false),
                card("a", "b").options().getLast()),
            0);
    java.util.function.Predicate<ItemState> matches =
        item ->
            goal(item)
                && item.explicits().stream()
                    .anyMatch(mod -> mod.modifierId().equals("a") && mod.values().get("a") >= 48);
    double tierChance = (1.0 / 10) * (3.0 / 9) + (3.0 / 10) * (1.0 / 7);
    var result =
        RecipeRoutePlanner.calculate(
            simulator, start, List.of(card), matches, 10000, false, null, Set.of("a"), null);
    var plans =
        result.routes().stream()
            .filter(route -> Integer.valueOf(0).equals(route.exaltFinishFrom()))
            .filter(route -> route.steps().stream().allMatch(step -> step.omens().isEmpty()))
            .toList();
    assertThat(plans).hasSize(2);
    var direct =
        plans.stream().filter(route -> route.steps().size() == 2).findFirst().orElseThrow();
    assertThat(direct.probability()).isCloseTo(tierChance * 0.75, offset(1e-15));
    var reroll =
        plans.stream().filter(route -> route.steps().size() == 3).findFirst().orElseThrow();
    assertThat(reroll.probability()).isCloseTo(tierChance * 0.25, offset(1e-15));
    assertThat(reroll.steps().getLast().action()).isEqualTo("DIVINE");
    assertThat(reroll.steps().getLast().chance().probability()).isEqualTo(0.75);
    assertThat(reroll.steps().getLast().expectedUses()).isCloseTo(4.0 / 3, offset(1e-15));
    assertThat(matches.test(result.states().get(reroll.stateIndices().get(1)))).isFalse();
    assertThat(matches.test(result.states().get(reroll.stateIndices().getLast()))).isTrue();

    var replay =
        RecipeRoutePlanner.evaluateFixed(
            simulator,
            start,
            card,
            matches,
            10000,
            false,
            null,
            reroll.steps(),
            Set.of("a"),
            null,
            ignored -> true,
            0);
    assertThat(replay.routes())
        .singleElement()
        .satisfies(
            route -> assertThat(route.probability()).isCloseTo(tierChance * 0.25, offset(1e-15)));
  }

  @Test
  void suppliesUncappedDivineOddsToFractureComparison() {
    int maxRoll = 4096;
    var simulator = workbench(fixture.definition("a", AffixType.PREFIX, 1, maxRoll, 1));
    var start = fixture.item(ItemState.Rarity.RARE, List.of(fixture.mod("a", 1)));
    var card = card("a", "b", "p");
    java.util.function.Predicate<ItemState> matches =
        item ->
            goal(item)
                && item.explicits().stream().anyMatch(mod -> mod.modifierId().equals("p"))
                && item.explicits().stream()
                    .anyMatch(
                        mod -> mod.modifierId().equals("a") && mod.values().get("a") == maxRoll);
    try (var fracture = mockStatic(FractureStrategies.class, CALLS_REAL_METHODS)) {
      RecipeRoutePlanner.calculate(
          simulator, start, List.of(card), matches, 100000, false, null, Set.of("a"), null);
      ArgumentCaptor<List<RecipeRoutePlanner.Route>> compared = ArgumentCaptor.captor();
      ArgumentCaptor<Map<RecipeRoutePlanner.Route, RecipeRoutePlanner.Chance>> odds =
          ArgumentCaptor.captor();
      fracture.verify(
          () ->
              FractureStrategies.recommend(
                  eq(start), compared.capture(), anyList(), anyBoolean(), odds.capture()));

      // The two orders leave the same tiers to reroll. Each Divine has a 1/4096 hit chance.
      double reachesDivine = (3.0 / 9) * (2.0 / 6) + (2.0 / 9) * (3.0 / 7);
      double withinLimit = 1 - Math.pow(1 - 1.0 / maxRoll, DivineRepeatEstimate.MAX_USES);
      assertThat(compared.getValue())
          .filteredOn(
              route ->
                  Integer.valueOf(0).equals(route.exaltFinishFrom())
                      && route.steps().getLast().action().equals("DIVINE")
                      && route.steps().stream().allMatch(step -> step.omens().isEmpty()))
          .singleElement()
          .satisfies(
              route -> {
                assertThat(route.probability())
                    .isCloseTo(reachesDivine * withinLimit, offset(1e-14));
                assertThat(odds.getValue()).containsKey(route);
                assertThat(odds.getValue().get(route).probability())
                    .isCloseTo(reachesDivine, offset(1e-15));
              });
    }
  }

  @Test
  void keepsTwoDrawsWhenTheDefaultTargetCannotRollAtPerfectGrade() {
    var base = fixture.a;
    var high =
        new ModifierDefinition(
            base.id(),
            base.name(),
            ModifierDefinition.Layer.EXPLICIT,
            base.affixType(),
            base.familyIds(),
            75,
            base.weight(),
            1,
            base.id(),
            base.stats(),
            Set.of(),
            "test:perfect");
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of("a", List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L)))),
                card("a", "b").options().getLast()),
            0);
    var start =
        fixture.item(
            ItemState.Rarity.RARE,
            List.of(
                fixture.mod("p1", 1),
                fixture.mod("p2", 1),
                fixture.mod("s1", 1),
                fixture.mod("s2", 1)));
    // A low tier is still eligible at Perfect grade if it is the highest tier of its family.
    var highSuffix =
        new ModifierDefinition(
            "b-high",
            "b-high",
            ModifierDefinition.Layer.EXPLICIT,
            AffixType.SUFFIX,
            fixture.b.familyIds(),
            75,
            fixture.b.weight(),
            1,
            "b-high",
            fixture.b.stats(),
            Set.of(),
            "test:perfect-suffix");
    var simulator = workbench(high, highSuffix);
    assertThat(simulator.pool(start, WorkbenchCurrency.PERFECT_EXALTED, null))
        .extracting(ModifierDefinition::id)
        .contains("a", "b-high")
        .doesNotContain("b");
    var result =
        RecipeRoutePlanner.calculate(
            simulator, start, List.of(card), this::goal, 10000, true, null);
    var finishes =
        result.routes().stream()
            .filter(route -> Integer.valueOf(0).equals(route.exaltFinishFrom()))
            .toList();
    assertThat(finishes)
        .isNotEmpty()
        .allSatisfy(
            route -> {
              assertThat(route.steps())
                  .extracting(RecipeRoutePlanner.Step::action)
                  .containsExactly("PERFECT_EXALTED", "EXALTED");
              assertThat(route.steps().getLast().omens()).isEmpty();
              assertThat(route.probability()).isPositive();
            });
    assertThat(finishes)
        .extracting(route -> route.steps().stream().map(RecipeRoutePlanner.Step::omens).toList())
        .doesNotHaveDuplicates();
  }

  @Test
  void preservesDirectionalPlansThatRemoveOffSideWeight() {
    var start = fixture.item(ItemState.Rarity.RARE, List.of());
    var card = card("a", "p");
    var result =
        RecipeRoutePlanner.calculate(
            workbench(),
            start,
            List.of(card),
            item ->
                item.explicits().stream()
                    .map(ModifierInstance::modifierId)
                    .toList()
                    .containsAll(Set.of("a", "p")),
            10000,
            true,
            null);
    var directions = List.of(WorkbenchOmen.SINISTRAL_EXALTATION.id());
    var plans =
        result.routes().stream()
            .filter(route -> Integer.valueOf(0).equals(route.exaltFinishFrom()))
            .toList();
    assertThat(plans)
        .anySatisfy(
            route -> {
              assertThat(route.steps()).allMatch(step -> step.omens().equals(directions));
              assertThat(route.probability()).isOne();
            });
    assertThat(plans)
        .anySatisfy(
            route -> {
              assertThat(route.steps()).allMatch(step -> step.omens().isEmpty());
              assertThat(route.probability()).isBetween(0.0, 0.99);
            });
  }

  private RouteCards.Card card(String... ids) {
    var draw = new RouteCards.Source("B", null, RouteCards.Frequency.M);
    return new RouteCards.Card(
        java.util.stream.IntStream.range(0, ids.length)
            .mapToObj(i -> new RouteCards.Option(i + 1, Map.of(ids[i], List.of(draw))))
            .toList(),
        0);
  }

  private WorkbenchSimulator workbench() {
    return workbench(fixture.a);
  }

  private WorkbenchSimulator workbench(ModifierDefinition a, ModifierDefinition... extra) {
    var p = AffixType.PREFIX;
    var s = AffixType.SUFFIX;
    var definitions =
        new ArrayList<>(
            List.of(
                fixture.implicit,
                a,
                fixture.b,
                fixture.definition("p", p, 1, 1, 2),
                fixture.definition("s", s, 1, 1, 4),
                fixture.definition("p1", p, 1, 1, 0),
                fixture.definition("p2", p, 1, 1, 0),
                fixture.definition("s1", s, 1, 1, 0),
                fixture.definition("s2", s, 1, 1, 0)));
    definitions.addAll(List.of(extra));
    var catalog = fixture.catalog(definitions);
    return new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
  }

  private boolean goal(ItemState item) {
    return item.explicits().stream()
        .map(ModifierInstance::modifierId)
        .toList()
        .containsAll(Set.of("a", "b"));
  }
}
