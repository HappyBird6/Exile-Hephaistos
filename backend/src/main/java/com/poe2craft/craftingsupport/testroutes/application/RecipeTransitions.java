package com.poe2craft.craftingsupport.testroutes.application;

import com.poe2craft.shared.crafting.domain.*;
import com.poe2craft.shared.item.*;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.probability.Fraction;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 작업대의 상태·제거·추첨 규칙으로 한 단계의 실제 결과를 열거한다. simulator는 시작 베이스의 검증된 작업대이며 successors는 매 단계의 소켓 효과를 반영한다.
 * 결과 수 제한으로 열거하지 못한 질량을 성공 후보에 재배분하지 않는다.
 */
public final class RecipeTransitions {
  /** 작업대가 지원하지 않는 조합은 확정 실패와 구별한다. */
  static boolean unknownAbyssRejection(String reason) {
    return reason.contains("UNSUPPORTED") || reason.equals("UNREVEALED_MODIFIER_LEVEL_UNKNOWN");
  }

  private final WorkbenchSimulator simulator;
  private final boolean presenceOnly;

  /** 분기 예시에서는 대표 상태의 실제 질량만 기록한다. */
  private final boolean exactExampleMass;

  /** 활성 목표가 실제 수치로 평가하는 원본 stat ID다. 의존성을 모르면 기존처럼 모든 수치를 열거한다. */
  private final Set<String> numericSourceStatIds;

  /** 같은 목표 번호들을 동시에 획득하는 티어만 합한다. 상한만 지정한 경우 높은 경계에서 시작한다. */
  private record Acquisition(
      int optionMask, boolean maximum, boolean protectedLow, boolean ranked) {}

  private enum TierDraw {
    OTHER,
    EXALT,
    GROUPED_EXALT_FINISH
  }

  private record ExaltTierGroup(
      Acquisition acquisition,
      AffixType side,
      Set<String> families,
      Set<String> tags,
      String stat) {}

  private record WeightedTier(ModifierDefinition representative, long weight) {
    WeightedTier plus(WeightedTier other) {
      var example =
          representative.tier() >= other.representative.tier()
              ? representative
              : other.representative;
      return new WeightedTier(example, weight + other.weight);
    }
  }

  /** 이 카드에서 목표 티어가 되는 실제 ID와 획득 시 적용할 경계다. */
  private final Map<String, Acquisition> acquisitionTiers;

  /** simulator에 설정된 수치·교체 정책을 공유한다. */
  public RecipeTransitions(WorkbenchSimulator simulator) {
    this(simulator, false);
  }

  /** presenceOnly가 참이면 목표·다음 행동이 수치와 무관한 굴림을 합산한다. */
  public RecipeTransitions(WorkbenchSimulator simulator, boolean presenceOnly) {
    this(simulator, presenceOnly, null);
  }

  /** 수치 목표·제작 자격에 쓰이지 않는 옵션은 동일한 획득 결과로 합친다. null이면 수치 목표의 전체 분포를 유지한다. */
  public RecipeTransitions(
      WorkbenchSimulator simulator, boolean presenceOnly, Set<String> numericSourceStatIds) {
    this(simulator, presenceOnly, numericSourceStatIds, List.of());
  }

  /** 등급 검증·탐색·반복 모두 동일한 카드 경계에서 실제 후속 수치 판정을 시작한다. */
  RecipeTransitions(
      WorkbenchSimulator simulator,
      boolean presenceOnly,
      Set<String> numericSourceStatIds,
      List<RouteCards.Option> options) {
    this(simulator, presenceOnly, numericSourceStatIds, options, false);
  }

  /** 열거 개수는 유지하면서 화면에 표시하는 구체 수치의 확률을 계산한다. */
  static RecipeTransitions branchExamples(
      WorkbenchSimulator simulator,
      boolean presenceOnly,
      Set<String> numericSourceStatIds,
      List<RouteCards.Option> options) {
    return new RecipeTransitions(simulator, presenceOnly, numericSourceStatIds, options, true);
  }

  private RecipeTransitions(
      WorkbenchSimulator simulator,
      boolean presenceOnly,
      Set<String> numericSourceStatIds,
      List<RouteCards.Option> options,
      boolean exactExampleMass) {
    var tiers = new HashMap<String, Acquisition>();
    for (var option : options) {
      for (var entry : option.tiers().entrySet()) {
        var rule =
            new Acquisition(
                1 << (option.number() - 1),
                option.hasUpperBound() && !option.hasLowerBound(),
                entry.getValue().stream()
                    .anyMatch(source -> source.frequency() == RouteCards.Frequency.L),
                option.ranked());
        tiers.merge(
            entry.getKey(),
            rule,
            (a, b) ->
                new Acquisition(
                    a.optionMask() | b.optionMask(),
                    a.maximum() && b.maximum(),
                    a.protectedLow() || b.protectedLow(),
                    a.ranked() || b.ranked()));
      }
    }
    this.acquisitionTiers = Map.copyOf(tiers);
    this.simulator = Objects.requireNonNull(simulator);
    this.presenceOnly = presenceOnly;
    this.exactExampleMass = exactExampleMass;
    this.numericSourceStatIds =
        numericSourceStatIds == null ? null : Set.copyOf(numericSourceStatIds);
  }

  /** 같은 미공개 슬롯과 목표 번호에 속하는 허용 티어 집합이다. */
  record RevealGroup(ItemState item, Set<String> tiers) {}

  /** 실제 티어를 조건으로 뼈 분기와 수치 굴림에 해당하는 질량이다. 티어 간 비율은 부여하지 않는다. */
  record RevealRoll(RevealGroup group, String tier, Fraction conditional) {}

  /**
   * state는 실제 결과, probability는 확정한 분기 질량, removedModifierIds는 제거 이력이다. 티어 분포를 모르면 reveal에 조건부 질량을
   * 보관한다.
   */
  public record Outcome(
      ItemState state, Fraction probability, Set<String> removedModifierIds, RevealRoll reveal) {
    public Outcome(ItemState state, Fraction probability, Set<String> removedModifierIds) {
      this(state, probability, removedModifierIds, null);
    }
  }

  /**
   * outcomes는 열거된 분기, complete는 지정한 열거가 끝났는지, removableModifierIds는 제한 전의 제거 가능 대상이다. 제작 경로의 분기 예시는
   * complete여도 대표 상태의 실제 질량만 보존한다.
   */
  public record Law(
      List<Outcome> outcomes,
      boolean complete,
      Set<String> removableModifierIds,
      String unverifiedReason) {
    public Law(List<Outcome> outcomes, boolean complete, Set<String> removableModifierIds) {
      this(outcomes, complete, removableModifierIds, null);
    }

    private static Law unverified(String reason) {
      return new Law(List.of(), false, Set.of(), reason);
    }

    private static Law empty(boolean complete) {
      return new Law(List.of(), complete, Set.of());
    }

    private static Law deterministic(ItemState next) {
      return new Law(List.of(new Outcome(next, Fraction.ONE, Set.of())), true, Set.of());
    }
  }

