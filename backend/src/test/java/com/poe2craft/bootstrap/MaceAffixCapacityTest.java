package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.configuration.BackendSettings;
import com.poe2craft.craftingsupport.goal.api.TestRouteController;
import com.poe2craft.craftingsupport.goal.api.dto.GradeRouteRequest;
import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalogIndex;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.craftingsupport.testroutes.application.RouteCards;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MaceAffixCapacityTest {
  private static final ModifierInstance STRENGTH =
      new ModifierInstance("stocky-mitts:suffix:of-the-brute", Map.of("additional_strength", 5L));
  private static final ModifierInstance LIFE =
      new ModifierInstance(
          "attuned-wand:suffix:of-success", Map.of("base_life_gained_on_enemy_death", 4L));
  private static final ModifierInstance MANA =
      new ModifierInstance(
          "attuned-wand:suffix:of-absorption", Map.of("base_mana_gained_on_enemy_death", 2L));
  private static final ModifierInstance DONOR =
      new ModifierInstance("crude-bow:prefix:heavy", Map.of("local_physical_damage_+%", 40L));
  private static final ModifierInstance CRAFTED =
      new ModifierInstance(
              "crude-bow:prefix:essence-extra-fire-damage",
              Map.of("non_skill_base_all_damage_%_to_gain_as_fire", 15L))
          .asCrafted();
  private static final String HASTE = "crude-bow:suffix:essence-onslaught-on-kill";

  private final GoalFilterService goals;
  private final WorkbenchSimulator simulator;
  private final TestRouteService service;
  private final ItemState initial;

  MaceAffixCapacityTest() {
    var configuration = new CatalogConfiguration();
    var catalog = configuration.itemCatalog(configuration.workbenchDefinitions());
    var workbench =
        configuration.workbenchService(
            catalog,
            configuration.workbenchSimulator(catalog, configuration.craftingEngine(catalog)));
    goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var settings = BackendSettings.defaults().testRoutes();
    service =
        new TestRouteService(
            workbench,
            goals,
            new BackendSettings.TestRoutes(settings.lowBelow(), settings.highFrom(), 4_000, 0));
    var base = workbench.initial("fortified-hammer", 82).state();
    initial =
        new ItemState(
            base.snapshotId(),
            base.baseItemId(),
            base.itemLevel(),
            ItemState.Rarity.RARE,
            base.implicits(),
            List.of(),
            Set.of(),
            1);
    simulator = workbench.baseSimulator(initial);
  }

  private ItemState start(ModifierInstance... mods) {
    return new ItemState(
        initial.snapshotId(),
        initial.baseItemId(),
        initial.itemLevel(),
        ItemState.Rarity.RARE,
        initial.implicits(),
        List.of(mods),
        Set.of(),
        1);
  }

  private GoalFilter goal(String... sources) {
    var catalog =
        goals.catalog(
            new GoalFilter.Context(
                initial.snapshotId(), initial.baseItemId(), initial.itemLevel()));
    var rows =
        Arrays.stream(sources)
            .map(
                source -> {
                  var stat =
                      catalog.stats().stream()
                          .filter(s -> s.statId().equals(GoalCatalogIndex.id("explicit", source)))
                          .findFirst()
                          .orElseThrow(() -> new AssertionError(source));
                  return new GoalFilter.Entry(
                      source,
                      stat.statId(),
                      stat.unit(),
                      new GoalFilter.Range(null, null),
                      null,
                      false);
                })
            .toList();
    return new GoalFilter(
        1,
        catalog.catalogVersion(),
        new GoalFilter.General(
            initial.baseItemId(), new GoalFilter.Range(null, null), List.of(ItemState.Rarity.RARE)),
        List.of(new GoalFilter.Group("items", GoalFilter.Type.AND, false, null, rows)));
  }

  @ParameterizedTest
  @CsvSource({"20, 1,", "30, 1, Legacy_of_Serles_Grit", "30, 0, ARTIFICER+Legacy_of_Serles_Grit"})
  void gradesARegalSetupHitAfterEquipmentQuality(
      int minimumQuality, int sockets, String runeAction) {
    var expectedActions =
        runeAction == null
            ? List.of("BLACKSMITHS_WHETSTONE", "REGAL")
            : List.of(runeAction, "BLACKSMITHS_WHETSTONE", "REGAL");
    var item =
        new ItemState(
                initial.snapshotId(),
                initial.baseItemId(),
                initial.itemLevel(),
                ItemState.Rarity.MAGIC,
                initial.implicits(),
                List.of(DONOR),
                Set.of(),
                sockets)
            .withEquipmentQuality(0);
    var original = goal("melee_skill_gem_level_+");
    var row = original.groups().getFirst().entries().getFirst();
    var goal =
        new GoalFilter(
            original.version(),
            original.catalogVersion(),
            new GoalFilter.General(
                initial.baseItemId(),
                original.general().itemLevel(),
                original.general().rarities(),
                minimumQuality),
            List.of(
                new GoalFilter.Group(
                    "items",
                    GoalFilter.Type.AND,
                    false,
                    null,
                    List.of(
                        new GoalFilter.Entry(
                            "melee",
                            row.statId(),
                            row.unit(),
                            new GoalFilter.Range(BigDecimal.valueOf(4), null),
                            null,
                            false)))));
    var found = service.calculate(item, goal);
    var route =
        found.routes().stream()
            .filter(r -> r.steps().stream().map(Step::action).toList().equals(expectedActions))
            .findFirst()
            .orElseThrow();
    assertThat(route.steps().getLast().acquired()).containsExactly(1);
    assertThat(route.probability()).isBetween(0.0, 1.0);
    var steps =
        route.steps().stream()
            .map(
                s ->
                    new GradeRouteRequest.GradeStep(
                        s.action(),
                        s.omens(),
                        s.acquired(),
                        s.lost(),
                        s.socketIndex(),
                        s.maxUses(),
                        s.originalAction(),
                        s.repeatUntilHit(),
                        s.repeatTarget(),
                        s.fracturedModifierId(),
                        s.consumedDesecratedSlot()))
            .toList();
    var json = new ObjectMapper();
    var replay =
        new TestRouteController(service, json)
            .grade(
                json.valueToTree(
                    new GradeRouteRequest(item, goal, route.cardIndex(), steps, null)));
    assertThat(replay.routes())
        .singleElement()
        .satisfies(
            graded -> {
              assertThat(graded.steps()).isEqualTo(route.steps());
              assertThat(graded.probability()).isEqualTo(route.probability());
              assertThat(replay.states().get(graded.stateIndices().getLast()))
                  .isEqualTo(found.states().get(route.stateIndices().getLast()));
            });
  }

  @Test
  void opensFourthSuffixWhilePreservingThreeHeldSuffixes() {
    var item = start(STRENGTH, LIFE, MANA, DONOR);
    var goal =
        goal(
            "additional_strength",
            "base_life_gained_on_enemy_death",
            "base_mana_gained_on_enemy_death",
            "melee_skill_gem_level_+");
    var found = service.calculate(item, goal);
    assertThat(found.routes())
        .as("%s, %s cards", found.diagnostics(), found.cards().size())
        .isNotEmpty()
        .allSatisfy(
            route -> {
              assertThat(route.steps()).extracting(Step::action).contains("Serles_Triumph");
              var last = found.states().get(route.stateIndices().getLast());
              assertThat(last.explicits()).contains(STRENGTH, LIFE, MANA);
              assertThat(goals.compile(last, goal).apply(last)).isEqualTo(GoalFilter.Status.MATCH);
            });
  }

  @Test
  void opensFreeSuffixBeforeAdjustingAHeldRoll() {
    var item = start(STRENGTH, LIFE, MANA);
    var original =
        goal(
            "additional_strength",
            "base_life_gained_on_enemy_death",
            "base_mana_gained_on_enemy_death");
    var rows = new java.util.ArrayList<>(original.groups().getFirst().entries());
    var strength = rows.getFirst();
    rows.set(
        0,
        new GoalFilter.Entry(
            "additional_strength",
            strength.statId(),
            strength.unit(),
            new GoalFilter.Range(BigDecimal.valueOf(8), null),
            null,
            false));
    var goal =
        new GoalFilter(
            original.version(),
            original.catalogVersion(),
            new GoalFilter.General(
                initial.baseItemId(),
                original.general().itemLevel(),
                original.general().rarities(),
                null,
                new GoalFilter.Layout(null, 1, null, null)),
            List.of(new GoalFilter.Group("items", GoalFilter.Type.AND, false, null, rows)));
    var found = service.calculate(item, goal);
    assertThat(found.routes())
        .anySatisfy(
            route -> {
              assertThat(route.steps())
                  .extracting(Step::action)
                  .containsExactly("Serles_Triumph", "DIVINE");
              var replay = service.calculate(item, goal, route.cardIndex(), route.steps());
              assertThat(replay.routes())
                  .singleElement()
                  .satisfies(
                      replayed -> {
                        assertThat(replayed.steps()).isEqualTo(route.steps());
                        assertThat(replayed.probability()).isEqualTo(route.probability());
                      });
            });
  }

  @Test
  void opensOneFreeSuffixForFinalLayoutWithThreeHeldSuffixes() {
    var item = start(STRENGTH, LIFE, MANA);
    var original =
        goal(
            "additional_strength",
            "base_life_gained_on_enemy_death",
            "base_mana_gained_on_enemy_death");
    var goal =
        new GoalFilter(
            original.version(),
            original.catalogVersion(),
            new GoalFilter.General(
                initial.baseItemId(),
                original.general().itemLevel(),
                original.general().rarities(),
                null,
                new GoalFilter.Layout(null, 1, null, null)),
            original.groups());
    var found = service.calculate(item, goal);
    assertThat(found.routes())
        .isNotEmpty()
        .anySatisfy(
            route -> {
              assertThat(route.steps()).extracting(Step::action).containsExactly("Serles_Triumph");
              var last = found.states().get(route.stateIndices().getLast());
              assertThat(last.explicits()).containsExactlyInAnyOrder(STRENGTH, LIFE, MANA);
              assertThat(goals.compile(last, goal).apply(last)).isEqualTo(GoalFilter.Status.MATCH);
            });
  }

  private static RouteCards.Option target(int number, String modifier, String essence) {
    var source =
        essence == null
            ? new RouteCards.Source("B", null, RouteCards.Frequency.L)
            : new RouteCards.Source("C", essence, null);
    return new RouteCards.Option(number, Map.of(modifier, List.of(source)));
  }

  private RecipeRoutePlanner.Result search(ItemState item, RouteCards.Card card) {
    return RecipeRoutePlanner.calculate(
        simulator,
        item,
        List.of(card),
        state ->
            card.options().stream()
                .allMatch(
                    option ->
                        state.explicits().stream()
                            .anyMatch(mod -> option.tiers().containsKey(mod.modifierId()))),
        4_000,
        true,
        null);
  }

  @Test
  void exchangesRemovableSuffixWithoutInstallingCapacityRune() {
    var protectedSuffix = new ModifierInstance(STRENGTH.modifierId(), STRENGTH.values(), true);
    var item = start(protectedSuffix, LIFE, MANA);
    var card =
        new RouteCards.Card(
            List.of(
                target(1, protectedSuffix.modifierId(), null),
                target(2, HASTE, "PERFECT_ESSENCE_HASTE")),
            0);
    var found = search(item, card);
    assertThat(found.routes())
        .anySatisfy(
            route -> {
              assertThat(route.steps())
                  .extracting(Step::action)
                  .containsExactly("PERFECT_ESSENCE_HASTE");
              var last = found.states().get(route.stateIndices().getLast());
              assertThat(last.explicits()).hasSize(3).contains(protectedSuffix);
              assertThat(route.probability()).isEqualTo(1d);
            });
    assertThat(found.routes())
        .extracting(route -> route.steps().getFirst().action())
        .doesNotContain("Serles_Triumph");
  }

  @Test
  void expandsCraftedCapacityToRetainExistingCraftedTarget() {
    var item = start(CRAFTED, DONOR);
    var card =
        new RouteCards.Card(
            List.of(
                target(1, CRAFTED.modifierId(), "PERFECT_ESSENCE_FLAMES"),
                target(2, HASTE, "PERFECT_ESSENCE_HASTE")),
            1);
    var found = search(item, card);
    assertThat(found.routes())
        .isNotEmpty()
        .allSatisfy(
            route -> {
              assertThat(route.steps()).extracting(Step::action).contains("Astrids_Creativity");
              var last = found.states().get(route.stateIndices().getLast());
              assertThat(last.explicits()).contains(CRAFTED);
              assertThat(last.explicits()).extracting(ModifierInstance::modifierId).contains(HASTE);
            });
  }
}
