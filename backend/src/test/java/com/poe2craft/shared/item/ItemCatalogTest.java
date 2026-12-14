package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;

/**
 * 검증된 불변 아이템 데이터 스냅샷이다. 외부 조회나 확률 계산을 수행하지 않는다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code catalog}: 이 인스턴스가 사용하는 검증된 카탈로그 ({@code ItemCatalog}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code everyOrdinaryRowUsesItsPublishedWeightOrTheEstimatedPlaceholderWeight()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code everyStatRangeMatchesItsSavedDetailAndKnownTierExamples()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code changedSourcesAndMalformedCatalogsAreRejected()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code strings(node)}: strings 처리에서 {@code StreamSupport.stream}, {@code
 *       node.spliterator}을(를) 사용한다. 입력: {@code node}(노드). 반환: {@code List<String>}.
 *   <li>{@code resource(name)}: 자원 처리에서 {@code class.getResourceAsStream}을(를) 사용한다. 입력: {@code
 *       name}(이름). 반환: {@code InputStream}.
 *   <li>{@code bytes(value)}: 바이트수 처리에서 {@code value.getBytes}을(를) 사용한다. 입력: {@code value}(값). 반환:
 *       {@code InputStream}.
 * </ul>
 */
class ItemCatalogTest {
  private final ItemCatalog catalog = ItemCatalogLoader.loadDefault();

  @Test
  void activeSolarPoolUsesVerifiedWeightsAndPreservesRetiredRows() {
    var rows = catalog.modifiers().values();
    assertThat(rows).hasSize(240);
    assertThat(rows)
        .filteredOn(m -> m.weight() > 0)
        .hasSize(212)
        .noneMatch(m -> m.tags().contains("retired_1_0"));
    assertThat(catalog.metadata().prefixWeight()).isEqualTo(72200);
    assertThat(catalog.metadata().suffixWeight()).isEqualTo(102300);
    assertThat(catalog.metadata().weightPolicy()).isEqualTo("VERIFIED_1_0_ORDINARY_WEIGHTS");
  }

  @Test
  void archivedOrdinaryRowsMatchTheirPublishedOrModeledPlaceholderWeights() throws Exception {
    var catalog =
        com.poe2craft.shared.crafting.domain.HistoricalCatalogFixture.forBase(
            this.catalog.base().id());
    JsonNode raw;
    try (var input = resource("base.raw.json")) {
      raw = new ObjectMapper().readTree(input);
    }
    assertThat(raw).hasSize(209);
    assertThat(catalog.modifiers()).hasSize(254);
    assertThat(catalog.modifiers().values())
        .filteredOn(d -> d.id().startsWith("amulet:") || d.id().equals(SolarAmulet.IMPLICIT_ID))
        .hasSize(218);
    assertThat(catalog.metadata().prefixCount()).isEqualTo(99);
    assertThat(catalog.metadata().suffixCount()).isEqualTo(154);
    assertThat(catalog.metadata().prefixWeight()).isEqualTo(72200);
    assertThat(catalog.metadata().suffixWeight()).isEqualTo(98150);
    var matched = new HashSet<String>();
    for (var row : raw) {
      var definition =
          catalog.modifiers().values().stream()
              .filter(d -> d.sourceUrl().equals(row.get("hover").asText()))
              .findFirst()
              .orElseThrow();
      assertThat(matched.add(definition.id())).isTrue();
      assertThat(definition.layer()).isEqualTo(ModifierDefinition.Layer.EXPLICIT);
      assertThat(definition.name()).isEqualTo(row.get("Name").asText());
      assertThat(definition.requiredItemLevel()).isEqualTo(row.get("Level").asInt());
      int sourceWeight = row.get("DropChance").asInt();
      assertThat(definition.weight()).isEqualTo(sourceWeight == 1 ? 250 : sourceWeight);
      assertThat(definition.affixType())
          .isEqualTo(
              row.get("ModGenerationTypeID").asInt() == 1
                  ? ModifierDefinition.AffixType.PREFIX
                  : ModifierDefinition.AffixType.SUFFIX);
      assertThat(definition.familyIds())
          .containsExactlyInAnyOrderElementsOf(strings(row.get("ModFamilyList")));
      assertThat(definition.tags())
          .containsExactlyInAnyOrderElementsOf(strings(row.get("fossil_no")));
      var levels =
          StreamSupport.stream(raw.spliterator(), false)
              .filter(
                  r ->
                      r.get("ModGenerationTypeID").equals(row.get("ModGenerationTypeID"))
                          && r.get("ModFamilyList").get(0).equals(row.get("ModFamilyList").get(0)))
              .map(r -> r.get("Level").asInt())
              .distinct()
              .sorted(java.util.Comparator.reverseOrder())
              .toList();
      assertThat(definition.tier()).isEqualTo(levels.indexOf(definition.requiredItemLevel()) + 1);
    }
    assertThat(catalog.metadata().weightPolicy()).isEqualTo("POE2DB_WITH_MODELED_PLACEHOLDERS");
    assertThat(
            catalog.modifiers().values().stream()
                .filter(d -> d.familyIds().contains("IncreasedCastSpeed"))
                .toList())
        .hasSize(6)
        .allSatisfy(d -> assertThat(d.weight()).isEqualTo(250));
  }

