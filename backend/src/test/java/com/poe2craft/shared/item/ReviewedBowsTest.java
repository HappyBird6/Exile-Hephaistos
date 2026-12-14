package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Bows·검증의 출처 검토된 베이스 목록과 지원 여부를 제공한다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code completePoolRetainsLegacyDefinitionsAndDistinctImplicitRanges(key)}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 입력: {@code key}(키).
 *   <li>{@code instance(d)}: instance 처리에서 {@code d.id}, {@code d.stats}을(를) 사용한다. 입력: {@code
 *       d}(d). 반환: {@code ModifierInstance}.
 * </ul>
 */
class ReviewedBowsTest {
  @ParameterizedTest
  @ValueSource(
      strings = {
        "warmonger",
        "guardian",
        "gemini",
        "fanatic",
        "obliterator",
        "cavalry-bow",
        "heavy-bow",
        "double-limb-bow",
        "greatbow",
        "ironwood-shortbow",
        "militant-bow",
        "rider-bow",
        "snakewood-shortbow"
      })
  void completePoolRetainsLegacyDefinitionsAndDistinctImplicitRanges(String key) {
    var c = ItemCatalogLoader.loadTopBase(key);
    var legacy = ItemCatalogLoader.loadBow();
    assertThat(c.base().id()).isEqualTo(ReviewedBows.BASES.get(key));
    assertThat(c.metadata().snapshotId()).isNotEqualTo(legacy.metadata().snapshotId());
    for (var d : legacy.modifiers().values()) assertThat(c.find(d.id())).contains(d);
    assertThat(
            c.modifiers().values().stream()
                .filter(d -> d.layer() == ModifierDefinition.Layer.EXPLICIT && d.weight() > 0))
        .hasSize(144);
    var implicit =
        c.base().hasImplicit()
            ? List.of(
                new ModifierInstance(
                    c.base().implicitModifierId(),
                    c.find(c.base().implicitModifierId()).orElseThrow().stats().stream()
                        .collect(
                            java.util.stream.Collectors.toMap(
                                ModifierDefinition.StatRange::id,
                                ModifierDefinition.StatRange::max))))
            : List.<ModifierInstance>of();
    var root =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            82,
            ItemState.Rarity.NORMAL,
            implicit,
            List.of(),
            Set.of());
    assertThat(new ItemStateValidator(c).validate(root)).isEmpty();
    if (key.equals("guardian")) {
      var stat = c.find(c.base().implicitModifierId()).orElseThrow().stats().getFirst();
      assertThat(stat.id()).isEqualTo("local_additional_attack_chain_chance_%");
      assertThat(stat.min()).isEqualTo(25);
      assertThat(stat.max()).isEqualTo(35);
    }
    if (key.equals("fanatic"))
      assertThat(implicit.getFirst().values())
          .containsEntry("local_weapon_implicit_hidden_added_minimum_chaos_damage", 28L)
          .containsEntry("local_weapon_implicit_hidden_added_maximum_chaos_damage", 64L);
    if (key.equals("obliterator"))
      assertThat(implicit.getFirst().values()).containsEntry("projectile_attack_range_+%", -50L);
    if (Set.of(
            "warmonger",
            "cavalry-bow",
            "heavy-bow",
            "double-limb-bow",
            "greatbow",
            "ironwood-shortbow",
            "militant-bow",
            "rider-bow",
            "snakewood-shortbow")
        .contains(key)) {
      assertThat(implicit).isEmpty();
      var simulator =
          new com.poe2craft.shared.crafting.domain.WorkbenchSimulator(
              c,
              new com.poe2craft.shared.crafting.domain.CraftingEngine(c),
              c.modifiers().values().stream()
                  .filter(d -> d.stats().size() > 1)
                  .map(ModifierDefinition::id)
                  .collect(java.util.stream.Collectors.toSet()));
      var promoted =
          simulator.apply(
              root,
              com.poe2craft.shared.crafting.domain.WorkbenchCurrency.TRANSMUTATION,
              Set.of(),
              new Random(11));
      assertThat(promoted.applied()).isTrue();
      assertThat(promoted.state().baseItemId()).isEqualTo(root.baseItemId());
      assertThat(new ItemStateValidator(c).validate(promoted.state())).isEmpty();
    }
    var glinting = c.find("crude-bow:prefix:glinting").orElseThrow();
    var honed = c.find("crude-bow:prefix:honed").orElseThrow();
    var conflict =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            implicit,
            List.of(instance(glinting), instance(honed)),
            Set.of());
    assertThat(new ItemStateValidator(c).validate(conflict))
        .anyMatch(v -> v.code() == ItemStateValidator.Code.CONFLICTING_MODIFIERS);
    var low =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            1,
            ItemState.Rarity.MAGIC,
            implicit,
            List.of(instance(honed)),
            Set.of());
    assertThat(new ItemStateValidator(c).validate(low)).isEmpty();
    assertThat(new ItemStateValidator(c).validateForGeneration(low))
        .anyMatch(v -> v.code() == ItemStateValidator.Code.ITEM_LEVEL_TOO_LOW);
  }

  private static ModifierInstance instance(ModifierDefinition d) {
    return new ModifierInstance(
        d.id(),
        d.stats().stream()
            .collect(
                java.util.stream.Collectors.toMap(
                    ModifierDefinition.StatRange::id, ModifierDefinition.StatRange::min)));
  }
}
