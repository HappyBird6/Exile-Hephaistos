package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import com.poe2craft.shared.item.text.ItemTextService;
import org.junit.jupiter.api.Test;

/**
 * 복사한 텍스트를 검증된 카탈로그에 연결하고 표시 배율을 원래 수치로 역산한다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code catalog}: 이 인스턴스가 사용하는 검증된 카탈로그 ({@code ItemCatalog}).
 *   <li>{@code mapper}: 입력·출력 표현을 변환하는 구성요소 ({@code SolarTextMapper}).
 *   <li>{@code parser}: 파서 ({@code ItemTextService}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code text(explicit)}: 텍스트의 입력에 따른 분기·결과를 처리한다. 입력: {@code explicit}(명시옵션). 반환: {@code
 *       String}.
 *   <li>{@code runicWardHeaderIsAnObservationAndDoesNotAlterRawAffixValues()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code allKnownCatalystLabelsAtZeroPreserveRawValuesAndUnknownLabelsStayBlocked()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code exactValuesMapToAValidatedStateWithoutKeepingTheTextInTheState()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code fixedMaximumQualityModifierMapsButUntypedQualityStillBlocks()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code typedQualityInvertsItsKnownScaleAndRetainsTheNearestReachableRoll()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code unknownAndSpecialLinesBlockMappingAndArePreserved()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 *   <li>{@code roundedPerSecondValuesCanContinueWithNearestSourceRoll()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code outOfRangeAndUnmodeledPropertiesAreNotSilentlyDropped()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 *   <li>{@code fracturedClipboardMarkerPreservesTheLockAndRejectsMultipleOrNonRareLocks()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class SolarTextMapperTest {
  private final ItemCatalog catalog = ItemCatalogLoader.loadDefault();
  private final SolarTextMapper mapper = new SolarTextMapper(catalog);
  private final ItemTextService parser = new ItemTextService();

  private String text(String explicit) {
    return "Item Class: Amulets\n"
               + "Rarity: Rare\n"
               + "Test Item\n"
               + "Solar Amulet\n"
               + "--------\n"
               + "Item Level: 82\n"
               + "--------\n"
               + "+15 to Spirit (implicit)\n"
               + "--------\n"
        + explicit;
  }

  @Test
  void runicWardHeaderIsAnObservationAndDoesNotAlterRawAffixValues() {
    var source =
        text("+17 to maximum Life")
            .replace("Item Level: 82", "Runic Ward: 59.4 (augmented)\nItem Level: 82");
    var mapped = mapper.map(parser.parseText(source));
    assertThat(mapped.mapped()).isTrue();
    assertThat(mapped.issues()).isEmpty();
    assertThat(mapped.state().explicits().getFirst().values()).containsValue(17L);
  }

  @Test
  void allKnownCatalystLabelsAtZeroPreserveRawValuesAndUnknownLabelsStayBlocked() {
    for (String type :
        java.util.List.of(
            "Life",
            "Mana",
            "Defence",
            "Physical",
            "Fire",
            "Cold",
            "Lightning",
            "Chaos",
            "Attack",
            "Caster",
            "Speed",
            "Attribute",
            "Minion")) {
      var source =
          text("+17 to maximum Life")
              .replace("Item Level: 82", "Quality (" + type + " Modifiers): +0%\nItem Level: 82");
      var mapped = mapper.map(parser.parseText(source));
      assertThat(mapped.issues()).as(type).isEmpty();
      assertThat(mapped.state().catalystQuality().amount()).isZero();
      assertThat(mapped.state().explicits().getFirst().values()).containsValue(17L);
    }
    assertThat(
            mapper
                .map(
                    parser.parseText(
                        text("+17 to maximum Life")
                            .replace(
                                "Item Level: 82",
                                "Quality (Unknown Modifiers): +0%\nItem Level: 82")))
                .state())
        .isNull();
  }

  @Test
  void exactValuesMapToAValidatedStateWithoutKeepingTheTextInTheState() {
    var parsed = parser.parseText(text("+17 to maximum Life"));
    var result = mapper.map(parsed);
    assertThat(result.mapped()).isTrue();
    assertThat(result.issues()).isEmpty();
    assertThat(new ItemStateValidator(catalog).validate(result.state())).isEmpty();
    assertThat(result.state().explicits()).hasSize(1);
    assertThat(parsed.text().originalText()).isEqualTo(text("+17 to maximum Life"));
  }

  @Test
  void fixedMaximumQualityModifierMapsButUntypedQualityStillBlocks() {
    var plain = text("+20% to Maximum Quality");
    var result = mapper.map(parser.parseText(plain));
    assertThat(result.mapped()).isTrue();
    assertThat(result.state().explicits())
        .containsExactly(
            new ModifierInstance(
                "amulet:prefix:essence-maximum-quality",
                java.util.Map.of("local_maximum_quality_+", 20L)));
    for (var property : java.util.List.of("Quality: +20%")) {
      var imported = plain.replace("Item Level: 82", property + "\nItem Level: 82");
      var parsed = parser.parseText(imported);
      var blocked = mapper.map(parsed);
      assertThat(blocked.mapped()).isFalse();
      assertThat(blocked.state()).isNull();
      assertThat(blocked.issues()).anyMatch(i -> i.message().contains("property"));
      assertThat(parsed.text().originalText()).isEqualTo(imported);
    }
  }

  @Test
  void typedQualityInvertsItsKnownScaleAndRetainsTheNearestReachableRoll() {
    for (int amount : java.util.List.of(0, 20)) {
      var source =
          text("+20% to Maximum Quality")
              .replace(
                  "Item Level: 82", "Quality (Life Modifiers): +" + amount + "%\nItem Level: 82");
      var result = mapper.map(parser.parseText(source));
      assertThat(result.issues()).isEmpty();
      assertThat(result.state().catalystQuality())
          .isEqualTo(new CatalystQuality(CatalystQuality.Type.FLESH, amount));
    }
    var source =
        text("+16 to maximum Life")
            .replace("Item Level: 82", "Quality (Life Modifiers): +20%\nItem Level: 82");
    var result = mapper.map(parser.parseText(source));
    assertThat(result.issues()).isEmpty();
    assertThat(result.state().explicits().getFirst().values())
        .containsEntry("base_maximum_life", 14L);
    // 14 × 1.2 truncates to 16 and 15 × 1.2 is 18. No roll can display 17.
    var gap = mapper.map(parser.parseText(source.replace("+16 to", "+17 to")));
    assertThat(gap.mapped()).isFalse();
    assertThat(gap.issues()).isNotEmpty();
    var zero = mapper.map(parser.parseText(source.replace("+20%", "+0%")));
    assertThat(zero.issues()).isEmpty();
    assertThat(zero.state().explicits().getFirst().values()).containsValue(16L);
    var unaffected =
        mapper.map(parser.parseText(source.replace("Life Modifiers", "Caster Modifiers")));
    assertThat(unaffected.issues()).isEmpty();
    assertThat(unaffected.state().catalystQuality().type())
        .isEqualTo(CatalystQuality.Type.SIBILANT);
  }

  @Test
  void unknownAndSpecialLinesBlockMappingAndArePreserved() {
    String text = text("+17 to maximum Life\nGrants Skill: Unknown crafting effect\nCorrupted");
    var parsed = parser.parseText(text);
    var result = mapper.map(parsed);
    assertThat(result.mapped()).isFalse();
    assertThat(result.state()).isNull();
    assertThat(result.issues()).anyMatch(i -> i.message().contains("Unparsed"));
    assertThat(result.issues()).anyMatch(i -> i.message().contains("Special"));
    assertThat(parsed.text().originalText()).isEqualTo(text);
  }

  @Test
  void roundedPerSecondValuesCanContinueWithNearestSourceRoll() {
    String text = text("20 Life Regeneration per second");
    var result = mapper.map(parser.parseText(text));
    assertThat(result.issues()).isEmpty();
    assertThat(result.state().explicits().getFirst().values())
        .containsEntry("base_life_regeneration_rate_per_minute", 1200L);
    assertThat(parser.parseText(text).text().originalText()).isEqualTo(text);
  }

  @Test
  void outOfRangeAndUnmodeledPropertiesAreNotSilentlyDropped() {
    assertThat(mapper.map(parser.parseText(text("+999999 to maximum Life"))).mapped()).isFalse();
    assertThat(
            mapper
                .map(
                    parser.parseText(
                        text("+17 to maximum Life")
                            .replace("Item Level: 82", "Quality: +20%\nItem Level: 82")))
                .mapped())
        .isFalse();
  }

  @Test
  void fracturedClipboardMarkerPreservesTheLockAndRejectsMultipleOrNonRareLocks() {
    var source = text("+17 to maximum Life (fractured)");
    var result = mapper.map(parser.parseText(source));
    assertThat(result.mapped()).isTrue();
    assertThat(result.state().explicits())
        .containsExactly(
            new ModifierInstance(
                "amulet:prefix:hale", java.util.Map.of("base_maximum_life", 17L), true));
    assertThat(parser.parseText(source).text().originalText()).isEqualTo(source);
    assertThat(
            mapper
                .map(
                    parser.parseText(
                        text("+17 to maximum Life (fractured)\n+5 to Strength (fractured)")))
                .mapped())
        .isFalse();
    assertThat(
            mapper.map(parser.parseText(source.replace("Rarity: Rare", "Rarity: Magic"))).mapped())
        .isFalse();
  }
}
