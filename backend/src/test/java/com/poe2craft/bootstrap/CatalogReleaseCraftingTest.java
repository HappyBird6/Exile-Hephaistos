package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.configuration.BackendSettings;
import com.poe2craft.craftingsupport.goal.api.GoalFilterErrors;
import com.poe2craft.craftingsupport.goal.api.TestRouteController;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalog;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.search.api.PathSearchController;
import com.poe2craft.craftingsupport.search.api.PathSearchErrors;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.BaseRegistry;
import com.poe2craft.shared.item.CatalogReleaseAvailability;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ManualRevealCatalog;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.SocketAugmentEffects;
import com.poe2craft.shared.item.SocketAugments;
import com.poe2craft.workbench.api.WorkbenchController;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 같은 1.0 작업대 아이템을 제작지원 및 기존 탐색 요청 경계로 보내 검증한다. */
class CatalogReleaseCraftingTest {
  @Test
  void newWeaponGoalCatalogEvaluatesVerifiedFlatAndPercentageStats() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);

    var dagger = workbench.initial("phantom-kris", 82).state();
    var daggerGoals =
        goals.catalog(new GoalFilter.Context(dagger.snapshotId(), dagger.baseItemId(), 82));
    assertThat(daggerGoals.stats())
        .filteredOn(stat -> stat.sourceStatIds().equals(List.of("maximum_darkness")))
        .extracting(GoalCatalog.Stat::unit)
        .containsOnly("flat");
    assertThat(daggerGoals.stats())
        .filteredOn(stat -> stat.sourceStatIds().equals(List.of("base_number_of_shades_limit_+")))
        .singleElement()
        .satisfies(
            stat ->
                assertThat(stat.support().evaluation()).isEqualTo(GoalFilter.Capability.SUPPORTED));

    var trap = workbench.initial("clockwork-trap", 82).state();
    var trapGoals = goals.catalog(new GoalFilter.Context(trap.snapshotId(), trap.baseItemId(), 82));
    assertThat(trapGoals.stats())
        .filteredOn(
            stat -> stat.sourceStatIds().equals(List.of("placing_traps_cooldown_recovery_+%")))
        .singleElement()
        .satisfies(
            stat -> {
              assertThat(stat.unit()).isEqualTo("percent");
              assertThat(stat.support().evaluation()).isEqualTo(GoalFilter.Capability.SUPPORTED);
            });
  }

  @Test
  void newWeaponBasesInitializeTheirVerifiedImplicits() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));

    var expectedValues =
        Map.of(
            "treasured-blade", Map.of("base_item_found_rarity_+%", 20L),
            "flamberge", Map.of("local_refresh_bleeding_duration_on_hit_%_chance", 15L),
            "phantom-kris", Map.of("maximum_darkness", 7L),
            "clockwork-trap", Map.of("trap_skill_added_cooldown_count", 1L),
            "claymore", Map.of("local_culling_strike_vs_unique_enemy", 1L));

    expectedValues.forEach(
        (base, values) -> {
          var initial = workbench.initial(base, 82);
          assertThat(initial.state().implicits())
              .as(base)
              .singleElement()
              .satisfies(
                  implicit -> {
                    assertThat(implicit.modifierId()).isEqualTo(base + ":implicit:ordinary");
                    assertThat(implicit.values()).isEqualTo(values);
                    assertThat(initial.modifiers().get(implicit.modifierId()).weight()).isZero();
                  });
        });
    assertThat(workbench.initial("broadsword", 82).state().implicits()).isEmpty();
  }

  /** 확인된 고정 에센스 결과가 가용성·실행에 연결되고, 전용 옵션은 일반 추첨에 들어가지 않는다. */
  @Test
  void verifiedHysteriaAndSorceryTargetsApplyWithTheirPublishedRanges() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    for (var key : List.of("stocky", "broadhead-quiver", "voodoo-focus", "rending-staff")) {
      var initial = workbench.initial(key, 82).state();
      var simulator =
          workbench.simulator(
              new ItemState(
                  initial.snapshotId(),
                  initial.baseItemId(),
                  82,
                  initial.rarity(),
                  initial.implicits(),
                  List.of(),
                  initial.conditions()));
      var catalog = simulator.catalog();
      var suffix =
          catalog.modifiers().values().stream()
              .filter(d -> d.weight() > 0 && d.affixType() == AffixType.SUFFIX)
              .filter(d -> !d.familyIds().contains("CriticalStrikeMultiplier"))
              .findFirst()
              .orElseThrow();
      var rolls = new java.util.LinkedHashMap<String, Long>();
      suffix.stats().forEach(stat -> rolls.put(stat.id(), stat.min()));
      boolean replace = key.equals("stocky") || key.equals("broadhead-quiver");
      var state =
          new ItemState(
              initial.snapshotId(),
              initial.baseItemId(),
              82,
              replace ? ItemState.Rarity.RARE : ItemState.Rarity.MAGIC,
              initial.implicits(),
              List.of(new ModifierInstance(suffix.id(), rolls)),
              initial.conditions());
      var currency =
          replace ? WorkbenchCurrency.ESSENCE_HYSTERIA : WorkbenchCurrency.LESSER_ESSENCE_SORCERY;
      var result = simulator.apply(state, currency, Set.of(), new Random(42));
      assertThat(result.applied()).as("%s: %s", key, result.reason()).isTrue();
      String modifier =
          switch (key) {
            case "stocky" -> "stocky-mitts:suffix:of-fury";
            case "broadhead-quiver" -> "ordinary:1.0:quivers:DamageWithBows5";
            case "voodoo-focus" -> "ordinary:1.0:foci:MoreSpellDamageOnFocus2";
            default -> "ordinary:1.0:staves:MoreSpellDamageOnTwoHandWeapon2";
          };
      assertThat(result.state().explicits()).anyMatch(d -> d.modifierId().equals(modifier));
      if (key.equals("stocky")) {
        assertThat(catalog.find(modifier).orElseThrow().weight()).isZero();
        assertThat(simulator.exaltChoices(state, WorkbenchCurrency.EXALTED, Set.of()))
            .noneMatch(choice -> choice.modifierId().equals(modifier));
      }
    }
  }

  /** 보통 주얼과 시간에 잊힌 주얼은 가중치가 확인될 때까지 일반 추첨을 막는다. */
  @Test
  void unverifiedJewelWeightsStillBlockOrdinaryCrafting() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    for (var key :
        List.of(
            "ruby",
            "emerald",
            "diamond",
            "sapphire",
            "time-lost-ruby",
            "time-lost-emerald",
            "time-lost-diamond",
            "time-lost-sapphire")) {
      var initial = workbench.initial(key, 82).state();
      var item =
          new ItemState(
              initial.snapshotId(),
              initial.baseItemId(),
              82,
              ItemState.Rarity.RARE,
              initial.implicits(),
              List.of(),
              Set.of());
      assertThat(CatalogReleaseAvailability.poolPending(item.baseItemId())).isTrue();
      var result =
          workbench
              .simulator(item)
              .apply(item, WorkbenchCurrency.EXALTED, Set.of(), new Random(12));
      assertThat(result.applied()).isFalse();
      assertThat(result.reason()).contains("1.0 values unconfirmed");
      assertThat(result.state()).isEqualTo(item);
    }
  }

  /** 등록된 베이스마다 새 일반 풀을 실제 엑잘 및 카오스 작업에 사용한다. */
  @Test
  void verifiedOrdinaryPoolsAreUsableThroughWorkbench() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var checked = 0;
    for (var key : BaseRegistry.registeredKeys()) {
      var initial = workbench.initial(key, 82);
      var state = initial.state();
      if (!initial.metadata().weightPolicy().equals("VERIFIED_1_0_ORDINARY_WEIGHTS")) continue;
      var item =
          new ItemState(
                  state.snapshotId(),
                  state.baseItemId(),
                  82,
                  ItemState.Rarity.RARE,
                  state.implicits(),
                  List.of(),
                  Set.of())
              .withEquipmentQuality(initial.equipmentQuality());
      var simulator = workbench.simulator(item);
      var exalted = simulator.apply(item, WorkbenchCurrency.EXALTED, Set.of(), new Random(139));
      assertThat(exalted.applied()).as("%s exalted: %s", key, exalted.reason()).isTrue();
      var chaos =
          simulator.apply(exalted.state(), WorkbenchCurrency.CHAOS, Set.of(), new Random(164));
      assertThat(chaos.applied()).as("%s chaos: %s", key, chaos.reason()).isTrue();
      assertThat(chaos.state().explicits()).hasSize(1);
      checked++;
    }
    var expected =
        workbench.reviewedCatalogs().stream()
            .filter(
                catalog ->
                    catalog.metadata().weightPolicy().equals("VERIFIED_1_0_ORDINARY_WEIGHTS"))
            .count();
    assertThat(expected).isPositive();
    assertThat(checked).isEqualTo(expected);
  }

  /** 공개 태그가 일치하는 마나 획득 티어를 실제 동질화 엑잘의 확률 분모에 포함한다. */
  @Test
  void homogenisingExaltUsesPublishedQuarterstaffTagsAndWeights() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var initial = workbench.initial("wrapped-quarterstaff", 82).state();
    var item =
        new ItemState(
            initial.snapshotId(),
            initial.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            initial.implicits(),
            List.of(
                new ModifierInstance(
                    "crude-bow:suffix:of-the-locust",
                    Map.of("local_life_leech_from_physical_damage_permyriad", 600L))),
            Set.of());
    var simulator = workbench.simulator(item);
    var omen = Set.of(WorkbenchOmen.HOMOGENISING_EXALTATION.id());
    var choices = simulator.exaltChoices(item, WorkbenchCurrency.EXALTED, omen);
    var catalog = simulator.catalog();
    assertThat(
            choices.stream()
                .mapToInt(row -> catalog.find(row.modifierId()).orElseThrow().weight())
                .sum())
        .isEqualTo(79305);
    assertThat(choices)
        .filteredOn(
            row ->
                catalog.find(row.modifierId()).orElseThrow().stats().stream()
                    .anyMatch(stat -> stat.id().equals("base_mana_gained_on_enemy_death")))
        .hasSize(8)
        .allSatisfy(row -> assertThat(row.probability()).isEqualTo(750.0 / 79305.0));
    var applied =
        simulator.applyCustomExalt(
            item,
            WorkbenchCurrency.EXALTED,
            omen,
            new Random(12),
            "attuned-wand:suffix:of-absorption");
    assertThat(applied.applied()).isTrue();
    assertThat(applied.consumedOmens()).containsExactlyElementsOf(omen);
    assertThat(applied.state().explicits()).hasSize(2).containsAll(item.explicits());
  }

  /** 은퇴한 옵션에 게임 태그가 없으면 동질화 징조는 빈 태그 규칙을 적용한다. */
  @Test
  void homogenisingExaltIgnoresRetiredMarkerOnSavedGreatclub() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var initial = workbench.initial("felled-greatclub", 82).state();
    var item =
        new ItemState(
            initial.snapshotId(),
            initial.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            initial.implicits(),
            List.of(
                new ModifierInstance(
                    "one-hand-maces:suffix:of-dazing:StunDuration2",
                    Map.of("local_base_stun_duration_+%", 15L))),
            Set.of());
    var simulator = workbench.simulator(item);
    var omen = Set.of(WorkbenchOmen.HOMOGENISING_EXALTATION.id());
    var ordinary = simulator.exaltChoices(item, WorkbenchCurrency.EXALTED, Set.of());
    assertThat(ordinary).isNotEmpty();
    assertThat(simulator.exaltChoices(item, WorkbenchCurrency.EXALTED, omen))
        .containsExactlyElementsOf(ordinary);
    var applied = simulator.apply(item, WorkbenchCurrency.EXALTED, omen, new Random(12));
    assertThat(applied.applied()).isTrue();
    assertThat(applied.consumedOmens()).containsExactlyElementsOf(omen);
    assertThat(applied.state().explicits()).hasSize(2).containsAll(item.explicits());
  }

  /** 일반 추첨·방향 징조·보관 옵션이 같은 육척봉 카탈로그에서 각각 올바르게 동작한다. */
  @Test
  void quarterstaffUsesVerifiedLevelAndWeightWhileKeepingOldRolls() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var initial = workbench.initial("steelpoint-quarterstaff", 73).state();
    var item =
        new ItemState(
            initial.snapshotId(),
            initial.baseItemId(),
            73,
            ItemState.Rarity.RARE,
            initial.implicits(),
            List.of(),
            Set.of());
    var simulator = workbench.simulator(item);
    var choice = "ordinary:1.0:quarterstaves:LocalIncreasedCriticalStrikeChance6";
    var legacy = "crude-bow:suffix:of-unmaking";
    var omen = Set.of(WorkbenchOmen.DEXTRAL_EXALTATION.id());
    var below =
        new ItemState(
            item.snapshotId(),
            item.baseItemId(),
            72,
            item.rarity(),
            item.implicits(),
            List.of(),
            Set.of());
    assertThat(simulator.exaltChoices(below, WorkbenchCurrency.EXALTED, omen))
        .noneMatch(row -> row.modifierId().equals(choice));
    var choices = simulator.exaltChoices(item, WorkbenchCurrency.EXALTED, omen);
    assertThat(choices).noneMatch(row -> row.modifierId().equals(legacy));
    assertThat(choices)
        .filteredOn(row -> row.modifierId().equals(choice))
        .singleElement()
        .satisfies(row -> assertThat(row.probability()).isEqualTo(125.0 / 57450.0));
    var oldRoll = new ModifierInstance(legacy, Map.of("local_critical_strike_chance", 500L));
    var saved =
        new ItemState(
            item.snapshotId(),
            item.baseItemId(),
            73,
            item.rarity(),
            item.implicits(),
            List.of(oldRoll),
            Set.of());
    assertThat(new ItemStateValidator(simulator.catalog()).validate(saved)).isEmpty();
    assertThat(simulator.exaltChoices(saved, WorkbenchCurrency.EXALTED, omen))
        .noneMatch(row -> row.modifierId().equals(choice));
    assertThat(simulator.sourceMaterialTargets(WorkbenchCurrency.LESSER_ESSENCE_SEEKING, 73))
        .containsExactly("ordinary:1.0:quarterstaves:LocalIncreasedCriticalStrikeChance2");
    var staffs =
        workbench.reviewedCatalogs().stream()
            .filter(catalog -> catalog.base().id().contains("/FourQuarterstaff"))
            .toList();
    assertThat(staffs)
        .hasSize(18)
        .allSatisfy(
            catalog -> {
              assertThat(CatalogReleaseAvailability.poolPending(catalog.base().id())).isFalse();
              assertThat(
                      catalog.modifiers().values().stream()
                          .filter(modifier -> modifier.weight() > 0))
                  .hasSize(153);
            });
  }

  /** 신규 장비군의 공개 대상은 65레벨부터 올바른 슬롯에서만 선택하고 저장할 수 있다. */
  @Test
  void revealsReleaseWeaponsOnlyOnTheMatchingSideAndPreservesTheChosenRoll() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    for (var key :
        List.of("rending-staff", "broadsword", "bastard-sword", "glass-shank", "basket-trap")) {
      for (var level : List.of(64, 65)) {
        var initial = workbench.initial(key, level).state();
        var item =
            new ItemState(
                initial.snapshotId(),
                initial.baseItemId(),
                level,
                ItemState.Rarity.RARE,
                initial.implicits(),
                List.of(),
                Set.of());
        var catalog = ManualRevealCatalog.enrich(workbench.simulator(item).catalog());
        int candidates = 0;
        for (var side : List.of(AffixType.PREFIX, AffixType.SUFFIX)) {
          var abyss = AbyssCraftingState.from(item, catalog).addUnrevealed("slot", side, catalog);
          var ids =
              abyss.eligibleRevealIds("slot", catalog).stream()
                  .filter(id -> catalog.find(id).orElseThrow().tags().contains("reveal_only"))
                  .toList();
          candidates += ids.size();
          for (var id : ids) {
            var definition = catalog.find(id).orElseThrow();
            assertThat(definition.affixType()).isEqualTo(side);
            assertThat(definition.weight()).isZero();
            var values = new java.util.HashMap<String, Long>();
            definition.stats().forEach(stat -> values.put(stat.id(), stat.max()));
            var option = new ModifierInstance(id, values);
            var stored = abyss.selectDirect("slot", option, catalog).storedItem();
            assertThat(AbyssCraftingState.fromStoredItem(stored, catalog).storedItem().explicits())
                .containsExactly(option);
          }
        }
        assertThat(candidates)
            .as("%s level %d", key, level)
            .isEqualTo(level < 65 ? 0 : key.equals("rending-staff") ? 14 : 18);
      }
    }
  }

  @Test
  void allTenWandsRevealOnlyTheNewDamageOverTimeOptionAndKeepOldStoredRolls() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var old = "reveal:AbyssModWandUlamanPrefixBleedMagnitude";
    var current = "reveal:AbyssModWandUlamanPrefixDamageOverTime";
    var wands =
        workbench.reviewedCatalogs().stream()
            .filter(c -> c.base().id().contains("/Wands/"))
            .map(ManualRevealCatalog::enrich)
            .filter(c -> c.find(old).isPresent())
            .toList();
    assertThat(wands).hasSize(10);
    for (var catalog : wands) {
      var item =
          new ItemState(
              catalog.metadata().snapshotId(),
              catalog.base().id(),
              82,
              ItemState.Rarity.RARE,
              List.of(),
              List.of(),
              Set.of());
      var abyss =
          AbyssCraftingState.from(item, catalog).addUnrevealed("slot", AffixType.PREFIX, catalog);
      assertThat(abyss.eligibleRevealIds("slot", catalog)).contains(current).doesNotContain(old);
      for (long roll : List.of(73L, 74L, 89L, 90L)) {
        var option = new ModifierInstance(current, Map.of("damage_over_time_+%", roll));
        if (roll == 74 || roll == 89)
          assertThat(abyss.selectDirect("slot", option, catalog).storedItem().explicits())
              .containsExactly(option);
        else
          assertThatThrownBy(() -> abyss.selectDirect("slot", option, catalog))
              .isInstanceOf(IllegalArgumentException.class);
      }
      var saved = new ModifierInstance(old, Map.of("display_reveal_value_0", 30L));
      assertThatThrownBy(() -> abyss.selectDirect("slot", saved, catalog))
          .hasMessageContaining("no longer rolls");
      var stored =
          new ItemState(
                  item.snapshotId(),
                  item.baseItemId(),
                  82,
                  item.rarity(),
                  List.of(),
                  List.of(saved),
                  Set.of())
              .withDesecrated(List.of(new ItemState.DesecratedSlot("slot", AffixType.PREFIX, old)));
      assertThat(AbyssCraftingState.fromStoredItem(stored, catalog).storedItem().explicits())
          .containsExactly(saved);
    }
  }

  @Test
  void appliesCelestialAlloyToTheVerifiedNewWeaponClasses() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));

    var expected =
        Map.of(
            "rending-staff", "equipment:prefix:alloy-spell-level-mana-hybrid1",
            "broadsword", "equipment:prefix:alloy-accuracy-critical-chance-hybrid1-v2",
            "bastard-sword", "equipment:prefix:alloy-accuracy-critical-chance-hybrid1-v2",
            "glass-shank", "equipment:prefix:alloy-accuracy-critical-chance-hybrid1-v2");
    expected.forEach(
        (base, modifierId) -> {
          var initial = workbench.initial(base, 82).state();
          var catalog =
              workbench.reviewedCatalogs().stream()
                  .filter(c -> c.base().id().equals(initial.baseItemId()))
                  .findFirst()
                  .orElseThrow();
          var removable =
              catalog.modifiers().values().stream()
                  .filter(definition -> definition.weight() > 0)
                  .findFirst()
                  .orElseThrow();
          var values = new java.util.HashMap<String, Long>();
          removable.stats().forEach(stat -> values.put(stat.id(), stat.min()));
          var item =
              new ItemState(
                  initial.snapshotId(),
                  initial.baseItemId(),
                  82,
                  ItemState.Rarity.RARE,
                  initial.implicits(),
                  List.of(new ModifierInstance(removable.id(), values)),
                  Set.of());

          var simulator = workbench.simulator(item);
          var alloy =
              simulator.apply(item, WorkbenchCurrency.CELESTIAL_ALLOY, Set.of(), new Random(7));
          assertThat(alloy.applied()).as("%s: %s", base, alloy.reason()).isTrue();
          assertThat(alloy.state().explicits())
              .extracting(ModifierInstance::modifierId)
              .containsExactly(modifierId);
          var plan = simulator.recipePlan(item, WorkbenchCurrency.CELESTIAL_ALLOY, Set.of());
          assertThat(plan.branches())
              .singleElement()
              .satisfies(
                  branch ->
                      assertThat(branch.candidates())
                          .extracting(m -> m.id())
                          .containsExactly(modifierId));
        });
    assertThat(
            CatalogReleaseAvailability.materialPending(
                workbench.initial("basket-trap", 82).state().baseItemId(), "CELESTIAL_ALLOY"))
        .isTrue();
  }

  @Test
  void appliesCelestialAlloyAndPlansItsGuaranteedMartialModifier() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var initial = workbench.initial("brigand-mace", 82).state();
    var catalog =
        workbench.reviewedCatalogs().stream()
            .filter(c -> c.base().id().equals(initial.baseItemId()))
            .findFirst()
            .orElseThrow();
    var prefixIds =
        List.of("crude-bow:prefix:glinting", "crude-bow:prefix:heated", "crude-bow:prefix:frosted");
    var suffixId = "stocky-mitts:suffix:of-the-brute";
    var modifiers =
        java.util.stream.Stream.concat(prefixIds.stream(), java.util.stream.Stream.of(suffixId))
            .map(
                id -> {
                  var values = new java.util.HashMap<String, Long>();
                  catalog
                      .find(id)
                      .orElseThrow()
                      .stats()
                      .forEach(stat -> values.put(stat.id(), stat.min()));
                  return new ModifierInstance(id, values);
                })
            .toList();
    var item =
        new ItemState(
            initial.snapshotId(),
            initial.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            initial.implicits(),
            modifiers,
            Set.of());
    var simulator = workbench.simulator(item);
    var result = simulator.apply(item, WorkbenchCurrency.CELESTIAL_ALLOY, Set.of(), new Random(1));
    assertThat(result.applied()).as(result.reason()).isTrue();
    var removal = result.events().getFirst();
    assertThat(prefixIds).contains(removal.modifierId());
    assertThat(removal.selectionProbability()).isEqualTo(1.0 / 3);
    assertThat(result.state().explicits()).contains(modifiers.getLast());
    assertThat(result.state().explicits())
        .filteredOn(
            option ->
                option
                    .modifierId()
                    .equals("equipment:prefix:alloy-accuracy-critical-chance-hybrid1-v2"))
        .singleElement()
        .satisfies(
            option -> {
              assertThat(option.values()).doesNotContainKey("local_attack_speed_+%");
              assertThat(option.values().get("local_critical_strike_chance_+%")).isBetween(5L, 8L);
            });
    assertThat(simulator.recipePlan(item, WorkbenchCurrency.CELESTIAL_ALLOY, Set.of()).branches())
        .isNotEmpty()
        .allSatisfy(
            branch ->
                assertThat(branch.candidates())
                    .extracting(m -> m.id())
                    .containsExactly("equipment:prefix:alloy-accuracy-critical-chance-hybrid1-v2"));
  }

  @Test
  void usesVerifiedBodyArmourDrawsAndInitializesTheHammerWithItsNewImplicit() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var initial = workbench.initial("abyssal-cuirass", 82).state();
    var armour =
        new ItemState(
            initial.snapshotId(),
            initial.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            initial.implicits(),
            List.of(),
            Set.of());
    var simulator = workbench.simulator(armour);
    var result = simulator.apply(armour, WorkbenchCurrency.EXALTED, Set.of(), new Random(1));
    assertThat(result.applied()).isTrue();
    assertThat(result.state().explicits()).hasSize(1);
    assertThat(simulator.recipePlan(armour, WorkbenchCurrency.EXALTED, Set.of()).branches())
        .isNotEmpty();

    var hammer = workbench.initial("fortified-hammer", 82);
    assertThat(hammer.state().implicits())
        .singleElement()
        .satisfies(
            implicit -> {
              assertThat(implicit.values())
                  .containsExactlyEntriesOf(Map.of("slam_skill_jagged_ground_chance_%", 25L));
              assertThat(hammer.modifiers().get(implicit.modifierId()).text())
                  .isEqualTo("25% chance for Slam Skills to create Jagged Ground");
            });
  }

  /** 원본의 고정 옵션과 굴림 범위를 실제 작업대의 초기화와 검증에 적용한다. */
  @Test
  void initializesUpdatedAndNewImplicitsAndValidatesTheirReleaseRanges() {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));

    var bucket = workbench.initial("belt", 82).state();
    var belt =
        new ItemState(
            bucket.snapshotId(),
            bucket.baseItemId(),
            bucket.itemLevel(),
            bucket.rarity(),
            bucket.implicits(),
            List.of(),
            Set.of());
    var implicit = belt.implicits().getFirst();
    var validator =
        new ItemStateValidator(
            workbench.reviewedCatalogs().stream()
                .filter(c -> c.base().id().equals(belt.baseItemId()))
                .findFirst()
                .orElseThrow());
    assertThat(implicit.values()).containsExactlyEntriesOf(Map.of("flask_life_to_recover_+%", 40L));
    assertThat(validator.validate(belt)).isEmpty();
    for (long roll : List.of(20L, 30L, 41L)) {
      var item =
          new ItemState(
              belt.snapshotId(),
              belt.baseItemId(),
              belt.itemLevel(),
              belt.rarity(),
              List.of(
                  new ModifierInstance(
                      implicit.modifierId(), Map.of("flask_life_to_recover_+%", roll))),
              belt.explicits(),
              belt.conditions());
      assertThat(validator.validate(item).isEmpty()).as("roll %d", roll).isEqualTo(roll == 30);
    }
    assertThat(workbench.initial("brigand-mace", 82).state().implicits())
        .singleElement()
        .satisfies(
            option ->
                assertThat(option.values())
                    .containsExactlyEntriesOf(Map.of("flat_armour_break_on_hit", 25L)));
  }

  @Test
  void knownRuneCanStartSupportWhilePendingEffectsAndLegacySearchAreRejected() throws Exception {
    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var initial = workbench.initial("wand", 82).state();
    var base =
        new ItemState(
                initial.snapshotId(),
                initial.baseItemId(),
                82,
                ItemState.Rarity.RARE,
                initial.implicits(),
                List.of(),
                Set.of(),
                1)
            .withEquipmentQuality(0);
    var item = SocketAugments.install(base, 0, "Lesser_Storm_Rune");
    assertThat(
            SocketAugmentEffects.render(
                item.baseItemId(), "Lesser_Storm_Rune", item.installedAugments(), 1, false))
        .contains("Gain 12% of Damage as Extra Lightning Damage");

    var vizoma = SocketAugments.install(base, 0, "Soul_Core_of_Vizoma");
    assertThat(
            SocketAugmentEffects.render(
                vizoma.baseItemId(), "Soul_Core_of_Vizoma", vizoma.installedAugments(), 1, false))
        .contains("20% increased Critical Hit Chance for Spells");
    for (var key : List.of("glass-shank", "broadsword", "bastard-sword", "basket-trap")) {
      var weapon = workbench.initial(key, 82).state();
      assertThat(
              SocketAugmentEffects.render(
                  weapon.baseItemId(),
                  "Soul_Core_of_Vizoma",
                  List.of(new ItemState.InstalledAugment(0, "Soul_Core_of_Vizoma")),
                  1,
                  false))
          .contains("+150 to Accuracy Rating");
    }
    var simulator = workbench.simulator(item);
    var exalt = simulator.apply(item, WorkbenchCurrency.EXALTED, Set.of(), new Random(1));
    assertThat(exalt.applied()).isTrue();
    assertThat(exalt.state().installedAugments()).isEqualTo(item.installedAugments());
    assertThat(simulator.recipePlan(item, WorkbenchCurrency.EXALTED, Set.of()).branches())
        .isNotEmpty();
    assertThat(
            simulator
                .automaticIdentity()
                .fixedTargets()
                .get(WorkbenchCurrency.LESSER_ESSENCE_SORCERY))
        .containsExactly("ordinary:1.0:wands:MoreSpellDamageOnWeapon2");
    assertThat(
            simulator
                .apply(item, WorkbenchCurrency.ARCANISTS_ETCHER, Set.of(), new Random(1))
                .applied())
        .isTrue();

    var json = new ObjectMapper();
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var context = new GoalFilter.Context(item.snapshotId(), item.baseItemId(), item.itemLevel());
    var goal =
        new GoalFilter(
            1,
            goals.catalog(context).catalogVersion(),
            new GoalFilter.General(
                item.baseItemId(), new GoalFilter.Range(null, null), List.of(item.rarity()), 20),
            List.of(new GoalFilter.Group("start", GoalFilter.Type.AND, true, null, List.of())));
    var routes = new TestRouteService(workbench, goals, BackendSettings.defaults().testRoutes());
    var mvc =
        MockMvcBuilders.standaloneSetup(
                new TestRouteController(routes, json),
                new PathSearchController(null, json),
                new WorkbenchController(workbench, null, null, json))
            .setControllerAdvice(new GoalFilterErrors(), new PathSearchErrors())
            .build();
    var apply = "/api/v1/crafting/workbench/apply";
    mvc.perform(
            post(apply)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("state", item, "action", "EXALTED"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(true));
    for (var flux : List.of("CHILLING_FLUX", "BLAZING_FLUX", "CRACKLING_FLUX", "VOID_FLUX"))
      mvc.perform(
              post(apply)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(json.writeValueAsString(Map.of("state", item, "action", flux))))
          .andExpect(status().isUnprocessableEntity())
          .andExpect(jsonPath("$.code").value("CATALOG_DATA_UNCONFIRMED"));

    var support = "/api/v1/crafting/support/goal-filters/routes";
    var availability =
        json.readTree(getClass().getResourceAsStream("/catalog/release-availability.json"));
    var tiers = availability.required("pendingModifierTiers");
    assertThat(tiers.required("byBase").has(item.baseItemId())).isFalse();
    for (var start : List.of(base, item))
      mvc.perform(
              post(support)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(json.writeValueAsString(Map.of("item", start, "goal", goal))))
          .andExpect(
              result ->
                  assertThat(result.getResponse().getStatus())
                      .as(result.getResponse().getContentAsString())
                      .isEqualTo(200))
          .andExpect(jsonPath("$.routes").isArray());

    var stone = SocketAugments.install(base, 0, "Lesser_Stone_Rune");
    assertThat(
            SocketAugmentEffects.render(
                stone.baseItemId(), "Lesser_Stone_Rune", stone.installedAugments(), 1, false))
        .contains("Add 10% of maximum Energy Shield to your Stun Threshold");
    mvc.perform(
            post(support)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("item", stone, "goal", goal))))
        .andExpect(status().isOk());

    var liberation = SocketAugments.install(base, 0, "Rune_of_Acrobatics");
    assertThat(com.poe2craft.shared.item.SocketAugmentText.effects(liberation))
        .containsExactly("+1 Charm Slots");
    mvc.perform(
            post(support)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("item", liberation, "goal", goal))))
        .andExpect(status().isOk());
    mvc.perform(
            post("/api/v1/crafting/path-searches")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    json.writeValueAsString(Map.of("start", Map.of("item", item), "goal", goal))))
        .andExpect(status().isUnprocessableEntity());
  }
}
