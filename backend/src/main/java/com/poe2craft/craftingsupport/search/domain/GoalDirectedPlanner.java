package com.poe2craft.craftingsupport.search.domain;

import com.poe2craft.craftingsupport.goal.domain.GoalFilter.Status;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingAction;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingPlan;
import com.poe2craft.shared.crafting.domain.AutomaticCurrencyPolicy;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.probability.Fraction;
import java.util.*;
import java.util.function.Function;

/**
 * 부족한 목표 조건의 획득·준비 단계로 유한 제작 방법을 구성한다.
 *
 * <p>기존 계약: Finite milestone planner. A method acquires a missing predicate, or prepares that
 * acquisition.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code kernel}: 전이커널 ({@code AutomaticCraftingKernel}).
 *   <li>{@code evaluate}: 평가 ({@code Function<ItemState, AutomaticMethodGraph.Progress>}).
 *   <li>{@code inventory}: 등록자료 ({@code List<AutomaticCraftingAction>}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code GoalDirectedPlanner(kernel, evaluate, inventory)}: 전달받은 값으로 구성원을 초기화한다. 입력: {@code
 *       kernel}(전이커널), {@code evaluate}(평가), {@code inventory}(등록자료).
 *   <li>{@code matched(progress)}: 일치한 처리에서 {@code progress.entries}을(를) 사용한다. 입력: {@code
 *       progress}(진행상황). 반환: {@code long}.
 *   <li>{@code advances(source, target)}: advances 처리에서 {@code evaluate.apply}, {@code
 *       after.goal}을(를) 사용한다. 입력: {@code source}(출처), {@code target}(대상). 반환: {@code boolean}.
 *   <li>{@code preserves(before, target)}: preserves 처리에서 {@code evaluate.apply}, {@code
 *       before.entries}을(를) 사용한다. 입력: {@code before}(변경전), {@code target}(대상). 반환: {@code boolean}.
 *   <li>{@code protectedRemoval(source, plan)}: protected·제거 처리에서 {@code evaluate.apply}, {@code
 *       plan.status}을(를) 사용한다. 입력: {@code source}(출처), {@code plan}(계획). 반환: {@code boolean}.
 *   <li>{@code consumesPreparedAffix(source, prepared, next)}: consumes·준비된·접두접미옵션 처리에서 {@code
 *       prepared.explicits}, {@code source.explicits}을(를) 사용한다. 입력: {@code source}(출처), {@code
 *       prepared}(준비된), {@code next}(다음). 반환: {@code boolean}.
 *   <li>{@code guaranteedProtectedRemoval(source, plan)}: guaranteed·Protected·제거 처리에서 {@code
 *       evaluate.apply}, {@code plan.status}을(를) 사용한다. 입력: {@code source}(출처), {@code plan}(계획).
 *       반환: {@code boolean}.
 *   <li>{@code preferAddition(source, choices, currency)}: prefer·추가 처리에서 {@code choices.stream},
 *       {@code c.initial}을(를) 사용한다. 입력: {@code source}(출처), {@code choices}(선택목록), {@code
 *       currency}(화폐).
 *   <li>{@code blockedRefill(source)}: 일반 추가로 목표에 접근할 수 없을 때 소멸 후 사용할 엑잘을 반환한다.
 *   <li>{@code firstChaosPreparation(source)}: 일반 시작에서 진화·제왕 후 소멸과 첫 옵션 카오스 반복을 적용할 수 있는지 확인한다.
 *   <li>{@code lastResortExalted(source)}: 기존 목표를 보존하며 새 목표에 접근하는 기본 엑잘 경로를 구한다.
 *   <li>{@code choices(source)}: 선택목록의 입력에 따른 분기·결과를 처리한다. 입력: {@code source}(출처). 반환: {@code
 *       List<Choice>}.
 *   <li>{@code choices(source, initialStage)}: 선택목록 처리에서 {@code evaluate.apply}, {@code
 *       source.snapshotId}을(를) 사용한다. 입력: {@code source}(출처), {@code initialStage}(초기값·진행단계). 반환:
 *       {@code List<Choice>}.
 * </ul>
 *
 * <p>중첩 타입:
 *
 * <ul>
 *   <li>{@code Choice}: {@code GoalDirectedPlanner}에서 사용하는 선택의 불변 값이다.
 * </ul>
 */
