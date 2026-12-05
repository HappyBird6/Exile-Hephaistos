package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.SolarAmulet;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 실제 작업대 굴림을 미적중으로 조건화했을 때의 선택 및 등급 자격을 확인한다. */
class NonTargetExamplesTest {
  /** 목표 가중치 60을 제외하면 비목표 후보의 가중치는 1:3이며, 성공 경로의 엑잘이 완벽 등급이어도 표본은 기본 등급을 쓴다. */
  @Test
  void exaltedExamplesUseBaseGradeAndRespectConditionalWeights() {
    var original = ItemCatalogLoader.loadDefault();
    var metadata = original.metadata();
    var catalog =
        new ItemCatalog(
            new ItemCatalog.Metadata(
                "sample-weight-test",
                metadata.retrievedAt(),
                metadata.sourceUrl(),
                "POE2DB_AS_PUBLISHED",
                metadata.rawSha256(),
                metadata.detailsSha256(),
                2,
                1,
                4,
                60),
            original.base(),
            List.of(
                original.find(SolarAmulet.IMPLICIT_ID).orElseThrow(),
                tier("goal", 70, 60, 100),
                tier("low", 1, 1, 10),
                tier("high", 70, 3, 30)));
    var workbench = new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
    var normal = SolarAmulet.initial(catalog, 82, 15);
    var start =
        new ItemState(
            normal.snapshotId(),
            normal.baseItemId(),
            normal.itemLevel(),
            ItemState.Rarity.RARE,
            normal.implicits(),
            List.of(),
            Set.of());
    var cards =
        List.of(
            new TestRouteService.Card(
                List.of(new TestRouteService.Option(1, List.of("goal"), false, false))));
    var step =
        new RecipeRoutePlanner.Step("PERFECT_EXALTED", List.of(), List.of(1), List.of(), null);
    var route = new RecipeRoutePlanner.Route(0, List.of(1), List.of(step), 0.9375, List.of(0));
    // 대부분 목표가 적중하는 풀의 유한 표본을 확인한다. 비교 분모는 실제 미적중 예시 수다.
    var random = new Random(42);
    var counts = new HashMap<String, Integer>();
    for (int i = 0; i < 512; i++) {
      for (var preview :
          NonTargetExamples.collect(
              workbench,
              start,
              cards,
              List.of(route),
              List.of(start),
              random,
              NonTargetExamples.REQUEST_ATTEMPTS)) {
        var modifier = preview.modifiers().getFirst();
        var id = modifier.modifierId();
        assertThat(id).isIn("low", "high");
        long min = id.equals("low") ? 10 : 30;
        assertThat(modifier.values().get("value")).isBetween(min, min + 3);
        assertThat(preview.action()).isEqualTo("EXALTED");
        counts.merge(id, 1, Integer::sum);
      }
    }
    int low = counts.getOrDefault("low", 0);
    int high = counts.getOrDefault("high", 0);
    assertThat(low + high).isGreaterThan(300);
    assertThat((double) high / (low + high)).isBetween(0.68, 0.82);

    // 한 번 성공한 결과는 예산이 소진되어도 같은 입력의 다른 경로에서 재사용할 수 있다.
    var dummyStep =
        new RecipeRoutePlanner.Step(
            "EXALTED", List.of(), List.of(), List.of(), null, null, null, null, null, null, false,
            true, null, null, false, null, false);
    var dummy = new RecipeRoutePlanner.Route(0, List.of(), List.of(dummyStep), 1.0, List.of(0));
    var limited =
        NonTargetExamples.collect(
            workbench,
            start,
            List.of(new TestRouteService.Card(List.of())),
            List.of(dummy, dummy, route),
            List.of(start),
            new Random(42),
            1);
    assertThat(limited).extracting(NonTargetExamples.Preview::routeIndex).containsExactly(0, 1, 2);
    assertThat(limited)
        .allSatisfy(
            preview -> {
              assertThat(preview.action()).isEqualTo("EXALTED");
              assertThat(preview.state()).isSameAs(limited.getFirst().state());
              assertThat(preview.state().explicits()).containsAll(preview.modifiers());
            });

    // 목표가 나와 표시용 표본으로 채택하지 않은 굴림도 전체 예산을 사용한다.
    var allTargets =
        new TestRouteService.Card(
            List.of(new TestRouteService.Option(1, List.of("goal", "low", "high"), false, false)));
    var later = new RecipeRoutePlanner.Route(1, List.of(), List.of(dummyStep), 1.0, List.of(0));
    assertThat(
            NonTargetExamples.collect(
                workbench,
                start,
                List.of(allTargets, new TestRouteService.Card(List.of())),
                List.of(dummy, later),
                List.of(start),
                new Random(42),
                1))
        .isEmpty();
  }

  /** 비목표 두 티어는 같은 그룹에 속하고 각 수치 범위는 네 정수다. */
  private static ModifierDefinition tier(String id, int level, int weight, long min) {
    return new ModifierDefinition(
        id,
        id,
        ModifierDefinition.Layer.EXPLICIT,
        id.equals("goal")
            ? ModifierDefinition.AffixType.SUFFIX
            : ModifierDefinition.AffixType.PREFIX,
        Set.of(id.equals("goal") ? "goal" : "example"),
        level,
        weight,
        1,
        id,
        List.of(new ModifierDefinition.StatRange("value", min, min + 3)),
        Set.of(),
        "test:sample");
  }
}
