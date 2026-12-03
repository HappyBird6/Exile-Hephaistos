package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.configuration.BackendSettings;
import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalogIndex;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter.*;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.application.CatalogCraftingService;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HeldModifierGoalTest {
  private final CatalogCraftingService workbench;
  private final GoalFilterService goals;
  private final TestRouteService service;

  HeldModifierGoalTest() {
    var configuration = new CatalogConfiguration();
    var baseCatalog = configuration.itemCatalog(configuration.workbenchDefinitions());
    workbench =
        configuration.workbenchService(
            baseCatalog,
            configuration.workbenchSimulator(
                baseCatalog, configuration.craftingEngine(baseCatalog)));
    var support = new CraftingSupportConfiguration();
    goals = support.goalFilterService(workbench);
    service = support.testRouteService(workbench, goals, BackendSettings.defaults());
  }

  @Test
  void genesisMinionDamageCanBeKeptOnRingButCannotBeAddedByCurrencyOrReveal() {
    var initial = workbench.initial("amethyst", 13, true);
    var genesis = initial.modifiers().get("genesis:MinionDamage:prefix:13");
    assertThat(genesis.weight()).isZero();
    assertThat(genesis.tags()).contains("held_only").doesNotContain("reveal_only");
    var base = initial.state();
    var rare =
        new ItemState(
            base.snapshotId(),
            base.baseItemId(),
            base.itemLevel(),
            ItemState.Rarity.RARE,
            base.implicits(),
            List.of(),
            Set.of());
    var source = genesis.stats().getFirst().id();
    var goal = goal(rare, source, 7);
    assertThat(service.calculate(rare, goal).routes()).isEmpty();
    var held =
        new ItemState(
            base.snapshotId(),
            base.baseItemId(),
            base.itemLevel(),
            ItemState.Rarity.RARE,
            base.implicits(),
            List.of(new ModifierInstance(genesis.id(), Map.of(source, 7L))),
            Set.of());
    assertThat(goals.evaluate(held, goal).status()).isEqualTo(Status.MATCH);
    assertThat(service.calculate(held, goal).cards()).isNotEmpty();
    assertThat(workbench.initial("dusk-ring", 82, true).modifiers())
        .doesNotContainKey(genesis.id());
  }

  @ParameterizedTest
  @CsvSource({
    "fortified-hammer,crude-bow:suffix:essence-onslaught-on-kill,local_chance_to_gain_onslaught_on_killing_blow_%,20,20",
    "fortified-hammer,crude-bow:prefix:essence-extra-fire-damage,non_skill_base_all_damage_%_to_gain_as_fire,17,17",
    "soldier,augment:soul:SoulInfluenceReducedAilmentDurationAgainstYou,base_all_ailment_duration_on_self_+%,-35,35"
  })
  void specialRollsMatchTheirDisplayedGoalUnits(
      String baseKey, String id, String raw, long stored, int display) {
    var base = workbench.initial(baseKey, 82, true).state();
    var held =
        new ItemState(
            base.snapshotId(),
            base.baseItemId(),
            base.itemLevel(),
            ItemState.Rarity.RARE,
            base.implicits(),
            List.of(new ModifierInstance(id, Map.of(raw, stored))),
            Set.of());
    var goal = goal(held, raw, display);
    assertThat(goals.evaluate(held, goal).status()).isEqualTo(Status.MATCH);
    assertThat(service.calculate(held, goal).cards()).isNotEmpty();
  }

  private GoalFilter goal(ItemState item, String source, long value) {
    var catalog =
        goals.catalog(new Context(item.snapshotId(), item.baseItemId(), item.itemLevel()));
    var stat =
        catalog.stats().stream()
            .filter(row -> row.statId().equals(GoalCatalogIndex.id("explicit", source)))
            .findFirst()
            .orElseThrow();
    assertThat(stat.eligible()).isTrue();
    assertThat(stat.support().evaluation()).isEqualTo(Capability.SUPPORTED);
    return new GoalFilter(
        1,
        catalog.catalogVersion(),
        new General(item.baseItemId(), new Range(null, null), List.of(ItemState.Rarity.RARE)),
        List.of(
            new Group(
                "g",
                Type.AND,
                false,
                null,
                List.of(
                    new Entry(
                        "e",
                        stat.statId(),
                        stat.unit(),
                        new Range(BigDecimal.valueOf(value), BigDecimal.valueOf(value)),
                        null,
                        false)))));
  }
}
