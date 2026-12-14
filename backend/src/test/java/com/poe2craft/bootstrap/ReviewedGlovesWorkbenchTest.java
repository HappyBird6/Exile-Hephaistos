package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.application.CatalogCraftingService;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.EquipmentCurrencyCatalog;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 장갑·작업대·검증의 출처 검토된 베이스 목록과 지원 여부를 제공한다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code service()}: 서비스 값을 조회·구성한다. 반환: {@code CatalogCraftingService}.
 *   <li>{@code normal(c, level)}: 일반 처리에서 {@code c.metadata}, {@code c.base}을(를) 사용한다. 입력: {@code
 *       c}(c), {@code level}(레벨). 반환: {@code ItemState}.
 *   <li>{@code instance(d)}: instance 처리에서 {@code d.stats}, {@code values.put}을(를) 사용한다. 입력: {@code
 *       d}(d). 반환: {@code ModifierInstance}.
 *   <li>{@code fullPoolPublishedWeightCraftingAndLegacyIsolation(key)}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 입력: {@code key}(키). 사용하는 예외: {@code IllegalArgumentException}.
 *   <li>{@code sourceEssencesClassRefusalFracturesAndLowLevel(key)}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 입력: {@code key}(키).
 * </ul>
 */
class ReviewedGlovesWorkbenchTest {
  private static final CatalogCraftingService WORKBENCH = service();

  private static CatalogCraftingService service() {
    var solar = ItemCatalogLoader.loadDefault();
    return new CatalogConfiguration()
        .workbenchService(solar, new WorkbenchSimulator(solar, new CraftingEngine(solar)));
  }

  private ItemState normal(ItemCatalog c, int level) {
    return new ItemState(
        c.metadata().snapshotId(),
        c.base().id(),
        level,
        ItemState.Rarity.NORMAL,
        List.of(),
        List.of(),
        Set.of());
  }

