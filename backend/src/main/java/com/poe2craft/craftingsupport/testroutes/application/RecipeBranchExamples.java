package com.poe2craft.craftingsupport.testroutes.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.shared.crafting.domain.QualityLimitRules;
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

  /**
   * @param budget 요청별 예시 수집 예산
   * @param used 예산 사용량. 결과가 없는 조회도 한 단위를 쓴다.
   * @param inputsEvaluated 평가한 고유 입력 수
   * @param outcomesEnumerated 예산에 반영한 전이 결과 수. 뼈의 한도 초과 확인용 결과는 제외한다.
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
    var states = new ArrayList<>(original);
    var indices = new HashMap<ItemState, Integer>();
    for (int i = 0; i < original.size(); i++) indices.put(original.get(i), i);
    var seen = new HashSet<Input>();
    var points = new ArrayList<Point>();
    var currencies = new HashSet<String>();
    for (var currency : WorkbenchCurrency.values()) currencies.add(currency.name());
    boolean qualityWork = Objects.equals(minimumQuality, 40);
    var temporaryCaps =
        cards.stream().map(card -> card.temporaryQualityCap(minimumQuality)).toList();
    var protectedTiers = cards.stream().map(RouteCards.Card::protectedTiers).toList();
    var transitions = new HashMap<Integer, RecipeTransitions>();
    int remaining = budget, evaluated = 0, enumerated = 0;
    boolean limited = false;
    routes:
    for (int i = 0; i < routes.size(); i++) {
      var route = routes.get(i);
      var card = cards.get(route.cardIndex());
      for (int j = 0; j < route.steps().size(); j++) {
        var step = route.steps().get(j);
        if (!singleDraw(step)) continue;
        int previous = j == 0 ? -1 : route.stateIndices().get(j - 1);
        var before = previous < 0 ? start : original.get(previous);
        boolean currency = currencies.contains(step.action());
        if (!currency
            && original.get(route.stateIndices().get(j)).desecrated().size()
                <= before.desecrated().size()) continue;
        if (!seen.add(new Input(route.cardIndex(), previous, step.action(), step.omens())))
          continue;
        if (remaining == 0) {
          limited = true;
          break routes;
        }
        var workbench =
            transitions.computeIfAbsent(
                route.cardIndex(),
                unused -> new RecipeTransitions(simulator, true, Set.of(), card.options()));
        RecipeTransitions.Law law;
        if (currency) {
          var omens = EnumSet.noneOf(WorkbenchOmen.class);
          step.omens().forEach(id -> omens.add(WorkbenchOmen.fromId(id)));
          law = workbench.successors(before, step.action(), omens, Set.of(), remaining);
        } else {
          law = workbench.boneOutcomes(before, step.action(), Set.copyOf(step.omens()), remaining);
        }
        int count = law.outcomes().size();
        evaluated++;
        enumerated += count;
        // 상태를 한 건도 만들지 못한 조회도 무제한 반복되지 않도록 한 단위를 쓴다.
        remaining -= Math.max(1, count);
        if (!law.complete()) {
          if (count > 0 && remaining == 0) {
            limited = true;
            break routes;
          }
          continue;
        }
        var examples = new LinkedHashMap<Observation, ItemState>();
        boolean temporaryCap = temporaryCaps.get(route.cardIndex());
        boolean temporaryCapPresent = temporaryCap && QualityLimitRules.hasBreach(before);
        boolean protectCap = qualityWork && !temporaryCap;
        boolean whittling = step.omens().contains(WorkbenchOmen.WHITTLING.id());
        boolean replacementEssence = Step.replacementEssence(step.action());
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
          var hiddenLoss = RecipeMoves.HiddenSlotLoss.between(before, after);
          boolean removedCap = temporaryCapPresent && !QualityLimitRules.hasBreach(after);
          var fractured =
              after.explicits().stream()
                  .filter(ModifierInstance::fractured)
                  .map(ModifierInstance::modifierId)
                  .findFirst()
                  .orElse(null);
          // 보호 목표 손실은 다른 탐색 분기가 미확정이어도 현재 제작의 확정 실패다.
          boolean blocked =
              !Collections.disjoint(
                      outcome.removedModifierIds(), protectedTiers.get(route.cardIndex()))
                  || (protectCap
                      && outcome.removedModifierIds().contains(QualityLimitRules.BREACH_ID))
                  || hiddenLoss.blocks(whittling, !lost.isEmpty(), replacementEssence);
          examples.putIfAbsent(
              new Observation(
                  acquired,
                  lost,
                  fractured,
                  hiddenLoss != RecipeMoves.HiddenSlotLoss.NONE,
                  removedCap,
                  blocked,
                  remainingRevealConditions(after)),
              after);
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
    return new Examples(
        List.copyOf(states),
        List.copyOf(points),
        new Stats(budget, budget - remaining, evaluated, enumerated, limited));
  }
}
