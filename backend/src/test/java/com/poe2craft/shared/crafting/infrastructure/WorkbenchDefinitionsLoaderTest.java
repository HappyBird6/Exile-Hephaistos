package com.poe2craft.shared.crafting.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchDefinitions;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ModifierDefinition;
import java.io.*;
import java.security.*;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 기존 정의 oracle을 보존하면서 엄격한 로딩과 초기화 계약을 검증한다. M은 테스트 JSON 파서다. fixture는 과거 bytes를 읽고 data는 새 필드만 현행
 * 문서에서 보충하며 기존 수치·순서를 유지한다. read는 실제 로더로 재직렬화한 문서를 읽는다. I/O 실패는 각 테스트에 전달한다.
 * everyEnumGetterNullExceptionAndTargetOrderMatchesThePriorRuntimeOracle은 해시·getter·후보 순서를,
 * missingDuplicateAndReorderedIdentitiesAreRejected는 누락·중복·순서를,
 * unknownFieldsCoercionAndUnimplementedApplicabilityAreRejected는 구조·타입·구현 범위를 검사한다.
 * knownButUnimplementedOmenTriggerCombinationsFailClosed는 무효 징조 조합,
 * unknownTargetsAndWrongTargetLayersFailBeforeBootstrap은 대상 정합성,
 * dataOnlyLevelEditsAreTypedButCannotReplaceTheActiveBundleInPlace는 데이터 편집과 active 교체 금지를 검사한다.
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
 *   <li>{@code fixture()}: 검증사례 값을 조회·구성한다. 반환: {@code byte[]}. 사용하는 예외: {@code IOException}.
 *   <li>{@code data()}: 데이터 값을 조회·구성한다. 반환: {@code ObjectNode}. 사용하는 예외: {@code IOException}.
 *   <li>{@code read(data)}: 지정한 입력 또는 저장된 값을 읽는다. 입력: {@code data}(데이터). 반환: {@code
 *       WorkbenchDefinitions}. 사용하는 예외: {@code IOException}.
 *   <li>{@code everyEnumGetterNullExceptionAndTargetOrderMatchesThePriorRuntimeOracle()}: 시나리오의 잘못된
 *       입력·상태가 {@code IllegalArgumentException}, {@code UnsupportedOperationException}로 거절되는지 검증한다.
 *       사용하는 예외: {@code Exception}.
 *   <li>{@code missingDuplicateAndReorderedIdentitiesAreRejected()}: 시나리오의 잘못된 입력·상태가 {@code
 *       IllegalArgumentException}로 거절되는지 검증한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code unknownFieldsCoercionAndUnimplementedApplicabilityAreRejected()}: 시나리오의 잘못된 입력·상태가
 *       {@code IOException}, {@code IllegalArgumentException}로 거절되는지 검증한다. 사용하는 예외: {@code
 *       Exception}.
 *   <li>{@code knownButUnimplementedOmenTriggerCombinationsFailClosed()}: 시나리오의 잘못된 입력·상태가 {@code
 *       IllegalArgumentException}로 거절되는지 검증한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code unknownTargetsAndWrongTargetLayersFailBeforeBootstrap()}: 시나리오의 잘못된 입력·상태가 {@code
 *       IllegalArgumentException}로 거절되는지 검증한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code dataOnlyLevelEditsAreTypedButCannotReplaceTheActiveBundleInPlace()}: 시나리오의 잘못된
 *       입력·상태가 {@code IllegalStateException}로 거절되는지 검증한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
class WorkbenchDefinitionsLoaderTest {
  private static final ObjectMapper M = new ObjectMapper();

  private byte[] fixture() throws IOException {
    try (var in = getClass().getResourceAsStream("/workbench-definitions-pre-extraction.json")) {
      return in.readAllBytes();
    }
  }

