package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 증강물·Clipboard·규칙목록 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code resolvesLifesprigByItsCurrentOvergrowthEffect()}: 마법봉의 과성장 효과와 고정 마나 기준을 확인한다.
 *   <li>{@code wand}: 마법봉; 초기값 {@code "Metadata/Items/Weapons/OneHandWeapons/Wands/FourWand2"}
 *       ({@code String}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code reconstructsRuneEffectProviderBeforeInvertingItsBoostedCompanion()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code foxRecoversItsIdentityAndConsumesItsAutomaticallyActiveBondedLineOnce()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code capacityBonusesDoNotAmplifyButSeparateBondedNumbersDo()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 *   <li>{@code rageDelayConvertsSourceMillisecondsAndAcceptsGameSingularAndPluralSeconds()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
class AugmentClipboardRulesTest {
  private final String wand = "Metadata/Items/Weapons/OneHandWeapons/Wands/FourWand2";

  @Test
  void resolvesLifesprigByItsCurrentOvergrowthEffect() {
    String id = "Legacy_of_Lifesprig";
    String effect = "After spending 200 Mana your next plant skill will be Overgrown";
    var resolved = SocketAugmentText.resolve(wand, 2, List.of(effect + " (rune)"));
    assertThat(resolved.installed()).containsExactly(new ItemState.InstalledAugment(0, id));
    assertThat(resolved.unidentified()).isEmpty();
    assertThat(SocketAugmentEffects.render(wand, id, resolved.installed(), 1.3, false))
        .containsExactly(effect);
    assertThat(
            SocketAugmentText.resolve(wand, 2, List.of("+2 to Level of all Spell Skills (rune)"))
                .installed())
        .extracting(ItemState.InstalledAugment::augmentId)
        .doesNotContain(id);
  }

  @Test
  void reconstructsRuneEffectProviderBeforeInvertingItsBoostedCompanion() {
    var result =
        SocketAugmentText.resolve(
            wand,
            2,
            List.of(
                "65% increased effect of Socketed Runes (rune)",
                "Gain 29% of Damage as Extra Fire Damage (rune)"));
    assertThat(result.unidentified()).isEmpty();
    assertThat(result.installed())
        .extracting(ItemState.InstalledAugment::augmentId)
        .containsExactlyInAnyOrder("Legacy_of_Runeseekers_Call", "Perfect_Desert_Rune");
    var scaled =
        SocketAugmentText.resolve(
            wand,
            2,
            List.of(
                "104% increased effect of Socketed Runes (rune)",
                "Gain 47% of Damage as Extra Fire Damage (rune)"),
            1.6);
    assertThat(scaled.unidentified()).isEmpty();
    assertThat(scaled.installed())
        .extracting(ItemState.InstalledAugment::augmentId)
        .containsExactlyInAnyOrder("Legacy_of_Runeseekers_Call", "Perfect_Desert_Rune");
  }

  @Test
  void foxOnlyGrantsBondedEffectsToOtherIdols() {
    var base = "Metadata/Items/Armours/BodyArmours/FourBodyStr3Endgame";
    String effect = "Other Idols socketed in this item gain the benefits of their Bonded modifiers";
    var resolved = SocketAugmentText.resolve(base, 2, List.of(effect + " (rune)"));
    assertThat(resolved.installed()).containsExactly(new ItemState.InstalledAugment(0, "Fox_Idol"));
    assertThat(resolved.unidentified()).isEmpty();
    var fox = new ItemState.InstalledAugment(0, "Fox_Idol");
    var rabbit = new ItemState.InstalledAugment(1, "Rabbit_Idol");
    var item =
        new ItemState("saved", base, 82, ItemState.Rarity.RARE, List.of(), List.of(), Set.of(), 2)
            .withAugments(List.of(fox, rabbit));
    var lines = SocketAugmentText.effects(item);
    assertThat(lines)
        .contains(effect, "10% increased Quantity of Gold Dropped by Slain Enemies")
        .doesNotContain("+5% to Quality of all Skills");
    var restored = SocketAugmentText.resolve(base, 2, lines);
    assertThat(restored.installed()).containsExactly(fox, rabbit);
    assertThat(restored.unidentified()).isEmpty();
    var legacy =
        List.of(
            "Idols socketed in this item gain the benefits of their Bonded modifiers (rune)",
            "+5% to Quality of all Skills (rune)");
    assertThat(SocketAugmentText.resolve(base, 2, legacy).unidentified())
        .containsExactlyElementsOf(legacy);
  }

  @Test
  void capacityBonusesDoNotAmplifyButSeparateBondedNumbersDo() {
    var base = "Metadata/Items/Weapons/OneHandWeapons/OneHandMaces/FourOneHandMace8Endgame";
    var installed = List.of(new ItemState.InstalledAugment(0, "Legacy_of_Serles_Grit"));
    assertThat(SocketAugmentEffects.render(base, "Legacy_of_Serles_Grit", installed, 1.6, true))
        .contains(
            "Maximum Quality is 40%",
            "Skills which Empower an Attack have 32% chance to not count that Attack");
  }

  @Test
  void rageDelayConvertsSourceMillisecondsAndAcceptsGameSingularAndPluralSeconds()
      throws Exception {
    var json = new com.fasterxml.jackson.databind.ObjectMapper();
    try (var input =
        com.poe2craft.shared.ruleset.SealedResources.open("/catalog/augment-crafting.json")) {
      var definition =
          json.readValue(input, AugmentCraftingRules.Document.class).modifiers().stream()
              .filter(d -> d.id().endsWith(":BerserkInfluenceRageLossDelay1"))
              .findFirst()
              .orElseThrow();
      for (long value : List.of(1000L, 1500L, 2000L)) {
        var seconds = value == 1000 ? "1 second" : (value == 1500 ? "1.5 seconds" : "2 seconds");
        var matched =
            ModifierClipboardText.match(
                definition,
                "Inherent Rage loss starts " + seconds + " later",
                java.math.BigDecimal.ONE,
                false,
                false);
        assertThat(matched).isNotNull();
        assertThat(matched.values()).containsEntry("rage_loss_delay_ms_+", value);
      }
    }
  }
}
