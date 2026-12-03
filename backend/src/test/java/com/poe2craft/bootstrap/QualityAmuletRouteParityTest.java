package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.poe2craft.configuration.BackendSettings;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.testroutes.application.RecipeBranchExamples.Policy;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.item.ItemState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/** 운영 카탈로그의 제작 결과를 구버전 고예산으로 검증한 882개 제작 기록과 비교한다. */
class QualityAmuletRouteParityTest {
  /** 경로와 상태 사전의 순서만 달라도 같은 제작 기록으로 비교한다. 중복 횟수는 유지한다. */
  private static Map<JsonNode, Integer> films(JsonNode view) {
    var films = new HashMap<JsonNode, Integer>();
    for (var route : view.required("routes")) {
      ObjectNode film = route.deepCopy();
      var frames = film.putArray("frames");
      for (var index : film.remove("stateIndices")) {
        ObjectNode state = view.required("states").required(index.intValue()).deepCopy();
        var conditions = state.withArray("conditions");
        var sorted = conditions.valueStream().map(JsonNode::asText).sorted().toList();
        conditions.removeAll();
        sorted.forEach(conditions::add);
        frames.add(state);
      }
      films.merge(film, 1, Integer::sum);
    }
    return films;
  }

  /** 순번 재배치는 허용하되 경로 교체와 중간 상태·확률·소모량의 변화는 검출한다. */
  @Test
  void comparisonPreservesOutcomesAndMultiplicity() throws Exception {
    var original =
        new ObjectMapper()
            .readTree(
                """
        {"routes":[{"steps":[{"action":"EXALTED","chance":0.25,"expectedUses":4}],
                    "stateIndices":[0,1]},{"steps":[],"stateIndices":[]}],
         "states":[{"value":11},{"value":12}]}
        """);
    var baseline = films(original);
    ObjectNode duplicateFirst = original.deepCopy();
    duplicateFirst.withArray("routes").insert(0, original.at("/routes/0"));
    ObjectNode duplicateSecond = original.deepCopy();
    duplicateSecond.withArray("routes").add(original.at("/routes/1"));
    assertThat(films(duplicateFirst)).isNotEqualTo(films(duplicateSecond));
    ObjectNode reordered = original.deepCopy();
    var routes = reordered.withArray("routes");
    var first = routes.remove(0);
    routes.add(first);
    var states = reordered.withArray("states");
    states.add(states.remove(0));
    ((ObjectNode) first).putArray("stateIndices").add(1).add(0);
    assertThat(films(reordered)).isEqualTo(baseline);
    routes.set(0, first.deepCopy());
    assertThat(films(reordered)).isNotEqualTo(baseline);
    for (String field : List.of("chance", "expectedUses")) {
      ObjectNode changed = original.deepCopy();
      ((ObjectNode) changed.at("/routes/0/steps/0")).put(field, 0);
      assertThat(films(changed)).isNotEqualTo(baseline);
    }
    ObjectNode changed = original.deepCopy();
    ((ObjectNode) changed.at("/states/0")).put("value", 12);
    assertThat(films(changed)).isNotEqualTo(baseline);
    changed = original.deepCopy();
    changed.withArray("routes").remove(1);
    assertThat(films(changed)).isNotEqualTo(baseline);
  }

  /** 원본 고예산 기록에서 확정 교체되는 뼈와, 같은 방향의 엑잘로만 바꾼 완전히 동일한 경로를 짝짓는다. */
  private static void excludeGuaranteedBoneDuplicates(JsonNode expected) {
    var exalted = new HashSet<JsonNode>();
    var donors = new HashMap<JsonNode, List<JsonNode>>();
    var routes = (ArrayNode) expected.required("routes");
    for (var route : routes) {
      var steps = route.required("steps");
      for (int i = 0; i + 1 < steps.size(); i++) {
        var prep = steps.get(i);
        var use = steps.get(i + 1);
        boolean bone =
            prep.path("action").asText().equals("Preserved_Collarbone")
                && use.path("consumedDesecratedSlot").asBoolean();
        if (!bone
            && !(prep.path("action").asText().equals("EXALTED")
                && prep.path("dummy").asBoolean()
                && !use.path("consumedDesecratedSlot").asBoolean())) continue;
        if (!use.path("action").asText().contains("ESSENCE_")
            || use.at("/chance/probability").asDouble() != 1
            || prep.at("/chance/probability").asDouble() != 1) continue;
        // 특정 단계의 확정 제물만 지운 사본이다. 전후 실물 프레임, 이후 공개, 확률·비용과 다른 모든 단계는 그대로 비교한다.
        ObjectNode key = route.deepCopy();
        key.put("donorStep", i);
        var prepOmen = prep.at("/omens/0").asText();
        key.put("donorDirection", prepOmen.replace("Exaltation", "").replace("Necromancy", ""));
        var reduced = key.withArray("steps");
        reduced.remove(i);
        ((ObjectNode) reduced.get(i)).remove("consumedDesecratedSlot");
        key.withArray("stateIndices").remove(i);
        if (bone) donors.computeIfAbsent(route, unused -> new ArrayList<>()).add(key);
        else exalted.add(key);
      }
    }
    for (int i = routes.size() - 1; i >= 0; i--)
      if (donors.getOrDefault(routes.get(i), List.of()).stream().anyMatch(exalted::contains))
        routes.remove(i);
  }