  /** 제거 직후의 후보·추첨 분모와 수치를 적용하는 작업대 상태 복원 함수를 공유한다. */
  private record Draw(
      List<ModifierDefinition> options,
      boolean uniform,
      Fraction probability,
      Set<String> removed,
      Function<ModifierInstance, ItemState> finish,
      RevealGroup revealGroup,
      SecondExaltPool secondExaltPool) {
    Draw(
        List<ModifierDefinition> options,
        boolean uniform,
        Fraction probability,
        Set<String> removed,
        Function<ModifierInstance, ItemState> finish) {
      this(options, uniform, probability, removed, finish, null, null);
    }

    Draw(
        List<ModifierDefinition> options,
        boolean uniform,
        Fraction probability,
        Set<String> removed,
        Function<ModifierInstance, ItemState> finish,
        RevealGroup revealGroup) {
      this(options, uniform, probability, removed, finish, revealGroup, null);
    }

    /** 목표·미적중 후보가 공유하는 전체 추첨 풀의 분모다. */
    long totalWeight() {
      if (secondExaltPool != null) return secondExaltPool.totalWeight;
      return uniform
          ? options.size()
          : options.stream().mapToLong(ModifierDefinition::weight).sum();
    }
  }

  /** 두 번째 추첨의 분모와 우선순위별 가중치를 공유한다. 상태와 첫 추첨 확률은 Draw에 남긴다. */
  private static final class SecondExaltPool {
    private final List<ModifierDefinition> options;
    private final long totalWeight;
    private Map<ModifierDefinition, Long> hits;
    private Map<ModifierDefinition, Long> misses;

    SecondExaltPool(List<ModifierDefinition> options) {
      this.options = options;
      totalWeight = options.stream().mapToLong(ModifierDefinition::weight).sum();
    }

    Map<ModifierDefinition, Long> weights(boolean priority) {
      return priority ? hits : misses;
    }

    void remember(boolean priority, Map<ModifierDefinition, Long> weights) {
      if (priority) hits = weights;
      else misses = weights;
    }
  }

  /** 한 화폐 사용에 고정된 목표와 합산 규칙을 공유하며 최근 풀만 보관한다. */
  private static final class SecondExaltPools {
    private static final int LIMIT = 8;
    private final LinkedHashMap<WorkbenchSimulator.ExaltPoolKey, SecondExaltPool> pools =
        new LinkedHashMap<>(LIMIT, 0.75f, true);
    private final WorkbenchSimulator workbench;
    private final Function<ItemState, List<ModifierDefinition>> candidates;

    SecondExaltPools(
        WorkbenchSimulator workbench, Function<ItemState, List<ModifierDefinition>> candidates) {
      this.workbench = workbench;
      this.candidates = candidates;
    }

    SecondExaltPool forFirstResult(ItemState item, ModifierDefinition added) {
      var key = workbench.exaltSecondPoolKey(added);
      var pool = pools.get(key);
      if (pool == null) {
        pool = new SecondExaltPool(candidates.apply(item));
        if (pools.size() == LIMIT) pools.pollFirstEntry();
        pools.put(key, pool);
      }
      return pool;
    }
  }

  /**
   * action은 Workbench 화폐 key, 증강물·훼손 재료 ID 또는 기존 슬롯의 REVEAL이다. targetModifierIds는 결과 열거 순서와 조건부 공개
   * 목표만 정한다. 기본 추첨 분모는 작업대의 전체 후보 풀이다.
   */
  public Law successors(
      ItemState item,
      String action,
      Set<WorkbenchOmen> omens,
      Set<String> targetModifierIds,
      int remainingOutcomes) {
    return successors(item, action, omens, targetModifierIds, remainingOutcomes, true);
  }

  /** includeMisses가 false이면 목표 외 결과의 수치 열거를 생략하되 가중치와 제거 분모는 유지한다. */
  public Law successors(
      ItemState item,
      String action,
      Set<WorkbenchOmen> omens,
      Set<String> targetModifierIds,
      int remainingOutcomes,
      boolean includeMisses) {
    return successors(
        item, action, omens, targetModifierIds, remainingOutcomes, includeMisses, Map.of());
  }

  /** 제왕 다음에 차이가 소멸하는 비목표 후보만 같은 추첨 분모 안에서 합산한다. 그 밖의 호출은 빈 분류를 넘긴다. */
  Law successors(
      ItemState item,
      String action,
      Set<WorkbenchOmen> omens,
      Set<String> targetModifierIds,
      int remainingOutcomes,
      boolean includeMisses,
      Map<String, ModifierInstance> regalDummies) {
    return successors(
        item,
        action,
        omens,
        targetModifierIds,
        remainingOutcomes,
        includeMisses,
        regalDummies,
        false);
  }

