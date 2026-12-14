package com.poe2craft.craftingsupport.goal.api;

import static com.poe2craft.craftingsupport.testroutes.RouteFilmComparison.recommendations;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.poe2craft.bootstrap.http.GameIdTransport;
import com.poe2craft.configuration.BackendSettings;
import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalogIndex;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.goal.infrastructure.GoalDefinitionsLoader;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.application.CraftingOperations;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.QualityLimitRules;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchDefinitions;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.ids.GameIdCodec;
import com.poe2craft.shared.ids.GameIdMappings;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.SolarAmulet;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import com.poe2craft.shared.ruleset.api.RulesetBoundary;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 실제 목표 판정·경로 계산·HTTP 읽기 경계에 같은 제작 시작 요청을 넣어 검증한다. */
class TestRouteControllerTest {
  private static final String URL = "/api/v1/crafting/support/goal-filters/routes";
  private static final String LIFE = "base_maximum_life";
  private static final String CHAOS_RESISTANCE = "base_chaos_damage_resistance_%";

  /** HTTP 입력에 사용하는 작업대와 같은 검증된 카탈로그다. */
  private final ItemCatalog catalog = ItemCatalogLoader.loadDefault();

  /** 기본 설정과 예시 예산 0의 HTTP 요청에 같은 아이템·목표 카탈로그를 적용한다. */
  private final GoalCatalogIndex index =
      new GoalCatalogIndex(List.of(catalog), GoalDefinitionsLoader.load());

  private final ObjectMapper json = new ObjectMapper();
  private final ObjectNode body;
  private final MockMvc mvc;

  /** 주어진 탐색·예시 예산만 변경하여 운영과 동일한 컨트롤러를 사용한다. */
  private MockMvc mvc(BackendSettings.TestRoutes settings) {
    return mvc(settings, new WorkbenchSimulator(catalog, new CraftingEngine(catalog)));
  }

  private MockMvc mvc(BackendSettings.TestRoutes settings, WorkbenchSimulator simulator) {
    var workbench = mock(CraftingOperations.class);
    when(workbench.baseSimulator(any())).thenReturn(simulator);
    var service = new TestRouteService(workbench, new GoalFilterService(index), settings);
    return MockMvcBuilders.standaloneSetup(new TestRouteController(service, json))
        .setControllerAdvice(
            new GoalFilterErrors(), new GameIdTransport(json, BackendSettings.defaults()))
        .addFilters(new RulesetBoundary(json))
        .build();
  }

  TestRouteControllerTest() {
    mvc = mvc(BackendSettings.defaults().testRoutes());
    var initial = SolarAmulet.initial(catalog);
    var item =
        new ItemState(
            initial.snapshotId(),
            initial.baseItemId(),
            initial.itemLevel(),
            ItemState.Rarity.RARE,
            initial.implicits(),
            List.of(new ModifierInstance("amulet:prefix:rotund", Map.of(LIFE, 90L))),
            Set.of());
    var row =
        new GoalFilter.Entry(
            "life",
            GoalCatalogIndex.id("explicit", LIFE),
            "flat",
            new GoalFilter.Range(BigDecimal.valueOf(90), null),
            null,
            false);
    var goal =
        new GoalFilter(
            1,
            index.version(),
            new GoalFilter.General(
                item.baseItemId(),
                new GoalFilter.Range(null, null),
                List.of(ItemState.Rarity.RARE)),
            List.of(new GoalFilter.Group("group", GoalFilter.Type.AND, false, null, List.of(row))));
    body = json.valueToTree(Map.of("item", item, "goal", goal));
  }

  @Test
  void acceptsUnrelatedFracturedSuffixAndRemovesOnlyUnreservedExtras() throws Exception {
    var input = body.deepCopy();
    var item = (ObjectNode) input.required("item");
    item.withArray("explicits")
        .add(
            json.<JsonNode>valueToTree(
                new ModifierInstance(
                    "amulet:suffix:of-the-seal",
                    Map.of("base_cold_damage_resistance_%", 6L),
                    true)));
    item.withArray("explicits")
        .add(
            json.<JsonNode>valueToTree(
                new ModifierInstance(
                    "amulet:suffix:of-battle", Map.of("melee_skill_gem_level_+", 3L))));
    var ordinary = response(request(input));
    assertThat(ordinary.required("routes").valueStream())
        .anyMatch(route -> route.required("steps").isEmpty());
    var layout = ((ObjectNode) input.at("/goal/general")).putObject("layout");
    layout.put("minFreeSuffixes", 2);
    var limited = response(request(input));
    assertThat(limited.required("routes").valueStream())
        .anyMatch(
            route ->
                route.required("steps").size() == 1
                    && route.at("/steps/0/action").asText().equals("ANNULMENT"));
    for (var route : limited.required("routes")) {
      var indices = route.required("stateIndices");
      assertThat(indices.size()).isPositive();
      var end = limited.required("states").get(indices.get(indices.size() - 1).intValue());
      assertThat(
              end.required("explicits").valueStream().map(m -> m.required("modifierId").asText()))
          .containsExactlyInAnyOrder("amulet:prefix:rotund", "amulet:suffix:of-the-seal");
    }
    layout.put("minFreeSuffixes", 3);
    assertThat(response(request(input)).required("routes").isEmpty()).isTrue();
  }

