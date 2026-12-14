package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import com.poe2craft.shared.probability.Fraction;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 후속 제작 결과가 같은 비목표 티어만 묶고 절사의 징조·수치 목표·분열에는 실제 차이를 보존한다. */
class RecipeStateGroupsTest {
  private final RecipeTransitionsTest fixture = new RecipeTransitionsTest();
  private final String upperLife = "ordinary:1.0:amulets:IncreasedLife8";
  private final ItemState lower = fixture.item(ItemState.Rarity.RARE, fixture.life);
  private final ItemState upper = fixture.item(ItemState.Rarity.RARE, upperLife);

  /** 교체형 에센스만 남은 경우의 생명력 티어는 같은 쪽·같은 차단 계열이다. 미보유 B(M) 목표에 절사의 징조가 가능하면 등급 순서를 지킨다. */
  @Test
  void equalFamilyTiersShareMassOnlyWhenTheirLevelAndValuesAreIrrelevant() {
    var craft = new RouteCards.Source("C", "PERFECT_ESSENCE_ENHANCEMENT", null);
    var crafted =
        new RouteCards.Card(
            List.of(new RouteCards.Option(1, Map.of(fixture.defences, List.of(craft)))), 0);
    var writing =
        new RecipeStateGroups(
            fixture.catalog, crafted, Set.of(fixture.defences), true, Set.of(), false);
    assertThat(writing.key(lower)).isEqualTo(writing.key(upper));
    var numeric =
        new RecipeStateGroups(
            fixture.catalog,
            crafted,
            Set.of(fixture.defences),
            false,
            Set.of("base_maximum_life"),
            false);
    assertThat(numeric.key(lower)).isNotEqualTo(numeric.key(upper));
    assertThat(numeric.terminalKey(lower)).isNull();
    var fracture = new ModifierInstance(fixture.life, lower.explicits().getFirst().values(), true);
    var original = RecipeStateGroups.withAffixes(lower, lower.rarity(), List.of(fracture));
    assertThat(writing.key(original)).isSameAs(original);
    assertThat(writing.terminalKey(original)).isNull();
    assertThat(writing.terminalKey(lower)).isNotNull().isEqualTo(writing.terminalKey(upper));
    var draw = new RouteCards.Source("B", null, RouteCards.Frequency.M);
    var target =
        new RouteCards.Card(
            List.of(new RouteCards.Option(1, Map.of(fixture.strength, List.of(draw)))), 0);
    var chaos =
        new RecipeStateGroups(
            fixture.catalog, target, Set.of(fixture.strength), true, Set.of(), false);
    assertThat(chaos.key(lower)).isNotEqualTo(chaos.key(upper));
  }

  /** 남은 목표가 L뿐이어도 품질 상한을 절사할 수 있으면 다른 접두의 최저 레벨 동률을 구분해야 한다. */
  @Test
  void qualityWhittlingRetainsRemovalLevelsForALowTarget() {
    var draw = new RouteCards.Source("B", null, RouteCards.Frequency.L);
    var card =
        new RouteCards.Card(
            List.of(new RouteCards.Option(1, Map.of(fixture.strength, List.of(draw)))), 0);
    var quality =
        new RecipeStateGroups(
            fixture.catalog, card, Set.of(fixture.strength), true, Set.of(), true);
    assertThat(quality.key(lower)).isNotEqualTo(quality.key(upper));
  }

  /** 카오스 주문 레벨이 +7로 고정된 지팡이와 +5~6인 지팡이는 Divine 사용 가능 여부가 다르다. */
  @Test
  void fixedAndRerollableNonTargetStaffTiersStaySeparate() {
    // These two same-family suffixes have been retired in 1.0. Only the archived
    // catalog actually rolls both the fixed +7 and the variable +5–6 tiers.
    var catalog =
        com.poe2craft.shared.crafting.domain.HistoricalCatalogFixture.forBase(
            ItemCatalogLoader.loadTopBase("perching-staff").base().id());
    var workbench = new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
    var stat = "chaos_spell_skill_gem_level_+";
    var fixedMod =
        new ModifierInstance(
            "staves:suffix:of-armageddon:GlobalChaosSpellGemsLevelTwoHandWeapon5",
            Map.of(stat, 7L));
    var variableMod =
        new ModifierInstance(
            "staves:suffix:of-havoc:GlobalChaosSpellGemsLevelTwoHandWeapon4", Map.of(stat, 5L));
    var fixed =
        new ItemState(
            catalog.metadata().snapshotId(),
            catalog.base().id(),
            82,
            ItemState.Rarity.RARE,
            List.of(),
            List.of(fixedMod),
            Set.of());
    var variable = RecipeStateGroups.withAffixes(fixed, fixed.rarity(), List.of(variableMod));
    var groups =
        new RecipeStateGroups(
            catalog, new RouteCards.Card(List.of(), 0), Set.of(), false, Set.of(), false);
    assertThat(workbench.availability(fixed, WorkbenchCurrency.DIVINE, Set.of()).available())
        .isFalse();
    assertThat(workbench.availability(variable, WorkbenchCurrency.DIVINE, Set.of()).available())
        .isTrue();
    assertThat(groups.key(fixed)).isNotEqualTo(groups.key(variable));
    assertThat(groups.terminalKey(fixed)).isNotEqualTo(groups.terminalKey(variable));
  }

