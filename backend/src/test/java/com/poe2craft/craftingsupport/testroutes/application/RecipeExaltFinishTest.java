package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

import com.poe2craft.shared.crafting.domain.BasicCurrencyFixture;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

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

  private RouteCards.Card card(String... ids) {
    var draw = new RouteCards.Source("B", null, RouteCards.Frequency.M);
    return new RouteCards.Card(
        java.util.stream.IntStream.range(0, ids.length)
            .mapToObj(i -> new RouteCards.Option(i + 1, Map.of(ids[i], List.of(draw))))
            .toList(),
        0);
  }

  private WorkbenchSimulator workbench() {
    var p = AffixType.PREFIX;
    var s = AffixType.SUFFIX;
    var catalog =
        fixture.catalog(
            List.of(
                fixture.implicit,
                fixture.a,
                fixture.b,
                fixture.definition("p", p, 1, 1, 2),
                fixture.definition("s", s, 1, 1, 4),
                fixture.definition("p1", p, 1, 1, 0),
                fixture.definition("p2", p, 1, 1, 0),
                fixture.definition("s1", s, 1, 1, 0),
                fixture.definition("s2", s, 1, 1, 0)));
    return new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
  }

  private boolean goal(ItemState item) {
    return item.explicits().stream()
        .map(ModifierInstance::modifierId)
        .toList()
        .containsAll(Set.of("a", "b"));
  }
}
