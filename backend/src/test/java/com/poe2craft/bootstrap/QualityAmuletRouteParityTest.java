package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.poe2craft.configuration.BackendSettings;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.item.ItemState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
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
    assertThat(view.routes()).hasSize(882);
    var actual = mapper.readTree(mapper.writeValueAsBytes(view));
    try (var file =
        new GZIPInputStream(
            Files.newInputStream(fixtures.resolve("quality-amulet-de66dfb2.json.gz")))) {
      var expected = mapper.readTree(file);
      assertThat(actual.required("cards")).isEqualTo(expected.required("cards"));
      var recipes = films(actual);
      var verified = films(expected);
      assertThat(verified).hasSize(882);
      verified.forEach(
          (recipe, count) ->
              assertThat(recipes.remove(recipe)).as("기준 경로 %s", recipe).isEqualTo(count));
      assertThat(recipes).isEmpty();
    }
  }
}
