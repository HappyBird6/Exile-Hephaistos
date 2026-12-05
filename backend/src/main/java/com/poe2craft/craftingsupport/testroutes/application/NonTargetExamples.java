package com.poe2craft.craftingsupport.testroutes.application;

import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.*;
import java.util.random.RandomGenerator;

/** 최초 탐색의 실제 단계 입력에서 등급별 비목표 표시 예시를 뽑는다. 경로의 확률·비용에는 반영하지 않는다. */
final class NonTargetExamples {
  /** 요청마다 같은 입력은 한 번만 굴린다. 예산이 작은 미적중 집합을 무제한 재시도하지 않는다. */
  private static final int ATTEMPTS = 32;

  /** routeIndex와 stepIndex는 예시를 적용할 단계, action은 실제 등급, modifiers는 새로 붙은 옵션이다. */
  record Preview(int routeIndex, int stepIndex, String action, List<ModifierInstance> modifiers) {}

  /** 같은 시작 상태와 목표 집합, 화폐와 징조를 사용하는 관측은 하나를 공유한다. */
  private record Draw(
      ItemState before, Set<String> goals, WorkbenchCurrency action, Set<String> omens) {}

  private NonTargetExamples() {}

  /** 각 단계의 시작 상태에서 실제로 해당 등급을 사용했을 때의 예시를 준비한다. */
  static List<Preview> collect(
      WorkbenchSimulator simulator,
      ItemState start,
      List<TestRouteService.Card> cards,
      List<RecipeRoutePlanner.Route> routes,
      List<ItemState> states,
      RandomGenerator random) {
    var previews = new ArrayList<Preview>();
    var samples = new HashMap<Draw, List<ModifierInstance>>();
    for (int i = 0; i < routes.size(); i++) {
      var route = routes.get(i);
      var goals = new HashSet<String>();
      cards.get(route.cardIndex()).options().forEach(option -> goals.addAll(option.modifierIds()));
      for (int j = 0; j < route.steps().size(); j++) {
        var step = route.steps().get(j);
        String base = step.action().replaceFirst("^(GREATER|PERFECT)_", "");
        if (!base.equals("EXALTED") && !base.equals("CHAOS")) continue;
        var before = j == 0 ? start : states.get(route.stateIndices().get(j - 1));
        var actions =
            step.dummy()
                ? List.of(step.action())
                : List.of(base, "GREATER_" + base, "PERFECT_" + base);
        for (var action : actions) {
          var draw =
              new Draw(before, goals, WorkbenchCurrency.valueOf(action), Set.copyOf(step.omens()));
          var sample =
              samples.computeIfAbsent(draw, key -> sample(simulator.forItem(before), key, random));
          if (!sample.isEmpty()) previews.add(new Preview(i, j, action, sample));
        }
      }
    }
    return List.copyOf(previews);
  }

  /** 미적중을 조건으로 하는 거절 표본이다. 작업대가 동일한 방식으로 티어·수치·슬롯과 징조를 처리한다. */
  private static List<ModifierInstance> sample(
      WorkbenchSimulator workbench, Draw draw, RandomGenerator random) {
    for (int i = 0; i < ATTEMPTS; i++) {
      WorkbenchSimulator.Result result;
      try {
        result = workbench.apply(draw.before(), draw.action(), draw.omens(), random);
      } catch (IllegalArgumentException unsupported) {
        // 탐색용 준비 상태가 실제 작업대 입력으로 유효하지 않으면 표시 예시가 없다.
        return List.of();
      }
      if (!result.applied()) return List.of();
      var added =
          result.state().explicits().stream()
              .filter(modifier -> !draw.before().explicits().contains(modifier))
              .toList();
      if (!added.isEmpty()
          && added.stream().noneMatch(modifier -> draw.goals().contains(modifier.modifierId())))
        return added;
    }
    return List.of();
  }
}
