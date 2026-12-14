package com.poe2craft.shared.crafting.domain;

import com.poe2craft.shared.item.CatalogReleaseAvailability;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * 주얼 알고리즘 전용 0.5.5 입력이다. 당시 균등 모형은 실제 1.0 추첨 확률이 아니다. 활성 서버의 차단 계약은 CatalogReleaseCraftingTest에서
 * 별도로 검증한다.
 */
public abstract class JewelAlgorithmFixture {
  // 원본 선언 순서, 가중치와 계열을 유지한 독립적인 고정 데이터다.
  private static final Map<String, ItemCatalog> JEWELS = HistoricalCatalogFixture.jewels();
  private MockedStatic<CatalogReleaseAvailability> release;

  /** 현행 키와 동일한 베이스의 시험용 정의를 제공한다. */
  protected static ItemCatalog jewel(String key) {
    var current =
        key.equals("sapphire")
            ? ItemCatalogLoader.loadSapphire()
            : ItemCatalogLoader.loadBasicJewel(key);
    return java.util.Objects.requireNonNull(JEWELS.get(current.base().id()));
  }

  /** 이 테스트 스레드에서만 보관된 풀과 당시 감정액의 가용성을 주입한다. */
  @BeforeEach
  protected void useArchivedInputs() {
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
  protected void restoreRelease() {
    release.close();
  }
}
