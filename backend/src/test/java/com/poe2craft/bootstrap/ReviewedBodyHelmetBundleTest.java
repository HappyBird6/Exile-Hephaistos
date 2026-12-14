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
import com.poe2craft.shared.item.ReviewedBodies;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 본문·투구·Bundle·검증의 출처 검토된 베이스 목록과 지원 여부를 제공한다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code completeSourcePoolsCraftingClassGatesAndLowItemLevel(key)}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 입력: {@code key}(키). 사용하는 예외: {@code IllegalArgumentException}.
 * </ul>
 */
class ReviewedBodyHelmetBundleTest {
  private static final com.poe2craft.shared.item.ItemCatalog SOLAR =
      ItemCatalogLoader.loadDefault();
  private static final com.poe2craft.shared.crafting.application.CatalogCraftingService WORKBENCH =
      new CatalogConfiguration()
          .workbenchService(SOLAR, new WorkbenchSimulator(SOLAR, new CraftingEngine(SOLAR)));

  @ParameterizedTest
  @ValueSource(
      strings = {"slipstrike", "death-mail", "sleek", "vile", "wolfskin", "ancestral", "cryptic"})
  void completeSourcePoolsCraftingClassGatesAndLowItemLevel(String key) {
    var source = ItemCatalogLoader.loadTopBase(key);
    boolean body = ReviewedBodies.BASES.containsKey(key);
    int ordinary =
        switch (key) {
          case "slipstrike" -> 144;
          case "death-mail" -> 155;
          case "sleek", "wolfskin" -> 152;
          case "vile" -> 141;
          case "ancestral" -> 125;
          case "cryptic" -> 135;
          default -> throw new IllegalArgumentException(key);
        };
    int retired =
        switch (key) {
          case "slipstrike" -> 55;
          case "death-mail" -> 57;
          case "sleek" -> 53;
          case "wolfskin" -> 44;
          case "vile" -> 42;
          default -> 0;
        };
    assertThat(source.modifiers()).hasSize(ordinary + (body ? 5 : 3) + retired);
    assertThat(source.modifiers().values().stream().filter(d -> d.tags().contains("retired_1_0")))
        .hasSize(retired)
        .allMatch(d -> d.weight() == 0);
    assertThat(source.modifiers().values().stream().filter(d -> d.weight() > 0)).hasSize(ordinary);
    assertThat(
            source.modifiers().values().stream()
                .filter(d -> d.weight() > 0)
                .map(d -> d.weight())
                .distinct()
                .count())
        .isGreaterThan(1);
    var solar = SOLAR;
    var service = WORKBENCH;
    var initial = service.initial(key, 82);
    var c = EquipmentCurrencyCatalog.enrich(source);
    assertThat(initial.state().baseItemId()).isEqualTo(c.base().id());
    assertThat(initial.state().implicits()).isEmpty();
    assertThat(initial.augmentSockets()).isZero();
    assertThat(initial.qualityLimit().maximumQuality()).isEqualTo(20);
    var start =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            82,
            ItemState.Rarity.NORMAL,
            List.of(),
            List.of(),
            Set.of());
    var state = start;
    for (var action :
        List.of(
            WorkbenchCurrency.TRANSMUTATION,
            WorkbenchCurrency.AUGMENTATION,
            WorkbenchCurrency.REGAL,
            WorkbenchCurrency.EXALTED,
            WorkbenchCurrency.ANNULMENT,
            WorkbenchCurrency.CHAOS)) {
      var result = service.apply(state, action, Set.of(), new Random(77));
      assertThat(result.applied()).as(key + ":" + action).isTrue();
      assertThat(new ItemStateValidator(c).validate(result.state())).isEmpty();
      for (var event : result.events())
        if (event.kind().equals("ADD")) {
          var assumption =
              result.assumptions().stream()
                  .filter(
                      a ->
                          a.id()
                                  .equals(
                                      switch (c.metadata().weightPolicy()) {
                                        case "VERIFIED_1_0_ORDINARY_WEIGHTS" ->
                                            "verified-1.0-ordinary-weights";
                                        case "POE2DB_WITH_MODELED_PLACEHOLDERS" ->
                                            "ordinary-weight-fallback-v1";
                                        default -> "poe2db-published-candidates-v1";
                                      })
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
    assertThat(service.apply(start, WorkbenchCurrency.ALCHEMY, Set.of(), new Random(77)).applied())
        .isTrue();
    var companions =
        c.modifiers().values().stream()
            .filter(
                d ->
                    d.weight() > 0
                        && d.requiredItemLevel() == 1
                        && (d.familyIds().contains("IncreasedLife")
                            || d.familyIds().contains("FireResistance")))
            .map(
                d -> {
                  var values = new HashMap<String, Long>();
                  d.stats().forEach(s -> values.put(s.id(), s.min()));
                  return new ModifierInstance(d.id(), values);
                })
            .toList();
    assertThat(companions).hasSize(2);
    var rare =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            82,
            ItemState.Rarity.RARE,
            List.of(),
            companions,
            Set.of());
    var actions =
        body
            ? List.of(
                WorkbenchCurrency.PERFECT_ESSENCE_BODY,
                WorkbenchCurrency.PERFECT_ESSENCE_RUIN,
                WorkbenchCurrency.PERFECT_ESSENCE_SEEKING)
            : List.of(WorkbenchCurrency.PERFECT_ESSENCE_THAWING);
    for (var action : actions) {
      var result = service.apply(rare, action, Set.of(), new Random(77));
      assertThat(result.applied()).as(key + ":" + action).isTrue();
      assertThat(new ItemStateValidator(c).validate(result.state())).isEmpty();
      var low =
          new ItemState(
              c.metadata().snapshotId(),
              c.base().id(),
              71,
              rare.rarity(),
              List.of(),
              List.of(),
              Set.of());
      assertThat(service.apply(low, action, Set.of(), new Random(77)).applied()).isFalse();
    }
    for (var action :
        List.of(
            body
                ? WorkbenchCurrency.PERFECT_ESSENCE_THAWING
                : WorkbenchCurrency.PERFECT_ESSENCE_BODY,
            WorkbenchCurrency.PERFECT_ESSENCE_GROUNDING,
            WorkbenchCurrency.ESSENCE_HORROR,
            WorkbenchCurrency.ARTIFICER)) {
      var refused = service.apply(rare, action, Set.of(), new Random(77));
      assertThat(refused.applied()).as(key + ":" + action).isFalse();
      assertThat(refused.state()).isEqualTo(rare);
      assertThat(refused.events()).isEmpty();
    }
    for (var action :
        List.of(WorkbenchCurrency.ESSENCE_HYSTERIA, WorkbenchCurrency.ESSENCE_ABYSS)) {
      var result =
          service.apply(
              rare, action, Set.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()), new Random(77));
      assertThat(result.applied()).as(key + ":" + action + ":" + result.reason()).isTrue();
      assertThat(result.consumedOmens())
          .containsExactly(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id());
      assertThat(new ItemStateValidator(c).validate(result.state())).isEmpty();
      if (action == WorkbenchCurrency.ESSENCE_ABYSS)
        assertThat(result.events().getLast().selectionProbability()).isEqualTo(0.5);
      if (action == WorkbenchCurrency.ESSENCE_HYSTERIA) {
        var below =
            new ItemState(
                c.metadata().snapshotId(),
                c.base().id(),
                body ? 62 : 4,
                ItemState.Rarity.RARE,
                List.of(),
                companions,
                Set.of());
        assertThat(service.apply(below, action, Set.of(), new Random(77)).applied()).isFalse();
      }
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
      assertThat(refused.events()).isEmpty();
    }
    var low =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            1,
            ItemState.Rarity.NORMAL,
            List.of(),
            List.of(),
            Set.of());
    var rolled = service.apply(low, WorkbenchCurrency.TRANSMUTATION, Set.of(), new Random(77));
    assertThat(rolled.applied()).isTrue();
    assertThat(rolled.state().explicits())
        .allSatisfy(
            m -> assertThat(c.modifiers().get(m.modifierId()).requiredItemLevel()).isEqualTo(1));
    var foreign =
        new ItemState(
            solar.metadata().snapshotId(),
            solar.base().id(),
            82,
            ItemState.Rarity.NORMAL,
            List.of(),
            List.of(),
            Set.of());
    assertThat(new ItemStateValidator(c).validate(foreign)).isNotEmpty();
  }
}
