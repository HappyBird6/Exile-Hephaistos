package com.poe2craft.craftingsupport.testroutes.application;

import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingPlan;
import com.poe2craft.shared.crafting.domain.CraftingAction;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import java.util.Collections;
import java.util.List;
import java.util.Set;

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
   * 성공은 호출자가 실제 획득 단계에서 검사한다. 미적중 때에는 이번에 제거된 보호 옵션이 있으면 실패다. 그 외에는 새 옵션이 다음 제거 후보에 들고, 제거한 그 자리에서
   * 목표를 추첨할 수 있는지를 같은 아이템의 작업대 계획으로 검사한다. 동률에서 새 옵션을 지울 수 있는 분기 하나면 충분하다.
   */
  static Kind classifyMiss(
      WorkbenchSimulator simulator,
      WorkbenchCurrency currency,
      Set<WorkbenchOmen> omens,
      ItemState after,
      String addedId,
      Set<String> removedIds,
      Set<String> protectedIds,
      Set<String> targetIds) {
    return classifyMiss(
        simulator, currency, omens, after, addedId, removedIds, protectedIds, targetIds, null);
  }

  /** 제거할 옵션을 지정했는데 동률로 다른 옵션이 지워졌다면, 남은 지정 옵션을 실제로 교체할 수 있어야 복구 가능하다. */
  static Kind classifyMiss(
      WorkbenchSimulator simulator,
      WorkbenchCurrency currency,
      Set<WorkbenchOmen> omens,
      ItemState after,
      String addedId,
      Set<String> removedIds,
      Set<String> protectedIds,
      Set<String> targetIds,
      String requiredRemoval) {
    if (currency.baseAction() != CraftingAction.CHAOS || !OMEN_COMBINATIONS.contains(omens))
      return Kind.UNKNOWN;
    if (!Collections.disjoint(removedIds, protectedIds) || protectedIds.contains(addedId))
      return Kind.FAILURE;
    if (targetIds.isEmpty()
        || after.explicits().stream().noneMatch(m -> m.modifierId().equals(addedId)))
      return Kind.UNKNOWN;
    var workbench = simulator.forItem(after);
    var abyss =
        after.desecrated().isEmpty() ? null : AbyssCraftingState.from(after, workbench.catalog());
    var known = abyss == null ? after : abyss.knownItem();
    var hidden =
        after.desecrated().stream().anyMatch(slot -> slot.modifierId() == null) ? abyss : null;
    String retryRemoval =
        requiredRemoval != null && !removedIds.contains(requiredRemoval)
            ? requiredRemoval
            : addedId;
    boolean uncertain = false;
    for (var retryOmens : OMEN_COMBINATIONS) {
      var pool = replacementPool(workbench, known, hidden, currency, retryOmens, retryRemoval);
      if (pool == null) uncertain = true;
      else if (pool.stream().anyMatch(d -> d.weight() > 0 && targetIds.contains(d.id())))
        return Kind.RECOVERABLE;
    }
    return uncertain ? Kind.UNKNOWN : Kind.FAILURE;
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
