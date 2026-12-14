package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.QualityLimitRules;
import com.poe2craft.shared.crafting.domain.WandEssenceTargets;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * Wands·검증의 출처 검토된 베이스 목록과 지원 여부를 제공한다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code allNineSkillFamiliesHaveCompleteTagFilteredPoolsAndStableModifierIdentities()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class ReviewedWandsTest {
  @Test
  void allNineSkillFamiliesHaveCompleteTagFilteredPoolsAndStableModifierIdentities() {
    var old = ItemCatalogLoader.loadWand();
    for (var key : ReviewedWands.BASES.keySet()) {
      var c = ItemCatalogLoader.loadTopBase(key);
      assertThat(c.base().id()).isEqualTo(ReviewedWands.BASES.get(key));
      assertThat(c.base().hasImplicit()).isFalse();
      int expected =
          switch (key) {
            case "bone", "offering" -> 113;
            case "primordial" -> 116;
            case "volatile", "galvanic" -> 121;
            default -> 152;
          };
      assertThat(c.modifiers().values().stream().filter(d -> d.weight() > 0)).hasSize(expected);
      for (var d : c.modifiers().values()) assertThat(d).isEqualTo(old.modifiers().get(d.id()));
      var root =
          new ItemState(
              c.metadata().snapshotId(),
              c.base().id(),
              82,
              ItemState.Rarity.NORMAL,
              List.of(),
              List.of(),
              Set.of());
      assertThat(QualityLimitRules.describe(root, c).maximumQuality()).isEqualTo(20);
      var coupled =
          c.modifiers().values().stream()
              .filter(d -> d.stats().size() > 1)
              .map(ModifierDefinition::id)
              .collect(java.util.stream.Collectors.toSet());
      var simulator =
          new WorkbenchSimulator(
              c,
              new CraftingEngine(c),
              coupled,
              WandEssenceTargets.VERIFIED,
              Map.of(
                  WorkbenchCurrency.PERFECT_ESSENCE_SORCERY,
                      List.of("attuned-wand:suffix:essence-spell-skill-level"),
                  WorkbenchCurrency.PERFECT_ESSENCE_ALACRITY,
                      List.of("attuned-wand:suffix:essence-mana-cost-efficiency")));
      assertThat(
              simulator
                  .apply(root, WorkbenchCurrency.TRANSMUTATION, Set.of(), new Random(19))
                  .applied())
          .isTrue();
      var magic =
          new ItemState(
              root.snapshotId(),
              root.baseItemId(),
              82,
              ItemState.Rarity.MAGIC,
              List.of(),
              List.of(),
              Set.of());
      for (var action : WandEssenceTargets.VERIFIED.keySet()) {
        var result = simulator.apply(magic, action, Set.of(), new Random(19));
        assertThat(result.applied()).isTrue();
        assertThat(result.state().explicits())
            .anyMatch(m -> WandEssenceTargets.VERIFIED.get(action).contains(m.modifierId()));
      }
      for (var action :
          List.of(
              WorkbenchCurrency.ESSENCE_COMMAND,
              WorkbenchCurrency.ESSENCE_BODY,
              WorkbenchCurrency.ARTIFICER)) {
        var result = simulator.apply(magic, action, Set.of(), new Random(19));
        assertThat(result.applied()).isFalse();
        assertThat(result.state()).isEqualTo(magic);
      }
    }
  }
}
