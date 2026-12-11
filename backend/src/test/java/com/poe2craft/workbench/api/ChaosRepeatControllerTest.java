package com.poe2craft.workbench.api;

import static com.poe2craft.workbench.repeat.ChaosRepeatProtocol.*;
import static com.poe2craft.workbench.repeat.RepeatTestWorkbench.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.ruleset.api.RulesetBoundary;
import com.poe2craft.workbench.application.CustomChaosService;
import com.poe2craft.workbench.repeat.ChaosRepeatPattern;
import com.poe2craft.workbench.repeat.ChaosRepeatService;
import com.poe2craft.workbench.repeat.ChaosRepeatSubmission;
import com.poe2craft.workbench.repeat.RepeatRejected;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 원문 바이트에 묶인 중복 실행 방지 계약으로 카오스 반복 요청을 처리한다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code URL}: 출처주소; 초기값 {@code "/api/v1/crafting/workbench/chaos-repeat"} ({@code String}).
 *   <li>{@code CONTROLLER}: CONTROLLER ({@code ChaosRepeatController}).
 *   <li>{@code mvc}: MVC검증기 ({@code MockMvc}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code mvc(controller)}: MVC검증기 처리에서 {@code MockMvcBuilders.standaloneSetup}, {@code
 *       Jackson2ObjectMapperBuilder.json}을(를) 사용한다. 입력: {@code controller}(controller). 반환: {@code
 *       MockMvc}.
 *   <li>{@code request(abyss)}: 계산·실행에 사용할 요청 값을 구성한다. 입력: {@code abyss}(훼손). 반환: {@code
 *       ObjectNode}.
 *   <li>{@code send(body, status)}: send 처리에서 {@code mvc.perform}, {@code
 *       RulesetBoundary.identity}을(를) 사용한다. 입력: {@code body}(본문), {@code status}(상태). 반환: {@code
 *       JsonNode}. 사용하는 예외: {@code Exception}.
 *   <li>{@code acceptsOmittedLegacyInfusionFlagInConcreteAndAbyssRequests()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code bothStateKindsReturnFlatStateFreeWitnessAndBindExactReceivedBytesWithDefault1000()}:
 *       이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code normalLimitAppliesAllUsesAndOneIsTheMinimum()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code numericCoercionUnknownPropertiesEnumsAndDuplicatesAreRejected()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code invalidCanonicalStateSanctificationAndWrongSnapshotDoNotReachApply()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code rulesetBoundaryStillRequiresMatchingIdentity()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code byteLimitUsesActualStreamEvenWithNoContentLengthAndUtf8MustBeValid()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code grammarErrorsExposeSafeUsefulCodesWithoutPatternOrTrace()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code partialFailureAndBusyAdmissionKeepProblemDetailsAndRulesetHeader()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code sharedOriginalUtf8FixtureHasIdenticalJavaDigest()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code optionalFalseModifierFlagsRemainOptionalAtTheStrictHttpBoundary()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code removeFlags(node)}: 상태플래그을(를) 제거한다. 입력: {@code node}(노드).
 * </ul>
 */
class ChaosRepeatControllerTest {
  private static final String URL = "/api/v1/crafting/workbench/chaos-repeat";
  private static final ChaosRepeatController CONTROLLER =
      new ChaosRepeatController(WORKBENCH, JSON);
  private final MockMvc mvc = mvc(CONTROLLER);

  private static MockMvc mvc(ChaosRepeatController controller) {
    return MockMvcBuilders.standaloneSetup(controller)
        .addFilters(
            new RulesetBoundary(
                org.springframework.http.converter.json.Jackson2ObjectMapperBuilder.json().build()))
        .build();
  }

  private ObjectNode request(boolean abyss) {
    var body = JSON.createObjectNode();
    body.put("requestId", ID);
    body.set("state", JSON.valueToTree(abyss ? new Abyss(abyss(true)) : new Concrete(rare())));
    body.put("action", "CHAOS");
    body.putArray("activeOmens");
    body.put("pattern", ".*");
    body.put("locale", "en");
    return body;
  }

  private JsonNode send(ObjectNode body, int status) throws Exception {
    var response =
        mvc.perform(
                post(URL)
                    .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                    .contentType("application/json")
                    .content(JSON.writeValueAsBytes(body)))
            .andExpect(status().is(status))
            .andExpect(header().string(RulesetBoundary.HEADER, RulesetBoundary.identity()))
            .andReturn()
            .getResponse();
    return JSON.readTree(response.getContentAsByteArray());
  }

