package com.poe2craft.shared.crafting.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.item.BasicJewel;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.ruleset.SealedResources;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** 0.5.5의 공개 원자료와 당시 알고리즘을 검사할 때만 사용하는 보관본이다. */
public final class HistoricalCatalogFixture {
  private HistoricalCatalogFixture() {}

  private static final Map<String, ItemCatalog> CATALOGS = readCatalogs();

  public static ItemCatalog forBase(String baseId) {
    return java.util.Objects.requireNonNull(CATALOGS.get(baseId), baseId);
  }

  static Map<String, ItemCatalog> jewels() {
    var rows = new HashMap<>(CATALOGS);
    rows.keySet().removeIf(id -> !BasicJewel.supportedCrafting(id));
    if (rows.size() != 8) throw new IllegalStateException("Incomplete jewel fixture");
    return Map.copyOf(rows);
  }

  /** 원본 파일 해시를 검사하고 주얼 8개, 목걸이와 지팡이의 정의만 보관한다. */
  private static Map<String, ItemCatalog> readCatalogs() {
    try (var input =
        new GZIPInputStream(
            SealedResources.openArchive(
                "search-history/catalog-release-798d.json.gz",
                "f7ac6d5a8e2fb1f05e72f85d2421a0ee97bf2c4379ba372a479262dcdea6f8be"))) {
      var json = new ObjectMapper();
      var source = json.readTree(input);
      var results = new HashMap<String, ItemCatalog>();
      for (var row : source.required("goalBases")) {
        var id = row.required("base").required("id").asText();
        if (!BasicJewel.supportedCrafting(id)
            && !java.util.Set.of("Perching Staff", "Solar Amulet")
                .contains(row.required("base").required("name").asText())) continue;
        var definitions = new ArrayList<ModifierDefinition>();
        for (var index : row.required("modifierIndices"))
          definitions.add(
              json.treeToValue(
                  source.required("modifiers").required(index.intValue()),
                  ModifierDefinition.class));
        var catalog =
            new ItemCatalog(
                json.treeToValue(row.required("metadata"), ItemCatalog.Metadata.class),
                json.treeToValue(row.required("base"), ItemCatalog.BaseItem.class),
                definitions);
        if (BasicJewel.supportedCrafting(id)
                && !catalog
                    .metadata()
                    .weightPolicy()
                    .equals("USER_APPROVED_UNIFORM_CANDIDATES_NOT_GAME_WEIGHTS")
            || results.put(id, catalog) != null) throw new IllegalStateException(id);
      }
      if (results.size() != 10)
        throw new IllegalStateException("Incomplete archived catalog fixture");
      return Map.copyOf(results);
    } catch (IOException error) {
      throw new IllegalStateException(error);
    }
  }
}