  @Test
  void directionalFillCountsEachUnorderedStateOnceWithBothOrderedProbabilities() {
    var source = new RouteCards.Source("B", null, RouteCards.Frequency.M);
    var goal = new RouteCards.Option(1, Map.of(fixture.strength, List.of(source)));
    var card = new RouteCards.Card(List.of(goal), 0);
    var targets = goal.tiers().keySet();
    // 같은 제거 레벨의 두 티어를 가진 풀에서 티어 압축과 AB/BA 질량 합산을 함께 검증한다.
    var alias = "ordinary:1.0:amulets:IncreasedLife6";
    var level = fixture.catalog.find(fixture.life).orElseThrow().requiredItemLevel();
    var definitions =
        fixture.catalog.modifiers().values().stream()
            .map(
                d ->
                    d.id().equals(alias)
                        ? new ModifierDefinition(
                            d.id(),
                            d.name(),
                            d.layer(),
                            d.affixType(),
                            d.familyIds(),
                            level,
                            d.weight(),
                            d.tier(),
                            d.text(),
                            d.stats(),
                            d.tags(),
                            d.sourceUrl())
                        : d)
            .toList();
    var catalog = new ItemCatalog(fixture.catalog.metadata(), fixture.catalog.base(), definitions);
    var groups = new RecipeStateGroups(catalog, card, targets, true, Set.of(), true);
    assertThat(groups.fillDummies()).doesNotContainKey(fixture.strength);
    assertThat(groups.fillDummies().get(fixture.life))
        .isNotNull()
        .isNotEqualTo(groups.fillDummies().get(upperLife));
    assertThat(groups.fillDummies().get(alias)).isEqualTo(groups.fillDummies().get(fixture.life));
    groups.distinguish(upperLife);
    assertThat(groups.fillDummies()).doesNotContainKey(upperLife);
    var omens = Set.of(WorkbenchOmen.SINISTRAL_EXALTATION, WorkbenchOmen.GREATER_EXALTATION);
    var item = fixture.item(ItemState.Rarity.RARE, fixture.strength);
    var draws =
        new RecipeTransitions(new WorkbenchSimulator(catalog, new CraftingEngine(catalog)), true);
    var exact = draws.successors(item, "EXALTED", omens, targets, 60000, true);
    var grouped =
        draws.successors(item, "EXALTED", omens, targets, 60000, true, groups.fillDummies());
    assertThat(exact.complete()).isTrue();
    assertThat(grouped.complete()).isTrue();
    assertThat(grouped.outcomes()).hasSizeLessThan(exact.outcomes().size());
    var expected = new HashMap<ItemState, Fraction>();
    exact
        .outcomes()
        .forEach(o -> expected.merge(groups.key(o.state()), o.probability(), Fraction::add));
    var actual = new HashMap<ItemState, Fraction>();
    grouped
        .outcomes()
        .forEach(o -> actual.merge(groups.key(o.state()), o.probability(), Fraction::add));
    assertThat(actual).isEqualTo(expected);
    var size = grouped.outcomes().size();
    assertThat(draws.successors(item, "EXALTED", omens, targets, size, true, groups.fillDummies()))
        .isEqualTo(grouped);
    assertThat(
            draws
                .successors(item, "EXALTED", omens, targets, size - 1, true, groups.fillDummies())
                .complete())
        .isFalse();
  }

