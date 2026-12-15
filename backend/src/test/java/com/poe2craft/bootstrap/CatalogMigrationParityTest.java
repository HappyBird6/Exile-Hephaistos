package com.poe2craft.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.json.BundledJson;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;

/** 1.0 룬 효과 변경 전 실행 카탈로그와 비교해 옵션 순서, 수치, 호환 ID까지 검증한다. */
class CatalogMigrationParityTest {
  private final ObjectMapper mapper = BundledJson.mapper();

  @Test
  void allReviewedCatalogsRetainTheirGameplayDataAndOrdering() throws Exception {
    var cfg = new CatalogConfiguration();
    var catalog = cfg.itemCatalog(cfg.workbenchDefinitions());
    var service =
        cfg.workbenchService(catalog, cfg.workbenchSimulator(catalog, cfg.craftingEngine(catalog)));
    try (var stream =
        new GZIPInputStream(
            getClass().getResourceAsStream("/search-history/catalog-release-98edb8c9.json.gz"))) {
      var archive = mapper.readTree(stream);
      var definitions =
          mapper.treeToValue(archive.required("modifiers"), ModifierDefinition[].class);
      var expected = archive.required("execution");
      var remaining = new HashSet<String>();
      expected.fieldNames().forEachRemaining(remaining::add);
      assertEquals(805, remaining.size());
      for (var reviewed : service.reviewedCatalogs()) {
        var id = reviewed.base().id();
        var original = expected.required(id).required("catalog");
        var modifiers = new ArrayList<ModifierDefinition>();
        for (var index : original.required("modifierIndices"))
          modifiers.add(definitions[index.intValue()]);
        assertEquals(modifiers, new ArrayList<>(reviewed.modifiers().values()), id);
        assertEquals(
            mapper.treeToValue(original.required("metadata"), ItemCatalog.Metadata.class),
            reviewed.metadata(),
            id);
        assertEquals(
            mapper.treeToValue(original.required("base"), ItemCatalog.BaseItem.class),
            reviewed.base(),
            id);
        assertEquals(
            original.required("compatibleSnapshotIds"),
            mapper.valueToTree(reviewed.compatibleSnapshotIds()),
            id);
        remaining.remove(id);
      }
      assertEquals(java.util.Set.of(), remaining);
    }
  }
}
