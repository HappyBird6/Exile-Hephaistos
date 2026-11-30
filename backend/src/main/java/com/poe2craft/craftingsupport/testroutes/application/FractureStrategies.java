package com.poe2craft.craftingsupport.testroutes.application;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Chance;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.ProbabilityBounds;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchDefinitions;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import java.math.BigDecimal;
import java.util.*;

/**
 * 같은 아이템과 제작 이력에서 분열을 선택한 경우를 비교한다. 분열 결과는 배타적이지만, 같은 결과에서 선택할 수 있는 여러 제작법은 배타적 확률 사건이 아니다. 따라서 각
 * 결과에서 같은 교체 에센스를 선택한 뒤 실제로 갈라지는 제거 사건만 합산하고, 같은 관측에서 선택하는 다른 제작법은 한 번만 센다.
 */
public final class FractureStrategies {
  /** 그룹 식별자와 0부터 세는 분열 단계, 시작부터의 전략·무분열 완주 확률, 해당 분열 결과를 관측한 뒤의 완주 확률이다. */
  public record Recommendation(
      String decisionId,
      int stepIndex,
      Chance successChance,
      Chance baselineChance,
      Chance conditionalChance) {}

  /** 같은 실제 행동·관측을 식별한다. 대표 아이템의 굴림이나 경로에 붙인 표시 확률로 무분열 대안을 제외하지 않는다. */
  private record Observation(
      String action,
      Set<String> omens,
      List<Integer> acquired,
      List<Integer> lost,
      boolean consumedDesecratedSlot,
      Integer socket,
      boolean dummy,
      boolean repeatUntilHit,
      Integer maxUses,
      Integer repeatTarget) {
    /** 준비·목표·재시도 선택은 동일하게 유지하고 추정값만 생략한다. */
    static Observation of(Step s) {
      return of(s, false);
    }

    /** 교체 에센스 선택 시에는 제거 결과를 그 다음 관측으로 분리한다. */
    static Observation of(Step s, boolean beforeRemoval) {
      return new Observation(
          s.action(),
          Set.copyOf(s.omens()),
          s.acquired(),
          beforeRemoval ? List.of() : s.lost(),
          !beforeRemoval && s.consumedDesecratedSlot(),
          s.socketIndex(),
          s.dummy(),
          s.repeatUntilHit(),
          s.maxUses(),
          s.repeatTarget());
    }
  }

  /** 동일 카드에서 분열하기 전까지 실제로 선택하고 관측한 제작 이력이다. */
  private record History(int card, List<Observation> prefix) {
    /** 주어진 완주 경로에서 결정 직전까지의 이력을 읽는다. */
    static History at(Route route, int depth) {
      return new History(
          route.cardIndex(),
          route.steps().subList(0, depth).stream().map(Observation::of).toList());
    }
  }

  /** 분열 전략은 같은 제작 이력으로 같은 실제 아이템에 도달한 결과끼리만 합산한다. */
  private record Decision(History history, ItemState item, int fractureIndex) {}

  /** 확인한 완주 질량의 하한·상한이다. 출발점 이후의 조건부 확률로 바꿀 때만 나눈다. */
  private record Mass(double lower, double upper) {
    /** 확률이나 구간이 없으면 가능한 전체 구간을 사용한다. */
    static Mass of(Double probability, ProbabilityBounds bounds) {
      if (probability != null) return new Mass(probability, probability);
      return bounds == null ? new Mass(0, 1) : new Mass(bounds.lower(), bounds.upper());
    }

    /** 시작부터 완주에 이른 질량이며, 분열한 경로에는 실제 추첨 확률이 이미 곱해져 있다. */
    static Mass of(Route route) {
      return of(route.probability(), route.probabilityBounds());
    }

    /** 구조가 확인된 분열 결과에 도달한 누적 질량이다. */
    static Mass of(Chance chance) {
      return chance == null ? new Mass(0, 1) : of(chance.probability(), chance.probabilityBounds());
    }

    /** 표시 가능한 정확값 또는 구간으로 반환한다. */
    Chance wire() {
      return lower == upper
          ? new Chance(lower, null)
          : new Chance(null, new ProbabilityBounds(lower, upper));
    }

    /** 관측한 특정 결과를 분모로 한다. 분모의 하한이 0이면 조건부 상한은 1이다. */
    Chance given(Mass reached) {
      if (lower == upper && reached.lower == reached.upper) {
        return new Chance(Math.min(1, lower / reached.upper), null);
      }
      var lo = Math.max(0, Math.nextDown(lower / reached.upper));
      var hi = reached.lower == 0 ? 1 : Math.min(1, Math.nextUp(upper / reached.lower));
      return new Mass(Math.min(1, lo), hi).wire();
    }
  }