public final class GoalDirectedPlanner {
  /**
   * {@code GoalDirectedPlanner}에서 사용하는 선택의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code initial}: 초기값 ({@code List<AutomaticCraftingAction>}).
   *   <li>{@code cycle}: 주기 ({@code List<AutomaticCraftingAction>}).
   * </ul>
   */
  public record Choice(
      List<AutomaticCraftingAction> initial, List<AutomaticCraftingAction> cycle) {}

  private final AutomaticCraftingKernel kernel;
  private final Function<ItemState, AutomaticMethodGraph.Progress> evaluate;
  private final List<AutomaticCraftingAction> inventory;

  public GoalDirectedPlanner(
      AutomaticCraftingKernel kernel,
      Function<ItemState, AutomaticMethodGraph.Progress> evaluate,
      List<AutomaticCraftingAction> inventory) {
    this.kernel = kernel;
    this.evaluate = evaluate;
    this.inventory = List.copyOf(inventory);
  }

  public static long matched(AutomaticMethodGraph.Progress progress) {
    return progress.entries().stream().filter(s -> s == Status.MATCH).count();
  }

  private boolean advances(ItemState source, ItemState target) {
    var before = evaluate.apply(source);
    var after = evaluate.apply(target);
    return after.goal() == Status.MATCH
        || (preserves(before, target) && matched(after) > matched(before));
  }

  private boolean preserves(AutomaticMethodGraph.Progress before, ItemState target) {
    var after = evaluate.apply(target);
    if (before.entries().size() != after.entries().size()) return false;
    for (int i = 0; i < before.entries().size(); i++)
      if (before.entries().get(i) == Status.MATCH && after.entries().get(i) != Status.MATCH)
        return false;
    return true;
  }

  private boolean protectedRemoval(ItemState source, AutomaticCraftingPlan plan) {
    var before = evaluate.apply(source);
    return plan.status() == AutomaticCraftingPlan.Status.READY
        && plan.branches().stream().anyMatch(b -> preserves(before, b.remaining()));
  }

  private boolean consumesPreparedAffix(
      ItemState source, ItemState prepared, AutomaticCraftingPlan next) {
    var added = prepared.explicits().stream().filter(m -> !source.explicits().contains(m)).toList();
    if (added.size() != 1 || added.getFirst().fractured()) return false;
    return next.branches().stream()
        .anyMatch(
            branch ->
                !branch.remaining().explicits().contains(added.getFirst())
                    && branch.remaining().explicits().containsAll(source.explicits())
                    && branch.remaining().desecrated().equals(source.desecrated())
                    && kernel
                        .representatives(
                            new AutomaticCraftingPlan(
                                AutomaticCraftingPlan.Status.READY,
                                "",
                                List.of(branch),
                                next.uniformCandidates(),
                                next.sourceUrl()))
                        .stream()
                        .anyMatch(target -> advances(source, target)));
  }

  private boolean guaranteedProtectedRemoval(ItemState source, AutomaticCraftingPlan plan) {
    var before = evaluate.apply(source);
    return plan.status() == AutomaticCraftingPlan.Status.READY
        && !plan.branches().isEmpty()
        && plan.branches().stream().allMatch(b -> preserves(before, b.remaining()));
  }

