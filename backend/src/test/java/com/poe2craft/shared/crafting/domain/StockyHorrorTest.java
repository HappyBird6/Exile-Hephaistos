package com.poe2craft.shared.crafting.domain;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * StockyMitts·Horror 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code f}: f ({@code StockyCraftingFixture}).
 *   <li>{@code target}: 대상; 초기값 {@code "stocky-mitts:suffix:essence-socketed-augment-effect"}
 *       ({@code String}).
 *   <li>{@code action}: 실행할 화폐·제작 행동 ({@code WorkbenchCurrency}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code fixedPercentLocalUnscalableSourceRemainsSeparateFromEveryOrdinaryWeight()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code everyUnlockedRemovalRemainsReachableAtLevelOneWithoutNumericOrChoiceAssumption()}:
 *       이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code crystallisationRestrictsRemovalAndPreservesOtherOmensAndFractures()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code fullSuffixRestrictsRemovalAndExistingCraftedTargetsRemainProtected()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code fracturedHorrorCannotBeRemovedAndDivineKeepsSixtyWithoutRollingIt()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code
 *       additiveCatalogRetainsEveryOldDefinitionAndBothPriorIdentitiesAndRejectsTamperedProof()}:
 *       이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code solarDoesNotBorrowGloveTarget()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class StockyHorrorTest {
  final StockyCraftingFixture f = new StockyCraftingFixture();
  final String target = "stocky-mitts:suffix:essence-socketed-augment-effect";
  final WorkbenchCurrency action = WorkbenchCurrency.ESSENCE_HORROR;

  @Test
  void fixedPercentLocalUnscalableSourceRemainsSeparateFromEveryOrdinaryWeight() throws Exception {
    var d = f.catalog.find(target).orElseThrow();
    assertThat(d.text()).isEqualTo("60% increased effect of Socketed Augment Items");
    assertThat(d.familyIds()).containsExactly("SoulCore");
    assertThat(d.affixType()).isEqualTo(ModifierDefinition.AffixType.SUFFIX);
    assertThat(d.requiredItemLevel()).isEqualTo(1);
    assertThat(d.weight()).isZero();
    assertThat(d.stats())
        .containsExactly(
            new ModifierDefinition.StatRange("local_socketed_items_effect_+%", 60, 60));
    try (var raw =
        getClass().getResourceAsStream("/catalog/stocky-mitts/horror-essence.raw.json")) {
      var source = new com.fasterxml.jackson.databind.ObjectMapper().readTree(raw);
      assertThat(source.path("row").path("Code").asText())
          .isEqualTo("EssenceLocalRuneAndSoulCoreEffect1");
      assertThat(source.path("html").asText()).contains("Unscalable Value");
      assertThat(source.path("parsed").path("stats").get(0).path("locality").asText())
          .isEqualTo("Local");
    }
    assertThat(f.catalog.modifiers().values().stream().filter(m -> m.weight() > 0)).hasSize(182);
    assertThat(f.catalog.metadata().prefixWeight()).isEqualTo(63700);
    assertThat(f.catalog.metadata().suffixWeight()).isEqualTo(84500);
    assertThat(f.catalog.metadata().snapshotId())
        .startsWith("stocky-special-")
        .hasSizeLessThanOrEqualTo(120);
    assertThat(f.catalog.compatibleSnapshotIds()).hasSize(6);
  }

  @Test
  void everyUnlockedRemovalRemainsReachableAtLevelOneWithoutNumericOrChoiceAssumption() {
    var before = f.rare(1, "", "stocky-mitts:prefix:sanguine", "stocky-mitts:suffix:of-the-brute");
    var reached = new HashSet<String>();
    for (int i = 0; i < 80; i++) {
      var r =
          f.simulator.apply(
              before, action, Set.of(WorkbenchOmen.BLESSED.id()), new Random(i * 104729L));
      assertThat(r.applied()).isTrue();
      var removed = r.events().getFirst();
      var added = r.events().getLast();
      reached.add(removed.modifierId());
      assertThat(removed.selectionProbability()).isEqualTo(.5);
      assertThat(added.modifierId()).isEqualTo(target);
      assertThat(added.values()).containsExactly(entry("local_socketed_items_effect_+%", 60L));
      assertThat(added.selectionProbability()).isEqualTo(1);
      assertThat(r.assumptions())
          .extracting(WorkbenchSimulator.Assumption::id)
          .containsExactly("uniform-removal-v1");
      assertThat(r.consumedOmens()).isEmpty();
      assertThat(r.remainingOmens()).containsExactly(WorkbenchOmen.BLESSED.id());
      before.explicits().stream()
          .filter(m -> !m.modifierId().equals(removed.modifierId()))
          .forEach(m -> assertThat(r.state().explicits()).contains(m));
    }
    assertThat(reached)
        .containsExactlyInAnyOrder(
            "stocky-mitts:prefix:sanguine", "stocky-mitts:suffix:of-the-brute");
  }

  @Test
  void crystallisationRestrictsRemovalAndPreservesOtherOmensAndFractures() {
    var before =
        f.rare(
            82,
            "stocky-mitts:prefix:sanguine",
            "stocky-mitts:prefix:sanguine",
            "stocky-mitts:prefix:hunter-s",
            "stocky-mitts:suffix:of-the-brute");
    for (var omen :
        List.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION, WorkbenchOmen.DEXTRAL_CRYSTALLISATION)) {
      var r =
          f.simulator.apply(
              before, action, Set.of(omen.id(), WorkbenchOmen.BLESSED.id()), new Random(1));
      assertThat(r.applied()).isTrue();
      assertThat(f.catalog.find(r.events().getFirst().modifierId()).orElseThrow().affixType())
          .isEqualTo(omen.affix());
      assertThat(r.state().explicits())
          .contains(
              before.explicits().stream()
                  .filter(ModifierInstance::fractured)
                  .findFirst()
                  .orElseThrow());
      assertThat(r.consumedOmens()).containsExactly(omen.id());
      assertThat(r.remainingOmens()).containsExactly(WorkbenchOmen.BLESSED.id());
    }
    var r =
        f.simulator.apply(
            before,
            action,
            Set.of(
                WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id(),
                WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id()),
            new Random());
    assertThat(r.applied()).isFalse();
    assertThat(r.state()).isEqualTo(before);
    assertThat(r.consumedOmens()).isEmpty();
  }

  @Test
  void fullSuffixRestrictsRemovalAndExistingCraftedTargetsRemainProtected() {
    var full =
        f.rare(
            82,
            "",
            "stocky-mitts:prefix:sanguine",
            "stocky-mitts:suffix:of-the-brute",
            "stocky-mitts:suffix:of-the-penguin",
            "stocky-mitts:suffix:of-the-salamander");
    var applied = f.simulator.apply(full, action, Set.of(), new Random(77));
    assertThat(applied.applied()).isTrue();
    var removed = applied.events().getFirst();
    assertThat(f.catalog.find(removed.modifierId()).orElseThrow().affixType())
        .isEqualTo(ModifierDefinition.AffixType.SUFFIX);
    assertThat(removed.selectionProbability()).isEqualTo(1.0 / 3);
    assertThat(applied.events().getLast().modifierId()).isEqualTo(target);
    for (var before :
        List.of(
            f.rare(82, "", target, "stocky-mitts:prefix:sanguine"),
            f.rare(82, target, target),
            f.root)) {
      var r = f.simulator.apply(before, action, Set.of(), new Random());
      assertThat(r.applied()).isFalse();
      assertThat(r.state()).isEqualTo(before);
      assertThat(r.events()).isEmpty();
    }
    var r = f.simulator.apply(f.rare(1, "", target), action, Set.of(), new Random());
    assertThat(r.applied()).isFalse();
    assertThat(r.events()).isEmpty();
    assertThat(r.reason()).contains("Crafted modifier limit");
  }

  @Test
  void fracturedHorrorCannotBeRemovedAndDivineKeepsSixtyWithoutRollingIt() {
    var before =
        f.rare(
            82,
            "",
            target,
            "stocky-mitts:prefix:sanguine",
            "stocky-mitts:prefix:hunter-s",
            "stocky-mitts:suffix:of-the-brute");
    ItemState locked = null;
    for (int i = 0; i < 80; i++) {
      var candidate =
          f.simulator
              .apply(before, WorkbenchCurrency.FRACTURING, Set.of(), new Random(i * 104729L))
              .state();
      if (candidate.explicits().stream()
          .anyMatch(m -> m.modifierId().equals(target) && m.fractured())) {
        locked = candidate;
        break;
      }
    }
    assertThat(locked).isNotNull();
    var fixed =
        locked.explicits().stream().filter(ModifierInstance::fractured).findFirst().orElseThrow();
    for (var currency :
        List.of(WorkbenchCurrency.DIVINE, WorkbenchCurrency.CHAOS, WorkbenchCurrency.ANNULMENT)) {
      var r = f.simulator.apply(locked, currency, Set.of(), new Random(3));
      assertThat(r.state().explicits()).contains(fixed);
      assertThat(r.events().stream().filter(e -> e.kind().equals("REMOVE")))
          .noneMatch(e -> e.modifierId().equals(target));
    }
  }

  @Test
  void additiveCatalogRetainsEveryOldDefinitionAndBothPriorIdentitiesAndRejectsTamperedProof()
      throws Exception {
    try (var data = getClass().getResourceAsStream("/catalog/stocky-mitts/catalog.json");
        var raw = getClass().getResourceAsStream("/catalog/stocky-mitts/base.raw.json");
        var details = getClass().getResourceAsStream("/catalog/stocky-mitts/details.raw.json");
        var abyss =
            getClass().getResourceAsStream("/catalog/stocky-mitts/abyss-essence.catalog.json");
        var abyssRaw =
            getClass().getResourceAsStream("/catalog/stocky-mitts/abyss-essence.raw.json")) {
      var ordinary = ItemCatalogLoader.load(data, raw, details);
      var prior = ItemCatalogLoader.addSpecial(ordinary, abyss, abyssRaw);
      prior
          .modifiers()
          .forEach((id, definition) -> assertThat(f.catalog.find(id)).contains(definition));
      assertThat(f.catalog.base()).isEqualTo(prior.base());
      assertThat(f.catalog.compatibleSnapshotIds())
          .contains(ordinary.metadata().snapshotId(), prior.metadata().snapshotId());
      try (var horror =
          getClass().getResourceAsStream("/catalog/stocky-mitts/horror-essence.catalog.json")) {
        assertThatThrownBy(
                () ->
                    ItemCatalogLoader.addSpecial(
                        prior, horror, new java.io.ByteArrayInputStream(new byte[0])))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("checksum");
      }
    }
  }

  @Test
  void solarDoesNotBorrowGloveTarget() {
    var solar = ItemCatalogLoader.loadDefault();
    var simulator = new WorkbenchSimulator(solar, new CraftingEngine(solar));
    var preset = com.poe2craft.shared.item.SolarAmulet.initial(solar);
    var root =
        new ItemState(
            preset.snapshotId(),
            preset.baseItemId(),
            82,
            ItemState.Rarity.NORMAL,
            preset.implicits(),
            List.of(),
            Set.of());
    assertThat(simulator.apply(root, action, Set.of(), new Random()).applied()).isFalse();
    assertThat(simulator.actions(root, Set.of())).noneMatch(a -> a.action() == action);
  }
}
