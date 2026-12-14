package com.poe2craft.workbench.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.poe2craft.bootstrap.CatalogConfiguration;
import com.poe2craft.bootstrap.http.CraftingErrors;
import com.poe2craft.shared.crafting.application.CatalogCraftingService;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.StockyCraftingFixture;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.CatalystQuality;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemObservations;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.QualitySanctification;
import com.poe2craft.shared.item.SolarAmulet;
import com.poe2craft.shared.item.text.ItemTextService;
import com.poe2craft.shared.ruleset.api.RulesetBoundary;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Keep the real HTTP filters; mock only their external Redis dependency.
/**
 * 초기 아이템·일반 제작·훼손 제작·텍스트 편집 요청을 공통 제작 서비스에 전달한다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code mvc}: MVC검증기 ({@code MockMvc}).
 *   <li>{@code mapper}: 입력·출력 표현을 변환하는 구성요소 ({@code ObjectMapper}).
 *   <li>{@code catalog}: 이 인스턴스가 사용하는 검증된 카탈로그 ({@code ItemCatalog}).
 *   <li>{@code service}: 요청 처리를 위임하는 서비스 ({@code CatalogCraftingService}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code preparesTextOnceWithEquivalentMappingAndPreservesEditRules()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code hiddenAbyssSlotsAlsoReceivePoolUpdatesWithCurrency()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code optedInApplyIncludesPoolAndLegacyClientsKeepOriginalEnvelope()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code
 *       importedObservationsSurviveJsonRestorationAndManualCraftsWhileUnresolvedAugmentsStayOnHold()}:
 *       이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code rulesetBoundaryPreservesReadsAndRejectsOlderAndMismatchedClients()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code legacyHomogenisingWorksAcrossNineBasesAndPreservesUnmatchedOmen()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code typedQualityInspectionPreservesRollsAndRejectsLossyOrCoercedProperties()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code legacyJsonDefaultsToUnlockedAndFractureRoundTripsWithoutLosingLockedValues()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code registrySeparatesInventoryFromImplementedRulesAndPublishesTheLedger()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code applyReturnsConcreteRollsAndAssumptionsWithVersionedEvidence()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code mappingRetainsUnsupportedEvidenceAndOnlyEnablesValidatedSolarStates()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code rejectsUnsupportedPropertiesBeforeApplyAndAvailability(field)}:
 *       rejects·미지원·속성·변경전·적용·및·Availability 처리에서 {@code mapper.valueToTree}, {@code
 *       SolarAmulet.initial}을(를) 사용한다. 입력: {@code field}(필드). 사용하는 예외: {@code Exception}.
 *   <li>{@code rejectsUnknownModifierPropertiesButPreservesLegacyDerivedMetadata()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code ordinarySocketCountIsExplicitOnFreshBaseAndLegacyUnknownIsNotZero()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code numericSocketCountMustNotBeCoercedOrAcceptExceptionalState()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code importedEquipmentQualitySurvivesManualCurrencyAndJsonRestore()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
@org.springframework.test.context.bean.override.mockito.MockitoBean(
    types = org.springframework.data.redis.core.StringRedisTemplate.class)
@WebMvcTest({WorkbenchController.class, WorkbenchReferenceController.class})
@Import({
  CatalogConfiguration.class,
  CraftingErrors.class,
  ItemTextService.class,
  com.poe2craft.workbench.application.ModifierReferenceService.class
})
class WorkbenchControllerTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper mapper;
  @Autowired ItemCatalog catalog;
  @Autowired CatalogCraftingService service;

  @Test
  void preparesTextOnceWithEquivalentMappingAndPreservesEditRules() throws Exception {
    String text =
        "Item Class: Amulets\n"
            + "Rarity: Normal\n"
            + "Solar Amulet\n"
            + "--------\n"
            + "Item Level: 82\n"
            + "--------\n"
            + "+15 to Spirit (implicit)";
    var legacy =
        mapper.readTree(
            mvc.perform(
                    post("/api/v1/crafting/workbench/map-text")
                        .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("text", text))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    var prepared =
        mapper.readTree(
            mvc.perform(
                    post("/api/v1/crafting/workbench/prepare-text")
                        .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("text", text))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(prepared.required("compatibilityId").textValue())
        .isEqualTo(service.initial("solar", 82).compatibilityId());
    org.assertj.core.api.Assertions.assertThat(prepared.path("mapping")).isEqualTo(legacy);
    org.assertj.core.api.Assertions.assertThat(
            prepared.path("parsed").path("text").path("originalText").asText())
        .isEqualTo(text);
    var body = Map.of("text", text, "state", prepared.path("mapping").path("state"));
    var edit =
        mapper.readTree(
            mvc.perform(
                    post("/api/v1/crafting/workbench/edit-text")
                        .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(body)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    var combined =
        mapper.readTree(
            mvc.perform(
                    post("/api/v1/crafting/workbench/prepare-text")
                        .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(body)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    org.assertj.core.api.Assertions.assertThat(combined.path("mapping")).isEqualTo(edit);
    mvc.perform(
            post("/api/v1/crafting/workbench/prepare-text")
                .header("X-Crafting-Ruleset", "obsolete")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(body)))
        .andExpect(status().isUnprocessableEntity());
  }

  @Test
  void hiddenAbyssSlotsAlsoReceivePoolUpdatesWithCurrency() throws Exception {
    var root = SolarAmulet.initial(catalog);
    var rare =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            root.itemLevel(),
            ItemState.Rarity.RARE,
            root.implicits(),
            java.util.List.of(),
            java.util.Set.of());
    var abyss =
        com.poe2craft.shared.crafting.domain.AbyssCraftingState.from(
                rare, service.abyssCatalog(rare))
            .addUnrevealed(
                "hidden", ModifierDefinition.AffixType.PREFIX, service.abyssCatalog(rare));
    mvc.perform(
            post("/api/v1/crafting/workbench/abyss/currency")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .header("X-Modifier-Pool-Revision", "unknown")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(
                        Map.of(
                            "state",
                            abyss,
                            "action",
                            "EXALTED",
                            "activeOmens",
                            java.util.List.of()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(true))
        .andExpect(jsonPath("$.modifierPool.reset").value(true))
        .andExpect(jsonPath("$.modifierPool.entries").isNotEmpty());
  }

  /** 미공개 접두 하나뿐인 상태에서 화폐 목록과 실제 훼손 실행이 같은 방향·등급을 허용하는지 확인한다. */
  @Test
  void actionsListMatchesHiddenWhittlingExecutionAndConcreteApplyKeepsItsInputContract()
      throws Exception {
    var root = SolarAmulet.initial(catalog);
    var rare =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            root.implicits(),
            java.util.List.of(),
            java.util.Set.of());
    var abyssCatalog = service.abyssCatalog(rare);
    var abyss =
        com.poe2craft.shared.crafting.domain.AbyssCraftingState.from(rare, abyssCatalog)
            .addUnrevealed("hidden", ModifierDefinition.AffixType.PREFIX, abyssCatalog);
    String dormant = WorkbenchOmen.BLESSED.id();
    for (boolean prefix : java.util.List.of(true, false)) {
      var side = prefix ? "Omen_of_Sinistral_Erasure" : "Omen_of_Dextral_Erasure";
      var omens = java.util.List.of("Omen_of_Whittling", side, dormant);
      mvc.perform(
              post("/api/v1/crafting/workbench/actions")
                  .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      mapper.writeValueAsBytes(
                          Map.of("state", abyss.storedItem(), "activeOmens", omens))))
          .andExpect(status().isOk())
          .andExpect(
              jsonPath(
                  "$[?(@.action == 'CHAOS')].available", org.hamcrest.Matchers.contains(prefix)))
          .andExpect(
              jsonPath(
                  "$[?(@.action == 'GREATER_CHAOS')].available",
                  org.hamcrest.Matchers.contains(prefix)))
          .andExpect(
              jsonPath(
                  "$[?(@.action == 'PERFECT_CHAOS')].available",
                  org.hamcrest.Matchers.contains(prefix)));
      var execution =
          mvc.perform(
                  post("/api/v1/crafting/workbench/abyss/currency")
                      .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(
                          mapper.writeValueAsBytes(
                              Map.of("state", abyss, "action", "CHAOS", "activeOmens", omens))))
              .andExpect(status().isOk())
              .andExpect(jsonPath("$.applied").value(prefix));
      if (prefix) {
        execution
            .andExpect(jsonPath("$.state.slots[0].modifier.modifierId").isNotEmpty())
            .andExpect(
                jsonPath(
                    "$.consumedOmens",
                    org.hamcrest.Matchers.containsInAnyOrder(side, "Omen_of_Whittling")))
            .andExpect(jsonPath("$.remainingOmens", org.hamcrest.Matchers.contains(dormant)));
      } else {
        execution
            .andExpect(jsonPath("$.state.slots[0].desecrated").value(true))
            .andExpect(jsonPath("$.consumedOmens").isEmpty());
      }
    }
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(
                        Map.of(
                            "state",
                            abyss.storedItem(),
                            "action",
                            "CHAOS",
                            "activeOmens",
                            java.util.List.of("Omen_of_Whittling")))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_ITEM_PROPERTIES"));
  }

  /** 슬롯 ID 충돌과 미확인 증강물이 있는 아이템도 절사 활성 여부와 무관하게 화폐별 판정을 반환한다. */
  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void listsCurrenciesAfterImportWithReservedSlotName(boolean unresolvedCraftingEffect)
      throws Exception {
    var root = SolarAmulet.initial(catalog);
    var known = new ModifierInstance("amulet:prefix:hale", Map.of("base_maximum_life", 10L));
    var slotId = unresolvedCraftingEffect ? "hidden" : "explicit-0";
    var rare =
        new ItemState(
                root.snapshotId(),
                root.baseItemId(),
                82,
                ItemState.Rarity.RARE,
                root.implicits(),
                List.of(known),
                Set.of())
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot(
                        slotId, ModifierDefinition.AffixType.SUFFIX, null, 40)));
    if (unresolvedCraftingEffect)
      rare =
          rare.withObservations(
              new ItemObservations(null, List.of("Unknown installed modifier effect"), List.of()));
    com.fasterxml.jackson.databind.JsonNode previous = null;
    for (boolean whittling : List.of(false, true)) {
      var omens =
          whittling
              ? Set.of(WorkbenchOmen.SANCTIFICATION.id(), WorkbenchOmen.WHITTLING.id())
              : Set.of(WorkbenchOmen.SANCTIFICATION.id());
      var response =
          mvc.perform(
                  post("/api/v1/crafting/workbench/actions")
                      .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(
                          mapper.writeValueAsBytes(Map.of("state", rare, "activeOmens", omens))))
              .andExpect(status().isOk())
              .andExpect(
                  jsonPath(
                      "$[?(@.action == 'DIVINE')].available",
                      org.hamcrest.Matchers.contains(true)));
      for (var chaos : List.of("CHAOS", "GREATER_CHAOS", "PERFECT_CHAOS")) {
        var path = "$[?(@.action == '" + chaos + "')]";
        response.andExpect(
            jsonPath(
                path + ".available", org.hamcrest.Matchers.contains(!unresolvedCraftingEffect)));
        if (unresolvedCraftingEffect)
          response.andExpect(
              jsonPath(
                  path + ".reason",
                  org.hamcrest.Matchers.contains(
                      org.hamcrest.Matchers.containsString("Installed Augment effects"))));
      }
      var current = mapper.readTree(response.andReturn().getResponse().getContentAsByteArray());
      if (whittling && unresolvedCraftingEffect)
        org.assertj.core.api.Assertions.assertThat(current).isEqualTo(previous);
      previous = current;
    }
  }

  /** 미확인 증강물과 실제 접미 예약 슬롯이 있는 희귀 목걸이의 브라우저 작업대 상태를 구성한다. */
  private AbyssCraftingState unresolvedSanctificationInput(boolean pendingOffer) {
    return unresolvedSanctificationInput(pendingOffer, "amulet:prefix:rotund");
  }

  private AbyssCraftingState unresolvedSanctificationInput(boolean pendingOffer, String lifeId) {
    var root = SolarAmulet.initial(catalog);
    var clean =
        new ItemState(
                root.snapshotId(),
                root.baseItemId(),
                82,
                ItemState.Rarity.RARE,
                root.implicits(),
                List.of(
                    new ModifierInstance(lifeId, Map.of("base_maximum_life", 85L)),
                    new ModifierInstance(
                        "amulet:suffix:of-the-brute", Map.of("additional_strength", 6L), true)),
                Set.of(),
                null,
                new CatalystQuality(CatalystQuality.Type.FLESH, 30))
            .withQualityInfused(true)
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot(
                        "explicit-0",
                        ModifierDefinition.AffixType.SUFFIX,
                        null,
                        40,
                        pendingOffer ? null : "ALTERED")));
    var abyssCatalog = service.abyssCatalog(clean);
    var state = AbyssCraftingState.from(clean, abyssCatalog);
    if (pendingOffer) {
      var candidates =
          state.eligibleRevealIds("explicit-0", abyssCatalog).stream()
              .limit(3)
              .map(
                  id -> {
                    var values = new java.util.HashMap<String, Long>();
                    abyssCatalog
                        .find(id)
                        .orElseThrow()
                        .stats()
                        .forEach(stat -> values.put(stat.id(), stat.min()));
                    return new ModifierInstance(id, values);
                  })
              .toList();
      state = state.observe("explicit-0", candidates, abyssCatalog);
    }
    var observations =
        new ItemObservations(null, List.of("Unknown installed modifier effect"), List.of());
    return new AbyssCraftingState(
        state.item().withObservations(observations), state.slots(), state.offer());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "fortified-hammer,Serles_Triumph",
    "massive,Kolrs_Hunt"
  })
  void installReturnsTheKeyUsedToContinueEachFrame(String base, String augment) throws Exception {
    var initial = service.initial(base, 82);
    var before = (ObjectNode) mapper.valueToTree(initial.state());
    before.remove("modifierIds");
    before.putArray("explicits");
    before.put("rarity", "RARE");
    before.put("augmentSockets", 1);
    var installed =
        successBody(
            workbenchPost(
                "augments/install", Map.of("state", before, "slotIndex", 0, "augmentId", augment)));
    var key = installed.required("compatibilityId").textValue();
    assertThat(key).isNotBlank().isNotEqualTo(initial.compatibilityId());
    for (var frame :
        List.of(
            Map.of("state", before, "compatibilityId", initial.compatibilityId()),
            Map.of("state", installed.required("state"), "compatibilityId", key))) {
      assertThat(
              successBody(workbenchPost("session-compatibility", frame))
                  .required("sameRules")
                  .booleanValue())
          .isTrue();
    }
  }

  @Test
  void installsAConfirmedRuneOnAnImportedWandAndPreservesTheVerifiedSkill() throws Exception {
    var mapping =
        successBody(
            workbenchPost(
                "map-text",
                Map.of(
                    "text",
                    """
                    Item Class: Wands
                    Rarity: Rare
                    Imported Wand
                    Dueling Wand
                    --------
                    Item Level: 82
                    Quality: +0%
                    --------
                    Sockets: S
                    --------
                    Grants Skill: Spellslinger
                    """)));
    assertThat(mapping.required("mapped").asBoolean()).isTrue();
    var state = (ObjectNode) mapping.required("state");
    var request = Map.of("state", state, "slotIndex", 0, "augmentId", "Lesser_Storm_Rune");
    var installed = successBody(workbenchPost("augments/install", request)).required("state");
    assertThat(installed.required("observations")).isEqualTo(state.required("observations"));
    assertThat(installed.required("observations").at("/grantedSkills/0/name").asText())
        .isEqualTo("Spellslinger");
    assertThat(installed.at("/installedAugments/0/augmentId").asText())
        .isEqualTo("Lesser_Storm_Rune");
    assertThat(installed.at("/installedAugments/0/slotIndex").asInt()).isZero();
    assertThat(installed.required("equipmentQuality").asInt()).isZero();

    var observations = (ObjectNode) state.required("observations");
    observations.put("socketCount", 1);
    workbenchPost("augments/install", request).andExpect(status().isUnprocessableEntity());
    observations.putNull("socketCount");
    observations.withArray("augmentEffects").add("An unidentified Rune effect");
    workbenchPost("augments/install", request).andExpect(status().isUnprocessableEntity());
  }

  @Test
  void mapsAnEditedStartingWandWithItsRuneAndExplicitZeroQuality() throws Exception {
    var mapping =
        successBody(
            workbenchPost(
                "map-text",
                Map.of(
                    "text",
                    """
                    Item Class: Wands
                    Rarity: Rare
                    Crafting Preview
                    Dueling Wand
                    --------
                    Item Level: 84
                    Quality: +0%
                    --------
                    Sockets: S
                    --------
                    Gain 12% of Damage as Extra Lightning Damage (rune)
                    --------
                    Grants Skill: Spellslinger
                    --------
                    """)));
    assertThat(mapping.required("mapped").asBoolean()).isTrue();
    var state = mapping.required("state");
    assertThat(state.required("itemLevel").asInt()).isEqualTo(84);
    assertThat(state.required("augmentSockets").asInt()).isEqualTo(1);
    assertThat(state.required("equipmentQuality").isIntegralNumber()).isTrue();
    assertThat(state.required("equipmentQuality").asInt()).isZero();
    var installed = state.required("installedAugments");
    assertThat(installed.size()).isEqualTo(1);
    assertThat(installed.at("/0/augmentId").asText()).isEqualTo("Lesser_Storm_Rune");
    assertThat(installed.required(0).required("slotIndex").asInt()).isZero();
    assertThat(state.at("/observations/grantedSkills/0/name").asText()).isEqualTo("Spellslinger");
  }

  @Test
  void keepsKnownRuneIdsAndSlotsWhenEditedTextOnlyIdentifiesTheEffects() throws Exception {
    String wand =
        """
        Item Class: Wands
        Rarity: Rare
        Imported Wand
        Dueling Wand
        --------
        Item Level: 82
        Quality: +0%
        --------
        Sockets: S S
        --------
        Grants Skill: Spellslinger
        --------
        """;
    var imported = successBody(workbenchPost("map-text", Map.of("text", wand))).required("state");
    String edited = wand.replace("Item Level: 82", "Item Level: 83");
    String totalEffect = "Gain 30% of Damage as Extra Lightning Damage (rune)";
    var ambiguous = successBody(workbenchPost("map-text", Map.of("text", edited + totalEffect)));
    assertThat(ambiguous.at("/state/installedAugments").isEmpty()).isTrue();
    assertThat(ambiguous.at("/state/observations/augmentEffects/0").asText())
        .isEqualTo(totalEffect);
    for (var augments :
        List.of(
            List.of(
                new ItemState.InstalledAugment(0, "Perfect_Storm_Rune"),
                new ItemState.InstalledAugment(1, "Lesser_Storm_Rune")),
            List.of(
                new ItemState.InstalledAugment(0, "Storm_Rune"),
                new ItemState.InstalledAugment(1, "Greater_Storm_Rune")),
            List.of(new ItemState.InstalledAugment(1, "Lesser_Storm_Rune")))) {
      var before = imported.deepCopy();
      ((ObjectNode) before).set("installedAugments", mapper.valueToTree(augments));
      String effect = augments.size() == 1 ? totalEffect.replace("30%", "12%") : totalEffect;
      var body = Map.of("text", edited + effect, "state", before);
      var result = successBody(workbenchPost("edit-text", body));
      assertThat(result.required("issues").isEmpty()).isTrue();
      var state = result.required("state");
      assertThat(state.required("itemLevel").asInt()).isEqualTo(83);
      assertThat(state.required("equipmentQuality").asInt()).isZero();
      assertThat(state.required("installedAugments"))
          .isEqualTo(before.required("installedAugments"));
      assertThat(state.required("observations")).isEqualTo(before.required("observations"));
      assertThat(successBody(workbenchPost("prepare-text", body)).required("mapping"))
          .isEqualTo(result);
      workbenchPost("edit-text", Map.of("text", edited, "state", before))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.mapped").value(false))
          .andExpect(
              jsonPath("$.issues[0].message")
                  .value(org.hamcrest.Matchers.containsString("Socket and Rune lines")));
    }
  }

  @Test
  void rechecksRuneHeaderEffectsAgainstActualInstalledRunes() throws Exception {
    String wand =
        """
        Item Class: Wands
        Rarity: Rare
        Imported Wand
        Dueling Wand
        --------
        Item Level: 82
        --------
        Sockets: S S
        """;
    var state = successBody(workbenchPost("map-text", Map.of("text", wand))).required("state");
    int slot = 0;
    for (String augment : List.of("Perfect_Robust_Rune", "Lesser_Desert_Rune")) {
      state =
          successBody(
                  workbenchPost(
                      "augments/install",
                      Map.of("state", state, "slotIndex", slot++, "augmentId", augment)))
              .required("state");
    }
    String updated =
        wand.replace("Item Level: 82", "Item Level: 84")
            + "--------\n"
            + "{ Rune Modifier }\n"
            + "+15 to Strength\n"
            + "Gain 12% of Damage as Extra Fire Damage\n";
    var result = successBody(workbenchPost("edit-text", Map.of("text", updated, "state", state)));
    assertThat(result.required("issues").isEmpty()).isTrue();
    assertThat(result.at("/state/itemLevel").asInt()).isEqualTo(84);
    assertThat(result.at("/state/installedAugments"))
        .isEqualTo(state.required("installedAugments"));

    for (String unverified : List.of(updated.replace("12%", "6%"), updated + "+100 to Armour\n")) {
      workbenchPost("edit-text", Map.of("text", unverified, "state", state))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.mapped").value(false));
    }
  }

  @Test
  void rechecksInstalledRuneAndUnidentifiedEffectUnderTheSameHeader() throws Exception {
    String unidentified = "4% increased Damage while stationary";
    String mace =
        """
        Item Class: One Hand Maces
        Rarity: Rare
        Imported Mace
        Fortified Hammer
        --------
        Item Level: 82
        --------
        Sockets: S S
        --------
        25% chance for Slam Skills to create Jagged Ground (implicit)
        --------
        { Rune Modifier }
        Maximum Quality is 40%
        """
            + unidentified;
    var state = successBody(workbenchPost("map-text", Map.of("text", mace))).required("state");
    assertThat(state.at("/installedAugments/0/augmentId").asText())
        .isEqualTo("Legacy_of_Serles_Grit");
    assertThat(state.at("/observations/augmentEffects/0").asText())
        .isEqualTo("{ Rune Modifier }\n" + unidentified);

    String updated = mace.replace("Item Level: 82", "Item Level: 84");
    var result = successBody(workbenchPost("edit-text", Map.of("text", updated, "state", state)));
    assertThat(result.at("/state/itemLevel").asInt()).isEqualTo(84);
    assertThat(result.at("/state/installedAugments"))
        .isEqualTo(state.required("installedAugments"));
    assertThat(result.at("/state/observations")).isEqualTo(state.required("observations"));

    for (String unverified :
        List.of(updated.replace("40%", "39%"), updated.replace(unidentified, ""))) {
      workbenchPost("edit-text", Map.of("text", unverified, "state", state))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.mapped").value(false));
    }
  }

  @Test
  void rechecksScaledUnidentifiedEffectsWithoutChangingTheirImportedStrength() throws Exception {
    String gloves =
        """
        Item Class: Gloves
        Rarity: Rare
        Imported Gloves
        Stocky Mitts
        --------
        Item Level: 82
        --------
        Sockets: S S
        --------
        { Rune Modifier }
        Can have 1 additional Crafted Modifiers
        4% increased Damage while stationary
        """;
    var original = successBody(workbenchPost("map-text", Map.of("text", gloves))).required("state");
    assertThat(original.at("/installedAugments/0/augmentId").asText())
        .isEqualTo("Astrids_Creativity");
    String scaledText =
        gloves.replace("4% increased Damage", "6% increased Damage")
            + "--------\n60% increased effect of Socketed Augment Items";
    var scaled =
        (ObjectNode)
            successBody(workbenchPost("map-text", Map.of("text", scaledText))).required("state");
    scaled.set("observations", original.required("observations"));

    String edited = scaledText.replace("Item Level: 82", "Item Level: 83");
    var result = successBody(workbenchPost("edit-text", Map.of("text", edited, "state", scaled)));
    assertThat(result.at("/state/itemLevel").asInt()).isEqualTo(83);
    assertThat(result.at("/state/observations")).isEqualTo(original.required("observations"));
    assertThat(result.at("/state/installedAugments"))
        .isEqualTo(original.required("installedAugments"));

    workbenchPost(
            "edit-text",
            Map.of(
                "text",
                edited.replace("6% increased Damage", "4% increased Damage"),
                "state",
                scaled))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mapped").value(false));
  }

  @Test
  void importsAndRechecksLifesprigManaThresholdWithoutAddingSeparateLines() throws Exception {
    String threshold = "After spending 200 Mana your next plant skill will be Overgrown";
    String halfThreshold = threshold.replace("200", "100");
    String text =
        """
        Item Class: Wands
        Rarity: Rare
        Imported Wand
        Dueling Wand
        --------
        Item Level: 82
        --------
        Sockets: S S
        --------
        { Rune Modifier }
        """
            + threshold;
    var known = successBody(workbenchPost("map-text", Map.of("text", text))).required("state");
    assertThat(known.at("/installedAugments/0/augmentId").asText())
        .isEqualTo("Legacy_of_Lifesprig");

    String edited = text.replace("Item Level: 82", "Item Level: 83");
    var validated = successBody(workbenchPost("edit-text", Map.of("text", edited, "state", known)));
    assertThat(validated.at("/state/installedAugments"))
        .isEqualTo(known.required("installedAugments"));
    assertThat(validated.at("/state/itemLevel").asInt()).isEqualTo(83);

    String split = edited.replace(threshold, halfThreshold + "\n" + halfThreshold);
    var unresolved =
        successBody(workbenchPost("map-text", Map.of("text", split))).required("state");
    assertThat(unresolved.path("installedAugments").isEmpty()).isTrue();
    var observations = unresolved.at("/observations/augmentEffects");
    assertThat(observations)
        .hasSize(2)
        .allSatisfy(
            line -> assertThat(line.asText()).isEqualTo("{ Rune Modifier }\n" + halfThreshold));
    workbenchPost("edit-text", Map.of("text", split, "state", known))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mapped").value(false))
        .andExpect(
            jsonPath("$.issues[0].message")
                .value(org.hamcrest.Matchers.containsString("Socket and Rune lines")));
  }

  @Test
  void importsRetiredWandBleedAndKeepsItsRollAndRevealSlotWhenEditingLevel() throws Exception {
    String wand =
        """
        Item Class: Wands
        Rarity: Rare
        Imported Wand
        Dueling Wand
        --------
        Item Level: 82
        Quality: +0%
        --------
        { Desecrated Prefix Modifier "Ulaman's" (Minimum Modifier Level: 40) (Reveal Pool: ULAMAN) }
        30% increased Magnitude of Bleeding you inflict (desecrated)
        """;
    var imported = successBody(workbenchPost("map-text", Map.of("text", wand))).required("state");
    String retired = "reveal:AbyssModWandUlamanPrefixBleedMagnitude";
    assertThat(imported.at("/explicits/0/modifierId").asText()).isEqualTo(retired);
    assertThat(imported.at("/explicits/0/values/display_reveal_value_0").asInt()).isEqualTo(30);
    assertThat(imported.at("/desecrated/0/minimumModifierLevel").asInt()).isEqualTo(40);
    assertThat(imported.at("/desecrated/0/revealPool").asText()).isEqualTo("ULAMAN");
    String edited =
        wand.replace("Item Level: 82", "Item Level: 83").replaceAll("(?m)^\\{.*}\\n", "");
    var result = successBody(workbenchPost("edit-text", Map.of("text", edited, "state", imported)));
    assertThat(result.required("issues").isEmpty()).isTrue();
    var state = result.required("state");
    assertThat(state.required("itemLevel").asInt()).isEqualTo(83);
    assertThat(state.required("explicits")).isEqualTo(imported.required("explicits"));
    assertThat(state.required("desecrated")).isEqualTo(imported.required("desecrated"));
  }

  @Test
  void rechecksBothRollsOfOneDesecratedWandModifierAndProtectsHiddenSlotMarkers() throws Exception {
    String wand =
        """
        Item Class: Wands
        Rarity: Rare
        Crafting Preview
        Dueling Wand
        --------
        Item Level: 82
        --------
        { Desecrated Prefix Modifier "Amanamu's" (Minimum Modifier Level: 40) (Reveal Pool: AMANAMU) }
        56% increased Spell Damage (desecrated)
        Minions deal 63% increased Damage (desecrated)
        --------
        Desecrated Prefix (Minimum Modifier Level: 40) (Reveal Pool: ULAMAN)
        """;
    var imported = successBody(workbenchPost("map-text", Map.of("text", wand))).required("state");
    assertThat(imported.required("explicits").size()).isEqualTo(1);
    assertThat(imported.at("/explicits/0/modifierId").asText())
        .isEqualTo("reveal:AbyssModWandAmanamuPrefixHybridSpellAndMinionDamage");
    assertThat(imported.at("/explicits/0/values/display_reveal_value_0").asInt()).isEqualTo(56);
    assertThat(imported.at("/explicits/0/values/display_reveal_value_1").asInt()).isEqualTo(63);
    var empty = (ObjectNode) imported.deepCopy();
    empty.putArray("explicits");
    empty.putArray("desecrated");
    var replacement =
        successBody(workbenchPost("prepare-text", Map.of("text", wand, "state", empty)));
    assertThat(replacement.at("/mapping/state")).isEqualTo(imported);
    String edited = wand.replace("Item Level: 82", "Item Level: 83");
    var result = successBody(workbenchPost("edit-text", Map.of("text", edited, "state", imported)));
    assertThat(result.required("issues").isEmpty()).isTrue();
    var state = result.required("state");
    assertThat(state.required("itemLevel").asInt()).isEqualTo(83);
    assertThat(state.required("explicits")).isEqualTo(imported.required("explicits"));
    assertThat(state.required("desecrated")).isEqualTo(imported.required("desecrated"));
    for (String changed :
        List.of(
            edited.replace("\nDesecrated Prefix (", "\nDesecrated Suffix ("),
            edited.replaceAll("(?m)^Desecrated Prefix .*\\n", ""),
            edited.replace("(Reveal Pool: ULAMAN)", "(Reveal Pool: AMANAMU)"),
            edited.replace(" (Reveal Pool: ULAMAN)", ""),
            edited.replace(
                "Desecrated Prefix (Minimum Modifier Level: 40)", "Desecrated Prefix"))) {
      for (String endpoint : List.of("edit-text", "prepare-text")) {
        var rejected =
            successBody(workbenchPost(endpoint, Map.of("text", changed, "state", imported)));
        if (endpoint.equals("prepare-text")) rejected = rejected.required("mapping");
        assertThat(rejected.required("mapped").asBoolean()).isFalse();
        assertThat(rejected.at("/issues/0/message").asText()).contains("Desecrated slot markers");
      }
    }
    var unsupportedLevel =
        edited.replace(
            "Desecrated Prefix (Minimum Modifier Level: 40)",
            "Desecrated Prefix (Minimum Modifier Level: 41)");
    workbenchPost("edit-text", Map.of("text", unsupportedLevel, "state", imported))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mapped").value(false));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "stalking-belt,2,Soul_Core_of_Xopec",
    "grasping-ring,1,Soul_Core_of_Puhuarte"
  })
  void applyAndAugmentInstallationRequireTheBaseSocketCount(
      String base, int initialSockets, String augment) throws Exception {
    var initial = service.initial(base, 82);
    var state = (ObjectNode) mapper.valueToTree(initial.state());
    state.remove("modifierIds");
    state.putArray("explicits");
    for (int count = 0; count < initialSockets; count++) {
      state.put("augmentSockets", count);
      workbenchPost("apply", Map.of("state", state, "action", "ARTIFICER"))
          .andExpect(status().isUnprocessableEntity());
      workbenchPost(
              "augments/install", Map.of("state", state, "slotIndex", 0, "augmentId", augment))
          .andExpect(status().isUnprocessableEntity());
    }
    state.put("augmentSockets", initialSockets);
    workbenchPost("apply", Map.of("state", state, "action", "ARTIFICER"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(false));
    workbenchPost(
            "augments/install",
            Map.of("state", state, "slotIndex", initialSockets - 1, "augmentId", augment))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state.augmentSockets").value(initialSockets))
        .andExpect(jsonPath("$.state.installedAugments[0].slotIndex").value(initialSockets - 1));
  }

  /** 실제 규칙 헤더와 운영 JSON 직렬화를 사용하는 작업대 POST 요청이다. */
  private ResultActions workbenchPost(String endpoint, Map<String, ?> body) throws Exception {
    return mvc.perform(
        post("/api/v1/crafting/workbench/" + endpoint)
            .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
            .contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsBytes(body)));
  }

  private JsonNode successBody(ResultActions response) throws Exception {
    return mapper.readTree(
        response.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
  }

  /** 미확인 증강물과 미공개 슬롯이 있는 같은 아이템에서 신성화의 가용성·적용·품질 표시·복원을 확인한다. */
  @Test
  void sanctificationAvailabilityMatchesAbyssExecutionWithUnresolvedAugments() throws Exception {
    var state = unresolvedSanctificationInput(false, "ordinary:1.0:amulets:IncreasedLife6");
    String sanctify = WorkbenchOmen.SANCTIFICATION.id();
    String dormant = WorkbenchOmen.WHITTLING.id();
    JsonNode input = mapper.readTree(mapper.writeValueAsBytes(state));
    for (var omens :
        List.of(
            List.<String>of(), List.of(dormant), List.of(sanctify), List.of(dormant, sanctify))) {
      boolean enabled = omens.contains(sanctify);
      workbenchPost("actions", Map.of("state", state.storedItem(), "activeOmens", omens))
          .andExpect(status().isOk())
          .andExpect(
              jsonPath(
                  "$[?(@.action == 'DIVINE')].available", org.hamcrest.Matchers.contains(enabled)))
          .andExpect(
              jsonPath(
                  "$[?(@.action == 'CHAOS')].available", org.hamcrest.Matchers.contains(false)));
      var execution =
          mvc.perform(
              post("/api/v1/crafting/workbench/abyss/currency")
                  .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                  .header("X-Modifier-Pool-Revision", "unknown")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      mapper.writeValueAsBytes(
                          Map.of("state", input, "action", "DIVINE", "activeOmens", omens))));
      if (!enabled) {
        execution.andExpect(status().isUnprocessableEntity());
        continue;
      }
      var result = successBody(execution);
      assertThat(result.required("applied").booleanValue()).isTrue();
      assertThat(result.required("consumedOmens"))
          .isEqualTo(mapper.createArrayNode().add(sanctify));
      assertThat(result.required("remainingOmens"))
          .isEqualTo(
              mapper.valueToTree(omens.stream().filter(id -> !id.equals(sanctify)).toList()));
      var entries = result.requiredAt("/modifierPool/entries");
      assertThat(entries).isNotEmpty();
      assertThat(entries)
          .allSatisfy(
              entry -> {
                assertThat(entry.required("eligible").booleanValue()).isFalse();
                assertThat(entry.required("reasons"))
                    .isEqualTo(mapper.createArrayNode().add("STATE_RESTRICTION"));
              });
      var after = result.required("state");
      var effects = after.requiredAt("/item/sanctification");
      // 축성 배율과 봉인만 추가된다. 미공개 슬롯·분열 옵션·증강 원문·기폭제 등은 입력 전체와 대조한다.
      ObjectNode expectedState = input.deepCopy();
      var expectedItem = (ObjectNode) expectedState.required("item");
      expectedItem.putArray("conditions").add("SANCTIFIED");
      expectedItem.set("sanctification", effects);
      assertThat(after).isEqualTo(expectedState);
      assertThat(effects.required("policy").asText()).isEqualTo(QualitySanctification.POLICY);
      assertThat(effects.required("implicits")).isEmpty();
      assertThat(effects.required("explicits").propertyStream().map(Map.Entry::getKey))
          .containsExactly("ordinary:1.0:amulets:IncreasedLife6");
      var percent =
          effects
              .requiredAt("/explicits/ordinary:1.0:amulets:IncreasedLife6/base_maximum_life")
              .intValue();
      assertThat(percent).isBetween(78, 122);
      assertThat(successBody(workbenchPost("abyss/validate", Map.of("state", after))))
          .isEqualTo(after);
      var stored = mapper.treeToValue(after, AbyssCraftingState.class).storedItem();
      assertThat(successBody(workbenchPost("abyss/import", Map.of("state", stored))))
          .isEqualTo(after);
      // 신성화 후 절삭한 뒤 기폭제 +30%를 적용하고 소수점 이하를 버린다. 저장된 생명력 85는 보존한다.
      long rounded = 85 * percent / 100;
      long expected = rounded * 130 / 100;
      workbenchPost("quality-display", Map.of("state", stored))
          .andExpect(status().isOk())
          .andExpect(
              jsonPath(
                  "$.modifiers[?(@.modifierId =="
                      + " 'ordinary:1.0:amulets:IncreasedLife6')].originalValues.base_maximum_life",
                  org.hamcrest.Matchers.contains(85)))
          .andExpect(
              jsonPath(
                  "$.modifiers[?(@.modifierId =="
                      + " 'ordinary:1.0:amulets:IncreasedLife6')].displayedValues.base_maximum_life",
                  org.hamcrest.Matchers.contains((int) expected)));
      workbenchPost(
              "abyss/currency", Map.of("state", input, "action", "CHAOS", "activeOmens", omens))
          .andExpect(status().isUnprocessableEntity());
      var repeated =
          successBody(
              workbenchPost(
                  "abyss/currency",
                  Map.of("state", after, "action", "DIVINE", "activeOmens", omens)));
      assertThat(repeated.required("applied").booleanValue()).isFalse();
      assertThat(repeated.required("reason").asText()).isEqualTo("ITEM_CONDITION");
      assertThat(repeated.required("remainingOmens"))
          .isEqualTo(mapper.valueToTree(omens.stream().sorted().toList()));
      assertThat(repeated.required("consumedOmens")).isEmpty();
      assertThat(repeated.required("state")).isEqualTo(after);
    }
    // 미확인 효과의 신성화는 허용해도, 마법 아이템의 훼손 슬롯은 구조상 유효하지 않다.
    ((ObjectNode) input.required("item")).put("rarity", "MAGIC");
    workbenchPost(
            "abyss/currency",
            Map.of("state", input, "action", "DIVINE", "activeOmens", List.of(sanctify)))
        .andExpect(status().isUnprocessableEntity());
  }

  /** 구버전 보관함 요청의 스냅샷과 규칙 키만 이전 값으로 바꿔 두 실제 API에 전달한다. */
  private ObjectNode legacyCheckpoint(AbyssCraftingState saved, boolean withAbyss)
      throws Exception {
    // Solar Amulet의 이전 카탈로그 스냅샷과 905cb49a 운영 시뮬레이터의 호환성 키.
    String snapshot = "poe2db-amulets-base-2026-09-29-a4f439852790";
    var request = mapper.createObjectNode();
    request.put(
        "compatibilityId",
        "item-rules-v2:df72a11f95979da3dcab53feae3a07715de3af57d2555d7cef3ac291e8e444aa");
    var flat = (ObjectNode) mapper.readTree(mapper.writeValueAsBytes(saved.storedItem()));
    flat.put("snapshotId", snapshot);
    request.set("state", flat);
    if (withAbyss) {
      var abyss = (ObjectNode) mapper.readTree(mapper.writeValueAsBytes(saved));
      ((ObjectNode) abyss.required("item")).put("snapshotId", snapshot);
      request.set("abyss", abyss);
    }
    return request;
  }

  /** 보관함에서 넘겨준 JSON을 현재 규칙 헤더로 호환성 API에 제출한다. */
  private JsonNode checkLegacyCheckpoint(ObjectNode request) throws Exception {
    return successBody(
        mvc.perform(
            post("/api/v1/crafting/workbench/session-compatibility")
                .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(request))));
  }

  /** 이전 체크포인트가 복원되면 일반 화폐 및 공개 대기의 제한을 지키며 신성화를 이어갈 수 있다. */
  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"flat", "slots", "offer"})
  void resumesLegacyUnresolvedCheckpointAndUsesSanctification(String form) throws Exception {
    var saved = unresolvedSanctificationInput(form.equals("offer"));
    var request = legacyCheckpoint(saved, !form.equals("flat"));
    if (form.equals("slots")) {
      // 평탄 아이템에 기록되지 않는 일반 옵션 슬롯의 제작 당시 ID도 그대로 유지한다.
      ((ObjectNode) request.requiredAt("/abyss/slots/0")).put("id", "exalt-history-slot");
    }
    var result = checkLegacyCheckpoint(request);
    assertThat(result.required("compatible").booleanValue()).as(form).isTrue();
    assertThat(result.required("sameRules").booleanValue()).isFalse();
    assertThat(result.required("compatibilityId").asText())
        .isEqualTo(service.simulator(saved.storedItem()).compatibilityId());
    assertThat(result.required("state"))
        .isEqualTo(mapper.readTree(mapper.writeValueAsBytes(saved.storedItem())));
    var restored = result.required("abyss");
    if (request.has("abyss")) {
      var expected = (ObjectNode) request.required("abyss").deepCopy();
      ((ObjectNode) expected.required("item")).put("snapshotId", saved.item().snapshotId());
      assertThat(restored).isEqualTo(expected);
    } else {
      assertThat(restored).isEqualTo(mapper.readTree(mapper.writeValueAsBytes(saved)));
    }
    workbenchPost("abyss/currency", Map.of("state", restored, "action", "DIVINE"))
        .andExpect(status().isUnprocessableEntity());
    var sanctified =
        successBody(
            workbenchPost(
                "abyss/currency",
                Map.of(
                    "state",
                    restored,
                    "action",
                    "DIVINE",
                    "activeOmens",
                    List.of(WorkbenchOmen.SANCTIFICATION.id()))));
    if (form.equals("offer")) {
      assertThat(sanctified.required("applied").booleanValue()).isFalse();
      assertThat(sanctified.required("reason").asText()).isEqualTo("RESOLVE_OFFER_BEFORE_CURRENCY");
      assertThat(sanctified.required("state")).isEqualTo(restored);
    } else {
      assertThat(sanctified.required("applied").booleanValue()).isTrue();
      assertThat(sanctified.requiredAt("/state/item/conditions"))
          .isEqualTo(mapper.createArrayNode().add("SANCTIFIED"));
      assertThat(sanctified.requiredAt("/state/slots")).isEqualTo(restored.required("slots"));
    }
  }

  /** 공개된 표식과 미공개 표식의 저장 순서는 복원 가능 여부에 영향을 주지 않는다. */
  @Test
  void preservesLegacyMarkersInTheirSavedOrderWithOrWithoutAbyss() throws Exception {
    var base = unresolvedSanctificationInput(false);
    var slots = new java.util.ArrayList<>(base.slots());
    var revealed = slots.getFirst();
    slots.set(
        0, new AbyssCraftingState.Slot(revealed.id(), revealed.side(), revealed.modifier(), true));
    var marked = new AbyssCraftingState(base.item(), slots, null);
    for (boolean withAbyss : List.of(false, true)) {
      var request = legacyCheckpoint(marked, withAbyss);
      var flat = (ObjectNode) request.required("state");
      var original = flat.required("desecrated");
      var swapped = flat.putArray("desecrated").add(original.required(1)).add(original.required(0));
      var result = checkLegacyCheckpoint(request);
      assertThat(result.required("compatible").booleanValue()).isTrue();
      assertThat(result.requiredAt("/state/desecrated")).isEqualTo(swapped);
      assertThat(result.requiredAt("/abyss/slots"))
          .isEqualTo(mapper.readTree(mapper.writeValueAsBytes(slots)));
    }
  }

  /** 스냅샷·슬롯 ID·접두접미·공개 표식·형식이 어긋난 저장본은 현재 규칙의 체크포인트가 되지 않는다. */
  @Test
  void rejectsMismatchedLegacyUnresolvedSlotsAndRevealMarkers() throws Exception {
    var original = legacyCheckpoint(unresolvedSanctificationInput(false), true);
    var differentSnapshot = original.deepCopy();
    ((ObjectNode) differentSnapshot.requiredAt("/abyss/item")).put("snapshotId", "different");
    var changedId = original.deepCopy();
    ((ObjectNode) changedId.requiredAt("/state/desecrated/0")).put("id", "different-slot");
    var wrongSide = original.deepCopy();
    ((ObjectNode) wrongSide.requiredAt("/abyss/slots/0")).put("side", "SUFFIX");
    var malformed = original.deepCopy();
    ((ObjectNode) malformed.requiredAt("/abyss/slots/0")).put("unknownField", true);
    var orphan = original.deepCopy();
    orphan.remove("abyss");
    ((ObjectNode) orphan.requiredAt("/state/desecrated/0")).put("modifierId", "absent-modifier");
    for (var invalid : List.of(differentSnapshot, changedId, wrongSide, malformed, orphan)) {
      var result = checkLegacyCheckpoint(invalid);
      assertThat(result.required("compatible").booleanValue()).isFalse();
      assertThat(result.path("state").isNull()).isTrue();
      assertThat(result.path("abyss").isNull()).isTrue();
      assertThat(result.required("reasons")).isNotEmpty();
    }
  }

  /** 공개 제안을 확정하기 전에는 신성화가 실제 상태나 징조를 소비하지 않는다. */
  @Test
  void sanctificationPreservesPendingOfferAndEveryOmen() throws Exception {
    var state = unresolvedSanctificationInput(true);
    var omens = List.of(WorkbenchOmen.SANCTIFICATION.id(), WorkbenchOmen.WHITTLING.id());
    var result =
        successBody(
            workbenchPost(
                "abyss/currency",
                Map.of("state", state, "action", "DIVINE", "activeOmens", omens)));
    assertThat(result.required("applied").booleanValue()).isFalse();
    assertThat(result.required("reason").asText()).isEqualTo("RESOLVE_OFFER_BEFORE_CURRENCY");
    assertThat(result.required("consumedOmens")).isEmpty();
    assertThat(result.required("remainingOmens")).isEqualTo(mapper.valueToTree(omens));
    assertThat(result.required("state"))
        .isEqualTo(mapper.readTree(mapper.writeValueAsBytes(state)));
  }

  @Test
  void directionalGreaterExaltUsesFreeSuffixesAndPreservesHiddenSlots() throws Exception {
    var root = service.initial("vile", 82).state();
    var rare =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            root.itemLevel(),
            ItemState.Rarity.RARE,
            root.implicits(),
            List.of(),
            Set.of());
    var itemCatalog = service.abyssCatalog(rare);
    var greater = WorkbenchOmen.GREATER_EXALTATION.id();
    var direction = WorkbenchOmen.DEXTRAL_EXALTATION.id();
    var omens = List.of(greater, direction);
    for (int hiddenSuffixes = 0; hiddenSuffixes <= 3; hiddenSuffixes++) {
      var abyss =
          AbyssCraftingState.from(rare, itemCatalog)
              .addUnrevealed("prefix", ModifierDefinition.AffixType.PREFIX, itemCatalog);
      for (int index = 0; index < hiddenSuffixes; index++) {
        abyss =
            abyss.addUnrevealed(
                "suffix-" + index, ModifierDefinition.AffixType.SUFFIX, itemCatalog);
      }
      int added = Math.min(2, 3 - hiddenSuffixes);
      var listed =
          mapper.readTree(
              mvc.perform(
                      post("/api/v1/crafting/workbench/actions")
                          .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(
                              mapper.writeValueAsBytes(
                                  Map.of("state", abyss.storedItem(), "activeOmens", omens))))
                  .andExpect(status().isOk())
                  .andReturn()
                  .getResponse()
                  .getContentAsString());
      org.assertj.core.api.Assertions.assertThat(
              listed
                  .valueStream()
                  .filter(row -> row.path("action").asText().equals("EXALTED"))
                  .findFirst()
                  .orElseThrow()
                  .path("available")
                  .asBoolean())
          .isEqualTo(added > 0);
      var response =
          mapper.readTree(
              mvc.perform(
                      post("/api/v1/crafting/workbench/abyss/currency")
                          .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(
                              mapper.writeValueAsBytes(
                                  Map.of(
                                      "state", abyss, "action", "EXALTED", "activeOmens", omens))))
                  .andExpect(status().isOk())
                  .andExpect(jsonPath("$.applied").value(added > 0))
                  .andExpect(jsonPath("$.consumedOmens.length()").value(added))
                  .andReturn()
                  .getResponse()
                  .getContentAsString());
      var result = mapper.treeToValue(response.required("state"), AbyssCraftingState.class);
      org.assertj.core.api.Assertions.assertThat(result.storedItem().desecrated())
          .isEqualTo(abyss.storedItem().desecrated());
      org.assertj.core.api.Assertions.assertThat(
              result.slots().stream().filter(slot -> slot.modifier() != null).toList())
          .hasSize(added)
          .allMatch(slot -> slot.side() == ModifierDefinition.AffixType.SUFFIX);
      org.assertj.core.api.Assertions.assertThat(
              response.required("remainingOmens").valueStream().map(node -> node.asText()).toList())
          .containsExactlyInAnyOrderElementsOf(
              added == 0 ? omens : added == 1 ? List.of(greater) : List.of());
    }
  }

  @Test
  void optedInApplyIncludesPoolAndLegacyClientsKeepOriginalEnvelope() throws Exception {
    var initial = SolarAmulet.initial(catalog);
    var result =
        mvc.perform(
                post("/api/v1/crafting/workbench/apply")
                    .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                    .header("X-Modifier-Pool-Revision", "unknown")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        mapper.writeValueAsBytes(
                            Map.of("state", initial, "action", "TRANSMUTATION"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applied").value(true))
            .andExpect(jsonPath("$.rulesetIdentity").value(RulesetBoundary.identity()))
            .andExpect(jsonPath("$.modifierPool.reset").value(true))
            .andExpect(jsonPath("$.modifierPool.entries").isNotEmpty())
            .andReturn();
    var body = mapper.readTree(result.getResponse().getContentAsString());
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .header(
                    "X-Modifier-Pool-Revision", body.path("modifierPool").path("revision").asText())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(
                        Map.of("state", body.get("state"), "action", "DIVINE"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.modifierPool.reset").value(false))
        .andExpect(jsonPath("$.modifierPool.entries").isEmpty());
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(Map.of("state", initial, "action", "TRANSMUTATION"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.modifierPool").doesNotExist());
  }

  @Test
  void importedObservationsSurviveJsonRestorationAndManualCraftsWhileUnresolvedAugmentsStayOnHold()
      throws Exception {
    for (String source :
        java.util.List.of(
            "Item Class: Body Armours\n"
                + "Rarity: Normal\n"
                + "Soldier Cuirass\n"
                + "--------\n"
                + "Sockets: S S S S\n"
                + "Item Level: 82",
            "Item Class: Sceptres\n"
                + "Rarity: Normal\n"
                + "Omen Sceptre\n"
                + "--------\n"
                + "Grants Skill: Level 17 Malice\n"
                + "Item Level: 82",
            "Item Class: Body Armours\n"
                + "Rarity: Normal\n"
                + "Soldier Cuirass\n"
                + "--------\n"
                + "Sockets: S S\n"
                + "Item Level: 82\n"
                + "--------\n"
                + "20% increased Armour (rune)")) {
      var mapped =
          mapper.readTree(
              mvc.perform(
                      post("/api/v1/crafting/workbench/map-text")
                          .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                          .contentType(MediaType.APPLICATION_JSON)
                          .content(mapper.writeValueAsBytes(Map.of("text", source))))
                  .andExpect(status().isOk())
                  .andExpect(jsonPath("$.mapped").value(true))
                  .andReturn()
                  .getResponse()
                  .getContentAsString());
      var state = mapped.get("state");
      var observations = state.get("observations").deepCopy();
      for (String action : java.util.List.of("TRANSMUTATION", "AUGMENTATION", "REGAL")) {
        var result =
            mapper.readTree(
                mvc.perform(
                        post("/api/v1/crafting/workbench/apply")
                            .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                mapper.writeValueAsBytes(Map.of("state", state, "action", action))))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString());
        org.assertj.core.api.Assertions.assertThat(result.get("state").get("observations"))
            .isEqualTo(observations);
        if (source.contains("(rune)")) {
          org.assertj.core.api.Assertions.assertThat(result.path("applied").asBoolean()).isFalse();
          org.assertj.core.api.Assertions.assertThat(result.get("state")).isEqualTo(state);
        } else
          org.assertj.core.api.Assertions.assertThat(result.path("applied").asBoolean()).isTrue();
        state = mapper.readTree(mapper.writeValueAsBytes(result.get("state")));
      }
    }
  }

  @Test
  void rulesetBoundaryPreservesReadsAndRejectsOlderAndMismatchedClients() throws Exception {
    mvc.perform(get("/api/v1/crafting/workbench/initial"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rulesetIdentity").value(RulesetBoundary.identity()));
    var state = SolarAmulet.initial(catalog);
    for (String endpoint : java.util.List.of("apply", "actions", "quality-display", "map-text")) {
      var body =
          mapper.writeValueAsBytes(Map.of("state", state, "action", "TRANSMUTATION", "text", ""));
      mvc.perform(
              post("/api/v1/crafting/workbench/" + endpoint)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(body))
          .andExpect(status().isUnprocessableEntity())
          .andExpect(jsonPath("$.code").value("RULESET_IDENTITY_REQUIRED"));
      mvc.perform(
              post("/api/v1/crafting/workbench/" + endpoint)
                  .header("X-Crafting-Ruleset", "past-season")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(body))
          .andExpect(status().isUnprocessableEntity())
          .andExpect(jsonPath("$.code").value("RULESET_IDENTITY_MISMATCH"));
    }
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(Map.of("state", state, "action", "TRANSMUTATION"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(true))
        .andExpect(jsonPath("$.rulesetIdentity").value(RulesetBoundary.identity()));
  }

  @Test
  void legacyHomogenisingWorksAcrossNineBasesAndPreservesUnmatchedOmen() throws Exception {
    for (String base :
        java.util.List.of(
            "solar", "stocky", "bow", "wand", "body", "sceptre", "belt", "helmet", "ring")) {
      var initial = service.initial(base, 82);
      var bucket = initial.state();
      var normal =
          new ItemState(
              bucket.snapshotId(),
              bucket.baseItemId(),
              bucket.itemLevel(),
              bucket.rarity(),
              bucket.implicits(),
              java.util.List.of(),
              bucket.conditions());
      var seed =
          initial.modifiers().values().stream()
              .filter(
                  d ->
                      d.layer() == ModifierDefinition.Layer.EXPLICIT
                          && d.weight() > 0
                          && d.requiredItemLevel() <= 82)
              .filter(
                  d ->
                      initial.modifiers().values().stream()
                          .anyMatch(
                              other ->
                                  other.layer() == ModifierDefinition.Layer.EXPLICIT
                                      && other.weight() > 0
                                      && other.requiredItemLevel() <= 82
                                      && java.util.Collections.disjoint(
                                          d.familyIds(), other.familyIds())
                                      && !java.util.Collections.disjoint(d.tags(), other.tags())))
              .findFirst()
              .orElseThrow();
      var values = new java.util.HashMap<String, Long>();
      seed.stats().forEach(stat -> values.put(stat.id(), stat.min()));
      var magic =
          new ItemState(
              normal.snapshotId(),
              normal.baseItemId(),
              82,
              ItemState.Rarity.MAGIC,
              normal.implicits(),
              java.util.List.of(new ModifierInstance(seed.id(), values)),
              normal.conditions());
      var omens =
          java.util.Set.of("Omen_of_Homogenising_Coronation", "Omen_of_Homogenising_Exaltation");
      mvc.perform(
              post("/api/v1/crafting/workbench/apply")
                  .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      mapper.writeValueAsBytes(
                          Map.of("state", magic, "action", "REGAL", "activeOmens", omens))))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.applied").value(true))
          .andExpect(jsonPath("$.state.rarity").value("RARE"))
          .andExpect(jsonPath("$.consumedOmens[0]").value("Omen_of_Homogenising_Coronation"))
          .andExpect(jsonPath("$.remainingOmens[0]").value("Omen_of_Homogenising_Exaltation"));
      mvc.perform(
              post("/api/v1/crafting/workbench/apply")
                  .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      mapper.writeValueAsBytes(
                          Map.of("state", magic, "action", "GREATER_REGAL", "activeOmens", omens))))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.applied").value(true))
          .andExpect(jsonPath("$.consumedOmens[0]").value("Omen_of_Homogenising_Coronation"))
          .andExpect(jsonPath("$.remainingOmens[0]").value("Omen_of_Homogenising_Exaltation"));
    }
  }

  @Test
  void typedQualityInspectionPreservesRollsAndRejectsLossyOrCoercedProperties() throws Exception {
    var state =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.valueToTree(SolarAmulet.initial(catalog));
    state.put("rarity", "RARE");
    state.set(
        "explicits",
        mapper.readTree(
            "[{\"modifierId\":\"amulet:prefix:healthy\",\"values\":{\"base_maximum_life\":29},\"fractured\":true}]"));
    state.set("catalystQuality", mapper.readTree("{\"type\":\"FLESH\",\"amount\":20}"));
    mvc.perform(
            post("/api/v1/crafting/workbench/quality-display")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("state", state))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state.catalystQuality.type").value("FLESH"))
        .andExpect(jsonPath("$.state.explicits[0].values.base_maximum_life").value(29))
        .andExpect(jsonPath("$.state.explicits[0].fractured").value(true))
        .andExpect(jsonPath("$.modifiers[1].displayedValues.base_maximum_life").value(34));
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("state", state, "action", "DIVINE"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(false))
        .andExpect(jsonPath("$.state.catalystQuality.amount").value(20))
        .andExpect(jsonPath("$.state.explicits[0].values.base_maximum_life").value(29));
    for (String bad :
        java.util.List.of(
            "{\"type\":\"FLESH\",\"amount\":20.5}",
            "{\"type\":\"FLESH\",\"amount\":\"20\"}",
            "{\"type\":\"FLESH\",\"amount\":20,\"extra\":1}")) {
      state.set("catalystQuality", mapper.readTree(bad));
      mvc.perform(
              post("/api/v1/crafting/workbench/quality-display")
                  .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(mapper.writeValueAsBytes(Map.of("state", state))))
          .andExpect(status().isUnprocessableEntity());
    }
  }

  @Test
  void legacyJsonDefaultsToUnlockedAndFractureRoundTripsWithoutLosingLockedValues()
      throws Exception {
    var simulator = new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
    var rare =
        simulator
            .apply(
                SolarAmulet.initial(catalog),
                WorkbenchCurrency.ALCHEMY,
                java.util.Set.of(),
                new java.util.Random(42))
            .state();
    var legacy = mapper.valueToTree(rare);
    for (String layer : java.util.List.of("implicits", "explicits"))
      legacy
          .get(layer)
          .forEach(m -> ((com.fasterxml.jackson.databind.node.ObjectNode) m).remove("fractured"));
    var response =
        mvc.perform(
                post("/api/v1/crafting/workbench/apply")
                    .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        mapper.writeValueAsBytes(Map.of("state", legacy, "action", "FRACTURING"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applied").value(true))
            .andExpect(jsonPath("$.events[0].kind").value("FRACTURE"))
            .andExpect(jsonPath("$.ledgerVersion").value("solar-uniform-assumptions-v16"))
            .andReturn();
    var state =
        mapper.treeToValue(
            mapper.readTree(response.getResponse().getContentAsString()).get("state"),
            ItemState.class);
    var locked = state.explicits().stream().filter(ModifierInstance::fractured).toList();
    org.assertj.core.api.Assertions.assertThat(locked).hasSize(1);
    var divine =
        mvc.perform(
                post("/api/v1/crafting/workbench/apply")
                    .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsBytes(Map.of("state", state, "action", "DIVINE"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applied").value(true))
            .andReturn();
    var rerolled =
        mapper.treeToValue(
            mapper.readTree(divine.getResponse().getContentAsString()).get("state"),
            ItemState.class);
    org.assertj.core.api.Assertions.assertThat(rerolled.explicits()).contains(locked.getFirst());
  }

  @Test
  void registrySeparatesInventoryFromImplementedRulesAndPublishesTheLedger() throws Exception {
    mvc.perform(get("/api/v1/crafting/workbench/registry"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value("equipment-crafting-registry-v2"))
        .andExpect(jsonPath("$.inventoryComplete").value(false))
        .andExpect(jsonPath("$.entries.length()").value(224))
        .andExpect(jsonPath("$.assumptionLedger.length()").value(4));
  }

  @Test
  void applyReturnsConcreteRollsAndAssumptionsWithVersionedEvidence() throws Exception {
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(
                        Map.of("state", SolarAmulet.initial(catalog), "action", "TRANSMUTATION"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(true))
        .andExpect(jsonPath("$.state.rarity").value("MAGIC"))
        .andExpect(jsonPath("$.state.explicits.length()").value(1))
        .andExpect(jsonPath("$.events[0].kind").value("ADD"))
        .andExpect(
            jsonPath("$.ruleVersion")
                .value(
                    "equipment-currency-v1-solar-workbench-abyss-essence-v26-homogenising-legacy-v1-legacy-five-v1-omen-composition-v2-fracture-whittling-v3-catalyst-max-v1-refined-sapphire-v1-quality-cap-preserve-v2-sanctification-unfractured-rounded-v3-user-selected-equipment-quality-maximum-v2-quality-infuser-once-plus-ten-v1-essence-full-side-v1-augment-weight-v1-resistance-magnitude-v1"));
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.stackTrace").doesNotExist());
  }

  @Test
  void mappingRetainsUnsupportedEvidenceAndOnlyEnablesValidatedSolarStates() throws Exception {
    String text =
        "Item Class: Amulets\n"
            + "Rarity: Rare\n"
            + "Example\n"
            + "Solar Amulet\n"
            + "--------\n"
            + "Item Level: 82\n"
            + "--------\n"
            + "+15 to Spirit (implicit)\n"
            + "--------\n"
            + "+17 to maximum Life";
    mvc.perform(
            post("/api/v1/crafting/workbench/map-text")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("text", text))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mapped").value(true))
        .andExpect(jsonPath("$.state.rarity").value("RARE"))
        .andExpect(jsonPath("$.state.explicits.length()").value(1));
    mvc.perform(
            post("/api/v1/crafting/workbench/map-text")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(Map.of("text", text + "\nGrants Skill: Unknown"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mapped").value(false))
        .andExpect(jsonPath("$.state").isEmpty())
        .andExpect(jsonPath("$.issues").isNotEmpty());
    mvc.perform(
            post("/api/v1/crafting/workbench/actions")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(
                        Map.of(
                            "state",
                            SolarAmulet.initial(catalog),
                            "activeOmens",
                            java.util.List.of()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(89));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
      strings = {"quality", "qualityType", "socketCount", "sockets", "augments"})
  void rejectsUnsupportedPropertiesBeforeApplyAndAvailability(String field) throws Exception {
    var state =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.valueToTree(SolarAmulet.initial(catalog));
    state.put(field, 1);
    for (String route : java.util.List.of("apply", "actions"))
      mvc.perform(
              post("/api/v1/crafting/workbench/" + route)
                  .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      mapper.writeValueAsBytes(Map.of("state", state, "action", "TRANSMUTATION"))))
          .andExpect(status().isUnprocessableEntity())
          .andExpect(jsonPath("$.code").value("UNSUPPORTED_ITEM_PROPERTIES"));
  }

  @Test
  void rejectsUnknownModifierPropertiesButPreservesLegacyDerivedMetadata() throws Exception {
    var state =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            mapper.valueToTree(SolarAmulet.initial(catalog));
    ((com.fasterxml.jackson.databind.node.ObjectNode) state.path("implicits").get(0))
        .put("socketBound", true);
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(Map.of("state", state, "action", "TRANSMUTATION"))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_ITEM_PROPERTIES"));
    ((com.fasterxml.jackson.databind.node.ObjectNode) state.path("implicits").get(0))
        .remove("socketBound");
    state.putArray("modifierIds");
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    mapper.writeValueAsBytes(Map.of("state", state, "action", "TRANSMUTATION"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(true));
  }

  @Test
  void ordinarySocketCountIsExplicitOnFreshBaseAndLegacyUnknownIsNotZero() throws Exception {
    mvc.perform(
            get("/api/v1/crafting/workbench/initial")
                .param("base", "stocky")
                .param("itemLevel", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.augmentSockets").value(0));
    var f = new StockyCraftingFixture();
    var state = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.valueToTree(f.root);
    state.remove("augmentSockets");
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("state", state, "action", "ARTIFICER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(false));
    state.put("augmentSockets", 0);
    mvc.perform(
            post("/api/v1/crafting/workbench/apply")
                .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                .contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsBytes(Map.of("state", state, "action", "ARTIFICER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.applied").value(true))
        .andExpect(jsonPath("$.state.augmentSockets").value(1));
  }

  @Test
  void numericSocketCountMustNotBeCoercedOrAcceptExceptionalState() throws Exception {
    var f = new StockyCraftingFixture();
    for (var value :
        java.util.List.<com.fasterxml.jackson.databind.JsonNode>of(
            mapper.valueToTree(1.5),
            mapper.valueToTree("1"),
            mapper.valueToTree(-1),
            mapper.valueToTree(3),
            mapper.valueToTree(2147483648L))) {
      var state = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.valueToTree(f.root);
      state.set("augmentSockets", value);
      mvc.perform(
              post("/api/v1/crafting/workbench/apply")
                  .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(mapper.writeValueAsBytes(Map.of("state", state, "action", "ARTIFICER"))))
          .andExpect(status().isUnprocessableEntity());
    }
  }

  @Test
  void importedEquipmentQualitySurvivesManualCurrencyAndJsonRestore() throws Exception {
    var text =
        "Item Class: Body Armours\n"
            + "Rarity: Normal\n"
            + "Soldier Cuirass\n"
            + "--------\n"
            + "Quality: +20%\n"
            + "Item Level: 82";
    var mapped =
        mvc.perform(
                post("/api/v1/crafting/workbench/map-text")
                    .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsBytes(Map.of("text", text))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.mapped").value(true))
            .andReturn();
    var state = mapper.readTree(mapped.getResponse().getContentAsString()).get("state");
    for (String action : java.util.List.of("TRANSMUTATION", "AUGMENTATION", "REGAL")) {
      var result =
          mvc.perform(
                  post("/api/v1/crafting/workbench/apply")
                      .header("X-Crafting-Ruleset", RulesetBoundary.identity())
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(
                          mapper.writeValueAsBytes(
                              Map.of(
                                  "state",
                                  state,
                                  "action",
                                  action,
                                  "activeOmens",
                                  java.util.List.of()))))
              .andExpect(status().isOk())
              .andExpect(jsonPath("$.applied").value(true))
              .andExpect(jsonPath("$.state.equipmentQuality").value(20))
              .andReturn();
      state = mapper.readTree(result.getResponse().getContentAsString()).get("state");
    }
  }
}
