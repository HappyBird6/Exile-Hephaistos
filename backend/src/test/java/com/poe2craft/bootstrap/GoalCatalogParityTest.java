package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.configuration.BackendSettings;
import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalog;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalogIndex;
import com.poe2craft.craftingsupport.goal.domain.GoalDefinitions;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter.*;
import com.poe2craft.craftingsupport.goal.infrastructure.BundledGoalCatalogs;
import com.poe2craft.craftingsupport.goal.infrastructure.GoalDefinitionsLoader;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ManualRevealCatalog;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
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
  /** 신규 장비군 대표 베이스는 일반 제작에서 시작해 저장 상태로 다시 제작할 수 있다. */
  @Test
  void expandedBasesCanBeCraftedAndRestoredFromTheirOwnCatalog() throws Exception {
    var cfg = new CatalogConfiguration();
    var itemCatalog = cfg.itemCatalog(cfg.workbenchDefinitions());
    var workbench =
        cfg.workbenchService(
            itemCatalog, cfg.workbenchSimulator(itemCatalog, cfg.craftingEngine(itemCatalog)));
    var goalFilters = new CraftingSupportConfiguration().goalFilterService(workbench);
    var json = new ObjectMapper();
    for (var key :
        List.of(
            "leather-vest",
            "rough-greaves",
            "shortbow",
            "leather-buckler",
            "makeshift-crossbow",
            "twig-focus",
            "riveted-mitts",
            "shabby-hood",
            "wrapped-quarterstaff",
            "morning-star",
            "greatmace",
            "fur-plate",
            "wrapped-greathelm",
            "splintered-tower-shield",
            "changeling-talisman")) {
      var initial = workbench.initial(key, 82);
      var bucket = initial.state();
      var state =
          new ItemState(
              bucket.snapshotId(),
              bucket.baseItemId(),
              bucket.itemLevel(),
              bucket.rarity(),
              bucket.implicits(),
              List.of(),
              bucket.conditions(),
              initial.augmentSockets());
      assertThat(state.rarity()).as(key).isEqualTo(ItemState.Rarity.NORMAL);
      var after =
          workbench.apply(state, WorkbenchCurrency.TRANSMUTATION, Set.of(), new Random(74)).state();
      assertThat(after.rarity()).as(key).isEqualTo(ItemState.Rarity.MAGIC);
      assertThat(after.baseItemId()).isEqualTo(state.baseItemId());
      assertThat(after.snapshotId()).isEqualTo(state.snapshotId());
      assertThat(after.explicits())
          .singleElement()
          .satisfies(
              modifier -> assertThat(initial.modifiers()).containsKey(modifier.modifierId()));
      var restored = json.readValue(json.writeValueAsBytes(after), ItemState.class);
      assertThat(restored).isEqualTo(after);
      var context = new Context(restored.snapshotId(), restored.baseItemId(), restored.itemLevel());
      assertThat(goalFilters.catalog(context).stats()).as(key).isNotEmpty();
      var rare =
          workbench.apply(restored, WorkbenchCurrency.REGAL, Set.of(), new Random(18)).state();
      assertThat(rare.rarity()).as(key).isEqualTo(ItemState.Rarity.RARE);
      assertThat(rare.explicits()).containsAll(after.explicits());
    }
  }

  /** 승인한 장신구의 홈·증강물 분류와 기폭제 상한을 실제 작업대에서 검증한다. */
  @Test
  void specialAccessoryBasesUseTheirOwnSocketsAndQuality() throws Exception {
    var cfg = new CatalogConfiguration();
    var catalog = cfg.itemCatalog(cfg.workbenchDefinitions());
    var workbench =
        cfg.workbenchService(catalog, cfg.workbenchSimulator(catalog, cfg.craftingEngine(catalog)));
    var mapper = new ObjectMapper();
    for (var key :
        List.of("stalking-belt", "grasping-ring", "breach-ring", "refined-breach-ring")) {
      var initial = workbench.initial(key, 82);
      var bucket = initial.state();
      var item =
          new ItemState(
              bucket.snapshotId(),
              bucket.baseItemId(),
              82,
              bucket.rarity(),
              bucket.implicits(),
              List.of(),
              bucket.conditions(),
              initial.augmentSockets());
      assertThat(item.implicits()).as(key).hasSize(1);
      if (key.equals("stalking-belt") || key.equals("grasping-ring")) {
        boolean belt = key.equals("stalking-belt");
        int sockets = belt ? 2 : 1;
        String compatible = belt ? "Soul_Core_of_Xopec" : "Soul_Core_of_Puhuarte";
        String incompatible = belt ? "Soul_Core_of_Puhuarte" : "Soul_Core_of_Xopec";
        assertThat(item.augmentSockets()).isEqualTo(sockets);
        for (int count = 0; count < sockets; count++) {
          var belowDefault =
              new ItemState(
                  item.snapshotId(),
                  item.baseItemId(),
                  item.itemLevel(),
                  item.rarity(),
                  item.implicits(),
                  item.explicits(),
                  item.conditions(),
                  count);
          assertThatThrownBy(
                  () ->
                      workbench.apply(
                          belowDefault, WorkbenchCurrency.ARTIFICER, Set.of(), new Random(3)))
              .isInstanceOf(IllegalArgumentException.class)
              .hasMessage("Unsupported concrete item state");
        }

        assertThat(com.poe2craft.shared.item.SocketAugments.supports(item.baseItemId(), compatible))
            .isTrue();
        assertThat(
                com.poe2craft.shared.item.SocketAugments.supports(item.baseItemId(), incompatible))
            .isFalse();
        String poolRune = belt ? "Uhtreds_Sidereus" : "Katlas_Gloom";
        assertThat(com.poe2craft.shared.item.AugmentCraftingRules.poolSources(item.baseItemId()))
            .containsKey(poolRune);
        var equipped =
            com.poe2craft.shared.item.SocketAugments.install(item, sockets - 1, compatible);
        assertThat(equipped.installedAugments()).hasSize(1);
        assertThat(mapper.readValue(mapper.writeValueAsBytes(equipped), ItemState.class))
            .isEqualTo(equipped);
        assertThat(
                workbench
                    .baseSimulator(item)
                    .availability(item, WorkbenchCurrency.ARTIFICER, Set.of())
                    .available())
            .isFalse();
      } else {
        int cap = key.equals("breach-ring") ? 40 : 45;
        assertThat(initial.qualityLimit().maximumQuality()).isEqualTo(cap);
        var applied =
            workbench.apply(item, WorkbenchCurrency.CATALYST_REAVER, Set.of(), new Random(3));
        assertThat(applied.applied()).isTrue();
        assertThat(applied.state().catalystQuality().amount()).isEqualTo(cap);
        assertThat(workbench.qualityDisplay(applied.state()).qualityLimit().maximumQuality())
            .isEqualTo(cap);
        assertThat(mapper.readValue(mapper.writeValueAsBytes(applied.state()), ItemState.class))
            .isEqualTo(applied.state());
      }
    }
  }

  @Test
  void bowReplayKeepsBothBoneOmensAndCompletesAfterDoubleExalt() {
    var cfg = new CatalogConfiguration();
    var solar = cfg.itemCatalog(cfg.workbenchDefinitions());
    var workbench =
        cfg.workbenchService(solar, cfg.workbenchSimulator(solar, cfg.craftingEngine(solar)));
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var initial = workbench.initial("obliterator", 82);
    var root = initial.state();
    var natural = initial.modifiers().get("crude-bow:prefix:dictator-s");
    var values = new HashMap<String, Long>();
    natural.stats().forEach(stat -> values.put(stat.id(), stat.min()));
    var start =
        new ItemState(
                root.snapshotId(),
                root.baseItemId(),
                82,
                ItemState.Rarity.MAGIC,
                root.implicits(),
                List.of(new ModifierInstance(natural.id(), values)),
                Set.of(),
                1)
            .withEquipmentQuality(initial.equipmentQuality());
    var catalog = goals.catalog(new Context(start.snapshotId(), start.baseItemId(), 82));
    var modifierId = "reveal:AbyssModBowSpearAmanamuSuffixChancePierceAdditionalTime";
    var row =
        catalog.stats().stream()
            .filter(stat -> stat.statId().equals(GoalCatalogIndex.id("explicit", modifierId)))
            .findFirst()
            .orElseThrow();
    var goal =
        new GoalFilter(
            1,
            catalog.catalogVersion(),
            new General(start.baseItemId(), new Range(null, null), List.of(ItemState.Rarity.RARE)),
            List.of(
                new Group(
                    "g",
                    Type.AND,
                    false,
                    null,
                    List.of(
                        new Entry(
                            "pierce",
                            row.statId(),
                            row.unit(),
                            new Range(null, null),
                            null,
                            false)))));
    var support = new TestRouteService(workbench, goals, BackendSettings.defaults().testRoutes());
    var boneOmens = List.of("Omen_of_Dextral_Necromancy", "Omen_of_the_Liege");
    // 목표를 획득하지 않는 대찬미 2회 추첨은 일반 엑잘로만 허용한다.
    for (var essence : List.of("GREATER_ESSENCE_ABRASION", "GREATER_ESSENCE_SEEKING")) {
      var grade =
          support.calculate(
              start,
              goal,
              0,
              List.of(
                  new Step(essence, List.of(), List.of(), List.of(), null),
                  new Step("Preserved_Jawbone", boneOmens, List.of(), List.of(), null),
                  new Step(
                      "EXALTED", List.of("Omen_of_Greater_Exaltation"), List.of(), List.of(), null),
                  new Step("REVEAL", List.of(), List.of(1), List.of(), null)));
      assertThat(grade.routes())
          .as(essence)
          .singleElement()
          .satisfies(
              route -> {
                assertThat(route.steps().get(1).omens())
                    .containsExactlyInAnyOrderElementsOf(boneOmens);
                var before = grade.states().get(route.stateIndices().get(1));
                var after = grade.states().get(route.stateIndices().get(2));
                assertThat(after.desecrated()).isEqualTo(before.desecrated());
                assertThat(after.explicits()).hasSize(before.explicits().size() + 2);
                assertThat(grade.states().get(route.stateIndices().getLast()).explicits())
                    .anyMatch(mod -> modifierId.equals(mod.modifierId()));
              });
    }
  }

  @Test
  void startingFractureOnAncestralTiaraSurvivesSearchAndReplayWithTwoGoals() {
    var cfg = new CatalogConfiguration();
    var solar = cfg.itemCatalog(cfg.workbenchDefinitions());
    var workbench =
        cfg.workbenchService(solar, cfg.workbenchSimulator(solar, cfg.craftingEngine(solar)));
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var initial = workbench.initial("ancestral", 82);
    var root = initial.state();
    var modifierId = "vile-robe:prefix:dazzling";
    var mods = new ArrayList<ModifierInstance>();
    for (var id : List.of(modifierId, "stocky-mitts:suffix:of-the-whelpling")) {
      var values = new HashMap<String, Long>();
      initial.modifiers().get(id).stats().forEach(stat -> values.put(stat.id(), stat.min()));
      mods.add(new ModifierInstance(id, values, id.equals(modifierId)));
    }
    var start =
        new ItemState(
                root.snapshotId(),
                root.baseItemId(),
                82,
                ItemState.Rarity.RARE,
                root.implicits(),
                mods,
                Set.of(),
                2)
            .withEquipmentQuality(initial.equipmentQuality());
    var catalog = goals.catalog(new Context(start.snapshotId(), start.baseItemId(), 82));
    var entries =
        List.of(
            new Entry(
                "shield",
                GoalCatalogIndex.id("explicit", "local_energy_shield"),
                "flat",
                new Range(null, null),
                null,
                false),
            new Entry(
                "rarity",
                GoalCatalogIndex.id("explicit", "base_item_found_rarity_+%"),
                "percent",
                new Range(null, null),
                null,
                false));
    var goal =
        new GoalFilter(
            1,
            catalog.catalogVersion(),
            new General(start.baseItemId(), new Range(null, null), List.of(ItemState.Rarity.RARE)),
            List.of(new Group("g", Type.AND, false, null, entries)));
    var support = new TestRouteService(workbench, goals, BackendSettings.defaults().testRoutes());
    assertThatThrownBy(() -> support.calculate(start, goal, null, List.of(), null, modifierId))
        .isInstanceOfSatisfying(
            GoalFilterService.InvalidGoal.class,
            problem ->
                assertThat(problem.issues())
                    .extracting(GoalFilter.Issue::code)
                    .containsExactly("UNSUPPORTED_FRACTURE_ROUTE"));
    var search = support.calculate(start, goal, null, List.of());
    assertThat(search.routes())
        .isNotEmpty()
        .allSatisfy(
            route -> {
              assertThat(route.steps()).noneMatch(step -> step.fracturedModifierId() != null);
              for (var frame : route.stateIndices())
                assertThat(search.states().get(frame).explicits()).contains(mods.getFirst());
            });
    int card =
        java.util.stream.IntStream.range(0, search.cards().size())
            .filter(
                index ->
                    search.cards().get(index).options().size() == 2
                        && search.cards().get(index).options().stream()
                            .anyMatch(row -> row.modifierIds().contains("amulet:prefix:hoarder-s")))
            .findFirst()
            .orElseThrow();
    int rarity =
        search.cards().get(card).options().stream()
            .filter(row -> row.modifierIds().contains("amulet:prefix:hoarder-s"))
            .findFirst()
            .orElseThrow()
            .number();
    var steps =
        List.of(
            new Step(
                "Ancient_Rib", List.of("Omen_of_Sinistral_Necromancy"), List.of(), List.of(), null),
            new Step("REVEAL", List.of(), List.of(rarity), List.of(), null));
    var grade = support.calculate(start, goal, card, steps);
    assertThat(grade.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.steps())
                  .extracting(Step::action)
                  .containsExactlyElementsOf(steps.stream().map(Step::action).toList());
              var finalItem = grade.states().get(route.stateIndices().getLast());
              assertThat(finalItem.explicits())
                  .anyMatch(m -> m.fractured() && m.modifierId().equals(modifierId));
              assertThat(finalItem.desecrated())
                  .anyMatch(d -> d.side() == AffixType.PREFIX && d.modifierId() != null);
            });
  }

  @Test
  void equipmentGoalsExposeFixedMaterialsAndReplayCommandOnRattlingSceptre() {
    var cfg = new CatalogConfiguration();
    var solar = cfg.itemCatalog(cfg.workbenchDefinitions());
    var workbench =
        cfg.workbenchService(solar, cfg.workbenchSimulator(solar, cfg.craftingEngine(solar)));
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var wand = workbench.initial("dueling", 81).state();
    assertThat(goals.catalog(new Context(wand.snapshotId(), wand.baseItemId(), 81)).stats())
        .anySatisfy(
            stat -> {
              assertThat(stat.statId())
                  .isEqualTo(
                      GoalCatalogIndex.id(
                          "explicit", "non_skill_base_elemental_damage_%_to_gain_as_cold"));
              assertThat(stat.eligible()).isTrue();
              assertThat(stat.support().evaluation()).isEqualTo(Capability.SUPPORTED);
            });

    var initial = workbench.initial("sceptre", 82);
    var root = initial.state();
    var minions =
        new ModifierInstance(
            "rattling-sceptre:suffix:of-the-slavedriver", Map.of("minion_skill_gem_level_+", 4L));
    var start =
        new ItemState(
                root.snapshotId(),
                root.baseItemId(),
                82,
                ItemState.Rarity.MAGIC,
                root.implicits(),
                List.of(minions),
                Set.of(),
                initial.augmentSockets())
            .withEquipmentQuality(initial.equipmentQuality());
    var catalog = goals.catalog(new Context(start.snapshotId(), start.baseItemId(), 82));
    var entries =
        List.of(
            new Entry(
                "minions",
                GoalCatalogIndex.id("explicit", "minion_skill_gem_level_+"),
                "flat",
                new Range(BigDecimal.valueOf(4), null),
                null,
                false),
            new Entry(
                "allies",
                GoalCatalogIndex.id("explicit", "allies_in_presence_damage_+%"),
                "percent",
                new Range(BigDecimal.ONE, null),
                null,
                false));
    var goal =
        new GoalFilter(
            1,
            catalog.catalogVersion(),
            new General(start.baseItemId(), new Range(null, null), List.of(ItemState.Rarity.RARE)),
            List.of(new Group("g", Type.AND, false, null, entries)));
    var support = new TestRouteService(workbench, goals, BackendSettings.defaults().testRoutes());
    var search = support.calculate(start, goal);
    var command =
        search.routes().stream()
            .filter(
                route ->
                    route.steps().size() == 1
                        && route.steps().getFirst().action().equals("GREATER_ESSENCE_COMMAND"))
            .findFirst()
            .orElseThrow();
    var grade = support.calculate(start, goal, command.cardIndex(), command.steps());
    assertThat(grade.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.probability()).isEqualTo(command.probability());
              var result = grade.states().get(route.stateIndices().getLast());
              assertThat(result).isEqualTo(search.states().get(command.stateIndices().getLast()));
              assertThat(result.explicits()).contains(minions);
              assertThat(goals.compileTestRoute(start, goal).apply(result)).isEqualTo(Status.MATCH);
            });
  }

  @Test
  void everyStartingCatalogSourceIsDiscoverableWithoutRarityOrFamilyPruning() throws Exception {
    var cfg = new CatalogConfiguration();
    var solar = cfg.itemCatalog(cfg.workbenchDefinitions());
    var workbench =
        cfg.workbenchService(solar, cfg.workbenchSimulator(solar, cfg.craftingEngine(solar)));
    var catalogs =
        BundledGoalCatalogs.load(workbench).stream().map(ManualRevealCatalog::enrich).toList();
    assertThat(catalogs.stream().map(source -> source.base().id()))
        .containsExactlyInAnyOrderElementsOf(
            com.poe2craft.shared.item.BaseRegistry.supportedBaseIds());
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
        var current = new HashSet<String>();
        var retired = new HashSet<String>();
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
            var destination = modifier.tags().contains("retired_1_0") ? retired : current;
            destination.add(GoalCatalogIndex.id(modifier.layer().name(), key));
          }
        // 같은 스탯이 현행 정의에 남은 경우에만 이전 스탯 키를 새 목표에 노출한다.
        retired.removeAll(current);
        assertThat(ids).as(source.base().id()).containsAll(current).noneMatch(retired::contains);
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
