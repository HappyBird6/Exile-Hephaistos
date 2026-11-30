package com.poe2craft.shared.crafting.domain;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 제작방법·정책목록·검증의 출처 검토된 베이스 목록과 지원 여부를 제공한다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code everyDeclaredUniformOrdinaryCatalogReachesRuleEvaluationWithoutWeightRejection()}:
 *       이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
class ReviewedMethodPoliciesTest {
  @Test
  void everyDeclaredUniformOrdinaryCatalogReachesRuleEvaluationWithoutWeightRejection()
      throws Exception {
    int count = 0;
    var json = new ObjectMapper();
    try (var directories = Files.list(Path.of("src/main/resources/catalog"))) {
      for (var directory : directories.filter(Files::isDirectory).toList()) {
        var file = directory.resolve("catalog.json");
        if (!Files.exists(file)) continue;
        var policy = json.readTree(file.toFile()).path("metadata").path("weightPolicy").asText();
        if (!Set.of(
                "UNVERIFIED_GAME_WEIGHTS_EXPLICIT_UNIFORM_ELIGIBLE_CANDIDATES",
                "USER_APPROVED_UNIFORM_CANDIDATES_NOT_GAME_WEIGHTS")
            .contains(policy)) continue;
        ItemCatalog catalog;
        var source = "/catalog/" + directory.getFileName() + "/";
        try (var data = Files.newInputStream(file);
            var raw = getClass().getResourceAsStream(source + "base.raw.json");
            var details = getClass().getResourceAsStream(source + "details.raw.json")) {
          assertThat(raw).as("%sbase.raw.json", source).isNotNull();
          assertThat(details).as("%sdetails.raw.json", source).isNotNull();
          catalog = ItemCatalogLoader.load(data, raw, details);
        }
        var model = BasicCurrencyTransitions.forMethodSearch(catalog, "uniform-catalog-audit");
        var implicits =
            catalog.modifiers().values().stream()
                .filter(d -> d.layer() == ModifierDefinition.Layer.IMPLICIT)
                .map(
                    d -> {
                      var values = new LinkedHashMap<String, Long>();
                      d.stats().forEach(s -> values.put(s.id(), s.min()));
                      return new ModifierInstance(d.id(), values);
                    })
                .toList();
        var item =
            new ItemState(
                catalog.metadata().snapshotId(),
                catalog.base().id(),
                100,
                ItemState.Rarity.RARE,
                implicits,
                List.of(),
                Set.of());
        for (var action : BasicCurrencyTransitions.supportedActions()) {
          var result =
              model.expand(new BasicCurrencyState(item, model.provenance()), action, Set.of(), 1);
          assertThat(result.reason())
              .as("%s %s", directory.getFileName(), action)
              .isNotIn("SELECTION_WEIGHT_MODEL_NOT_IMPLEMENTED", "NUMERIC_BASE_NOT_IMPLEMENTED");
        }
        count++;
      }
    }
    // The 39 armour catalogs now use published PoE2DB weights.
    assertThat(count).isEqualTo(8);
  }
}
