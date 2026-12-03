package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.EquipmentCurrencyCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Helmets·작업대·검증의 출처 검토된 베이스 목록과 지원 여부를 제공한다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code completePoolsSharedEvasionCraftingAndClassSpecificEssences(key)}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 입력: {@code key}(키).
 * </ul>
 */
class ReviewedHelmetsWorkbenchTest {
  @ParameterizedTest
  @ValueSource(strings = {"freebooter", "gladiatorial", "grinning"})
  void completePoolsSharedEvasionCraftingAndClassSpecificEssences(String key) {
    var source = ItemCatalogLoader.loadTopBase(key);
    var solar = ItemCatalogLoader.loadDefault();
    var service =
        new CatalogConfiguration()
            .workbenchService(solar, new WorkbenchSimulator(solar, new CraftingEngine(solar)));
    int ordinary =
        switch (key) {
          case "freebooter" -> 137;
          case "gladiatorial" -> 147;
          default -> 135;
        };
    assertThat(source.modifiers()).hasSize(ordinary + 1);
    assertThat(source.modifiers().values().stream().filter(d -> d.weight() > 0)).hasSize(ordinary);
    assertThat(
            source.modifiers().values().stream()
                .filter(d -> d.weight() > 0)
                .map(d -> d.weight())
                .distinct()
                .count())
        .isGreaterThan(1);
    assertThat(source.modifiers().values())
        .anySatisfy(
            d -> {
              assertThat(d.id()).startsWith("polished-bracers:suffix:");
              assertThat(d.familyIds()).contains("EvasionAppliesToDeflection");
            });
    var initial = service.initial(key, 82);
    var c = EquipmentCurrencyCatalog.enrich(source);
    assertThat(initial.state().implicits()).isEmpty();
    assertThat(initial.augmentSockets()).isZero();
    assertThat(initial.qualityLimit().maximumQuality()).isEqualTo(20);
    var state =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            82,
            ItemState.Rarity.NORMAL,
            List.of(),
            List.of(),
            Set.of());
    var normal = state;
    for (var action :
        List.of(
            WorkbenchCurrency.TRANSMUTATION,
            WorkbenchCurrency.AUGMENTATION,
            WorkbenchCurrency.REGAL,
            WorkbenchCurrency.EXALTED,
            WorkbenchCurrency.ANNULMENT,
            WorkbenchCurrency.CHAOS)) {
      var result = service.apply(state, action, Set.of(), new Random(77));
      assertThat(result.applied()).as(action.name()).isTrue();
      assertThat(new ItemStateValidator(c).validate(result.state())).isEmpty();
      for (var event : result.events())
        if (event.kind().equals("ADD")) {
          var assumption =
              result.assumptions().stream()
                  .filter(
                      a ->
                          a.id()
                                  .equals(
                                      c.metadata()
                                              .weightPolicy()
                                              .equals("POE2DB_WITH_MODELED_PLACEHOLDERS")
                                          ? "ordinary-weight-fallback-v1"
                                          : "poe2db-published-candidates-v1")
                              && a.candidates().contains(event.modifierId()))
                  .findFirst()
                  .orElseThrow();
          assertThat(event.selectionProbability())
              .isCloseTo(
                  (double) c.find(event.modifierId()).orElseThrow().weight()
                      / assumption.candidates().stream()
                          .mapToLong(id -> c.find(id).orElseThrow().weight())
                          .sum(),
                  within(1e-12));
        }
      state = result.state();
    }
    assertThat(service.apply(normal, WorkbenchCurrency.ALCHEMY, Set.of(), new Random(77)).applied())
        .isTrue();
    var companion =
        c.modifiers().values().stream()
            .filter(
                d ->
                    d.weight() > 0
                        && d.requiredItemLevel() == 1
                        && d.familyIds().contains("IncreasedLife"))
            .findFirst()
            .orElseThrow();
    var values = new HashMap<String, Long>();
    companion.stats().forEach(s -> values.put(s.id(), s.min()));
    var rare =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            82,
            ItemState.Rarity.RARE,
            List.of(),
            List.of(new ModifierInstance(companion.id(), values)),
            Set.of());
    var ice =
        service.apply(
            rare,
            WorkbenchCurrency.PERFECT_ESSENCE_THAWING,
            Set.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()),
            new Random(77));
    assertThat(ice.applied()).isTrue();
    assertThat(ice.events().getLast().modifierId())
        .isEqualTo("rusted-greathelm:suffix:essence-cold-damage-recouped-as-life");
    assertThat(ice.consumedOmens()).containsExactly(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id());
    var conflict =
        service.apply(
            rare,
            WorkbenchCurrency.PERFECT_ESSENCE_THAWING,
            Set.of(
                WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id(),
                WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id()),
            new Random(77));
    assertThat(conflict.applied()).isFalse();
    assertThat(conflict.state()).isEqualTo(rare);
    for (var action :
        List.of(
            WorkbenchCurrency.PERFECT_ESSENCE_GROUNDING,
            WorkbenchCurrency.PERFECT_ESSENCE_OPULENCE,
            WorkbenchCurrency.PERFECT_ESSENCE_BODY,
            WorkbenchCurrency.ESSENCE_HORROR,
            WorkbenchCurrency.ARTIFICER,
            WorkbenchCurrency.RUNIC_ALLOY,
            WorkbenchCurrency.CATALYST_FLESH)) {
      var refused = service.apply(rare, action, Set.of(), new Random(77));
      assertThat(refused.applied()).as(action.name()).isFalse();
      assertThat(refused.state()).isEqualTo(rare);
      assertThat(refused.events()).isEmpty();
    }
    var old = ItemCatalogLoader.loadHelmet();
    assertThat(
            new ItemStateValidator(c)
                .validate(
                    new ItemState(
                        old.metadata().snapshotId(),
                        old.base().id(),
                        82,
                        ItemState.Rarity.NORMAL,
                        List.of(),
                        List.of(),
                        Set.of())))
        .isNotEmpty();
    assertThat(service.initial("imperial", 82).state().baseItemId())
        .isEqualTo("Metadata/Items/Armours/Helmets/FourHelmetStr7Endgame");
  }
}
