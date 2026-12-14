package com.poe2craft.shared.crafting.domain;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.application.CatalogCraftingService;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.SolarAmulet;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Rusted·Cuirass·에센스 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code catalog}: 이 인스턴스가 사용하는 검증된 카탈로그 ({@code ItemCatalog}).
 *   <li>{@code simulator}: 공통 제작 규칙 실행기 ({@code WorkbenchSimulator}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code actions()}: 현재 상태에서 가능한 행동과 불가 이유를 조회한다. 반환: {@code Stream<WorkbenchCurrency>}.
 *   <li>{@code perfect()}: 완벽 값을 조회·구성한다. 반환: {@code Stream<WorkbenchCurrency>}.
 *   <li>{@code state(level, rarity, ids)}: 현재 상태 표현을 조회한다. 입력: {@code level}(레벨), {@code
 *       rarity}(희귀도), {@code ids}(식별자목록). 반환: {@code ItemState}.
 *   <li>{@code exactTargetsLevelsAtomicRefusalsAndNumericSource(action)}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 입력: {@code action}(행동).
 *   <li>{@code crystallisationRemovalSidesLocksAndPairConflict(action)}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 입력: {@code action}(행동).
 *   <li>{@code completeWeightedPoolNoSpecialSpawnAndNoImplicitLottery()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code independentFifthBaseAndPreviousCatalogsRemainIntact()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 * </ul>
 */
class RustedCuirassEssenceTest {
  final ItemCatalog catalog = ItemCatalogLoader.loadBody();
  final WorkbenchSimulator simulator =
      new WorkbenchSimulator(
          catalog,
          new CraftingEngine(catalog),
          catalog.modifiers().values().stream()
              .filter(d -> d.stats().size() > 1)
              .map(ModifierDefinition::id)
              .collect(java.util.stream.Collectors.toSet()),
          Map.of(),
          BodyEssenceTargets.REPLACEMENTS);

  static Stream<WorkbenchCurrency> actions() {
    return perfect();
  }

  static Stream<WorkbenchCurrency> perfect() {
    return Stream.of(
        WorkbenchCurrency.PERFECT_ESSENCE_BODY,
        WorkbenchCurrency.PERFECT_ESSENCE_RUIN,
        WorkbenchCurrency.PERFECT_ESSENCE_SEEKING);
  }

  ItemState state(int level, ItemState.Rarity rarity, String... ids) {
    return new ItemState(
        catalog.metadata().snapshotId(),
        BodyEssenceTargets.BASE_ID,
        level,
        rarity,
        List.of(),
        Arrays.stream(ids)
            .map(
                id -> {
                  var d = catalog.find(id).orElseThrow();
                  var values = new LinkedHashMap<String, Long>();
                  d.stats().forEach(s -> values.put(s.id(), s.min()));
                  return new ModifierInstance(id, values);
                })
            .toList(),
        Set.of());
  }

  @ParameterizedTest
  @MethodSource("actions")
  void exactTargetsLevelsAtomicRefusalsAndNumericSource(WorkbenchCurrency action) {
    boolean replacement = !action.replacementModifiers().isEmpty();
    var id =
        replacement
            ? action.replacementModifiers().getFirst()
            : BodyEssenceTargets.REPLACEMENTS.get(action).getFirst();
    var target = catalog.find(id).orElseThrow();
    var rarity = replacement ? ItemState.Rarity.RARE : ItemState.Rarity.MAGIC;
    var before = state(target.requiredItemLevel(), rarity, "rusted-cuirass:prefix:hale");
    var r = simulator.apply(before, action, Set.of(WorkbenchOmen.BLESSED.id()), new Random(17));
    assertThat(r.applied()).isTrue();
    assertThat(r.state().rarity()).isEqualTo(ItemState.Rarity.RARE);
    assertThat(r.events().getLast().modifierId()).isEqualTo(id);
    assertThat(r.events().getLast().selectionProbability()).isEqualTo(1);
    assertThat(new ItemStateValidator(catalog).validate(r.state())).isEmpty();
    assertThat(r.consumedOmens()).isEmpty();
    assertThat(r.remainingOmens()).containsExactly(WorkbenchOmen.BLESSED.id());
    if (!replacement) assertThat(r.state().explicits()).containsAll(before.explicits());
    var range = target.stats().getFirst();
    if (range.min() != range.max())
      assertThat(r.assumptions())
          .anySatisfy(
              a -> {
                assertThat(a.id()).isEqualTo("assumed-source-integer-roll-v1");
                assertThat(a.sourceUrl()).isEqualTo(target.sourceUrl());
                assertThat(a.reason()).contains("UNVERIFIED");
              });
    else
      assertThat(r.assumptions())
          .noneSatisfy(a -> assertThat(a.id()).isEqualTo("assumed-source-integer-roll-v1"));
    var low = state(target.requiredItemLevel() - 1, rarity, "rusted-cuirass:prefix:hale");
    var denied = simulator.apply(low, action, Set.of(), new Random(17));
    assertThat(denied.applied()).isFalse();
    assertThat(denied.state()).isEqualTo(low);
    assertThat(
            simulator
                .apply(state(82, ItemState.Rarity.NORMAL), action, Set.of(), new Random(17))
                .applied())
        .isFalse();
    var overlap =
        replacement ? state(82, rarity, id, "rusted-cuirass:prefix:hale") : state(82, rarity, id);
    var conflict = simulator.apply(overlap, action, Set.of(), new Random(17));
    assertThat(conflict.applied()).isFalse();
    assertThat(conflict.state()).isEqualTo(overlap);
  }

  @ParameterizedTest
  @MethodSource("perfect")
  void crystallisationRemovalSidesLocksAndPairConflict(WorkbenchCurrency action) {
    var before =
        state(
            82,
            ItemState.Rarity.RARE,
            "rusted-cuirass:prefix:hale",
            "rusted-cuirass:suffix:of-the-brute");
    var seen = new HashSet<String>();
    for (int i = 0; i < 40; i++) {
      var r = simulator.apply(before, action, Set.of(), new Random(i * 104729L));
      assertThat(r.applied()).isTrue();
      assertThat(r.events().getFirst().selectionProbability()).isEqualTo(.5);
      seen.add(r.events().getFirst().modifierId());
    }
    assertThat(seen).hasSize(2);
    for (var omen :
        List.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION, WorkbenchOmen.DEXTRAL_CRYSTALLISATION)) {
      var r =
          simulator.apply(
              before, action, Set.of(omen.id(), WorkbenchOmen.BLESSED.id()), new Random(17));
      assertThat(r.applied()).isTrue();
      assertThat(catalog.find(r.events().getFirst().modifierId()).orElseThrow().affixType())
          .isEqualTo(omen.affix());
      assertThat(r.consumedOmens()).containsExactly(omen.id());
      assertThat(r.remainingOmens()).containsExactly(WorkbenchOmen.BLESSED.id());
    }
    var locked =
        new ModifierInstance(
            before.explicits().getFirst().modifierId(),
            before.explicits().getFirst().values(),
            true);
    var state =
        new ItemState(
            before.snapshotId(),
            before.baseItemId(),
            82,
            before.rarity(),
            List.of(),
            List.of(locked, before.explicits().getLast()),
            Set.of());
    assertThat(simulator.apply(state, action, Set.of(), new Random(17)).state().explicits())
        .contains(locked);
    var refused =
        simulator.apply(
            before,
            action,
            Set.of(
                WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id(),
                WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id()),
            new Random(17));
    assertThat(refused.applied()).isFalse();
    assertThat(refused.state()).isEqualTo(before);
    assertThat(refused.consumedOmens()).isEmpty();
  }

  @Test
  void completeWeightedPoolNoSpecialSpawnAndNoImplicitLottery() {
    assertThat(catalog.modifiers()).hasSize(155);
    assertThat(catalog.modifiers().values().stream().filter(d -> d.weight() > 0)).hasSize(144);
    assertThat(catalog.metadata().prefixCount()).isEqualTo(69);
    assertThat(catalog.metadata().suffixCount()).isEqualTo(86);
    assertThat(catalog.metadata().prefixWeight()).isEqualTo(54000);
    assertThat(catalog.metadata().suffixWeight()).isEqualTo(70500);
    assertThat(catalog.base().hasImplicit()).isFalse();
    assertThat(catalog.modifiers().values().stream().filter(d -> d.stats().size() > 1)).hasSize(19);
    for (int i = 0; i < 60; i++) {
      var r =
          simulator.apply(
              state(82, ItemState.Rarity.NORMAL),
              WorkbenchCurrency.ALCHEMY,
              Set.of(),
              new Random(i));
      assertThat(r.applied()).isTrue();
      assertThat(r.state().explicits())
          .allSatisfy(
              m -> assertThat(catalog.find(m.modifierId()).orElseThrow().weight()).isPositive());
      assertThat(new ItemStateValidator(catalog).validate(r.state())).isEmpty();
    }
    assertThat(simulator.actions(state(82, ItemState.Rarity.NORMAL), Set.of()))
        .hasSize(65)
        .filteredOn(entry -> entry.action() == WorkbenchCurrency.ESSENCE_HYSTERIA)
        .singleElement()
        .satisfies(entry -> assertThat(entry.available()).isFalse());
    assertThat(simulator.referenceEssenceTargets())
        .containsEntry("ESSENCE_HYSTERIA", List.of("rusted-cuirass:prefix:edged"));
    assertThat(
            simulator
                .apply(
                    state(82, ItemState.Rarity.NORMAL),
                    WorkbenchCurrency.ARTIFICER,
                    Set.of(),
                    new Random(17))
                .applied())
        .isFalse();
  }

  @Test
  void independentFifthBaseAndPreviousCatalogsRemainIntact() {
    var solar = ItemCatalogLoader.loadDefault();
    var service =
        new CatalogCraftingService(
            solar,
            new WorkbenchSimulator(solar, new CraftingEngine(solar)),
            StockyCraftingFixture.stocky(),
            ItemCatalogLoader.loadBow(),
            ItemCatalogLoader.loadWand(),
            catalog);
    assertThat(service.initial("body", 82).state().baseItemId())
        .isEqualTo(BodyEssenceTargets.BASE_ID);
    assertThat(service.initial("body", 82).augmentSockets()).isZero();
    assertThat(service.initial("body", 82).qualityLimit().maximumQuality()).isEqualTo(20);
    assertThat(service.initial("body", 82).ruleVersion())
        .isEqualTo(
            "equipment-currency-v1-body-workbench-perfect-essence-v1-homogenising-legacy-v1-legacy-five-v1-omen-composition-v2-fracture-whittling-v3-catalyst-max-v1-refined-sapphire-v1-quality-cap-preserve-v2-sanctification-unfractured-rounded-v3-user-selected-equipment-quality-maximum-v2-quality-infuser-once-plus-ten-v1-essence-full-side-v1-augment-weight-v1-resistance-magnitude-v1");
    for (var prior : Map.of("bow", 173, "wand", 261).entrySet()) {
      var modifiers = service.initial(prior.getKey(), 82).modifiers();
      assertThat(modifiers).hasSize(prior.getValue() + 2);
      assertThat(modifiers.values())
          .filteredOn(d -> d.familyIds().contains("EssenceAbyss"))
          .extracting(ModifierDefinition::affixType, ModifierDefinition::weight)
          .containsExactlyInAnyOrder(
              tuple(ModifierDefinition.AffixType.PREFIX, 0),
              tuple(ModifierDefinition.AffixType.SUFFIX, 0));
    }
    assertThat(service.initial("stocky", 82).modifiers()).hasSize(255);
    assertThat(service.initial("body", 82).metadata().sourceUrl())
        .isEqualTo("https://poe2db.tw/us/Body_Armours_str#ModifiersCalc");
    assertThat(service.initial("solar", 82).modifiers()).hasSize(241);
    assertThat(
            new WorkbenchSimulator(solar, new CraftingEngine(solar))
                .apply(
                    SolarAmulet.initial(solar, 82, 15),
                    WorkbenchCurrency.PERFECT_ESSENCE_BODY,
                    Set.of(),
                    new Random(17))
                .applied())
        .isFalse();
  }
}