  Law successors(
      ItemState item,
      String action,
      Set<WorkbenchOmen> omens,
      Set<String> targetModifierIds,
      int remainingOutcomes,
      boolean includeMisses,
      Map<String, ModifierInstance> regalDummies,
      boolean groupExaltTargets) {
    if (remainingOutcomes < 1) return Law.empty(false);
    var workbench = simulator.forItem(item);
    var catalog = workbench.catalog();
    if (action.equals(RecipeMoves.QUALITY_WORK)) {
      return omens.isEmpty() && RecipeMoves.qualityCapReady(item, catalog)
          ? Law.deterministic(item)
          : Law.empty(true);
    }
    WorkbenchCurrency currency;
    try {
      currency = WorkbenchCurrency.valueOf(action);
    } catch (IllegalArgumentException material) {
      int separator = action.lastIndexOf('@');
      String augment = separator < 0 ? action : action.substring(0, separator);
      if (augment.startsWith("ARTIFICER+")) {
        String rune = RecipeMoves.runeId(augment);
        if (!omens.isEmpty()
            || item.augmentSockets() == null
            || !SocketAugments.supports(item.baseItemId(), rune)
            || !action.equals(augment + "@" + item.augmentSockets())
            || item.augmentSockets() != item.installedAugments().size()) return Law.empty(true);
        var opened = successors(item, "ARTIFICER", Set.of(), Set.of(), 1);
        return opened.outcomes().size() == 1
            ? installAt(opened.outcomes().getFirst().state(), rune, item.augmentSockets())
            : Law.empty(opened.complete());
      }
      if (SocketAugments.supports(item.baseItemId(), augment)) {
        if (!omens.isEmpty()) return Law.empty(true);
        if (separator < 0) return install(item, augment);
        try {
          return installAt(item, augment, Integer.parseInt(action.substring(separator + 1)));
        } catch (NumberFormatException invalidSlot) {
          return Law.empty(true);
        }
      }
      if (action.equals("REVEAL"))
        return omens.isEmpty()
            ? reveal(item, targetModifierIds, workbench, remainingOutcomes)
            : Law.empty(true);
      return prepareDesecration(item, action, omens, targetModifierIds, remainingOutcomes);
    }
    var tierDraw =
        currency.baseAction() != CraftingAction.EXALTED
            ? TierDraw.OTHER
            : groupExaltTargets ? TierDraw.GROUPED_EXALT_FINISH : TierDraw.EXALT;
    var direction = workbench.exaltDrawDirection(item, omens);
    if (direction != null
        && currency.baseAction() == CraftingAction.EXALTED
        && (!includeMisses
            || !regalDummies.isEmpty()
            || (!targetModifierIds.isEmpty()
                && !exaltPriorityTargets(item, omens, targetModifierIds, catalog).isEmpty())))
      return directionalExalt(
          workbench,
          item,
          currency,
          omens,
          direction,
          targetModifierIds,
          remainingOutcomes,
          includeMisses,
          regalDummies,
          null,
          tierDraw);
    if (currency == WorkbenchCurrency.FRACTURING) {
      if (!omens.isEmpty()) return Law.empty(true);
      var outcomes = workbench.fractureOutcomes(item, targetModifierIds, remainingOutcomes);
      if (outcomes.isEmpty()) return Law.empty(true);
      // 예산이 작아 목표 분기를 먼저 보더라도 확률 분모에는 모든 분열 후보가 남는다.
      int candidates = workbench.fractureCandidates(item).size();
      var p = Fraction.of(1, candidates);
      var measured = outcomes.stream().map(state -> new Outcome(state, p, Set.of())).toList();
      return new Law(measured, measured.size() == candidates, Set.of());
    }
    var abyss = item.desecrated().isEmpty() ? null : AbyssCraftingState.from(item, catalog);
    var known = abyss == null ? item : abyss.knownItem();
    if (omens.contains(WorkbenchOmen.LIGHT)) return Law.empty(true);
    boolean hidden = item.desecrated().stream().anyMatch(s -> s.modifierId() == null);
    if (currency == WorkbenchCurrency.ARTIFICER
        || currency.catalystType() != null
        || QualityCurrencyRules.isQuality(currency)
        || QualityInfuserRules.supports(currency)) {
      if (!omens.isEmpty()) return Law.empty(false);
      var used =
          workbench.apply(
              known,
              currency,
              Set.of(),
              () -> {
                throw new IllegalStateException("Unexpected random preparation");
              });
      if (!used.applied()) return Law.empty(true);
      return Law.deterministic(
          abyss == null
              ? used.state()
              : abyss.withKnownItem(used.state(), Set.of(), catalog).storedItem());
    }

    if (currency == WorkbenchCurrency.DIVINE) {
      if (!omens.isEmpty()) return Law.empty(false);
      if (!workbench.availability(known, currency, omens).available()) return Law.empty(true);
      var results = new ArrayList<Outcome>();
      boolean complete =
          reroll(
              workbench,
              known,
              abyss,
              0,
              new ArrayList<>(known.explicits()),
              Fraction.ONE,
              remainingOutcomes,
              results);
      return new Law(List.copyOf(results), complete, Set.of());
    }

    if (currency.baseAction() == CraftingAction.EXALTED
        && WorkbenchOmen.verifiedDoubleAddition(List.copyOf(omens))) {
      return exaltSequence(
          item,
          currency,
          omens,
          targetModifierIds,
          remainingOutcomes,
          workbench,
          tierDraw,
          includeMisses);
    }

    if (currency.materialPolicy().kind() == WorkbenchDefinitions.MaterialKind.ESSENCE
        && !currency.materialPolicy().allows(item)) return Law.empty(true);
    boolean crafted = currency.materialPolicy().mode() == WorkbenchDefinitions.MaterialMode.REPLACE;
    var draws = new ArrayList<Draw>();
    if (hidden) {
      var plan = workbench.abyssPlan(abyss, currency, omenIds(omens));
      if (!plan.available()) {
        return unknownAbyssRejection(plan.reason())
            ? Law.unverified(plan.reason())
            : Law.empty(true);
      }
      for (var branch : plan.branches()) {
        var remaining = branch.remaining();
        String id = branch.removedSlotId() == null ? freeSlot(remaining) : branch.removedSlotId();
        var removed = removed(known, remaining.knownItem());
        draws.add(
            new Draw(
                branch.candidates(),
                branch.uniformSelection(),
                branchMass(branch.probabilityDenominator(), plan.branches().size()),
                removed,
                m ->
                    m == null
                        ? remaining.storedItem()
                        : remaining
                            .append(id, crafted ? currency.craftedReplacement(m) : m, catalog)
                            .storedItem()));
      }
    } else {
      var plan = workbench.recipePlan(known, currency, omens);
      if (plan.status() != AutomaticCraftingPlan.Status.READY)
        return plan.status() == AutomaticCraftingPlan.Status.UNAVAILABLE
                || (crafted && noEligibleEssenceRemoval(known, currency, omens, workbench))
            ? Law.empty(true)
            : Law.unverified(plan.reason());
      for (var branch : plan.branches()) {
        var remaining = branch.remaining();
        var removed = removed(known, remaining);
        draws.add(
            new Draw(
                branch.candidates(),
                plan.uniformCandidates(),
                branchMass(branch.probabilityDenominator(), plan.branches().size()),
                removed,
                m -> {
                  var next = remaining;
                  if (m != null) {
                    var mods = new ArrayList<>(remaining.explicits());
                    mods.add(crafted ? currency.craftedReplacement(m) : m);
                    next = workbench.finishBasicCurrency(remaining, mods);
                  }
                  return abyss == null
                      ? next
                      : abyss.withKnownItem(next, removed, catalog).storedItem();
                }));
      }
    }
    return enumerate(
        workbench,
        draws,
        crafted,
        targetModifierIds,
        remainingOutcomes,
        true,
        includeMisses,
        regalDummies,
        tierDraw);
  }

  /** 마지막 확정 교체의 두 추첨은 첫 실물의 풀을 그대로 사용하고, 최종 더미만 종료 키로 합한다. */
  Law finishingFill(
      ItemState item,
      WorkbenchCurrency currency,
      Set<WorkbenchOmen> omens,
      Set<String> targets,
      int limit,
      RecipeStateGroups groups) {
    var workbench = simulator.forItem(item);
    var direction = workbench.exaltDrawDirection(item, omens);
    if (direction == null)
      return successors(
          item, currency.name(), omens, targets, limit, true, groups.finishingDummies());
    return directionalExalt(
        workbench,
        item,
        currency,
        omens,
        direction,
        targets,
        limit,
        true,
        groups.fillDummies(),
        groups,
        TierDraw.EXALT);
  }

  /** 두 번의 추첨은 한 화폐 사용이다. 첫 옵션이 바꾼 계열과 가중치 분모에서 두 번째를 추첨한다. */
  private Law directionalExalt(
      WorkbenchSimulator workbench,
      ItemState item,
      WorkbenchCurrency currency,
      Set<WorkbenchOmen> omens,
      WorkbenchOmen direction,
      Set<String> targets,
      int limit,
      boolean includeMisses,
      Map<String, ModifierInstance> fillDummies,
      RecipeStateGroups terminal,
      TierDraw tierDraw) {
    if (!item.conditions().isEmpty() || !workbench.availability(item, currency, omens).available())
      return Law.empty(true);
    var first = exaltDraw(workbench, item, workbench.pool(item, currency, direction), Fraction.ONE);
    var lastDummies = terminal == null ? fillDummies : terminal.finishingDummies();
    if (workbench.exaltAdditionCount(item, List.copyOf(omens)) == 1)
      return enumerate(
          workbench,
          List.of(first),
          false,
          targets,
          limit,
          true,
          includeMisses,
          lastDummies,
          tierDraw);

    var outcomes = new ArrayList<Outcome>();
    // 같은 두 옵션을 반대 순서로 얻은 두 추첨의 정확한 질량을 합한다.
    Map<ItemState, Integer> indices =
        fillDummies.isEmpty() && terminal == null ? null : new HashMap<>();

    long total = first.totalWeight();
    if (total <= 0) return Law.empty(false);
    // 첫 추첨에 실제로 들어온 티어만 대표로 쓴다. 변경이 없는 풀에서는 원본 가중치를 읽는다.
    var groupedWeights = firstFillWeights(first.options(), targets, fillDummies);
    var secondPools =
        new SecondExaltPools(workbench, state -> workbench.pool(state, currency, direction));
    boolean exhaustMisses = tierDraw != TierDraw.GROUPED_EXALT_FINISH || includeMisses;
    for (boolean hitFirst : exhaustMisses ? List.of(true, false) : List.of(true)) {
      for (var tier : first.options()) {
        long weight = groupedWeights.getOrDefault(tier.id(), (long) tier.weight());
        if (weight <= 0 || hitFirst != targets.contains(tier.id())) continue;
        var tierChance = Fraction.of(weight, total);
        boolean complete =
            acquisitionRolls(
                workbench,
                tier,
                TierDraw.EXALT,
                (roll, probability) -> {
                  var intermediate = first.finish().apply(roll);
                  var second =
                      exaltDraw(
                          workbench,
                          intermediate,
                          secondPools.forFirstResult(intermediate, tier),
                          tierChance.multiply(probability));
                  var law =
                      enumerate(
                          workbench,
                          List.of(second),
                          false,
                          targets,
                          indices == null ? limit - outcomes.size() : limit,
                          true,
                          (hitFirst && exhaustMisses) || includeMisses,
                          lastDummies,
                          tierDraw);
                  if (indices == null) outcomes.addAll(law.outcomes());
                  else
                    for (var result : law.outcomes()) {
                      var normalized =
                          terminal == null ? null : terminal.terminalKey(result.state());
                      var key = normalized == null ? result.state() : normalized;
                      var index = indices.get(key);
                      if (index == null) {
                        if (outcomes.size() == limit) return false;
                        indices.put(key, outcomes.size());
                        outcomes.add(result);
                      } else {
                        var old = outcomes.get(index);
                        outcomes.set(
                            index,
                            new Outcome(
                                old.state(),
                                old.probability().add(result.probability()),
                                Set.of()));
                      }
                    }
                  return law.complete();
                });
        if (!complete) return new Law(List.copyOf(outcomes), false, Set.of());
      }
    }
    return new Law(List.copyOf(outcomes), true, Set.of());
  }

