package com.poe2craft.craftingsupport.testroutes.application;

import static com.poe2craft.shared.item.ModifierDefinition.AffixType.PREFIX;
import static com.poe2craft.shared.item.ModifierDefinition.AffixType.SUFFIX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.SolarAmulet;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import com.poe2craft.shared.probability.Fraction;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class RecipeTerminalTierTest {
  private static final Set<String> TIERS = Set.of("chaos1", "chaos2", "chaos3");
  private static final RouteCards.Source EXALT =
      new RouteCards.Source("B", "EXALTED", RouteCards.Frequency.M);
  private final ItemCatalog.Metadata reference = ItemCatalogLoader.loadDefault().metadata();
  private final ItemCatalog catalog =
      new ItemCatalog(
          new ItemCatalog.Metadata(
              "terminal-tier-test",
              reference.retrievedAt(),
              reference.sourceUrl(),
              "POE2DB_AS_PUBLISHED",
              reference.rawSha256(),
              reference.detailsSha256(),
              3,
              6,
              40,
              100),
          new ItemCatalog.BaseItem("terminal-tier-test", "Fixture", "test", "", 1, 1, 3, 3),
          List.of(
              modifier("chaos1", SUFFIX, "chaos", 1, 70, 2),
              modifier("chaos2", SUFFIX, "chaos", 2, 45, 3),
              modifier("chaos3", SUFFIX, "chaos", 3, 25, 5),
              modifier("chaos4", SUFFIX, "chaos", 4, 10, 15),
              modifier("fire", SUFFIX, "fire", 1, 60, 25),
              modifier("cold", SUFFIX, "cold", 1, 60, 50),
              modifier("life", PREFIX, "life", 3, 60, 25),
              modifier("mana", PREFIX, "mana", 1, 25, 10),
              modifier("ward", PREFIX, "ward", 1, 20, 5)));
  private final WorkbenchSimulator workbench =
      new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
  private final RouteCards.Option resistance = option(1, TIERS);
  private final RouteCards.Option fire = option(2, Set.of("fire"));

  @Test
  void sumsEligibleWeightsAndUsesTheLowestTierActuallyInThePool() {
    var state = item("life", "mana", "ward");
    for (var omens : List.of(Set.<WorkbenchOmen>of(), Set.of(WorkbenchOmen.DEXTRAL_EXALTATION))) {
      var exact = draw(state, "EXALTED", omens, List.of(resistance), false);
      var grouped = draw(state, "EXALTED", omens, List.of(resistance), true);
      assertThat(exact.outcomes()).hasSize(6);
      assertThat(grouped.outcomes()).hasSize(4);
      assertThat(mass(grouped, this::hasChaosTarget)).isEqualTo(Fraction.of(10, 100));
      assertThat(mass(grouped, this::hasChaosTarget)).isEqualTo(mass(exact, this::hasChaosTarget));
      assertThat(mass(grouped, o -> !hasChaosTarget(o))).isEqualTo(Fraction.of(90, 100));
      assertThat(grouped.outcomes().getFirst().state().explicits())
          .extracting(ModifierInstance::modifierId)
          .contains("chaos3");

      var greaterExact = draw(state, "GREATER_EXALTED", omens, List.of(resistance), false);
      var greaterGrouped = draw(state, "GREATER_EXALTED", omens, List.of(resistance), true);
      assertThat(mass(greaterGrouped, this::hasChaosTarget)).isEqualTo(Fraction.of(5, 80));
      assertThat(mass(greaterGrouped, this::hasChaosTarget))
          .isEqualTo(mass(greaterExact, this::hasChaosTarget));
      assertThat(greaterGrouped.outcomes().getFirst().state().explicits())
          .extracting(ModifierInstance::modifierId)
          .contains("chaos2");
    }
    var oneSlot = item("life", "mana", "ward", "fire", "cold");
    var grouped = draw(oneSlot, "EXALTED", Set.of(), List.of(resistance), true);
    assertThat(mass(grouped, this::hasChaosTarget)).isEqualTo(Fraction.of(10, 25));
    assertThat(mass(grouped, this::hasChaosTarget))
        .isEqualTo(
            mass(
                draw(oneSlot, "EXALTED", Set.of(), List.of(resistance), false),
                this::hasChaosTarget));
  }

  @Test
  void sumsOnlyTheFinalDrawOfAnExaltSequenceAndKeepsIntermediateTiersForWhittling() {
    var state = item("mana");
    for (var omens :
        List.of(
            Set.of(WorkbenchOmen.GREATER_EXALTATION),
            Set.of(WorkbenchOmen.GREATER_EXALTATION, WorkbenchOmen.DEXTRAL_EXALTATION))) {
      Predicate<RecipeTransitions.Outcome> hit =
          outcome -> hasChaosTarget(outcome) && ids(outcome).contains("fire");
      var options = List.of(resistance, fire);
      var exact = draw(state, "EXALTED", omens, options, false);
      var grouped = draw(state, "EXALTED", omens, options, true);
      assertThat(mass(grouped, hit)).isEqualTo(mass(exact, hit)).isNotEqualTo(Fraction.ZERO);
      assertThat(mass(grouped, outcome -> true)).isEqualTo(Fraction.ONE);
      assertThat(grouped.outcomes()).hasSizeLessThan(exact.outcomes().size());
    }

    var exact = draw(state, "EXALTED", Set.of(), List.of(resistance), false);
    assertThat(exact.outcomes().stream().filter(this::hasChaosTarget).map(this::ids))
        .containsExactlyInAnyOrder(
            Set.of("mana", "chaos1"), Set.of("mana", "chaos2"), Set.of("mana", "chaos3"));
    var transitions = new RecipeTransitions(workbench, true);
    Fraction recoverable = Fraction.ZERO;
    for (var hit : exact.outcomes()) {
      if (!hasChaosTarget(hit)) continue;
      var recovery =
          transitions.successors(hit.state(), "CHAOS", Set.of(WorkbenchOmen.WHITTLING), TIERS, 100);
      assertThat(recovery.complete()).as(recovery.unverifiedReason()).isTrue();
      recoverable =
          recoverable.add(
              hit.probability()
                  .multiply(
                      mass(recovery, outcome -> outcome.removedModifierIds().contains("mana"))));
    }
    // T1 and T2 retain resistance; T3's level ties mana and only half its mass survives.
    assertThat(recoverable).isEqualTo(Fraction.of(15, 260));
    assertThat(transitions.successors(state, "EXALTED", Set.of(), TIERS, 1).complete()).isFalse();
  }

  @Test
  void doubleExaltBuildsOneSecondPoolForAllTiersInTheSameFamily() {
    for (boolean directional : List.of(false, true)) {
      var observed = spy(workbench);
      var transitions = new RecipeTransitions(observed, true, Set.of(), List.of(resistance, fire));
      var state = item("mana");
      var omens =
          directional
              ? Set.of(WorkbenchOmen.GREATER_EXALTATION, WorkbenchOmen.DEXTRAL_EXALTATION)
              : Set.of(WorkbenchOmen.GREATER_EXALTATION);
      var targets = Set.of("chaos1", "chaos2", "chaos3", "fire");
      var law = transitions.successors(state, "EXALTED", omens, targets, 100, true, Map.of(), true);

      assertThat(law.complete()).isTrue();
      assertThat(mass(law, outcome -> true)).isEqualTo(Fraction.ONE);
      // The first pool is separate. The four resistance tiers share one second pool.
      if (directional) verify(observed, times(4)).pool(any(), any(), any());
      else verify(observed, times(6)).exaltSequencePool(any(), any(), any(), any());

      var limited =
          transitions.successors(state, "EXALTED", omens, targets, 12, true, Map.of(), true);
      assertThat(limited.complete()).isFalse();
      assertThat(limited.outcomes()).containsExactlyElementsOf(law.outcomes().subList(0, 12));
    }
  }

  @Test
  void aFixedExaltFinishSharesStatesOnlyBetweenIdenticalSuccessorPools() {
    var state = item("life", "mana", "ward");
    var steps =
        List.of(
            new RecipeRoutePlanner.Step("EXALTED", List.of(), List.of(1), List.of(), null),
            new RecipeRoutePlanner.Step("EXALTED", List.of(), List.of(2), List.of(), null));
    var card = new RouteCards.Card(List.of(resistance, fire), 0);
    var route =
        RecipeRoutePlanner.evaluateFixed(
            workbench,
            state,
            card,
            end ->
                end.explicits().stream().anyMatch(m -> TIERS.contains(m.modifierId()))
                    && end.explicits().stream().anyMatch(m -> m.modifierId().equals("fire")),
            100,
            true,
            null,
            steps,
            Set.of(),
            null,
            null,
            0);
    var rawFirst = draw(state, "EXALTED", Set.of(), List.of(resistance, fire), false);
    Fraction expected = Fraction.ZERO;
    for (var first : rawFirst.outcomes()) {
      if (!hasChaosTarget(first) && !ids(first).contains("fire")) continue;
      var rawSecond = draw(first.state(), "EXALTED", Set.of(), List.of(resistance, fire), false);
      expected =
          expected.add(
              first
                  .probability()
                  .multiply(
                      mass(rawSecond, hit -> hasChaosTarget(hit) && ids(hit).contains("fire"))));
    }
    assertThat(route.routes())
        .singleElement()
        .satisfies(
            method -> {
              assertThat(method.probability())
                  .isEqualTo(RecipeRoutePlanner.decimal(expectedProbability()));
              var displayed = route.states().get(method.stateIndices().getLast());
              assertThat(displayed.explicits())
                  .extracting(ModifierInstance::modifierId)
                  .contains("chaos3", "fire");
            });
    assertThat(expected).isEqualTo(expectedProbability());
    assertThat(route.trace().actions.get("EXALTED").outcomes).isEqualTo(4);
  }

  private static Fraction expectedProbability() {
    return Fraction.of(10, 100)
        .multiply(Fraction.of(25, 75))
        .add(Fraction.of(25, 100).multiply(Fraction.of(10, 75)));
  }

  @Test
  void keepsDistinctGoalMembershipAndDoesNotUseAnUnconfirmedPool() {
    var state = item("life", "mana", "ward");
    var options = List.of(resistance, option(2, Set.of("chaos1")));
    var grouped = draw(state, "EXALTED", Set.of(), options, true);
    assertThat(mass(grouped, outcome -> ids(outcome).contains("chaos1")))
        .isEqualTo(Fraction.of(2, 100));
    assertThat(mass(grouped, outcome -> ids(outcome).contains("chaos3")))
        .isEqualTo(Fraction.of(8, 100));

    var pending = ItemCatalogLoader.loadDefault();
    var normal = SolarAmulet.initial(pending, 82, 15);
    var rare =
        new ItemState(
            normal.snapshotId(),
            normal.baseItemId(),
            normal.itemLevel(),
            ItemState.Rarity.RARE,
            normal.implicits(),
            List.of(),
            Set.of());
    var draws =
        new RecipeTransitions(
            new WorkbenchSimulator(pending, new CraftingEngine(pending)), true, Set.of(), options);
    var exact = draws.successors(rare, "EXALTED", Set.of(), TIERS, 100, true, Map.of(), false);
    var terminal = draws.successors(rare, "EXALTED", Set.of(), TIERS, 100, true, Map.of(), true);
    assertThat(terminal).isEqualTo(exact);
    assertThat(terminal.outcomes()).isEmpty();
  }

  private RecipeTransitions.Law draw(
      ItemState item,
      String currency,
      Set<WorkbenchOmen> omens,
      List<RouteCards.Option> options,
      boolean terminal) {
    var transitions = new RecipeTransitions(workbench, true, Set.of(), options);
    var targets =
        options.stream().flatMap(o -> o.tiers().keySet().stream()).collect(Collectors.toSet());
    var law = transitions.successors(item, currency, omens, targets, 100, true, Map.of(), terminal);
    assertThat(law.complete()).as(law.unverifiedReason()).isTrue();
    return law;
  }

  private ItemState item(String... ids) {
    return new ItemState(
        catalog.metadata().snapshotId(),
        catalog.base().id(),
        82,
        ItemState.Rarity.RARE,
        List.of(),
        Arrays.stream(ids)
            .map(
                id -> {
                  var range = catalog.find(id).orElseThrow().stats().getFirst();
                  return new ModifierInstance(id, Map.of(range.id(), range.min()));
                })
            .toList(),
        Set.of());
  }

  private static ModifierDefinition modifier(
      String id,
      ModifierDefinition.AffixType side,
      String family,
      int tier,
      int level,
      int weight) {
    return new ModifierDefinition(
        id,
        id,
        ModifierDefinition.Layer.EXPLICIT,
        side,
        Set.of(family),
        level,
        weight,
        tier,
        id,
        List.of(new ModifierDefinition.StatRange(family, 1, 3)),
        Set.of(),
        "test");
  }

  private static RouteCards.Option option(int number, Set<String> ids) {
    return new RouteCards.Option(
        number,
        ids.stream().collect(Collectors.toMap(id -> id, id -> List.of(EXALT))),
        false,
        false,
        true);
  }

  private Set<String> ids(RecipeTransitions.Outcome outcome) {
    return outcome.state().explicits().stream()
        .map(ModifierInstance::modifierId)
        .collect(Collectors.toSet());
  }

  private boolean hasChaosTarget(RecipeTransitions.Outcome outcome) {
    return outcome.state().explicits().stream().anyMatch(m -> TIERS.contains(m.modifierId()));
  }

  private static Fraction mass(
      RecipeTransitions.Law law, Predicate<RecipeTransitions.Outcome> include) {
    return law.outcomes().stream()
        .filter(include)
        .map(RecipeTransitions.Outcome::probability)
        .reduce(Fraction.ZERO, Fraction::add);
  }
}
