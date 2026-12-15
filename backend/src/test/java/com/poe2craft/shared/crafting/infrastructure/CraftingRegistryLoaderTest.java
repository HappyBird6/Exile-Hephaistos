package com.poe2craft.shared.crafting.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.ruleset.RulesetManifestLoader;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 제작 재료 등록 목록을 한 번 검증하고 호출자에게 안전한 JSON 사본을 준다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code M}: 공통 JSON 변환기 ({@code ObjectMapper}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code levelReferencesExpandWithoutChangingApiAndRejectConflictingDefinitions()}: 시나리오의 잘못된
 *       입력·상태가 {@code IllegalArgumentException}로 거절되는지 검증한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code entryTyposAndNonIntegralSummaryCountsAreRejected()}: 시나리오의 잘못된 입력·상태가 {@code
 *       IllegalArgumentException}, {@code IOException}로 거절되는지 검증한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code data(name)}: 데이터 처리에서 {@code M.readTree}을(를) 사용한다. 입력: {@code name}(이름). 반환: {@code
 *       ObjectNode}. 사용하는 예외: {@code IOException}.
 *   <li>{@code read(data, scopes)}: 지정한 입력 또는 저장된 값을 읽는다. 입력: {@code data}(데이터), {@code
 *       scopes}(scopes). 반환: {@code JsonNode}. 사용하는 예외: {@code IOException}.
 *   <li>{@code canonical(node)}: 정규형 처리에서 {@code node.isObject}, {@code M.createObjectNode}을(를)
 *       사용한다. 입력: {@code node}(노드). 반환: {@code JsonNode}.
 *   <li>{@code digest(node)}: 공개 JSON의 배열 순서와 모든 값을 포함한 SHA-256을 반환한다.
 *   <li>{@code registryRow(rows, id)}: 공개 등록부에서 지정한 ID의 행을 찾는다.
 *   <li>{@code publicRegistryRetainsEveryValueAndArrayOrder()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code publicRegistryDoesNotExposeRetiredCollectionReports()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 *   <li>{@code newManualPolicyMetadataLabelsTheUserSelectedQualityIncrement()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code invalidIdScopeReferenceVersionAndCountsFailBeforeApiExposure()}: 시나리오의 잘못된 입력·상태가
 *       {@code IllegalArgumentException}로 거절되는지 검증한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
class CraftingRegistryLoaderTest {
  @Test
  void levelReferencesExpandWithoutChangingApiAndRejectConflictingDefinitions() throws Exception {
    var scopes = data("supported-base-sets-v1");
    var registry = data("registry-v2");
    var output = read(registry, scopes);
    assertFalse(output.toString().contains("minimumModifierLevelRef"));
    for (var entry : output.get("entries")) {
      if (entry.has("minimumModifierLevel")) {
        assertEquals(
            WorkbenchCurrency.valueOf(entry.get("action").asText()).minimumModifierLevel(),
            entry.get("minimumModifierLevel").intValue());
      }
    }
    var wrong = data("registry-v2");
    ((ObjectNode) wrong.get("entries").get(0)).put("minimumModifierLevelRef", "GREATER_EXALTED");
    assertThrows(IllegalArgumentException.class, () -> read(wrong, scopes));
    var conflict = data("registry-v2");
    ((ObjectNode) conflict.get("entries").get(0)).put("minimumModifierLevel", 0);
    assertThrows(IllegalArgumentException.class, () -> read(conflict, scopes));
  }

  @Test
  void entryTyposAndNonIntegralSummaryCountsAreRejected() throws Exception {
    var scopes = data("supported-base-sets-v1");
    var typo = data("registry-v2");
    var entry = (ObjectNode) typo.get("entries").get(0);
    entry.set("supportedBaseSett", entry.remove("supportedBaseSet"));
    assertThrows(IllegalArgumentException.class, () -> read(typo, scopes));
    for (String field : List.of("registered", "active", "deferred")) {
      for (String type : List.of("text", "float", "null")) {
        var bad = data("registry-v2");
        var summary = (ObjectNode) bad.get("serviceScope");
        int original = summary.get(field).intValue();
        if (type.equals("text")) summary.put(field, Integer.toString(original));
        else if (type.equals("float")) summary.put(field, original + 0.5);
        else summary.putNull(field);
        assertThrows(IllegalArgumentException.class, () -> read(bad, scopes));
      }
    }
    var fractional = data("supported-base-sets-v1");
    fractional.put("schemaVersion", 1.5);
    assertThrows(IOException.class, () -> read(data("registry-v2"), fractional));
  }

  private static final ObjectMapper M = new ObjectMapper();

  private ObjectNode data(String name) throws IOException {
    return (ObjectNode) M.readTree(getClass().getResourceAsStream("/crafting/" + name + ".json"));
  }

  private JsonNode read(JsonNode data, JsonNode scopes) throws IOException {
    return CraftingRegistryLoader.read(
        new ByteArrayInputStream(M.writeValueAsBytes(data)),
        new ByteArrayInputStream(M.writeValueAsBytes(scopes)));
  }

  private static JsonNode canonical(JsonNode node) {
    if (node.isObject()) {
      var result = M.createObjectNode();
      var keys = new TreeSet<String>();
      node.fieldNames().forEachRemaining(keys::add);
      keys.forEach(k -> result.set(k, canonical(node.get(k))));
      return result;
    }
    if (node.isArray()) {
      var result = M.createArrayNode();
      node.forEach(v -> result.add(canonical(v)));
      return result;
    }
    return node;
  }

  private static String digest(JsonNode node) throws Exception {
    return HexFormat.of()
        .formatHex(
            MessageDigest.getInstance("SHA-256").digest(M.writeValueAsBytes(canonical(node))));
  }

  private static ObjectNode registryRow(JsonNode rows, String id) {
    return (ObjectNode)
        rows.valueStream()
            .filter(row -> id.equals(row.path("id").asText()))
            .findFirst()
            .orElseThrow();
  }

  @Test
  void publicRegistryRetainsEveryValueAndArrayOrder() throws Exception {
    var registry = CraftingRegistryLoader.load();
    assertEquals("UNVERIFIED", registry.path("ruleset").path("gameSeason").asText());
    assertEquals(
        RulesetManifestLoader.load().identity(),
        registry.path("ruleset").path("identity").asText());
    ((ObjectNode) registry).remove("ruleset");
    var fracture = registryRow(registry.path("entries"), "Fracturing_Orb");
    var assumption = registryRow(registry.path("assumptionLedger"), "uniform-fracture-v1");
    assertEquals(fracture.required("interactionScope"), assumption.required("eligibility"));
    assertTrue(
        assumption.path("eligibility").asText().contains("All desecrated modifiers are excluded"));
    // 변경한 한 필드만 복원하고 98edb8c9에서 독립적으로 수집한 전체 공개 등록부와 대조한다.
    assumption.put(
        "eligibility",
        "Supported Rare equipment with at least four occupied explicit slots and no existing"
            + " fracture. A concealed slot counts toward four but cannot fracture. Visible crafted"
            + " modifiers are eligible and remain crafted. Implicit modifiers are excluded. Only"
            + " one explicit fracture is supported.");
    assertEquals(
        "e9a18ca107ddabe1657e71d6a3b1ff53981b9f9206747359625cab3c52ceea34", digest(registry));
    assertEquals(224, registry.get("entries").size());
    assertFalse(registry.toString().contains("supportedBaseSet"));
  }

  @Test
  void publicRegistryDoesNotExposeRetiredCollectionReports() {
    for (var entry : CraftingRegistryLoader.load().path("entries")) {
      assertFalse(entry.has("verificationEvidence"), entry.path("id").asText());
    }
  }

  @Test
  void newManualPolicyMetadataLabelsTheUserSelectedQualityIncrement() {
    var registry = CraftingRegistryLoader.load();
    var byId = new HashMap<String, JsonNode>();
    registry.path("entries").forEach(entry -> byId.put(entry.path("id").asText(), entry));
    var sanctification = byId.get("Omen_of_Sanctification");
    assertEquals("ACTIVE", sanctification.path("serviceScope").asText());
    assertEquals("SANCTIFICATION", sanctification.path("action").asText());
    assertEquals("IMPLEMENTED", sanctification.path("effectStatus").asText());
    assertEquals(
        byId.get("Divine_Orb").path("supportedBases"), sanctification.path("supportedBases"));
    assertTrue(sanctification.path("reason").asText().contains("simulator policy"));
    for (String id : List.of("Armourers_Scrap", "Blacksmiths_Whetstone")) {
      var currency = byId.get(id);
      assertEquals("ACTIVE", currency.path("serviceScope").asText());
      assertEquals("IMPLEMENTED", currency.path("effectStatus").asText());
      assertEquals(
          "user-selected-equipment-quality-maximum-v2", currency.path("qualityPolicy").asText());
      assertTrue(currency.path("sourceSha256").asText().matches("[0-9a-f]{64}"));
      assertTrue(currency.path("reason").asText().contains("User-selected simulator policy"));
    }
  }

  @Test
  void invalidIdScopeReferenceVersionAndCountsFailBeforeApiExposure() throws Exception {
    var registry = data("registry-v2");
    var scopes = data("supported-base-sets-v1");
    ((ArrayNode) registry.get("entries")).add(registry.get("entries").get(0).deepCopy());
    assertThrows(IllegalArgumentException.class, () -> read(registry, scopes));
    for (String field : List.of("ruleVersion", "ledgerVersion", "version")) {
      var bad = data("registry-v2");
      bad.put(field, "unknown");
      assertThrows(IllegalArgumentException.class, () -> read(bad, scopes));
    }
    var missing = data("registry-v2");
    ((ObjectNode) missing.get("entries").get(0)).put("supportedBaseSet", "unknown");
    assertThrows(IllegalArgumentException.class, () -> read(missing, scopes));
    var invalidScopes = data("supported-base-sets-v1");
    ((ArrayNode) invalidScopes.get("sets").elements().next()).add("unknown-base");
    assertThrows(IllegalArgumentException.class, () -> read(data("registry-v2"), invalidScopes));
    var counts = data("registry-v2");
    ((ObjectNode) counts.get("serviceScope"))
        .put("active", counts.path("serviceScope").path("active").intValue() + 1);
    assertThrows(IllegalArgumentException.class, () -> read(counts, scopes));
    var action = data("registry-v2");
    ((ObjectNode) action.get("entries").get(0)).put("action", "UNIMPLEMENTED_ACTION");
    assertThrows(IllegalArgumentException.class, () -> read(action, scopes));
  }
}