  private static Map<String, Long> firstFillWeights(
      List<ModifierDefinition> pool,
      Set<String> targets,
      Map<String, ModifierInstance> fillDummies) {
    if (fillDummies.isEmpty()) return Map.of();
    var first = new HashMap<ModifierInstance, ModifierDefinition>();
    var weights = new HashMap<String, Long>();
    for (var tier : pool) {
      var group = fillDummies.get(tier.id());
      if (group == null || tier.weight() <= 0 || targets.contains(tier.id())) continue;
      var carrier = first.putIfAbsent(group, tier);
      if (carrier != null) {
        weights.put(
            carrier.id(),
            weights.getOrDefault(carrier.id(), (long) carrier.weight()) + tier.weight());
        weights.put(tier.id(), 0L);
      }
    }
    return weights;
  }

  /** 지정 분열은 적중 상태만 생성하고, 미적중까지 포함한 원래 분모를 유지한다. */
  Law requestedFracture(ItemState item, String modifierId) {
    var results = simulator.forItem(item).fractureOutcomes(item, modifierId);
    if (results.isEmpty()) return Law.empty(true);
    var probability = Fraction.of(1, item.explicits().size());
    return new Law(
        results.stream().map(state -> new Outcome(state, probability, Set.of())).toList(),
        true,
        Set.of());
  }

  /** 첫 추첨 순서와 목표 우선순위를 유지하며, 두 번째 풀은 방문할 때만 만든다. */
  private Law exaltSequence(
      ItemState start,
      WorkbenchCurrency currency,
      Set<WorkbenchOmen> omens,
      Set<String> targets,
      int limit,
      WorkbenchSimulator workbench,
      TierDraw tierDraw,
      boolean includeMisses) {
    int count = workbench.exaltSequenceLength(start, currency, omens);
    if (count == 0) return Law.empty(true);
    boolean exhaustMisses = tierDraw != TierDraw.GROUPED_EXALT_FINISH || includeMisses;
    var firstPool = workbench.exaltSequencePool(start, start, currency, omens);
    var first =
        enumerate(
            workbench,
            List.of(exaltDraw(workbench, start, firstPool, Fraction.ONE)),
            false,
            targets,
            limit,
            true,
            exhaustMisses,
            Map.of(),
            count == 1 ? tierDraw : TierDraw.EXALT);
    if (count == 1) return first;

    var originalIds =
        start.explicits().stream().map(ModifierInstance::modifierId).collect(Collectors.toSet());
    var secondPools =
        new SecondExaltPools(
            workbench, state -> workbench.exaltSequencePool(start, state, currency, omens));
    Iterable<Draw> second =
        () ->
            first.outcomes().stream()
                .map(
                    previous -> {
                      var current = previous.state();
                      var added =
                          current.explicits().stream()
                              .filter(m -> !originalIds.contains(m.modifierId()))
                              .findFirst()
                              .orElseThrow();
                      var definition = workbench.catalog().find(added.modifierId()).orElseThrow();
                      var pool = secondPools.forFirstResult(current, definition);
                      return exaltDraw(workbench, current, pool, previous.probability());
                    })
                .iterator();
    var priorityTargets =
        targets.isEmpty()
            ? targets
            : exaltPriorityTargets(start, omens, targets, workbench.catalog());
    var priorities =
        !exhaustMisses
            ? List.of(true)
            : priorityTargets.isEmpty() ? List.of(false) : List.of(true, false);
    return enumerate(
        workbench,
        second,
        false,
        priorityTargets,
        limit,
        first.complete(),
        priorities,
        Set.of(),
        Map.of(),
        Draw::totalWeight,
        tierDraw);
  }

  private static Set<String> exaltPriorityTargets(
      ItemState start, Set<WorkbenchOmen> omens, Set<String> targets, ItemCatalog catalog) {
    // 두 번째 추가도 원래 계열과 징조 방향을 유지한다. 추가 슬롯을 여는 주얼은 있어도 이미 붙은 계열이 열리지는 않는다.
    var occupiedFamilies =
        start.explicits().stream()
            .map(m -> catalog.find(m.modifierId()).orElseThrow())
            .flatMap(d -> d.familyIds().stream())
            .collect(Collectors.toSet());
    var side = omens.stream().map(WorkbenchOmen::affix).filter(Objects::nonNull).findFirst();
    return targets.stream()
        .flatMap(id -> catalog.find(id).stream())
        .filter(d -> d.weight() > 0 && d.requiredItemLevel() <= start.itemLevel())
        .filter(d -> side.isEmpty() || d.affixType() == side.get())
        .filter(d -> Collections.disjoint(d.familyIds(), occupiedFamilies))
        .map(ModifierDefinition::id)
        .collect(Collectors.toUnmodifiableSet());
  }

  private static Draw exaltDraw(
      WorkbenchSimulator workbench,
      ItemState item,
      List<ModifierDefinition> pool,
      Fraction probability) {
    return exaltDraw(workbench, item, pool, probability, null);
  }

  private static Draw exaltDraw(
      WorkbenchSimulator workbench, ItemState item, SecondExaltPool pool, Fraction probability) {
    return exaltDraw(workbench, item, pool.options, probability, pool);
  }

  private static Draw exaltDraw(
      WorkbenchSimulator workbench,
      ItemState item,
      List<ModifierDefinition> pool,
      Fraction probability,
      SecondExaltPool secondExaltPool) {
    return new Draw(
        pool,
        false,
        probability,
        Set.of(),
        modifier -> {
          var mods = new ArrayList<>(item.explicits());
          mods.add(modifier);
          return workbench.finishBasicCurrency(item, mods);
        },
        null,
        secondExaltPool);
  }

