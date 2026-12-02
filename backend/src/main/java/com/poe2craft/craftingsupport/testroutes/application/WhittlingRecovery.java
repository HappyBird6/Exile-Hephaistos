package com.poe2craft.craftingsupport.testroutes.application;

import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingPlan;
import com.poe2craft.shared.crafting.domain.CraftingAction;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** 절사 카오스가 빗나간 실제 아이템에서 새 옵션을 제거하고 기존 목표를 다시 뽑을 수 있는지 검사한다. */
final class WhittlingRecovery {
  /** 제작 경로에 쓸 수 있는 절사 단독·왼쪽 말소 병용·오른쪽 말소 병용 조합이다. */
  static final List<Set<WorkbenchOmen>> OMEN_COMBINATIONS =
      List.of(
          Set.of(WorkbenchOmen.WHITTLING),
          Set.of(WorkbenchOmen.WHITTLING, WorkbenchOmen.SINISTRAL_ERASURE),
          Set.of(WorkbenchOmen.WHITTLING, WorkbenchOmen.DEXTRAL_ERASURE));

  /** RECOVERABLE은 한 번 더 노릴 수 있음, FAILURE는 보호 위반 또는 재시도 불가, UNKNOWN은 전이 미확정이다. */
  enum Kind {
    RECOVERABLE,
    FAILURE,
    UNKNOWN
  }

  /** 계산은 아이템이나 작업대의 공개 상태를 변경하지 않는다. */
  private WhittlingRecovery() {}

  /**
   * 한 미적중 결과에서 각 목표 티어 집합의 복구 여부를 판단한다. 성공 여부와 보호 옵션 손실을 먼저 구분한다. 여러 목표가 남으면 같은 화폐·제거 ID·징조의 풀을 최초
   * 조회 순서대로 보관한다. 미검증 풀(null)도 한 번만 조회한다.
   */
  static Function<Set<String>, Kind> afterMiss(
      WorkbenchSimulator simulator,
      WorkbenchCurrency currency,
      Set<WorkbenchOmen> omens,
      ItemState after,
      String addedId,
      Set<String> removedIds,
      Set<String> protectedIds,
      String requiredRemoval,
      boolean multipleTargets) {
    if (currency.baseAction() != CraftingAction.CHAOS || !OMEN_COMBINATIONS.contains(omens))
      return targets -> Kind.UNKNOWN;
    if (!Collections.disjoint(removedIds, protectedIds) || protectedIds.contains(addedId))
      return targets -> Kind.FAILURE;
    if (after.explicits().stream().noneMatch(m -> m.modifierId().equals(addedId)))
      return targets -> Kind.UNKNOWN;
    var workbench = simulator.forItem(after);
    var abyss =
        after.desecrated().isEmpty() ? null : AbyssCraftingState.from(after, workbench.catalog());
    var known = abyss == null ? after : abyss.knownItem();
    var hidden =
        after.desecrated().stream().anyMatch(slot -> slot.modifierId() == null) ? abyss : null;
    // 동률로 지정 옵션이 남았으면 그 옵션, 지정 옵션을 지웠으면 새로 붙은 옵션을 다음 회차에 교체한다.
    String retryRemoval =
        requiredRemoval != null && !removedIds.contains(requiredRemoval)
            ? requiredRemoval
            : addedId;
    var pools =
        multipleTargets ? new ArrayList<List<ModifierDefinition>>(OMEN_COMBINATIONS.size()) : null;
    return targets -> {
      if (targets.isEmpty()) return Kind.UNKNOWN;
      boolean uncertain = false;
      for (int i = 0; i < OMEN_COMBINATIONS.size(); i++) {
        List<ModifierDefinition> pool;
        if (pools != null && i < pools.size()) pool = pools.get(i);
        else {
          pool =
              replacementPool(
                  workbench, known, hidden, currency, OMEN_COMBINATIONS.get(i), retryRemoval);
          if (pools != null) pools.add(pool);
        }
        if (pool == null) uncertain = true;
        else if (pool.stream().anyMatch(d -> d.weight() > 0 && targets.contains(d.id())))
          return Kind.RECOVERABLE;
      }
      return uncertain ? Kind.UNKNOWN : Kind.FAILURE;
    };
  }

  /** 지정 명시 옵션을 실제로 제거한 작업대 분기의 추가 후보만 조회한다. 미검증 계획은 null, 제거 불가는 빈 목록이다. */
  static List<ModifierDefinition> replacementPool(
      WorkbenchSimulator workbench,
      ItemState item,
      AbyssCraftingState hidden,
      WorkbenchCurrency currency,
      Set<WorkbenchOmen> omens,
      String removalId) {
    if (hidden != null) {
      var removal =
          hidden.chaosRemovalCandidates(omens, workbench.catalog()).stream()
              .filter(
                  slot -> slot.modifier() != null && slot.modifier().modifierId().equals(removalId))
              .findFirst();
      if (removal.isEmpty()) return List.of();
      var plan =
          workbench.abyssPlan(
              hidden,
              currency,
              omens.stream()
                  .map(WorkbenchOmen::id)
                  .collect(java.util.stream.Collectors.toUnmodifiableSet()));
      if (!plan.available() && RecipeTransitions.unknownAbyssRejection(plan.reason())) return null;
      for (var branch : plan.branches())
        if (removal.get().id().equals(branch.removedSlotId())) return branch.candidates();
      return List.of();
    }
    if (workbench.chaosRemovalCandidates(item, currency, omens).stream()
        .noneMatch(mod -> mod.modifierId().equals(removalId))) return List.of();
    var plan = workbench.recipePlan(item, currency, omens);
    if (plan.status() == AutomaticCraftingPlan.Status.UNSUPPORTED) return null;
    for (var branch : plan.branches())
      if (branch.remaining().explicits().stream()
          .noneMatch(mod -> mod.modifierId().equals(removalId))) return branch.candidates();
    return List.of();
  }
}
