package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalog;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalogIndex;
import com.poe2craft.craftingsupport.goal.domain.GoalDefinitions;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter.*;
import com.poe2craft.craftingsupport.goal.infrastructure.BundledGoalCatalogs;
import com.poe2craft.craftingsupport.goal.infrastructure.GoalDefinitionsLoader;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ManualRevealCatalog;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 목표·카탈로그·동일성 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code everyStartingCatalogSourceIsDiscoverableWithoutRarityOrFamilyPruning()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
class GoalCatalogParityTest {
  @Test
  void everyStartingCatalogSourceIsDiscoverableWithoutRarityOrFamilyPruning() throws Exception {
    var cfg = new CatalogConfiguration();
    var solar = cfg.itemCatalog(cfg.workbenchDefinitions());
    var workbench =
        cfg.workbenchService(solar, cfg.workbenchSimulator(solar, cfg.craftingEngine(solar)));
    var catalogs =
        BundledGoalCatalogs.load(workbench).stream().map(ManualRevealCatalog::enrich).toList();
    assertThat(catalogs).hasSize(179);
    var index = new GoalCatalogIndex(catalogs, GoalDefinitionsLoader.load());
    for (var source : catalogs) {
      for (int level : new int[] {1, 82}) {
        var goalCatalog =
            index.catalog(new Context(source.metadata().snapshotId(), source.base().id(), level));
        assertThat(goalCatalog.issues()).isEmpty();
        assertThat(goalCatalog.sourceModifiers()).isEqualTo(source.modifiers());
        var ids =
            goalCatalog.stats().stream()
                .map(GoalCatalog.Stat::statId)
                .collect(java.util.stream.Collectors.toSet());
        for (var modifier : source.modifiers().values())
          for (var stat : modifier.stats()) {
            // Each synthetic display field belongs to one concrete option. Ordinary source IDs
            // retain their old aggregate meaning, including stats with separate side selectors.
            String key = stat.id();
            if (modifier.individualGoal())
              key =
                  stat.equals(modifier.stats().getFirst())
                      ? modifier.id()
                      : modifier.id() + "/" + key;
            assertThat(ids).contains(GoalCatalogIndex.id(modifier.layer().name(), key));
          }
      }
    }
    var service = new GoalFilterService(index);
    var json = new ObjectMapper();
    for (String key : List.of("solar", "stocky", "amber")) {
      var initial = workbench.initial(key, 82);
      var state = initial.state();
      var context = new Context(state.snapshotId(), state.baseItemId(), 82);
      var catalog = service.catalog(context);
      var definition =
          initial.modifiers().values().stream()
              .filter(
                  d ->
                      d.layer() == ModifierDefinition.Layer.EXPLICIT
                          && d.stats().size() == 1
                          && d.stats().getFirst().id().equals("base_maximum_life")
                          && d.weight() > 0
                          && d.requiredItemLevel() <= 82)
              .findFirst()
              .orElseThrow();
      long value = definition.stats().getFirst().max();
      var item =
          new ItemState(
              state.snapshotId(),
              state.baseItemId(),
              82,
              ItemState.Rarity.RARE,
              state.implicits(),
              List.of(new ModifierInstance(definition.id(), Map.of("base_maximum_life", value))),
              Set.of());
      var stat =
          catalog.stats().stream()
              .filter(s -> s.statId().equals(GoalCatalogIndex.id("explicit", "base_maximum_life")))
              .findFirst()
              .orElseThrow();
      var goal =
          new GoalFilter(
              1,
              catalog.catalogVersion(),
              new General(
                  state.baseItemId(), new Range(null, null), List.of(ItemState.Rarity.RARE)),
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
      var roundTrip = json.readValue(json.writeValueAsBytes(goal), GoalFilter.class);
      assertThat(service.evaluate(item, roundTrip).status()).isEqualTo(Status.MATCH);
      // A deliberately unreviewed definition set keeps this rejection contract independent
      // of growing production coverage.
      var unreviewedService =
          new GoalFilterService(
              new GoalCatalogIndex(
                  catalogs, new GoalDefinitions(1, "unreviewed-contract", List.of(), List.of())));
      var unreviewedCatalog = unreviewedService.catalog(context);
      var unsupported =
          unreviewedCatalog.stats().stream()
              .filter(
                  s ->
                      s.kind() == GoalCatalog.Kind.EXPLICIT
                          && s.eligible()
                          && s.support().evaluation() == Capability.UNSUPPORTED)
              .findFirst()
              .orElseThrow();
      var unreviewed =
          new GoalFilter(
              1,
              unreviewedCatalog.catalogVersion(),
              goal.general(),
              List.of(
                  new Group(
                      "g",
                      Type.AND,
                      false,
                      null,
                      List.of(
                          new Entry(
                              "e",
                              unsupported.statId(),
                              unsupported.unit(),
                              new Range(null, null),
                              null,
                              false)))));
      assertThat(unreviewedService.evaluate(item, unreviewed).status())
          .isEqualTo(Status.UNSUPPORTED);
    }
  }
}