  /** 동일한 검색 입력과 운영 설정에서 경로 수, 단계, 수치 및 완전성을 검사한다. */
  @Test
  void matchesVerifiedHighBudgetRecipes() throws Exception {
    var fixtures = Path.of("../docs/contracts/support-goal-filter-v1");
    var mapper = new ObjectMapper();
    var input = mapper.readTree(fixtures.resolve("quality-amulet-request.json").toFile());
    var config = new CatalogConfiguration();
    var catalog = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            catalog, config.workbenchSimulator(catalog, config.craftingEngine(catalog)));
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var service = new TestRouteService(workbench, goals, BackendSettings.defaults().testRoutes());
    // 같은 제작 설정을 현재 카탈로그에서 새로 입력한 요청으로 재생한다.
    var item = mapper.treeToValue(input.required("item"), ItemState.class);
    var context = new GoalFilter.Context(item.snapshotId(), item.baseItemId(), item.itemLevel());
    ((ObjectNode) input.required("goal"))
        .put("catalogVersion", goals.catalog(context).catalogVersion());
    var view =
        service.calculate(
            item,
            mapper.treeToValue(input.required("goal"), GoalFilter.class),
            null,
            List.of(),
            WorkbenchCurrency.CATALYST_NECROTIC);
    assertThat(view.coverageComplete()).isTrue();
    assertThat(view.diagnostics().outcomeBudget()).isEqualTo(100000);
    assertThat(view.diagnostics().search().budgetSkippedStates).isZero();
    assertThat(view.routes()).hasSize(774);
    var verify =
        goals.compileTestRouteEvaluation(
            item, mapper.treeToValue(input.required("goal"), GoalFilter.class));
    var roll =
        view.branchPoints().stream()
            .filter(
                p -> {
                  if (p.stepIndex() != 6) return false;
                  var steps = view.routes().get(p.routeIndex()).steps();
                  return steps.get(6).action().equals("PERFECT_EXALTED")
                      && steps.get(6).acquired().equals(List.of(3))
                      && steps.get(1).acquired().equals(List.of(4))
                      && steps.get(4).action().equals("CATALYST_NECROTIC");
                })
            .findFirst()
            .orElseThrow();

    for (var policy : Policy.values()) {
      var tracked = policy == Policy.ACQUIRE ? "amulet:prefix:countess" : "amulet:prefix:athlete-s";
      var event =
          roll.outcomes().stream()
              .filter(
                  o ->
                      o.exaltRecovery()
                          && view.states().get(o.stateIndex()).explicits().stream()
                              .anyMatch(m -> tracked.equals(m.modifierId())))
              .findFirst()
              .orElseThrow();
      assertThat(event.outcomeProbability()).isStrictlyBetween(0d, 1d);
      var suffix =
          event.continuations().stream()
              .filter(c -> c.policy() == policy)
              .findFirst()
              .orElseThrow()
              .route();
      assertThat(suffix.steps()).hasSameSizeAs(suffix.stateIndices()).isNotEmpty();
      var frames = suffix.stateIndices().stream().map(view.states()::get).toList();
      var last = frames.getLast();
      assertThat(verify.apply(last).status()).isEqualTo(GoalFilter.Status.MATCH);
      assertThat(last.catalystQuality().amount()).isEqualTo(40);
      assertThat(last.explicits().stream().anyMatch(m -> m.modifierId().equals(tracked)))
          .isEqualTo(policy != Policy.CONSUME);
      if (policy == Policy.KEEP)
        assertThat(frames)
            .allMatch(f -> f.explicits().stream().anyMatch(m -> m.modifierId().equals(tracked)));
    }
    var actual = mapper.readTree(mapper.writeValueAsBytes(view));
    try (var file =
        new GZIPInputStream(
            Files.newInputStream(fixtures.resolve("quality-amulet-de66dfb2.json.gz")))) {
      var expected = mapper.readTree(file);
      assertThat(actual.required("cards")).isEqualTo(expected.required("cards"));
      var recipes = films(actual);
      assertThat(films(expected)).hasSize(882);
      excludeGuaranteedBoneDuplicates(expected);
      var verified = films(expected);
      assertThat(verified).hasSize(750);
      verified.forEach(
          (recipe, count) ->
              assertThat(recipes.remove(recipe)).as("기준 경로 %s", recipe).isEqualTo(count));
      // 기존 750개 기록은 위에서 프레임과 확률까지 대조했다. 추가 기록은 확정 교체를 앞당긴 경로다.
      assertThat(recipes).hasSize(24);
      for (var recipe : recipes.keySet()) {
        var steps = recipe.required("steps");
        int essence = -1, exalt = -1;
        for (int i = 0; i < steps.size(); i++) {
          var step = steps.get(i);
          if (step.required("action").asText().equals("PERFECT_ESSENCE_ENHANCEMENT")) {
            essence = i;
            assertThat(step.at("/chance/probability").doubleValue()).isEqualTo(1);
          }
          if (step.required("action").asText().equals("PERFECT_EXALTED")) exalt = i;
        }
        assertThat(essence).isNotNegative().isLessThan(exalt);
        var frames = recipe.required("frames");
        assertThat(
                verify
                    .apply(mapper.treeToValue(frames.get(frames.size() - 1), ItemState.class))
                    .status())
            .isEqualTo(GoalFilter.Status.MATCH);
      }
    }
  }
}