  private ModifierInstance instance(ModifierDefinition d) {
    var values = new HashMap<String, Long>();
    d.stats().forEach(s -> values.put(s.id(), s.min()));
    return new ModifierInstance(d.id(), values);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"massive", "sirenscale", "adherent", "polished", "blacksteel-gloves", "war-wraps"})
  void fullPoolPublishedWeightCraftingAndLegacyIsolation(String key) {
    var source = ItemCatalogLoader.loadTopBase(key);
    var service = WORKBENCH;
    var initial = service.initial(key, 82);
    int ordinary =
        switch (key) {
          case "massive" -> 182;
          case "sirenscale" -> 178;
          case "adherent" -> 188;
          case "polished" -> 174;
          case "blacksteel-gloves" -> 184;
          case "war-wraps" -> 180;
          default -> throw new IllegalArgumentException(key);
        };
    assertThat(
            source.modifiers().values().stream()
                .filter(d -> d.weight() == 0)
                .filter(d -> !d.tags().contains("retired_1_0")))
        .extracting(d -> d.id())
        .containsExactlyInAnyOrder(
            "stocky-mitts:prefix:essence-abyssal-mark",
            "stocky-mitts:suffix:essence-abyssal-mark",
            "stocky-mitts:suffix:essence-lightning-recoup",
            "stocky-mitts:suffix:essence-gold-quantity",
            "stocky-mitts:suffix:of-fury");
    assertThat(source.modifiers().values().stream().filter(d -> d.weight() > 0)).hasSize(ordinary);
    assertThat(
            source.modifiers().values().stream()
                .filter(d -> d.weight() > 0)
                .map(d -> d.weight())
                .distinct()
                .count())
        .isGreaterThan(1);
    assertThat(initial.qualityLimit().maximumQuality()).isEqualTo(20);
    assertThat(initial.state().implicits()).isEmpty();
    assertThat(initial.augmentSockets()).isZero();
    assertThat(source.compatibleSnapshotIds()).isEmpty();
    var c = EquipmentCurrencyCatalog.enrich(source);
    var state = normal(c, 82);
    var first = service.apply(state, WorkbenchCurrency.TRANSMUTATION, Set.of(), new Random(77));
    long totalEligibleWeight =
        c.modifiers().values().stream()
            .filter(d -> d.weight() > 0 && d.requiredItemLevel() <= 82)
            .mapToLong(d -> d.weight())
            .sum();
    assertThat(first.applied()).isTrue();
    assertThat(first.assumptions())
        .anySatisfy(a -> assertThat(a.id()).isEqualTo("verified-1.0-ordinary-weights"));
    assertThat(first.events().getFirst().selectionProbability())
        .isCloseTo(
            (double) c.find(first.events().getFirst().modifierId()).orElseThrow().weight()
                / totalEligibleWeight,
            within(1e-12));
    state = first.state();
    for (var action :
        List.of(
            WorkbenchCurrency.AUGMENTATION,
            WorkbenchCurrency.REGAL,
            WorkbenchCurrency.EXALTED,
            WorkbenchCurrency.ANNULMENT,
            WorkbenchCurrency.CHAOS)) {
      var result = service.apply(state, action, Set.of(), new Random(77));
      assertThat(result.applied()).as(action.name()).isTrue();
      assertThat(new ItemStateValidator(c).validate(result.state())).isEmpty();
      state = result.state();
    }
    assertThat(service.qualityDisplay(state).qualityLimit().maximumQuality()).isEqualTo(20);
    assertThat(service.initial("stocky", 82).state().baseItemId())
        .isEqualTo(CatalogCraftingService.STOCKY_BASE_ID);
    var old = service.initial("stocky", 82).state();
    var oldState =
        new ItemState(
            old.snapshotId(),
            old.baseItemId(),
            82,
            ItemState.Rarity.NORMAL,
            old.implicits(),
            List.of(),
            old.conditions());
    assertThat(new ItemStateValidator(c).validate(oldState)).isNotEmpty();
    var low =
        service.apply(normal(c, 1), WorkbenchCurrency.TRANSMUTATION, Set.of(), new Random(77));
    assertThat(low.applied()).isTrue();
    assertThat(low.state().explicits())
        .allSatisfy(
            m -> assertThat(c.find(m.modifierId()).orElseThrow().requiredItemLevel()).isEqualTo(1));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"massive", "sirenscale", "adherent", "polished", "blacksteel-gloves", "war-wraps"})
  void sourceEssencesClassRefusalFracturesAndLowLevel(String key) {
    var service = WORKBENCH;
    var c = EquipmentCurrencyCatalog.enrich(ItemCatalogLoader.loadTopBase(key));
    var suffix =
        c.modifiers().values().stream()
            .filter(
                d ->
                    d.familyIds().contains("FireResistance")
                        && d.weight() > 0
                        && d.requiredItemLevel() == 1)
            .findFirst()
            .orElseThrow();
    var magic =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            82,
            ItemState.Rarity.MAGIC,
            List.of(),
            List.of(instance(suffix)),
            Set.of());
    for (var action :
        List.of(
            WorkbenchCurrency.LESSER_ESSENCE_BODY,
            WorkbenchCurrency.ESSENCE_BODY,
            WorkbenchCurrency.GREATER_ESSENCE_BODY,
            WorkbenchCurrency.LESSER_ESSENCE_ENHANCEMENT,
            WorkbenchCurrency.ESSENCE_ENHANCEMENT,
            WorkbenchCurrency.GREATER_ESSENCE_ENHANCEMENT,
            WorkbenchCurrency.LESSER_ESSENCE_INFINITE)) {
      var result = service.apply(magic, action, Set.of(), new Random(77));
      assertThat(result.applied()).as(action.name()).isTrue();
      assertThat(result.state().rarity()).isEqualTo(ItemState.Rarity.RARE);
      assertThat(new ItemStateValidator(c).validate(result.state())).isEmpty();
      if (action == WorkbenchCurrency.LESSER_ESSENCE_ENHANCEMENT) {
        var target = c.find(result.events().getLast().modifierId()).orElseThrow();
        assertThat(target.familyIds()).contains("DefencesPercent");
        assertThat(target.text())
            .contains(
                switch (key) {
                  case "massive", "blacksteel-gloves" -> "Armour";
                  case "polished" -> "Evasion";
                  default -> "Energy Shield";
                });
      }
    }
    var lowMagic =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            15,
            ItemState.Rarity.MAGIC,
            List.of(),
            List.of(instance(suffix)),
            Set.of());
    var low =
        service.apply(
            lowMagic, WorkbenchCurrency.LESSER_ESSENCE_ENHANCEMENT, Set.of(), new Random(77));
    assertThat(low.applied()).isFalse();
    assertThat(low.state()).isEqualTo(lowMagic);
    var life =
        c.modifiers().values().stream()
            .filter(
                d ->
                    d.familyIds().contains("IncreasedLife")
                        && d.weight() > 0
                        && d.requiredItemLevel() == 1)
            .findFirst()
            .orElseThrow();
    var rare =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            82,
            ItemState.Rarity.RARE,
            List.of(),
            List.of(instance(life), instance(suffix)),
            Set.of());
    for (var action :
        List.of(
            WorkbenchCurrency.PERFECT_ESSENCE_GROUNDING,
            WorkbenchCurrency.PERFECT_ESSENCE_OPULENCE,
            WorkbenchCurrency.ESSENCE_ABYSS)) {
      var result =
          service.apply(
              rare, action, Set.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()), new Random(77));
      assertThat(result.applied()).as(action.name()).isTrue();
      assertThat(result.consumedOmens())
          .containsExactly(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id());
      var targets =
          action == WorkbenchCurrency.ESSENCE_ABYSS
              ? List.of(
                  "stocky-mitts:prefix:essence-abyssal-mark",
                  "stocky-mitts:suffix:essence-abyssal-mark")
              : action.replacementModifiers();
      assertThat(result.events().getLast().modifierId()).isIn(targets);
      assertThat(result.events().getLast().selectionProbability()).isEqualTo(1.0 / targets.size());
      var refused =
          service.apply(
              rare,
              action,
              Set.of(
                  WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id(),
                  WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id()),
              new Random(77));
      assertThat(refused.applied()).isFalse();
      assertThat(refused.state()).isEqualTo(rare);
    }
    var horror = service.apply(rare, WorkbenchCurrency.ESSENCE_HORROR, Set.of(), new Random(77));
    assertThat(horror.applied()).isTrue();
    assertThat(horror.events().getLast().modifierId())
        .isEqualTo("stocky-mitts:suffix:essence-socketed-augment-effect");
    assertThat(new ItemStateValidator(c).validate(horror.state())).isEmpty();
    for (var action :
        List.of(
            WorkbenchCurrency.PERFECT_ESSENCE_ICE,
            WorkbenchCurrency.PERFECT_ESSENCE_BODY,
            WorkbenchCurrency.ARTIFICER,
            WorkbenchCurrency.RUNIC_ALLOY,
            WorkbenchCurrency.CATALYST_FLESH)) {
      var refused = service.apply(rare, action, Set.of(), new Random(77));
      assertThat(refused.applied()).as(action.name()).isFalse();
      assertThat(refused.state()).isEqualTo(rare);
      assertThat(refused.events()).isEmpty();
      assertThat(refused.consumedOmens()).isEmpty();
    }
    var alchemy = service.apply(normal(c, 82), WorkbenchCurrency.ALCHEMY, Set.of(), new Random(77));
    var fractured =
        service.apply(alchemy.state(), WorkbenchCurrency.FRACTURING, Set.of(), new Random(77));
    assertThat(fractured.applied()).isTrue();
    var locked =
        fractured.state().explicits().stream()
            .filter(ModifierInstance::fractured)
            .findFirst()
            .orElseThrow();
    var chaos = service.apply(fractured.state(), WorkbenchCurrency.CHAOS, Set.of(), new Random(77));
    assertThat(chaos.applied()).isTrue();
    assertThat(chaos.state().explicits()).contains(locked);
  }
}