  private void preferAddition(
      ItemState source, LinkedHashSet<Choice> choices, WorkbenchCurrency currency) {
    var direct =
        choices.stream()
            .filter(
                c ->
                    c.initial().isEmpty()
                        && c.cycle().size() == 1
                        && c.cycle().getFirst().currency() == currency)
            .toList();
    var plain =
        direct.stream()
            .filter(c -> c.cycle().getFirst().omens().isEmpty())
            .findFirst()
            .orElse(null);
    if (plain == null) return;
    var laws = new HashMap<Choice, AutomaticCraftingKernel.Result>();
    var basePlan = kernel.plan(source, plain.cycle().getFirst());
    for (var omen : direct) {
      if (omen == plain) continue;
      var plan = kernel.plan(source, omen.cycle().getFirst());
      if (basePlan.branches().equals(plan.branches())
          && basePlan.uniformCandidates() == plan.uniformCandidates()) {
        choices.remove(omen);
        continue;
      }
      var ordinary =
          laws.computeIfAbsent(plain, c -> kernel.expand(source, c.cycle().getFirst(), 5000));
      var improved =
          laws.computeIfAbsent(omen, c -> kernel.expand(source, c.cycle().getFirst(), 5000));
      if (ordinary.status() != AutomaticCraftingKernel.Status.COMPLETE
          || improved.status() != AutomaticCraftingKernel.Status.COMPLETE) continue;
      // Once both complete laws finish the whole objective with certainty, the extra
      // omen cannot improve this goal or a successor search. Their junk-affix laws
      // need not be identical; this is a goal/cost dominance, not item equivalence.
      if (ordinary.outcomes().stream()
              .allMatch(o -> evaluate.apply(o.item()).goal() == Status.MATCH)
          && improved.outcomes().stream()
              .allMatch(o -> evaluate.apply(o.item()).goal() == Status.MATCH)) {
        choices.remove(omen);
        continue;
      }
      var good = ordinary.outcomes().stream().filter(o -> advances(source, o.item())).toList();
      if (good.isEmpty()) continue;
      var byItem = new HashMap<ItemState, Fraction>();
      improved.outcomes().forEach(o -> byItem.put(o.item(), o.probability()));
      boolean dominates =
          good.stream()
              .allMatch(
                  o -> {
                    var probability = byItem.get(o.item());
                    return probability != null
                        && probability
                                .numerator()
                                .multiply(o.probability().denominator())
                                .compareTo(
                                    o.probability().numerator().multiply(probability.denominator()))
                            >= 0;
                  });
      if (dominates) {
        choices.remove(plain);
        break;
      }
    }
    var remaining = direct.stream().filter(choices::contains).toList();
    var scores = new HashMap<Choice, Fraction>();
    for (var choice : remaining) {
      var law =
          laws.computeIfAbsent(choice, c -> kernel.expand(source, c.cycle().getFirst(), 5000));
      if (law.status() != AutomaticCraftingKernel.Status.COMPLETE) return;
      scores.put(
          choice,
          law.outcomes().stream()
              .filter(o -> advances(source, o.item()))
              .map(AutomaticCraftingKernel.Outcome::probability)
              .reduce(Fraction.ZERO, Fraction::add));
    }
    var ranked =
        remaining.stream()
            .sorted(
                (a, b) ->
                    scores
                        .get(b)
                        .numerator()
                        .multiply(scores.get(a).denominator())
                        .compareTo(scores.get(a).numerator().multiply(scores.get(b).denominator())))
            .iterator();
    var ordered = choices.stream().map(c -> scores.containsKey(c) ? ranked.next() : c).toList();
    choices.clear();
    choices.addAll(ordered);
  }

