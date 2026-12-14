package com.poe2craft.shared.item;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.ruleset.SealedResources;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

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

  /** 구버전 옵션과 출처에서 대응시킨 현행 일반 옵션 ID를 반환한다. */
  static Stream<String> ordinaryModifierReplacements(String previousId) {
    return RELEASE
        .path("ordinaryModifierReplacements")
        .path(previousId)
        .valueStream()
        .map(JsonNode::textValue);
  }

  /** 해당 재료의 1.0 결과가 확인 대기 중이면 true를 반환한다. */
  public static boolean materialPending(String baseId, String actionId) {
    return (MATERIALS.contains(actionId) && !contains("confirmedMaterialByBase", baseId, actionId))
        || contains("pendingMaterialByBase", baseId, actionId);
  }

  /** 결과는 수동 적용할 수 있지만 확정된 추첨 근거를 기다리는 재료다. */
  public static boolean materialProbabilityPending(String baseId, String actionId) {
    return contains("confirmedMaterialByBase", baseId, actionId);
  }

  private static boolean contains(String field, String key, String value) {
    return key != null
        && RELEASE
            .path(field)
            .path(key)
            .valueStream()
            .anyMatch(entry -> entry.asText().equals(value));
  }

  /** 효과는 발표됐지만 대상·결과·가중치를 실행할 수 없는 플럭스인지 확인한다. */
  public static boolean fluxPending(String actionId) {
    return RELEASE
        .path("fluxes")
        .valueStream()
        .anyMatch(row -> row.path("id").asText().equals(actionId));
  }

  /** 표시 전용 티어는 수치나 가중치가 확정될 때까지 입력에 사용할 수 없다. */
  public static boolean modifierPending(String baseId, String modifierId) {
    if (baseId == null || modifierId == null) return false;
    var index = RELEASE.path("pendingModifierTiers");
    int row = index.path("byBase").path(baseId).asInt(-1);
    return row >= 0
        && index
            .path("rows")
            .path(row)
            .valueStream()
            .anyMatch(tier -> tier.path("id").asText().equals(modifierId));
  }

  /** 해당 룬의 1.0 효과가 확인 대기 중이면 true를 반환한다. */
  public static boolean runePending(String baseId, String augmentId) {
    return augmentId != null
        && RUNES.contains(augmentId)
        && !contains("confirmedRuneClasses", augmentId, BaseRegistry.augmentItemClass(baseId));
  }

  /** 장착 룬의 ID와 위치를 그대로 두고 효과 확정 여부만 확인한다. */
  public static boolean hasPendingRune(ItemState item) {
    return item.installedAugments().stream()
        .anyMatch(a -> runePending(item.baseItemId(), a.augmentId()));
  }
}
