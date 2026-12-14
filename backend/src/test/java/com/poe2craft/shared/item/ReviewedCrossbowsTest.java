package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.domain.AugmentSocketRules;
import com.poe2craft.shared.crafting.domain.QualityLimitRules;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Crossbows·검증의 출처 검토된 베이스 목록과 지원 여부를 제공한다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code distinctClassPoolImplicitsAndRestrictions(key)}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 입력: {@code key}(키).
 * </ul>
 */
class ReviewedCrossbowsTest {
  @ParameterizedTest
  @ValueSource(
      strings = {
        "siege-crossbow",
        "gemini-crossbow",
        "elegant-crossbow",
        "flexed-crossbow",
        "desolate-crossbow",
        "engraved-crossbow"
      })
  void distinctClassPoolImplicitsAndRestrictions(String key) {
    var c = ItemCatalogLoader.loadTopBase(key);
    assertThat(c.base().id()).isEqualTo(ReviewedCrossbows.BASES.get(key));
    assertThat(c.base().id()).contains("/Crossbows/").endsWith("Endgame");
    assertThat(c.modifiers().values().stream().filter(d -> d.weight() > 0)).hasSize(151);
    assertThat(
            c.modifiers().values().stream()
                .filter(
                    d ->
                        d.weight() == 0
                            && !d.tags().contains("retired_1_0")
                            && d.layer() == ModifierDefinition.Layer.EXPLICIT))
        .hasSize(8);
    assertThat(c.modifiers().values())
        .anyMatch(
            d ->
                d.stats()
                    .contains(
                        new ModifierDefinition.StatRange("base_number_of_crossbow_bolts", 2, 2)));
    assertThat(c.modifiers().values())
        .anyMatch(
            d ->
                d.stats()
                    .contains(
                        new ModifierDefinition.StatRange("base_number_of_crossbow_bolts", 1, 1)));
    var implicits =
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
    var state =
        new ItemState(
            c.metadata().snapshotId(),
            c.base().id(),
            82,
            ItemState.Rarity.NORMAL,
            implicits,
            List.of(),
            Set.of());
    assertThat(new ItemStateValidator(c).validate(state)).isEmpty();
    assertThat(QualityLimitRules.describe(state, c).maximumQuality()).isEqualTo(20);
    assertThat(CatalystQuality.supportedBase(c.base().id())).isFalse();
    assertThat(AugmentSocketRules.supportedState(state)).isTrue();
    assertThat(AugmentSocketRules.refusal(state)).isNotEmpty();
    var socketed =
        new ItemState(
            state.snapshotId(),
            state.baseItemId(),
            82,
            state.rarity(),
            state.implicits(),
            List.of(),
            Set.of(),
            1);
    assertThat(AugmentSocketRules.supportedState(socketed)).isTrue();
    assertThat(c.base().hasImplicit()).isEqualTo(!key.equals("engraved-crossbow"));
    if (key.equals("gemini-crossbow"))
      assertThat(implicits.getFirst().values())
          .containsEntry("rain_skill_number_of_additional_projectiles", 1L);
    if (key.equals("desolate-crossbow"))
      assertThat(implicits.getFirst().values()).containsEntry("base_number_of_crossbow_bolts", 1L);
    if (key.equals("siege-crossbow"))
      assertThat(implicits.getFirst().values())
          .containsEntry("grenade_skill_number_of_additional_projectiles", 1L);
    assertThat(c.modifiers().values())
        .noneMatch(d -> d.id().contains("alloy") || d.id().equals(QualityLimitRules.BREACH_ID));
  }
}