  /** 기본 엑잘로 접근할 수 없는 목표에서만 소멸 후 재추가를 검토한다. */
  private AutomaticCraftingAction blockedRefill(ItemState source) {
    if (source.rarity() != ItemState.Rarity.RARE
        || !source.desecrated().isEmpty()
        || source.explicitSlotCount() == 0
        || inventory.stream().noneMatch(a -> a.currency() == WorkbenchCurrency.ANNULMENT)
        || inventory.stream()
            .noneMatch(a -> a.currency() == WorkbenchCurrency.EXALTED && a.omens().isEmpty()))
      return null;
    var refill =
        new AutomaticCraftingAction(
            WorkbenchCurrency.EXALTED,
            Set.of(),
            AutomaticCurrencyPolicy.Purpose.REFILL_AFTER_ANNULMENT);
    var direct = kernel.plan(source, refill);
    return direct.status() == AutomaticCraftingPlan.Status.READY
            && kernel.representatives(direct).stream().anyMatch(t -> advances(source, t))
        ? null
        : refill;
  }

  Optional<Choice> lastResortExalted(ItemState source) {
    if (source.rarity() != ItemState.Rarity.RARE
        || inventory.stream()
            .noneMatch(a -> a.currency() == WorkbenchCurrency.EXALTED && a.omens().isEmpty()))
      return Optional.empty();
    var action =
        new AutomaticCraftingAction(
            WorkbenchCurrency.EXALTED,
            Set.of(),
            AutomaticCurrencyPolicy.Purpose.LAST_RESORT_EXALTED);
    var plan = kernel.plan(source, action);
    if (plan.status() != AutomaticCraftingPlan.Status.READY
        || kernel.representatives(plan).stream().noneMatch(t -> advances(source, t)))
      return Optional.empty();
    return Optional.of(new Choice(List.of(), List.of(action)));
  }

  private Optional<Choice> firstChaosPreparation(ItemState source) {
    var transmute =
        new AutomaticCraftingAction(
            WorkbenchCurrency.TRANSMUTATION,
            Set.of(),
            AutomaticCurrencyPolicy.Purpose.RARITY_UPGRADE);
    var annul =
        new AutomaticCraftingAction(
            WorkbenchCurrency.ANNULMENT, Set.of(), AutomaticCurrencyPolicy.Purpose.ORDINARY);
    var regal =
        new AutomaticCraftingAction(
            WorkbenchCurrency.REGAL, Set.of(), AutomaticCurrencyPolicy.Purpose.GOAL_ACQUISITION);
    var chaos =
        new AutomaticCraftingAction(
            WorkbenchCurrency.CHAOS, Set.of(), AutomaticCurrencyPolicy.Purpose.GOAL_ACQUISITION);
    if (!inventory.containsAll(List.of(transmute, annul, regal, chaos))) return Optional.empty();
    // 카오스는 변경 가능 옵션 하나를 완전히 교체한다. 준비 후 후보 풀이 열리는지 작업대 규칙으로 확인한다.
    return kernel.representatives(kernel.plan(source, transmute)).stream()
        .findFirst()
        .flatMap(magic -> kernel.representatives(kernel.plan(magic, regal)).stream().findFirst())
        .flatMap(rare -> kernel.plan(rare, annul).branches().stream().findFirst())
        .map(AutomaticCraftingPlan.Branch::remaining)
        .filter(
            rare ->
                kernel.representatives(kernel.plan(rare, chaos)).stream()
                    .anyMatch(item -> advances(source, item)))
        .map(rare -> new Choice(List.of(transmute, regal, annul), List.of(chaos)));
  }

