package com.poe2craft.craftingsupport.testroutes.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.ProbabilityBounds;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.shared.crafting.domain.QualityLimitRules;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.probability.Fraction;
import java.math.BigDecimal;
import java.util.*;

/** 완주 경로의 실제 예시 상태에서 같은 화폐의 다른 관측을 찾는다. 추천 확률이나 탐색 예산에는 더하지 않는다. */
public final class RecipeBranchExamples {
  public record Visit(int routeIndex, int stepIndex) {}

  /** 첫 관측 위치와 확인한 결과를 담는다. partial은 예산으로 일부 실제 굴림을 열거하지 못했음을 뜻한다. */
  public record Point(
      int routeIndex,
      int stepIndex,
      List<Outcome> outcomes,
      @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Visit> equivalentVisits,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean partial) {
    public Point(int routeIndex, int stepIndex, List<Outcome> outcomes) {
      this(routeIndex, stepIndex, outcomes, List.of(), false);
    }
  }

  public enum Policy {
    ACQUIRE,
    KEEP,
    CONSUME
  }

  /** A suffix whose probability is conditional on the actual post-exalt state. */
  public record Continuation(Policy policy, Route route) {}

  /** stateIndex는 관측 직후의 예시이며 acquired와 lost는 같은 사용에서 얻거나 잃은 목표 번호다. */
  public record Outcome(
      int stateIndex,
      List<Integer> acquired,
      List<Integer> lost,
      boolean consumedDesecratedSlot,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean blocked,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean exaltRecovery,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean goalMatched,
      @JsonInclude(JsonInclude.Include.NON_NULL) Double outcomeProbability,
      @JsonInclude(JsonInclude.Include.NON_NULL) ProbabilityBounds outcomeProbabilityBounds,
      @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Continuation> continuations) {
    Outcome remap(java.util.function.IntUnaryOperator indices) {
      var mapped =
          continuations.stream()
              .map(c -> new Continuation(c.policy(), c.route().remapStates(indices)))
              .toList();
      return new Outcome(
          indices.applyAsInt(stateIndex),
          acquired,
          lost,
          consumedDesecratedSlot,
          blocked,
          exaltRecovery,
          goalMatched,
          outcomeProbability,
          outcomeProbabilityBounds,
          mapped);
    }

    public Outcome(
        int stateIndex,
        List<Integer> acquired,
        List<Integer> lost,
        boolean consumed,
        boolean blocked,
        boolean exaltRecovery,
        boolean goalMatched,
        Double outcomeProbability,
        List<Continuation> continuations) {
      this(
          stateIndex,
          acquired,
          lost,
          consumed,
          blocked,
          exaltRecovery,
          goalMatched,
          outcomeProbability,
          null,
          continuations);
    }

    public Outcome(
        int stateIndex,
        List<Integer> acquired,
        List<Integer> lost,
        boolean consumed,
        boolean blocked,
        boolean exaltRecovery,
        Double outcomeProbability,
        List<Continuation> continuations) {
      this(
          stateIndex,
          acquired,
          lost,
          consumed,
          blocked,
          exaltRecovery,
          false,
          outcomeProbability,
          continuations);
    }

    public Outcome(
        int stateIndex,
        List<Integer> acquired,
        List<Integer> lost,
        boolean consumed,
        boolean blocked) {
      this(stateIndex, acquired, lost, consumed, blocked, false, false, null, List.of());
    }
  }

  /**
   * @param budget 요청별 예시 수집 예산
   * @param used 한 단계 관측 열거 및 엑잘 후속 경로 검증에 함께 사용한 예산. 빈 조회도 한 단위를 쓴다.
   * @param inputsEvaluated 평가한 고유 입력 수
   * @param outcomesEnumerated 한 단계 관측 열거에서 예산에 반영한 결과 수. 뼈의 한도 초과 확인용 결과는 제외한다.
   * @param budgetLimited 예산 한도로 예시 수집을 생략했는지 여부
   */
  public record Stats(
      int budget, int used, int inputsEvaluated, int outcomesEnumerated, boolean budgetLimited) {}