  @Test
  void perfectChaosAcceptsTheHighestTierEvenBelowTheMinimumModifierLevel() throws Exception {
    var item = repeatItem("helmet", "rusted-greathelm:prefix:hale", null);
    var action = WorkbenchCurrency.PERFECT_CHAOS;
    var target = "rusted-greathelm:suffix:of-the-despot";
    assertThat(repeatTargets(item, action))
        .contains(target)
        .doesNotContain("rusted-greathelm:suffix:of-the-taskmaster");
    var body = targetedRequest(new Concrete(item), action, target, 1);
    var reply = send(body, 200);
    assertThat(reply.path("actualUses").asInt()).isEqualTo(1);
    assertThat(reply.path("requestBinding").path("matcherVersion").asText())
        .isEqualTo("chaos-repeat-modifier-family-v1");
  }

  @Test
  void fracturedFamiliesAreAbsentFromPreviewAndRejectedBeforeUsingChaos() throws Exception {
    var item =
        repeatItem(
            "adherent-leggings",
            "tasalian-greaves:prefix:runner-s",
            "tasalian-greaves:suffix:of-grounding");
    var action = WorkbenchCurrency.CHAOS;
    var target = "tasalian-greaves:suffix:of-thawing";
    var catalog = WORKBENCH.abyssCatalog(item);
    assertThat(repeatTargets(item, action)).doesNotContain(target);
    var slots = AbyssCraftingState.from(item, catalog);
    for (State start : List.of(new Concrete(item), new Abyss(slots))) {
      var response = send(targetedRequest(start, action, target, 1000), 422);
      assertThat(response.has("actualUses")).isFalse();
    }
    var mutable = repeatItem("adherent-leggings", "tasalian-greaves:suffix:of-grounding", null);
    assertThat(repeatTargets(mutable, action)).contains(target);
    assertThat(
            send(targetedRequest(new Concrete(mutable), action, target, 1), 200)
                .path("actualUses")
                .asInt())
        .isEqualTo(1);
  }

  private static ItemState repeatItem(String base, String mutable, String fractured) {
    var initial = WORKBENCH.initial(base, 82, true).state();
    var catalog =
        WORKBENCH.reviewedCatalogs().stream()
            .filter(c -> c.base().id().equals(initial.baseItemId()))
            .findFirst()
            .orElseThrow();
    var modifiers = new ArrayList<ModifierInstance>();
    modifiers.add(roll(catalog.find(mutable).orElseThrow(), false));
    if (fractured != null) modifiers.add(roll(catalog.find(fractured).orElseThrow(), true));
    return new ItemState(
        initial.snapshotId(),
        initial.baseItemId(),
        initial.itemLevel(),
        ItemState.Rarity.RARE,
        initial.implicits(),
        modifiers,
        Set.of());
  }

  private static ModifierInstance roll(ModifierDefinition definition, boolean fractured) {
    var values = new HashMap<String, Long>();
    definition.stats().forEach(stat -> values.put(stat.id(), stat.min()));
    return new ModifierInstance(definition.id(), values, fractured);
  }

  private static List<String> repeatTargets(ItemState item, WorkbenchCurrency action) {
    var controller = new CustomChaosController(WORKBENCH, JSON, mock());
    return controller
        .choices(
            new CustomChaosService.Request(
                JSON.valueToTree(item), null, action, Set.of(), null, null, null))
        .repeatTargets();
  }

  private ObjectNode targetedRequest(State item, WorkbenchCurrency action, String target, int max) {
    var body = request(false);
    body.put("requestId", UUID.randomUUID().toString());
    body.set("state", JSON.valueToTree(item));
    body.put("action", action.name());
    body.remove("pattern");
    body.put("targetModifierId", target);
    body.put("maximumUses", max);
    return body;
  }

  @Test
  void acceptsOmittedLegacyInfusionFlagInConcreteAndAbyssRequests() throws Exception {
    for (boolean abyss : List.of(false, true)) {
      var body = request(abyss);
      var item =
          (ObjectNode)
              (abyss
                  ? body.path("state").path("abyss").path("item")
                  : body.path("state").path("item"));
      item.remove("qualityInfused");
      body.put("maximumUses", 1);
      assertThat(send(body, 200).path("actualUses").asInt()).isEqualTo(1);
      item.putNull("qualityInfused");
      send(body, 422);
    }
  }