  private ObjectNode data() throws IOException {
    var old = (ObjectNode) M.readTree(fixture());
    try (var in = getClass().getResourceAsStream("/crafting/workbench-definitions-v1.json")) {
      var active = M.readTree(in);
      old.set("baseTargets", active.path("baseTargets").deepCopy());
      for (var oldCurrency : old.get("currencies")) {
        // 1.0에서 이 8종은 0.5.5의 고정 옵션 ID를 더 이상 사용하지 않는다.
        if (Set.of(
                "LESSER_ESSENCE_SORCERY",
                "ESSENCE_SORCERY",
                "GREATER_ESSENCE_SORCERY",
                "LESSER_ESSENCE_ALACRITY",
                "ESSENCE_ALACRITY",
                "GREATER_ESSENCE_ALACRITY",
                "ESSENCE_BODY",
                "GREATER_ESSENCE_BODY")
            .contains(oldCurrency.path("id").asText())) {
          ((ObjectNode) oldCurrency).putNull("fixedModifierId");
          ((ObjectNode) oldCurrency).putArray("essenceModifierIds");
        }
        for (var current : active.get("currencies")) {
          if (oldCurrency.path("id").equals(current.path("id")))
            ((ObjectNode) oldCurrency)
                .set("materialPolicy", current.path("materialPolicy").deepCopy());
        }
      }
      for (var c : active.get("currencies"))
        if (Set.of(
                "ARMOURERS_SCRAP",
                "BLACKSMITHS_WHETSTONE",
                "ARCANISTS_ETCHER",
                "PROTECTIVE_ALLOY",
                "CELESTIAL_ALLOY",
                "TRANSCENDENT_ALLOY",
                "THE_RUNEBINDERS_ALLOY",
                "THE_RUNEFATHERS_ALLOY",
                "VAAL_ARMOURERS_INFUSER",
                "VAAL_BLACKSMITHS_INFUSER",
                "VAAL_ARCANISTS_INFUSER",
                "VAAL_CATALYSING_INFUSER")
            .contains(c.path("id").asText())) ((ArrayNode) old.get("currencies")).add(c.deepCopy());
      for (var o : active.get("omens"))
        if (Set.of("SANCTIFICATION", "LIGHT").contains(o.path("key").asText()))
          ((ArrayNode) old.get("omens")).add(o.deepCopy());
    }
    return old;
  }

  private WorkbenchDefinitions read(JsonNode data) throws IOException {
    return WorkbenchDefinitionsLoader.read(new ByteArrayInputStream(M.writeValueAsBytes(data)));
  }