  /** 퀄리티 작업을 마친 상한 옵션이 확실히 제거되고 마지막 목표를 얻을 수 있을 때만 제안한다. */
  private Optional<Choice> qualityCapFinish(
      ItemState source, AutomaticMethodGraph.Progress progress) {
    if (kernel.qualityGoal() != 40
        || progress.goal() == Status.MATCH
        || progress.entries().getLast() != Status.MATCH
        || progress.entries().stream().filter(s -> s != Status.MATCH).count() != 1
        || inventory.stream()
            .noneMatch(a -> a.currency() == WorkbenchCurrency.CHAOS && a.omens().isEmpty())
        || source.explicitSlotCount() != 6
        || !AutomaticCraftingKernel.hasQualityCap(source)) return Optional.empty();
    var action =
        new AutomaticCraftingAction(
            WorkbenchCurrency.CHAOS,
            Set.of(WorkbenchOmen.WHITTLING),
            AutomaticCurrencyPolicy.Purpose.QUALITY_CAP_FINISH);
    var plan = kernel.plan(source, action);
    if (plan.status() != AutomaticCraftingPlan.Status.READY
        || plan.branches().isEmpty()
        || plan.branches().stream()
            .anyMatch(
                b ->
                    AutomaticCraftingKernel.hasQualityCap(b.remaining())
                        || !preserves(progress, b.remaining()))
        || kernel.representatives(plan).stream()
            .noneMatch(i -> evaluate.apply(i).goal() == Status.MATCH)) return Optional.empty();
    return Optional.of(new Choice(List.of(), List.of(action)));
  }

  public List<Choice> choices(ItemState source) {
    return choices(source, true);
  }