  @Test
  void excludedHiddenSlotCanBeCleanedUpAndStillCountsWhileUnrevealed() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.required("item"))
        .putArray("desecrated")
        .add(
            json.<JsonNode>valueToTree(
                new ItemState.DesecratedSlot("s", ModifierDefinition.AffixType.SUFFIX, null)));
    ((ObjectNode) input.at("/goal/general")).putObject("layout").put("allowDesecrated", false);
    var view = response(request(input));
    assertThat(view.required("routes").valueStream())
        .anyMatch(r -> r.at("/steps/0/action").asText().equals("ANNULMENT"));
  }

  @Test
  void excludesCraftedAffixesOnlyInTheFinishedState() throws Exception {
    var input = body.deepCopy();
    var item = (ObjectNode) input.required("item");
    item.withArray("explicits")
        .add(
            json.<JsonNode>valueToTree(
                new ModifierInstance(
                    "amulet:suffix:of-the-seal",
                    Map.of("base_cold_damage_resistance_%", 6L),
                    false,
                    true)));
    ((ObjectNode) input.at("/goal/general")).putObject("layout").put("allowCrafted", false);
    var view = response(request(input));
    assertThat(view.required("routes").valueStream())
        .anyMatch(r -> r.at("/steps/0/action").asText().equals("ANNULMENT"));
    assertThat(view.required("routes").valueStream())
        .allMatch(
            r -> {
              var indices = r.required("stateIndices");
              return !indices.isEmpty()
                  && view.required("states")
                      .get(indices.get(indices.size() - 1).asInt())
                      .required("explicits")
                      .valueStream()
                      .noneMatch(m -> m.path("crafted").asBoolean());
            });
  }

  /** 제작·훼손 조건을 독립적으로 적용하며 포함은 해당 옵션을 강제하지 않는다. */
  @Test
  void finalLayoutAppliesIndependentPermissionFlags() {
    var initial = SolarAmulet.initial(catalog);
    var crafted =
        new ModifierInstance(
            "amulet:suffix:of-the-seal", Map.of("base_cold_damage_resistance_%", 6L), false, true);
    var state =
        new ItemState(
                initial.snapshotId(),
                initial.baseItemId(),
                initial.itemLevel(),
                ItemState.Rarity.RARE,
                initial.implicits(),
                List.of(crafted),
                Set.of())
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot("p", ModifierDefinition.AffixType.PREFIX, null)));
    for (boolean allowCrafted : new boolean[] {false, true})
      for (boolean allowDesecrated : new boolean[] {false, true}) {
        var layout = new GoalFilter.Layout(null, null, allowCrafted, allowDesecrated);
        assertThat(layout.violations(initial, catalog)).isZero();
        assertThat(layout.violations(state, catalog))
            .isEqualTo((allowCrafted ? 0 : 1) + (allowDesecrated ? 0 : 1));
      }
    assertThat(new GoalFilter.Layout(null, null, null, null).violations(state, catalog)).isZero();
  }

  private ResultActions request(ObjectNode data) throws Exception {
    return request(mvc, data);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3, 4})
  void minimumTierUsesModifierIdentityThroughTheRouteEndpoint(int tier) throws Exception {
    var input = tierGoal();
    var modifier =
        catalog.modifiers().values().stream()
            .filter(
                d ->
                    d.tier() == tier
                        && d.stats().stream().anyMatch(s -> s.id().equals(CHAOS_RESISTANCE)))
            .findFirst()
            .orElseThrow();
    long value = modifier.stats().getFirst().min();
    ((ObjectNode) input.required("item"))
        .putArray("explicits")
        .add(
            json.<JsonNode>valueToTree(
                new ModifierInstance(modifier.id(), Map.of(CHAOS_RESISTANCE, value), true)));
    var result = response(request(input));
    if (tier <= 3) {
      assertThat(result.required("routes").valueStream())
          .anyMatch(
              route ->
                  route.required("steps").isEmpty()
                      && route.required("probability").asDouble() == 1.0);
    } else {
      assertThat(result.required("routes").size()).isZero();
    }
    if (tier == 3) {
      assertThat(value).isLessThan(20);
      var row = (ObjectNode) input.at("/goal/groups/0/entries/0");
      row.remove("minimumTier");
      row.putObject("range").put("min", 20).putNull("max");
      assertThat(response(request(input)).required("routes").size()).isZero();
    }
  }

  @Test
  void tierRouteCandidatesOnlyContainEligibleModifiersAndRejectUndefinedTier() throws Exception {
    var input = tierGoal();
    ((ObjectNode) input.required("item")).putArray("explicits");
    var result = response(request(input));
    assertThat(result.required("routes").size()).isPositive();
    assertThat(
            result.required("routes").valueStream().flatMap(r -> r.required("steps").valueStream()))
        .noneMatch(step -> step.required("action").asText().equals("DIVINE"));
    var tiers =
        result
            .required("cards")
            .valueStream()
            .flatMap(card -> card.required("options").valueStream())
            .flatMap(option -> option.required("modifierIds").valueStream())
            .map(id -> catalog.find(id.asText()).orElseThrow().tier())
            .distinct()
            .toList();
    assertThat(tiers).containsExactlyInAnyOrder(1, 2, 3);
    ((ObjectNode) input.at("/goal/groups/0/entries/0")).put("minimumTier", 99);
    request(input)
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.issues[0].code").value("UNAVAILABLE_MINIMUM_TIER"));
  }

  private ObjectNode tierGoal() {
    var input = body.deepCopy();
    var row = (ObjectNode) input.at("/goal/groups/0/entries/0");
    row.put("statId", GoalCatalogIndex.id("explicit", CHAOS_RESISTANCE))
        .put("unit", "percent")
        .put("minimumTier", 3)
        .putObject("range")
        .putNull("min")
        .putNull("max");
    return input;
  }

  @Test
  void retainsDisabledTierFromAnotherBaseAndChecksItWhenEnabled() throws Exception {
    var input = body.deepCopy();
    var entries =
        (com.fasterxml.jackson.databind.node.ArrayNode) input.at("/goal/groups/0/entries");
    var saved =
        entries
            .addObject()
            .put("id", "previous")
            .put("statId", "hephaistos:v1:explicit:previous-base")
            .put("unit", "flat")
            .putNull("weight")
            .put("disabled", true)
            .put("minimumTier", 4);
    saved.putObject("range").putNull("min").putNull("max");
    assertThat(response(request(input)).required("routes").size()).isPositive();
    saved.put("disabled", false);
    request(input)
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.issues[0].code").value("UNAVAILABLE_MINIMUM_TIER"));
  }

  /** 서로 다른 예시 예산을 가진 컨트롤러에 동일한 원본 JSON을 보낸다. */
  private ResultActions request(MockMvc target, ObjectNode data) throws Exception {
    return target.perform(
        post(URL)
            .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsBytes(data)));
  }

  /** 예시를 생략해도 규칙 헤더를 거친 실제 응답의 완주 경로·확률·비용·아이템·본 탐색 진단은 동일하다. */
  @Test
  void branchExampleBudgetNeverChangesVerifiedSearchResults() throws Exception {
    var input = solarDefenceInput(true);
    var settings = BackendSettings.defaults().testRoutes();
    var disabled =
        mvc(
            new BackendSettings.TestRoutes(
                settings.lowBelow(), settings.highFrom(), settings.outcomeBudget(), 0));
    var withoutExamples =
        json.readTree(
            request(disabled, input)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.routes").isNotEmpty())
                .andExpect(jsonPath("$.diagnostics.branchExamples.used").value(0))
                .andExpect(jsonPath("$.diagnostics.branchExamples.budgetLimited").value(true))
                .andExpect(jsonPath("$.branchPoints").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    var withExamples =
        json.readTree(
            request(input)
                .andExpect(status().isOk())
                .andExpect(
                    jsonPath("$.diagnostics.branchExamples.budget")
                        .value(settings.branchExampleBudget()))
                .andExpect(
                    jsonPath("$.diagnostics.branchExamples.inputsEvaluated")
                        .value(org.hamcrest.Matchers.greaterThan(0)))
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    for (String path :
        List.of("/cards", "/routes", "/complete", "/coverageComplete", "/diagnostics/search"))
      assertThat(withExamples.at(path)).isEqualTo(withoutExamples.requiredAt(path));
    var verifiedStates = withoutExamples.required("states");
    for (int i = 0; i < verifiedStates.size(); i++)
      assertThat(withExamples.required("states").required(i)).isEqualTo(verifiedStates.get(i));
  }

  /** 양쪽 경계에 걸친 티어를 보존하고, 화면은 그 티어의 전체 수치 범위를 표시할 수 있다. */
  @Test
  void bothGoalBoundsIncludePartiallyOverlappingTiers() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.at("/goal/groups/0/entries/0/range")).put("min", 90).put("max", 111);
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cards[0].options[0].hasLowerBound").value(true))
        .andExpect(jsonPath("$.cards[0].options[0].hasUpperBound").value(true))
        .andExpect(
            jsonPath(
                "$.cards[0].options[0].modifierIds",
                org.hamcrest.Matchers.hasItems(
                    "ordinary:1.0:amulets:IncreasedLife6", "ordinary:1.0:amulets:IncreasedLife7")))
        .andExpect(
            jsonPath(
                "$.cards[0].options[0].modifierIds",
                org.hamcrest.Matchers.not(
                    org.hamcrest.Matchers.hasItem("ordinary:1.0:amulets:IncreasedLife8"))));
  }

  /** 상한이 있는 목표는 획득 탐색의 범위가 제한돼도 요청 처리는 완료된다. */
  @Test
  void finishedSearchReportsCoverageIndependently() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.path("item")).putArray("explicits");
    ((ObjectNode) input.at("/goal/groups/0/entries/0/range")).put("max", 111);
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.complete").value(true))
        .andExpect(jsonPath("$.coverageComplete").value(false));
  }

  /** 숨은 접미와 높은 접두가 있으면 좌측 절사는 접두를 교체한다. 자동 탐색과 등급 재생이 같은 경로를 계산한다. */
  @Test
  void searchesAndReplaysWhittlingWithALevelOneHiddenSlot() throws Exception {
    var input = body.deepCopy();
    var item = (ObjectNode) input.required("item");
    var lowerTier = catalog.find("amulet:prefix:healthy").orElseThrow();
    item.putArray("explicits")
        .add(
            json.<JsonNode>valueToTree(
                new ModifierInstance(
                    lowerTier.id(), Map.of(LIFE, lowerTier.stats().getFirst().min()))));
    item.putArray("desecrated")
        .add(
            json.<JsonNode>valueToTree(
                new ItemState.DesecratedSlot("open", ModifierDefinition.AffixType.SUFFIX, null)));
    ((ObjectNode) input.at("/goal/groups/0/entries/0/range")).put("min", 85);
    var search = response(request(input));
    assertThat(search.required("coverageComplete").booleanValue()).isTrue();
    var route =
        search
            .required("routes")
            .valueStream()
            .filter(
                r ->
                    r.required("steps").size() == 1
                        && r.at("/steps/0/action").asText().equals("CHAOS")
                        && r.at("/steps/0/omens").toString().contains("Omen_of_Sinistral_Erasure"))
            .findFirst()
            .orElseThrow();
    var after = search.required("states").required(route.at("/stateIndices/0").intValue());
    assertThat(after.required("explicits").findValuesAsText("modifierId"))
        .doesNotContain(lowerTier.id());
    assertThat(after.required("desecrated")).isEqualTo(item.required("desecrated"));
    var fixed = input.deepCopy();
    fixed.set("cardIndex", route.required("cardIndex"));
    var step =
        ((ObjectNode) route.at("/steps/0"))
            .deepCopy()
            .retain("action", "omens", "acquired", "lost");
    fixed.putArray("steps").add(step);
    var replay = response(grade(fixed));
    assertThat(replay.required("coverageComplete").booleanValue()).isTrue();
    assertThat(replay.required("routes")).hasSize(1);
    assertThat(replay.at("/routes/0/probability")).isEqualTo(route.required("probability"));
    assertThat(replay.required("states").required(replay.at("/routes/0/stateIndices/0").intValue()))
        .isEqualTo(after);
    // 절사 단독으로는 1레벨 마지막 미공개 슬롯이 먼저 소모되어 이 제작 기록으로 이어지지 않는다.
    step.putArray("omens").add("Omen_of_Whittling");
    grade(fixed)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.coverageComplete").value(true))
        .andExpect(jsonPath("$.routes").isEmpty());
    // 시작 접두까지 분열이면 그 계열의 높은 생명력 자체를 얻을 수 없다.
    ((ObjectNode) input.at("/item/explicits/0")).put("fractured", true);
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.coverageComplete").value(true))
        .andExpect(jsonPath("$.routes").isEmpty());
  }

  /** 82레벨 일반 태양의 목걸이에서 전체 방어 목표와 선택적인 명시 정신력 하한을 함께 설정한다. */
  private ObjectNode solarDefenceInput(boolean withSpirit) {
    var input = body.deepCopy();
    input.set("item", json.valueToTree(SolarAmulet.initial(catalog, 82, 15)));
    var entries = ((ObjectNode) input.at("/goal/groups/0")).putArray("entries");
    entries.add(
        json.<JsonNode>valueToTree(
            new GoalFilter.Entry(
                "defences",
                GoalCatalogIndex.id("explicit", "global_armour_evasion_energy_shield_+%"),
                "percent",
                new GoalFilter.Range(null, null),
                null,
                false)));
    if (withSpirit) {
      entries.add(
          json.<JsonNode>valueToTree(
              new GoalFilter.Entry(
                  "spirit",
                  GoalCatalogIndex.id("explicit", SolarAmulet.SPIRIT_STAT),
                  "flat",
                  new GoalFilter.Range(BigDecimal.valueOf(47), null),
                  null,
                  false)));
    }
    return input;
  }

  /** 동일한 HTTP 계약으로 목표 경로와 아이템 사전을 읽는다. */
  private JsonNode solarDefenceRoutes(boolean withSpirit) throws Exception {
    var response =
        request(solarDefenceInput(withSpirit)).andExpect(status().isOk()).andReturn().getResponse();
    return json.readTree(response.getContentAsByteArray());
  }

  /** 승급 결과에 상관없이 무징조 완벽한 강화 에센스가 유일한 목표를 확정으로 부여한다. */
  @Test
  void normalSolarAmuletHasGuaranteedGlobalDefencesAfterPromotion() throws Exception {
    var result = solarDefenceRoutes(false);
    assertThat(result.required("routes"))
        .anySatisfy(
            route -> {
              var steps = route.required("steps");
              assertThat(steps)
                  .extracting(s -> s.required("action").asText())
                  .containsExactly("TRANSMUTATION", "REGAL", "PERFECT_ESSENCE_ENHANCEMENT");
              assertThat(steps).allMatch(s -> s.required("omens").isEmpty());
              assertThat(route.required("probability").doubleValue()).isEqualTo(1d);
              assertThat(steps.get(2).at("/chance/probability").doubleValue()).isEqualTo(1d);
            });
  }

  /** 고정 정신력 +15와 별도로 명시 +47 이상과 전체 방어가 함께 붙은 세션에 확률을 반환한다. */
  @Test
  void normalSolarAmuletHasMeasuredRoutesForGlobalDefencesAndExplicitSpirit47() throws Exception {
    var result = solarDefenceRoutes(true);
    assertThat(result.required("routes"))
        .anySatisfy(
            route -> {
              var probability = route.required("probability");
              assertThat(probability.isNumber()).isTrue();
              assertThat(probability.doubleValue()).isGreaterThan(0d).isLessThanOrEqualTo(1d);
              var frames = route.required("stateIndices");
              var finalState =
                  result.required("states").required(frames.get(frames.size() - 1).intValue());
              assertThat(finalState.required("rarity").asText()).isEqualTo("RARE");
              assertThat(finalState.required("explicits"))
                  .anyMatch(m -> m.path("values").path(SolarAmulet.SPIRIT_STAT).asInt() >= 47)
                  .anyMatch(m -> m.path("values").has("global_armour_evasion_energy_shield_+%"));
            });
  }

  /** 기본 경로의 등급 하나만 바꾼 실제 HTTP 입력으로 선택 화폐와 결과 상태를 돌려받는다. */
  @Test
  void gradesOneExaltedStepWithoutReplacingTheMethodOrTrustingClientOdds() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.path("item")).putArray("explicits");
    ((ObjectNode) input.at("/goal/groups/0/entries/0/range")).putNull("min");
    input.put("cardIndex", 0);
    var step = input.putArray("steps").addObject();
    step.put("action", "GREATER_EXALTED");
    step.put("originalAction", "EXALTED");
    step.putArray("omens");
    step.putArray("acquired").add(1);
    step.putArray("lost");
    grade(input)
        .andExpect(status().isOk())
        .andExpect(header().string(RulesetBoundary.HEADER, RulesetBoundary.identity()))
        .andExpect(jsonPath("$.routes.length()").value(1))
        .andExpect(jsonPath("$.routes[0].steps[0].action").value("GREATER_EXALTED"))
        .andExpect(jsonPath("$.diagnostics.branchExamples").doesNotExist())
        .andExpect(jsonPath("$.routes[0].steps[0].originalAction").doesNotExist())
        .andExpect(jsonPath("$.routes[0].steps[0].chance.probability").isNumber())
        .andExpect(jsonPath("$.routes[0].steps[0].reachChance.probability").isNumber())
        .andExpect(jsonPath("$.routes[0].stateIndices.length()").value(1));
    step.putArray("acquired");
    grade(input).andExpect(status().isBadRequest());
    step.putArray("acquired").add(1);
    step.put("originalAction", "CHAOS");
    grade(input).andExpect(status().isBadRequest());
    step.remove("originalAction");
    step.put("maxUses", 1000);
    grade(input).andExpect(status().isBadRequest());
    step.remove("maxUses");
    step.put("probability", 1);
    grade(input).andExpect(status().isBadRequest());
  }

  /** 합법적인 화폐여도 정해 둔 단계의 획득 기록과 맞지 않으면 다른 경로를 돌려주지 않는다. */
  @Test
  void unavailableFixedMethodDoesNotGenerateAlternativeRoutes() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.path("item")).putArray("explicits");
    input.put("cardIndex", 0);
    var step = input.putArray("steps").addObject();
    step.put("action", "PERFECT_REGAL");
    step.putArray("omens");
    step.putArray("acquired").add(1);
    step.putArray("lost");
    grade(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.complete").value(true))
        .andExpect(jsonPath("$.routes").isEmpty());
  }

  /** 같은 등급의 카오스라도 1회 적중과 최대 1,000회 내 적중을 구분해 반환한다. */
  @Test
  void repeatedChaosKeepsItsSingleUseOddsAndRecomputesConsumptionAtTheSelectedGrade()
      throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.path("item"))
        .withArray("explicits")
        .removeAll()
        .add(
            json.valueToTree(
                new ModifierInstance(
                    "amulet:suffix:of-the-seal", Map.of("base_cold_damage_resistance_%", 6L))));
    ((ObjectNode) input.at("/goal/groups/0/entries/0/range")).putNull("min");
    input.put("cardIndex", 0);
    var step = input.putArray("steps").addObject();
    step.put("action", "GREATER_CHAOS").put("maxUses", 1000);
    step.putArray("omens");
    step.putArray("acquired").add(1);
    step.putArray("lost");
    var result =
        grade(input)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.routes.length()").value(1))
            .andExpect(jsonPath("$.routes[0].steps[0].maxUses").value(1000))
            .andReturn()
            .getResponse();
    var route = json.readTree(result.getContentAsByteArray()).at("/routes/0");
    var single = route.at("/steps/0/chance/probability").doubleValue();
    assertThat(single).isStrictlyBetween(0d, 1d);
    assertThat(route.get("probability").doubleValue())
        .isGreaterThan(single)
        .isLessThanOrEqualTo(1d);
    assertThat(route.at("/steps/0/expectedUses").doubleValue()).isBetween(1d, 1000d);
    step.put("maxUses", 1001);
    grade(input).andExpect(status().isBadRequest());
    step.remove("maxUses");
    step.put("repeatUntilHit", true).put("repeatTarget", 1);
    grade(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[0].steps[0].repeatUntilHit").value(true))
        .andExpect(jsonPath("$.routes[0].steps[0].repeatTarget").value(1))
        .andExpect(jsonPath("$.routes[0].steps[0].chance.probability").value(1d))
        .andExpect(jsonPath("$.routes[0].steps[0].maxUses").doesNotExist());
    step.put("repeatTarget", 2);
    grade(input).andExpect(status().isBadRequest());
  }

  /** 5개 기존 옵션과 마지막 미공개 접두 칸을 넣고, +85~99 생명력 한 티어에 해당하는 목표를 만든다. */
  private ObjectNode hiddenLifeRequest(int minimum, int maximum) {
    var input = body.deepCopy();
    var item = (ObjectNode) input.get("item");
    var mods = item.putArray("explicits");
    for (var stat :
        List.of(
            "base_maximum_mana",
            "base_maximum_energy_shield",
            "base_chaos_damage_resistance_%",
            "base_cold_damage_resistance_%",
            "base_fire_damage_resistance_%")) {
      var definition =
          catalog.modifiers().values().stream()
              .filter(
                  d ->
                      d.weight() > 0
                          && d.stats().size() == 1
                          && d.stats().getFirst().id().equals(stat))
              .min(java.util.Comparator.comparingInt(ModifierDefinition::requiredItemLevel))
              .orElseThrow();
      mods.add(
          json.valueToTree(
              new ModifierInstance(
                  definition.id(), Map.of(stat, definition.stats().getFirst().min()))));
    }
    item.putArray("desecrated")
        .addObject()
        .put("id", "hidden-prefix")
        .put("side", "PREFIX")
        .putNull("modifierId");
    ((ObjectNode) input.at("/goal/groups/0/entries/0/range"))
        .put("min", minimum)
        .put("max", maximum);
    return input;
  }

  /** 기존 슬롯에서는 적격한 생명력 티어를 한 번에 공개하고, 원래 다섯 옵션과 입력한 수치 기준을 보존한다. */
  @Test
  void revealsAtTheTierFloorAndUsesDivineForAnInteriorValue() throws Exception {
    var input = hiddenLifeRequest(80, 99);
    var data =
        json.readTree(
            request(input)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray());
    assertThat(data.at("/cards/0/options/0/modifierIds"))
        .extracting(id -> id.asText())
        .containsExactly("ordinary:1.0:amulets:IncreasedLife6");
    assertThat(data.required("routes"))
        .allSatisfy(
            route ->
                assertThat(route.required("steps"))
                    .allMatch(step -> !step.path("omens").toString().contains("Omen_of_Light")));
    var direct =
        java.util.stream.StreamSupport.stream(data.required("routes").spliterator(), false)
            .filter(
                r ->
                    r.path("steps").size() == 1
                        && r.at("/steps/0/action").asText().equals("REVEAL"))
            .findFirst()
            .orElseThrow();
    assertThat(direct.required("probability").doubleValue()).isEqualTo(1d);
    assertThat(direct.at("/steps/0/chance/probability").doubleValue()).isEqualTo(1d);
    assertThat(direct.at("/steps/0").has("maxUses")).isFalse();
    var end = data.required("states").required(direct.at("/stateIndices/0").asInt());
    assertThat(end.at("/desecrated/0/modifierId").asText())
        .isEqualTo("ordinary:1.0:amulets:IncreasedLife6");
    assertThat(end.required("explicits"))
        .hasSize(6)
        .anySatisfy(
            mod -> {
              assertThat(mod.get("modifierId").asText())
                  .isEqualTo("ordinary:1.0:amulets:IncreasedLife6");
              assertThat(mod.at("/values/base_maximum_life").intValue()).isEqualTo(80);
            });
    var storedMods = json.treeToValue(end.required("explicits"), ModifierInstance[].class);
    var startMods = json.treeToValue(input.at("/item/explicits"), ModifierInstance[].class);
    assertThat(storedMods).contains(startMods);
    // +90만 요구하면 공개 시 +80에서 시작한다. 이후 Divine 한 번의 적중률은 1/20이다.
    var exact = hiddenLifeRequest(90, 90);
    exact.put("cardIndex", 0);
    var reveal = exact.putArray("steps").addObject();
    reveal.put("action", "REVEAL").putArray("omens");
    reveal.putArray("acquired").add(1);
    reveal.putArray("lost");
    grade(exact).andExpect(status().isOk()).andExpect(jsonPath("$.routes").isEmpty());
    var divine = exact.withArray("steps").addObject();
    divine.put("action", "DIVINE");
    divine.putArray("omens");
    divine.putArray("acquired");
    divine.putArray("lost");
    var graded =
        grade(exact)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.routes.length()").value(1))
            .andExpect(jsonPath("$.routes[0].steps[0].chance.probability").value(1d))
            .andExpect(jsonPath("$.routes[0].steps[0].reachChance.probability").value(1d))
            .andExpect(jsonPath("$.routes[0].steps[1].chance.probability").value(1d / 20d))
            .andExpect(jsonPath("$.routes[0].steps[1].reachChance.probability").value(1d))
            .andExpect(jsonPath("$.routes[0].steps[1].expectedUses").value(20d))
            .andReturn()
            .getResponse();
    var replay = json.readTree(graded.getContentAsByteArray());
    var witness =
        replay.required("states").required(replay.at("/routes/0/stateIndices/1").intValue());
    assertThat(witness.required("explicits"))
        .anyMatch(
            mod ->
                mod.path("modifierId").asText().equals("ordinary:1.0:amulets:IncreasedLife6")
                    && mod.path("values").path(LIFE).intValue() == 90);
    // 과거 반복 공개 표기는 신규 고정 경로 입력으로 받아들이지 않는다.
    reveal.put("maxUses", 1000);
    grade(exact).andExpect(status().isBadRequest());
  }

  /** 과거의 빛·소멸 → 새 뼈 → 공개 순서는 재생 요청으로 보내도 동일 아이템에서 실행할 후보가 없다. */
  @Test
  void replayCannotInsertAnAnnulWithLightBeforeTheReveal() throws Exception {
    var input = hiddenLifeRequest(85, 99);
    input.put("cardIndex", 0);
    var steps = input.putArray("steps");
    for (var action : List.of("ANNULMENT", "Preserved_Collarbone", "REVEAL")) {
      var step = steps.addObject();
      step.put("action", action);
      var omens = step.putArray("omens");
      if (action.equals("ANNULMENT")) omens.add("Omen_of_Light");
      var acquired = step.putArray("acquired");
      if (action.equals("REVEAL")) acquired.add(1);
      step.putArray("lost");
    }
    grade(input).andExpect(status().isOk()).andExpect(jsonPath("$.routes").isEmpty());
  }

  /** 분열 결과가 빠졌거나 일반 화폐 단계에 분열 대상을 넣은 고정 경로는 재생하지 않는다. */
  @Test
  void fixedReplayRequiresAnObservedModifierOnlyOnTheFracturingStep() throws Exception {
    var input = hiddenLifeRequest(85, 99);
    input.put("cardIndex", 0);
    var step = input.putArray("steps").addObject();
    step.put("action", "FRACTURING");
    step.putArray("omens");
    step.putArray("acquired");
    step.putArray("lost");
    grade(input).andExpect(status().isBadRequest());
    step.put("action", "EXALTED");
    step.put("fracturedModifierId", "amulet:prefix:rotund");
    grade(input).andExpect(status().isBadRequest());
  }

  /** 같은 에센스와 목표 번호라도 원래 명시 옵션과 미공개 슬롯 중 무엇이 교체됐는지 별도로 재생한다. */
  @Test
  void replaysTheObservedHiddenSlotRemovalWithItsOwnProbability() throws Exception {
    var input = body.deepCopy();
    var original = input.at("/item/explicits/0/modifierId").textValue();
    ((ObjectNode) input.required("item"))
        .putArray("desecrated")
        .addObject()
        .put("id", "hidden")
        .put("side", "PREFIX")
        .putNull("modifierId");
    ((ObjectNode) input.at("/goal/groups/0"))
        .putArray("entries")
        .add(
            json.valueToTree(
                new GoalFilter.Entry(
                    "global",
                    GoalCatalogIndex.id("explicit", "global_armour_evasion_energy_shield_+%"),
                    "percent",
                    new GoalFilter.Range(null, null),
                    null,
                    false)));
    String essence = "PERFECT_ESSENCE_ENHANCEMENT";
    var result = response(request(input));
    var observed = new java.util.HashSet<Boolean>();
    for (var route : result.required("routes")) {
      if (route.required("steps").size() != 1) continue;
      var step = route.at("/steps/0");
      if (!essence.equals(step.path("action").textValue()) || !step.required("omens").isEmpty())
        continue;
      assertThat(step.required("acquired")).isEqualTo(json.createArrayNode().add(1));
      assertThat(step.required("lost")).isEmpty();
      assertThat(step.at("/chance/probability").doubleValue()).isEqualTo(0.5);
      assertThat(route.required("probability").doubleValue()).isEqualTo(0.5);
      boolean consumed = step.path("consumedDesecratedSlot").asBoolean();
      assertThat(step.has("consumedDesecratedSlot")).isEqualTo(consumed);
      assertThat(observed.add(consumed)).isTrue();
      var state = result.required("states").required(route.at("/stateIndices/0").intValue());
      assertThat(state.path("desecrated").isEmpty()).isEqualTo(consumed);
      assertThat(state.required("explicits").findValuesAsText("modifierId").contains(original))
          .isEqualTo(consumed);

      input.set("cardIndex", route.required("cardIndex"));
      var fixedStep =
          ((ObjectNode) step)
              .deepCopy()
              .retain("action", "omens", "acquired", "lost", "consumedDesecratedSlot");
      input.putArray("steps").add(fixedStep);
      var replay = response(grade(input));
      assertThat(replay.required("routes")).hasSize(1);
      assertThat(replay.at("/routes/0/probability").doubleValue()).isEqualTo(0.5);
      assertThat(
              replay.required("states").required(replay.at("/routes/0/stateIndices/0").intValue()))
          .isEqualTo(state);
      if (!consumed) {
        fixedStep.put("consumedDesecratedSlot", false);
        assertThat(response(grade(input))).isEqualTo(replay);
      }
    }
    assertThat(observed).containsExactlyInAnyOrder(false, true);
    var invalid = (ObjectNode) input.at("/steps/0");
    invalid.put("consumedDesecratedSlot", "true");
    grade(input).andExpect(status().isBadRequest());
    invalid.putNull("consumedDesecratedSlot");
    grade(input).andExpect(status().isBadRequest());
    invalid.put("consumedDesecratedSlot", true).put("action", "REVEAL");
    grade(input).andExpect(status().isBadRequest());
  }

  /** 사용자가 선택한 화폐 등급의 고정 경로만 재검증하는 API에 JSON을 보낸다. */
  private ResultActions grade(ObjectNode data) throws Exception {
    return mvc.perform(
        post(URL + "/grade")
            .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsBytes(data)));
  }

  /** 이미 만족한 일반 조건에 활성 Total 행이 더 있으면 부분 목표로 경로를 만들지 않는다. */
  @Test
  void retiredTotalStopsRouteCreationBeforeTheAlreadySatisfiedShortcut() throws Exception {
    var input = body.deepCopy();
    var entries =
        (com.fasterxml.jackson.databind.node.ArrayNode) input.at("/goal/groups/0/entries");
    var total = ((ObjectNode) entries.get(0)).deepCopy();
    total.put("id", "saved-total").put("statId", GoalCatalogIndex.id("pseudo", "total_strength"));
    entries.add(total);
    request(input)
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.issues[0].code").value("RETIRED_TOTAL_GOAL"));
    total.put("disabled", true);
    request(input).andExpect(status().isOk()).andExpect(jsonPath("$.routes[0].steps").isEmpty());
  }

  @Test
  void aSatisfiedGoalWithOmittedOptionalFlagsHasAZeroActionRoute() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.path("item")).remove("qualityInfused");
    var affix = (ObjectNode) input.path("item").path("explicits").get(0);
    affix.remove(List.of("fractured", "crafted"));
    request(input)
        .andExpect(status().isOk())
        .andExpect(header().string(RulesetBoundary.HEADER, RulesetBoundary.identity()))
        .andExpect(jsonPath("$.cards").isNotEmpty())
        .andExpect(jsonPath("$.routes[0].probability").value(1d))
        .andExpect(jsonPath("$.routes[0].order").isEmpty())
        .andExpect(jsonPath("$.routes[0].steps").isEmpty());
  }

  /** 목표 외 분열 옵션은 자리를 쓰며, 자유 자리 조건이 허용하면 완성 상태에 유지한다. */
  @Test
  void anUnrelatedFractureFitsUnlessItsSlotMustBeFree() throws Exception {
    var input = body.deepCopy();
    var item = (ObjectNode) input.path("item");
    item.withArray("explicits")
        .add(
            json.valueToTree(
                new ModifierInstance(
                    "amulet:suffix:of-the-seal",
                    Map.of("base_cold_damage_resistance_%", 6L),
                    true)));
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.complete").value(true))
        .andExpect(jsonPath("$.routes[0].probability").value(1d))
        .andExpect(jsonPath("$.routes[0].steps").isEmpty());

    ((ObjectNode) input.at("/goal/general")).putObject("layout").put("minFreeSuffixes", 3);
    request(input).andExpect(status().isOk()).andExpect(jsonPath("$.routes").isEmpty());
  }

  /** 기존 최소 품질 요청도 활성 옵션의 원래 수치와 함께 판정한다. */
  @Test
  void historicalMinimumQualityCanBeCombinedWithAnAffix() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.path("goal").path("general")).put("quality", 5);
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[0].probability").value(1d))
        .andExpect(
            jsonPath("$.routes[0].steps[0].action")
                .value(org.hamcrest.Matchers.startsWith("CATALYST_")));
  }

  /** 활성 NOT은 새 탐색에서 거절하고 저장된 NOT의 고정 경로는 기존 판정으로 읽는다. */
  @Test
  void onlyNewSearchRejectsNonAndGroups() throws Exception {
    var input = body.deepCopy();
    var group = (ObjectNode) input.path("goal").path("groups").get(0);
    group.put("type", "NOT");
    ((ObjectNode) group.path("entries").get(0).path("range")).put("min", 1);
    request(input)
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.issues[0].path").value("/goal/groups/0/type"))
        .andExpect(jsonPath("$.issues[0].code").value("AND_GROUP_REQUIRED"));
    input.put("cardIndex", 0);
    input.putArray("steps");
    grade(input).andExpect(status().isOk());
  }

  /** 생명력 기폭제가 붙은 분열 생명력 90은 표시 보정 전 원래 수치로만 인정한다. */
  @Test
  void typedStartingQualityPreservesRawAffixGoalAndTierSelection() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.at("/item"))
        .putObject("catalystQuality")
        .put("type", "FLESH")
        .put("amount", 40);
    ((ObjectNode) input.at("/item/explicits/0")).put("fractured", true);
    ((ObjectNode) input.at("/goal/general")).put("quality", 40);
    input.put("qualityCatalyst", "Flesh_Catalyst");
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[0].steps").isEmpty())
        .andExpect(jsonPath("$.routes[0].probability").value(1d));
    ((ObjectNode) input.at("/goal/groups/0/entries/0/range")).put("min", 91);
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cards").isEmpty())
        .andExpect(jsonPath("$.complete").value(true));
  }

  /** 지정 기폭제로 품질 40에 도달했고 균열의 상한 접두만 남은 희귀 아이템이다. */
  private ObjectNode alreadyAtFortyWithCap() {
    var input = qualityOnlyRequest();
    ((ObjectNode) input.at("/goal/general")).put("quality", 40);
    input.put("qualityCatalyst", "Flesh_Catalyst");
    var item = (ObjectNode) input.path("item");
    item.putObject("catalystQuality").put("type", "FLESH").put("amount", 40);
    item.putArray("explicits")
        .add(
            json.valueToTree(
                new ModifierInstance(
                    QualityLimitRules.BREACH_ID,
                    Map.of(QualityLimitRules.STAT_ID, 20L),
                    false,
                    true)));
    return input;
  }

  /** 빈 목표 카드에서는 이미 품질 40이어도 남은 접두를 제거하며, 그 전에 끝낸 등급 재생은 성공하지 않는다. */
  @Test
  void qualityOnlyAtFortyStillRemovesTheCapInSearchAndGradeReplay() throws Exception {
    var input = alreadyAtFortyWithCap();
    var result = response(request(input));
    assertThat(result.at("/cards/0/options")).isEmpty();
    assertThat(result.required("routes"))
        .isNotEmpty()
        .allSatisfy(
            route -> {
              assertThat(route.required("steps"))
                  .singleElement()
                  .satisfies(
                      step -> assertThat(step.required("action").asText()).isEqualTo("ANNULMENT"));
              var state =
                  result.required("states").required(route.at("/stateIndices/0").intValue());
              assertThat(state.required("explicits")).isEmpty();
              assertThat(state.path("catalystQuality"))
                  .isEqualTo(input.at("/item/catalystQuality"));
            });

    input.put("cardIndex", 0);
    var steps = input.putArray("steps");
    grade(input).andExpect(status().isOk()).andExpect(jsonPath("$.routes").isEmpty());
    var cleanup = steps.addObject();
    cleanup.put("action", "ANNULMENT");
    cleanup.putArray("omens");
    cleanup.putArray("acquired");
    cleanup.putArray("lost");
    grade(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[0].steps[0].action").value("ANNULMENT"))
        .andExpect(jsonPath("$.routes[0].probability").value(1d));
  }

  /** 품질 40과 현재 상한 접두를 모두 유지하도록 요청한다. */
  private ObjectNode explicitlyTargetedCapAtForty() {
    var input = alreadyAtFortyWithCap();
    var row =
        new GoalFilter.Entry(
            "cap",
            GoalCatalogIndex.id("explicit", QualityLimitRules.STAT_ID),
            "percent",
            new GoalFilter.Range(null, null),
            null,
            false);
    ((ObjectNode) input.path("goal"))
        .withArray("groups")
        .add(
            json.valueToTree(
                new GoalFilter.Group("keep-cap", GoalFilter.Type.AND, false, null, List.of(row))));
    return input;
  }

  /** 상한 옵션 자체를 명시적으로 선택한 목표에서는 이미 보유한 상한과 품질 40을 그대로 인정한다. */
  @Test
  void explicitlyTargetedCapMayRemainAtForty() throws Exception {
    var input = explicitlyTargetedCapAtForty();
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[0].steps").isEmpty())
        .andExpect(jsonPath("$.routes[0].probability").value(1d));
    input.put("cardIndex", 0);
    input.putArray("steps");
    grade(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[0].steps").isEmpty())
        .andExpect(jsonPath("$.routes[0].probability").value(1d));
  }

  /** 현재 API 요청이 성공하면 JSON 응답을 읽는다. */
  private JsonNode response(ResultActions call) throws Exception {
    return json.readTree(
        call.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
  }

  /** 같은 목걸이에 이른 여러 제작 순서가 마지막 디바인 열거 예산을 반복 소진하지 않는다. */
  @Test
  void repeatedDivineStatesCompleteTheQualityAmuletSearch() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.required("item")).putArray("explicits");
    ((ObjectNode) input.at("/goal/general")).put("quality", 40);
    input.put("qualityCatalyst", "Necrotic_Catalyst");
    var entries = ((ObjectNode) input.at("/goal/groups/0")).putArray("entries");
    for (var stat :
        List.of(
            SolarAmulet.SPIRIT_STAT,
            "minion_skill_gem_level_+",
            "global_armour_evasion_energy_shield_+%",
            "base_chaos_damage_resistance_%")) {
      var row = ((ObjectNode) body.at("/goal/groups/0/entries/0")).deepCopy();
      row.put("id", stat)
          .put("statId", GoalCatalogIndex.id("explicit", stat))
          .put("unit", stat.endsWith("%") ? "percent" : "flat");
      var range = (ObjectNode) row.required("range");
      switch (stat) {
        case SolarAmulet.SPIRIT_STAT -> range.put("min", 47);
        case "minion_skill_gem_level_+" -> range.put("min", 3);
        case "base_chaos_damage_resistance_%" -> range.put("min", 23);
        default -> range.putNull("min");
      }
      entries.add(row);
    }
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.coverageComplete").value(true))
        .andExpect(jsonPath("$.diagnostics.search.budgetSkippedStates").value(0))
        // 이 4목표에서는 마지막 공개·디바인만 남으므로 분열이 후속 제거 위험을 줄일 수 없다.
        .andExpect(jsonPath("$.routes[?(@.fractureStrategy)]").isEmpty())
        .andExpect(jsonPath("$.routes[0].steps[-1].action").value("DIVINE"))
        .andExpect(jsonPath("$.routes[0].steps[-1].maxUses").value(1000));
  }

  /** 보존된 접미가 소모된 결과를 재생해 같은 베이스의 새 뼈와 공개까지 확인한다. */
  @Test
  void reopensConsumedSuffixAndRevealsChaosResistance() throws Exception {
    var input = body.deepCopy();
    var held =
        List.of(
            new ModifierInstance("amulet:prefix:countess", Map.of(SolarAmulet.SPIRIT_STAT, 47L)),
            new ModifierInstance("amulet:suffix:of-battle", Map.of("melee_skill_gem_level_+", 3L)),
            new ModifierInstance(
                "amulet:suffix:of-haast", Map.of("base_cold_damage_resistance_%", 41L)));
    ((ObjectNode) input.required("item")).set("explicits", json.valueToTree(held));
    var rows = ((ObjectNode) input.at("/goal/groups/0")).putArray("entries");
    for (var stat :
        List.of(
            SolarAmulet.SPIRIT_STAT,
            "global_armour_evasion_energy_shield_+%",
            "base_chaos_damage_resistance_%",
            "melee_skill_gem_level_+",
            "base_cold_damage_resistance_%")) {
      var row = ((ObjectNode) body.at("/goal/groups/0/entries/0")).deepCopy();
      row.put("id", stat)
          .put("statId", GoalCatalogIndex.id("explicit", stat))
          .put("unit", stat.endsWith("%") ? "percent" : "flat");
      var range = (ObjectNode) row.required("range");
      if (stat.equals(SolarAmulet.SPIRIT_STAT)) range.put("min", 47);
      else if (stat.equals("melee_skill_gem_level_+")) range.put("min", 3);
      else if (stat.equals("base_cold_damage_resistance_%")) range.put("min", 41);
      else range.putNull("min");
      rows.add(row);
    }
    // 같은 베이스에 품질 40까지 요구하면 기존 목표가 실제 교체 위험에 놓여 분열에 이득이 있다.
    var qualitySearch = input.deepCopy();
    ((ObjectNode) qualitySearch.at("/goal/general")).put("quality", 40);
    var searched = response(request(qualitySearch));
    var settings = BackendSettings.defaults().testRoutes();
    var reference =
        mvc(new BackendSettings.TestRoutes(settings.lowBelow(), settings.highFrom(), 1_000_000, 0));
    var verified = response(request(reference, qualitySearch));
    assertThat(verified.path("coverageComplete").asBoolean())
        .as("Reference search diagnostics: %s", verified.path("diagnostics"))
        .isTrue();
    assertThat(verified.at("/diagnostics/search/budgetSkippedStates").intValue()).isZero();
    assertThat(searched.required("cards")).isEqualTo(verified.required("cards"));
    // Unexamined post-fracture suffixes can change the representative for a probability tie.
    // The ordinary films and every recommended fracture outcome must agree with a full search.
    assertThat(recommendations(searched)).isEqualTo(recommendations(verified));
    if (searched.at("/diagnostics/search/budgetSkippedStates").intValue() > 0)
      assertThat(searched.path("coverageComplete").asBoolean()).isFalse();
    assertThat(searched.at("/diagnostics/search/actions/FRACTURING/accepted").intValue())
        .isPositive();
    assertThat(searched.required("routes")).anyMatch(route -> route.hasNonNull("fractureStrategy"));

    // 정신력 분열 후 모든 후속 단계가 보장된 완주 이력은 1/3이며, 전략은 다른 분열 결과도 포함한다.
    assertThat(searched.required("routes"))
        .anyMatch(
            route -> {
              var strategy = route.path("fractureStrategy");
              if (strategy.isMissingNode()) return false;
              var fracture = route.required("steps").get(strategy.required("stepIndex").intValue());
              return fracture.path("fracturedModifierId").asText().equals("amulet:prefix:countess")
                  && Math.abs(fracture.at("/chance/probability").asDouble() - 1.0 / 3) < 1e-10
                  && Math.abs(route.path("probability").asDouble() - 1.0 / 3) < 1e-10
                  && strategy.at("/successChance/probability").asDouble()
                      > route.path("probability").asDouble();
            });

    input.put("cardIndex", 0);
    var steps = input.putArray("steps");
    var bone =
        Map.of(
            "action",
            "Preserved_Collarbone",
            "omens",
            List.of("Omen_of_Dextral_Necromancy"),
            "acquired",
            List.of(),
            "lost",
            List.of());
    steps.add(json.<JsonNode>valueToTree(bone));
    steps.add(
        json.<JsonNode>valueToTree(
            Map.of(
                "action",
                "FRACTURING",
                "fracturedModifierId",
                "amulet:suffix:of-battle",
                "omens",
                List.of(),
                "acquired",
                List.of(),
                "lost",
                List.of())));
    steps.add(
        json.<JsonNode>valueToTree(
            Map.of(
                "action",
                "PERFECT_ESSENCE_ENHANCEMENT",
                "omens",
                List.of("Omen_of_Dextral_Crystallisation"),
                "acquired",
                List.of(2),
                "lost",
                List.of(),
                "consumedDesecratedSlot",
                true)));
    steps.add(json.<JsonNode>valueToTree(bone));
    steps.add(
        json.<JsonNode>valueToTree(
            Map.of(
                "action",
                "REVEAL",
                "omens",
                List.of(),
                "acquired",
                List.of(3),
                "lost",
                List.of())));
    var result = response(grade(input));
    assertThat(result.required("routes")).hasSize(1);
    assertThat(result.at("/routes/0/probability").asDouble())
        .isCloseTo(1.0 / 6, org.assertj.core.data.Offset.offset(1e-12));
    assertThat(result.at("/routes/0/steps/2/consumedDesecratedSlot").asBoolean()).isTrue();
  }

  /** 디바인 소모를 줄이는 분열은 추천에서 제외하되 실제로 지정한 분열 결과와 전후 디바인은 재생할 수 있다. */
  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(ints = {47, 50})
  void rejectsDivineOnlyFractureBenefitAndReplaysEachProtectedModifier(int initialSpirit)
      throws Exception {
    var held =
        List.of(
            new ModifierInstance(
                "amulet:prefix:countess", Map.of(SolarAmulet.SPIRIT_STAT, (long) initialSpirit)),
            new ModifierInstance("amulet:prefix:athlete-s", Map.of(LIFE, 149L)),
            new ModifierInstance(
                "amulet:suffix:of-tzteosh", Map.of("base_fire_damage_resistance_%", 45L)));
    var input = body.deepCopy();
    ((ObjectNode) input.required("item")).set("explicits", json.valueToTree(held));
    var rows = ((ObjectNode) input.at("/goal/groups/0")).putArray("entries");
    var minima =
        Map.of(
            SolarAmulet.SPIRIT_STAT,
            50,
            LIFE,
            149,
            "base_fire_damage_resistance_%",
            45,
            "base_cold_damage_resistance_%",
            45);
    minima.forEach(
        (stat, min) -> {
          var row = ((ObjectNode) body.at("/goal/groups/0/entries/0")).deepCopy();
          row.put("id", stat)
              .put("statId", GoalCatalogIndex.id("explicit", stat))
              .put("unit", stat.endsWith("%") ? "percent" : "flat");
          ((ObjectNode) row.required("range")).put("min", min);
          rows.add(row);
        });
    var result = response(request(input));
    // 네 티어 수치 범위는 4·30·5·5다. 분열하면 해당 티어의 최댓값은 1,000회 재굴림 동안 유지된다.
    var denominators =
        Map.of(
            "amulet:prefix:countess",
            750,
            "amulet:prefix:athlete-s",
            100,
            "amulet:suffix:of-tzteosh",
            600);
    double baseline = 1 - Math.pow(1 - 1.0 / 3000, 1000);
    assertThat(result.required("routes"))
        .isNotEmpty()
        .noneMatch(route -> route.hasNonNull("fractureStrategy"));
    assertThat(result.at("/routes/0/probability").doubleValue())
        .isCloseTo(baseline, org.assertj.core.data.Offset.offset(1e-12));
    boolean needsDivine = initialSpirit < 50;
    double prepared = needsDivine ? 1 - Math.pow(599.0 / 600, 1000) : 1;
    int fractureIndex = needsDivine ? 2 : 1;
    var workbench = new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
    for (var id : denominators.keySet()) {
      var fixed = input.deepCopy();
      fixed.put("cardIndex", 0);
      var selected = fixed.putArray("steps");
      for (var step : result.at("/routes/0/steps")) {
        if (step.path("action").asText().equals("REVEAL")) {
          if (needsDivine) selected.addObject().put("action", "DIVINE").putArray("omens");
          var lock =
              selected.addObject().put("action", "FRACTURING").put("fracturedModifierId", id);
          lock.putArray("omens");
        }
        selected.add(((ObjectNode) step).deepCopy().retain("action", "omens", "acquired", "lost"));
      }
      for (var step : selected) {
        ((ObjectNode) step).withArray("acquired");
        ((ObjectNode) step).withArray("lost");
      }
      var replay = response(grade(fixed));
      assertThat(replay.required("routes")).hasSize(1);
      var route = replay.at("/routes/0");
      var steps = route.required("steps");
      assertThat(steps)
          .extracting(step -> step.required("action").asText())
          .containsExactlyElementsOf(
              needsDivine
                  ? List.of("Preserved_Collarbone", "DIVINE", "FRACTURING", "REVEAL", "DIVINE")
                  : List.of("Preserved_Collarbone", "FRACTURING", "REVEAL", "DIVINE"));
      if (needsDivine) {
        assertThat(steps.get(1).at("/chance/probability").asDouble()).isEqualTo(1.0 / 600);
        assertThat(steps.get(1).required("expectedUses").asDouble())
            .isCloseTo(prepared * 600, org.assertj.core.data.Offset.offset(1e-10));
      }
      var fracture = steps.get(fractureIndex);
      double conditional = 1 - Math.pow(1 - 1.0 / denominators.get(id), 1000);
      var tolerance = org.assertj.core.data.Offset.offset(1e-12);
      assertThat(fracture.at("/chance/probability").doubleValue()).isCloseTo(1.0 / 3, tolerance);
      assertThat(route.required("probability").doubleValue())
          .isCloseTo(conditional * prepared / 3, tolerance);
      assertThat(fracture.required("fracturedModifierId").asText()).isEqualTo(id);
      var frame =
          replay
              .required("states")
              .required(route.required("stateIndices").get(fractureIndex).asInt());
      var slots = AbyssCraftingState.from(json.treeToValue(frame, ItemState.class), catalog);
      var locked =
          slots.slots().stream()
              .filter(slot -> slot.modifier() != null && slot.modifier().fractured())
              .toList();
      assertThat(locked)
          .singleElement()
          .satisfies(slot -> assertThat(slot.modifier().modifierId()).isEqualTo(id));
      assertThat(workbench.abyssPlan(slots, WorkbenchCurrency.ANNULMENT, Set.of()).branches())
          .hasSize(3)
          .noneMatch(branch -> branch.removedSlotId().equals(locked.getFirst().id()));
    }
  }

  /** 직접 목표인 상한을 보존하면서 희귀 정신력 접두를 얻는 경로를 검색하고 같은 단계로 다시 계산한다. */
  @Test
  void searchAndReplayKeepTheExplicitCapWhileAcquiringSpirit47() throws Exception {
    var input = explicitlyTargetedCapAtForty();
    var spirit =
        new GoalFilter.Entry(
            "spirit",
            GoalCatalogIndex.id("explicit", SolarAmulet.SPIRIT_STAT),
            "flat",
            new GoalFilter.Range(BigDecimal.valueOf(47), null),
            null,
            false);
    ((ObjectNode) input.at("/goal/groups/0")).withArray("entries").add(json.valueToTree(spirit));
    var result = response(request(input));
    assertThat(result.required("routes")).isNotEmpty();
    var route = result.at("/routes/0");
    assertThat(route.required("steps"))
        .extracting(step -> step.required("action").textValue())
        .containsExactly("Preserved_Collarbone", "REVEAL");
    var cap = json.treeToValue(input.at("/item/explicits/0"), ModifierInstance.class);
    var frames = route.required("stateIndices");
    for (var frame : frames) {
      var state = result.required("states").required(frame.intValue());
      assertThat(json.treeToValue(state.required("explicits"), ModifierInstance[].class))
          .contains(cap);
      assertThat(state.path("catalystQuality")).isEqualTo(input.at("/item/catalystQuality"));
    }
    var end = result.required("states").required(frames.required(frames.size() - 1).intValue());
    assertThat(end.required("explicits"))
        .anyMatch(m -> m.path("values").path(SolarAmulet.SPIRIT_STAT).asInt() >= 47);
    assertThat(route.required("probability").doubleValue()).isPositive();

    input.set("cardIndex", route.required("cardIndex"));
    var steps = input.putArray("steps");
    for (var step : route.required("steps"))
      steps.add(((ObjectNode) step).deepCopy().retain("action", "omens", "acquired", "lost"));
    var replay = response(grade(input));
    assertThat(replay.at("/routes/0/probability")).isEqualTo(route.required("probability"));
    var replayFrames = replay.at("/routes/0/stateIndices");
    assertThat(
            replay
                .required("states")
                .required(replayFrames.required(replayFrames.size() - 1).intValue()))
        .isEqualTo(end);
  }

  /** 기폭제 한 번으로 달성할 수 있는 품질 목표를 만든다. */
  private ObjectNode qualityOnlyRequest() {
    var input = body.deepCopy();
    var goal = (ObjectNode) input.path("goal");
    ((ObjectNode) goal.path("general")).put("quality", 1);
    goal.withArray("groups").removeAll();
    return input;
  }

  /** 옵션 수치를 요구하지 않은 품질 목표는 기폭제 한 번으로 검증할 수 있다. */
  @Test
  void aQualityOnlyGoalShowsCatalystWithoutAnOptionAcquisition() throws Exception {
    request(qualityOnlyRequest())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[0].probability").value(1d))
        .andExpect(jsonPath("$.routes[0].order").isEmpty())
        .andExpect(
            jsonPath("$.routes[0].steps[0].action")
                .value(org.hamcrest.Matchers.containsString("CATALYST")));
  }

  /** 단계가 가리키는 압축 상태의 베이스·옵션·스탯을 복원해 같은 API의 시작 아이템으로 다시 읽는다. */
  @Test
  void negotiatedRouteStatesRoundTripAndCanStartANewRequest() throws Exception {
    var input = qualityOnlyRequest();
    var legacyResponse = request(input).andExpect(status().isOk()).andReturn().getResponse();
    var legacy = json.readTree(legacyResponse.getContentAsByteArray());
    var mappings = GameIdMappings.active();
    var codec = new GameIdCodec(mappings);
    var compactResponse =
        mvc.perform(
                post(URL)
                    .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                    .header(GameIdMappings.HEADER, mappings.identity())
                    .header(GameIdTransport.BODY_HEADER, "compact")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(codec.encode(input))))
            .andExpect(status().isOk())
            .andExpect(header().string(GameIdMappings.HEADER, mappings.identity()))
            .andReturn()
            .getResponse();
    var compact = json.readTree(compactResponse.getContentAsByteArray());
    var decoded = codec.decode(compact);
    assertThat(decoded).isEqualTo(legacy);

    var states = compact.required("states");
    var routes = compact.required("routes");
    assertThat(routes).anyMatch(route -> route.at("/stateIndices/0").asInt(-1) == 0);
    for (var route : routes) {
      assertThat(route.required("steps")).hasSize(1);
      var indices = route.required("stateIndices");
      assertThat(indices).hasSize(1);
      assertThat(indices.required(0).isIntegralNumber()).isTrue();
      var index = indices.get(0).intValue();
      assertThat(index).isBetween(0, states.size() - 1);
      var state = states.required(index);
      assertThat(state.required("baseItemId").textValue()).isEqualTo("b005a");
      assertThat(state.at("/explicits/0/modifierId").textValue()).isEqualTo("m002k");
      assertThat(state.at("/explicits/0/values"))
          .isEqualTo(json.createObjectNode().put("s0028", 90));
    }

    var firstState = routes.required(0).at("/stateIndices/0").intValue();
    input.set("item", decoded.required("states").required(firstState));
    request(input)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.routes[0].probability").value(1d))
        .andExpect(jsonPath("$.routes[0].steps").isEmpty())
        .andExpect(jsonPath("$.routes[0].stateIndices").isEmpty());
  }

  /** 승급 에센스로 +85~99 티어를 얻으면 +85에서 시작하고, +90 이상은 Divine 한 번에 10/15로 적중한다. */
  @Test
  void essenceObtainsTheTierAndDivineRollsItsFinalValue() throws Exception {
    var input = body.deepCopy();
    ((ObjectNode) input.at("/goal/groups/0/entries/0/range")).put("min", 110).put("max", 119);
    var item = (ObjectNode) input.path("item");
    item.put("rarity", "MAGIC");
    item.withArray("explicits")
        .removeAll()
        .add(
            json.valueToTree(
                new ModifierInstance(
                    "amulet:suffix:of-the-seal", Map.of("base_cold_damage_resistance_%", 6L))));
    var targets = WorkbenchDefinitions.active().targets(catalog.base().id());
    var simulator =
        new WorkbenchSimulator(
            catalog,
            new CraftingEngine(catalog),
            Set.of(),
            targets.fixed(),
            targets.replacements());
    var response =
        request(mvc(BackendSettings.defaults().testRoutes(), simulator), input)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();
    var result = json.readTree(response.getContentAsByteArray());
    assertThat(result.path("routes"))
        .anySatisfy(
            route -> {
              var steps = route.path("steps");
              assertThat(steps.size()).isEqualTo(2);
              assertThat(steps.get(0).path("action").asText()).isEqualTo("GREATER_ESSENCE_BODY");
              assertThat(route.path("order").toString()).isEqualTo("[1]");
              assertThat(steps.get(1).path("action").asText()).isEqualTo("DIVINE");
              var acquired =
                  result.required("states").required(route.at("/stateIndices/0").intValue());
              assertThat(acquired.required("explicits"))
                  .anyMatch(
                      mod ->
                          mod.path("modifierId")
                                  .asText()
                                  .equals("ordinary:1.0:amulets:IncreasedLife7")
                              && mod.path("values").path(LIFE).intValue() == 100);
              assertThat(steps.get(1).path("chance").path("probability").doubleValue())
                  .isCloseTo(10d / 20d, org.assertj.core.data.Offset.offset(1e-12));
              var option =
                  result
                      .path("cards")
                      .get(route.path("cardIndex").intValue())
                      .path("options")
                      .get(0);
              assertThat(option.path("number").intValue()).isEqualTo(1);
              assertThat(option.path("modifierIds"))
                  .anyMatch(id -> id.asText().equals("ordinary:1.0:amulets:IncreasedLife7"));
            });
  }

  @Test
  void rejectsUnknownInputsMalformedFlagsAndStaleCatalogs() throws Exception {
    var input = body.deepCopy();
    input.put("routes", "unverified");
    request(input).andExpect(status().isBadRequest());

    input = body.deepCopy();
    var affix = (ObjectNode) input.path("item").path("explicits").get(0);
    affix.putNull("crafted");
    request(input)
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    affix.put("crafted", "false");
    request(input).andExpect(status().isUnprocessableEntity());

    input = body.deepCopy();
    ((ObjectNode) input.path("item")).put("snapshotId", "unregistered");
    request(input).andExpect(status().isUnprocessableEntity());

    input = body.deepCopy();
    ((ObjectNode) input.path("goal")).put("catalogVersion", "old");
    request(input)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CATALOG_VERSION_MISMATCH"));
    mvc.perform(
            post(URL)
                .header(RulesetBoundary.HEADER, "old")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body)))
        .andExpect(status().isUnprocessableEntity());
  }

  @Test
  void findsAndReplaysSingleChaosAfterRequestedFracture() throws Exception {
    var input = body.deepCopy();
    var explicits = ((ObjectNode) input.required("item")).withArray("explicits");
    for (var id :
        List.of(
            "amulet:prefix:countess", "amulet:suffix:of-the-seal", "amulet:suffix:of-the-brute")) {
      var values = new java.util.HashMap<String, Long>();
      catalog.find(id).orElseThrow().stats().forEach(stat -> values.put(stat.id(), stat.min()));
      explicits.add(json.valueToTree(new ModifierInstance(id, values)));
    }
    input.put("fractureModifierId", "amulet:prefix:rotund");
    var rows = ((ObjectNode) input.at("/goal/groups/0")).withArray("entries");
    var chaos = ((ObjectNode) rows.get(0)).deepCopy();
    chaos
        .put("id", "chaos")
        .put("statId", GoalCatalogIndex.id("explicit", "base_chaos_damage_resistance_%"))
        .put("unit", "percent");
    ((ObjectNode) chaos.required("range")).put("min", 24);
    rows.add(chaos);

    var search = response(request(input));
    var selected =
        java.util.stream.StreamSupport.stream(search.required("routes").spliterator(), false)
            .filter(
                r ->
                    r.required("steps")
                        .findValuesAsText("action")
                        .equals(List.of("FRACTURING", "CHAOS")))
            .findFirst()
            .orElseThrow(
                () ->
                    new AssertionError(
                        "Missing single Chaos route: " + search.path("diagnostics")));
    var steps = selected.required("steps");
    assertThat(steps.get(1).required("omens")).isEmpty();
    assertThat(steps.get(1).has("maxUses")).isFalse();
    assertThat(steps.get(1).path("repeatUntilHit").asBoolean()).isFalse();
    assertThat(steps.get(0).at("/chance/probability").asDouble()).isEqualTo(0.25);
    assertThat(selected.required("probability").asDouble()).isBetween(0.0, 0.25);

    var fixed = input.deepCopy();
    fixed.remove("fractureModifierId");
    fixed.set("cardIndex", selected.required("cardIndex"));
    var fixedSteps = fixed.putArray("steps");
    for (var step : steps)
      fixedSteps.add(
          ((ObjectNode) step)
              .deepCopy()
              .retain("action", "omens", "acquired", "lost", "fracturedModifierId"));
    var replay = response(grade(fixed));
    var replayRoute = replay.required("routes").required(0);
    assertThat(replayRoute.required("steps")).isEqualTo(steps);
    assertThat(replayRoute.required("probability")).isEqualTo(selected.required("probability"));
    assertThat(
            replay.required("states").required(replayRoute.required("stateIndices").get(1).asInt()))
        .isEqualTo(
            search.required("states").required(selected.required("stateIndices").get(1).asInt()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"rare", "magic", "concealed"})
  void fillsTheFourthAffixBeforeFracturingAnAlreadyHeldTarget(String startType) throws Exception {
    boolean startsMagic = startType.equals("magic");
    boolean hasConcealedSlot = startType.equals("concealed");
    var input = body.deepCopy();
    var item = (ObjectNode) input.path("item");
    var explicits = item.withArray("explicits");
    var otherAffixes =
        startsMagic || hasConcealedSlot
            ? List.of("amulet:suffix:of-the-seal")
            : List.of("amulet:suffix:of-the-seal", "amulet:suffix:of-the-brute");
    if (startsMagic) item.put("rarity", "MAGIC");
    var concealedSlot =
        new ItemState.DesecratedSlot(
            "hidden-prefix", ModifierDefinition.AffixType.PREFIX, null, 40);
    if (hasConcealedSlot) item.putArray("desecrated").add(json.valueToTree(concealedSlot));
    for (var id : otherAffixes) {
      var values = new java.util.HashMap<String, Long>();
      catalog.find(id).orElseThrow().stats().forEach(stat -> values.put(stat.id(), stat.min()));
      explicits.add(json.valueToTree(new ModifierInstance(id, values)));
    }
    var target = explicits.get(0).required("modifierId").asText();
    input.put("fractureModifierId", target);
    var search = response(request(input));
    var expected =
        startsMagic ? List.of("REGAL", "EXALTED", "FRACTURING") : List.of("EXALTED", "FRACTURING");
    var route =
        java.util.stream.StreamSupport.stream(search.required("routes").spliterator(), false)
            .filter(r -> r.required("steps").findValuesAsText("action").equals(expected))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Missing route " + expected));
    var steps = route.required("steps");
    var fracture = steps.get(steps.size() - 1);
    double chance = hasConcealedSlot ? 1.0 / 3 : 0.25;
    assertThat(fracture.required("fracturedModifierId").asText()).isEqualTo(target);
    assertThat(fracture.at("/chance/probability").asDouble())
        .as("route %s, diagnostics %s", route, search.path("diagnostics"))
        .isEqualTo(chance);
    assertThat(route.required("probability").asDouble()).isEqualTo(chance);
    var fixed = input.deepCopy();
    fixed.remove("fractureModifierId");
    fixed.set("cardIndex", route.required("cardIndex"));
    var selected = fixed.putArray("steps");
    for (var step : steps)
      selected.add(
          ((ObjectNode) step)
              .deepCopy()
              .retain("action", "omens", "acquired", "lost", "fracturedModifierId"));
    var replay = response(grade(fixed));
    var replayRoute = replay.required("routes").required(0);
    assertThat(replayRoute.required("steps")).isEqualTo(steps);
    assertThat(replayRoute.required("probability")).isEqualTo(route.required("probability"));
    var finalState =
        search
            .required("states")
            .required(route.required("stateIndices").get(steps.size() - 1).asInt());
    assertThat(
            replay
                .required("states")
                .required(replayRoute.required("stateIndices").get(steps.size() - 1).asInt()))
        .isEqualTo(finalState);
    assertThat(finalState.required("explicits")).hasSize(hasConcealedSlot ? 3 : 4);
    if (hasConcealedSlot) {
      assertThat(json.treeToValue(finalState, ItemState.class).desecrated())
          .containsExactly(concealedSlot);
      assertThat(finalState.required("explicits"))
          .anyMatch(
              mod ->
                  mod.path("modifierId").asText().equals(target)
                      && mod.path("fractured").asBoolean());
    }
  }

  @Test
  void existingUnrelatedFractureIsPreservedButCannotBeRequestedAsAnActiveTarget() throws Exception {
    var input = body.deepCopy();
    var item = (ObjectNode) input.path("item");
    var cold = "amulet:suffix:of-the-seal";
    item.withArray("explicits")
        .add(
            json.valueToTree(
                new ModifierInstance(cold, Map.of("base_cold_damage_resistance_%", 6L), true)));
    request(input).andExpect(status().isOk()).andExpect(jsonPath("$.routes[0].steps").isEmpty());
    input.put("fractureModifierId", cold);
    request(input)
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.issues[0].code").value("INVALID_FRACTURE_TARGET"));
    var entry = (ObjectNode) input.at("/goal/groups/0/entries/0");
    entry.put("statId", GoalCatalogIndex.id("explicit", "base_cold_damage_resistance_%"));
    entry.put("unit", "percent");
    entry.putObject("range").put("min", 6);
    request(input).andExpect(status().isOk()).andExpect(jsonPath("$.routes[0].steps").isEmpty());
  }
}
