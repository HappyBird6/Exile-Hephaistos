package com.poe2craft.craftingsupport.testroutes.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.*;

/** 완주 경로의 실제 예시 상태에서 같은 화폐의 다른 관측을 찾는다. 추천 확률이나 탐색 예산에는 더하지 않는다. */
public final class RecipeBranchExamples {
  /** routeIndex와 stepIndex는 이 입력·행동을 처음 사용한 기록의 0 기반 위치다. */
  public record Point(int routeIndex, int stepIndex, List<Outcome> outcomes) {}

  /** stateIndex는 관측 직후의 예시이며 acquired와 lost는 같은 사용에서 얻거나 잃은 목표 번호다. */
  public record Outcome(
      int stateIndex,
      List<Integer> acquired,
      List<Integer> lost,
      boolean consumedDesecratedSlot,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean blocked) {}

  /** states는 원래 경로 번호를 보존하고 새 예시만 뒤에 붙인 사전이다. */
  record Examples(List<ItemState> states, List<Point> points) {}

  /** 같은 카드·입력 상태·행동의 작업대 풀은 한 번만 평가한다. */
  private record Input(int card, int before, String action, List<String> omens) {}

  /** 동일 목표 변화·분열 결과·미공개 슬롯 변화는 화면에서 실제 상태 하나로 예시한다. */
  private record Observation(
      List<Integer> acquired,
      List<Integer> lost,
      String fractured,
      boolean consumed,
      boolean blocked,
      AffixType side) {}

  /** 인스턴스별 상태를 사용하지 않는다. */
  private RecipeBranchExamples() {}

  /** 반복 화폐의 중간 굴림과 확정 더미는 제작 기록에서 독립적인 분기점이 아니다. */
  private static boolean singleDraw(Step step) {
    return !step.repeatUntilHit()
        && step.maxUses() == null
        && !step.dummy()
        && step.socketIndex() == null
        && !step.action().equals("DIVINE")
        && !step.action().equals("REVEAL")
        && step.chance() != null
        && !Objects.equals(step.chance().probability(), 1.0);
  }

  /** 각 실제 행동의 관측 종류별 대표만 추가하고 새 예시에는 완주 확률을 부여하지 않는다. */
  static Examples collect(
      WorkbenchSimulator simulator,
      ItemState start,
      List<RouteCards.Card> cards,
      List<Route> routes,
      List<ItemState> original,
      int budget) {
    var states = new ArrayList<>(original);
    var indices = new HashMap<ItemState, Integer>();
    for (int i = 0; i < original.size(); i++) indices.put(original.get(i), i);
    var seen = new HashSet<Input>();
    var points = new ArrayList<Point>();
    var currencies = new HashSet<String>();
    for (var currency : WorkbenchCurrency.values()) currencies.add(currency.name());
    var protectedTiers = cards.stream().map(RouteCards.Card::protectedTiers).toList();
    var transitions = new HashMap<Integer, RecipeTransitions>();
    for (int i = 0; i < routes.size(); i++) {
      var route = routes.get(i);
      var card = cards.get(route.cardIndex());
      for (int j = 0; j < route.steps().size(); j++) {
        var step = route.steps().get(j);
        if (!singleDraw(step)) continue;
        int previous = j == 0 ? -1 : route.stateIndices().get(j - 1);
        if (!seen.add(new Input(route.cardIndex(), previous, step.action(), step.omens())))
          continue;
        var before = previous < 0 ? start : original.get(previous);
        var workbench =
            transitions.computeIfAbsent(
                route.cardIndex(),
                unused -> new RecipeTransitions(simulator, true, Set.of(), card.options()));
        RecipeTransitions.Law law;
        if (currencies.contains(step.action())) {
          var omens = EnumSet.noneOf(WorkbenchOmen.class);
          step.omens().forEach(id -> omens.add(WorkbenchOmen.fromId(id)));
          law = workbench.successors(before, step.action(), omens, Set.of(), budget);
        } else if (original.get(route.stateIndices().get(j)).desecrated().size()
            > before.desecrated().size()) {
          law = workbench.boneOutcomes(before, step.action(), Set.copyOf(step.omens()));
        } else continue;
        var examples = new LinkedHashMap<Observation, ItemState>();
        for (var outcome : law.outcomes()) {
          var after = outcome.state();
          var lost = new ArrayList<Integer>();
          var acquired = new ArrayList<Integer>();
          for (var target : card.options()) {
            var ids = target.tiers().keySet();
            boolean removed = !Collections.disjoint(ids, outcome.removedModifierIds());
            if (removed) lost.add(target.number());
            if ((removed
                    || before.explicits().stream().noneMatch(m -> ids.contains(m.modifierId())))
                && after.explicits().stream().anyMatch(m -> ids.contains(m.modifierId())))
              acquired.add(target.number());
          }
          boolean consumed =
              before.desecrated().stream()
                  .anyMatch(
                      slot ->
                          slot.modifierId() == null
                              && after.desecrated().stream()
                                  .noneMatch(next -> next.id().equals(slot.id())));
          var fractured =
              after.explicits().stream()
                  .filter(ModifierInstance::fractured)
                  .map(ModifierInstance::modifierId)
                  .findFirst()
                  .orElse(null);
          var side =
              after.desecrated().stream()
                  .filter(s -> s.modifierId() == null)
                  .map(ItemState.DesecratedSlot::side)
                  .findFirst()
                  .orElse(null);
          // 보호 목표 손실은 다른 탐색 분기가 미확정이어도 현재 제작의 확정 실패다.
          boolean blocked =
              !Collections.disjoint(
                      outcome.removedModifierIds(), protectedTiers.get(route.cardIndex()))
                  || (step.omens().contains(WorkbenchOmen.WHITTLING.id())
                      && (!lost.isEmpty() || (consumed && side == null)));
          examples.putIfAbsent(
              new Observation(acquired, lost, fractured, consumed, blocked, side), after);
        }
        if (examples.size() < 2) continue;
        var outcomes = new ArrayList<Outcome>();
        examples.forEach(
            (event, item) -> {
              int index =
                  indices.computeIfAbsent(
                      item,
                      value -> {
                        states.add(value);
                        return states.size() - 1;
                      });
              outcomes.add(
                  new Outcome(
                      index, event.acquired(), event.lost(), event.consumed(), event.blocked()));
            });
        points.add(new Point(i, j, List.copyOf(outcomes)));
      }
    }
    return new Examples(List.copyOf(states), List.copyOf(points));
  }
}
