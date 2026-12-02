package com.poe2craft.shared.item;

import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import java.util.List;

/**
 * 텍스트 매핑 결과의 실제 옵션과 예약·공개 훼손 슬롯을 함께 검증한다.
 *
 * <p>기존 계약: Clipboard mapping validates observed data and reserved/revealed slots without losing
 * either.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code ItemTextStateValidation()}: 외부 인스턴스 생성이 필요 없는 유틸리티 생성자다.
 *   <li>{@code validate(state, catalog)}: 입력의 구조·값·지원 조건을 검증한다. 입력: {@code state}(상태), {@code
 *       catalog}(카탈로그). 반환: {@code List<String>}.
 *   <li>{@code itemIssues(state, catalog)}: 원본 수치·표식·관측 검증의 상세 사유를 반환한다.
 * </ul>
 */
final class ItemTextStateValidation {
  private ItemTextStateValidation() {}

  static List<String> validate(ItemState state, ItemCatalog catalog) {
    if (!state.desecrated().isEmpty()) {
      try {
        AbyssCraftingState.fromStoredItem(state, catalog);
        return List.of();
      } catch (IllegalArgumentException invalid) {
        // 상세한 원본 검증 오류가 있으면 클립보드에 그대로 돌려준다.
        var issues = itemIssues(state, catalog);
        return issues.isEmpty()
            ? List.of("Invalid desecrated slot, reveal pool or item state.")
            : issues;
      }
    }
    return itemIssues(state, catalog);
  }

  /** 클립보드에 보여줄 원본 아이템 검증 메시지를 반환한다. */
  private static List<String> itemIssues(ItemState state, ItemCatalog catalog) {
    return new ItemStateValidator(catalog)
        .validateStoredItem(state).stream().map(ItemStateValidator.Violation::message).toList();
  }
}
