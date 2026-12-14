package com.poe2craft.craftingsupport.search.infrastructure;

import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalogIndex;
import com.poe2craft.craftingsupport.goal.domain.GoalDefinitions;
import com.poe2craft.craftingsupport.search.application.AutomaticSearchService;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.json.BundledJson;
import com.poe2craft.shared.ruleset.SealedResources;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** 저장 결과 전용 목표 카탈로그다. 각 보관본을 최초 조회 시 검증하고 읽는다. */
final class PreMergeGoalCatalog {
  private static final String PRE_MERGE_RULESET =
      "reviewed-equipment-0.5.5-v21-c45485c057bb6529e34a19630d6b2749b735b994f5b9e18d7a663940a224c148";
  private static final String PRE_EXPANSION_RULESET =
      "reviewed-equipment-0.5.5-v21-0aff3f0137e01b12e12f13ef02ad8d14510790ebd28e3e93f674db293e614b71";
  private static final String PRE_ACCESSORY_RULES_RULESET =
      "reviewed-equipment-0.5.5-v21-c464a8d1f021e70f42aa8b7eab15368488633a5e7d93fd7595b1ac66a6fac813";

  /** 저장한 목표 판본과 해당 배포의 규칙 식별자는 한 쌍으로 검증한다. */
  static String goalVersion(String identity) {
    if (PRE_MERGE_RULESET.equals(identity)) return AutomaticSearchService.PRE_MERGE_GOAL_CATALOG;
    if (PRE_EXPANSION_RULESET.equals(identity))
      return AutomaticSearchService.PRE_EXPANSION_GOAL_CATALOG;
    if (PRE_ACCESSORY_RULES_RULESET.equals(identity))
      return AutomaticSearchService.PRE_ACCESSORY_RULES_GOAL_CATALOG;
    return null;
  }

  private PreMergeGoalCatalog() {}

  /** 저장 작업이 생성될 때 사용한 정확한 목표 판본을 조회한다. */
  static GoalFilterService service(String version) {
    if (AutomaticSearchService.PRE_MERGE_GOAL_CATALOG.equals(version)) return PreMerge.SERVICE;
    if (AutomaticSearchService.PRE_EXPANSION_GOAL_CATALOG.equals(version))
      return PreExpansion.SERVICE;
    if (AutomaticSearchService.PRE_ACCESSORY_RULES_GOAL_CATALOG.equals(version))
      return PreAccessoryRules.SERVICE;
    return null;
  }

  private static final class PreMerge {
    static final GoalFilterService SERVICE =
        load(
            "386b07b5",
            "98fecb957b9d6f729c96665a317e27c130fc13027a1588892c9c934b938ead67",
            PRE_MERGE_RULESET,
            AutomaticSearchService.PRE_MERGE_GOAL_CATALOG);
  }

  private static final class PreExpansion {
    static final GoalFilterService SERVICE =
        load(
            "68478951",
            "fba6103cee67577bf51b9944f83b03b7cbf44e5acbfabd3f9ae791618152930b",
            PRE_EXPANSION_RULESET,
            AutomaticSearchService.PRE_EXPANSION_GOAL_CATALOG);
  }

  private static final class PreAccessoryRules {
    static final GoalFilterService SERVICE =
        load(
            "28cc7345",
            "8a115a0f7c9add02a2955eee5c92f7b56c6210c41a0945e4fee5bbf89f277eef",
            PRE_ACCESSORY_RULES_RULESET,
            AutomaticSearchService.PRE_ACCESSORY_RULES_GOAL_CATALOG);
  }

  /** 동일한 옵션은 한 번 저장하고 베이스별 순서대로 펼쳐 원래 색인 해시를 재현한다. */
  private static GoalFilterService load(
      String revision, String digest, String ruleset, String expectedVersion) {
    try (var input =
        new GZIPInputStream(
            SealedResources.openArchive(
                "search-history/goal-catalog-" + revision + ".json.gz", digest))) {
      var document = BundledJson.mapper().readValue(input, Document.class);
      var catalogs =
          document.bases().stream()
              .map(
                  base ->
                      new ItemCatalog(
                          base.metadata(),
                          base.base(),
                          Arrays.stream(base.modifierIndices())
                              .mapToObj(document.modifiers()::get)
                              .toList()))
              .toList();
      var index = new GoalCatalogIndex(catalogs, document.definitions(), ruleset);
      if (!index.version().equals(expectedVersion))
        throw new IllegalArgumentException("Historical goal catalog signature differs");
      return new GoalFilterService(index);
    } catch (IOException invalid) {
      throw new IllegalArgumentException("Cannot load historical goal catalog", invalid);
    }
  }

  private record Document(
      GoalDefinitions definitions, List<Base> bases, List<ModifierDefinition> modifiers) {}

  private record Base(
      ItemCatalog.Metadata metadata, ItemCatalog.BaseItem base, int[] modifierIndices) {}
}