  /** 동일 에센스 사용 뒤 관측하는 배타적 결과다. 더미의 예시 값이나 후속 행동은 관측을 나누지 않는다. */
  private record Removal(List<Integer> lost, boolean consumedSlot) {
    private static final Removal NONE = new Removal(List.of(), false);
  }

  /** 분열·무분열 대안을 같은 기준으로 비교한다. 실제 확률 및 디바인 한도를 제거한 확률의 상한은 각각 평가한다. */
  private enum Score {
    CRAFTING_LOWER,
    ACTUAL_UPPER,
    CRAFTING_UPPER
  }

  /** 같은 관측 시점에서 선택한 하나의 제작 방법과, 배타적인 관측 후 실제로 선택할 완주 경로들이다. */
  private record Policy(List<Route> leaves, Mass actual, Mass crafting) {
    /** 완주 경로 하나에 이미 이전 관측의 누적 확률이 포함되어 있다. */
    static Policy leaf(Route route, Map<Route, Chance> withoutDivineLimit) {
      return new Policy(List.of(route), Mass.of(route), craftingMass(route, withoutDivineLimit));
    }

    /** 같은 화폐·징조 선택 뒤 지워진 옵션이 다른 사건을 각각 한 번만 더한다. */
    static Policy combine(List<Policy> observations) {
      if (observations.size() == 1) return observations.getFirst();
      var leaves = new ArrayList<Route>();
      var lower = BigDecimal.ZERO;
      var upper = BigDecimal.ZERO;
      var craftingLower = BigDecimal.ZERO;
      var craftingUpper = BigDecimal.ZERO;
      for (var policy : observations) {
        leaves.addAll(policy.leaves);
        lower = lower.add(BigDecimal.valueOf(policy.actual.lower));
        upper = upper.add(BigDecimal.valueOf(policy.actual.upper));
        craftingLower = craftingLower.add(BigDecimal.valueOf(policy.crafting.lower));
        craftingUpper = craftingUpper.add(BigDecimal.valueOf(policy.crafting.upper));
      }
      return new Policy(
          List.copyOf(leaves),
          new Mass(Math.min(1, lower.doubleValue()), Math.min(1, upper.doubleValue())),
          new Mass(
              Math.min(1, craftingLower.doubleValue()), Math.min(1, craftingUpper.doubleValue())));
    }

    /** 같은 관측에서 대체 가능한 행동은 합산하지 않고 비교 기준이 높은 것 하나만 남긴다. */
    Policy better(Policy other, Score score) {
      if (other == null) return this;
      double a = value(score), b = other.value(score);
      if (a != b) return a > b ? this : other;
      if (actual.lower != other.actual.lower)
        return actual.lower > other.actual.lower ? this : other;
      int steps = leaves.stream().mapToInt(r -> r.steps().size()).sum();
      int otherSteps = other.leaves.stream().mapToInt(r -> r.steps().size()).sum();
      return steps <= otherSteps ? this : other;
    }

    /** 분열은 확인한 하한을, 무분열 기준은 가능한 상한을 사용한다. */
    double value(Score score) {
      return switch (score) {
        case CRAFTING_LOWER -> crafting.lower;
        case ACTUAL_UPPER -> actual.upper;
        case CRAFTING_UPPER -> crafting.upper;
      };
    }
  }

  /** 같은 과거 선택·관측을 공유하는 경로에서 다음 선택별, 그 뒤의 제거 결과별로 평가한다. */
  private static Policy bestPolicy(
      List<Route> routes,
      int depth,
      Score score,
      Map<Route, Chance> withoutDivineLimit,
      Set<String> essences) {
    if (routes.size() == 1) return Policy.leaf(routes.getFirst(), withoutDivineLimit);
    Policy best = null;
    var choices = new LinkedHashMap<Observation, Map<Removal, List<Route>>>();
    for (var route : routes) {
      if (route.steps().size() == depth) {
        best = Policy.leaf(route, withoutDivineLimit).better(best, score);
        continue;
      }
      var step = route.steps().get(depth);
      boolean replace = essences.contains(step.action());
      var outcome =
          replace ? new Removal(step.lost(), step.consumedDesecratedSlot()) : Removal.NONE;
      choices
          .computeIfAbsent(Observation.of(step, replace), unused -> new LinkedHashMap<>())
          .computeIfAbsent(outcome, unused -> new ArrayList<>())
          .add(route);
    }
    for (var outcomes : choices.values()) {
      var policies = new ArrayList<Policy>();
      for (var subset : outcomes.values())
        policies.add(bestPolicy(subset, depth + 1, score, withoutDivineLimit, essences));
      best = Policy.combine(policies).better(best, score);
    }
    return best;
  }