  /** 교체형 에센스의 결정화 방향에 제거할 옵션이 없거나, 그 제거로는 모든 적격 결과의 자리가 막혀 있으면 확정 실패다. */
  private static boolean noEligibleEssenceRemoval(
      ItemState item,
      WorkbenchCurrency currency,
      Set<WorkbenchOmen> omens,
      WorkbenchSimulator workbench) {
    if (currency.materialPolicy().kind() != WorkbenchDefinitions.MaterialKind.ESSENCE) return false;
    if (omens.isEmpty())
      return AbyssCraftingState.from(item, workbench.catalog()).removalCandidates(null).isEmpty();
    if (omens.size() != 1) return false;
    var omen = omens.iterator().next();
    if (omen != WorkbenchOmen.SINISTRAL_CRYSTALLISATION
        && omen != WorkbenchOmen.DEXTRAL_CRYSTALLISATION) return false;
    var side = omen.affix();
    var catalog = workbench.catalog();
    if (AbyssCraftingState.from(item, catalog).removalCandidates(side).isEmpty()) return true;
    var slots = new ItemStateValidator(catalog).slots(item);
    boolean otherSideFull =
        side == ModifierDefinition.AffixType.PREFIX
            ? slots.remainingSuffixes() == 0
            : slots.remainingPrefixes() == 0;
    if (!otherSideFull) return false;
    var targets = workbench.sourceMaterialTargets(currency, item.itemLevel());
    return !targets.isEmpty()
        && targets.stream().allMatch(id -> catalog.find(id).orElseThrow().affixType() != side);
  }

  /** 실제 설치 검증을 거친 첫 빈 홈만 사용한다. 이미 설치된 증강물을 덮어쓰지 않는다. */
  private static Law install(ItemState item, String material) {
    if (item.augmentSockets() == null) return Law.empty(true);
    var occupied =
        item.installedAugments().stream()
            .map(ItemState.InstalledAugment::slotIndex)
            .collect(Collectors.toSet());
    for (int slot = 0; slot < item.augmentSockets(); slot++) {
      if (occupied.contains(slot)) continue;
      return installAt(item, material, slot);
    }
    return Law.empty(true);
  }

  /** 지정한 홈에만 장착한다. 같은 재료의 재설치나 잠긴 기존 증강물은 후보가 되지 않는다. */
  private static Law installAt(ItemState item, String material, int slot) {
    if (item.augmentSockets() == null || slot < 0 || slot >= item.augmentSockets())
      return Law.empty(true);
    if (item.installedAugments().stream()
        .anyMatch(a -> a.slotIndex() == slot && a.augmentId().equals(material)))
      return Law.empty(true);
    try {
      return Law.deterministic(SocketAugments.install(item, slot, material));
    } catch (IllegalArgumentException invalid) {
      return Law.empty(true);
    }
  }

  /** 실제 뼈 사용에서 목표를 공개할 수 있는 미공개 슬롯만 남긴다. 제거와 방향의 확률 분모에는 모든 적법한 결과가 들어간다. */
  public Law prepareDesecration(
      ItemState item,
      String material,
      Set<WorkbenchOmen> omens,
      Set<String> targetIds,
      int remainingOutcomes) {
    return prepareDesecration(item, material, omens, targetIds, remainingOutcomes, false);
  }

  /** 다른 목표를 먼저 얻을 경우에는 제거 가능한 기존 옵션과의 계열 충돌을 마지막 실제 공개에서 검사한다. */
  public Law prepareDesecration(
      ItemState item,
      String material,
      Set<WorkbenchOmen> omens,
      Set<String> targetIds,
      int remainingOutcomes,
      boolean deferSelection) {
    return prepareBone(
        item, material, omenIds(omens), targetIds, remainingOutcomes, deferSelection);
  }

  /** 작업대의 뼈 전용 징조 ID와 현재 제거 후보로 실제 방향 확률을 계산한다. */
  Law prepareBone(
      ItemState item,
      String material,
      Set<String> omens,
      Set<String> targetIds,
      int remainingOutcomes,
      boolean deferSelection) {
    if (remainingOutcomes < 1) return Law.empty(false);
    if (item.rarity() != ItemState.Rarity.RARE || !item.desecrated().isEmpty())
      return Law.empty(true);
    var catalog = simulator.forItem(item).catalog();
    var outcomes = new ArrayList<Outcome>();
    var removable = new HashSet<String>();
    boolean complete = true;
    for (var prepared : boneStates(item, material, omens, catalog)) {
      var state = prepared.state();
      var removed = removed(item, state.knownItem());
      removable.addAll(removed);
      if (eligibleAfterBone(state, catalog, targetIds, deferSelection).isEmpty()) continue;
      if (outcomes.size() == remainingOutcomes) complete = false;
      else outcomes.add(new Outcome(state.storedItem(), prepared.probability(), removed));
    }
    return new Law(List.copyOf(outcomes), complete, Set.copyOf(removable));
  }

  /** 제거·방향이 결정된 한 뼈 결과에서 바로 공개하거나 마지막에 공개를 예약할 수 있는 목표 티어다. */
  private static Collection<String> eligibleAfterBone(
      AbyssCraftingState state, ItemCatalog catalog, Set<String> targets, boolean deferSelection) {
    var slot = state.slots().getLast();
    return deferSelection
        ? reservableRevealIds(state, slot.id(), catalog, targets)
        : state.eligibleRevealIds(slot.id(), catalog, targets);
  }

  /** 가득 찬 아이템의 한 뼈가 보호 옵션을 보존하는 모든 실제 분기를 한 번 확인해 여러 목표의 허용 티어를 모은다. */
  static Set<String> reservableBoneTargets(
      ItemState item,
      String bone,
      ItemCatalog catalog,
      Set<String> targets,
      Set<String> protectedIds,
      boolean deferSelection) {
    var eligible = new HashSet<String>();
    for (var branch : boneStates(item, bone, Set.of(), catalog)) {
      var state = branch.state();
      if (Collections.disjoint(removed(item, state.knownItem()), protectedIds))
        eligible.addAll(eligibleAfterBone(state, catalog, targets, deferSelection));
    }
    return eligible;
  }

