package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.QualityLimitRules;
import com.poe2craft.shared.crafting.domain.StateBucket;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 현재 기폭제 품질 값을 표현한다. 화폐 사용이나 원래 옵션 수치와는 구분한다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code catalog}: 이 인스턴스가 사용하는 검증된 카탈로그 ({@code ItemCatalog}).
 *   <li>{@code root}: 시작점 ({@code ItemState}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code state(type, amount, modifiers)}: 현재 상태 표현을 조회한다. 입력: {@code type}(타입), {@code
 *       amount}(양), {@code modifiers}(옵션목록). 반환: {@code ItemState}.
 *   <li>{@code originalRollsStayInSourceBoundsWhileDerivedIntegerDisplayRoundsProvisionally()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code singleActiveTypeTagsUseAnyMatchOnceAndNeverInventMissingTags()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code breachCapIsUnscalableAndPreservesReachableInheritedQuality()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code catalystSetsMaximumReplacesTypeAndPreservesOriginalsAndOmensWithoutDrawing()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code AssertionError}.
 *   <li>{@code qualityTruncatesSignedRatios()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code maximumCapRemovalClampsUnderDeclaredSimulatorPolicy()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 *   <li>{@code ringIntegerImplicitCanBeDisplayedWhileBeltCapStaysUnknown()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code necroticQualityScalesFixedMinionLevelsWithoutChangingStoredRolls()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class CatalystQualityTest {
  final ItemCatalog catalog = ItemCatalogLoader.loadDefault();
  final ItemState root = SolarAmulet.initial(catalog);

  ItemState state(CatalystQuality.Type type, int amount, List<ModifierInstance> modifiers) {
    return new ItemState(
        root.snapshotId(),
        root.baseItemId(),
        82,
        ItemState.Rarity.RARE,
        root.implicits(),
        modifiers,
        Set.of(),
        null,
        new CatalystQuality(type, amount));
  }

  @Test
  void originalRollsStayInSourceBoundsWhileDerivedIntegerDisplayRoundsProvisionally() {
    var item =
        state(
            CatalystQuality.Type.FLESH,
            20,
            List.of(
                new ModifierInstance("amulet:prefix:healthy", Map.of("base_maximum_life", 29L))));
    var copy = item.explicits();
    var result =
        CatalystQualityDisplay.describe(item, catalog).stream()
            .filter(m -> m.modifierId().equals("amulet:prefix:healthy"))
            .findFirst()
            .orElseThrow();
    assertThat(result.originalValues()).containsEntry("base_maximum_life", 29L);
    assertThat(result.displayedValues()).containsEntry("base_maximum_life", 34L);
    assertThat(result.status()).isEqualTo("SCALED_INTEGER");
    assertThat(item.explicits()).isEqualTo(copy);
    assertThat(new ItemStateValidator(catalog).validate(item)).isEmpty();
    var different = state(CatalystQuality.Type.NEURAL, 20, copy);
    assertThat(
            CatalystQualityDisplay.describe(different, catalog).stream()
                .filter(m -> m.modifierId().equals("amulet:prefix:healthy"))
                .findFirst()
                .orElseThrow()
                .status())
        .isEqualTo("NO_MATCH");
  }

  @Test
  void singleActiveTypeTagsUseAnyMatchOnceAndNeverInventMissingTags() {
    assertThat(CatalystQuality.Type.values()).hasSize(13);
    assertThat(CatalystQuality.Type.CARAPACE.matches(Set.of("defences", "armour", "energyshield")))
        .isTrue();
    for (var type : CatalystQuality.Type.values()) assertThat(type.matches(Set.of())).isFalse();
    assertThatThrownBy(() -> new CatalystQuality(null, 20))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new CatalystQuality(CatalystQuality.Type.FLESH, -1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void breachCapIsUnscalableAndPreservesReachableInheritedQuality() {
    var breach =
        new ModifierInstance(
            "amulet:prefix:essence-maximum-quality", Map.of("local_maximum_quality_+", 20L));
    var item = state(CatalystQuality.Type.FLESH, 40, List.of(breach));
    assertThat(new ItemStateValidator(catalog).validate(item)).isEmpty();
    assertThat(QualityLimitRules.describe(item, catalog).maximumQuality()).isEqualTo(40);
    assertThat(
            CatalystQualityDisplay.describe(item, catalog).stream()
                .filter(m -> m.modifierId().equals(breach.modifierId()))
                .findFirst()
                .orElseThrow()
                .status())
        .isEqualTo("UNSCALABLE");
    // Existing quality survives removal of its cap. New uses still respect the current limit.
    assertThat(QualityLimitRules.HARD_CAP).isEqualTo(50);
    for (int amount : List.of(41, 50)) {
      var inherited = state(CatalystQuality.Type.FLESH, amount, List.of());
      assertThat(new ItemStateValidator(catalog).validate(inherited)).isEmpty();
      assertThat(QualityLimitRules.describe(inherited, catalog).maximumQuality()).isEqualTo(20);
    }
  }

  @Test
  void catalystSetsMaximumReplacesTypeAndPreservesOriginalsAndOmensWithoutDrawing() {
    var item =
        state(
            CatalystQuality.Type.FLESH,
            7,
            List.of(
                new ModifierInstance("amulet:prefix:healthy", Map.of("base_maximum_life", 29L))));
    var sim = new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
    var random =
        new Random() {
          @Override
          public long nextLong(long bound) {
            throw new AssertionError("Must not roll");
          }

          @Override
          public int nextInt(int bound) {
            throw new AssertionError("Must not roll");
          }
        };
    for (var type : CatalystQuality.Type.values()) {
      var result =
          sim.apply(
              item,
              WorkbenchCurrency.valueOf("CATALYST_" + type),
              Set.of("Omen_of_Sinistral_Exaltation"),
              random);
      assertThat(result.applied()).isTrue();
      assertThat(result.state().catalystQuality()).isEqualTo(new CatalystQuality(type, 20));
      assertThat(result.state().explicits()).isEqualTo(item.explicits());
      assertThat(result.events()).isEmpty();
      assertThat(result.consumedOmens()).isEmpty();
      assertThat(result.remainingOmens()).containsExactly("Omen_of_Sinistral_Exaltation");
      var repeated =
          sim.apply(
              result.state(), WorkbenchCurrency.valueOf("CATALYST_" + type), Set.of(), random);
      assertThat(repeated.state()).isEqualTo(result.state());
      assertThat(
              sim.apply(
                      item, WorkbenchCurrency.valueOf("REFINED_CATALYST_" + type), Set.of(), random)
                  .applied())
          .isFalse();
    }
    assertThatThrownBy(() -> StateBucket.from(item)).isInstanceOf(IllegalArgumentException.class);
    var added = sim.apply(item, WorkbenchCurrency.EXALTED, Set.of(), new Random(1));
    assertThat(added.applied()).isTrue();
    assertThat(added.state().catalystQuality()).isEqualTo(item.catalystQuality());
    assertThat(added.state().explicits()).containsAll(item.explicits());
  }

  @Test
  void qualityTruncatesSignedRatios() {
    var denominator = java.math.BigInteger.valueOf(100);
    assertThat(QualityRoundingPolicy.roundRatio(java.math.BigInteger.valueOf(3480), denominator))
        .isEqualTo(34);
    assertThat(QualityRoundingPolicy.roundRatio(java.math.BigInteger.valueOf(150), denominator))
        .isEqualTo(1);
    assertThat(QualityRoundingPolicy.roundRatio(java.math.BigInteger.valueOf(-150), denominator))
        .isEqualTo(-1);
    assertThat(QualityRoundingPolicy.roundRatio(java.math.BigInteger.valueOf(4060), denominator))
        .isEqualTo(40);
  }

  @Test
  void maximumCapRemovalClampsUnderDeclaredSimulatorPolicy() {
    var breach =
        new ModifierInstance(QualityLimitRules.BREACH_ID, Map.of(QualityLimitRules.STAT_ID, 20L));
    var item = state(CatalystQuality.Type.FLESH, 20, List.of(breach));
    var sim = new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
    var result = sim.apply(item, WorkbenchCurrency.CATALYST_NEURAL, Set.of(), new Random(1));
    assertThat(result.state().catalystQuality().amount()).isEqualTo(40);
    assertThat(result.state().explicits()).containsExactly(breach);
    assertThat(
            sim.apply(result.state(), WorkbenchCurrency.ANNULMENT, Set.of(), new Random(1))
                .applied())
        .isTrue();
    assertThat(sim.apply(item, WorkbenchCurrency.ANNULMENT, Set.of(), new Random(1)).applied())
        .isTrue();
  }

  @Test
  void ringIntegerImplicitCanBeDisplayedWhileBeltCapStaysUnknown() {
    var ring = ItemCatalogLoader.loadRing();
    var item =
        new ItemState(
            ring.metadata().snapshotId(),
            ring.base().id(),
            82,
            ItemState.Rarity.NORMAL,
            List.of(
                new ModifierInstance(
                    "iron-ring:implicit:added-physical-damage-to-attacks",
                    Map.of(
                        "attack_minimum_added_physical_damage",
                        1L,
                        "attack_maximum_added_physical_damage",
                        4L))),
            List.of(),
            Set.of(),
            null,
            new CatalystQuality(CatalystQuality.Type.REAVER, 20));
    assertThat(QualityLimitRules.describe(item, ring).maximumQuality()).isEqualTo(20);
    assertThat(CatalystQualityDisplay.describe(item, ring).getFirst().status())
        .isEqualTo("SCALED_INTEGER");
    var belt = ItemCatalogLoader.loadBelt();
    var implicit = belt.find(belt.base().implicitModifierId()).orElseThrow();
    var rolls = new HashMap<String, Long>();
    implicit.stats().forEach(stat -> rolls.put(stat.id(), stat.min()));
    var plain =
        new ItemState(
            belt.metadata().snapshotId(),
            belt.base().id(),
            82,
            ItemState.Rarity.NORMAL,
            List.of(new ModifierInstance(implicit.id(), rolls)),
            List.of(),
            Set.of());
    assertThat(QualityLimitRules.describe(plain, belt)).isNull();
    var withQuality =
        new ItemState(
            plain.snapshotId(),
            plain.baseItemId(),
            82,
            plain.rarity(),
            plain.implicits(),
            plain.explicits(),
            Set.of(),
            null,
            item.catalystQuality());
    assertThat(new ItemStateValidator(belt).validate(withQuality)).isNotEmpty();
  }

  @Test
  void necroticQualityScalesFixedMinionLevelsWithoutChangingStoredRolls() {
    var modifier =
        new ModifierInstance(
            "amulet:suffix:of-the-overseer", Map.of("minion_skill_gem_level_+", 3L));
    var item = state(CatalystQuality.Type.NECROTIC, 40, List.of(modifier));
    var projection =
        CatalystQualityDisplay.describe(item, catalog).stream()
            .filter(p -> p.modifierId().equals(modifier.modifierId()))
            .findFirst()
            .orElseThrow();
    assertThat(projection.displayedValues()).containsEntry("minion_skill_gem_level_+", 4L);
    assertThat(projection.originalValues()).containsEntry("minion_skill_gem_level_+", 3L);
  }

  @Test
  void sibilantQualityProjectsAbsentAmuletSpellLevelsWithoutChangingTheRawRoll() {
    var absent = ItemCatalogLoader.loadTopBase("absent-amulet");
    var mod =
        new ModifierInstance(
            "amulet:suffix:of-the-sorcerer", Map.of("spell_skill_gem_level_+", 3L));
    var implicit =
        new ModifierInstance(
            absent.base().implicitModifierId(),
            Map.of(
                "local_maximum_prefixes_allowed_+", -1L, "local_maximum_suffixes_allowed_+", -1L));
    for (int quality : List.of(33, 34, 40)) {
      var item =
          new ItemState(
              absent.metadata().snapshotId(),
              absent.base().id(),
              82,
              ItemState.Rarity.RARE,
              List.of(implicit),
              List.of(mod),
              Set.of(),
              null,
              new CatalystQuality(CatalystQuality.Type.SIBILANT, quality));
      var row = CatalystQualityDisplay.describe(item, absent).getLast();
      assertThat(row.status()).isEqualTo("SCALED_INTEGER");
      assertThat(row.originalValues()).containsEntry("spell_skill_gem_level_+", 3L);
      assertThat(row.displayedValues())
          .containsEntry("spell_skill_gem_level_+", quality == 33 ? 3L : 4L);
    }
  }
}
