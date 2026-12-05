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

  /** 한 요청의 모든 경로와 등급에 걸쳐 허용하는 작업대 실행 횟수다. */
  static final int REQUEST_ATTEMPTS = 1024;

  /** 남은 실행 횟수다. 성공, 실패 또는 지원하지 않는 입력을 확인한 실행 모두 한 번 차감한다. */
  private static final class Budget {
    /** 아직 시도할 수 있는 횟수다. */
    private int remaining;

    /** 요청의 초기 한도를 보관한다. */
    Budget(int remaining) {
      this.remaining = remaining;
    }

    /** 서로 다른 새 입력을 평가할 수 있는지 확인한다. */
    boolean available() {
      return remaining > 0;
    }

    /** 실행 전에 한 단위를 차감하며, 더 쓸 수 없으면 false를 반환한다. */
    boolean spend() {
      if (!available()) return false;
      remaining--;
      return true;
    }
  }

  /** 표본의 결과 상태와 그 상태에서 이번에 붙은 옵션을 보존한다. */
  private record Sample(ItemState state, List<ModifierInstance> modifiers) {}

  /** 경로·단계 번호와 화폐 등급은 예시 위치를, 결과 상태와 추가 옵션은 작업대와 동일한 표시를 제공한다. */
  record Preview(
      int routeIndex,
      int stepIndex,
      String action,
      ItemState state,
      List<ModifierInstance> modifiers) {}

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
      RandomGenerator random,
      int attemptBudget) {
    var previews = new ArrayList<Preview>();
    var samples = new HashMap<Draw, Optional<Sample>>();
    var budget = new Budget(attemptBudget);
    for (int i = 0; i < routes.size(); i++) {
      var route = routes.get(i);
      var goals = new HashSet<String>();
      cards.get(route.cardIndex()).options().forEach(option -> goals.addAll(option.modifierIds()));
      for (int j = 0; j < route.steps().size(); j++) {
        var step = route.steps().get(j);
        String base = step.action().replaceFirst("^(GREATER|PERFECT)_", "");
        boolean exalt = base.equals("EXALTED");
        if (!exalt && !base.equals("CHAOS")) continue;
        var before = j == 0 ? start : states.get(route.stateIndices().get(j - 1));
        // 목표 적중 단계는 선택 가능한 등급마다 표본을 준비하고, 비목표 엑잘 단계는 기본 등급만 쓴다.
        var actions =
            exalt && (step.dummy() || step.acquired().isEmpty())
                ? List.of(base)
                : step.dummy()
                    ? List.of(step.action())
                    : List.of(base, "GREATER_" + base, "PERFECT_" + base);
        for (var action : actions) {
          var draw =
              new Draw(before, goals, WorkbenchCurrency.valueOf(action), Set.copyOf(step.omens()));
          var sample = samples.get(draw);
          if (sample == null) {
            // 예산이 소진되어도 뒤에 나오는 동일 입력에는 이미 뽑은 표본을 연결한다.
            if (!budget.available()) continue;
            sample = sample(simulator.forItem(before), draw, random, budget);
            samples.put(draw, sample);
          }
          if (sample.isPresent()) {
            var roll = sample.get();
            previews.add(new Preview(i, j, action, roll.state(), roll.modifiers()));
          }
        }
      }
    }
    return List.copyOf(previews);
  }

  /** 미적중을 조건으로 하는 거절 표본이다. 작업대가 동일한 방식으로 티어·수치·슬롯과 징조를 처리한다. */
  private static Optional<Sample> sample(
      WorkbenchSimulator workbench, Draw draw, RandomGenerator random, Budget budget) {
    for (int i = 0; i < ATTEMPTS && budget.spend(); i++) {
      WorkbenchSimulator.Result result;
      try {
        result = workbench.apply(draw.before(), draw.action(), draw.omens(), random);
      } catch (IllegalArgumentException unsupported) {
        // 탐색용 준비 상태가 실제 작업대 입력으로 유효하지 않으면 표시 예시가 없다.
        return Optional.empty();
      }
      if (!result.applied()) return Optional.empty();
      var added =
          result.state().explicits().stream()
              .filter(modifier -> !draw.before().explicits().contains(modifier))
              .toList();
      if (!added.isEmpty()
          && added.stream().noneMatch(modifier -> draw.goals().contains(modifier.modifierId())))
        return Optional.of(new Sample(result.state(), added));
    }
    return Optional.empty();
  }
}
