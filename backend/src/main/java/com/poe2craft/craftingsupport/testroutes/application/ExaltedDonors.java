package com.poe2craft.craftingsupport.testroutes.application;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import java.util.*;

/** 같은 기록에서 즉시 확정 교체할 한 칸만 다르게 준비했다면 엑잘로 준비한 제작법을 추천한다. */
final class ExaltedDonors {
  private record Pair(
      int card,
      double probability,
      boolean lucky,
      AffixType side,
      List<Step> prefix,
      List<Integer> before,
      Step replacement,
      List<Step> suffix,
      List<Integer> after) {}

  static List<Route> prefer(
      ItemCatalog catalog, ItemState start, List<ItemState> states, List<Route> routes) {
    var exalted = new HashSet<Pair>();
    var bones = new IdentityHashMap<Route, List<Pair>>();
    for (var route : routes) {
      if (route.probability() == null) continue;
      var steps = route.steps();
      var indices = route.stateIndices();
      for (int i = 0; i + 1 < steps.size(); i++) {
        var preparation = steps.get(i);
        var replacement = steps.get(i + 1);
        boolean bone = replacement.consumedDesecratedSlot();
        if (!bone && !(preparation.dummy() && preparation.action().equals("EXALTED"))) continue;
        if (!certain(preparation)
            || !certain(replacement)
            || !Step.replacementEssence(replacement.action())
            || !preparation.acquired().isEmpty()
            || !preparation.lost().isEmpty()
            || !replacement.lost().isEmpty()) continue;
        var before = i == 0 ? start : states.get(indices.get(i - 1));
        if (!before.desecrated().isEmpty()) continue;
        var staged = states.get(indices.get(i));
        var after = states.get(indices.get(i + 1));
        AffixType side;
        if (bone) {
          if (staged.desecrated().size() != 1
              || staged.desecrated().getFirst().modifierId() != null
              || !staged.explicits().equals(before.explicits())
              || !after.desecrated().isEmpty()) continue;
          side = staged.desecrated().getFirst().side();
        } else {
          if (staged.explicits().size() != before.explicits().size() + 1) continue;
          var added =
              staged.explicits().stream()
                  .filter(m -> !before.explicits().contains(m))
                  .findFirst()
                  .orElseThrow();
          if (after.explicits().contains(added)) continue;
          side = catalog.find(added.modifierId()).orElseThrow().affixType();
        }
        // 이미 같은 제거 방향에 가변 옵션이 있으면 '목표를 얻을 확률 1'이 '더미 제거 확률 1'을 뜻하지 않는다.
        if (before.explicits().stream()
            .anyMatch(
                m ->
                    !m.fractured()
                        && (replacement.omens().isEmpty()
                            || catalog.find(m.modifierId()).orElseThrow().affixType() == side)))
          continue;
        var pair =
            new Pair(
                route.cardIndex(),
                route.probability(),
                route.lucky(),
                side,
                steps.subList(0, i),
                indices.subList(0, i),
                replacement.withConsumedDesecratedSlot(false),
                steps.subList(i + 2, steps.size()),
                indices.subList(i + 1, indices.size()));
        if (bone) bones.computeIfAbsent(route, unused -> new ArrayList<>()).add(pair);
        else exalted.add(pair);
      }
    }
    if (bones.isEmpty() || exalted.isEmpty()) return routes;
    return routes.stream()
        .filter(r -> Collections.disjoint(bones.getOrDefault(r, List.of()), exalted))
        .toList();
  }

  private static boolean certain(Step step) {
    return step.chance() != null && Double.valueOf(1).equals(step.chance().probability());
  }

  private ExaltedDonors() {}
}