  @Test
  void everyEnumGetterNullExceptionAndTargetOrderMatchesThePriorRuntimeOracle() throws Exception {
    assertEquals(
        "8d050b94aeb67a475c24eb767a0700f1c6441d169d6d697c290013cfc5b15d93",
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(fixture())));
    var expected = read(data());
    var actual = WorkbenchDefinitionsLoader.initialize();
    assertEquals(expected.document(), actual.document());
    assertEquals(172, actual.document().currencies().size());
    assertEquals(20, actual.document().omens().size());
    for (var row : expected.document().currencies()) {
      var c = row.id();
      assertEquals(row.baseAction(), c.baseAction());
      assertEquals(row.minimumModifierLevel(), c.minimumModifierLevel());
      assertEquals(row.fixedModifierId(), c.fixedModifierId());
      assertEquals(row.essenceModifierIds(), c.essenceModifierIds());
      assertEquals(row.essenceChoiceSource(), c.essenceChoiceSource());
      assertEquals(row.replacementModifiers(), c.replacementModifiers());
      assertEquals(
          c.isAlloy() || c.isLiquid() ? List.of() : row.replacementModifiers(),
          c.replacementEssenceModifiers());
      if (row.replacementEssenceSource() == null)
        assertThrows(IllegalArgumentException.class, c::replacementEssenceSource);
      else assertEquals(row.replacementEssenceSource(), c.replacementEssenceSource());
      if (row.replacementSource() == null)
        assertThrows(IllegalArgumentException.class, c::replacementSource);
      else assertEquals(row.replacementSource(), c.replacementSource());
    }
    for (var row : expected.document().omens()) {
      var o = row.key();
      assertEquals(row.id(), o.id());
      assertEquals(row.trigger(), o.trigger());
      assertEquals(row.affix(), o.affix());
      assertEquals(row.supportsTieredCurrency(), o.supportsTieredCurrency());
      assertSame(o, WorkbenchOmen.fromId(row.id()));
    }
    assertThrows(UnsupportedOperationException.class, () -> actual.document().currencies().clear());
    assertThrows(
        UnsupportedOperationException.class,
        () -> WorkbenchCurrency.ESSENCE_INFINITE.essenceModifierIds().clear());
  }

  @Test
  void missingDuplicateAndReorderedIdentitiesAreRejected() throws Exception {
    for (String field : List.of("currencies", "omens")) {
      var missing = data();
      ((ArrayNode) missing.get(field)).remove(0);
      assertThrows(IllegalArgumentException.class, () -> read(missing));
      var duplicate = data();
      ((ArrayNode) duplicate.get(field)).add(duplicate.get(field).get(0).deepCopy());
      assertThrows(IllegalArgumentException.class, () -> read(duplicate));
      var reordered = data();
      var values = (ArrayNode) reordered.get(field);
      var first = values.remove(0);
      values.add(first);
      assertThrows(IllegalArgumentException.class, () -> read(reordered));
    }
  }

  @Test
  void unknownFieldsCoercionAndUnimplementedApplicabilityAreRejected() throws Exception {
    var unknown = data();
    ((ObjectNode) unknown.get("currencies").get(0)).put("minimumModifierLevell", 0);
    assertThrows(IOException.class, () -> read(unknown));
    var fraction = data();
    fraction.put("schemaVersion", 1.5);
    assertThrows(IOException.class, () -> read(fraction));
    var ordinal = data();
    ((ObjectNode) ordinal.get("currencies").get(0)).put("baseAction", 0);
    assertThrows(IOException.class, () -> read(ordinal));
    var unknownTrigger = data();
    ((ObjectNode) unknownTrigger.get("omens").get(0)).put("trigger", "NOT_IMPLEMENTED");
    assertThrows(IOException.class, () -> read(unknownTrigger));
    var unsupported = data();
    ((ObjectNode) unsupported.get("omens").get(0)).put("supportsTieredCurrency", true);
    assertThrows(IllegalArgumentException.class, () -> read(unsupported));
    var wrongOperation = data();
    ((ObjectNode) wrongOperation.get("currencies").get(0)).put("baseAction", "EXALTED");
    assertThrows(IllegalArgumentException.class, () -> read(wrongOperation));
  }

  @Test
  void knownButUnimplementedOmenTriggerCombinationsFailClosed() throws Exception {
    var baseline = data();
    for (int i = 0; i < baseline.get("omens").size(); i++) {
      for (String trigger :
          List.of(
              "ALCHEMY", "REGAL", "ANNULMENT", "EXALTED", "CHAOS", "DIVINE", "ESSENCE_HYSTERIA")) {
        if (baseline.get("omens").get(i).get("trigger").asText().equals(trigger)) continue;
        var changed = baseline.deepCopy();
        ((ObjectNode) changed.get("omens").get(i)).put("trigger", trigger);
        assertThrows(IllegalArgumentException.class, () -> read(changed));
      }
    }
    // Review reproducer: Greater Annulment must never match Divine and be consumed without an
    // effect.
    var changed = data();
    for (var omen : changed.get("omens"))
      if (omen.get("key").asText().equals("GREATER_ANNULMENT"))
        ((ObjectNode) omen).put("trigger", "DIVINE");
    assertThrows(IllegalArgumentException.class, () -> read(changed));
  }

  @Test
  void unknownTargetsAndWrongTargetLayersFailBeforeBootstrap() throws Exception {
    var known = new HashMap<>(WorkbenchDefinitionsLoader.readTargets());
    var bad = data();
    var row = (ObjectNode) bad.get("currencies").get(56);
    assertEquals("LESSER_ESSENCE_COMMAND", row.get("id").asText());
    row.put("fixedModifierId", "missing:target");
    row.putArray("essenceModifierIds").add("missing:target");
    assertThrows(IllegalArgumentException.class, () -> read(bad).validateTargets(known));
    var ordinary = known.get("rattling-sceptre:prefix:agitative").getFirst();
    var changed = (ObjectNode) M.valueToTree(ordinary);
    changed.put("layer", "IMPLICIT");
    changed.put("affixType", "NONE");
    changed.put("tier", 0);
    changed.put("weight", 0);
    known.put(ordinary.id(), List.of(M.treeToValue(changed, ModifierDefinition.class)));
    assertThrows(IllegalArgumentException.class, () -> read(data()).validateTargets(known));
  }

  /** 각 번들이 기존 행동 순서를 보존하면서 불변 목록을 직접 보유하는지 검사한다. */
  @Test
  void preparesOrderedCurrencyListsOncePerBundle() throws Exception {
    var active = WorkbenchDefinitionsLoader.initialize();
    var separatelyLoaded = WorkbenchDefinitionsLoader.load();
    assertSame(active.currencyOrder(), WorkbenchDefinitionsLoader.initialize().currencyOrder());
    assertNotSame(active.currencyOrder(), separatelyLoaded.currencyOrder());
    assertEquals(List.of(WorkbenchCurrency.values()), active.currencyOrder());
    assertEquals(
        List.of(
            WorkbenchCurrency.ARMOURERS_SCRAP,
            WorkbenchCurrency.BLACKSMITHS_WHETSTONE,
            WorkbenchCurrency.ARCANISTS_ETCHER),
        active.equipmentQualityCurrencies());
    assertEquals(
        Arrays.stream(WorkbenchCurrency.values())
            .filter(action -> action.catalystType() != null && !action.refinedCatalyst())
            .toList(),
        active.ordinaryCatalysts());
    assertNotSame(active.ordinaryCatalysts(), separatelyLoaded.ordinaryCatalysts());
    assertThrows(UnsupportedOperationException.class, () -> active.catalysts().clear());
  }

  @Test
  void dataOnlyLevelEditsAreTypedButCannotReplaceTheActiveBundleInPlace() throws Exception {
    var updated = data();
    for (var c : updated.get("currencies"))
      if (c.get("id").asText().equals("GREATER_TRANSMUTATION"))
        ((ObjectNode) c).put("minimumModifierLevel", 45);
    var definitions = read(updated);
    assertEquals(
        45, definitions.currency(WorkbenchCurrency.GREATER_TRANSMUTATION).minimumModifierLevel());
    assertThrows(IllegalStateException.class, () -> WorkbenchDefinitions.initialize(definitions));
    assertEquals(44, WorkbenchCurrency.GREATER_TRANSMUTATION.minimumModifierLevel());
  }
}
