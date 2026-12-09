package com.poe2craft.shared.item;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.ruleset.SealedResources;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** 생성된 활성 카탈로그에서 확인을 기다리는 풀, 재료와 룬을 읽는다. */
public final class CatalogReleaseAvailability {
  /** 미확정 수치가 필요한 작업의 공통 거절 사유다. */
  public static final String PENDING_DATA = "Unavailable · 1.0 values unconfirmed";

  /** 저장된 룬 효과를 계산할 수 없을 때 반환하는 거절 사유다. */
  public static final String PENDING_RUNE = "The installed rune's 1.0 effect is unconfirmed.";

  // 룰셋의 seal을 거쳐 읽은 실행 차단 목록이다.
  private static final JsonNode RELEASE = load();
  private static final Set<String> POOLS = ids("pendingPoolBaseIds");
  private static final Set<String> MATERIALS = ids("pendingCurrencyIds");
  private static final Set<String> RUNES = ids("pendingRuneIds");

  private CatalogReleaseAvailability() {}

  /** 배포된 활성 버전의 확인 상태를 읽는다. 읽기 실패 시 기동을 중단한다. */
  private static JsonNode load() {
    try (var input = SealedResources.open("/catalog/release-availability.json")) {
      return new ObjectMapper().readTree(input);
    } catch (IOException e) {
      throw new IllegalStateException("Cannot read active catalog availability", e);
    }
  }

  /** 지정된 배열의 식별자를 불변 집합으로 만든다. */
  private static Set<String> ids(String field) {
    var rows = RELEASE.required(field);
    if (!rows.isArray()) throw new IllegalArgumentException("Invalid availability: " + field);
    var result = new HashSet<String>();
    for (var row : rows)
      if (!row.isTextual() || row.asText().isBlank() || !result.add(row.asText()))
        throw new IllegalArgumentException("Invalid availability identity: " + field);
    return Set.copyOf(result);
  }

  /** 일반 옵션 풀의 확률 분모를 확정할 수 없으면 true를 반환한다. */
  public static boolean poolPending(String baseId) {
    return POOLS.contains(baseId);
  }

  /** 해당 재료의 1.0 결과가 확인 대기 중이면 true를 반환한다. */
  public static boolean materialPending(String baseId, String actionId) {
    return MATERIALS.contains(actionId)
        || RELEASE
            .path("pendingMaterialByBase")
            .path(baseId)
            .valueStream()
            .anyMatch(entry -> entry.asText().equals(actionId));
  }

  /** 효과는 발표됐지만 대상·결과·가중치를 실행할 수 없는 플럭스인지 확인한다. */
  public static boolean fluxPending(String actionId) {
    return RELEASE
        .path("fluxes")
        .valueStream()
        .anyMatch(row -> row.path("id").asText().equals(actionId));
  }

  /** 해당 룬의 1.0 효과가 확인 대기 중이면 true를 반환한다. */
  public static boolean runePending(String augmentId) {
    return augmentId != null && RUNES.contains(augmentId);
  }

  /** 장착 룬의 ID와 위치를 그대로 두고 효과 확정 여부만 확인한다. */
  public static boolean hasPendingRune(ItemState item) {
    return item.installedAugments().stream().anyMatch(a -> runePending(a.augmentId()));
  }
}
