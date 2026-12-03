package com.poe2craft.craftingsupport.testroutes.application;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import java.util.*;
import java.util.function.IntFunction;

/** 확정 제물을 추가한 단계만 빼고 실제로 검증된 이력·관측·상태가 같다면 엑잘을 택한다. */
final class ExaltedDonors {
  private record Pair(
      int card,
      boolean lucky,
      AffixType side,
      List<Step> prefix,
      List<ItemState> before,
      String essence,
      List<Integer> acquired,
      List<Step> suffix,
      List<Integer> after) {}

  private record Candidate(Pair key, List<Double> chances, double probability) {
    boolean dominates(Candidate bone) {
      if (probability < bone.probability) return false;
      for (int i = 0; i < chances.size(); i++)
        if (chances.get(i) < bone.chances.get(i)) return false;
      return true;
    }
  }

  static List<Route> prefer(
      ItemCatalog catalog, ItemState start, List<ItemState> states, List<Route> routes) {
    var bones = new HashMap<Pair, List<Map.Entry<Route, Candidate>>>();
    for (var route : routes) {
      IntFunction<ItemState> frame = j -> states.get(route.stateIndices().get(j));
      for (var b : pairs(catalog, start, frame, route, 0, true))
        bones.computeIfAbsent(b.key(), ignored -> new ArrayList<>()).add(Map.entry(route, b));
    }
    if (bones.isEmpty()) return routes;
    Set<Route> replaced = Collections.newSetFromMap(new IdentityHashMap<>());
    for (var route : routes) {
      IntFunction<ItemState> frame = j -> states.get(route.stateIndices().get(j));
      for (var e : pairs(catalog, start, frame, route, 0, false))
        for (var b : bones.getOrDefault(e.key(), List.of()))
          if (e.dominates(b.getValue())) replaced.add(b.getKey());
    }
    return routes.stream().filter(r -> !replaced.contains(r)).toList();
  }

  /** 복구 탐색은 첫 완주 기록을 보존하고, 같은 이력의 검증된 엑잘 대안을 찾으면 그것을 선택한다. */
  static final class Recovery {
    private final ItemCatalog catalog;
    private final int from;
    private Route selected;
    private List<Candidate> fallback = List.of();

    Recovery(ItemCatalog catalog, int from) {
      this.catalog = catalog;
      this.from = from;
    }

    Route consider(Route route, List<ItemState> frames) {
      var start = frames.getFirst();
      IntFunction<ItemState> frame = j -> frames.get(j + 1);
      if (selected == null
          || pairs(catalog, start, frame, route, from, false).stream()
              .anyMatch(
                  e ->
                      fallback.stream().anyMatch(b -> e.key().equals(b.key()) && e.dominates(b)))) {
        selected = route;
        fallback = pairs(catalog, start, frame, route, from, true);
      }
      return selected;
    }

    boolean needsAlternative() {
      return !fallback.isEmpty();
    }
  }

  private static List<Candidate> pairs(
      ItemCatalog catalog,
      ItemState start,
      IntFunction<ItemState> frame,
      Route route,
      int from,
      boolean bone) {
    if (route.probability() == null) return List.of();
    var result = new ArrayList<Candidate>();
    for (int i = from + 1; i < route.steps().size(); i++) {
      var replacement = route.steps().get(i);
      if ((!bone && !route.steps().get(i - 1).dummy())
          || bone != replacement.consumedDesecratedSlot()
          || !certain(replacement)
          || !replacement.lost().isEmpty()
          || !Step.replacementEssence(replacement.action())) continue;
      var pair = pair(catalog, start, frame, route, i, from);
      if (pair != null) result.add(pair);
    }
    return result;
  }

  private static Candidate pair(
      ItemCatalog catalog,
      ItemState start,
      IntFunction<ItemState> frame,
      Route route,
      int use,
      int from) {
    var steps = route.steps();
    var replacement = steps.get(use);
    var staged = frame.apply(use - 1);
    var after = frame.apply(use);
    int prep = use - 1;
    AffixType side;
    if (replacement.consumedDesecratedSlot()) {
      if (staged.desecrated().size() != 1 || !after.desecrated().isEmpty()) return null;
      var donor = staged.desecrated().getFirst();
      if (donor.modifierId() != null) return null;
      side = donor.side();
      // 훼손을 먼저 하고 그 사이에 엑잘·소멸을 한 기록도 실제 동등한 제작 순서와 비교한다.
      // 슬롯이 분열 조건, 훼손 공개, 에센스 복구 등에 쓰인 경우는 순수 제물이 아니다.
      while (prep > from && frame.apply(prep - 1).desecrated().equals(staged.desecrated())) {
        var intervening = steps.get(prep);
        if (intervening.fracturedModifierId() != null
            || intervening.consumedDesecratedSlot()
            || intervening.action().equals("REVEAL")) return null;
        prep--;
      }
      var before = prep == 0 ? start : frame.apply(prep - 1);
      if (!before.desecrated().isEmpty()
          || !frame.apply(prep).withDesecrated(List.of()).equals(before)) return null;
    } else {
      var preparation = steps.get(prep);
      if (!preparation.dummy() || !preparation.action().equals("EXALTED")) return null;
      var before = prep == 0 ? start : frame.apply(prep - 1);
      if (!before.desecrated().isEmpty()
          || staged.explicits().size() != before.explicits().size() + 1) return null;
      var added =
          staged.explicits().stream().filter(m -> !before.explicits().contains(m)).findFirst();
      if (added.isEmpty() || after.explicits().contains(added.get())) return null;
      side = catalog.find(added.get().modifierId()).orElseThrow().affixType();
    }
    var preparation = steps.get(prep);
    if (!certain(preparation) || !preparation.acquired().isEmpty() || !preparation.lost().isEmpty())
      return null;

    // 에센스가 목표를 확정 부여하더라도 지울 후보가 여럿이면 엑잘과 훼손을 대체하지 않는다.
    var preEssence = prep == use - 1 ? (prep == 0 ? start : frame.apply(prep - 1)) : staged;
    if (preEssence.explicits().stream()
        .anyMatch(
            m ->
                !m.fractured()
                    && (replacement.omens().isEmpty()
                        || catalog.find(m.modifierId()).orElseThrow().affixType() == side)))
      return null;

    var frames = new ArrayList<ItemState>(use - 1);
    var prefix = new ArrayList<Step>(use - 1);
    var suffix = new ArrayList<Step>(steps.size() - use - 1);
    var chances = new ArrayList<Double>(steps.size() - 1);
    for (int j = 0; j < steps.size(); j++) {
      if (j == prep) continue;
      var step = steps.get(j);
      if (step.chance() != null && step.chance().probability() == null) return null;
      chances.add(step.chance() != null ? step.chance().probability() : 1d);
      if (j < use) {
        prefix.add(step.donorComparisonAction());
        frames.add(j < prep ? frame.apply(j) : frame.apply(j).withDesecrated(List.of()));
      } else if (j > use) suffix.add(step.donorComparisonAction());
    }
    var key =
        new Pair(
            route.cardIndex(),
            route.lucky(),
            side,
            prefix,
            frames,
            replacement.action(),
            replacement.acquired(),
            suffix,
            route.stateIndices().subList(use, steps.size()));
    return new Candidate(key, chances, route.probability());
  }

  private static boolean certain(Step step) {
    return step.chance() != null && Double.valueOf(1).equals(step.chance().probability());
  }

  private ExaltedDonors() {}
}