  /** states는 원래 경로 번호를 보존하는 사전, points는 완전히 열거한 분기점, stats는 본 탐색과 별개인 예시 수집 진단이다. */
  record Examples(List<ItemState> states, List<Point> points, Stats stats) {}

  /** 같은 카드·입력 상태·행동의 작업대 풀은 한 번만 평가한다. */
  private record Input(int card, int before, String action, List<String> omens) {}

  /** 미공개 슬롯에서 공개할 수 있는 옵션을 정하는 접두·접미 방향, 최소 옵션 레벨과 후보 풀이다. */
  private record RevealCondition(AffixType side, Integer minimumModifierLevel, String revealPool) {}

  /** 동일 목표 변화·분열 결과·미공개 슬롯 변화·임시 품질 상한 정리는 화면에서 실제 상태 하나로 예시한다. */
  private record Observation(
      List<Integer> acquired,
      List<Integer> lost,
      String fractured,
      boolean consumed,
      boolean removedTemporaryQualityCap,
      boolean blocked,
      ItemState exaltState,
      Map<RevealCondition, Integer> remainingRevealConditions) {}

  /** 인스턴스별 상태를 사용하지 않는다. */
  private RecipeBranchExamples() {}

  /** 작업대 슬롯 ID와 저장 순서는 달라도 공개 조건별 남은 개수가 같으면 동일한 관측이다. */
  private static Map<RevealCondition, Integer> remainingRevealConditions(ItemState item) {
    if (item.desecrated().isEmpty()) return Map.of();
    var counts = new HashMap<RevealCondition, Integer>();
    for (var slot : item.desecrated()) {
      if (slot.modifierId() == null) {
        var condition =
            new RevealCondition(slot.side(), slot.minimumModifierLevel(), slot.revealPool());
        counts.merge(condition, 1, Integer::sum);
      }
    }
    return Map.copyOf(counts);
  }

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
      Integer minimumQuality,
      int budget) {
    return collect(simulator, start, cards, routes, original, minimumQuality, budget, null);
  }

  static Examples collect(
      WorkbenchSimulator simulator,
      ItemState start,
      List<RouteCards.Card> cards,
      List<Route> routes,
      List<ItemState> original,
      Integer minimumQuality,
      int budget,
      RecipeRoutePlanner.RecoveryRequest request) {
    var states = new ArrayList<>(original);
    var indices = new HashMap<ItemState, Integer>();
    for (int i = 0; i < original.size(); i++) indices.put(original.get(i), i);
    record RecoveryInput(Input input, List<Integer> target, Object history) {}
    var seen = new HashSet<RecoveryInput>();
    record LawInput(Input input, boolean dummyExalt) {}
    var laws = new HashMap<LawInput, RecipeTransitions.Law>();
    record Draw(LawInput input, List<Integer> target) {}
    record ObservedDraw(List<Outcome> outcomes, boolean partial) {}
    var drawOutcomes = new HashMap<Draw, ObservedDraw>();
    // Histories that independently reached the same completion status may reuse that view.
    var completedViews = new HashMap<List<Outcome>, List<Outcome>>();
    var points = new ArrayList<Point>();
    var currencies = new HashSet<String>();
    for (var currency : WorkbenchCurrency.values()) currencies.add(currency.name());
    boolean qualityWork = Objects.equals(minimumQuality, 40);
    var temporaryCaps =
        cards.stream().map(card -> card.temporaryQualityCap(minimumQuality)).toList();
    var protectedTiers = cards.stream().map(RouteCards.Card::protectedTiers).toList();
    var transitions = new HashMap<Integer, RecipeTransitions>();
    var numericTransitions =
        RecipeTransitions.branchExamples(
            simulator, false, request == null ? null : request.numeric(), List.of());
    int remaining = budget, evaluated = 0, enumerated = 0;
    boolean limited = false;
    for (int i = 0; i < routes.size(); i++) {
      var route = routes.get(i);
      var card = cards.get(route.cardIndex());
      int branchEnd =
          route.exaltFinishFrom() == null ? route.steps().size() : route.exaltFinishFrom();
      for (int j = 0; j < branchEnd; j++) {
        var step = route.steps().get(j);
        // A dummy step is certain only for the preparation itself. Its alternate rolls are real.
        boolean dummyExalt = request != null && step.dummy() && step.action().endsWith("EXALTED");
        if (!dummyExalt && !singleDraw(step)) continue;
        int previous = j == 0 ? -1 : route.stateIndices().get(j - 1);
        var before = previous < 0 ? start : original.get(previous);
        boolean currency = currencies.contains(step.action());
        if (!currency
            && original.get(route.stateIndices().get(j)).desecrated().size()
                <= before.desecrated().size()) continue;
        var input = new Input(route.cardIndex(), previous, step.action(), step.omens());
        boolean exalt = request != null && step.action().endsWith("EXALTED");
        boolean numericExalt = exalt && !dummyExalt && !request.presenceOnly();
        boolean draw = exalt && (dummyExalt || numericExalt || !step.acquired().isEmpty());
        Object history = draw ? ordinaryPrefix(route, j, start, original) : null;
        if (draw && history == null) history = new Visit(i, j);
        if (!seen.add(new RecoveryInput(input, draw ? step.acquired() : List.of(), history)))
          continue;
        var lawInput = new LawInput(input, dummyExalt);
        var drawKey = draw ? new Draw(lawInput, step.acquired()) : null;
        var path = route.steps().subList(0, j + 1);
        var observed = drawKey == null ? null : drawOutcomes.get(drawKey);
        if (observed != null) {
          if (!observed.outcomes().isEmpty())
            points.add(
                new Point(
                    i,
                    j,
                    completedOutcomes(
                        observed.outcomes(),
                        states,
                        request,
                        card,
                        simulator,
                        path,
                        completedViews),
                    List.of(),
                    observed.partial()));
          continue;
        }
        var law = laws.get(lawInput);
        if (law == null) {
          if (remaining == 0) {
            limited = true;
            continue;
          }
          var workbench =
              dummyExalt || numericExalt
                  ? numericTransitions
                  : transitions.computeIfAbsent(
                      route.cardIndex(),
                      unused ->
                          RecipeTransitions.branchExamples(
                              simulator, true, Set.of(), card.options()));
          if (currency) {
            var omens = EnumSet.noneOf(WorkbenchOmen.class);
            step.omens().forEach(id -> omens.add(WorkbenchOmen.fromId(id)));
            var targetIds = new HashSet<String>();
            if (dummyExalt || numericExalt)
              card.options().forEach(option -> targetIds.addAll(option.tiers().keySet()));
            law = workbench.successors(before, step.action(), omens, targetIds, remaining, true);
          } else {
            law =
                workbench.boneOutcomes(before, step.action(), Set.copyOf(step.omens()), remaining);
          }
          int count = law.outcomes().size();
          evaluated++;
          enumerated += count;
          // 상태를 한 건도 만들지 못한 조회도 무제한 반복되지 않도록 한 단위를 쓴다.
          remaining -= Math.max(1, count);
          if (request != null && step.action().endsWith("EXALTED")) laws.put(lawInput, law);
        }
        boolean truncated = !law.complete() && !law.outcomes().isEmpty() && remaining == 0;
        limited |= truncated;
        // Numerical Exalt outcomes have individual masses against the original draw denominator.
        // Keep those rolls even when the budget prevents enumeration of the rest of the pool.
        boolean partial = truncated && (numericExalt || dummyExalt);
        if (!law.complete() && !partial) continue;
        var weights = new HashMap<ItemState, Fraction>();
        var examples = new LinkedHashMap<Observation, ItemState>();
        boolean temporaryCap = temporaryCaps.get(route.cardIndex());
        boolean temporaryCapPresent = temporaryCap && QualityLimitRules.hasBreach(before);
        boolean protectCap = qualityWork && !temporaryCap;
        boolean whittling = step.omens().contains(WorkbenchOmen.WHITTLING.id());
        boolean replacementEssence = Step.replacementEssence(step.action());
        for (var outcome : law.outcomes()) {
          var after = outcome.state();
          if (draw && outcome.probability() != null)
            weights.merge(after, outcome.probability(), Fraction::add);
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
          var hiddenLoss = RecipeMoves.HiddenSlotLoss.between(before, after);
          boolean removedCap = temporaryCapPresent && !QualityLimitRules.hasBreach(after);
          var fractured =
              after.explicits().stream()
                  .filter(ModifierInstance::fractured)
                  .map(ModifierInstance::modifierId)
                  .findFirst()
                  .orElse(null);
          // 보호 목표 손실은 다른 탐색 분기가 미확정이어도 현재 제작의 확정 실패다.
          boolean layoutCleanup =
              card.layout() != null
                  && card.layout().active()
                  && step.action().equals("ANNULMENT")
                  && lost.isEmpty()
                  && card.layout().violations(after, simulator.forItem(after).catalog())
                      < card.layout().violations(before, simulator.forItem(before).catalog());
          boolean blocked =
              !Collections.disjoint(
                      outcome.removedModifierIds(), protectedTiers.get(route.cardIndex()))
                  || (protectCap
                      && outcome.removedModifierIds().contains(QualityLimitRules.BREACH_ID))
                  || (!layoutCleanup
                      && hiddenLoss.blocks(whittling, !lost.isEmpty(), replacementEssence));
          examples.putIfAbsent(
              new Observation(
                  acquired,
                  lost,
                  fractured,
                  hiddenLoss != RecipeMoves.HiddenSlotLoss.NONE,
                  removedCap,
                  blocked,
                  draw ? after : null,
                  remainingRevealConditions(after)),
              after);
        }
        if (examples.isEmpty() || (!partial && !dummyExalt && examples.size() < 2)) {
          if (drawKey != null) drawOutcomes.put(drawKey, new ObservedDraw(List.of(), partial));
          continue;
        }
        // The actual item can need a different suffix even when this roll leaves other goals open.
        boolean splitTarget =
            draw
                && numericExalt
                && examples.keySet().stream()
                        .filter(
                            event -> event.acquired().equals(step.acquired()) && !event.blocked())
                        .limit(2)
                        .count()
                    == 2;
        var outcomes = new ArrayList<Outcome>();
        for (var e : examples.entrySet()) {
          var event = e.getKey();
          var item = e.getValue();
          int index = stateIndex(item, states, indices);
          boolean recovery =
              draw
                  && !event.blocked()
                  && (partial
                      || splitTarget
                      || (dummyExalt && event.acquired().isEmpty())
                      || !event.acquired().equals(step.acquired()));
          var weight = recovery || partial ? weights.get(item) : null;
          // A complete draw adds both orders. A truncated two-addition draw may know only one.
          boolean mayHaveOtherOrders =
              partial && item.explicits().size() == before.explicits().size() + 2;
          outcomes.add(
              new Outcome(
                  index,
                  event.acquired(),
                  event.lost(),
                  event.consumed(),
                  event.blocked(),
                  recovery,
                  false,
                  mayHaveOtherOrders ? null : RecipeRoutePlanner.decimal(weight),
                  mayHaveOtherOrders ? observedProbabilityBounds(weight) : null,
                  List.of()));
        }
        var shared = List.copyOf(outcomes);
        if (drawKey != null) drawOutcomes.put(drawKey, new ObservedDraw(shared, partial));
        points.add(
            new Point(
                i,
                j,
                exalt
                    ? completedOutcomes(
                        shared, states, request, card, simulator, path, completedViews)
                    : shared,
                List.of(),
                partial));
      }
    }
    var recovered =
        recoverExalts(simulator, request, start, cards, routes, points, states, indices, remaining);
    var stats =
        new Stats(
            budget,
            budget - recovered.remaining(),
            evaluated,
            enumerated,
            limited || recovered.limited());
    if (request == null) return new Examples(List.copyOf(states), recovered.points(), stats);
    // Drop tried-but-unpublished examples while keeping every original completion index stable.
    var published = new ArrayList<>(original);
    var publishedIndices = new HashMap<Integer, Integer>();
    java.util.function.IntUnaryOperator publish =
        id -> {
          if (id < original.size()) return id;
          return publishedIndices.computeIfAbsent(
              id,
              k -> {
                published.add(states.get(k));
                return published.size() - 1;
              });
        };
    var publishedOutcomes = new IdentityHashMap<List<Outcome>, List<Outcome>>();
    var publishedPoints =
        linkEquivalentExalts(recovered.points(), routes, start, states).stream()
            .map(
                point ->
                    new Point(
                        point.routeIndex(),
                        point.stepIndex(),
                        publishedOutcomes.computeIfAbsent(
                            point.outcomes(),
                            outcomes ->
                                outcomes.stream().map(outcome -> outcome.remap(publish)).toList()),
                        point.equivalentVisits(),
                        point.partial()))
            .toList();
    return new Examples(List.copyOf(published), publishedPoints, stats);
  }

  /**
   * Ordinary preparation never creates a reveal reservation or a bone-retry barrier. With the same
   * starting board for the draw, resumeExalt then only consults the prior repeat flag and
   * acquisition order (for tier witnesses). Only recognised prefixes can share a suffix proof.
   */
  private record OrdinaryPrefix(boolean repeatedChaos, List<Integer> acquisitionOrder) {}

  private static OrdinaryPrefix ordinaryPrefix(
      Route route, int depth, ItemState start, List<ItemState> states) {
    if (!start.desecrated().isEmpty() || route.fractureStrategy() != null) return null;
    boolean repeated = false;
    var acquired = new ArrayList<Integer>();
    for (int i = 0; i < depth; i++) {
      var s = route.steps().get(i);
      if (!states.get(route.stateIndices().get(i)).desecrated().isEmpty()
          || s.consumedDesecratedSlot()
          || !s.lost().isEmpty()
          || s.fracturedModifierId() != null) return null;
      switch (s.action()) {
        case "CHAOS", "GREATER_CHAOS", "PERFECT_CHAOS" ->
            repeated |= s.repeatUntilHit() || s.maxUses() != null;
        case "EXALTED", "GREATER_EXALTED", "PERFECT_EXALTED", "ANNULMENT", "ESSENCE_BREACH" -> {}
        default -> {
          // Only a real catalyst retains all quality progress on the physical state.
          if (!s.action().startsWith("CATALYST_")) return null;
        }
      }
      acquired.addAll(s.acquired());
    }
    return new OrdinaryPrefix(repeated, acquired);
  }

  /** 부분 질량을 넘지 않는 표시용 하한을 만들고 미열거 순서에는 보수적인 상한을 둔다. */
  private static ProbabilityBounds observedProbabilityBounds(Fraction weight) {
    if (weight == null) return null;
    double lower = RecipeRoutePlanner.decimal(weight);
    if (BigDecimal.valueOf(lower)
            .multiply(new BigDecimal(weight.denominator()))
            .compareTo(new BigDecimal(weight.numerator()))
        > 0) lower = Math.nextDown(lower);
    return new ProbabilityBounds(lower, 1);
  }

  /** A shared draw has no completion status until it is evaluated with the visiting path. */
  private static List<Outcome> completedOutcomes(
      List<Outcome> shared,
      List<ItemState> states,
      RecipeRoutePlanner.RecoveryRequest request,
      RouteCards.Card card,
      WorkbenchSimulator simulator,
      List<Step> path,
      Map<List<Outcome>, List<Outcome>> completedViews) {
    ArrayList<Outcome> completed = null;
    for (int i = 0; i < shared.size(); i++) {
      var outcome = shared.get(i);
      if (outcome.acquired().isEmpty()
          || !request.completes(states.get(outcome.stateIndex()), card, simulator, path)) continue;
      if (completed == null) completed = new ArrayList<>(shared);
      completed.set(
          i,
          new Outcome(
              outcome.stateIndex(),
              outcome.acquired(),
              outcome.lost(),
              outcome.consumedDesecratedSlot(),
              outcome.blocked(),
              outcome.exaltRecovery(),
              true,
              outcome.outcomeProbability(),
              outcome.outcomeProbabilityBounds(),
              outcome.continuations()));
    }
    if (completed == null) return shared;
    var view = List.copyOf(completed);
    return completedViews.computeIfAbsent(view, ignored -> view);
  }

  static List<Point> linkEquivalentExalts(
      List<Point> points, List<Route> routes, ItemState start, List<ItemState> states) {
    record Proof(Point point, List<Integer> target, OrdinaryPrefix prefix, List<Visit> visits) {}
    record Key(Input input, List<Integer> target, OrdinaryPrefix prefix, boolean dummy) {}
    var proofs = new HashMap<Key, Proof>();
    var byPoint = new IdentityHashMap<Point, Proof>();
    for (var point : points) {
      if (point.outcomes().stream().noneMatch(o -> o.goalMatched() || !o.continuations().isEmpty()))
        continue;
      var route = routes.get(point.routeIndex());
      int j = point.stepIndex();
      var prefix = ordinaryPrefix(route, j, start, states);
      if (prefix == null) continue;
      var step = route.steps().get(j);
      var proof = new Proof(point, step.acquired(), prefix, new ArrayList<>());
      proofs.put(
          new Key(
              new Input(
                  route.cardIndex(),
                  j == 0 ? -1 : route.stateIndices().get(j - 1),
                  step.action(),
                  step.omens()),
              step.acquired(),
              prefix,
              step.dummy()),
          proof);
      byPoint.put(point, proof);
    }
    if (proofs.isEmpty()) return points;
    for (int i = 0; i < routes.size(); i++) {
      var route = routes.get(i);
      for (int j = 0; j < route.steps().size(); j++) {
        var step = route.steps().get(j);
        if (!step.action().endsWith("EXALTED") || (!step.dummy() && !singleDraw(step))) continue;
        var proof =
            proofs.get(
                new Key(
                    new Input(
                        route.cardIndex(),
                        j == 0 ? -1 : route.stateIndices().get(j - 1),
                        step.action(),
                        step.omens()),
                    step.acquired(),
                    ordinaryPrefix(route, j, start, states),
                    step.dummy()));
        if (proof != null
            && (proof.point().routeIndex() != i || proof.point().stepIndex() != j)
            && proof.target().equals(step.acquired())
            && proof.prefix().equals(ordinaryPrefix(route, j, start, states)))
          proof.visits().add(new Visit(i, j));
      }
    }
    return points.stream()
        .map(
            point -> {
              var proof = byPoint.get(point);
              return proof == null || proof.visits().isEmpty()
                  ? point
                  : new Point(
                      point.routeIndex(),
                      point.stepIndex(),
                      point.outcomes(),
                      List.copyOf(proof.visits()),
                      point.partial());
            })
        .toList();
  }

  private record Recovery(List<Point> points, int remaining, boolean limited) {}

  private static Recovery recoverExalts(
      WorkbenchSimulator simulator,
      RecipeRoutePlanner.RecoveryRequest request,
      ItemState start,
      List<RouteCards.Card> cards,
      List<Route> routes,
      List<Point> points,
      List<ItemState> states,
      Map<ItemState, Integer> indices,
      int remaining) {
    if (request == null || points.isEmpty())
      return new Recovery(List.copyOf(points), remaining, false);
    boolean limited = false;
    var summaries = new IdentityHashMap<Point, RecoveryOutcomes>();
    // Open boards admit both preserving and spending a donor. Give these decision points and
    // alternate target hits a turn before testing every modifier in a large Exalted pool.
    var actionable =
        points.stream()
            .filter(
                point ->
                    !summaries
                        .computeIfAbsent(
                            point,
                            p ->
                                RecoveryOutcomes.of(
                                    p.outcomes(),
                                    routes
                                        .get(p.routeIndex())
                                        .steps()
                                        .get(p.stepIndex())
                                        .acquired()))
                        .representatives()
                        .isEmpty())
            .toList();
    if (actionable.isEmpty()) return new Recovery(List.copyOf(points), remaining, false);
    var decisions =
        new ArrayList<>(
            actionable.stream()
                .sorted(
                    Comparator.comparingInt(
                        p -> {
                          var route = routes.get(p.routeIndex());
                          var before =
                              p.stepIndex() == 0
                                  ? start
                                  : states.get(route.stateIndices().get(p.stepIndex() - 1));
                          // An empty starting board has no invested affix to protect yet.
                          if (before.explicits().isEmpty()) return Integer.MAX_VALUE;
                          return before.explicits().size()
                              + (int)
                                  before.desecrated().stream()
                                      .filter(slot -> slot.modifierId() == null)
                                      .count();
                        }))
                .toList());
    // Keep the first visible recipe in the first round even if it has a more crowded board.
    var firstVisible = actionable.getFirst();
    if (decisions.getFirst() != firstVisible) {
      decisions.remove(firstVisible);
      decisions.add(1, firstVisible);
    }
    var proofs = new IdentityHashMap<Point, Map<Outcome, List<Continuation>>>();
    recovery:
    for (boolean preferred : List.of(true, false)) {
      for (var point : decisions) {
        var summary = summaries.get(point);
        var candidates =
            preferred ? summary.representatives().iterator() : summary.alternatives().iterator();
        int peersLeft = preferred ? summary.representatives().size() : 1;
        while (candidates.hasNext()) {
          if (remaining == 0) {
            limited = true;
            break recovery;
          }
          var candidate = candidates.next();
          int allowance = Math.max(1, remaining / peersLeft);
          if (preferred) peersLeft--;
          var route = routes.get(point.routeIndex());
          int j = point.stepIndex();
          var before = j == 0 ? start : states.get(route.stateIndices().get(j - 1));
          var event = candidate.event();
          var item = states.get(event.stateIndex());
          var added =
              item.explicits().stream().filter(m -> !before.explicits().contains(m)).toList();
          if (added.size() != 1) continue;
          var step = route.steps().get(j);
          var prefix = new ArrayList<>(route.steps().subList(0, j));
          prefix.add(new Step(step.action(), step.omens(), event.acquired(), event.lost(), null));
          var frames = new ArrayList<ItemState>();
          frames.add(start);
          for (int id : route.stateIndices().subList(0, j)) frames.add(states.get(id));
          frames.add(item);
          var localIndices = new LinkedHashMap<ItemState, Integer>();
          var recovered =
              RecipeRoutePlanner.resumeExalt(
                  simulator,
                  cards.get(route.cardIndex()),
                  route.cardIndex(),
                  request,
                  prefix,
                  frames,
                  added.getFirst().modifierId(),
                  candidate.policy(),
                  allowance,
                  localIndices);
          remaining -= recovered.used();
          if (recovered.route() == null) {
            limited |= recovered.limited();
            continue;
          }
          var local = new ArrayList<>(localIndices.keySet());
          var suffix =
              recovered.route().remapStates(id -> stateIndex(local.get(id), states, indices));
          proofs
              .computeIfAbsent(point, ignored -> new IdentityHashMap<>())
              .computeIfAbsent(event, ignored -> new ArrayList<>())
              .add(new Continuation(candidate.policy(), suffix));
        }
      }
    }
    var completedPoints = new ArrayList<Point>();
    var sharedFallbacks = new HashMap<List<Outcome>, List<Outcome>>();
    for (var point : points) {
      var verified = proofs.get(point);
      if (verified == null) {
        completedPoints.add(
            point.partial()
                ? point
                : new Point(
                    point.routeIndex(),
                    point.stepIndex(),
                    sharedFallbacks.computeIfAbsent(summaries.get(point).fallbacks(), key -> key)));
        continue;
      }
      var outcomes = new ArrayList<Outcome>();
      var unverified = new HashSet<List<Integer>>();
      for (var event : point.outcomes()) {
        var options = verified.get(event);
        if (options != null)
          outcomes.add(
              new Outcome(
                  event.stateIndex(),
                  event.acquired(),
                  event.lost(),
                  event.consumedDesecratedSlot(),
                  false,
                  true,
                  event.goalMatched(),
                  event.outcomeProbability(),
                  event.outcomeProbabilityBounds(),
                  List.copyOf(options)));
        else if (!event.exaltRecovery() || event.goalMatched() || unverified.add(event.acquired()))
          outcomes.add(event);
      }
      completedPoints.add(new Point(point.routeIndex(), point.stepIndex(), List.copyOf(outcomes)));
    }
    return new Recovery(List.copyOf(completedPoints), remaining, limited);
  }

  private record Candidate(Outcome event, Policy policy) {
    static java.util.stream.Stream<Candidate> forOutcome(Outcome event) {
      return event.acquired().isEmpty()
          ? java.util.stream.Stream.of(
              new Candidate(event, Policy.KEEP), new Candidate(event, Policy.CONSUME))
          : java.util.stream.Stream.of(new Candidate(event, Policy.ACQUIRE));
    }
  }

  /** Observation lists may be shared by visits, but continuation proofs belong to each visit. */
  private record RecoveryOutcomes(
      List<Candidate> representatives, List<Outcome> otherMisses, List<Outcome> fallbacks) {
    static RecoveryOutcomes of(List<Outcome> outcomes, List<Integer> intended) {
      var seen = new HashSet<List<Integer>>();
      var representatives = new ArrayList<Candidate>();
      var otherMisses = new ArrayList<Outcome>();
      var fallbacks = new ArrayList<Outcome>();
      for (var outcome : outcomes) {
        if (!outcome.exaltRecovery() || outcome.goalMatched()) fallbacks.add(outcome);
        else if (!intended.containsAll(outcome.acquired())) {
          // 의도하지 않은 목표를 얻은 실제 관측은 보존하되 후속 제작 후보로 올리지 않는다.
          if (seen.add(outcome.acquired())) fallbacks.add(outcome);
        } else if (seen.add(outcome.acquired())) {
          Candidate.forOutcome(outcome).forEach(representatives::add);
          fallbacks.add(outcome);
        } else otherMisses.add(outcome);
      }
      return new RecoveryOutcomes(representatives, otherMisses, List.copyOf(fallbacks));
    }

    java.util.stream.Stream<Candidate> alternatives() {
      return otherMisses.stream().flatMap(Candidate::forOutcome);
    }
  }

  private static int stateIndex(
      ItemState item, List<ItemState> states, Map<ItemState, Integer> indices) {
    return indices.computeIfAbsent(
        item,
        v -> {
          states.add(v);
          return states.size() - 1;
        });
  }
}