  /** 실제 등급별 리갈 풀의 미적중 질량을 하나씩 합한 결과와 대표 상태의 값·도달 확률을 대조한다. */
  @Test
  void finishingRegalMassAndWitnessComeFromTheActualGradePool() {
    var draw = new RouteCards.Source("B", null, RouteCards.Frequency.M);
    var target = new RouteCards.Option(1, Map.of(fixture.strength, List.of(draw)));
    var card = new RouteCards.Card(List.of(target), 0);
    var ids = target.tiers().keySet();
    var stat = Set.of("additional_strength");
    var groups = new RecipeStateGroups(fixture.catalog, card, ids, false, stat, false);
    var transitions = new RecipeTransitions(fixture.workbench, false, stat, List.of(target));
    var magic = fixture.item(ItemState.Rarity.MAGIC, fixture.life);
    for (String action : List.of("REGAL", "GREATER_REGAL", "PERFECT_REGAL")) {
      var raw = transitions.successors(magic, action, Set.of(), ids, 100_000);
      var folded =
          transitions.successors(
              magic, action, Set.of(), ids, 100_000, true, groups.finishingDummies());
      assertThat(raw.complete()).isTrue();
      assertThat(folded.complete()).isTrue();
      assertThat(folded.outcomes().size()).isLessThan(raw.outcomes().size());
      var expected = new LinkedHashMap<ItemState, Fraction>();
      var witnesses = new HashMap<ItemState, ItemState>();
      for (var outcome : raw.outcomes()) {
        var key = groups.terminalKey(outcome.state());
        if (key == null) key = outcome.state();
        expected.merge(key, outcome.probability(), Fraction::add);
        witnesses.putIfAbsent(key, outcome.state());
      }
      var actual = new LinkedHashMap<ItemState, Fraction>();
      for (var outcome : folded.outcomes()) {
        var key = groups.terminalKey(outcome.state());
        if (key == null) key = outcome.state();
        assertThat(outcome.state()).isEqualTo(witnesses.get(key));
        actual.merge(key, outcome.probability(), Fraction::add);
      }
      assertThat(actual.entrySet()).containsExactlyElementsOf(expected.entrySet());
      for (int budget : List.of(1, folded.outcomes().size() - 1, folded.outcomes().size())) {
        var limited =
            transitions.successors(
                magic, action, Set.of(), ids, budget, true, groups.finishingDummies());
        assertThat(limited.outcomes()).isEqualTo(folded.outcomes().subList(0, budget));
        assertThat(limited.complete()).isEqualTo(budget == folded.outcomes().size());
      }
      assertThat(actual.values().stream().reduce(Fraction.ZERO, Fraction::add))
          .isEqualTo(Fraction.ONE);
    }
  }

  /** 희귀 목표는 먼저 승급하고 현재 수치가 미달할 때만 마지막에 신성한 오브를 쓴다. */
  @Test
  void rarityAloneDoesNotRequireADivine() {
    var source = new RouteCards.Source("B", null, RouteCards.Frequency.M);
    var card =
        new RouteCards.Card(
            List.of(new RouteCards.Option(1, Map.of(fixture.life, List.of(source)))),
            0,
            Set.of(ItemState.Rarity.RARE));
    var divine = new RecipeRoutePlanner.Step("DIVINE", List.of(), List.of(), List.of(), null);
    var regal = new RecipeRoutePlanner.Step("REGAL", List.of(), List.of(), List.of(), null);
    var shape = fixture.item(ItemState.Rarity.MAGIC, fixture.life);
    java.util.function.Predicate<ItemState> goal =
        s ->
            s.rarity() == ItemState.Rarity.RARE
                && s.explicits().stream()
                    .anyMatch(
                        m ->
                            m.modifierId().equals(fixture.life)
                                && m.values().get("base_maximum_life") >= 119);
    for (long value : List.of(100L, 119L)) {
      var magic =
          RecipeStateGroups.withAffixes(
              shape,
              shape.rarity(),
              List.of(new ModifierInstance(fixture.life, Map.of("base_maximum_life", value))));
      var result =
          RecipeRoutePlanner.evaluateFixed(
              fixture.workbench,
              magic,
              card,
              goal,
              100000,
              false,
              null,
              List.of(divine, regal),
              Set.of("base_maximum_life"));
      assertThat(result.routes()).isEmpty();
      var suggestions =
          RecipeRoutePlanner.calculate(
              fixture.workbench,
              magic,
              List.of(card),
              goal,
              100000,
              false,
              null,
              Set.of("base_maximum_life"));
      var actions =
          suggestions.routes().stream()
              .map(r -> r.steps().stream().map(RecipeRoutePlanner.Step::action).toList())
              .toList();
      assertThat(actions).doesNotContain(List.of("DIVINE", "REGAL"));
      if (value < 119) {
        assertThat(actions).contains(List.of("REGAL", "DIVINE"));
      } else {
        assertThat(actions).contains(List.of("REGAL")).doesNotContain(List.of("REGAL", "DIVINE"));
      }
    }
  }
}