  /** 객체에 계산 상태를 저장하지 않는다. */
  private FractureStrategies() {}

  /** 일반 경로를 유지하고, 모든 추첨 결과가 완주 가능하며 무분열보다 엄격하게 유리한 전략의 결과별 경로만 남긴다. */
  static List<Route> recommend(
      ItemState start, List<Route> routes, List<ItemState> states, boolean complete) {
    return recommend(start, routes, states, complete, Map.of());
  }

  /** 신성한 오브로 맞출 수 있는 수치는 반복 한도 안에 맞추기 쉬워지는 효과를 분열 이득에서 제외한다. */
  static List<Route> recommend(
      ItemState start,
      List<Route> routes,
      List<ItemState> states,
      boolean complete,
      Map<Route, Chance> withoutDivineLimit) {
    return recommend(start, routes, states, complete, withoutDivineLimit, List.of());
  }

  /** 미확정 절사에 도달한 무분열 이력은 기준 확률의 상한 비교에만 포함한다. */
  static List<Route> recommend(
      ItemState start,
      List<Route> routes,
      List<ItemState> states,
      boolean complete,
      Map<Route, Chance> withoutDivineLimit,
      List<Route> ordinaryUpperBounds) {
    var ordinary = new ArrayList<Route>();
    var groups = new LinkedHashMap<Decision, List<Route>>();
    var depths = new TreeSet<Integer>();
    for (var route : routes) {
      int i = 0;
      while (i < route.steps().size() && !isFracture(route.steps().get(i))) i++;
      if (i == route.steps().size()) ordinary.add(route);
      else if (complete) {
        // 준비 디바인까지 생략한 동일 출발점과 비교한다. 추첨 후보 ID는 재굴림 전후 동일하다.
        int decisionDepth = i > 0 && route.steps().get(i - 1).action().equals("DIVINE") ? i - 1 : i;
        var before =
            decisionDepth == 0 ? start : states.get(route.stateIndices().get(decisionDepth - 1));
        groups
            .computeIfAbsent(
                new Decision(History.at(route, decisionDepth), before, i),
                unused -> new ArrayList<>())
            .add(route);
        depths.add(decisionDepth);
      }
    }
    if (groups.isEmpty()) return List.copyOf(ordinary);
    // 현재 규칙 번들의 실제 교체 에센스만 제거 관측을 합산할 수 있다.
    var essences = new HashSet<String>();
    for (var currency : WorkbenchCurrency.values()) {
      var policy = currency.materialPolicy();
      if (policy.kind() == WorkbenchDefinitions.MaterialKind.ESSENCE
          && policy.mode() == WorkbenchDefinitions.MaterialMode.REPLACE)
        essences.add(currency.name());
    }
    var ordinaryByCard = new HashMap<Integer, List<Route>>();
    var originalBest = new HashMap<Integer, Mass>();
    var craftingBest = new HashMap<Integer, Mass>();
    var comparable = new HashSet<History>();
    var histories = new HashSet<History>();
    groups.keySet().forEach(decision -> histories.add(decision.history));
    for (var route : ordinary) {
      // 같은 원본에서 뼈 등 준비를 처음부터 생략하는 대안도 분열보다 유리할 수 있다.
      ordinaryByCard.computeIfAbsent(route.cardIndex(), unused -> new ArrayList<>()).add(route);
      for (int depth : depths.headSet(route.steps().size(), true)) {
        var history = History.at(route, depth);
        if (histories.contains(history)) comparable.add(history);
      }
    }
    ordinaryByCard.forEach(
        (card, alternatives) -> {
          originalBest.put(
              card,
              bestPolicy(alternatives, 0, Score.ACTUAL_UPPER, withoutDivineLimit, essences).actual);
          craftingBest.put(
              card,
              bestPolicy(alternatives, 0, Score.CRAFTING_UPPER, withoutDivineLimit, essences)
                  .crafting);
        });
    var affectedCards = new HashSet<Integer>();
    for (var bound : ordinaryUpperBounds) {
      var alternatives = ordinaryByCard.get(bound.cardIndex());
      if (alternatives != null) {
        alternatives.add(bound);
        affectedCards.add(bound.cardIndex());
      }
    }
    for (int card : affectedCards) {
      var alternatives = ordinaryByCard.get(card);
      var baseline = originalBest.get(card);
      var possible = bestPolicy(alternatives, 0, Score.ACTUAL_UPPER, withoutDivineLimit, essences);
      originalBest.put(card, new Mass(baseline.lower, possible.actual.upper));
      var crafting =
          bestPolicy(alternatives, 0, Score.CRAFTING_UPPER, withoutDivineLimit, essences);
      craftingBest.put(card, crafting.crafting);
    }
    var selected = new IdentityHashMap<Route, Recommendation>();
    int number = 0;
    for (var entry : groups.entrySet()) {
      var decision = entry.getKey();
      if (!comparable.contains(decision.history)) continue;
      choose(
          "fracture-" + ++number,
          decision.fractureIndex,
          decision.item,
          entry.getValue(),
          originalBest.get(decision.history.card),
          craftingBest.get(decision.history.card),
          withoutDivineLimit,
          essences,
          selected);
    }
    var output = new ArrayList<>(ordinary);
    for (var route : routes) {
      var recommendation = selected.remove(route);
      if (recommendation != null) output.add(route.withFractureStrategy(recommendation));
    }
    return List.copyOf(output);
  }