  public List<Choice> choices(ItemState source, boolean initialStage) {
    var progress = evaluate.apply(source);
    var withoutAffixes =
        new ItemState(
                source.snapshotId(),
                source.baseItemId(),
                source.itemLevel(),
                source.rarity(),
                source.implicits(),
                source.explicits().stream().filter(m -> m.fractured()).toList(),
                source.conditions(),
                source.augmentSockets(),
                source.catalystQuality())
            .withAugments(source.installedAugments())
            .withQualityInfused(source.qualityInfused());
    var emptyProgress = evaluate.apply(withoutAffixes);
    boolean acquired = false;
    for (int i = 0; i < Math.min(progress.entries().size(), emptyProgress.entries().size()); i++)
      if (progress.entries().get(i) == Status.MATCH
          && emptyProgress.entries().get(i) != Status.MATCH) acquired = true;
    boolean allowChaos = !kernel.initialChaosOnly() || (initialStage && !acquired);
    if (progress.goal() == Status.UNKNOWN
        || progress.goal() == Status.UNSUPPORTED
        || progress.entries().stream()
            .anyMatch(s -> s == Status.UNKNOWN || s == Status.UNSUPPORTED)) return List.of();
    // This deterministic, untyped work leaves the item and all affix laws unchanged.
    // Finish it while the cap exists, before branching into affix acquisitions. Crafts
    // retaining the cap commute with this work; removing the cap beforehand is unsupported.
    if (kernel.qualityGoal() > 20
        && progress.entries().getLast() != Status.MATCH
        && AutomaticCraftingKernel.hasQualityCap(source))
      return inventory.stream()
          .filter(a -> a.purpose() == AutomaticCurrencyPolicy.Purpose.QUALITY_CHECKPOINT)
          .map(a -> new Choice(List.of(), List.of(a)))
          .toList();
    if (progress.goal() == Status.MATCH && AutomaticCraftingKernel.hasQualityCap(source))
      return inventory.stream()
          .filter(a -> a.purpose() == AutomaticCurrencyPolicy.Purpose.QUALITY_CHECKPOINT)
          .map(a -> new Choice(List.of(), List.of(a)))
          .toList();
    var result = new LinkedHashSet<Choice>();
    qualityCapFinish(source, progress).ifPresent(result::add);
    if (kernel.qualityGoal() > 0 && progress.entries().getLast() != Status.MATCH) {
      if (kernel.qualityGoal() <= 20 && kernel.baseQualitySupported(source))
        result.add(
            new Choice(
                List.of(),
                List.of(
                    new AutomaticCraftingAction(
                        WorkbenchCurrency.ESSENCE_BREACH,
                        Set.of(),
                        AutomaticCurrencyPolicy.Purpose.QUALITY_BASE_CHECKPOINT))));
    }
    if (initialStage && source.rarity() == ItemState.Rarity.NORMAL && !acquired)
      firstChaosPreparation(source).ifPresent(result::add);
    var refill = blockedRefill(source);
    var prerequisites = new ArrayList<AutomaticCraftingAction>();
    for (var action : inventory) {
      if (!allowChaos && action.currency() == WorkbenchCurrency.CHAOS) continue;
      if (action.currency() == WorkbenchCurrency.EXALTED
          && action.purpose() == AutomaticCurrencyPolicy.Purpose.GOAL_ACQUISITION
          && (!initialStage
              || !allowChaos
              || AutomaticCraftingKernel.mutableAffixCount(source) != 0)) continue;
      if (action.purpose() == AutomaticCurrencyPolicy.Purpose.QUALITY_CHECKPOINT) {
        if (AutomaticCraftingKernel.hasQualityCap(source)
            && (kernel.qualityGoal() == 0 || progress.entries().getLast() != Status.MATCH))
          result.add(new Choice(List.of(), List.of(action)));
        continue;
      }
      if (action.currency() == WorkbenchCurrency.ANNULMENT) {
        if (refill != null) {
          var removal = kernel.plan(source, action);
          if (removal.status() == AutomaticCraftingPlan.Status.READY
              && removal.branches().stream()
                  .map(AutomaticCraftingPlan.Branch::remaining)
                  .filter(after -> preserves(progress, after))
                  .anyMatch(
                      after ->
                          kernel.representatives(kernel.plan(after, refill)).stream()
                              .anyMatch(t -> advances(source, t))))
            result.add(new Choice(List.of(action), List.of(refill)));
        }
        continue;
      }
      var plan = kernel.plan(source, action);
      if (plan.status() != AutomaticCraftingPlan.Status.READY) continue;
      if (action.purpose() == AutomaticCurrencyPolicy.Purpose.RARITY_UPGRADE) {
        prerequisites.add(action);
        continue;
      }
      if (action.purpose() == AutomaticCurrencyPolicy.Purpose.TEMPORARY_AFFIX_FOR_REMOVAL
          || action.purpose() == AutomaticCurrencyPolicy.Purpose.TARGET_PREPARATION) {
        if (action.purpose() == AutomaticCurrencyPolicy.Purpose.TARGET_PREPARATION
            && source.explicits().size() < 2) continue;
        prerequisites.add(action);
      } else if ((action.currency() == WorkbenchCurrency.ESSENCE_BREACH
              && action.purpose() != AutomaticCurrencyPolicy.Purpose.QUALITY_CHECKPOINT
              && kernel.qualityGoal() > 20
              && progress.entries().getLast() != Status.MATCH
              && !AutomaticCraftingKernel.hasQualityCap(source))
          || kernel.representatives(plan).stream().anyMatch(t -> advances(source, t))) {
        result.add(new Choice(List.of(), List.of(action)));
      }
    }
    // Preparations are admitted only with an eligible, goal-acquiring successor, never all pairs.
    for (var preparation : prerequisites) {
      var prepared = kernel.representatives(kernel.plan(source, preparation));
      for (var acquisition : inventory) {
        if (!allowChaos && acquisition.currency() == WorkbenchCurrency.CHAOS) continue;
        if (preparation.currency() == WorkbenchCurrency.EXALTED) {
          boolean firstChaos =
              initialStage
                  && allowChaos
                  && AutomaticCraftingKernel.mutableAffixCount(source) == 0
                  && preparation.omens().isEmpty()
                  && acquisition.currency() == WorkbenchCurrency.CHAOS;
          boolean dummy =
              !preparation.omens().isEmpty()
                  && !acquisition.currency().replacementModifiers().isEmpty();
          if (!firstChaos && !dummy) continue;
        }
        // This is an explicit material policy, not an equivalence of the three laws.
        if (acquisition.currency() == WorkbenchCurrency.CHAOS
            && Set.of(WorkbenchCurrency.EXALTED, WorkbenchCurrency.REGAL)
                .contains(preparation.currency())
            && !preparation.omens().isEmpty()) continue;
        if (acquisition.purpose() == AutomaticCurrencyPolicy.Purpose.QUALITY_CHECKPOINT) continue;
        // A direct acquisition does not replace preparation when the follower is
        // unavailable at the source (for example Chaos on an empty rare item).
        if (preparation.purpose() != AutomaticCurrencyPolicy.Purpose.TARGET_PREPARATION
            && !(AutomaticCraftingKernel.mutableAffixCount(source) == 0
                && acquisition.currency() == WorkbenchCurrency.CHAOS)
            && result.stream()
                .anyMatch(
                    c ->
                        c.initial().isEmpty()
                            && c.cycle().getFirst().currency() == preparation.currency()
                            && c.cycle().getFirst().purpose()
                                == AutomaticCurrencyPolicy.Purpose.GOAL_ACQUISITION)) continue;
        boolean tierPreparation =
            preparation.purpose() == AutomaticCurrencyPolicy.Purpose.TARGET_PREPARATION;
        if (tierPreparation
            && (acquisition.currency() != WorkbenchCurrency.CHAOS
                || !acquisition.omens().contains(WorkbenchOmen.WHITTLING)
                || guaranteedProtectedRemoval(source, kernel.plan(source, acquisition)))) continue;
        if (acquisition.purpose() != AutomaticCurrencyPolicy.Purpose.GOAL_ACQUISITION
            && acquisition.currency().replacementModifiers().isEmpty()) continue;
        boolean useful = false;
        var checkedSuccessors = new HashSet<AutomaticCraftingPlan>();
        for (var state : prepared) {
          if (tierPreparation
              && (!preserves(progress, state)
                  || matched(evaluate.apply(state)) != matched(progress))) continue;
          var next = kernel.plan(state, acquisition);
          if (next.status() == AutomaticCraftingPlan.Status.READY
              && (preparation.currency() != WorkbenchCurrency.EXALTED
                  || acquisition.currency() == WorkbenchCurrency.CHAOS
                  || consumesPreparedAffix(source, state, next))
              && (!tierPreparation || protectedRemoval(source, next))
              && checkedSuccessors.add(next)
              && kernel.representatives(next).stream().anyMatch(t -> advances(source, t))) {
            useful = true;
            break;
          }
        }
        if (useful) result.add(new Choice(List.of(preparation), List.of(acquisition)));
      }
    }
    // Keep a standalone rarity step when no acquiring preparation is available.
    // Otherwise its full junk distribution duplicates the prepared method and
    // consumes the search budget before that method can reach its checkpoints.
    if (result.isEmpty())
      prerequisites.stream()
          .filter(a -> a.purpose() == AutomaticCurrencyPolicy.Purpose.RARITY_UPGRADE)
          .forEach(a -> result.add(new Choice(List.of(), List.of(a))));
    // 상한 옵션을 유지하는 경로에서도 빈자리에 목표를 추가하는 엑잘을 함께 검토한다.
    // 수동 드러내기만 남은 상태도 자동 획득 대안이 없는 상태에 포함한다.
    if (result.isEmpty()
        || (kernel.qualityGoal() == 40 && AutomaticCraftingKernel.hasQualityCap(source)))
      lastResortExalted(source).ifPresent(result::add);
    kernel.desecrationActions(source).forEach(a -> result.add(new Choice(List.of(), List.of(a))));
    preferAddition(source, result, WorkbenchCurrency.EXALTED);
    preferAddition(source, result, WorkbenchCurrency.REGAL);
    if (!source.desecrated().isEmpty())
      return result.stream()
          .map(
              c ->
                  c.initial().isEmpty() && c.cycle().size() == 1
                      ? new Choice(
                          c.initial(),
                          List.of(
                              kernel.withSelectionComparison(
                                  source, c.cycle().getFirst(), evaluate)))
                      : c)
          .toList();
    return List.copyOf(result);
  }
}
