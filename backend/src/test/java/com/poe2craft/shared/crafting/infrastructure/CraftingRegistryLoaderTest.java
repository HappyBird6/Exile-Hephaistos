package com.poe2craft.shared.crafting.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.ruleset.RulesetManifestLoader;
import java.io.*;
import java.nio.charset.StandardCharsets;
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
 *   <li>{@code beforeHiddenWhittling(entries, ledger)}: 절사 제거 대상 설명을 검증하고 이전 설명으로 되돌린다.
 *   <li>{@code beforeEssenceScopeExpansion(entries)}: v18에서 추가된 에센스 대상과 순서를 대조한 뒤 해당 베이스만 제외해 기존
 *       등록부의 전체 해시를 확인할 수 있게 한다.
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

  private static void beforeHiddenWhittling(ArrayNode entries, JsonNode ledger) throws Exception {
    String scope =
        "Ordinary/Greater/Perfect Chaos: removal restrictions precede an unrestricted-side"
            + " replacement pool with the currency minimum-added-level rule. Sinistral Erasure +"
            + " Whittling uses the user-specified prefix -> minimum modifier level -> uniform ties"
            + " order; Dextral uses the symmetric suffix composition model. Other same-trigger"
            + " combinations remain unverified. ";
    for (String id :
        List.of("Omen_of_Whittling", "Omen_of_Sinistral_Erasure", "Omen_of_Dextral_Erasure")) {
      var omen = registryRow(entries, id);
      assertEquals(
          scope
              + "Fractured modifiers are excluded from removal. The project rule uses removal level"
              + " 1 for each unrevealed desecrated slot and the actual required level of each"
              + " revealed modifier. The minimum level reserved for a future reveal does not change"
              + " its removal level.",
          omen.path("interactionScope").asText(),
          id);
      omen.put(
          "interactionScope",
          scope + "Whittling with Fractured or missing-level modifiers remains unsupported.");
    }
    var removal = registryRow(ledger, "uniform-removal-v1");
    var eligibility = removal.path("eligibility");
    assertEquals(
        "8db8a17f4a50a1e54583fc71a5da7e40541091e999becabdc425a9ff4d8e3083", digest(eligibility));
    removal.put(
        "eligibility",
        eligibility
            .asText()
            .replace(
                "Whittling applies side and fracture restrictions first. Each unrevealed desecrated"
                    + " slot has removal level 1 under the project rule. Revealed modifiers use"
                    + " their catalog level. The lowest-level eligible slots tie uniformly.",
                "Whittling with fracture is blocked pending priority verification."));
  }

  private void beforeEssenceScopeExpansion(ArrayNode entries) throws IOException {
    var byId = new HashMap<String, JsonNode>();
    entries.forEach(entry -> byId.put(entry.path("id").asText(), entry));
    var reviewed =
        M.readTree(getClass().getResourceAsStream("/registry-v18-essence-additions.json"));
    for (var group : reviewed) {
      for (var id : group.get("essences")) {
        var entry = (ObjectNode) byId.get(id.asText());
        var current = entry.withArray("supportedBases");
        var additions = group.get("addedBases");
        for (int index = additions.size() - 1; index >= 0; index--)
          assertEquals(additions.get(index), current.remove(current.size() - 1), id.asText());
      }
    }
  }

  @Test
  void publicRegistryRetainsEveryValueAndArrayOrder() throws Exception {
    var registry = CraftingRegistryLoader.load();
    assertEquals("UNVERIFIED", registry.path("ruleset").path("gameSeason").asText());
    assertEquals(
        RulesetManifestLoader.load().identity(),
        registry.path("ruleset").path("identity").asText());
    ((ObjectNode) registry).remove("ruleset");
    // Equipment completion advances the engine descriptors; verify them, then restore the frozen
    // baseline.
    assertEquals(
        com.poe2craft.shared.crafting.domain.WorkbenchSimulator.RULE_VERSION,
        registry.path("ruleVersion").asText());
    assertEquals(
        com.poe2craft.shared.crafting.domain.WorkbenchSimulator.LEDGER_VERSION,
        registry.path("ledgerVersion").asText());
    ((ObjectNode) registry).put("ruleVersion", "solar-workbench-abyss-essence-v16");
    ((ObjectNode) registry).put("ledgerVersion", "solar-uniform-assumptions-v10");
    ((ObjectNode) registry.path("workbenchBases").path("solar"))
        .put("ruleVersion", "solar-workbench-abyss-essence-v16");
    ((ObjectNode) registry.path("workbenchBases").path("solar"))
        .put("ledgerVersion", "solar-uniform-assumptions-v10");

    // 수동 제작으로 승격된 재료의 등록 이전 행을 복원한 뒤 나머지 값과 순서를 비교한다.
    var originalFragments =
        M.readTree(
            getClass().getResourceAsStream("/crafting-registry-v25-original-fragments.json"));
    var entries = (ArrayNode) registry.path("entries");
    var ledger = registry.path("assumptionLedger");
    beforeHiddenWhittling(entries, ledger);
    // 분열에서 변경한 두 설명을 검증하고 이전 문구로 복원해 기존 전체 해시도 비교한다.
    var fracture = registryRow(entries, "Fracturing_Orb");
    assertEquals(
        "Supported Rare equipment with at least four occupied explicit slots and no existing"
            + " fracture. Before reveal, a concealed desecrated slot counts toward four and is"
            + " excluded from the uniform draw; a crafted winner retains its crafted status."
            + " Uniform 1/N selection assumption. Locked option preserved by addition, Chaos,"
            + " Annulment and Divine; Whittling excludes the fractured modifier before comparing"
            + " the removal levels of eligible slots.",
        fracture.path("interactionScope").asText());
    fracture.put(
        "interactionScope",
        "Rare Solar with four or more supported explicit modifiers, including verified essence"
            + " results, and no existing fracture. Uniform 1/N selection assumption. Locked option"
            + " preserved by addition, Chaos, Annulment and Divine; Whittling plus fracture is"
            + " blocked pending priority evidence.");
    var assumption = registryRow(ledger, "uniform-fracture-v1");
    assertEquals(
        "Supported Rare equipment with at least four occupied explicit slots and no existing"
            + " fracture. A concealed slot counts toward four but cannot fracture. Visible crafted"
            + " modifiers are eligible and remain crafted. Implicit modifiers are excluded. Only"
            + " one explicit fracture is supported.",
        assumption.path("eligibility").asText());
    assumption.put(
        "eligibility",
        "Validated Rare Solar with at least four supported explicit modifiers and no existing"
            + " fracture, including verified essence results. Implicit modifiers are excluded. Only"
            + " one explicit fracture is supported.");
    beforeEssenceScopeExpansion(entries);
    var etcher =
        entries
            .valueStream()
            .filter(entry -> "Arcanists_Etcher".equals(entry.path("id").asText()))
            .findFirst()
            .orElseThrow();
    assertEquals("ACTIVE", etcher.path("serviceScope").asText());
    assertEquals("IMPLEMENTED", etcher.path("effectStatus").asText());
    assertEquals("ARCANISTS_ETCHER", etcher.path("action").asText());
    assertEquals(25, etcher.path("supportedBases").size());
    // 완드·지팡이·셉터 대상 25개의 순서와 영문 출처·효과 설명까지 검증한다.
    assertEquals(
        "86f2c6ce23453f9ccd9fc16a7afd936ca955a939858b2c36655a9d5162d19839", digest(etcher));
    assertEquals(178, registry.at("/serviceScope/active").intValue());
    assertEquals(178, registry.at("/serviceScope/implementedActive").intValue());
    assertEquals(171, registry.at("/serviceScope/defaultImplemented").intValue());
    assertEquals(42, registry.at("/serviceScope/deferred").intValue());
    var whetstone =
        entries
            .valueStream()
            .filter(entry -> "Blacksmiths_Whetstone".equals(entry.path("id").asText()))
            .findFirst()
            .orElseThrow();
    var weapons = whetstone.path("supportedBases").deepCopy();
    assertEquals(27, weapons.size());
    for (var staff : List.of("dreaming-quarterstaff", "bolting-quarterstaff", "aegis-quarterstaff"))
      assertEquals(staff, ((ArrayNode) weapons).remove(weapons.size() - 1).asText());
    assertEquals(
        "c41fdf4e8b1300b04b8a0a014c70abbe65422354f73f29dd545f4b040a429432", digest(weapons));
    // v17에서 철 반지만 두 번째에 추가됐다. 나머지 대상 41개는 v16 공개 배열 그대로여야 한다.
    var breachBases =
        (ArrayNode)
            entries
                .valueStream()
                .filter(entry -> "Essence_of_the_Breach".equals(entry.path("id").asText()))
                .findFirst()
                .orElseThrow()
                .get("supportedBases");
    assertEquals(42, breachBases.size());
    assertEquals("ring", breachBases.remove(1).asText());
    assertEquals(
        "055f68c78416bdb672268d328ae1e4edbe995207d232b42bc8281211d2bebfd3", digest(breachBases));
    for (int index = 0; index < entries.size(); index++) {
      var original = originalFragments.path("entries").get(entries.get(index).path("id").asText());
      if (original != null) entries.set(index, original.deepCopy());
    }
    ((ObjectNode) registry).set("serviceScope", originalFragments.path("serviceScope").deepCopy());
    // The sole intentional data correction removes two adjacent duplicate base keys.
    // Reconstruct the former array before comparing all fields to the pre-refactor digest.
    var blessed =
        java.util.stream.StreamSupport.stream(registry.get("entries").spliterator(), false)
            .filter(e -> e.path("id").asText().equals("Omen_of_the_Blessed"))
            .findFirst()
            .orElseThrow();
    var members = (ArrayNode) blessed.get("supportedBases");
    assertEquals(119, members.size());
    // Newly reviewed bases are additive. Compare the frozen original membership's
    // entire registry document, including every old value and array order.
    var frozenIds = new HashSet<String>();
    M.readTree(
            getClass().getResourceAsStream("/crafting/goalfilter/base-inventory-v5-readonly.json"))
        .forEach(id -> frozenIds.add(id.asText()));
    var frozenKeys = new HashSet<String>();
    for (String resource : List.of("/catalog/top-bases.json", "/catalog/base-policies.json")) {
      var source = M.readTree(getClass().getResourceAsStream(resource));
      if (resource.endsWith("base-policies.json")) source = source.path("legacy");
      source
          .fields()
          .forEachRemaining(
              entry -> {
                if (frozenIds.contains(entry.getValue().path("id").asText()))
                  frozenKeys.add(entry.getKey());
              });
    }
    var workbenchBases = (ObjectNode) registry.path("workbenchBases");
    var addedKeys = new ArrayList<String>();
    workbenchBases
        .fieldNames()
        .forEachRemaining(
            key -> {
              if (!frozenKeys.contains(key)) addedKeys.add(key);
            });
    workbenchBases.remove(addedKeys);
    for (var entry : registry.path("entries")) {
      if (!entry.path("supportedBases").isArray()) continue;
      var originalMembers = M.createArrayNode();
      entry
          .path("supportedBases")
          .forEach(
              key -> {
                if (frozenKeys.contains(key.asText())) originalMembers.add(key);
              });
      ((ObjectNode) entry).set("supportedBases", originalMembers);
    }
    members = (ArrayNode) blessed.get("supportedBases");
    assertEquals(74, members.size());
    assertEquals("elegant-crossbow", members.get(58).asText());
    assertEquals("flexed-crossbow", members.get(59).asText());
    var legacy = M.createArrayNode();
    for (var member : members) {
      legacy.add(member);
      if (Set.of("elegant-crossbow", "flexed-crossbow").contains(member.asText()))
        legacy.add(member);
    }
    ((ObjectNode) blessed).set("supportedBases", legacy);
    // The frozen baseline digest excludes only the 26 retired verificationEvidence arrays.
    // It was derived from the committed original registry after reproducing its former digest;
    // game data, metadata other than those report paths, and array ordering remain covered.
    String expected =
        new String(
                getClass()
                    .getResourceAsStream("/crafting-registry-public-sha256.txt")
                    .readAllBytes(),
                StandardCharsets.UTF_8)
            .trim();
    assertEquals(expected, digest(registry));
    assertEquals(220, registry.get("entries").size());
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