  @Test
  void bothStateKindsReturnFlatStateFreeWitnessAndBindExactReceivedBytesWithDefault1000()
      throws Exception {
    for (boolean abyss : List.of(false, true)) {
      var body = request(abyss);
      byte[] bytes = JSON.writeValueAsBytes(body);
      var result = send(body, 200);
      assertThat(result.path("requestBinding").path("requestSha256").asText())
          .isEqualTo(ChaosRepeatSubmission.sha256(bytes));
      assertThat(result.path("requestBinding").path("requestId").asText()).isEqualTo(ID);
      assertThat(result.path("requestBinding").path("maximumUses").intValue()).isEqualTo(1000);
      assertThat(result.path("requestBinding").path("matcherVersion").asText())
          .isEqualTo(ChaosRepeatPattern.VERSION);
      assertThat(result.path("actualUses").intValue()).isEqualTo(1);
      assertThat(result.path("termination").asText()).isEqualTo("MATCH");
      assertThat(result.path("lastAppliedWitness").path("kind").asText())
          .isEqualTo(abyss ? "ABYSS" : "CONCRETE");
      assertThat(result.path("lastAppliedWitness").has("state")).isFalse();
      assertThat(result.path("requestBinding").has("state")).isFalse();
      assertThat(result.has("before")).isFalse();
      assertThat(result.path("finalState").size()).isEqualTo(2);
    }
  }

  @Test
  void normalLimitAppliesAllUsesAndOneIsTheMinimum() throws Exception {
    for (int max : List.of(1, 1000)) {
      var body = request(false);
      body.put("maximumUses", max);
      body.put("pattern", "__never_matches__");
      var result = send(body, 200);
      assertThat(result.path("actualUses").intValue()).isEqualTo(max);
      assertThat(result.path("termination").asText()).isEqualTo("LIMIT");
    }
  }

  @Test
  void numericCoercionUnknownPropertiesEnumsAndDuplicatesAreRejected() throws Exception {
    for (var max :
        List.of(
            JSON.getNodeFactory().numberNode(0),
            JSON.getNodeFactory().numberNode(1001),
            JSON.getNodeFactory().numberNode(1.0),
            JSON.getNodeFactory().textNode("1"),
            JSON.nullNode())) {
      var body = request(false);
      body.set("maximumUses", max);
      send(body, 422);
    }
    var unknown = request(false);
    unknown.put("cancel", true);
    send(unknown, 422);
    unknown = request(false);
    ((ObjectNode) unknown.get("state").get("item")).put("unexpected", 1);
    send(unknown, 422);
    var enumNumber = request(false);
    enumNumber.put("action", 1);
    send(enumNumber, 422);
    var invalidState = request(false);
    ((ObjectNode) invalidState.get("state").get("item")).put("rarity", 2);
    send(invalidState, 422);
    var duplicateOmen = request(false);
    duplicateOmen.withArray("activeOmens").add("Omen_of_Whittling").add("Omen_of_Whittling");
    send(duplicateOmen, 422);
    var missing = request(false);
    missing.remove("requestId");
    send(missing, 422);
    var boolString = request(false);
    ((ObjectNode) boolString.get("state").get("item").get("explicits").get(0))
        .put("fractured", "true");
    send(boolString, 422);
    String duplicate =
        JSON.writeValueAsString(request(false))
            .replace("\"pattern\":", "\"pattern\":\"x\",\"pattern\":");
    mvc.perform(
            post(URL)
                .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                .contentType("application/json")
                .content(duplicate))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void invalidCanonicalStateSanctificationAndWrongSnapshotDoNotReachApply() throws Exception {
    var snapshot = request(false);
    ((ObjectNode) snapshot.get("state").get("item")).put("snapshotId", "other");
    send(snapshot, 422);
    var sanctified = request(false);
    ((ObjectNode) sanctified.get("state").get("item")).withArray("conditions").add("SANCTIFIED");
    send(sanctified, 422);
    var values = request(false);
    var numbers =
        (ObjectNode) values.get("state").get("item").get("explicits").get(0).get("values");
    numbers.put(numbers.fieldNames().next(), Long.MAX_VALUE);
    send(values, 422);
    var wrongKind = request(false);
    ((ObjectNode) wrongKind.get("state")).put("kind", "ABYSS");
    send(wrongKind, 422);
  }

  @Test
  void rulesetBoundaryStillRequiresMatchingIdentity() throws Exception {
    mvc.perform(
            post(URL)
                .contentType("application/json")
                .content(JSON.writeValueAsBytes(request(false))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("RULESET_IDENTITY_REQUIRED"));
    mvc.perform(
            post(URL)
                .header(RulesetBoundary.HEADER, "wrong")
                .contentType("application/json")
                .content(JSON.writeValueAsBytes(request(false))))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("RULESET_IDENTITY_MISMATCH"));
  }

  @Test
  void byteLimitUsesActualStreamEvenWithNoContentLengthAndUtf8MustBeValid() throws Exception {
    byte[] valid = JSON.writeValueAsBytes(request(false));
    byte[] exact = Arrays.copyOf(valid, ChaosRepeatSubmission.MAX_BODY_BYTES);
    Arrays.fill(exact, valid.length, exact.length, (byte) ' ');
    var request =
        new MockHttpServletRequest() {
          @Override
          public int getContentLength() {
            return -1;
          }

          @Override
          public long getContentLengthLong() {
            return -1;
          }
        };
    request.setContent(exact);
    assertThat(CONTROLLER.repeat(request).getStatusCode().value()).isEqualTo(200);
    request.setContent(Arrays.copyOf(exact, exact.length + 1));
    assertThat(CONTROLLER.repeat(request).getStatusCode().value()).isEqualTo(413);
    request.setContent(new byte[] {'{', (byte) 0xc3, (byte) 0x28, '}'});
    assertThat(CONTROLLER.repeat(request).getStatusCode().value()).isEqualTo(400);
  }

  @Test
  void grammarErrorsExposeSafeUsefulCodesWithoutPatternOrTrace() throws Exception {
    for (String pattern : List.of("", "(?i)private_marker", "(a{1000}){1000}")) {
      var body = request(false);
      body.put("pattern", pattern);
      var result = send(body, 422);
      assertThat(result.path("detail").asText())
          .doesNotContain("private_marker", "PatternSyntaxException");
      assertThat(result.has("stackTrace")).isFalse();
      assertThat(result.has("partialOutcome")).isFalse();
    }
  }

  @Test
  void partialFailureAndBusyAdmissionKeepProblemDetailsAndRulesetHeader() throws Exception {
    var fake = mock(ChaosRepeatService.class);
    var completed =
        new ChaosRepeatService(WORKBENCH, DISPLAY, RulesetBoundary.identity())
            .run(
                input(new Concrete(rare()), WorkbenchCurrency.CHAOS, 1, Set.of(), ".*", "en"),
                new Random(42));
    var partial =
        new Outcome(
            1,
            "CHAOS_REPEAT",
            completed.rulesetIdentity(),
            completed.requestBinding(),
            completed.finalState(),
            completed.actualUses(),
            completed.consumedOmens(),
            completed.remainingOmens(),
            completed.lastAppliedWitness(),
            "ERROR",
            null,
            new Failure("REPEAT_EXECUTION_FAILED", "MATCHER"));
    when(fake.run(any(), any())).thenReturn(partial);
    var controlled = mvc(new ChaosRepeatController(WORKBENCH, JSON, fake));
    controlled
        .perform(
            post(URL)
                .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                .contentType("application/json")
                .content(JSON.writeValueAsBytes(request(false))))
        .andExpect(status().isInternalServerError())
        .andExpect(header().string(RulesetBoundary.HEADER, RulesetBoundary.identity()))
        .andExpect(jsonPath("$.code").value("REPEAT_EXECUTION_FAILED"))
        .andExpect(jsonPath("$.partialOutcome.actualUses").value(1))
        .andExpect(jsonPath("$.partialOutcome.lastAppliedWitness.state").doesNotExist());
    when(fake.run(any(), any()))
        .thenThrow(new RepeatRejected(429, "CHAOS_REPEAT_BUSY", "Another repeat is running."));
    controlled
        .perform(
            post(URL)
                .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                .contentType("application/json")
                .content(JSON.writeValueAsBytes(request(false))))
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("CHAOS_REPEAT_BUSY"));
  }