  /** 실제 미공개 슬롯에 맞는 티어 중 제거할 수 없는 분열 옵션의 ID·계열과 충돌하는 것은 예약할 수 없다. */
  static Set<String> reservableRevealIds(
      AbyssCraftingState state, String slotId, ItemCatalog catalog, Set<String> targets) {
    var slot = state.slots().stream().filter(s -> s.id().equals(slotId)).findFirst().orElseThrow();
    var fixed =
        state.slots().stream()
            .map(AbyssCraftingState.Slot::modifier)
            .filter(m -> m != null && m.fractured())
            .map(m -> catalog.find(m.modifierId()).orElseThrow())
            .toList();
    return targets.stream()
        .map(catalog.modifiers()::get)
        .filter(Objects::nonNull)
        .filter(d -> state.permitsReservedTier(slot, d))
        .filter(
            d ->
                fixed.stream()
                    .noneMatch(
                        f ->
                            f.id().equals(d.id())
                                || !Collections.disjoint(f.familyIds(), d.familyIds())))
        .map(ModifierDefinition::id)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** 제거·방향을 이미 결정한 실제 미공개 상태와 해당 작업대 분기 확률이다. */
  private record BoneState(AbyssCraftingState state, Fraction probability) {}

  /** 같은 제거에서 가능한 방향별 상태와 모든 제거·방향을 검사했는지를 보관한다. */
  private record BoneChoices(List<List<AbyssCraftingState>> removalsWithSides, boolean complete) {}

  /** 분기 예시에는 목표 예약에 실패한 방향·제거 결과도 실제 작업대 상태로 제공한다. */
  Law boneOutcomes(ItemState item, String material, Set<String> omens, int limit) {
    if (limit < 1) return Law.empty(false);
    var catalog = simulator.forItem(item).catalog();
    var choices = boneChoices(item, material, omens, catalog, limit);
    var outcomes =
        measuredBones(choices).stream()
            .map(
                branch ->
                    new Outcome(
                        branch.state().storedItem(),
                        branch.probability(),
                        removed(item, branch.state().knownItem())))
            .toList();
    return new Law(outcomes, choices.complete(), Set.of());
  }

  /** 무징조 뼈로 두 방향이 실제 가능한 경우만 방향 징조가 확률을 바꾼다. */
  static boolean bothBoneSides(ItemState item, String material, ItemCatalog catalog) {
    return boneStates(item, material, Set.of(), catalog).stream()
            .map(b -> b.state().slots().getLast().side())
            .distinct()
            .limit(2)
            .count()
        == 2;
  }

  /** 재료 적용으로 열 수 있는 미공개 상태를 작업대에서 검사한다. 가득 찬 경우에는 제거할 슬롯별로 검사한다. */
  private static List<BoneState> boneStates(
      ItemState item, String material, Set<String> omens, ItemCatalog catalog) {
    return measuredBones(boneChoices(item, material, omens, catalog, Integer.MAX_VALUE));
  }

  /** 작업대에서 허용된 제거·방향만 한도까지 모으고, 다음 적격 결과가 확인되면 열거를 중단한다. */
  private static BoneChoices boneChoices(
      ItemState item, String material, Set<String> omens, ItemCatalog catalog, int limit) {
    var removalsWithSides = new ArrayList<List<AbyssCraftingState>>();
    int generated = 0;
    if (item.desecrated().isEmpty()) {
      var slots = new ItemStateValidator(catalog).slots(item);
      var before = AbyssCraftingState.from(item, catalog);
      boolean full = before.slots().size() == slots.maxPrefixes() + slots.maxSuffixes();
      var removals =
          full
              ? before.removalCandidates(null).stream().map(AbyssCraftingState.Slot::id).toList()
              : List.of("");
      var directions = new ArrayList<>(List.of(AffixType.PREFIX, AffixType.SUFFIX));
      if (omens.contains(DesecrationCurrency.directionOmen(AffixType.PREFIX)))
        directions.remove(AffixType.SUFFIX);
      if (omens.contains(DesecrationCurrency.directionOmen(AffixType.SUFFIX)))
        directions.remove(AffixType.PREFIX);
      for (String removed : removals) {
        var sides = new ArrayList<AbyssCraftingState>();
        for (var side : directions) {
          try {
            var rolled = DesecrationCurrency.apply(item, material, side, removed, omens, catalog);
            // 남은 방향이 모두 빈자리·공개 풀 검사에서 탈락하면 정확히 예산 안에 든 완전한 분포다.
            if (generated == limit) {
              if (!sides.isEmpty()) removalsWithSides.add(sides);
              return new BoneChoices(removalsWithSides, false);
            }
            // 가상 분기끼리 같은 상태를 비교할 수 있게 작업대의 임의 신규 슬롯 ID만 정규화한다.
            var slotsWithStableIds =
                rolled.slots().stream()
                    .map(
                        s ->
                            s.desecrated()
                                ? new AbyssCraftingState.Slot(
                                    "recipe-desecrated",
                                    s.side(),
                                    s.modifier(),
                                    true,
                                    s.minimumModifierLevel(),
                                    s.revealPool())
                                : s)
                    .toList();
            sides.add(new AbyssCraftingState(rolled.item(), slotsWithStableIds, rolled.offer()));
            generated++;
          } catch (IllegalArgumentException unavailable) {
            // 이 제거·방향 조합에서만 베이스·분열·레벨·방향·슬롯 자격이 맞지 않았다.
          }
        }
        if (!sides.isEmpty()) removalsWithSides.add(sides);
      }
    }
    return new BoneChoices(removalsWithSides, true);
  }

  /** 제거와 방향 후보를 모두 확인한 경우에만 원래 분모로 확률을 계산한다. */
  private static List<BoneState> measuredBones(BoneChoices choices) {
    var prepared = new ArrayList<BoneState>();
    for (var sides : choices.removalsWithSides()) {
      var mass =
          choices.complete()
              ? Fraction.of(1, (long) choices.removalsWithSides().size() * sides.size())
              : null;
      for (var state : sides) prepared.add(new BoneState(state, mass));
    }
    return prepared;
  }

  /** 슬롯별로 실제 공개 가능한 티어를 구한다. 같은 티어의 실제 공개와 마지막 상태 비교가 이 목록을 공유한다. */
  private static Map<String, String> eligibleRevealSlots(
      AbyssCraftingState state, ItemCatalog catalog, Set<String> targets) {
    var slots = new TreeMap<String, String>();
    for (var slot : state.slots()) {
      if (slot.desecrated() && slot.modifier() == null)
        for (var id : state.eligibleRevealIds(slot.id(), catalog, targets))
          slots.putIfAbsent(id, slot.id());
    }
    return slots;
  }

  /** 확정된 실제 공개 후보에 일반 획득과 같은 목표 경계 규칙을 적용한다. */
  private Map<ModifierDefinition, Long> revealWeights(ItemCatalog catalog, Set<String> eligible) {
    return boundaryWeights(
        eligible.stream().map(id -> catalog.find(id).orElseThrow()).toList(),
        true,
        Map.of(),
        TierDraw.OTHER);
  }

  /** 작업대의 실제 공개 분포가 조건부 티어 선택을 남기면 상태를 개별 검증한다. */
  String singleRevealTier(ItemState item, Set<String> reserved) {
    var catalog = simulator.forItem(item).catalog();
    var slots = eligibleRevealSlots(AbyssCraftingState.from(item, catalog), catalog, reserved);
    var weights = revealWeights(catalog, slots.keySet());
    return weights.size() == 1 ? weights.keySet().iterator().next().id() : null;
  }

  /** 이미 생성된 미공개 슬롯에서 선택 가능한 목표 티어를 공개한다. 공개 자체는 옵션을 제거하거나 새 슬롯을 만들지 않는다. */
  private Law reveal(ItemState item, Set<String> targets, WorkbenchSimulator workbench, int limit) {
    var catalog = workbench.catalog();
    var state = AbyssCraftingState.from(item, catalog);
    var slotForTier = eligibleRevealSlots(state, catalog, targets);
    var choices = revealWeights(catalog, slotForTier.keySet());
    var group =
        choices.size() <= 1
            ? null
            : new RevealGroup(
                item,
                choices.keySet().stream()
                    .map(ModifierDefinition::id)
                    .collect(Collectors.toUnmodifiableSet()));
    var draws =
        choices.keySet().stream()
            .map(
                tier ->
                    new Draw(
                        List.of(tier),
                        true,
                        Fraction.ONE,
                        Set.of(),
                        m ->
                            state.selectDirect(slotForTier.get(tier.id()), m, catalog).storedItem(),
                        group))
            .toList();
    return enumerate(workbench, draws, false, targets, limit, true, false, Map.of());
  }

  /** 원래 분모로 모든 후보의 수치 질량을 계산한다. 예산은 목표 수치를 먼저 열거하는 순서에만 쓰인다. */
  private Law enumerate(
      WorkbenchSimulator workbench,
      List<Draw> draws,
      boolean crafted,
      Set<String> targets,
      int limit,
      boolean complete,
      boolean includeMisses,
      Map<String, ModifierInstance> regalDummies) {
    return enumerate(
        workbench,
        draws,
        crafted,
        targets,
        limit,
        complete,
        includeMisses,
        regalDummies,
        TierDraw.OTHER);
  }

  private Law enumerate(
      WorkbenchSimulator workbench,
      List<Draw> draws,
      boolean crafted,
      Set<String> targets,
      int limit,
      boolean complete,
      boolean includeMisses,
      Map<String, ModifierInstance> regalDummies,
      TierDraw tierDraw) {
    var removable =
        draws.stream().flatMap(d -> d.removed().stream()).collect(Collectors.toUnmodifiableSet());
    var priorities = includeMisses ? List.of(true, false) : List.of(true);
    var totals = new IdentityHashMap<Draw, Long>();
    return enumerate(
        workbench,
        draws,
        crafted,
        targets,
        limit,
        complete,
        priorities,
        removable,
        regalDummies,
        draw -> totals.computeIfAbsent(draw, Draw::totalWeight),
        tierDraw);
  }

  private Law enumerate(
      WorkbenchSimulator workbench,
      Iterable<Draw> draws,
      boolean crafted,
      Set<String> targets,
      int limit,
      boolean complete,
      List<Boolean> priorities,
      Set<String> removable,
      Map<String, ModifierInstance> regalDummies,
      java.util.function.ToLongFunction<Draw> totalWeight,
      TierDraw tierDraw) {
    var outcomes = new ArrayList<Outcome>();
    for (boolean priority : priorities) {
      for (var draw : draws) {
        if (draw.options().isEmpty()) {
          if (priority) {
            if (outcomes.size() >= limit) return new Law(List.copyOf(outcomes), false, removable);
            outcomes.add(
                new Outcome(draw.finish().apply(null), draw.probability(), draw.removed()));
          }
          continue;
        }
        long total = totalWeight.applyAsLong(draw);
        if (total == 0) {
          complete = false;
          continue;
        }
        var secondPool = draw.secondExaltPool();
        var weights = secondPool == null ? null : secondPool.weights(priority);
        if (outcomes.size() >= limit) {
          // 실제로 열거할 티어가 남아 있을 때만 예산 초과다.
          boolean remaining =
              weights != null
                  ? !weights.isEmpty()
                  : draw.options().stream()
                      .anyMatch(
                          d ->
                              targets.contains(d.id()) == priority
                                  && (draw.uniform() || d.weight() > 0));
          if (remaining) return new Law(List.copyOf(outcomes), false, removable);
          continue;
        }
        if (weights == null) {
          var candidates =
              draw.options().stream().filter(d -> targets.contains(d.id()) == priority).toList();
          weights =
              tierDraw == TierDraw.GROUPED_EXALT_FINISH
                      && presenceOnly
                      && priority
                      && !exactExampleMass
                  ? exaltFinishWeights(workbench, candidates, draw.uniform())
                  : boundaryWeights(
                      candidates, draw.uniform(), priority ? Map.of() : regalDummies, tierDraw);
          if (secondPool != null) secondPool.remember(priority, weights);
        }
        for (var tier : weights.entrySet()) {
          var candidate = tier.getKey();
          if (outcomes.size() >= limit) return new Law(List.copyOf(outcomes), false, removable);
          var baseMass =
              draw.probability() == null
                  ? null
                  : draw.probability().multiply(Fraction.of(tier.getValue(), total));
          if (!acquisitionRolls(
              workbench,
              candidate,
              tierDraw,
              (roll, probability) -> {
                if (outcomes.size() >= limit) return false;
                var value = crafted ? roll.asCrafted() : roll;
                var mass = baseMass == null ? null : baseMass.multiply(probability);
                var choice =
                    draw.revealGroup() == null
                        ? null
                        : new RevealRoll(draw.revealGroup(), candidate.id(), mass);
                outcomes.add(
                    new Outcome(
                        draw.finish().apply(value),
                        choice == null ? mass : null,
                        draw.removed(),
                        choice));
                return true;
              })) complete = false;
        }
      }
    }
    return new Law(List.copyOf(outcomes), complete, removable);
  }

  /** 엑잘 마무리에서 동일 카드 번호를 채우고 다음 추첨 풀을 공유하는 단일 옵션의 가중치를 먼저 합한다. */
  private Map<ModifierDefinition, Long> exaltFinishWeights(
      WorkbenchSimulator workbench, List<ModifierDefinition> candidates, boolean uniform) {
    var groups = new LinkedHashMap<Object, WeightedTier>();
    for (var tier : candidates) {
      long weight = uniform ? 1 : tier.weight();
      if (weight <= 0) continue;
      var rule = acquisitionTiers.get(tier.id());
      Object key = tier;
      if (rule != null
          && rule.ranked()
          && tier.tier() > 0
          && tier.stats().size() == 1
          && !ModifierMagnitudes.provider(tier)) {
        var stat = tier.stats().getFirst();
        var roll = new ModifierInstance(tier.id(), Map.of(stat.id(), stat.min()));
        if (scalableRoll(roll, workbench))
          key =
              new ExaltTierGroup(
                  rule, tier.affixType(), tier.familyIds(), tier.tags(), tier.goalSource(stat));
      }
      groups.merge(key, new WeightedTier(tier, weight), WeightedTier::plus);
    }
    var weights = new LinkedHashMap<ModifierDefinition, Long>();
    groups.values().forEach(tier -> weights.put(tier.representative(), tier.weight()));
    return weights;
  }

  /** 실제 후보 풀의 경계 티어를 정하고 제왕 미적중은 같은 그룹에서 처음 나온 경계 티어에 직접 합산한다. */
  private Map<ModifierDefinition, Long> boundaryWeights(
      List<ModifierDefinition> eligible,
      boolean uniform,
      Map<String, ModifierInstance> regalDummies,
      TierDraw tierDraw) {
    var choices = new HashMap<Acquisition, List<ModifierDefinition>>();
    for (var tier : eligible) {
      if (!uniform && tier.weight() <= 0) continue;
      var rule = acquisitionTiers.get(tier.id());
      if (rule != null && (tierDraw == TierDraw.OTHER || !rule.ranked()))
        choices.computeIfAbsent(rule, k -> new ArrayList<>()).add(tier);
    }
    var edges = new HashMap<Acquisition, ModifierDefinition>();
    for (var entry : choices.entrySet()) {
      var rule = entry.getKey();
      var tiers = entry.getValue();
      // 복합 범위가 교차하면 모든 수치를 대표하는 단일 실제 경계 티어가 없으므로 각각 유지한다.
      for (var tier : tiers)
        if (tiers.stream().allMatch(other -> atBoundary(tier, other, rule.maximum()))) {
          edges.put(rule, tier);
          break;
        }
    }
    Map<ModifierInstance, ModifierDefinition> firstByGroup =
        regalDummies.isEmpty() ? Map.of() : new HashMap<>();
    var weights = new LinkedHashMap<ModifierDefinition, Long>();
    for (var tier : eligible) {
      long weight = uniform ? 1 : tier.weight();
      if (weight <= 0) continue;
      var boundary = edges.getOrDefault(acquisitionTiers.get(tier.id()), tier);
      var group = regalDummies.get(boundary.id());
      var first = group == null ? null : firstByGroup.putIfAbsent(group, boundary);
      var representative = first == null ? boundary : first;
      if (exactExampleMass) {
        weights.putIfAbsent(representative, uniform ? 1L : (long) representative.weight());
      } else {
        weights.merge(representative, weight, Long::sum);
      }
    }
    return weights;
  }

  /** 모든 원본 수치에서 낮은(상한 목표는 높은) 실제 티어인지 판별한다. */
  private static boolean atBoundary(
      ModifierDefinition candidate, ModifierDefinition other, boolean maximum) {
    if (candidate == other) return true;
    for (var range : candidate.stats()) {
      var stat = other.stats().stream().filter(s -> s.id().equals(range.id())).findFirst();
      if (stat.isEmpty()
          || (maximum ? range.max() < stat.get().max() : range.min() > stat.get().min()))
        return false;
    }
    return true;
  }

  /** 목표 획득의 경계 수치를 고른다. 분기 예시에서는 그 한 수치의 개별 질량을 보존한다. */
  private boolean acquisitionRolls(
      WorkbenchSimulator workbench,
      ModifierDefinition definition,
      TierDraw tierDraw,
      BiPredicate<ModifierInstance, Fraction> accept) {
    var rule = acquisitionTiers.get(definition.id());
    if (rule == null || (tierDraw != TierDraw.OTHER && rule.ranked()))
      return rolls(workbench, definition, accept);
    boolean maximum = rule.maximum();
    if (definition.stats().size() == 1) {
      var stat = definition.stats().getFirst();
      return accept.test(
          new ModifierInstance(
              definition.id(), Map.of(stat.id(), maximum ? stat.max() : stat.min())),
          exactExampleMass ? individualRollMass(stat.min(), stat.max()) : Fraction.ONE);
    }
    var cells = workbench.automaticJointRolls(definition);
    if (cells.isEmpty() || cells.get().isEmpty()) return false;
    var cell = maximum ? cells.get().getLast() : cells.get().getFirst();
    return accept.test(cell.modifier(), exactExampleMass ? coupledRollMass(cell) : Fraction.ONE);
  }

  /** 일반 Divine의 모든 변경 가능 명시 수치를 함께 굴린다. unchanged·분열 옵션은 원래 인스턴스를 보존한다. */
  private boolean reroll(
      WorkbenchSimulator workbench,
      ItemState item,
      AbyssCraftingState abyss,
      int index,
      List<ModifierInstance> mods,
      Fraction mass,
      int limit,
      List<Outcome> results) {
    if (results.size() >= limit) return false;
    if (index == mods.size()) {
      var next = workbench.finishBasicCurrency(item, mods);
      results.add(
          new Outcome(
              abyss == null
                  ? next
                  : abyss.withKnownItem(next, Set.of(), workbench.catalog()).storedItem(),
              mass,
              Set.of()));
      return true;
    }
    var old = mods.get(index);
    var definition = workbench.catalog().find(old.modifierId()).orElseThrow();
    if (old.fractured() || definition.stats().stream().noneMatch(r -> r.max() > r.min()))
      return reroll(workbench, item, abyss, index + 1, mods, mass, limit, results);
    return rolls(
        workbench,
        definition,
        (rolled, p) -> {
          mods.set(index, old.crafted() ? rolled.asCrafted() : rolled);
          boolean more =
              reroll(workbench, item, abyss, index + 1, mods, mass.multiply(p), limit, results);
          mods.set(index, old);
          return more;
        });
  }

  /** 단일 수치는 균등 정수, 복합 수치는 작업대에서 검토한 동일 결합 분포를 소비한다. false는 중단·미지원이다. */
  private boolean rolls(
      WorkbenchSimulator workbench,
      ModifierDefinition definition,
      BiPredicate<ModifierInstance, Fraction> accept) {
    boolean ignoresValues =
        presenceOnly
            || (numericSourceStatIds != null
                && definition.stats().stream()
                    .noneMatch(s -> numericSourceStatIds.contains(definition.goalSource(s)))
                && !ModifierMagnitudes.provider(definition));
    if (definition.stats().size() == 1) {
      var stat = definition.stats().getFirst();
      if (ignoresValues) {
        var minimum = new ModifierInstance(definition.id(), Map.of(stat.id(), stat.min()));
        if (scalableRoll(minimum, workbench))
          return accept.test(
              minimum,
              exactExampleMass ? individualRollMass(stat.min(), stat.max()) : Fraction.ONE);
      }
      var mass = individualRollMass(stat.min(), stat.max());
      for (long value = stat.min(); ; value++) {
        if (!accept.test(new ModifierInstance(definition.id(), Map.of(stat.id(), value)), mass))
          return false;
        if (value == stat.max()) return true;
      }
    }
    var cells = workbench.automaticJointRolls(definition);
    if (cells.isEmpty() || cells.get().isEmpty()) return false;
    if (ignoresValues) {
      // 결합 굴림은 검토된 분포에서 실제 가능한 한 셀을 예시로 남긴다.
      var cell = cells.get().getFirst();
      if (scalableRoll(cell.modifier(), workbench))
        return accept.test(
            cell.modifier(), exactExampleMass ? coupledRollMass(cell) : Fraction.ONE);
    }
    for (var cell : cells.get())
      if (!accept.test(cell.modifier(), coupledRollMass(cell))) return false;
    return true;
  }

  /** 단일 정수 굴림 한 값의 균등 질량이다. */
  private static Fraction individualRollMass(long min, long max) {
    return Fraction.of(1, Math.addExact(Math.subtractExact(max, min), 1));
  }

  /** 검토된 결합 분포에서 실제 한 수치 조합의 질량이다. */
  private static Fraction coupledRollMass(CoupledStatRollModel.Cell cell) {
    return Fraction.of(cell.ticks(), CoupledStatRollModel.RESOLUTION + 1);
  }

  /** 품질 한도나 허용 슬롯 수 등 제작 자격에 쓰이는 수치가 하나라도 있으면 전체 굴림을 검증한다. */
  private static boolean scalableRoll(ModifierInstance witness, WorkbenchSimulator workbench) {
    return QualitySanctification.targets(witness, workbench.catalog())
        .containsAll(witness.values().keySet());
  }

  /** 유한 분기가 제공한 정확한 분모를 사용한다. 0인 일반 분기는 모두 같은 확률이다. */
  private static Fraction branchMass(long denominator, int count) {
    return Fraction.of(1, denominator == 0 ? count : denominator);
  }

  /** 제거 직후 상태와 비교해 같은 옵션을 즉시 다시 획득한 경우에도 제거를 기록한다. */
  private static Set<String> removed(ItemState before, ItemState remaining) {
    var lost = new ArrayList<>(before.explicits());
    remaining.explicits().forEach(lost::remove);
    return lost.stream().map(ModifierInstance::modifierId).collect(Collectors.toUnmodifiableSet());
  }

  /** 기존 슬롯 식별자와 충돌하지 않는 새 슬롯 ID를 선택한다. */
  private static String freeSlot(AbyssCraftingState state) {
    var ids = state.slots().stream().map(AbyssCraftingState.Slot::id).collect(Collectors.toSet());
    int n = 0;
    while (ids.contains("added-" + n)) n++;
    return "added-" + n;
  }

  /** Workbench가 사용한 징조 식별자로 변환한다. */
  private static Set<String> omenIds(Set<WorkbenchOmen> omens) {
    return omens.stream().map(WorkbenchOmen::id).collect(Collectors.toSet());
  }
}
