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

/** The complete goal catalog used at 386b07b5, including the public reveal membership. */
final class PreMergeGoalCatalog {
  private PreMergeGoalCatalog() {}

  static GoalFilterService service() {
    return Snapshot.SERVICE;
  }

  private static final class Snapshot {
    private static final GoalFilterService SERVICE = load();

    private static GoalFilterService load() {
      try (var input =
          new GZIPInputStream(
              SealedResources.openArchive(
                  "search-history/goal-catalog-386b07b5.json.gz",
                  "98fecb957b9d6f729c96665a317e27c130fc13027a1588892c9c934b938ead67"))) {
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
        var index =
            new GoalCatalogIndex(
                catalogs,
                document.definitions(),
                "reviewed-equipment-0.5.5-v21-c45485c057bb6529e34a19630d6b2749b735b994f5b9e18d7a663940a224c148");
        if (!index.version().equals(AutomaticSearchService.PRE_MERGE_GOAL_CATALOG))
          throw new IllegalArgumentException("Pre-merge goal catalog signature differs");
        return new GoalFilterService(index);
      } catch (IOException invalid) {
        throw new IllegalArgumentException("Cannot load pre-merge goal catalog", invalid);
      }
    }
  }

  private record Document(
      GoalDefinitions definitions, List<Base> bases, List<ModifierDefinition> modifiers) {}

  private record Base(
      ItemCatalog.Metadata metadata, ItemCatalog.BaseItem base, int[] modifierIndices) {}
}
