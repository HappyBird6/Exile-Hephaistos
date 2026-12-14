package com.poe2craft.shared.crafting.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.item.BasicJewel;
import com.poe2craft.shared.item.CatalogReleaseAvailability;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import com.poe2craft.shared.ruleset.SealedResources;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * 주얼 알고리즘 전용 0.5.5 입력이다. 당시 균등 모형은 실제 1.0 추첨 확률이 아니다. 활성 서버의 차단 계약은 CatalogReleaseCraftingTest에서
 * 별도로 검증한다.
 */
abstract class JewelAlgorithmFixture {
  // 원본 선언 순서, 가중치와 계열을 유지한 독립적인 고정 데이터다.
  private static final Map<String, ItemCatalog> JEWELS = readJewels();
  private MockedStatic<CatalogReleaseAvailability> release;

  /** 원본 파일 해시를 검사하고 주얼 8개의 정의만 보관한다. */
  private static Map<String, ItemCatalog> readJewels() {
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
        if (!BasicJewel.supportedCrafting(id)) continue;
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
        if (!catalog
                .metadata()
                .weightPolicy()
                .equals("USER_APPROVED_UNIFORM_CANDIDATES_NOT_GAME_WEIGHTS")
            || results.put(id, catalog) != null) throw new IllegalStateException(id);
      }
      if (results.size() != 8) throw new IllegalStateException("Incomplete jewel fixture");
      return Map.copyOf(results);
    } catch (IOException error) {
      throw new IllegalStateException(error);
    }
  }

  /** 현행 키와 동일한 베이스의 시험용 정의를 제공한다. */
  static ItemCatalog jewel(String key) {
    var current =
        key.equals("sapphire")
            ? ItemCatalogLoader.loadSapphire()
            : ItemCatalogLoader.loadBasicJewel(key);
    return java.util.Objects.requireNonNull(JEWELS.get(current.base().id()));
  }

  /** 이 테스트 스레드에서만 보관된 풀과 당시 감정액의 가용성을 주입한다. */
  @BeforeEach
  void useArchivedInputs() {
    release = Mockito.mockStatic(CatalogReleaseAvailability.class, Mockito.CALLS_REAL_METHODS);
    for (var id : JEWELS.keySet()) {
      release.when(() -> CatalogReleaseAvailability.poolPending(id)).thenReturn(false);
      for (var action : WorkbenchCurrency.values())
        if (action.isLiquid() && CatalogReleaseAvailability.materialPending(id, action.name()))
          release
              .when(() -> CatalogReleaseAvailability.materialPending(id, action.name()))
              .thenReturn(false);
    }
  }

  /** 다음 테스트에 별도 자료가 노출되지 않도록 가용성 범위를 닫는다. */
  @AfterEach
  void restoreRelease() {
    release.close();
  }
}
