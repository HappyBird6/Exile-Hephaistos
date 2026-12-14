package com.poe2craft.shared.crafting.domain;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.application.CatalogCraftingService;
import com.poe2craft.shared.item.EquipmentCurrencyCatalog;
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
 * Iron·반지·에센스 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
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
 *   <li>{@code fixedImplicit()}: 고정·암시옵션 값을 조회·구성한다. 반환: {@code List<ModifierInstance>}.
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
 *   <li>{@code divinePreservesProjectionAndBlessedHasNoTarget()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다.
 *   <li>{@code fixedImplicitCannotBeForgedAndDoesNotBlockExplicitPhysicalFamily()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class IronRingEssenceTest {
  final ItemCatalog catalog = ItemCatalogLoader.loadRing();
  final WorkbenchSimulator simulator =
      new WorkbenchSimulator(
          catalog,
          new CraftingEngine(catalog),
          catalog.modifiers().values().stream()
              .filter(d -> d.stats().size() > 1)
              .map(ModifierDefinition::id)
              .collect(java.util.stream.Collectors.toSet()),
          Map.of());

  static Stream<WorkbenchCurrency> actions() {
    return perfect();
  }

  static Stream<WorkbenchCurrency> perfect() {
    return Stream.of(WorkbenchCurrency.PERFECT_ESSENCE_MIND);
  }

  List<ModifierInstance> fixedImplicit() {
    return List.of(
        new ModifierInstance(
            RingEssenceTargets.IMPLICIT_ID,
            Map.of(
                "attack_minimum_added_physical_damage",
                1L,
                "attack_maximum_added_physical_damage",
                4L)));
  }

  ItemState state(int level, ItemState.Rarity rarity, String... ids) {
    return new ItemState(
        catalog.metadata().snapshotId(),
        RingEssenceTargets.BASE_ID,
        level,
        rarity,
        fixedImplicit(),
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
            : action.replacementModifiers().getFirst();
    var target = catalog.find(id).orElseThrow();
    var rarity = replacement ? ItemState.Rarity.RARE : ItemState.Rarity.MAGIC;
    var before = state(target.requiredItemLevel(), rarity, "iron-ring:prefix:hale");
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
    var low = state(target.requiredItemLevel() - 1, rarity, "iron-ring:prefix:hale");
    var denied = simulator.apply(low, action, Set.of(), new Random(17));
    assertThat(denied.applied()).isFalse();
    assertThat(denied.state()).isEqualTo(low);
    assertThat(
            simulator
                .apply(state(82, ItemState.Rarity.NORMAL), action, Set.of(), new Random(17))
                .applied())
        .isFalse();
    var overlap =
        replacement ? state(82, rarity, id, "iron-ring:prefix:hale") : state(82, rarity, id);
    var conflict = simulator.apply(overlap, action, Set.of(), new Random(17));
    assertThat(conflict.applied()).isFalse();
    assertThat(conflict.state()).isEqualTo(overlap);
  }

  @ParameterizedTest
  @MethodSource("perfect")
  void crystallisationRemovalSidesLocksAndPairConflict(WorkbenchCurrency action) {
    var before =
        state(82, ItemState.Rarity.RARE, "iron-ring:prefix:hale", "iron-ring:suffix:of-the-brute");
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
            fixedImplicit(),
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
    assertThat(catalog.modifiers()).hasSize(234);
    assertThat(catalog.modifiers().values().stream().filter(d -> d.weight() > 0)).hasSize(203);
    assertThat(catalog.metadata().prefixCount()).isEqualTo(125);
    assertThat(catalog.metadata().suffixCount()).isEqualTo(108);
    assertThat(catalog.metadata().prefixWeight()).isEqualTo(69500);
    assertThat(catalog.metadata().suffixWeight()).isEqualTo(92100);
    assertThat(catalog.base().hasImplicit()).isTrue();
    assertThat(catalog.modifiers().values().stream().filter(d -> d.stats().size() > 1)).hasSize(40);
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
    assertThat(simulator.actions(state(82, ItemState.Rarity.NORMAL), Set.of())).hasSize(61);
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
            ItemCatalogLoader.loadBody(),
            ItemCatalogLoader.loadSceptre(),
            ItemCatalogLoader.loadBelt(),
            ItemCatalogLoader.loadHelmet(),
            catalog);
    assertThat(service.initial("ring", 82).state().baseItemId())
        .isEqualTo(RingEssenceTargets.BASE_ID);
    assertThat(service.initial("ring", 82).augmentSockets()).isNull();
    assertThat(service.initial("ring", 82).qualityLimit().maximumQuality()).isEqualTo(20);
    assertThat(service.initial("ring", 82).ruleVersion())
        .isEqualTo(
            "equipment-currency-v1-ring-workbench-perfect-essence-v1-homogenising-legacy-v1-legacy-five-v1-omen-composition-v2-fracture-whittling-v3-catalyst-max-v1-refined-sapphire-v1-quality-cap-preserve-v2-sanctification-unfractured-rounded-v3-user-selected-equipment-quality-maximum-v2-quality-infuser-once-plus-ten-v1-essence-full-side-v1-augment-weight-v1-resistance-magnitude-v1");
    assertThat(service.initial("bow", 82).modifiers()).hasSize(175);
    assertThat(service.initial("wand", 82).modifiers()).hasSize(263);
    assertThat(service.initial("stocky", 82).modifiers()).hasSize(255);
    assertThat(service.initial("ring", 82).metadata().sourceUrl())
        .isEqualTo("https://poe2db.tw/us/Rings#ModifiersCalc");
    assertThat(service.initial("solar", 82).modifiers()).hasSize(241);
    assertThat(
            new WorkbenchSimulator(solar, new CraftingEngine(solar))
                .apply(
                    SolarAmulet.initial(solar, 82, 15),
                    WorkbenchCurrency.PERFECT_ESSENCE_MIND,
                    Set.of(),
                    new Random(17))
                .applied())
        .isFalse();
  }

  @Test
  void breachRaisesIronRingQualityAndPreservesItsPublishedSnapshot() {
    var current = EquipmentCurrencyCatalog.enrich(catalog);
    assertThat(current.compatibleSnapshotIds())
        .contains(
            "equipment-currency-814c7ff8809e4a58c4435d7b9a6f075d76d0e0a23080907eea0cb8dd2a9c9ebb");
    assertThat(current.find(QualityLimitRules.BREACH_ID).orElseThrow().weight()).isZero();
    var before =
        new ItemState(
            current.metadata().snapshotId(),
            current.base().id(),
            82,
            ItemState.Rarity.RARE,
            fixedImplicit(),
            state(82, ItemState.Rarity.RARE, "iron-ring:prefix:hale").explicits(),
            Set.of());
    var workbench = simulator.forCatalog(current);
    var breach = workbench.apply(before, WorkbenchCurrency.ESSENCE_BREACH, Set.of(), new Random(1));
    assertThat(breach.applied()).isTrue();
    assertThat(breach.qualityLimit().maximumQuality()).isEqualTo(40);
    var quality =
        workbench.apply(breach.state(), WorkbenchCurrency.CATALYST_XOPH, Set.of(), new Random(2));
    assertThat(quality.applied()).isTrue();
    assertThat(quality.state().catalystQuality().amount()).isEqualTo(40);
    // Breach replaced Hale with a fractured crafted modifier. No removable option remains.
    var removed =
        workbench.apply(quality.state(), WorkbenchCurrency.ANNULMENT, Set.of(), new Random(3));
    assertThat(removed.applied()).isFalse();
    assertThat(removed.events()).isEmpty();
    assertThat(removed.state()).isEqualTo(quality.state());
    assertThat(removed.state().explicits())
        .singleElement()
        .satisfies(
            mod -> {
              assertThat(mod.modifierId()).isEqualTo(QualityLimitRules.BREACH_ID);
              assertThat(mod.fractured()).isTrue();
              assertThat(mod.crafted()).isTrue();
            });
    assertThat(removed.qualityLimit().maximumQuality()).isEqualTo(40);
    assertThat(removed.state().catalystQuality()).isEqualTo(quality.state().catalystQuality());
    assertThat(new ItemStateValidator(current).validate(removed.state())).isEmpty();
  }

  @Test
  void divinePreservesProjectionAndBlessedHasNoTarget() {
    var before =
        state(82, ItemState.Rarity.RARE, "iron-ring:prefix:hale", "iron-ring:suffix:of-the-brute");
    var omens = Set.of(WorkbenchOmen.BLESSED.id());
    var r = simulator.apply(before, WorkbenchCurrency.DIVINE, omens, new Random(1));
    assertThat(r.applied()).isFalse();
    assertThat(r.state()).isEqualTo(before);
    assertThat(r.events()).isEmpty();
    assertThat(r.consumedOmens()).isEmpty();
    assertThat(r.remainingOmens()).containsExactlyElementsOf(omens);
    assertThat(QualityLimitRules.describe(before, catalog).maximumQuality()).isEqualTo(20);
    assertThat(simulator.actions(before, Set.of()))
        .anyMatch(a -> a.action() == WorkbenchCurrency.DIVINE);
    var rolled = simulator.apply(before, WorkbenchCurrency.DIVINE, Set.of(), new Random(17));
    assertThat(rolled.applied()).isTrue();
    assertThat(rolled.state().implicits()).isEqualTo(before.implicits());
    assertThat(rolled.state().explicits().stream().map(ModifierInstance::modifierId))
        .containsExactlyElementsOf(
            before.explicits().stream().map(ModifierInstance::modifierId).toList());
  }

  @Test
  void fixedImplicitCannotBeForgedAndDoesNotBlockExplicitPhysicalFamily() {
    var before = state(82, ItemState.Rarity.NORMAL);
    var bad =
        new ItemState(
            before.snapshotId(),
            before.baseItemId(),
            82,
            before.rarity(),
            List.of(
                new ModifierInstance(
                    RingEssenceTargets.IMPLICIT_ID,
                    Map.of(
                        "attack_minimum_added_physical_damage",
                        2L,
                        "attack_maximum_added_physical_damage",
                        4L))),
            List.of(),
            Set.of());
    assertThat(new ItemStateValidator(catalog).validate(bad))
        .anyMatch(v -> v.code() == ItemStateValidator.Code.VALUE_OUT_OF_RANGE);
    var missing =
        new ItemState(
            before.snapshotId(),
            before.baseItemId(),
            82,
            before.rarity(),
            List.of(),
            List.of(),
            Set.of());
    assertThat(new ItemStateValidator(catalog).validate(missing))
        .anyMatch(v -> v.code() == ItemStateValidator.Code.INVALID_IMPLICIT);
    var physical =
        catalog.modifiers().values().stream()
            .filter(
                d ->
                    d.layer() == ModifierDefinition.Layer.EXPLICIT
                        && d.weight() > 0
                        && d.familyIds().contains("PhysicalDamage"))
            .findFirst()
            .orElseThrow();
    assertThat(
            new ItemStateValidator(catalog)
                .validate(state(82, ItemState.Rarity.RARE, physical.id())))
        .isEmpty();
    var transitions =
        new CraftingEngine(catalog)
            .transition(StateBucket.from(before), CraftingAction.TRANSMUTATION);
    assertThat(transitions.outcomes())
        .anyMatch(o -> o.state().modifierIds().contains(physical.id()));
    assertThat(transitions.outcomes())
        .allSatisfy(o -> assertThat(o.state().implicits()).isEqualTo(before.implicits()));
  }
}