  @Test
  void archivedStatRangesMatchTheirSavedDetailAndKnownTierExamples() throws Exception {
    var catalog =
        com.poe2craft.shared.crafting.domain.HistoricalCatalogFixture.forBase(
            this.catalog.base().id());
    JsonNode details;
    try (var input = resource("details.raw.json")) {
      details = new ObjectMapper().readTree(input);
    }
    for (var row : details) {
      var definition = catalog.find(row.get("id").asText()).orElseThrow();
      var matcher =
          java.util.regex.Pattern.compile(
                  "<li>(.*?) <span class=\"badge bg-primary\">(-?\\d+) <span"
                      + " class=\"ndash\">—</span> (-?\\d+)</span>")
              .matcher(row.get("statsHtml").asText());
      var expected = new ArrayList<ModifierDefinition.StatRange>();
      while (matcher.find()) {
        expected.add(
            new ModifierDefinition.StatRange(
                matcher.group(1).replace(' ', '_'),
                Long.parseLong(matcher.group(2)),
                Long.parseLong(matcher.group(3))));
      }
      assertThat(definition.stats()).as(definition.id()).containsExactlyElementsOf(expected);
    }
    var brute = catalog.find("amulet:suffix:of-the-brute").orElseThrow();
    assertThat(brute.requiredItemLevel()).isEqualTo(1);
    assertThat(brute.weight()).isEqualTo(1000);
    assertThat(brute.stats())
        .containsExactly(new ModifierDefinition.StatRange("additional_strength", 5, 8));
    var implicit = catalog.find(SolarAmulet.IMPLICIT_ID).orElseThrow();
    assertThat(implicit.stats())
        .containsExactly(new ModifierDefinition.StatRange(SolarAmulet.SPIRIT_STAT, 10, 15));
  }

  @Test
  void changedSourcesAndMalformedCatalogsAreRejected() throws Exception {
    try (var data = resource("catalog.json");
        var details = resource("details.raw.json")) {
      assertThatThrownBy(() -> ItemCatalogLoader.load(data, bytes("[]"), details))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("checksum");
    }
    String json;
    try (var input = resource("catalog.json")) {
      json = new String(input.readAllBytes(), StandardCharsets.UTF_8);
    }
    String missingWeight = json.replaceFirst("\"weight\": \\d+,", "");
    try (var raw = resource("base.raw.json");
        var details = resource("details.raw.json")) {
      assertThatThrownBy(() -> ItemCatalogLoader.load(bytes(missingWeight), raw, details))
          .isInstanceOf(java.io.IOException.class);
    }
    var definitions = new ArrayList<>(catalog.modifiers().values());
    definitions.add(definitions.getFirst());
    assertThatThrownBy(() -> new ItemCatalog(catalog.metadata(), catalog.base(), definitions))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Duplicate");
    definitions.removeLast();
    definitions.removeFirst();
    assertThatThrownBy(() -> new ItemCatalog(catalog.metadata(), catalog.base(), definitions))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("totals");
  }

  private static List<String> strings(JsonNode node) {
    return StreamSupport.stream(node.spliterator(), false).map(JsonNode::asText).toList();
  }

  private static InputStream resource(String name) {
    return ItemCatalogTest.class.getResourceAsStream("/catalog/solar-amulet/" + name);
  }

  private static InputStream bytes(String value) {
    return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
  }
}