  @Test
  void sharedOriginalUtf8FixtureHasIdenticalJavaDigest() throws Exception {
    var bytes = Files.readAllBytes(Path.of("../docs/contracts/chaos-repeat/request-body.json"));
    var expected =
        Files.readString(Path.of("../docs/contracts/chaos-repeat/request-body.sha256")).trim();
    assertThat(ChaosRepeatSubmission.sha256(bytes)).isEqualTo(expected);
    assertThat(JSON.readTree(bytes).path("pattern").asText()).contains("生命", "España", "가-힣");
    var source = JSON.readTree(bytes);
    assertThat(
            ChaosRepeatSubmission.sha256(
                (new String(bytes, StandardCharsets.UTF_8) + "\n")
                    .getBytes(StandardCharsets.UTF_8)))
        .isNotEqualTo(expected);
    assertThat(source.path("locale").asText()).isEqualTo("ko");
  }

  @Test
  void optionalFalseModifierFlagsRemainOptionalAtTheStrictHttpBoundary() throws Exception {
    for (boolean abyss : List.of(false, true)) {
      var body = request(abyss);
      removeFlags(body);
      body.put("pattern", "__no_possible_option__");
      body.put("maximumUses", 1000);
      var response = send(body, 200);
      assertThat(response.path("actualUses").intValue()).isEqualTo(1000);
    }
    var body = request(false);
    ((ObjectNode) body.path("state").path("item").path("explicits").get(0)).putNull("crafted");
    send(body, 422);
  }

  private void removeFlags(JsonNode node) {
    if (node.isObject() && node.has("modifierId") && node.has("values"))
      ((ObjectNode) node).remove(List.of("crafted", "fractured"));
    if (node.isContainerNode()) node.elements().forEachRemaining(this::removeFlags);
  }
}