  /** 수치 재굴림 단계가 없는 경로에는 실제 완주 확률을 그대로 쓴다. */
  private static Mass craftingMass(Route route, Map<Route, Chance> withoutDivineLimit) {
    var chance = withoutDivineLimit.get(route);
    return chance == null ? Mass.of(route) : Mass.of(chance);
  }

  /** 특정 결정점의 가능한 모든 확정 결과마다 완주 확률의 하한이 가장 높은 경로 하나를 고른다. */
  private static void choose(
      String id,
      int depth,
      ItemState before,
      List<Route> candidates,
      Mass baseline,
      Mass craftingBaseline,
      Map<Route, Chance> withoutDivineLimit,
      Set<String> essences,
      Map<Route, Recommendation> selected) {
    var eligible = new LinkedHashSet<String>();
    before.explicits().stream().map(ModifierInstance::modifierId).forEach(eligible::add);
    if (craftingBaseline.upper >= 1
        || baseline.upper >= 1
        || eligible.isEmpty()
        || eligible.size() != before.explicits().size()) return;
    var branches = new LinkedHashMap<String, List<Route>>();
    for (var route : candidates) {
      var step = route.steps().get(depth);
      String hit = step.fracturedModifierId();
      var mass = Mass.of(route);
      var reached = Mass.of(step.reachChance());
      var chance = step.chance();
      if (!eligible.contains(hit)
          || chance == null
          || chance.probability() == null
          || chance.probability() != 1.0 / eligible.size()
          || !(mass.lower > 0)
          || step.reachChance() == null
          || !(reached.upper > 0)
          || mass.lower > Math.nextUp(reached.upper)) continue;
      branches.computeIfAbsent(hit, unused -> new ArrayList<>()).add(route);
    }
    if (!branches.keySet().equals(eligible)) return;
    var lower = BigDecimal.ZERO;
    var upper = BigDecimal.ZERO;
    var guaranteed = BigDecimal.ZERO;
    var crafting = BigDecimal.ZERO;
    Mass commonReach = null;
    var policies = new ArrayList<Policy>();
    for (var alternatives : branches.values()) {
      var branch =
          bestPolicy(alternatives, depth + 1, Score.CRAFTING_LOWER, withoutDivineLimit, essences);
      var mass = branch.actual;
      for (var leaf : branch.leaves) {
        var reached = Mass.of(leaf.steps().get(depth).reachChance());
        // 같은 분열 결과에서 이어지는 여러 복구도 동일하고 실제로 도달한 결정점이어야 한다.
        if (commonReach != null && !commonReach.equals(reached)) return;
        commonReach = reached;
        crafting =
            crafting.add(
                new BigDecimal(Math.nextDown(craftingMass(leaf, withoutDivineLimit).lower)));
        guaranteed = guaranteed.add(new BigDecimal(Math.nextDown(Mass.of(leaf).lower)));
      }
      if (mass.lower > Math.nextUp(commonReach.upper)) return;
      policies.add(branch);
      lower = lower.add(BigDecimal.valueOf(mass.lower));
      upper = upper.add(BigDecimal.valueOf(mass.upper));
    }
    if (crafting.compareTo(new BigDecimal(Math.nextUp(craftingBaseline.upper))) <= 0) return;
    if (guaranteed.compareTo(new BigDecimal(Math.nextUp(baseline.upper))) <= 0) return;
    var combined =
        lower.compareTo(upper) == 0
            ? new Chance(Math.min(1, lower.doubleValue()), null)
            : new Mass(
                    Math.max(0, Math.nextDown(lower.doubleValue())),
                    Math.min(1, Math.nextUp(upper.doubleValue())))
                .wire();
    for (var branch : policies) {
      var recommendation =
          new Recommendation(
              id, depth, combined, baseline.wire(), branch.actual.given(commonReach));
      for (var leaf : branch.leaves) selected.put(leaf, recommendation);
    }
  }

  /** 작업대의 분열 화폐를 식별한다. */
  private static boolean isFracture(Step step) {
    return WorkbenchCurrency.FRACTURING.name().equals(step.action());
  }
}
