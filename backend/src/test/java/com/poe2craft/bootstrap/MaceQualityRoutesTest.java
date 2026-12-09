package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poe2craft.configuration.BackendSettings;
import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.SocketAugments;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MaceQualityRoutesTest {
  @Test
  void recruitsGritOnlyWhenNeededAndReplaysTheExactQualityRoute() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var service = new TestRouteService(workbench, goals, BackendSettings.defaults().testRoutes());
    String rune = "Legacy_of_Serles_Grit";
    var initial = workbench.initial("fortified-hammer", 82).state();
    var item =
        new ItemState(
                initial.snapshotId(),
                initial.baseItemId(),
                initial.itemLevel(),
                ItemState.Rarity.RARE,
                initial.implicits(),
                List.of(),
                Set.of(),
                0)
            .withEquipmentQuality(0);
    var context = new GoalFilter.Context(item.snapshotId(), item.baseItemId(), item.itemLevel());
    var goal =
        new GoalFilter(
            1,
            goals.catalog(context).catalogVersion(),
            new GoalFilter.General(
                item.baseItemId(), new GoalFilter.Range(null, null), List.of(item.rarity()), 40),
            List.of(new GoalFilter.Group("quality", GoalFilter.Type.AND, true, null, List.of())));
    var ordinaryGoal =
        new GoalFilter(
            goal.version(),
            goal.catalogVersion(),
            new GoalFilter.General(
                item.baseItemId(), goal.general().itemLevel(), List.of(item.rarity()), 20),
            goal.groups());
    var ordinary = service.calculate(item, ordinaryGoal);
    assertThat(ordinary.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.steps())
                  .extracting(Step::action)
                  .containsExactly("BLACKSMITHS_WHETSTONE");
              assertThat(route.probability()).isOne();
              assertThat(ordinary.states().get(route.stateIndices().getLast()).equipmentQuality())
                  .isEqualTo(20);
              assertThat(
                      service
                          .calculate(item, ordinaryGoal, route.cardIndex(), route.steps())
                          .routes())
                  .singleElement()
                  .satisfies(replayed -> assertThat(replayed.steps()).isEqualTo(route.steps()));
            });
    var open =
        new ItemState(
                item.snapshotId(),
                item.baseItemId(),
                item.itemLevel(),
                item.rarity(),
                item.implicits(),
                List.of(),
                Set.of(),
                1)
            .withEquipmentQuality(20);
    var installed = SocketAugments.install(open, 0, rune);
    var quality = installed.withEquipmentQuality(40);
    var preserved = SocketAugments.install(quality, 0, "Perfect_Desert_Rune");

    for (var start : List.of(item, open, installed, quality, preserved)) {
      var found = service.calculate(start, goal);
      assertThat(found.coverageComplete()).isTrue();
      assertThat(found.routes()).as("state %s", start).hasSize(1);
      var route = found.routes().getFirst();
      assertThat(route.probability()).isEqualTo(1d);
      if (start.equipmentQuality() == 40) {
        assertThat(route.steps()).isEmpty();
        continue;
      }
      var expected =
          start == item
              ? List.of("ARTIFICER+" + rune, "BLACKSMITHS_WHETSTONE")
              : start == open
                  ? List.of(rune, "BLACKSMITHS_WHETSTONE")
                  : List.of("BLACKSMITHS_WHETSTONE");
      assertThat(route.steps()).extracting(Step::action).isEqualTo(expected);
      if (start != installed) assertThat(route.steps().getFirst().socketIndex()).isEqualTo(0);
      var replay = service.calculate(start, goal, route.cardIndex(), route.steps());
      assertThat(replay.routes()).hasSize(1);
      assertThat(replay.routes().getFirst().steps()).isEqualTo(route.steps());
      var last = replay.states().get(replay.routes().getFirst().stateIndices().getLast());
      assertThat(last.equipmentQuality()).isEqualTo(40);
      assertThat(last.installedAugments()).isEqualTo(installed.installedAugments());
      assertThat(goals.compile(last, goal).apply(last)).isEqualTo(GoalFilter.Status.MATCH);
    }
    var qualityFiftyGoal =
        new GoalFilter(
            goal.version(),
            goal.catalogVersion(),
            new GoalFilter.General(
                item.baseItemId(), goal.general().itemLevel(), List.of(item.rarity()), 50),
            goal.groups());
    var fromZero = service.calculate(installed.withEquipmentQuality(0), qualityFiftyGoal);
    assertThat(fromZero.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.steps())
                  .extracting(Step::action)
                  .containsExactly("BLACKSMITHS_WHETSTONE", "VAAL_BLACKSMITHS_INFUSER");
              var finalItem = fromZero.states().get(route.stateIndices().getLast());
              assertThat(finalItem.equipmentQuality()).isEqualTo(50);
              assertThat(finalItem.installedAugments()).isEqualTo(installed.installedAugments());
            });
    assertThatThrownBy(
            () ->
                service.calculate(item, goal, null, List.of(), WorkbenchCurrency.CATALYST_NECROTIC))
        .isInstanceOf(GoalFilterService.InvalidGoal.class);
  }
}
