package com.poe2craft.craftingsupport.testroutes.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.poe2craft.craftingsupport.testroutes.application.RecipeMoves.Choice;
import com.poe2craft.craftingsupport.testroutes.application.RecipeMoves.Move;
import com.poe2craft.craftingsupport.testroutes.application.RecipeMoves.Purpose;
import com.poe2craft.craftingsupport.testroutes.application.RecipeTransitions.Law;
import com.poe2craft.craftingsupport.testroutes.application.RecipeTransitions.Outcome;
import com.poe2craft.shared.crafting.domain.AbyssCraftingPlan;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingPlan;
import com.poe2craft.shared.crafting.domain.QualityCurrencyRules;
import com.poe2craft.shared.crafting.domain.QualityLimitRules;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchDefinitions;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.AugmentCraftingRules;
import com.poe2craft.shared.item.BasicJewel;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.SocketAugments;
import com.poe2craft.shared.probability.Fraction;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * 카드별로 작업대 전이를 따라가 실제 목표 획득·손실을 기록한다. 한 경로의 동일한 관측 결과에 이르는 확률은 합치지만 서로 다른 화폐 선택의 확률은 합치지 않는다. 계산
 * 인스턴스는 요청 카드 한 장에 한정된다.
 */
public final class RecipeRoutePlanner {
  /** 미확정 확률이 포함되는 폐구간이다. lower·upper는 0 이상 1 이하다. */
  public record ProbabilityBounds(double lower, double upper) {}

  /** probability는 검증된 확률이고 미확정이면 null이며, 확인한 하한·상한을 함께 반환한다. */
  public record Chance(
      @JsonInclude(JsonInclude.Include.ALWAYS) Double probability,
      @JsonInclude(JsonInclude.Include.NON_NULL) ProbabilityBounds probabilityBounds) {
    /** 관측 분모와 분자의 경계가 일치하면 정확한 숫자 하나만 돌려준다. */
    static Chance measured(Fraction exact, RecipeProbabilityRange range) {
      Fraction resolved = exact != null ? exact : range.exact();
      return new Chance(decimal(resolved), resolved == null ? range.wire() : null);
    }
  }

  /** 해당 화폐를 한 번 사용했을 때의 목표 적중, 같은 옵션을 다시 노릴 수 있는 미적중, 실패다. */
  public record OmenOutcomes(Chance success, Chance recoverable, Chance failure) {
    /** 세 결과 중 하나라도 범위이면 이 경로의 단계 분류는 미완전하다. */
    private boolean complete() {
      return success.probability() != null
          && recoverable.probability() != null
          && failure.probability() != null;
    }
  }

  /**
   * action과 omens는 제작 선택, acquired·lost는 목표 번호다. 순수 더미를 붙이는 단계는 dummy와 100%를, 반복 Divine에는 예상 사용량을
   * 담는다. chance는 이 단계의 조건부 적중률, reachChance는 시작부터 이 결과까지의 누적 확률이다. lucky는 실제 예시의 이 단계에서 일어난 우연
   * 적중이다. consumedDesecratedSlot은 교체 에센스가 미공개 훼손 슬롯을 실제로 제거한 경우다.
   */
  public record Step(
      String action,
      List<String> omens,
      List<Integer> acquired,
      List<Integer> lost,
      @JsonInclude(JsonInclude.Include.NON_NULL) Integer socketIndex,
      @JsonInclude(JsonInclude.Include.NON_NULL) Chance chance,
      @JsonInclude(JsonInclude.Include.NON_NULL) Double expectedUses,
      @JsonInclude(JsonInclude.Include.NON_NULL) Integer maxUses,
      @JsonInclude(JsonInclude.Include.NON_NULL) String originalAction,
      @JsonInclude(JsonInclude.Include.NON_NULL) OmenOutcomes omenOutcomes,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean repeatUntilHit,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean dummy,
      @JsonInclude(JsonInclude.Include.NON_NULL) Integer repeatTarget,
      @JsonInclude(JsonInclude.Include.NON_NULL) Chance reachChance,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean lucky,
      @JsonInclude(JsonInclude.Include.NON_NULL) String fracturedModifierId,
      @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean consumedDesecratedSlot) {
    /** 측정된 서버 응답에는 등급 비교용 입력의 원본 화폐를 포함하지 않는다. */
    public Step(
        String action,
        List<String> omens,
        List<Integer> acquired,
        List<Integer> lost,
        Integer socketIndex,
        Chance chance,
        Double expectedUses,
        Integer maxUses) {
      this(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          chance,
          expectedUses,
          maxUses,
          null,
          null,
          false,
          false,
          null,
          null,
          false,
          null,
          false);
    }

    /** 화폐 등급을 바꿔도 일반 추첨과 희소 티어를 노린 원래 추첨을 구별한다. */
    public Step(
        String action,
        List<String> omens,
        List<Integer> acquired,
        List<Integer> lost,
        Integer socketIndex,
        Integer maxUses,
        String originalAction) {
      this(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          null,
          null,
          maxUses,
          originalAction,
          null,
          false,
          false,
          null,
          null,
          false,
          null,
          false);
    }

    /** 지정 번호가 없던 고정 경로도 실제 획득 기록으로 다시 계산한다. */
    public Step(
        String action,
        List<String> omens,
        List<Integer> acquired,
        List<Integer> lost,
        Integer socketIndex,
        Integer maxUses,
        String originalAction,
        boolean repeatUntilHit) {
      this(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          maxUses,
          originalAction,
          repeatUntilHit,
          null);
    }

    /** 무제한 카오스는 처음부터 노린 단일 목표 번호를 같은 등급 또는 선택 등급으로 재생한다. */
    public Step(
        String action,
        List<String> omens,
        List<Integer> acquired,
        List<Integer> lost,
        Integer socketIndex,
        Integer maxUses,
        String originalAction,
        boolean repeatUntilHit,
        Integer repeatTarget) {
      this(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          null,
          null,
          maxUses,
          originalAction,
          null,
          repeatUntilHit,
          false,
          repeatTarget,
          null,
          false,
          null,
          false);
    }

    /** 고정 경로 입력은 확률을 받지 않고 실제 작업대 분포에서 다시 계산한다. */
    public Step(
        String action,
        List<String> omens,
        List<Integer> acquired,
        List<Integer> lost,
        Integer socketIndex) {
      this(action, omens, acquired, lost, socketIndex, null, null, null);
    }

    /** 고정 재생 시에는 이전 계산값 대신 같은 베이스에서 허용한 최대 시도 횟수만 받는다. */
    public Step(
        String action,
        List<String> omens,
        List<Integer> acquired,
        List<Integer> lost,
        Integer socketIndex,
        Integer maxUses) {
      this(action, omens, acquired, lost, socketIndex, null, null, maxUses);
    }

    /** 누적 확률을 갖는 카오스 시도와 동일 화폐의 단회 사용을 구별한다. */
    private boolean repeatingChaos() {
      return (repeatUntilHit || maxUses != null)
          && RecipeMoves.baseMove(move()).action().equals(WorkbenchCurrency.CHAOS.name());
    }

    /** 이전 응답에 지정 번호가 없으면 기록된 첫 획득 번호를 사용한다. */
    private Integer selectedRepeatTarget() {
      if (!repeatUntilHit) return null;
      if (repeatTarget != null || acquired.isEmpty()) return repeatTarget;
      return acquired.getFirst();
    }

    /** 선택한 반복 한도와 원본 화폐가 실제로 비교 가능한 제작인지 확인한다. */
    public boolean validGradeSelection() {
      if (action == null || action.isBlank()) return false;
      if (tieredExalt() && acquired.isEmpty()) return false;
      if (consumedDesecratedSlot && !replacementEssence(action)) return false;
      if (action.equals(WorkbenchCurrency.FRACTURING.name())) {
        return fracturedModifierId != null
            && !fracturedModifierId.isBlank()
            && acquired.isEmpty()
            && lost.isEmpty()
            && omens.isEmpty()
            && socketIndex == null
            && repeatTarget == null
            && !repeatUntilHit
            && maxUses == null
            && originalAction == null;
      }
      if (fracturedModifierId != null) return false;
      if (repeatTarget != null
          && (!repeatUntilHit
              || repeatTarget < 1
              || repeatTarget > 6
              || (!acquired.isEmpty() && !acquired.contains(repeatTarget)))) return false;
      var base = RecipeMoves.baseMove(new Move(action));
      if (repeatUntilHit && (maxUses != null || !base.action().equals("CHAOS") || !omens.isEmpty()))
        return false;
      if (maxUses != null
          && (maxUses != DivineRepeatEstimate.MAX_USES
              || !Set.of("CHAOS", "DIVINE").contains(base.action())
              || base.action().equals("CHAOS") && !omens.isEmpty())) return false;
      return originalAction == null
          || (!originalAction.isBlank()
              && !originalAction.equals(action)
              && base.equals(RecipeMoves.baseMove(new Move(originalAction))));
    }

    /** 상위·완벽 엑잘은 목표 옵션 적중을 요구하는 단계에만 사용한다. */
    private boolean tieredExalt() {
      return action.equals("GREATER_EXALTED") || action.equals("PERFECT_EXALTED");
    }

    /** 제물 대안 비교 시 조건부 확률·누적 확률만 별도로 비교한다. */
    Step donorComparisonAction() {
      return new Step(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          null,
          expectedUses,
          maxUses,
          originalAction,
          omenOutcomes,
          repeatUntilHit,
          dummy,
          repeatTarget,
          null,
          lucky,
          fracturedModifierId,
          consumedDesecratedSlot);
    }

    private boolean riskyTargetExalt() {
      return !acquired.isEmpty()
          && !lucky
          && !dummy
          && (action.equals("EXALTED")
              || action.equals("GREATER_EXALTED")
              || action.equals("PERFECT_EXALTED"))
          && chance != null
          && chance.probability() != null
          && chance.probability() < 1;
    }

    /** 마지막 공개·수치 보정, 반복, 목표 손실은 엑잘 앞으로 옮길 확정 준비에 포함하지 않는다. */
    private boolean guaranteedWork() {
      return chance != null
          && Double.valueOf(1).equals(chance.probability())
          && lost.isEmpty()
          && !lucky
          && !repeatUntilHit
          && maxUses == null
          && !consumedDesecratedSlot
          && !action.equals("FRACTURING")
          && !action.equals("REVEAL")
          && !action.equals("DIVINE");
    }

    /** 엑잘 적중으로 기록한 목표를 바로 다음 교체 에센스의 제물로 다시 세는 경로인지 판정한다. */
    private boolean sacrificesExaltedHit(Step previous) {
      if (Collections.disjoint(previous.acquired(), lost)
          || !RecipeMoves.baseMove(previous.move())
              .action()
              .equals(WorkbenchCurrency.EXALTED.name())) return false;
      return replacementEssence(action);
    }

    /** 검증된 재료 정의에서 기존 슬롯을 교체하는 에센스를 식별한다. */
    static boolean replacementEssence(String action) {
      try {
        var policy = WorkbenchCurrency.valueOf(action).materialPolicy();
        return policy.kind() == WorkbenchDefinitions.MaterialKind.ESSENCE
            && policy.mode() == WorkbenchDefinitions.MaterialMode.REPLACE;
      } catch (IllegalArgumentException nonCurrencyAction) {
        return false;
      }
    }

    /** 같은 제작을 택한 상태 간에 공통인 행동과 관측 결과를 표현한다. */
    private Step(
        Move move,
        List<Integer> acquired,
        List<Integer> lost,
        Integer maxUses,
        Integer repeatTarget) {
      this(
          move.action(),
          move.omenIds(),
          acquired,
          lost,
          move.socketIndex(),
          null,
          null,
          maxUses,
          null,
          null,
          repeatTarget != null,
          false,
          repeatTarget,
          null,
          false,
          null,
          false);
    }

    /** 행동 전이를 묶은 후 해당 경로 분포의 확률과 기대 사용량을 붙인다. */
    private Step measured(Chance hit, Double uses, Integer maximum) {
      return new Step(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          hit,
          uses,
          maximum,
          null,
          null,
          repeatUntilHit,
          dummy,
          repeatTarget,
          reachChance,
          lucky,
          fracturedModifierId,
          consumedDesecratedSlot);
    }

    /** 실제로 목표를 얻지 않은 더미 추가는 등급을 선택하지 않고, 경로에는 조건부 준비 확률 1을 곱한다. */
    private Step asDummy() {
      return new Step(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          new Chance(1.0, null),
          null,
          null,
          null,
          null,
          false,
          true,
          null,
          reachChance,
          lucky,
          fracturedModifierId,
          consumedDesecratedSlot);
    }

    /** 표시용 3분류를 추가한다. 다음 단계나 전체 경로의 성공 확률은 별도로 유지한다. */
    private Step withOmenOutcomes(OmenOutcomes results) {
      return new Step(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          results.success(),
          expectedUses,
          maxUses,
          null,
          results,
          repeatUntilHit,
          dummy,
          repeatTarget,
          reachChance,
          lucky,
          fracturedModifierId,
          consumedDesecratedSlot);
    }

    /** 같은 관측의 누적 도달 확률과 반환할 실제 예시의 해당 단계 우연 적중 여부를 기록한다. */
    private Step withProgress(Chance reached, boolean luckyHit) {
      return new Step(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          chance,
          expectedUses,
          maxUses,
          originalAction,
          omenOutcomes,
          repeatUntilHit,
          dummy,
          repeatTarget,
          reached,
          luckyHit,
          fracturedModifierId,
          consumedDesecratedSlot);
    }

    /** 분열로 고정된 실제 옵션을 기록한다. 같은 아이템을 계속 제작할 때의 관측·재생 키다. */
    public Step withFracturedModifier(String modifierId) {
      if (Objects.equals(fracturedModifierId, modifierId)) return this;
      return new Step(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          chance,
          expectedUses,
          maxUses,
          originalAction,
          omenOutcomes,
          repeatUntilHit,
          dummy,
          repeatTarget,
          reachChance,
          lucky,
          modifierId,
          consumedDesecratedSlot);
    }

    /** 같은 목표를 얻더라도 에센스가 미공개 슬롯을 제거했는지에 따라 관측 결과와 재생을 나눈다. */
    public Step withConsumedDesecratedSlot(boolean consumed) {
      if (consumed == consumedDesecratedSlot) return this;
      return new Step(
          action,
          omens,
          acquired,
          lost,
          socketIndex,
          chance,
          expectedUses,
          maxUses,
          originalAction,
          omenOutcomes,
          repeatUntilHit,
          dummy,
          repeatTarget,
          reachChance,
          lucky,
          fracturedModifierId,
          consumed);
    }

    /** 클라이언트에서 돌아온 행동·징조와 실제 홈 위치만 재생 키에 포함한다. */
    private Move move() {
      if (action.matches("(Gnawed|Preserved|Ancient)_(Rib|Jawbone|Collarbone)")
          || action.equals("Preserved_Cranium")
          || action.equals("Altered_Collarbone"))
        return new Move(action, Set.of(), socketIndex, Set.copyOf(omens));
      return new Move(
          action,
          omens.stream().map(WorkbenchOmen::fromId).collect(java.util.stream.Collectors.toSet()),
          socketIndex);
    }
  }

  /**
   * order는 재획득을 포함한 순서, probability는 순수 준비 미적중을 조건으로 한 완주 확률, stateIndices는 실제 완주 분기의 단계별 상태 번호다.
   */
  public record Route(
      int cardIndex,
      List<Integer> order,
      List<Step> steps,
      Double probability,
      List<Integer> stateIndices,
      @JsonInclude(JsonInclude.Include.NON_NULL) ProbabilityBounds probabilityBounds,
      boolean lucky,
      @JsonInclude(JsonInclude.Include.NON_NULL) FractureStrategies.Recommendation fractureStrategy,
      @JsonInclude(JsonInclude.Include.NON_NULL) Integer exaltFinishFrom) {
    /** 마무리 계획이 없는 기존 경로와 분열 전략 생성에 사용한다. */
    public Route(
        int cardIndex,
        List<Integer> order,
        List<Step> steps,
        Double probability,
        List<Integer> stateIndices,
        ProbabilityBounds probabilityBounds,
        boolean lucky,
        FractureStrategies.Recommendation fractureStrategy) {
      this(
          cardIndex,
          order,
          steps,
          probability,
          stateIndices,
          probabilityBounds,
          lucky,
          fractureStrategy,
          null);
    }

    /** 같은 확률·단계 수이면 검증된 확정 작업이 목표 추첨보다 앞에 있는 경로를 우선한다. */
    int earlyExaltWork() {
      int draws = 0, work = 0;
      for (var step : steps) {
        if (step.riskyTargetExalt()) draws++;
        else if (step.guaranteedWork()) work += draws;
      }
      return work;
    }

    /** 일반 경로 또는 한 분열 결과의 개별 완주 질량을 기록한다. */
    public Route(
        int cardIndex,
        List<Integer> order,
        List<Step> steps,
        Double probability,
        List<Integer> stateIndices,
        ProbabilityBounds probabilityBounds,
        boolean lucky) {
      this(cardIndex, order, steps, probability, stateIndices, probabilityBounds, lucky, null);
    }

    /** 배타적인 분열 결과마다 선택된 후속 경로에 같은 전략 비교 결과를 붙인다. */
    Route withFractureStrategy(FractureStrategies.Recommendation recommendation) {
      return new Route(
          cardIndex,
          order,
          steps,
          probability,
          stateIndices,
          probabilityBounds,
          lucky,
          recommendation,
          exaltFinishFrom);
    }

    /** 반환된 경로만 참조하는 응답 상태 사전의 번호로 실제 단계들을 다시 연결한다. */
    private Route remapStates(Map<Integer, Integer> indices) {
      return remapStates(i -> indices.computeIfAbsent(i, unused -> indices.size()));
    }

    Route remapStates(java.util.function.IntUnaryOperator remap) {
      return new Route(
          cardIndex,
          order,
          steps,
          probability,
          stateIndices.stream().map(remap::applyAsInt).toList(),
          probabilityBounds,
          lucky,
          fractureStrategy,
          exaltFinishFrom);
    }

    /** 시작부터 이미 달성한 경로 등 정확한 확률에는 추가 경계가 없다. */
    public Route(
        int cardIndex,
        List<Integer> order,
        List<Step> steps,
        Double probability,
        List<Integer> stateIndices) {
      this(cardIndex, order, steps, probability, stateIndices, null, false);
    }
  }

  /** states는 반환 경로가 참조하는 상태만 담는다. complete가 거짓이면 미확정 결과 또는 예산 밖 경로가 남았다. */
  public record Result(
      List<Route> routes, boolean complete, List<ItemState> states, SearchTrace trace) {}

  /** 중단된 분기 중 가장 깊은 예 한 건. depth는 수행한 행동 수다. */
  public record DeadEnd(
      int cardIndex,
      boolean seekFirstChaos,
      int depth,
      List<String> actions,
      int heldGoals,
      long evaluatedChoices,
      int budgetSkippedStates) {}

  /** 한 화폐 행동의 후보 평가·결과 생성·후속 경로 채택 횟수다. */
  public static final class ActionTrace {
    /** 작업대 전이를 조회한 횟수다. */
    public long trials;

    /** 전이가 반환한 결과 수다. */
    public long outcomes;

    /** 목표 보호와 제작 의도 검사를 통과해 후속 상태에 들어간 결과 수다. */
    public long accepted;
  }

  /** 요청 단위 누적 카운터와 중단 예시. 탐색 순서·예산에는 관여하지 않는다. */
  public static final class SearchTrace {
    /** 평가한 경로 접두사 수. */
    public int expandedPaths;

    /** 화폐별로 집계하며 아이템 원문이나 개별 확률 분기는 보관하지 않는다. */
    public final Map<String, ActionTrace> actions = new TreeMap<>();

    /** 후속 탐색 큐에 넣은 경로 수. */
    public int queuedPaths;

    /** 후속 행동 평가에 넘긴 후보 수. */
    public long evaluatedChoices;

    /** 예산 때문에 전이를 평가하지 않은 상태 수. */
    public int budgetSkippedStates;

    /** 현재 카드·탐색 모드에 배정한 작업량을 모두 쓴 뒤 생략한 부모 상태 수. */
    public int allocationExhaustedStates;

    /** 일반·럭키 중 다른 대기열에 예산이 남아 있어 현재 대기열에서 생략한 부모 상태 수. */

    /** 현재 대기열에 작업량이 남았지만 한 단계의 배분량을 소진해 생략한 부모 상태 수. */
    public int stageAllowanceSkippedStates;

    /** 기존 응답과의 호환값이다. 절사 제거를 직접 계산하므로 비교용 상한 풀은 더 이상 조회하지 않는다. */
    public final long whittlingBoundPoolReads = 0;

    /** 예산 소진으로 시작하지 않은 화폐 전이 수다. */
    public int budgetSkippedTrials;

    /** 작업대 지원 범위 때문에 확인할 수 없었던 전이를 화폐별로 센다. */
    public final Map<String, Integer> unverifiedTransitions = new TreeMap<>();

    /** 후속 경로와 완성 결과가 모두 없는 경로 수. */
    public int deadEnds;

    /** 가장 깊은 중단 사례 하나만 보관한다. */
    public DeadEnd deepestDeadEnd;
  }

  /** 이 카드의 탐색과 다른 카드의 탐색이 합산하는 요청 전용 진단이다. */
  private final SearchTrace trace;

  /** state와 parent는 같은 실제 분기의 연속 상태다. lucky는 경로의 우연 적중 이력, luckyHit는 이 상태로 오는 한 단계의 우연 적중이다. */
  private record Witness(
      ItemState state, Witness parent, boolean lucky, boolean luckyHit, boolean chaosDummy) {
    /** 시작 이후의 상태만 순서대로 공통 응답 사전에 등록하여 0 기반 번호로 반환한다. */
    List<Integer> indices(Map<ItemState, Integer> dictionary) {
      var frames = new ArrayDeque<ItemState>();
      for (var frame = this; frame.parent != null; frame = frame.parent)
        frames.addFirst(frame.state);
      return frames.stream()
          .map(s -> dictionary.computeIfAbsent(s, ignored -> dictionary.size()))
          .toList();
    }
  }

  /** 같은 계산 상태에 도달한 질량과 예시다. exactItem은 다른 실제 더미를 그 예시로 대신한 적이 없는지 나타낸다. */
  private record Mass(RevealTierMass weight, Witness witness, boolean exactItem) {}

  /** 첫 카오스에서 지울 옵션 수와 다음 에센스로 교체할 칸의 역할까지 같을 때만 상태를 합친다. */
  private record StateKey(
      ItemState item,
      int disposableCount,
      EssenceSlot essenceSlot,
      Set<String> revealToRestore,
      String finalRevealTier) {
    /** 확정된 마지막 공개만 별도의 상태 키를 쓴다. 그 외 이력은 실제 상태와 기존 등가성 기준을 유지한다. */
    StateKey(ItemState item, int disposableCount, EssenceSlot slot, Set<String> reserved) {
      this(item, disposableCount, slot, reserved, null);
    }

    StateKey(ItemState item, int disposableCount) {
      this(item, disposableCount, null, Set.of());
    }

    StateKey(ItemState item, int disposableCount, EssenceSlot slot) {
      this(item, disposableCount, slot, Set.of());
    }
  }

  /** 엑잘에서 붙은 비목표, 교체할 목표 적중, 보유하기로 한 목표 적중을 구분한다. */
  private enum EssenceFiller {
    NON_GOAL,
    PROTECTIVE_DONOR,
    SACRIFICED_HIT,
    RETAINED_HIT
  }

  /** 에센스로 엑잘 더미를 제거하는 실제 분기다. 쪽·고정 결과 ID·제거 확률의 분모가 같아야 공유한다. */
  private record Sacrifice(
      AffixType side, String target, long denominator, int removableOldSlots) {}

  /** modifierId가 없으면 더미 제거 분포가 검증된 그룹이다. exactBeforeExalt는 제거 후 원래 실물을 유일하게 복원하는지 나타낸다. */
  private record EssenceSlot(
      String modifierId,
      Set<Move> replacements,
      EssenceFiller filler,
      Map<Move, Sacrifice> sacrifices,
      boolean exactBeforeExalt) {
    /** 개별 엑잘 결과는 이번에 붙은 실제 옵션을 보관한다. */
    EssenceSlot(String modifierId, Set<Move> replacements, EssenceFiller filler) {
      this(modifierId, replacements, filler, Map.of(), false);
    }

    /** 그룹의 대표 경로에서는 실제 엑잘 전후의 차이가 후속 에센스로 제거할 옵션이다. */
    EssenceSlot forWitness(Witness witness) {
      if (modifierId != null) return this;
      var before = witness.parent.state().explicits();
      var added =
          witness.state().explicits().stream()
              .filter(mod -> !before.contains(mod))
              .findFirst()
              .orElseThrow();
      return new EssenceSlot(
          added.modifierId(), replacements, filler, sacrifices, exactBeforeExalt);
    }

    /** 더미로 준비한 이력에서는 해당 옵션을 보유 목표로 기록하지 않는다. */
    boolean disposable() {
      return filler != EssenceFiller.RETAINED_HIT;
    }
  }

  /** 같은 경로의 서로 다른 실제 아이템별 질량과, 그 경로에 빠진 분기가 있는지를 보존한다. */
  private static final class Distribution {
    final Map<StateKey, Mass> masses = new LinkedHashMap<>();
    boolean complete = true;
    // 검증에는 원래 질량을 유지하고, 표시 확률에서만 미적중 준비 사건에 조건을 건다.
    Fraction preparationFactor = Fraction.ONE;
    // rawCap은 이 관측 경로에 올 수 있는 무조건부 최대 질량, displayedCap은 준비를 조건화한 이전 단계의 상한이다.
    Fraction rawCap = Fraction.ONE;
    Fraction displayedCap = Fraction.ONE;
    Fraction factorLow = Fraction.ONE;
    Fraction factorHigh = Fraction.ONE;
    RecipeProbabilityRange parentLiveBounds;
    Fraction parentDisplayedCap;
    Fraction parentLiveMass;
    // 분열 준비 수치를 맞춘 분포는 다음 행동으로 분열만 허용한다.
    boolean awaitingFracture;
    // 분열 추천 비교에서만 준비 디바인의 반복 한도와 마지막 디바인의 소모량 효과를 제거한다.
    Fraction preparationDivineSuccess = Fraction.ONE;
    Fraction possibleDivineMass;
    Double divineUses;
    Double divineWithinLimit;
    final PreparationMass incoming;

    /** incoming은 같은 행동에 속한 모든 관측 분기가 공유한다. 시작 분포에는 이전 행동이 없다. */
    Distribution(PreparationMass incoming) {
      this.incoming = incoming;
    }

    /** 미확정 질량은 null로 유지한다. 서로 배타적인 같은 상태 결과만 합친다. */
    void add(ItemState item, RevealTierMass weight, Witness parent, RecipeStateGroups groups) {
      add(item, weight, parent, new StateKey(groups.key(item), 0), false, false, true);
    }

    /** 동일한 실제 경로가 준비 적중과 직접 획득 둘 다 가능하면 직접 획득 예시를 우선한다. */
    void add(
        ItemState item,
        RevealTierMass weight,
        Witness parent,
        StateKey stateKey,
        boolean luckyHit,
        boolean chaosDummy,
        boolean exactItem) {
      boolean lucky = luckyHit || (parent != null && parent.lucky);
      masses.compute(
          stateKey,
          (key, existing) -> {
            if (existing == null)
              return new Mass(
                  weight, new Witness(item, parent, lucky, luckyHit, chaosDummy), exactItem);
            var example =
                existing.witness.lucky && !lucky
                    ? new Witness(item, parent, false, false, chaosDummy)
                    : existing.witness;
            return new Mass(
                existing.weight.plus(weight),
                example,
                existing.exactItem && exactItem && existing.witness.state.equals(item));
          });
    }

    /** 같은 관측 단계에 들어오는 모든 아이템의 원래 확률 질량이다. */
    RevealTierMass totalWeight() {
      var total = RevealTierMass.known(Fraction.ZERO);
      for (var mass : masses.values()) total = total.plus(mass.weight);
      return total;
    }
  }

  /** 훼손에서는 목표 번호마다 독립적으로 선택할 수 있다. 일반 추첨은 한 행동의 모든 목표가 같은 분모를 사용한다. */
  private record Trial(Move move, int target) {}

  /** 같은 행동이 가능한 질량과, 그중 목표 없이 승급하거나 임시 칸을 채운 모든 결과의 질량이다. */
  private static final class PreparationMass {
    // covered는 완전한 부모의 질량과 일부만 열거한 부모의 확인된 결과 질량이다.
    RevealTierMass covered = RevealTierMass.known(Fraction.ZERO);
    RevealTierMass firstCovered = RevealTierMass.known(Fraction.ZERO);
    final Map<Step, RevealTierMass> firstWeights = new HashMap<>();
    // 지정한 목표에 적중한 전체 질량이다. 같은 티어가 다른 목표를 동시에 달성한 경우도 한 번만 더한다.
    RevealTierMass repeatHits = RevealTierMass.known(Fraction.ZERO);
    RevealTierMass missedProof = RevealTierMass.known(Fraction.ZERO);
    RevealTierMass essenceFillerMass = RevealTierMass.known(Fraction.ZERO);
    Fraction eligible = Fraction.ZERO;
    // 첫 시도 확률은 실제 시작 분포를 따르고 비용 기준이 되는 목표 티어는 별도로 보존한다.
    final Set<String> chaosTargetTiers = new HashSet<>();
    boolean firstKnown = true;
    boolean dummy;
    final Set<String> fillMaterials = new HashSet<>();
    boolean complete = true;
  }

  /** 같은 카드 안에서 완전히 열거한 무징조 신성한 오브 결과를 공유한다. 저장 한도는 결과 상태 수로 센다. */
  private static final int MAX_CACHED_DIVINE_OUTCOMES = 512;

  private final Map<ItemState, Law> divineRolls = new HashMap<>();
  private int cachedDivineOutcomes;

  /** 이 카드에서 마지막 디바인으로 성공·실패한 실제 예시와 합산 확률을 재사용한다. */
  private final Map<ItemState, Law> terminalDivineRolls = new HashMap<>();

  private int cachedTerminalOutcomes;

  /** 관측 이력은 달라도 같은 아이템에 같은 행동을 적용하면 완전한 작업대 분포를 재사용한다. */
  private record RollRequest(
      ItemState item,
      String action,
      Set<WorkbenchOmen> omens,
      Set<String> interested,
      boolean includeMisses,
      boolean foldRegal,
      boolean foldFill,
      boolean terminalFill,
      boolean exaltFinish) {}

  private final LinkedHashMap<RollRequest, Law> transitionCache =
      new LinkedHashMap<>(128, .75f, true);

  /** 요청별 LRU는 실제로 보관하는 작업대 결과 수로 제한한다. 큰 엑잘 분포가 작은 교체 분포에 밀리지 않게 한다. */
  private final LinkedHashMap<RollRequest, Law> exaltCache = new LinkedHashMap<>(128, .75f, true);

  private int cachedExaltOutcomes;
  private int cachedWork;

  /** 탐색 예산에는 새로 열거한 결과 또는 한 번의 조회를 반영한다. 경로별 확률과 보존 판정은 매번 다시 적용한다. */
  private Law cachedSuccessors(
      ItemState item,
      String action,
      Set<WorkbenchOmen> omens,
      Set<String> interested,
      boolean includeMisses,
      boolean foldRegal,
      boolean foldFill,
      boolean terminalFill) {
    return cachedSuccessors(
        item, action, omens, interested, includeMisses, foldRegal, foldFill, terminalFill, false);
  }

  private Law cachedSuccessors(
      ItemState item,
      String action,
      Set<WorkbenchOmen> omens,
      Set<String> interested,
      boolean includeMisses,
      boolean foldRegal,
      boolean foldFill,
      boolean terminalFill,
      boolean exaltFinish) {
    var key =
        new RollRequest(
            item,
            action,
            omens,
            interested,
            includeMisses,
            foldRegal,
            foldFill,
            terminalFill,
            exaltFinish);
    boolean exalt =
        RecipeMoves.baseMove(new Move(action, omens, null))
            .action()
            .equals(WorkbenchCurrency.EXALTED.name());
    var cache = exalt ? exaltCache : transitionCache;
    var law = cache.get(key);
    if (law != null) {
      remaining--;
      return law;
    }
    law =
        terminalFill
            ? transitions.finishingFill(
                item, WorkbenchCurrency.valueOf(action), omens, interested, remaining, stateGroups)
            : (exaltFinish ? finishTransitions : transitions)
                .successors(
                    item,
                    action,
                    omens,
                    interested,
                    remaining,
                    includeMisses,
                    foldRegal
                        ? stateGroups.finishingDummies()
                        : foldFill ? stateGroups.fillDummies() : Map.of());
    int work = Math.max(1, law.outcomes().size());
    remaining -= work;
    if (law.complete() && work > 1 && work <= (foldFill ? 24000 : 256)) {
      int retained = exalt ? cachedExaltOutcomes : cachedWork;
      int maximum = exalt ? 24000 : 4096;
      while (retained + work > maximum)
        retained -= cache.pollFirstEntry().getValue().outcomes().size();
      cache.put(key, law);
      if (exalt) cachedExaltOutcomes = retained + work;
      else cachedWork = retained + work;
    }
    return law;
  }

  private final RecipeTransitions transitions;
  private final RecipeTransitions finishTransitions;
  private final RecipeMoves moves;
  private final RecipeStateGroups stateGroups;
  private final WorkbenchSimulator simulator;
  private final ItemStateValidator slots;
  private final RouteCards.Card card;
  private final Predicate<ItemState> baseGoal;
  private final Predicate<ItemState> matchesGoal;
  private final Predicate<ItemState> heldValuesMatch;
  private final boolean presenceOnly;
  private final Integer minimumQuality;

  /** 최대 품질 접두 자체가 목표가 아니면 품질 작업을 끝낸 뒤 그 접두까지 제거한다. */
  private final boolean temporaryQualityCap;

  /** 지정 기폭제는 작업대의 실제 종류·품질을 바꾸고, 미지정 작업은 경로의 달성 단계로만 기록한다. */
  private final WorkbenchCurrency qualityCatalyst;

  private final Set<String> targets = new TreeSet<>();
  private final Set<String> lowIds;

  /** 카드에서 실제로 사용할 수 있는 뼈 식별자다. */
  private final Set<String> boneIds = new HashSet<>();

  /** 같은 카드 안에서 이미 구한 목표 번호별 빈도와 장착 후 추첨 풀을 열어 주는 증강물이다. */
  private final Map<Integer, RouteCards.Frequency> priorities = new HashMap<>();

  private final Map<Integer, Set<String>> augmentIds = new HashMap<>();
  private final Map<Integer, Set<String>> allowed = new TreeMap<>();
  private final int cardIndex;

  /** 디바인 반복 한도만 제거한 완주 확률이다. 실제 경로의 확률과 비용은 별도로 유지한다. */
  private final Map<Route, Chance> withoutDivineLimit = new IdentityHashMap<>();

  private final List<Route> routes = new ArrayList<>();

  private final Map<ItemState, Integer> stateIndices;
  private final List<Step> fixedSteps;

  /** 고정 재생에서 획득 관측 대신 화폐 배열을 그대로 실행할 마무리 경계다. */
  private Integer fixedExaltFinishFrom;

  private final String requestedFracture;

  /** 첫 카오스 방식을 선택한 탐색만 희귀 한 옵션 준비를 수행한다. */
  private final boolean seekFirstChaos;

  /** 목표 외 일반 옵션의 계열에 관계없이 같은 L 목표들을 첫 카오스로 노리는 카드다. */
  private final boolean sameFirstChaosTargets;

  /** 단일 기본 추첨 목표에만 의존하는 첫 카오스는 직전 희생물의 종류가 목표 선택을 바꾸지 않는다. */
  private final boolean singleBaseChaos;

  /** 하나의 요청 안에서 모든 카드와 고정 재생 분기가 공유하는 1회 옵션 분류 예산이다. */
  private static final class OmenBudget {
    int left;

    OmenBudget(int total) {
      left = total;
    }
  }

  /** 이 단계에 도달해 선택한 절사 조합을 시도할 수 있던 한 실제 부모 상태다. */
  private record OmenParent(
      Mass prior, Map<Integer, String> held, Set<String> protectedIds, List<Choice> intents) {}

  private final OmenBudget omenBudget;
  private int remaining;

  /** 현재 경로를 전개하는 동안 다른 대기열에 남겨 둔 작업량. */
  private boolean complete = true;

  // A missing continuation after a fracture cannot increase the best no-fracture baseline.
  private boolean ordinaryComplete = true;
  private boolean afterFracture;

  private void markIncomplete() {
    complete = false;
    if (!afterFracture) ordinaryComplete = false;
  }

  /** 분열 대상을 확정할 수 없던 결정점 중 가장 큰 도달 상한이다. 단일 더미의 예시 질량으로 축소하지 않는다. */
  private Fraction omittedFractureUpper = Fraction.ZERO;

  /** 같은 카드·탐색 모드에서 검증된 한 무분열 제작법의 완주 하한이다. 대체 경로들은 합산하지 않는다. */
  private Fraction ordinaryLower = Fraction.ZERO;

  private long nextSequence;

  /** simulator·card·matchesGoal을 같은 시작 상태에 적용하고 outcomeBudget만큼 결과를 열거한다. */
  private RecipeRoutePlanner(
      WorkbenchSimulator simulator,
      int cardIndex,
      RouteCards.Card card,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      WorkbenchCurrency qualityCatalyst,
      Map<ItemState, Integer> stateIndices,
      List<Step> fixedSteps,
      boolean seekFirstChaos,
      Set<String> numericSourceStatIds,
      OmenBudget omenBudget,
      SearchTrace trace,
      Predicate<ItemState> heldValuesMatch,
      String requestedFracture) {
    this.heldValuesMatch = heldValuesMatch;
    this.requestedFracture = requestedFracture;
    this.trace = trace;
    this.omenBudget = omenBudget;
    this.seekFirstChaos = seekFirstChaos;
    this.stateIndices = stateIndices;
    this.fixedSteps = fixedSteps;
    this.presenceOnly = presenceOnly;
    this.minimumQuality = minimumQuality;
    temporaryQualityCap = card.temporaryQualityCap(minimumQuality);
    this.qualityCatalyst = qualityCatalyst;
    this.simulator = simulator;
    slots = new ItemStateValidator(simulator.catalog());
    transitions =
        new RecipeTransitions(simulator, presenceOnly, numericSourceStatIds, card.options());
    finishTransitions = new RecipeTransitions(simulator, presenceOnly, numericSourceStatIds);
    moves = new RecipeMoves(simulator, fixedSteps != null);
    this.card = card;
    this.cardIndex = cardIndex;
    baseGoal = matchesGoal;
    this.matchesGoal =
        requestedFracture == null
            ? baseGoal
            : item -> baseGoal.test(item) && hasFracture(item, requestedFracture);
    remaining = outcomeBudget;
    lowIds = card.protectedTiers();
    for (var opt : card.options()) {
      allowed.put(opt.number(), opt.tiers().keySet());
      var augments = new HashSet<String>();
      for (var sources : opt.tiers().values())
        for (var source : sources) {
          if (source.reveal()) boneIds.add(source.id());
          if (source.label().equals("A")) augments.add(source.id());
          if (source.frequency() != null)
            priorities.merge(
                opt.number(), source.frequency(), (a, b) -> a.compareTo(b) < 0 ? a : b);
        }
      if (!augments.isEmpty()) augmentIds.put(opt.number(), augments);
      targets.addAll(opt.tiers().keySet());
    }
    singleBaseChaos =
        seekFirstChaos
            && minimumQuality == null
            && card.options().size() == 1
            && card.options().getFirst().tiers().values().stream()
                .flatMap(List::stream)
                .allMatch(
                    source ->
                        source.label().equals("B") || source.label().equals("E") || source.reveal())
            && card.options().getFirst().tiers().values().stream()
                .flatMap(List::stream)
                .anyMatch(source -> source.label().equals("B"));
    sameFirstChaosTargets =
        seekFirstChaos
            && augmentIds.isEmpty()
            && !lowIds.isEmpty()
            && card.options().stream()
                .filter(o -> priorities.get(o.number()) == RouteCards.Frequency.L)
                .allMatch(RecipeRoutePlanner::requiresLow);
    stateGroups =
        new RecipeStateGroups(
            simulator.catalog(),
            card,
            targets,
            presenceOnly,
            numericSourceStatIds,
            temporaryQualityCap);
  }

  /** 모든 카드에 계산 기회를 나누고 완주 질량을 큰 순으로, 미확정 확률은 뒤에 둔다. */
  public static Result calculate(
      WorkbenchSimulator simulator,
      ItemState start,
      List<RouteCards.Card> cards,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget) {
    return calculate(simulator, start, cards, matchesGoal, outcomeBudget, false, null);
  }

  /** 원래 목표의 수치 관여 여부와 요구 품질을 사용해 동등한 수치 결과만 함께 센다. */
  public static Result calculate(
      WorkbenchSimulator simulator,
      ItemState start,
      List<RouteCards.Card> cards,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality) {
    return calculate(
        simulator, start, cards, matchesGoal, outcomeBudget, presenceOnly, minimumQuality, null);
  }

  /** 활성 수치 목표의 원본 stat을 전달할 수 있으면 다른 더미 옵션의 굴림을 합산한다. */
  public static Result calculate(
      WorkbenchSimulator simulator,
      ItemState start,
      List<RouteCards.Card> cards,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      Set<String> numericSourceStatIds) {
    return calculate(
        simulator,
        start,
        cards,
        matchesGoal,
        outcomeBudget,
        presenceOnly,
        minimumQuality,
        numericSourceStatIds,
        null);
  }

  /** 선택된 기폭제 또는 임의의 품질 40 작업을 같은 제작 경로에서 확인한다. */
  public static Result calculate(
      WorkbenchSimulator simulator,
      ItemState start,
      List<RouteCards.Card> cards,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      Set<String> numericSourceStatIds,
      WorkbenchCurrency qualityCatalyst) {
    return calculate(
        simulator,
        start,
        cards,
        matchesGoal,
        outcomeBudget,
        presenceOnly,
        minimumQuality,
        numericSourceStatIds,
        qualityCatalyst,
        null,
        null);
  }

  /** 보유 중인 목표 행의 수치를 함께 검사하여 분열 전 디바인 경로를 평가한다. */
  static Result calculate(
      WorkbenchSimulator simulator,
      ItemState start,
      List<RouteCards.Card> cards,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      Set<String> numericSourceStatIds,
      WorkbenchCurrency qualityCatalyst,
      Predicate<ItemState> heldValuesMatch,
      String requestedFracture) {
    var trace = new SearchTrace();
    if (outcomeBudget < 1)
      throw new IllegalArgumentException("Positive route outcome budget required");
    if (matchesGoal.test(start)
        && (requestedFracture == null || hasFracture(start, requestedFracture))
        && (!Objects.equals(minimumQuality, 40) || qualityHeld(start, qualityCatalyst))) {
      var ids =
          start.explicits().stream()
              .map(m -> m.modifierId())
              .collect(java.util.stream.Collectors.toSet());
      for (int i = 0; i < cards.size(); i++)
        if ((!cards.get(i).temporaryQualityCap(minimumQuality)
                || !ids.contains(QualityLimitRules.BREACH_ID))
            && cards.get(i).options().stream()
                .allMatch(o -> !Collections.disjoint(ids, o.tiers().keySet())))
          return new Result(
              List.of(new Route(i, List.of(), List.of(), 1.0, List.of())), true, List.of(), trace);
    }
    var routes = new ArrayList<Route>();
    var withoutDivineLimit = new IdentityHashMap<Route, Chance>();
    var stateIndices = new LinkedHashMap<ItemState, Integer>();
    boolean complete = true;
    boolean omittedAlternatives = false;
    boolean comparisonComplete = true;
    int budget = outcomeBudget;
    var omenBudget = new OmenBudget(outcomeBudget);
    for (int i = 0; i < cards.size(); i++) {
      int share = budget / (cards.size() - i);
      var card = cards.get(i);
      if (requestedFracture != null
          && card.options().stream()
              .noneMatch(option -> option.tiers().containsKey(requestedFracture))) continue;
      boolean canRepeat = requestedFracture == null && canSeekChaos(card, start);
      boolean chaosFirst = canRepeat && prefersFirstChaos(simulator, card, start);
      var modes = chaosFirst ? List.of(true) : canRepeat ? List.of(false, true) : List.of(false);
      int reserve = modes.size() == 2 ? share / 3 : 0;
      for (boolean repeat : modes) {
        int allocation = repeat ? share : share - reserve;
        var search =
            new RecipeRoutePlanner(
                simulator,
                i,
                card,
                matchesGoal,
                allocation,
                presenceOnly,
                minimumQuality,
                qualityCatalyst,
                stateIndices,
                null,
                repeat,
                numericSourceStatIds,
                omenBudget,
                trace,
                heldValuesMatch,
                requestedFracture);
        var root = new Distribution(null);
        root.add(start, RevealTierMass.known(Fraction.ONE), null, search.stateGroups);
        search.explore(List.of(), root);
        routes.addAll(search.routes);
        withoutDivineLimit.putAll(search.withoutDivineLimit);
        complete &= search.complete;
        comparisonComplete &= search.ordinaryComplete;
        // 분열의 모든 결과가 완주해도 그 결정을 내리는 이력에 먼저 도달해야 한다.
        omittedAlternatives |=
            RecipeProbabilityRange.compare(search.omittedFractureUpper, search.ordinaryLower) > 0;
        int used = allocation - search.remaining;
        budget -= used;
        share -= used;
      }
    }
    var states = List.copyOf(stateIndices.keySet());
    var selectedRoutes =
        requestedFracture == null
            ? FractureStrategies.recommend(
                start,
                ExaltedDonors.prefer(simulator.catalog(), start, states, routes),
                states,
                comparisonComplete,
                withoutDivineLimit)
            : routes;
    if (routes.size() != selectedRoutes.size()) {
      // 추천에서 제외된 분기의 예시 프레임은 전송하지 않는다.
      var indices = new LinkedHashMap<Integer, Integer>();
      routes = new ArrayList<>(selectedRoutes.stream().map(r -> r.remapStates(indices)).toList());
      states = indices.keySet().stream().map(states::get).toList();
    } else routes = new ArrayList<>(selectedRoutes);
    routes.sort(
        Comparator.comparing(Route::probability, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(
                (Route r) -> r.probabilityBounds() == null ? 0 : r.probabilityBounds().lower(),
                Comparator.reverseOrder())
            .thenComparingInt(r -> r.steps().size())
            .thenComparingInt(Route::cardIndex)
            .thenComparingInt(Route::earlyExaltWork)
            .thenComparing(r -> r.steps().toString()));
    return new Result(List.copyOf(routes), complete && !omittedAlternatives, states, trace);
  }

  /** 분열만 유지한 희귀 풀에서 첫 L 후보 중 하나라도 실제로 뽑을 수 있으면 카오스 준비와 그 우연 적중부터 계산한다. */
  private static boolean prefersFirstChaos(
      WorkbenchSimulator simulator, RouteCards.Card card, ItemState start) {
    if (!start.desecrated().isEmpty()) return false;
    var held = start.explicits().stream().map(m -> m.modifierId()).toList();
    if (canFinishLastTwoSlots(simulator, card, start, held)) return false;
    // 이미 지킬 목표가 붙은 5칸 보드는 강제로 네 옵션을 지우지 않고 남은 훼손 슬롯을 쓸 수 있다.
    if (start.explicitSlotCount() >= 5
        && start.explicits().stream()
            .anyMatch(
                m ->
                    !m.fractured()
                        && card.options().stream()
                            .anyMatch(o -> o.tiers().containsKey(m.modifierId())))) return false;
    var missing =
        card.options().stream()
            .filter(o -> Collections.disjoint(o.tiers().keySet(), held))
            .filter(RecipeRoutePlanner::requiresLow)
            .toList();
    if (missing.isEmpty()) return false;
    var empty =
        RecipeStateGroups.withAffixes(
            start,
            ItemState.Rarity.RARE,
            start.explicits().stream().filter(m -> m.fractured()).toList());
    if (hasLowInPool(simulator, empty, missing)) return true;
    // 장착 전 닫혀 있던 A 풀도 실제로 열 수 있는 홈과 증강물에 대해서만 시작 카오스를 선택한다.
    var augments = new LinkedHashSet<String>();
    for (var option : missing)
      for (var sources : option.tiers().values())
        for (var source : sources) if (source.label().equals("A")) augments.add(source.id());
    if (augments.isEmpty()) return false;
    var transitions = new RecipeTransitions(simulator, true);
    var contexts = new ArrayList<ItemState>();
    contexts.add(empty);
    transitions
        .successors(empty, WorkbenchCurrency.ARTIFICER.name(), Set.of(), Set.of(), 1, false)
        .outcomes()
        .forEach(o -> contexts.add(o.state()));
    for (var context : contexts) {
      int sockets = context.augmentSockets() == null ? 0 : context.augmentSockets();
      for (String augment : augments)
        for (int i = 0; i < sockets; i++)
          if (transitions
              .successors(context, augment + "@" + i, Set.of(), Set.of(), 1, false)
              .outcomes()
              .stream()
              .anyMatch(o -> hasLowInPool(simulator, o.state(), missing))) return true;
    }
    return false;
  }

  /** 양쪽 마지막 칸을 직접 채울 수 있으면 첫 카오스를 강제하지 않는다. */
  private static boolean canFinishLastTwoSlots(
      WorkbenchSimulator simulator, RouteCards.Card card, ItemState start, List<String> held) {
    if (start.rarity() != ItemState.Rarity.RARE || start.explicits().size() != 4) return false;
    var workbench = simulator.forItem(start);
    var space = new ItemStateValidator(workbench.catalog()).slots(start);
    if (space.remainingPrefixes() != 1 || space.remainingSuffixes() != 1) return false;
    var remaining =
        card.options().stream()
            .filter(option -> Collections.disjoint(option.tiers().keySet(), held))
            .toList();
    if (remaining.size() != 2) return false;
    var moves = new RecipeMoves(simulator);
    var sides = new ArrayList<Set<AffixType>>();
    for (var option : remaining) {
      var draw = moves.exaltFinishDraw(start, option);
      if (draw == null) return false;
      var pool = workbench.pool(start, WorkbenchCurrency.valueOf(draw.action()), null);
      sides.add(
          pool.stream()
              .filter(tier -> option.tiers().containsKey(tier.id()))
              .map(ModifierDefinition::affixType)
              .collect(java.util.stream.Collectors.toSet()));
    }
    return sides.getFirst().stream()
        .anyMatch(side -> sides.getLast().stream().anyMatch(other -> other != side));
  }

  /** 허용 티어마다 L 추첨 출처가 있을 때 첫 희소 목표로 노린다. */
  private static boolean requiresLow(RouteCards.Option option) {
    return !option.tiers().isEmpty()
        && option.tiers().values().stream()
            .allMatch(
                sources -> sources.stream().anyMatch(s -> s.frequency() == RouteCards.Frequency.L));
  }

  /** 교체 가능한 한 옵션을 제거한 뒤의 실제 추첨 풀에 첫 L 중 하나라도 있는지 판정한다. */
  private static boolean hasLowInPool(
      WorkbenchSimulator simulator, ItemState empty, List<RouteCards.Option> missing) {
    var pool = simulator.forItem(empty).recipePlan(empty, WorkbenchCurrency.EXALTED, Set.of());
    return pool.branches().stream()
        .flatMap(b -> b.candidates().stream())
        .anyMatch(m -> missing.stream().anyMatch(o -> o.tiers().containsKey(m.id())));
  }

  /** 시작부터 지켜야 하는 비분열 L이 없고 새로 뽑을 일반·증강 목표가 있을 때에만 한 옵션 카오스를 준비한다. */
  private static boolean canSeekChaos(RouteCards.Card card, ItemState start) {
    var held =
        start.explicits().stream()
            .map(m -> m.modifierId())
            .collect(java.util.stream.Collectors.toSet());
    var mutable =
        start.explicits().stream()
            .filter(m -> !m.fractured())
            .map(m -> m.modifierId())
            .collect(java.util.stream.Collectors.toSet());
    // 직접 선택한 최대 품질 접두는 교체할 한 옵션으로 소비할 수 없다. 분열된 접두는 반복 중에도 유지된다.
    if (mutable.contains(QualityLimitRules.BREACH_ID) && card.requiresQualityCap()) return false;
    boolean missing = false;
    for (var option : card.options()) {
      if (option.tiers().entrySet().stream()
          .anyMatch(
              t ->
                  mutable.contains(t.getKey())
                      && t.getValue().stream()
                          .anyMatch(s -> s.frequency() == RouteCards.Frequency.L))) return false;
      if (Collections.disjoint(option.tiers().keySet(), held)
          && option.tiers().values().stream()
              .flatMap(List::stream)
              .anyMatch(s -> s.label().equals("B") || s.label().equals("A"))) missing = true;
    }
    return missing;
  }

  /** 한 카드에서 지정된 행동·징조·옵션 변화만 순서대로 재생한다. 완주 실패와 예산·미확정 법칙에 따른 미완료를 구분한다. */
  public static Result evaluateFixed(
      WorkbenchSimulator simulator,
      ItemState start,
      RouteCards.Card card,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      List<Step> selectedSteps) {
    return evaluateFixed(
        simulator,
        start,
        card,
        matchesGoal,
        outcomeBudget,
        presenceOnly,
        minimumQuality,
        selectedSteps,
        null);
  }

  /** 고정 재생도 같은 목표 행에서 요구하는 수치만 세어 탐색과 같은 질량을 계산한다. */
  public static Result evaluateFixed(
      WorkbenchSimulator simulator,
      ItemState start,
      RouteCards.Card card,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      List<Step> selectedSteps,
      Set<String> numericSourceStatIds) {
    return evaluateFixed(
        simulator,
        start,
        card,
        matchesGoal,
        outcomeBudget,
        presenceOnly,
        minimumQuality,
        selectedSteps,
        numericSourceStatIds,
        null);
  }

  /** 선택된 기폭제 또는 임의의 품질 40 작업을 같은 제작 경로에서 확인한다. */
  public static Result evaluateFixed(
      WorkbenchSimulator simulator,
      ItemState start,
      RouteCards.Card card,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      List<Step> selectedSteps,
      Set<String> numericSourceStatIds,
      WorkbenchCurrency qualityCatalyst) {
    return evaluateFixed(
        simulator,
        start,
        card,
        matchesGoal,
        outcomeBudget,
        presenceOnly,
        minimumQuality,
        selectedSteps,
        numericSourceStatIds,
        qualityCatalyst,
        null);
  }

  /** 보유 중인 목표 행의 수치를 함께 검사하여 분열 전 디바인 경로를 평가한다. */
  static Result evaluateFixed(
      WorkbenchSimulator simulator,
      ItemState start,
      RouteCards.Card card,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      List<Step> selectedSteps,
      Set<String> numericSourceStatIds,
      WorkbenchCurrency qualityCatalyst,
      Predicate<ItemState> heldValuesMatch) {
    return evaluateFixed(
        simulator,
        start,
        card,
        matchesGoal,
        outcomeBudget,
        presenceOnly,
        minimumQuality,
        selectedSteps,
        numericSourceStatIds,
        qualityCatalyst,
        heldValuesMatch,
        null);
  }

  /** 요청이 엑잘 마무리의 시작을 명시하면 같은 화폐 배열의 모든 관측을 다시 계산한다. */
  static Result evaluateFixed(
      WorkbenchSimulator simulator,
      ItemState start,
      RouteCards.Card card,
      Predicate<ItemState> matchesGoal,
      int outcomeBudget,
      boolean presenceOnly,
      Integer minimumQuality,
      List<Step> selectedSteps,
      Set<String> numericSourceStatIds,
      WorkbenchCurrency qualityCatalyst,
      Predicate<ItemState> heldValuesMatch,
      Integer exaltFinishFrom) {
    var trace = new SearchTrace();
    if (outcomeBudget < 1)
      throw new IllegalArgumentException("Positive route outcome budget required");
    if (selectedSteps.stream()
        .anyMatch(
            s ->
                RecipeMoves.baseMove(s.move()).action().equals(WorkbenchCurrency.CHAOS.name())
                    && !s.omens().isEmpty()
                    && s.repeatingChaos())) {
      return new Result(List.of(), true, List.of(), trace);
    }
    var states = new LinkedHashMap<ItemState, Integer>();
    boolean explicitRepeat = selectedSteps.stream().anyMatch(Step::repeatingChaos);
    if (explicitRepeat && !canSeekChaos(card, start))
      return new Result(List.of(), true, List.of(), trace);
    // The equipment quality cap rune and quality currencies leave the setup draw pool unchanged.
    var firstSetupStep =
        selectedSteps.stream()
            .dropWhile(
                step ->
                    switch (step.action()) {
                      case "ARMOURERS_SCRAP", "BLACKSMITHS_WHETSTONE", "ARCANISTS_ETCHER" -> true;
                      default ->
                          step.socketIndex() != null
                              && RecipeMoves.runeId(step.action()).equals("Legacy_of_Serles_Grit");
                    })
            .findFirst()
            .orElse(null);
    var firstMove = firstSetupStep == null ? null : RecipeMoves.baseMove(firstSetupStep.move());
    boolean mayHitDuringSetup =
        !explicitRepeat
            && canSeekChaos(card, start)
            && firstMove != null
            && OneOptionPreparation.choices(start, 0, simulator, Set.of()).stream()
                .anyMatch(c -> firstMove.equals(c.move()));
    // 일반 엑잘 준비와 완벽 엑잘 목표 적중이 같은 등급으로 재생될 수 있다. 실제 첫 화폐의 제작 의도를 먼저 검사한다.
    var modes = List.of(explicitRepeat);
    if (mayHitDuringSetup) {
      var origin =
          firstSetupStep.originalAction() == null
              ? firstSetupStep.action()
              : firstSetupStep.originalAction();
      boolean seekFirst =
          firstMove.action().equals(origin) && prefersFirstChaos(simulator, card, start);
      modes = List.of(seekFirst, !seekFirst);
    }
    var requestedFracture =
        selectedSteps.stream()
            .map(Step::fracturedModifierId)
            .filter(Objects::nonNull)
            .findFirst()
            .orElse(null);
    int available = outcomeBudget;
    var omenBudget = new OmenBudget(outcomeBudget);
    boolean verified = true;
    for (boolean seek : modes) {
      var planner =
          new RecipeRoutePlanner(
              simulator,
              0,
              card,
              matchesGoal,
              available,
              presenceOnly,
              minimumQuality,
              qualityCatalyst,
              states,
              List.copyOf(selectedSteps),
              seek,
              numericSourceStatIds,
              omenBudget,
              trace,
              heldValuesMatch,
              requestedFracture);
      planner.fixedExaltFinishFrom = exaltFinishFrom;
      var initial = new Distribution(null);
      initial.add(start, RevealTierMass.known(Fraction.ONE), null, planner.stateGroups);
      planner.explore(List.of(), initial);
      boolean fullyEvaluated =
          planner.complete && planner.omittedFractureUpper.equals(Fraction.ZERO);
      verified &= fullyEvaluated;
      if (!planner.routes.isEmpty())
        return new Result(
            List.copyOf(planner.routes), fullyEvaluated, List.copyOf(states.keySet()), trace);
      available = planner.remaining;
    }
    return new Result(List.of(), verified, List.of(), trace);
  }

  /**
   * Conditional search starts at the actual observation. Its history still carries quality work,
   * previous bone reservations and the rule against repeating an unchanged preparation.
   */
  record RecoveryRequest(
      Predicate<ItemState> matches,
      boolean presenceOnly,
      Integer quality,
      Set<String> numeric,
      WorkbenchCurrency catalyst,
      Predicate<ItemState> heldValuesMatch,
      String requestedFracture) {
    /** 우연한 적중은 품질 작업, 분열, 카드와 공개 조건이 모두 끝났을 때만 완주다. */
    boolean completes(
        ItemState item, RouteCards.Card card, WorkbenchSimulator simulator, List<Step> path) {
      if (!matches.test(item)
          || requestedFracture != null && !hasFracture(item, requestedFracture)
          || !qualityComplete(
              item, card, quality, catalyst, abstractQualityDone(quality, catalyst, path)))
        return false;
      var catalog = simulator.forItem(item).catalog();
      if (!card.options().stream()
          .allMatch(
              option ->
                  item.explicits().stream()
                      .anyMatch(
                          mod ->
                              option.tiers().containsKey(mod.modifierId())
                                  && (card.layout() == null
                                      || card.layout().allows(item, catalog, mod))))) return false;
      if (item.desecrated().stream().noneMatch(slot -> slot.modifierId() == null)) return true;
      var boneActions =
          card.options().stream()
              .flatMap(option -> option.tiers().values().stream().flatMap(List::stream))
              .filter(RouteCards.Source::reveal)
              .map(RouteCards.Source::id)
              .collect(java.util.stream.Collectors.toSet());
      return path.stream().noneMatch(step -> boneActions.contains(step.action()));
    }
  }

  /** 기폭제 종류를 지정하지 않은 품질 작업은 경로의 확정 단계로 표시할 수 있다. */
  private static boolean abstractQualityDone(
      Integer quality, WorkbenchCurrency catalyst, List<Step> path) {
    return Objects.equals(quality, 40)
        && catalyst == null
        && path.stream().anyMatch(step -> step.action().equals(RecipeMoves.QUALITY_WORK));
  }

  /** 실제 품질과 임시 상한 정리가 모두 끝나야 카드가 완주된다. */
  private static boolean qualityComplete(
      ItemState item,
      RouteCards.Card card,
      Integer quality,
      WorkbenchCurrency catalyst,
      boolean abstractQualityDone) {
    return !Objects.equals(quality, 40)
        || (abstractQualityDone || qualityHeld(item, catalyst))
            && (!card.temporaryQualityCap(quality) || !QualityLimitRules.hasBreach(item));
  }

  record RecoveryResult(Route route, int used, boolean limited) {}

  static RecoveryResult resumeExalt(
      WorkbenchSimulator simulator,
      RouteCards.Card card,
      int cardIndex,
      RecoveryRequest request,
      List<Step> prefix,
      List<ItemState> frames,
      String addedId,
      RecipeBranchExamples.Policy policy,
      int budget,
      Map<ItemState, Integer> stateIndices) {
    boolean consume = policy == RecipeBranchExamples.Policy.CONSUME;
    Predicate<ItemState> goal =
        consume
            ? request
                .matches()
                .and(
                    item ->
                        item.explicits().stream().noneMatch(m -> m.modifierId().equals(addedId)))
            : request.matches();
    var planner =
        new RecipeRoutePlanner(
            simulator,
            cardIndex,
            card,
            goal,
            budget,
            request.presenceOnly(),
            request.quality(),
            request.catalyst(),
            stateIndices,
            null,
            false,
            request.numeric(),
            new OmenBudget(budget),
            new SearchTrace(),
            request.heldValuesMatch(),
            request.requestedFracture());
    planner.recovery = true;
    planner.recoveryDonors = new ExaltedDonors.Recovery(simulator.catalog(), prefix.size());
    if (policy == RecipeBranchExamples.Policy.KEEP) planner.keepForRecovery = addedId;
    if (consume) {
      planner.consumeForRecovery = addedId;
      planner.stateGroups.distinguish(addedId);
    }
    Witness parent = null;
    for (int i = 0; i < frames.size() - 1; i++)
      parent = new Witness(frames.get(i), parent, false, false, false);
    var item = frames.getLast();
    var initial = new Distribution(null);
    var reservation = planner.recoveryReservation(prefix, frames);
    initial.add(
        item,
        RevealTierMass.known(Fraction.ONE),
        parent,
        new StateKey(planner.stateGroups.key(item), 0, null, reservation),
        false,
        false,
        true);
    planner.explore(prefix, initial);
    int used = Math.max(1, budget - planner.remaining);
    if (planner.routes.isEmpty())
      return new RecoveryResult(
          null, used, planner.trace.budgetSkippedStates > 0 || planner.remaining == 0);
    var full = planner.routes.getFirst();
    var steps = List.copyOf(full.steps().subList(prefix.size(), full.steps().size()));
    var suffix =
        new Route(
            cardIndex,
            steps.stream().flatMap(s -> s.acquired().stream()).toList(),
            steps,
            full.probability(),
            List.copyOf(full.stateIndices().subList(prefix.size(), full.stateIndices().size())),
            full.probabilityBounds(),
            full.lucky());
    return new RecoveryResult(suffix, used, false);
  }

  /** A replayed Exalt miss still owes the same reveal if an earlier essence consumed its slot. */
  private Set<String> recoveryReservation(List<Step> prefix, List<ItemState> frames) {
    Set<String> reserved = Set.of();
    for (int i = 1; i < prefix.size(); i++) {
      var step = prefix.get(i);
      if (step.action().equals("REVEAL")) {
        reserved = Set.of();
        continue;
      }
      if (!reserved.isEmpty()
          || !prefix.get(i - 1).dummy()
          || !RecipeMoves.baseMove(prefix.get(i - 1).move()).action().equals("EXALTED")
          || !Step.replacementEssence(step.action())
          || !step.consumedDesecratedSlot() && step.lost().isEmpty()) continue;
      var beforeExalt = frames.get(i - 1);
      var afterExalt = frames.get(i);
      var afterEssence = frames.get(i + 1);
      boolean survivingDummy =
          afterExalt.explicits().stream()
              .anyMatch(
                  mod ->
                      !beforeExalt.explicits().contains(mod)
                          && afterEssence.explicits().contains(mod));
      if (survivingDummy)
        reserved = moves.reservedHiddenTiers(beforeExalt, card, held(beforeExalt));
    }
    return reserved;
  }

  private boolean recovery;
  private ExaltedDonors.Recovery recoveryDonors;
  private String keepForRecovery;
  private String consumeForRecovery;

  /** 확정 작업과 경쟁하는 목표 엑잘을 늦추고, 같은 우선순위에서는 진행도·단계 수·등록 순서를 따른다. */
  private record Pending(
      List<Step> path, Distribution current, int progress, long sequence, boolean deferredDraw) {
    Pending(List<Step> path, Distribution current, int progress, long sequence) {
      this(path, current, progress, sequence, false);
    }
  }

  private void explore(List<Step> initialPath, Distribution initial) {
    var order =
        Comparator.comparing(Pending::deferredDraw)
            .thenComparing(Comparator.comparingInt(Pending::progress).reversed())
            .thenComparingInt(p -> p.path().size())
            .thenComparingLong(Pending::sequence);
    var regular = new PriorityQueue<>(order);
    var doubleFills = new ArrayDeque<Pending>();
    regular.add(new Pending(initialPath, initial, 0, nextSequence++));
    while (!regular.isEmpty() || !doubleFills.isEmpty()) {
      boolean filling = regular.isEmpty();
      if (filling && remaining == 0) {
        complete = false;
        if (doubleFills.stream()
            .anyMatch(p -> p.path().stream().noneMatch(s -> s.fracturedModifierId() != null)))
          ordinaryComplete = false;
        trace.budgetSkippedStates += doubleFills.size();
        trace.allocationExhaustedStates += doubleFills.size();
        break;
      }
      var next = filling ? doubleFills.removeFirst() : regular.remove();
      var children = new ArrayDeque<Pending>();
      int routesBefore = routes.size();
      long choicesBefore = trace.evaluatedChoices;
      int skippedBefore = trace.budgetSkippedStates;
      trace.expandedPaths++;
      boolean postponed = expand(next.path(), next.current(), children, regular.size(), filling);
      if (postponed) doubleFills.addLast(next);
      trace.queuedPaths += children.size();
      if (!postponed && children.isEmpty() && routesBefore == routes.size()) {
        trace.deadEnds++;
        int depth = next.path().size();
        if (trace.deepestDeadEnd == null || depth > trace.deepestDeadEnd.depth()) {
          trace.deepestDeadEnd =
              new DeadEnd(
                  cardIndex,
                  seekFirstChaos,
                  depth,
                  next.path().stream().map(Step::action).toList(),
                  held(next.current().masses.values().iterator().next().witness.state()).size(),
                  trace.evaluatedChoices - choicesBefore,
                  trace.budgetSkippedStates - skippedBefore);
        }
      }
      // 같은 작업대 상태에서 확정 준비와 직접 추첨이 모두 검증되면 준비의 후속 상태를 먼저 탐색한다.
      // 엑잘 후보도 큐에 남겨 슬롯이나 가중치가 달라질 때의 역순을 독립적으로 검증한다.
      boolean hasGuaranteedWork =
          fixedSteps == null
              && children.size() > 1
              && children.stream().anyMatch(c -> c.path().getLast().guaranteedWork());
      for (var child : children) {
        if (hasGuaranteedWork
            && child.path().getLast().riskyTargetExalt()
            && child.current().incoming.fillMaterials.isEmpty())
          child =
              new Pending(child.path(), child.current(), child.progress(), child.sequence(), true);
        regular.add(child);
      }
      if (recovery && !routes.isEmpty() && !recoveryDonors.needsAlternative()) break;
    }
  }

  /** 목표를 획득하는 엑잘만 마무리 순서 제약에 포함한다. */
  private static boolean targetExalt(Choice choice) {
    return !choice.preparation() && RecipeMoves.baseMove(choice.move()).action().equals("EXALTED");
  }

  /** 같은 시작 제작 이력에서 확정한 화폐 배열과, 그 배열을 실행할 수 있는 실제 입력이다. */
  private record ExaltInput(Mass mass, Set<Integer> missing) {}

  /** 한 단계의 실제 상태, 지금까지의 질량과 대표 관측 기록이다. */
  private record ExaltFrame(Witness witness, RevealTierMass weight, List<Step> steps) {}

  /** 목표 적중 순열을 만들지 않고, 등급과 방향이 다른 화폐 배열만 만든다. */
  private Set<List<Move>> exaltFinishPlans(ItemState item, Map<Integer, Move> draws) {
    var space = slots.slots(item);
    var workbench = simulator.forItem(item);
    var greater = WorkbenchOmen.GREATER_EXALTATION;
    if (draws.size() == 2
        && item.explicits().size() == 4
        && space.remainingPrefixes() == 1
        && space.remainingSuffixes() == 1) {
      var currency =
          draws.values().stream().anyMatch(move -> move.action().equals("PERFECT_EXALTED"))
              ? WorkbenchCurrency.PERFECT_EXALTED
              : WorkbenchCurrency.EXALTED;
      var omens = Set.of(greater);
      if (workbench.exaltSequenceLength(item, currency, omens) == 2) {
        var pool = workbench.exaltSequencePool(item, item, currency, omens);
        var targets = new ArrayList<>(draws.keySet());
        for (var first : pool) {
          if (!allowed.get(targets.getFirst()).contains(first.id())) continue;
          if (pool.stream()
              .anyMatch(
                  second ->
                      second.affixType() != first.affixType()
                          && allowed.get(targets.getLast()).contains(second.id())
                          && Collections.disjoint(second.familyIds(), first.familyIds())))
            return Set.of(List.of(new Move(currency, greater)));
        }
      }
    }

    var order =
        Comparator.<Move, Boolean>comparing(move -> !move.action().equals("PERFECT_EXALTED"))
            .thenComparing(move -> move.omens().isEmpty())
            .thenComparing(move -> move.omenIds().toString());
    Set<List<Move>> plans = new LinkedHashSet<>();
    plans.add(List.of());
    for (var draw : draws.entrySet()) {
      var options = new ArrayList<Move>();
      options.add(draw.getValue());
      var currency = WorkbenchCurrency.valueOf(draw.getValue().action());
      var pool = workbench.pool(item, currency, null);
      for (var omen :
          List.of(WorkbenchOmen.SINISTRAL_EXALTATION, WorkbenchOmen.DEXTRAL_EXALTATION)) {
        if (pool.stream()
                .anyMatch(
                    tier ->
                        tier.affixType() == omen.affix()
                            && allowed.get(draw.getKey()).contains(tier.id()))
            && pool.stream().anyMatch(tier -> tier.affixType() != omen.affix())
            && workbench.availability(item, currency, Set.of(omen)).available())
          options.add(new Move(currency, omen));
      }
      var next = new LinkedHashSet<List<Move>>();
      for (var prefix : plans) {
        for (var option : options) {
          var plan = new ArrayList<>(prefix);
          plan.add(option);
          plan.sort(order);
          next.add(List.copyOf(plan));
        }
      }
      plans = next;
    }
    return plans;
  }

  /** 고정한 엑잘 배열을 실제 상태별로 전개한다. 탈락한 후보도 원래 추첨 분모에 포함된다. */
  private void runExaltFinish(
      List<Step> prefix,
      Distribution current,
      List<Move> schedule,
      List<ExaltInput> inputs,
      boolean allParents,
      Set<List<Move>> evaluatedSchedules) {
    var live = new LinkedHashMap<ItemState, ExaltFrame>();
    var interested = new HashSet<String>();
    for (var input : inputs) {
      var mass = input.mass();
      live.merge(
          mass.witness.state(),
          new ExaltFrame(mass.witness, mass.weight, prefix),
          (a, b) -> new ExaltFrame(a.witness(), a.weight().plus(b.weight()), a.steps()));
      input.missing().forEach(number -> interested.addAll(allowed.get(number)));
    }
    boolean exhaustive = current.complete && allParents;
    var previous = finishMass(live);
    var actualSchedule = new ArrayList<>(schedule);
    for (int index = 0; index < schedule.size(); index++) {
      if (fixedSteps == null && exhaustive) {
        actualSchedule.set(
            index, withoutEquivalentDirection(actualSchedule.get(index), live.keySet()));
        if (evaluatedSchedules.contains(actualSchedule)) return;
      }
      var move = actualSchedule.get(index);
      var next = new LinkedHashMap<ItemState, ExaltFrame>();
      boolean last = index == schedule.size() - 1;
      int added = move.omens().contains(WorkbenchOmen.GREATER_EXALTATION) ? 2 : 1;
      for (var frame : live.values()) {
        if (remaining == 0) {
          exhaustive = false;
          trace.budgetSkippedTrials++;
          break;
        }
        var item = frame.witness().state();
        var before = held(item);
        var law =
            cachedSuccessors(
                item,
                move.action(),
                move.omens(),
                interested,
                added > 1,
                false,
                false,
                false,
                true);
        var work = trace.actions.computeIfAbsent(move.action(), unused -> new ActionTrace());
        work.trials++;
        work.outcomes += law.outcomes().size();
        exhaustive &= law.complete();
        for (var outcome : law.outcomes()) {
          var after = held(outcome.state());
          if (!after.keySet().containsAll(before.keySet())) continue;
          var acquired = after.keySet().stream().filter(n -> !before.containsKey(n)).toList();
          // 화폐 횟수와 필요한 옵션 수가 같아 추가 횟수를 잃은 분기는 끝낼 수 없다.
          if (acquired.size() != added) continue;
          work.accepted++;
          var steps = new ArrayList<>(frame.steps());
          steps.add(new Step(move, acquired, List.of(), null, null));
          var witness = new Witness(outcome.state(), frame.witness(), false, false, false);
          var value = new ExaltFrame(witness, frame.weight().times(outcome.probability()), steps);
          next.merge(
              outcome.state(),
              value,
              (a, b) -> new ExaltFrame(a.witness(), a.weight().plus(b.weight()), a.steps()));
        }
      }
      if (!exhaustive) markIncomplete();
      if (next.isEmpty()) return;
      if (last) {
        if (exhaustive && !evaluatedSchedules.add(List.copyOf(actualSchedule))) return;
        var hits = new LinkedHashMap<ItemState, ExaltFrame>();
        var misses = new LinkedHashMap<ItemState, ExaltFrame>();
        for (var entry : next.entrySet()) {
          var item = entry.getKey();
          if (matchesGoal.test(item)) hits.put(item, entry.getValue());
          else if (!presenceOnly && canFinishWithDivine(item)) misses.put(item, entry.getValue());
        }
        boolean replayDivine = fixedSteps != null && endsWithDivine(fixedSteps);
        if (!replayDivine && !hits.isEmpty()) {
          var hit = hits.values().iterator().next();
          var hitMass = finishMass(hits);
          if (exhaustive && prefix.stream().noneMatch(step -> step.fracturedModifierId() != null)) {
            var range =
                RecipeProbabilityRange.event(hitMass, true, current.rawCap, Fraction.ZERO)
                    .displayed(current.factorLow, current.factorHigh, current.displayedCap);
            ordinaryLower = RecipeProbabilityRange.max(ordinaryLower, range.lower());
          }
          appendExaltFinishRoute(
              measureExaltFrame(hit, hitMass, previous, exhaustive, current),
              finishChance(hitMass, exhaustive, current),
              prefix.size());
          if (!current.preparationDivineSuccess.equals(Fraction.ONE))
            recordWithoutDivineLimit(current, hitMass.exact(), exhaustive);
        }
        if (!misses.isEmpty() && (fixedSteps == null || replayDivine))
          finishWithDivine(misses, previous, exhaustive, current, prefix.size());
        return;
      }
      var passed = finishMass(next);
      var parentMass = previous;
      boolean complete = exhaustive;
      next.replaceAll(
          (state, frame) -> measureExaltFrame(frame, passed, parentMass, complete, current));
      previous = passed;
      live = next;
    }
  }

  /** 추가 수와 실제 가중치 풀이 모든 도달 상태에서 같을 때만 방향을 뺀다. */
  private Move withoutEquivalentDirection(Move move, Set<ItemState> states) {
    var plain = move.withoutDirection();
    if (plain == move) return move;
    var currency = WorkbenchCurrency.valueOf(move.action());
    for (var state : states) {
      var workbench = simulator.forItem(state);
      int count = workbench.exaltSequenceLength(state, currency, move.omens());
      if (count != 1
          || workbench.exaltSequenceLength(state, currency, plain.omens()) != count
          || !workbench
              .exaltSequencePool(state, state, currency, move.omens())
              .equals(workbench.exaltSequencePool(state, state, currency, plain.omens())))
        return move;
    }
    return plain;
  }

  private static boolean endsWithDivine(List<Step> steps) {
    return !steps.isEmpty() && steps.getLast().action().equals(WorkbenchCurrency.DIVINE.name());
  }

  private ExaltFrame measureExaltFrame(
      ExaltFrame frame,
      RevealTierMass hits,
      RevealTierMass parent,
      boolean complete,
      Distribution current) {
    var measured = new ArrayList<>(frame.steps());
    var stepChance = stepChance(hits, parent, complete, current);
    measured.set(
        measured.size() - 1,
        measured
            .getLast()
            .measured(stepChance, null, null)
            .withProgress(finishChance(hits, complete, current), false));
    return new ExaltFrame(frame.witness(), frame.weight(), measured);
  }

  private static Chance stepChance(
      RevealTierMass hits, RevealTierMass parent, boolean complete, Distribution current) {
    var range = RecipeProbabilityRange.event(hits, complete, current.rawCap, Fraction.ZERO);
    return Chance.measured(
        complete ? ratio(hits.exact(), parent.exact()) : null,
        range.given(RecipeProbabilityRange.event(parent, complete, current.rawCap, Fraction.ZERO)));
  }

  private static Chance finishChance(RevealTierMass hits, boolean complete, Distribution current) {
    var range = RecipeProbabilityRange.event(hits, complete, current.rawCap, Fraction.ZERO);
    return Chance.measured(
        complete ? product(hits.exact(), current.preparationFactor) : null,
        range.displayed(current.factorLow, current.factorHigh, current.displayedCap));
  }

  private boolean canFinishWithDivine(ItemState item) {
    var workbench = simulator.forItem(item);
    return (card.layout() == null || card.layout().violations(item, workbench.catalog()) == 0)
        && workbench.availability(item, WorkbenchCurrency.DIVINE, Set.of()).available();
  }

  /** 티어는 모두 있고 수치만 부족한 관측에 기존 신성 반복 모델을 적용한다. */
  private void finishWithDivine(
      Map<ItemState, ExaltFrame> misses,
      RevealTierMass beforeExalt,
      boolean complete,
      Distribution current,
      int start) {
    var estimate = new DivineRepeatEstimate();
    var landed = finishMass(misses);
    var hits = RevealTierMass.known(Fraction.ZERO);
    ExaltFrame example = null;
    var traceDivine = trace.actions.computeIfAbsent("DIVINE", unused -> new ActionTrace());
    for (var frame : misses.values()) {
      if (remaining == 0) {
        complete = false;
        trace.budgetSkippedTrials++;
        break;
      }
      var item = frame.witness().state();
      var law = terminalDivineLaw(item);
      estimate.add(frame.weight().exact(), law, matchesGoal);
      complete &= law.complete();
      traceDivine.trials++;
      traceDivine.outcomes += law.outcomes().size();
      for (var outcome : law.outcomes()) {
        if (!matchesGoal.test(outcome.state())) continue;
        traceDivine.accepted++;
        hits = hits.plus(transitionMass(frame.weight(), outcome));
        if (example == null) {
          var witness = new Witness(outcome.state(), frame.witness(), false, false, false);
          example = new ExaltFrame(witness, frame.weight(), frame.steps());
        }
      }
    }
    if (!complete) markIncomplete();
    if (example == null) return;
    var ranged =
        RecipeProbabilityRange.event(hits, complete, current.rawCap, Fraction.ZERO)
            .displayed(current.factorLow, current.factorHigh, current.displayedCap);
    var arrival =
        RecipeProbabilityRange.event(landed, complete, current.rawCap, Fraction.ZERO)
            .displayed(current.factorLow, current.factorHigh, current.displayedCap);
    var withinLimit = estimate.successWithinLimit(landed.exact(), complete);
    var reached = complete ? decimal(product(landed.exact(), current.preparationFactor)) : null;
    var chance =
        new Chance(
            reached == null || withinLimit == null ? null : reached * withinLimit,
            reached == null || withinLimit == null
                ? new RecipeProbabilityRange(ranged.lower(), arrival.upper()).wire()
                : null);
    var recorded =
        new ArrayList<>(measureExaltFrame(example, landed, beforeExalt, complete, current).steps());
    recorded.add(
        new Step(new Move("DIVINE"), List.of(), List.of(), null, null)
            .measured(
                stepChance(hits, landed, complete, current),
                estimate.expectedUses(landed.exact(), complete),
                DivineRepeatEstimate.MAX_USES)
            .withProgress(chance, false));
    appendExaltFinishRoute(
        new ExaltFrame(example.witness(), example.weight(), recorded), chance, start);
    recordWithoutDivineLimit(current, estimate.possibleMass(landed.exact(), complete), complete);
  }

  /** 분열 비교에서는 실제 준비 확률을 반영하고 모든 신성 반복 한도를 제거한다. */
  private void recordWithoutDivineLimit(
      Distribution current, Fraction reachable, boolean complete) {
    if (recovery || fixedSteps != null) return;
    var possible = product(reachable, current.preparationFactor);
    var normalized =
        complete && possible != null
            ? decimal(possible.divide(current.preparationDivineSuccess))
            : null;
    withoutDivineLimit.put(routes.getLast(), new Chance(normalized, null));
  }

  private void appendExaltFinishRoute(ExaltFrame frame, Chance chance, int start) {
    if (chance.probability() == null) markIncomplete();
    routes.add(
        new Route(
            cardIndex,
            frame.steps().stream().flatMap(step -> step.acquired().stream()).toList(),
            List.copyOf(frame.steps()),
            chance.probability(),
            frame.witness().indices(stateIndices),
            chance.probabilityBounds(),
            false,
            null,
            start));
  }

  /** 상호 배타적인 마무리 상태의 질량을 합한다. */
  private static RevealTierMass finishMass(Map<ItemState, ExaltFrame> states) {
    var mass = RevealTierMass.known(Fraction.ZERO);
    for (var frame : states.values()) mass = mass.plus(frame.weight());
    return mass;
  }

  /** 동일 관측 경로의 실제 아이템을 함께 전개해, 먼저 달성한 상태에서 즉시 멈춘다. */
  private boolean expand(
      List<Step> path,
      Distribution current,
      Queue<Pending> pending,
      int waiting,
      boolean doubleFillOnly) {
    boolean postponed = false;
    boolean skippedStates = false;
    Witness representative = null;
    Map<Integer, String> representativeTiers = Map.of();
    var successfulMass = RevealTierMass.known(Fraction.ZERO);
    var liveMass = RevealTierMass.known(Fraction.ZERO);
    var children = new LinkedHashMap<Step, Distribution>();
    var finishes = new LinkedHashMap<List<Move>, List<ExaltInput>>();
    var preparations = new HashMap<Trial, PreparationMass>();
    var omenParents = new LinkedHashMap<Move, List<OmenParent>>();
    var equivalentDirections = new HashMap<Move, Integer>();
    int evaluatedParents = 0;
    Boolean directCapRemoval = null;
    var divine = new DivineRepeatEstimate();
    boolean finalDivine =
        !current.awaitingFracture
            && !path.isEmpty()
            && path.getLast().action().equals(WorkbenchCurrency.DIVINE.name())
            && (fixedSteps == null || path.size() == fixedSteps.size());
    boolean atFixedEnd = fixedSteps != null && path.size() == fixedSteps.size();
    var required = fixedSteps == null || atFixedEnd ? null : fixedSteps.get(path.size());
    var selected = required == null ? null : required.move();
    Move nextAnnulment = null;
    if (selected != null
        && selected.action().equals(WorkbenchCurrency.ANNULMENT.name())
        && selected.omens().isEmpty()
        && required.lost().isEmpty()
        && path.size() + 1 < fixedSteps.size()) {
      var next = fixedSteps.get(path.size() + 1).move();
      if (next.action().equals(selected.action())
          && next.omens().size() == 1
          && next.omens().iterator().next().affix() != null) nextAnnulment = next;
    }

    boolean replayFracturePreparation =
        required != null
            && required.action().equals(WorkbenchCurrency.DIVINE.name())
            && required.validGradeSelection()
            && required.acquired().isEmpty()
            && required.lost().isEmpty()
            && required.omens().isEmpty()
            && required.socketIndex() == null
            && path.size() + 1 < fixedSteps.size()
            && fixedSteps.get(path.size() + 1).fracturedModifierId() != null;

    boolean replayEssencePreparation =
        required != null
            && required.acquired().isEmpty()
            && required.action().startsWith("GREATER_ESSENCE_")
            && fixedSteps.stream()
                .anyMatch(step -> step.omens().contains(WorkbenchOmen.GREATER_EXALTATION.id()));

    boolean replaySingleChaos =
        required != null
            && !required.repeatingChaos()
            && selected.omens().isEmpty()
            && RecipeMoves.baseMove(selected).action().equals("CHAOS");
    boolean replayExalt =
        selected != null
            && RecipeMoves.baseMove(selected).action().equals(WorkbenchCurrency.EXALTED.name());
    boolean hadChaos = path.stream().anyMatch(Step::repeatingChaos);
    boolean fracturedDuringRoute = path.stream().anyMatch(s -> s.fracturedModifierId() != null);
    afterFracture = fracturedDuringRoute;
    boolean qualityWork = Objects.equals(minimumQuality, 40);
    boolean abstractQualityDone = abstractQualityDone(minimumQuality, qualityCatalyst, path);
    var selectedTargets = new HashSet<String>();
    if (required != null) {
      if (required.fracturedModifierId() != null)
        selectedTargets.add(required.fracturedModifierId());
      for (int number : required.acquired())
        selectedTargets.addAll(allowed.getOrDefault(number, Set.of()));
    }
    // 여러 첫 L 순서가 경쟁할 때 큰 더미 분포 하나가 뒤의 뼈·공개 검증 예산까지 소진하지 않게 한다.
    // 제외한 부모의 질량은 성공으로 세지 않고 미완료/확률 구간에 남긴다.
    int startingBudget = remaining;
    var sampleState = current.masses.values().iterator().next().witness.state();
    var sampleHeld = held(sampleState);
    // 같은 이력의 분열 여부는 고정된다. 미확정 판정은 분열 자격과 별개로 모든 카드에 적용한다.
    boolean compareFracture =
        requestedFracture == null
            && fixedSteps == null
            && !fracturedDuringRoute
            && card.options().size() >= 3
            && !lowIds.isEmpty()
            && sampleState.explicits().stream().noneMatch(ModifierInstance::fractured);
    // 이미 뼈로 자리를 열었거나 분열에 진입했다면 예약된 가지를 끝까지 평가한다.
    boolean staging =
        !current.awaitingFracture
            && !fracturedDuringRoute
            && sampleState.desecrated().isEmpty()
            && fixedSteps == null
            && card.options().size() >= 3
            && sampleHeld.values().stream().anyMatch(lowIds::contains)
            && card.options().stream()
                .filter(o -> !sampleHeld.containsKey(o.number()))
                .anyMatch(
                    o ->
                        o.tiers().values().stream()
                            .anyMatch(
                                s ->
                                    s.stream()
                                            .anyMatch(
                                                source ->
                                                    source.frequency() == RouteCards.Frequency.L)
                                        && s.stream().anyMatch(RouteCards.Source::reveal)));
    int stageAllowance =
        staging
            ? Math.max(
                1, startingBudget / (waiting + 2 + card.options().size() - sampleHeld.size()))
            : startingBudget;
    for (var entry : current.masses.entrySet()) {
      var item = entry.getValue().witness.state();
      var before = held(item);
      if (entry.getValue().witness.chaosDummy) {
        // 이 칸은 방금 준비한 다음 곧바로 교체한다. 이전에 보유했던 분열 목표만 계속 추적한다.
        item.explicits().stream()
            .filter(m -> !m.fractured())
            .forEach(mod -> before.values().removeIf(mod.modifierId()::equals));
      }
      var stagedSlot = entry.getKey().essenceSlot();
      var essenceSlot = stagedSlot == null ? null : stagedSlot.forWitness(entry.getValue().witness);
      var revealToRestore = entry.getKey().revealToRestore();
      if (essenceSlot != null && essenceSlot.disposable())
        before.values().removeIf(essenceSlot.modifierId()::equals);
      boolean needsQuality =
          qualityWork && !abstractQualityDone && !qualityHeld(item, qualityCatalyst);
      boolean capPresent = QualityLimitRules.hasBreach(item);
      boolean needsCleanup = temporaryQualityCap && !needsQuality && capPresent;
      boolean needsEquipmentQuality =
          minimumQuality != null
              && item.equipmentQuality() != null
              && item.equipmentQuality() < minimumQuality;
      boolean preserveCap = capPresent && card.requiresQualityCap();
      boolean mutableGoalCap =
          card.requiresQualityCap()
              && item.explicits().stream()
                  .anyMatch(
                      m -> !m.fractured() && m.modifierId().equals(QualityLimitRules.BREACH_ID));
      if (!current.awaitingFracture
          && qualityComplete(item, card, minimumQuality, qualityCatalyst, abstractQualityDone)
          && before.size() == allowed.size()
          && matchesGoal.test(item)) {
        // 계획이 새로 연 슬롯을 끝까지 사용하지 않은 가지는 완주한 훼손 제작이 아니다.
        if (!path.isEmpty()
            && item.desecrated().stream().anyMatch(s -> s.modifierId() == null)
            && path.stream().anyMatch(s -> boneIds.contains(s.action()))) continue;
        var mass = entry.getValue();
        if (seekFirstChaos
            && !mutableGoalCap
            && !hadChaos
            && !fracturedDuringRoute
            && item.explicits().stream()
                .noneMatch(m -> !m.fractured() && lowIds.contains(m.modifierId()))) continue;
        if (representative == null
            || (representative.lucky && !mass.witness.lucky)
            || (representative.lucky == mass.witness.lucky
                && earlierAcquiredTier(path, before, representativeTiers))) {
          representative = mass.witness;
          representativeTiers = before;
        }
        successfulMass = successfulMass.plus(mass.weight);
        continue;
      }
      liveMass = liveMass.plus(entry.getValue().weight);
      // 준비 도중 우연히 얻은 목표는 원래 질량에 남기고, 미완주 상태의 후속 제작은 탐색하지 않는다.
      if (fixedSteps == null && entry.getValue().witness.lucky) continue;
      // 신성한 오브에서 빗나간 질량은 이 단계의 반복 계산에만 들어간다.
      if (atFixedEnd || finalDivine) continue;
      if (remaining == 0 || startingBudget - remaining >= stageAllowance) {
        markIncomplete();
        trace.budgetSkippedStates++;
        if (remaining > 0) trace.stageAllowanceSkippedStates++;
        else trace.allocationExhaustedStates++;
        skippedStates = true;
        continue;
      }
      if (fixedExaltFinishFrom != null && path.size() == fixedExaltFinishFrom) {
        int finishEnd = fixedSteps.size() - (endsWithDivine(fixedSteps) ? 1 : 0);
        var finalSteps = fixedSteps.subList(path.size(), finishEnd);
        var missing = new HashSet<>(allowed.keySet());
        missing.removeAll(before.keySet());
        int draws =
            finalSteps.stream()
                .mapToInt(
                    step -> step.move().omens().contains(WorkbenchOmen.GREATER_EXALTATION) ? 2 : 1)
                .sum();
        if (draws == missing.size()
            && !needsQuality
            && !needsCleanup
            && !needsEquipmentQuality
            && revealToRestore.isEmpty()
            && !current.awaitingFracture
            && item.desecrated().stream().noneMatch(slot -> slot.modifierId() == null)) {
          var schedule = finalSteps.stream().map(Step::move).toList();
          finishes
              .computeIfAbsent(schedule, unused -> new ArrayList<>())
              .add(new ExaltInput(entry.getValue(), missing));
        }
        continue;
      }
      var protectedIds = new HashSet<>(before.values());
      protectedIds.retainAll(lowIds);
      if (keepForRecovery != null) protectedIds.add(keepForRecovery);
      if (preserveCap) protectedIds.add(QualityLimitRules.BREACH_ID);
      boolean seeking =
          seekFirstChaos
              && !mutableGoalCap
              && !hadChaos
              && !fracturedDuringRoute
              && item.explicits().stream()
                  .noneMatch(m -> !m.fractured() && lowIds.contains(m.modifierId()));
      boolean repeat =
          seeking
              && !replaySingleChaos
              && !(needsQuality && capPresent)
              && OneOptionPreparation.ready(item);
      var choices =
          new ArrayList<>(
              moves.choices(
                  item, card, before, replayExalt, needsQuality && !capPresent, revealToRestore));
      boolean singleChaos =
          OneOptionPreparation.canTrySingleChaos(item)
              || (replaySingleChaos && OneOptionPreparation.ready(item));
      if (seeking) {
        // 증강물 풀에서만 얻는 목표도 같은 시작 아이템에 홈을 열고 장착한 뒤 반복할 수 있다.
        var installations =
            choices.stream()
                .filter(
                    c -> {
                      var ids = augmentIds.getOrDefault(c.target(), Set.of());
                      return c.preparation()
                          && !ids.isEmpty()
                          && (ids.contains(RecipeMoves.runeId(c.move().action()))
                              || c.move().action().equals(WorkbenchCurrency.ARTIFICER.name()));
                    })
                .toList();
        if (!repeat) {
          choices.removeIf(c -> !singleChaos || c.purpose() != Purpose.LOW_CHAOS);
          for (var opt : card.options()) {
            if (!before.containsKey(opt.number()))
              OneOptionPreparation.choices(item, opt.number(), simulator, protectedIds).stream()
                  .map(Choice::asLowPreparation)
                  .forEach(choices::add);
          }
        } else {
          choices.removeIf(
              c ->
                  !c.move().action().equals(WorkbenchCurrency.CHAOS.name())
                      || !c.move().omens().isEmpty());
          boolean wantsLow = choices.stream().anyMatch(c -> c.purpose() == Purpose.LOW_CHAOS);
          if (wantsLow) choices.removeIf(c -> c.purpose() != Purpose.LOW_CHAOS);
          else {
            var best =
                choices.stream()
                    .map(c -> priorities.get(c.target()))
                    .filter(Objects::nonNull)
                    .min(Comparator.naturalOrder())
                    .orElse(null);
            choices.removeIf(c -> priorities.get(c.target()) != best);
          }
        }
        choices.addAll(installations);
      } else
        choices.removeIf(
            c ->
                (c.purpose() == Purpose.LOW_CHAOS && !singleChaos)
                    || (c.purpose() != Purpose.LOW_CHAOS
                        && c.move().omens().isEmpty()
                        && RecipeMoves.baseMove(c.move())
                            .action()
                            .equals(WorkbenchCurrency.CHAOS.name())));
      if (replayEssencePreparation && item.rarity() == ItemState.Rarity.MAGIC)
        choices.add(new Choice(0, selected, true, null));
      if (required != null
          && requestedFracture != null
          && card.options().size() < 3
          && required.acquired().isEmpty()
          && (selected.action().equals("DIVINE")
              || replayExalt
              || selected.action().startsWith("GREATER_ESSENCE_")))
        choices.add(new Choice(0, selected, true, null));
      if (required != null
          && requestedFracture != null
          && card.options().size() < 3
          && selected.action().equals("REVEAL")) {
        for (int target : required.acquired())
          choices.add(
              new Choice(
                  target,
                  selected,
                  false,
                  null,
                  Purpose.LOW_REVEAL,
                  allowed.getOrDefault(target, Set.of())));
      }
      if (replayExalt
          && selected.omens().contains(WorkbenchOmen.GREATER_EXALTATION)
          && item.desecrated().stream().anyMatch(slot -> slot.modifierId() == null)
          && required.acquired().isEmpty()) choices.add(new Choice(0, selected, true, null));
      if (required != null
          && required.repeatingChaos()
              != (repeat
                  && selected.omens().isEmpty()
                  && RecipeMoves.baseMove(selected)
                      .action()
                      .equals(WorkbenchCurrency.CHAOS.name()))) continue;
      if (!qualityWork && needsEquipmentQuality)
        choices.addAll(moves.equipmentQualityPreparation(item, minimumQuality));
      if (needsQuality && (!seeking || capPresent || item.rarity() == ItemState.Rarity.RARE)) {
        var qualityChoices =
            moves.qualityPreparation(item, card, before, protectedIds, qualityCatalyst);
        // 실제 상한을 확보했을 때 작업한다. 확보 전에는 다른 목표를 먼저 얻을 수도 있다.
        if (capPresent) choices.clear();
        // 첫 카오스 준비에서 같은 엑잘을 쓰면 한 더미에서 두 후속 행동을 탐색한다.
        var qualityAdditions = new ArrayList<>(qualityChoices);
        qualityAdditions.removeIf(
            q ->
                q.followup() != null
                    && choices.stream()
                        .anyMatch(
                            c ->
                                c.purpose() == Purpose.LOW_PREPARATION
                                    && c.move().equals(q.move())));
        choices.addAll(0, qualityAdditions);
      }
      // 품질 작업이 끝나고 상한이 유일한 교체 슬롯이면 첫 카오스가 그 상한을 제거한다.
      // 예전 고정 기록에서 소멸을 지정했다면 원래 정리 순서도 계속 재생한다.
      boolean repeatCleansCap =
          needsCleanup
              && repeat
              && choices.stream()
                  .anyMatch(c -> c.move().action().equals("CHAOS") && c.move().omens().isEmpty())
              && (required == null || required.repeatingChaos());
      if (needsCleanup && !repeatCleansCap) {
        boolean firstChaosAvailable =
            !hadChaos
                && !lowIds.isEmpty()
                && canSeekChaos(card, item)
                && (OneOptionPreparation.ready(item) || prefersFirstChaos(simulator, card, item));
        if (directCapRemoval == null) {
          var side =
              simulator.catalog().find(QualityLimitRules.BREACH_ID).orElseThrow().affixType();
          directCapRemoval =
              fixedSteps == null
                  && current.masses.values().stream()
                      .map(m -> m.witness.state())
                      .filter(QualityLimitRules::hasBreach)
                      .anyMatch(
                          state ->
                              !AbyssCraftingState.from(state, simulator.catalog())
                                  .removalCandidates(
                                      side == AffixType.PREFIX
                                          ? AffixType.SUFFIX
                                          : AffixType.PREFIX)
                                  .isEmpty());
        }
        var cleanup =
            moves.qualityCleanup(item, card, before, firstChaosAvailable, directCapRemoval);
        var cleanupMoves =
            cleanup.stream()
                .filter(c -> c.purpose() != Purpose.QUALITY_CLEANUP_REVEAL)
                .map(Choice::move)
                .collect(java.util.stream.Collectors.toSet());
        // 같은 소멸 또는 절사를 일반 준비로도 평가하면 다른 옵션을 지운 결과까지 정리 성공에 합쳐진다.
        choices.removeIf(c -> cleanupMoves.contains(c.move()));
        if (directCapRemoval)
          cleanup =
              cleanup.stream()
                  .filter(c -> !c.move().equals(new Move(WorkbenchCurrency.ANNULMENT.name())))
                  .toList();
        choices.addAll(0, cleanup);
      }
      if (!seeking
          && !needsQuality
          && before.size() + 1 == card.options().size()
          && !(needsCleanup
              && !hadChaos
              && OneOptionPreparation.ready(item)
              && canSeekChaos(card, item))) {
        var finalGoal =
            card.options().stream()
                .filter(option -> !before.containsKey(option.number()))
                .findFirst()
                .orElseThrow();
        var requiredRemoval = needsCleanup ? QualityLimitRules.BREACH_ID : remainingDonor(item);
        var protectedFinal = whittlingProtected(before.values(), keepForRecovery);
        var finalChoices = moves.finalWhittling(item, finalGoal, protectedFinal, requiredRemoval);
        for (var candidate : finalChoices) {
          if (requiredRemoval != null)
            choices.removeIf(
                c ->
                    c.move().equals(candidate.move())
                        && c.purpose() != Purpose.QUALITY_CAP_REMOVAL);
          if (!choices.contains(candidate)) choices.add(candidate);
        }
      }
      if (needsQuality) choices.removeIf(c -> c.move().action().equals("REVEAL"));
      if (!seeking
          && !qualityWork
          && item.equipmentQuality() == null
          && minimumQuality != null
          && minimumQuality
              > (item.catalystQuality() == null ? 0 : item.catalystQuality().amount())) {
        for (var currency : WorkbenchCurrency.values()) {
          if (currency.catalystType() != null)
            choices.add(new Choice(0, new Move(currency.name()), true, null));
        }
      }
      if (!seeking
          && !needsQuality
          && !needsCleanup
          && before.size() == allowed.size()
          && !matchesGoal.test(item)) {
        if (card.layout() != null
            && card.layout().minFreeSuffixes() != null
            && card.layout().minFreeSuffixes() > slots.slots(item).remainingSuffixes()) {
          choices.addAll(moves.finalSuffixCapacity(item));
        }
        // 최종 희귀도에 도달한 아이템에서만 수치를 마무리한다.
        choices.addAll(RecipeMoves.rarityPreparation(0, item));
        if ((card.layout() == null
                || !card.layout().active()
                || card.layout().violations(item, simulator.forItem(item).catalog()) == 0)
            && !presenceOnly
            && !item.explicits().isEmpty()
            && card.rarities().contains(item.rarity())
            && (required != null || requestedFracture == null || !baseGoal.test(item)))
          choices.add(new Choice(0, new Move(WorkbenchCurrency.DIVINE.name()), true, null));
      }
      if (!needsQuality
          && !needsCleanup
          && card.layout() != null
          && card.layout().active()
          && card.layout().violations(item, simulator.forItem(item).catalog()) > 0
          && (before.size() == allowed.size()
              || item.explicits().stream()
                  .anyMatch(
                      m ->
                          targets.contains(m.modifierId())
                              && !m.fractured()
                              && !card.layout()
                                  .allows(item, simulator.forItem(item).catalog(), m)))) {
        for (var move :
            List.of(
                new Move(WorkbenchCurrency.ANNULMENT.name()),
                new Move(WorkbenchCurrency.ANNULMENT, WorkbenchOmen.SINISTRAL_ANNULMENT),
                new Move(WorkbenchCurrency.ANNULMENT, WorkbenchOmen.DEXTRAL_ANNULMENT))) {
          choices.add(new Choice(0, move, true, null, Purpose.LAYOUT_CLEANUP, Set.of()));
        }
      }
      // 마지막 공개와 수치 조정만 남으면 분열이 이후 제거 위험을 줄일 수 없다.
      boolean onlyFinishing =
          fixedSteps == null
              && (requestedFracture == null || fracturedDuringRoute)
              && !needsQuality
              && !needsCleanup
              && (minimumQuality == null
                  || qualityWork
                  || (item.equipmentQuality() != null && !needsEquipmentQuality)
                  || minimumQuality
                      <= (item.catalystQuality() == null ? 0 : item.catalystQuality().amount()))
              && (before.size() == allowed.size()
                  || (before.size() + 1 == allowed.size()
                      && (choices.stream().anyMatch(c -> c.move().action().equals("REVEAL"))
                          || (choices.isEmpty()
                              && blockedFinalReveal(item, before, revealToRestore)))));
      // 모든 다른 조건을 갖춘 예약 경로는 마지막 공개를 바로 실행한다.
      if (onlyFinishing && before.size() + 1 == allowed.size() && !revealToRestore.isEmpty())
        choices.removeIf(c -> !c.move().action().equals("REVEAL"));
      // 새 권고는 단일 결정 상태에서 비교하고, 고정 재생은 지정 ID의 모든 실제 부모 질량을 합친다.
      if ((!recovery || requestedFracture != null)
          && !onlyFinishing
          && !seeking
          && !fracturedDuringRoute
          && (essenceSlot == null || !essenceSlot.disposable())
          && (before.size() >= 3 || requestedFracture != null)
          && (revealToRestore.isEmpty()
              || (!item.desecrated().isEmpty() && !needsQuality && !needsCleanup))
          && (required == null
              || required.fracturedModifierId() != null
              || replayFracturePreparation
              || boneIds.contains(required.action())
              || (requestedFracture != null && replayExalt))) {
        var extra = moves.fractureChoices(item, card, before, requestedFracture);
        boolean identifiable =
            entry.getValue().exactItem
                || item.explicits().stream().allMatch(m -> targets.contains(m.modifierId()));
        boolean knownDecision =
            identifiable
                && (current.awaitingFracture || fixedSteps != null || current.masses.size() == 1);
        if (knownDecision) {
          if (!current.awaitingFracture
              && current.complete
              && current.masses.size() == 1
              && heldValuesMatch != null
              && !presenceOnly
              && (required == null || replayFracturePreparation)
              && extra.stream().anyMatch(c -> c.purpose() == Purpose.FRACTURE)
              && !heldValuesMatch.test(item)) {
            if (!doubleFillOnly)
              prepareFracture(
                  item, entry.getValue(), current, path, pending, before.size(), revealToRestore);
          }
        }
        for (var choice : extra) {
          if (choices.contains(choice)) continue;
          if (knownDecision
              || (requestedFracture != null
                  && (choice.purpose() == Purpose.FRACTURE
                      || choice.purpose() == Purpose.FRACTURE_PREPARATION))) {
            choices.add(choice);
          } else {
            // 추첨할 실제 옵션을 식별할 수 없는 부모의 질량을 알려진 실패로 세지 않는다.
            // 고정 재생은 요청한 움직임 자체를 검사한다. 추천 비교에는 모든 부모를 합한 결정 이력의 상한을 쓴다.
            omittedFractureUpper =
                fixedSteps == null
                    ? RecipeProbabilityRange.max(omittedFractureUpper, current.displayedCap)
                    : Fraction.ONE;
            if (required != null && choice.move().equals(selected))
              preparations.computeIfAbsent(new Trial(choice.move(), 0), k -> new PreparationMass())
                      .complete =
                  false;
          }
        }
      }
      if (item.desecrated().isEmpty()
          && choices.stream().anyMatch(c -> c.purpose() == Purpose.BONE)) {
        // 예약을 잃은 뒤 변경된 실제 상태에서는 다시 뼈를 쓸 수 있다. 같은 상태와 뼈·징조로
        // 되돌아온 경로는 두 번 세지 않는다. 임의 품질 작업은 물리 상태가 같아도 진전이 있다.
        var witness = entry.getValue().witness;
        for (int i = path.size() - 1; i >= 0; i--) {
          var previous = path.get(i);
          if (previous.action().equals(RecipeMoves.QUALITY_WORK)) break;
          witness = witness.parent;
          if (boneIds.contains(previous.action()) && witness.state().equals(item))
            choices.removeIf(c -> c.purpose() == Purpose.BONE && c.move().equals(previous.move()));
        }
      }
      if (current.incoming != null
          && !current.incoming.fillMaterials.isEmpty()
          && !path.isEmpty()
          && path.getLast().acquired().isEmpty()
          && !path.getLast().dummy()) {
        // Preserve the meaning of this preparation: spend the material whose undirected
        // removal we just made safe. The ordinary staged donor has its own replay record.
        choices.removeIf(
            c ->
                !current.incoming.fillMaterials.contains(c.move().action())
                    || !c.move().omens().isEmpty());
      }
      if (seeking) choices.removeIf(c -> c.purpose() == Purpose.FILL_REPLACEMENT_SIDE);
      if (current.awaitingFracture) choices.removeIf(c -> c.purpose() != Purpose.FRACTURE);
      if (!revealToRestore.isEmpty()) {
        if (needsQuality && capPresent) {
          choices.removeIf(
              c ->
                  !c.move()
                      .action()
                      .equals(
                          qualityCatalyst == null
                              ? RecipeMoves.QUALITY_WORK
                              : qualityCatalyst.name()));
        } else if (needsCleanup && !repeatCleansCap) {
          choices.removeIf(
              c ->
                  c.purpose() != Purpose.QUALITY_CAP_REMOVAL
                      && c.purpose() != Purpose.BONE
                      && !c.move().action().equals("REVEAL"));
        } else if (item.desecrated().isEmpty()) {
          choices.removeIf(
              c ->
                  c.purpose() != Purpose.BONE
                      || Collections.disjoint(c.eligibleTiers(), revealToRestore));
        } else {
          choices.removeIf(
              c ->
                  c.move().action().equals("REVEAL")
                      && Collections.disjoint(c.eligibleTiers(), revealToRestore));
        }
      }
      if (essenceSlot != null && essenceSlot.disposable())
        choices.removeIf(c -> !essenceSlot.replacements().contains(c.move()));
      // 방금 붙인 더미만 제거 가능하면 방향 지정은 제거 후보를 줄이지 않는다.
      if (!path.isEmpty()
          && path.getLast().dummy()
          && item.desecrated().isEmpty()
          && item.explicits().stream().filter(m -> !m.fractured()).count() == 1)
        choices.removeIf(
            c ->
                c.move().omens().contains(WorkbenchOmen.SINISTRAL_CRYSTALLISATION)
                    || c.move().omens().contains(WorkbenchOmen.DEXTRAL_CRYSTALLISATION));
      if (entry.getValue().exactItem)
        moves.discardFailedHiddenWhittling(item, before.values(), choices);
      if (nextAnnulment != null) replayOpeningMiss(choices, item, before, selected, nextAnnulment);
      if (selected != null
          && selected.action().equals("ARTIFICER")
          && choices.stream().anyMatch(c -> c.move().action().startsWith("ARTIFICER+"))) {
        choices.add(new Choice(0, selected, true, null));
      }
      if (selected != null
          && selected.socketIndex() == null
          && SocketAugments.supports(item.baseItemId(), selected.action())
          && choices.stream().anyMatch(c -> c.move().action().equals(selected.action()))) {
        choices.add(new Choice(0, selected, true, null));
      }
      if (fixedSteps == null && !path.isEmpty() && path.getLast().socketIndex() != null) {
        var installedRunes = new HashSet<String>();
        var occupiedSockets = new HashSet<Integer>();
        for (int i = path.size() - 1; i >= 0 && path.get(i).socketIndex() != null; i--) {
          installedRunes.add(RecipeMoves.runeId(path.get(i).action()));
          occupiedSockets.add(path.get(i).socketIndex());
        }
        // Two distinct runes may be prerequisites of the same draw (pool and suffix capacity).
        var board = item;
        choices.removeIf(
            c ->
                c.move().socketIndex() != null
                    ? occupiedSockets.contains(c.move().socketIndex())
                        || installedRunes.contains(RecipeMoves.runeId(c.move().action()))
                    : installedRunes.stream().anyMatch(rune -> !usesInstalledRune(board, rune, c)));
      }
      if (!recovery && fixedSteps == null && !doubleFillOnly && !current.awaitingFracture) {
        var draws = choices.stream().filter(RecipeRoutePlanner::targetExalt).toList();
        var missing = new HashSet<>(allowed.keySet());
        missing.removeAll(before.keySet());
        if (missing.size() > 1 && !draws.isEmpty() && !seeking) {
          var drawsByTarget = new LinkedHashMap<Integer, Move>();
          for (var option : card.options()) {
            if (!missing.contains(option.number())) continue;
            boolean assignedReveal =
                draws.stream().noneMatch(draw -> draw.target() == option.number())
                    && choices.stream()
                        .anyMatch(
                            choice ->
                                choice.target() == option.number()
                                    && (choice.purpose() == Purpose.BONE
                                        || choice.move().action().equals("REVEAL")));
            if (assignedReveal) continue;
            var draw = moves.exaltFinishDraw(item, option);
            if (draw != null) drawsByTarget.put(option.number(), draw);
          }
          if (drawsByTarget.size() != missing.size()) {
            choices.removeIf(RecipeRoutePlanner::targetExalt);
          } else if (!needsCleanup
              && !needsQuality
              && !needsEquipmentQuality
              && revealToRestore.isEmpty()
              && item.desecrated().stream().noneMatch(slot -> slot.modifierId() == null)) {
            for (var schedule : exaltFinishPlans(item, drawsByTarget)) {
              finishes
                  .computeIfAbsent(schedule, unused -> new ArrayList<>())
                  .add(new ExaltInput(entry.getValue(), missing));
            }
            choices.removeIf(RecipeRoutePlanner::targetExalt);
          }
        }
      }
      // A double Exalt can enumerate a large conditional pool. Keep its parent for a second
      // pass after the current single-action routes, using the same request budget.
      if (fixedSteps == null) {
        if (doubleFillOnly)
          choices.removeIf(c -> !c.move().omens().contains(WorkbenchOmen.GREATER_EXALTATION));
        else
          postponed |=
              choices.removeIf(c -> c.move().omens().contains(WorkbenchOmen.GREATER_EXALTATION));
        if (doubleFillOnly && choices.isEmpty()) continue;
      }
      evaluatedParents++;
      trace.evaluatedChoices += choices.size();
      extend(
          item,
          before,
          protectedIds,
          choices,
          entry.getValue(),
          essenceSlot,
          revealToRestore,
          current.complete,
          children,
          preparations,
          omenParents,
          equivalentDirections,
          divine,
          !needsQuality && !needsCleanup,
          fixedSteps == null || path.size() + 1 == fixedSteps.size(),
          selected,
          selectedTargets,
          repeat,
          required == null ? null : required.selectedRepeatTarget(),
          required == null ? null : required.maxUses(),
          required == null ? null : required.originalAction());
    }
    trace.evaluatedChoices += finishes.size();
    var evaluatedFinishes = new HashMap<List<ExaltInput>, Set<List<Move>>>();
    for (var finish : finishes.entrySet()) {
      var inputs = finish.getValue();
      var schedules = evaluatedFinishes.computeIfAbsent(inputs, unused -> new HashSet<>());
      runExaltFinish(path, current, finish.getKey(), inputs, !skippedStates, schedules);
    }
    var live = liveMass.exact();
    var liveBounds =
        RecipeProbabilityRange.event(
            liveMass, current.complete, current.rawCap, successfulMass.minimum());
    var successRange =
        RecipeProbabilityRange.event(
            successfulMass, current.complete, current.rawCap, liveMass.minimum());
    var success = successfulMass.exact();
    if (!doubleFillOnly && representative != null && (fixedSteps == null || atFixedEnd)) {
      Step lastStep = path.isEmpty() ? null : path.getLast();
      var range =
          successRange.displayed(current.factorLow, current.factorHigh, current.displayedCap);
      Double routeProbability =
          current.complete ? decimal(product(success, current.preparationFactor)) : null;
      if (finalDivine) {
        var hit = current.complete ? ratio(success, current.parentLiveMass) : null;
        var reached =
            current.complete
                ? decimal(product(current.parentLiveMass, current.preparationFactor))
                : null;
        routeProbability =
            reached == null || current.divineWithinLimit == null
                ? null
                : reached * current.divineWithinLimit;
        // 한 번 적중한 질량은 반복 완료의 하한이다. 이후 재시도의 상한은 첫 시도에 들어온 모든 질량이다.
        range = new RecipeProbabilityRange(range.lower(), current.parentDisplayedCap);
        lastStep =
            lastStep.measured(
                Chance.measured(hit, successRange.given(current.parentLiveBounds)),
                current.divineUses,
                DivineRepeatEstimate.MAX_USES);
      }
      // 마지막 신성한 오브도 최초 한 번의 적중만 하한에 포함한다.
      if (compareFracture && current.complete)
        ordinaryLower = RecipeProbabilityRange.max(ordinaryLower, range.lower());
      var order = path.stream().flatMap(s -> s.acquired().stream()).toList();
      if (routeProbability == null) routeProbability = decimal(range.exact());
      var bounds = routeProbability == null ? range.wire() : null;
      var completed = path;
      if (lastStep != null) {
        // 마지막 프레임은 수치 조건과 신성 반복 한도까지 만족한 실제 완주 사건이다.
        var steps = new ArrayList<>(path);
        int i = steps.size() - 1;
        steps.set(
            i,
            lastStep.withProgress(new Chance(routeProbability, bounds), representative.luckyHit));
        for (var frame = representative.parent; frame.lucky; frame = frame.parent) {
          i--;
          if (frame.luckyHit) {
            var step = steps.get(i);
            steps.set(i, step.withProgress(step.reachChance(), true));
          }
        }
        completed = List.copyOf(steps);
      }
      if (routeProbability == null
          || completed.stream()
              .anyMatch(s -> s.omenOutcomes() != null && !s.omenOutcomes().complete()))
        markIncomplete();
      routes.add(
          new Route(
              cardIndex,
              order,
              completed,
              routeProbability,
              representative.indices(stateIndices),
              bounds,
              representative.lucky));
      if (recovery) {
        var frames = new ArrayList<ItemState>(completed.size() + 1);
        for (var frame = representative; frame != null; frame = frame.parent)
          frames.add(frame.state);
        var chosen = recoveryDonors.consider(routes.getLast(), frames.reversed());
        routes.clear();
        routes.add(chosen);
      }
      if (finalDivine || !current.preparationDivineSuccess.equals(Fraction.ONE))
        recordWithoutDivineLimit(
            current, finalDivine ? current.possibleDivineMass : success, current.complete);
    }
    // 유한 예산이어도 긴 반복 분기만 우선하지 않도록 직접 획득한 후보를 준비 후보보다 먼저 본다.
    // 한 단계의 모든 부모 상태에서 동등한 경우에만 비싼 행동을 제거한다.
    if (!skippedStates && current.complete && !equivalentDirections.isEmpty()) {
      int parents = evaluatedParents;
      children
          .keySet()
          .removeIf(step -> equivalentDirections.getOrDefault(step.move(), 0) == parents);
    }
    var omenChances =
        measureWhittling(
            children, omenParents, required, liveMass, current.complete && !skippedStates);
    var ordered = new ArrayList<>(children.entrySet());
    ordered.sort(Comparator.comparing(e -> e.getKey().acquired().isEmpty()));
    for (var child : ordered) {
      var step = child.getKey();
      if (!path.isEmpty() && step.sacrificesExaltedHit(path.getLast())) continue;
      if (required != null
          && (!step.acquired().equals(required.acquired())
              || !step.lost().equals(required.lost())
              || step.consumedDesecratedSlot() != required.consumedDesecratedSlot()
              || !Objects.equals(step.fracturedModifierId(), required.fracturedModifierId())
              || (required.maxUses() != null
                  && !step.action().equals(WorkbenchCurrency.DIVINE.name())
                  && !Objects.equals(step.maxUses(), required.maxUses())))) continue;
      var nextStates = child.getValue();
      var preparation = nextStates.incoming;
      nextStates.complete &= !skippedStates && preparation.complete;
      nextStates.preparationDivineSuccess = current.preparationDivineSuccess;
      nextStates.preparationFactor = current.preparationFactor;
      nextStates.parentLiveMass = live;
      nextStates.parentLiveBounds = liveBounds;
      nextStates.parentDisplayedCap =
          liveBounds.displayed(current.factorLow, current.factorHigh, current.displayedCap).upper();
      nextStates.factorLow = current.factorLow;
      nextStates.factorHigh = current.factorHigh;
      var weight = nextStates.totalWeight();
      var eventBounds = measuredEvent(weight, preparation.covered, nextStates.complete, liveBounds);
      nextStates.rawCap = eventBounds.upper();
      boolean explicitPreparation =
          required != null
              && !required.dummy()
              && ((requestedFracture != null && card.options().size() < 3)
                  || replayEssencePreparation
                  || step.move().omens().contains(WorkbenchOmen.GREATER_EXALTATION));
      if (!explicitPreparation
          && (step.dummy()
              || (step.acquired().isEmpty()
                  && step.lost().isEmpty()
                  && preparation.dummy
                  && preparation.fillMaterials.isEmpty()))) {
        // 더미는 해당 칸을 준비한 조건에서 다음 제작으로 간다. 보존한 실제 목표 적중은 별도로 측정한다.
        if (required != null && !RecipeMoves.baseMove(step.move()).equals(step.move())) continue;
        var denominator = step.dummy() ? preparation.essenceFillerMass : preparation.missedProof;
        step = step.asDummy();
        var factor = ratio(preparation.eligible, denominator.exact());
        nextStates.preparationFactor = product(current.preparationFactor, factor);
        var knownFactor = nextStates.complete ? factor : null;
        if (knownFactor != null) {
          nextStates.factorLow = product(current.factorLow, knownFactor);
          nextStates.factorHigh = product(current.factorHigh, knownFactor);
        } else {
          var high = ratio(liveBounds.upper(), denominator.minimum());
          nextStates.factorHigh = product(current.factorHigh, high);
        }
      }
      var reachBounds =
          eventBounds.displayed(
              nextStates.factorLow, nextStates.factorHigh, nextStates.parentDisplayedCap);
      nextStates.displayedCap = reachBounds.upper();
      if (step.repeatingChaos()) {
        boolean firstKnown = current.complete && !skippedStates && preparation.firstKnown;
        var firstWeight =
            preparation.firstWeights.getOrDefault(step, RevealTierMass.known(Fraction.ZERO));
        var first = firstKnown ? ratio(firstWeight.exact(), live) : null;
        // 무제한은 지정한 번호의 모든 티어를, 구형 유한 반복은 기록된 동시 획득 티어를 기준으로 한다.
        var tiers = new HashSet<>(preparation.chaosTargetTiers);
        if (!step.repeatUntilHit())
          for (int number : step.acquired()) tiers.retainAll(allowed.get(number));
        var expected =
            BoundedChaosRepeat.emptyBaseExpectedUses(
                simulator,
                nextStates.masses.values().iterator().next().witness.state(),
                WorkbenchCurrency.valueOf(step.action()),
                tiers,
                step.maxUses());
        var firstBounds =
            measuredEvent(firstWeight, preparation.firstCovered, firstKnown, liveBounds)
                .given(liveBounds);
        var chance =
            step.repeatUntilHit()
                ? Chance.measured(
                    nextStates.complete ? ratio(preparation.repeatHits.exact(), live) : null,
                    measuredEvent(
                            preparation.repeatHits,
                            preparation.covered,
                            nextStates.complete,
                            liveBounds)
                        .given(liveBounds))
                : Chance.measured(first, firstBounds);
        step = step.measured(chance, expected, step.maxUses());
      } else if (qualityWork
          && (step.action().equals(RecipeMoves.QUALITY_WORK)
              || (qualityCatalyst != null && step.action().equals(qualityCatalyst.name())))) {
        var chance =
            Chance.measured(
                nextStates.complete ? ratio(weight.exact(), live) : null,
                eventBounds.given(liveBounds));
        step = step.measured(chance, qualityCatalyst == null ? null : 40.0, null);
      } else if (step.socketIndex() != null
          || !preparation.fillMaterials.isEmpty()
          || step.action().equals(WorkbenchCurrency.ESSENCE_BREACH.name())
          || step.consumedDesecratedSlot()
          || step.fracturedModifierId() != null
          || !step.acquired().isEmpty()
          || !step.lost().isEmpty()
          || step.action().equals("REVEAL")
          || step.move().omens().contains(WorkbenchOmen.WHITTLING)
          || boneIds.contains(step.action())
          || step.action().equals(WorkbenchCurrency.ANNULMENT.name())) {
        var hit = nextStates.complete ? ratio(weight.exact(), live) : null;
        step =
            step.measured(
                Chance.measured(hit, eventBounds.given(liveBounds)), null, step.maxUses());
      } else if (step.action().equals(WorkbenchCurrency.DIVINE.name())) {
        nextStates.possibleDivineMass = divine.possibleMass(live, nextStates.complete);
        nextStates.divineUses = divine.expectedUses(live, nextStates.complete);
        nextStates.divineWithinLimit = divine.successWithinLimit(live, nextStates.complete);
      }
      var assessment = omenChances.get(child.getKey());
      if (assessment != null) {
        step =
            step.withOmenOutcomes(
                assessment.measured(
                    step.chance(),
                    liveBounds,
                    live,
                    current.complete && !skippedStates && preparation.complete,
                    weight));
      }
      // 표시용 단계 적중률과 달리, 이 경로에 도달한 모든 상태의 질량과 더미 준비 조건을 함께 반영한다.
      var reach =
          nextStates.complete ? product(weight.exact(), nextStates.preparationFactor) : null;
      step = step.withProgress(Chance.measured(reach, reachBounds), false);
      var next = new ArrayList<>(path);
      next.add(step);
      var nextItem = child.getValue().masses.keySet().iterator().next().item();
      int progress = held(nextItem).size();
      if (qualityWork) {
        boolean done =
            abstractQualityDone
                || step.action().equals(RecipeMoves.QUALITY_WORK)
                || qualityHeld(nextItem, qualityCatalyst);
        // 품질 도달 및 임시 접두 제거도 진행한 단계다. 동일 보유 수의 다른 제작이 예산을 먼저 소진하지 않도록 한다.
        if (done) progress += temporaryQualityCap && !QualityLimitRules.hasBreach(nextItem) ? 2 : 1;
        else if (QualityLimitRules.hasBreach(nextItem)) progress++;
      }
      pending.add(new Pending(List.copyOf(next), child.getValue(), progress, nextSequence++));
    }
    return postponed;
  }

  /** 마지막 미보유 목표의 예약 티어가 모두 기존 옵션 계열에 막히면, 분열해도 그 계열은 남는다. */
  private boolean blockedFinalReveal(
      ItemState item, Map<Integer, String> held, Set<String> reserved) {
    if (reserved.isEmpty()
        || item.desecrated().stream().noneMatch(slot -> slot.modifierId() == null)) return false;
    var lastGoal =
        allowed.entrySet().stream()
            .filter(e -> !held.containsKey(e.getKey()))
            .findFirst()
            .orElseThrow();
    var tiers = new HashSet<>(reserved);
    tiers.retainAll(lastGoal.getValue());
    if (tiers.isEmpty()) return false;

    var catalog = simulator.forItem(item).catalog();
    var occupiedFamilies = new HashSet<String>();
    for (var mod : item.explicits())
      occupiedFamilies.addAll(catalog.find(mod.modifierId()).orElseThrow().familyIds());
    for (var tier : tiers) {
      var definition = catalog.find(tier).orElse(null);
      if (definition == null || Collections.disjoint(definition.familyIds(), occupiedFamilies))
        return false;
    }
    return true;
  }

  /** 동일 아이템의 완전한 디바인 재굴림 분포를 요청 안에서 공유한다. */
  private Law divineLaw(ItemState item) {
    Law law = divineRolls.get(item);
    if (law == null) {
      law = transitions.successors(item, "DIVINE", Set.of(), targets, remaining);
      int work = Math.max(1, law.outcomes().size());
      remaining -= work;
      if (law.complete() && work <= MAX_CACHED_DIVINE_OUTCOMES - cachedDivineOutcomes) {
        divineRolls.put(item, law);
        cachedDivineOutcomes += work;
      }
    } else {
      // 결과 열거만 재사용하고 이번 경로의 도달 확률·완주 판정은 아래에서 다시 계산한다.
      remaining--;
    }
    return law;
  }

  /** 마지막 디바인은 실제 굴림 전체를 검증한 뒤 목표 성공과 실패 각각의 첫 예시와 총 질량만 전개한다. */
  private Law terminalDivineLaw(ItemState item) {
    var cached = terminalDivineRolls.get(item);
    if (cached != null) {
      remaining--;
      return cached;
    }
    var law = divineLaw(item);
    if (!law.complete()) return law;
    var groups = new LinkedHashMap<Boolean, Outcome>();
    for (var outcome : law.outcomes()) {
      if (outcome.probability() == null
          || outcome.reveal() != null
          || !outcome.removedModifierIds().isEmpty()) return law;
      groups.merge(
          matchesGoal.test(outcome.state()),
          outcome,
          (first, next) ->
              new Outcome(first.state(), first.probability().add(next.probability()), Set.of()));
    }
    var summary = new Law(List.copyOf(groups.values()), true, law.removableModifierIds());
    int size = Math.max(1, groups.size());
    if (size <= MAX_CACHED_DIVINE_OUTCOMES - cachedTerminalOutcomes) {
      terminalDivineRolls.put(item, summary);
      cachedTerminalOutcomes += size;
    }
    return summary;
  }

  /** 분열 직전에 보유한 목표 수치를 함께 만족할 때까지 반복한다. 적중 상태마다 실제 값과 조건부 질량을 보존한다. */
  private void prepareFracture(
      ItemState item,
      Mass parent,
      Distribution current,
      List<Step> path,
      Queue<Pending> pending,
      int progress,
      Set<String> revealToRestore) {
    var rolls = divineLaw(item);
    var actionTrace =
        trace.actions.computeIfAbsent(
            WorkbenchCurrency.DIVINE.name(), ignored -> new ActionTrace());
    trace.evaluatedChoices++;
    actionTrace.trials++;
    actionTrace.outcomes += rolls.outcomes().size();
    if (!rolls.complete()) {
      markIncomplete();
      return;
    }
    var hits = new ArrayList<Outcome>();
    Fraction hit = Fraction.ZERO;
    for (var roll : rolls.outcomes()) {
      if (roll.probability() == null) {
        markIncomplete();
        return;
      }
      if (heldValuesMatch.test(roll.state())) {
        hits.add(roll);
        hit = hit.add(roll.probability());
      }
    }
    actionTrace.accepted += hits.size();
    if (hit.equals(Fraction.ZERO)) return;
    var success = hit.complement().pow(DivineRepeatEstimate.MAX_USES).complement();
    var multiplier = success.divide(hit);
    var prepared = new Distribution(null);
    prepared.awaitingFracture = true;
    prepared.preparationDivineSuccess = success;
    prepared.preparationFactor = current.preparationFactor;
    prepared.factorLow = current.factorLow;
    prepared.factorHigh = current.factorHigh;
    for (var roll : hits) {
      prepared.add(
          roll.state(),
          parent.weight.times(roll.probability().multiply(multiplier)),
          parent.witness,
          new StateKey(stateGroups.key(roll.state()), 0, null, revealToRestore),
          false,
          false,
          true);
    }
    var total = prepared.totalWeight();
    var range = RecipeProbabilityRange.event(total, true, current.rawCap, Fraction.ZERO);
    prepared.rawCap = range.upper();
    var displayed = range.displayed(current.factorLow, current.factorHigh, current.displayedCap);
    prepared.displayedCap = displayed.upper();
    var step =
        new Step(new Move("DIVINE"), List.of(), List.of(), null, null)
            .measured(
                new Chance(decimal(hit), null), decimal(multiplier), DivineRepeatEstimate.MAX_USES)
            .withProgress(
                Chance.measured(product(total.exact(), current.preparationFactor), displayed),
                false);
    var next = new ArrayList<>(path);
    next.add(step);
    pending.add(new Pending(List.copyOf(next), prepared, progress, nextSequence++));
  }

  private String remainingDonor(ItemState item) {
    if (consumeForRecovery == null) return null;
    return item.explicits().stream().anyMatch(m -> m.modifierId().equals(consumeForRecovery))
        ? consumeForRecovery
        : null;
  }

  static Set<String> whittlingProtected(Collection<String> held, String keep) {
    if (keep == null) return Set.copyOf(held);
    var protectedIds = new HashSet<>(held);
    protectedIds.add(keep);
    return protectedIds;
  }

  /** 실제 반환 후보가 생긴 절사 조합만 한 번 더 확인한다. 서로 다른 목표 후보는 같은 1회 분포를 공유한다. */
  private Map<Step, WhittlingChances> measureWhittling(
      Map<Step, Distribution> children,
      Map<Move, List<OmenParent>> parents,
      Step required,
      RevealTierMass live,
      boolean allParents) {
    var result = new HashMap<Step, WhittlingChances>();
    if (parents.isEmpty()) return result;
    for (var group : parents.entrySet()) {
      var move = group.getKey();
      var interests = new LinkedHashMap<Step, Set<String>>();
      for (var step : children.keySet()) {
        if (!step.move().equals(move)
            || required != null
                && (!required.acquired().equals(step.acquired())
                    || !required.lost().equals(step.lost()))) continue;
        // 임시 상한 제거에서는 단계 확률을 계산하고, 다시 노릴 목표 옵션은 없다.
        if (step.acquired().isEmpty()) continue;
        var ids = new HashSet<>(allowed.get(step.acquired().getFirst()));
        for (int n : step.acquired()) ids.retainAll(allowed.get(n));
        interests.put(step, ids);
        result.put(step, new WhittlingChances());
      }
      if (interests.isEmpty()) continue;
      var covered = RevealTierMass.known(Fraction.ZERO);
      for (var parent : group.getValue()) {
        covered = covered.plus(parent.prior.weight);
        if (parent.intents.isEmpty()) {
          interests
              .keySet()
              .forEach(
                  s -> result.get(s).failure = result.get(s).failure.plus(parent.prior.weight));
          continue;
        }
        int omenAllowance = recovery ? Math.min(omenBudget.left, remaining) : omenBudget.left;
        if (omenAllowance == 0) {
          interests.keySet().forEach(s -> result.get(s).complete = false);
          continue;
        }
        var item = parent.prior.witness.state;
        var protectedForRetry = whittlingProtected(parent.held.values(), keepForRecovery);
        boolean finalReplacement =
            parent.intents.stream().allMatch(c -> c.purpose() == Purpose.FINAL_WHITTLING);
        String requiredRemoval = finalReplacement ? remainingDonor(item) : null;
        if (parent.intents.stream().anyMatch(c -> c.purpose() == Purpose.QUALITY_CAP_REMOVAL)) {
          requiredRemoval = QualityLimitRules.BREACH_ID;
        }
        // 품질 정리 절사의 재시도에도 이 부모에서 노리기로 한 B/A 티어와 희소 목표 제한을 적용한다.
        var retryInterests = interests;
        if (requiredRemoval != null || finalReplacement) {
          retryInterests = new LinkedHashMap<>();
          for (var interest : interests.entrySet()) {
            var tiers = new HashSet<String>();
            for (var intent : parent.intents)
              if (interest.getKey().acquired().contains(intent.target()))
                tiers.addAll(intent.eligibleTiers());
            tiers.retainAll(interest.getValue());
            retryInterests.put(interest.getKey(), tiers);
          }
        }
        int retryCount = 0;
        for (var tiers : retryInterests.values()) if (!tiers.isEmpty()) retryCount++;
        var raw = WhittlingOutcomeLaw.calculate(simulator, item, move, omenAllowance);
        int work = Math.max(1, raw.outcomes().size());
        omenBudget.left -= work;
        if (recovery) remaining -= work;
        if (!raw.complete()) interests.keySet().forEach(s -> result.get(s).complete = false);
        if (raw.complete() && raw.outcomes().isEmpty()) {
          interests
              .keySet()
              .forEach(
                  s -> result.get(s).failure = result.get(s).failure.plus(parent.prior.weight));
          continue;
        }
        for (var outcome : raw.outcomes()) {
          var mass = transitionMass(parent.prior.weight, outcome);
          // 실제로 보유 목표나 마지막 미공개 슬롯을 제거하면 새 옵션에 관계없이 제작이 종료된다.
          if (RecipeMoves.HiddenSlotLoss.between(item, outcome.state())
              .blocks(
                  true,
                  !Collections.disjoint(protectedForRetry, outcome.removedModifierIds()),
                  false)) {
            for (var step : interests.keySet()) {
              var counts = result.get(step);
              counts.failure = counts.failure.plus(mass);
            }
            continue;
          }
          var observed =
              observed(
                  move,
                  item,
                  parent.held,
                  parent.protectedIds,
                  parent.intents,
                  outcome,
                  null,
                  null,
                  false,
                  false);
          Function<Set<String>, WhittlingRecovery.Kind> recovery = null;
          for (var interest : retryInterests.entrySet()) {
            var counts = result.get(interest.getKey());
            if (interest.getKey().equals(observed)) counts.success = counts.success.plus(mass);
            else if (interest.getValue().isEmpty()) counts.failure = counts.failure.plus(mass);
            else {
              if (recovery == null) {
                var reachedTiers = retryInterests.get(observed);
                int misses =
                    reachedTiers == null || reachedTiers.isEmpty() ? retryCount : retryCount - 1;
                recovery =
                    WhittlingRecovery.afterMiss(
                        simulator,
                        WorkbenchCurrency.valueOf(move.action()),
                        move.omens(),
                        outcome.state(),
                        WhittlingOutcomeLaw.addedId(item, outcome),
                        outcome.removedModifierIds(),
                        protectedForRetry,
                        requiredRemoval,
                        misses > 1);
              }
              switch (recovery.apply(interest.getValue())) {
                case RECOVERABLE -> counts.recoverable = counts.recoverable.plus(mass);
                case FAILURE -> counts.failure = counts.failure.plus(mass);
                case UNKNOWN -> counts.complete = false;
              }
            }
          }
        }
      }
      // 완전히 처리한 부모 중 해당 조합이 제시되지 않은 상태는 이 경로에 진입할 수 없다.
      var total = live.exact();
      var offered = covered.exact();
      for (var step : interests.keySet()) {
        var counts = result.get(step);
        if (allParents
            && children.get(step).incoming.complete
            && offered != null
            && total != null) {
          counts.failure =
              counts.failure.plus(
                  RevealTierMass.known(RecipeProbabilityRange.subtract(total, offered)));
        } else counts.complete = false;
      }
    }
    return result;
  }

  /** 전체 분모에서 완전히 검사한 질량과 적중 최대값의 차이는 이 사건에 속할 수 없는 질량이다. */
  private static RecipeProbabilityRange measuredEvent(
      RevealTierMass hits, RevealTierMass covered, boolean complete, RecipeProbabilityRange live) {
    var max = hits.maximum();
    var failure =
        complete || max == null
            ? Fraction.ZERO
            : RecipeProbabilityRange.subtract(
                RecipeProbabilityRange.bound(covered.minimum(), false),
                RecipeProbabilityRange.bound(max, true));
    return RecipeProbabilityRange.event(hits, complete, live.upper(), failure);
  }

  /** 완주한 분기의 실제 획득 순서대로 더 낮은 레벨부터 나오는 티어를 대표 필름에 택한다. */
  private boolean earlierAcquiredTier(
      List<Step> path, Map<Integer, String> candidate, Map<Integer, String> previous) {
    for (var step : path) {
      for (int number : step.acquired()) {
        var nextId = candidate.get(number);
        var oldId = previous.get(number);
        if (nextId.equals(oldId)) continue;
        var next = simulator.catalog().find(nextId).orElseThrow();
        var old = simulator.catalog().find(oldId).orElseThrow();
        if (next.requiredItemLevel() != old.requiredItemLevel())
          return next.requiredItemLevel() < old.requiredItemLevel();
        if (next.tier() > 0 && old.tier() > 0 && next.tier() != old.tier())
          return next.tier() > old.tier();
      }
    }
    return false;
  }

  /** 현재 상태에서 같은 행동을 한 번만 전개하고, 같은 목표를 지킬 수 있는 대안이 있으면 위험 선택을 뺀다. */
  private void extend(
      ItemState item,
      Map<Integer, String> before,
      Set<String> protectedIds,
      List<Choice> choices,
      Mass prior,
      EssenceSlot previousSlot,
      Set<String> revealToRestore,
      boolean parentComplete,
      Map<Step, Distribution> children,
      Map<Trial, PreparationMass> preparations,
      Map<Move, List<OmenParent>> omenParents,
      Map<Move, Integer> equivalentDirections,
      DivineRepeatEstimate divine,
      boolean qualityFinished,
      boolean terminalDivine,
      Move selected,
      Set<String> selectedTargets,
      boolean repeat,
      Integer requestedRepeatTarget,
      Integer chaosLimit,
      String originalAction) {
    Set<String> previousReservation = null;
    var byMove = new LinkedHashMap<Move, List<Choice>>();
    for (var c : choices) byMove.computeIfAbsent(c.move(), ignored -> new ArrayList<>()).add(c);
    if (selected != null)
      byMove = forReplay(byMove, selected, !protectedIds.isEmpty(), originalAction);
    var trials = new LinkedHashMap<Trial, List<Choice>>();
    for (var entry : byMove.entrySet())
      for (var intent : entry.getValue()) {
        boolean desecration =
            intent.purpose() == Purpose.DESECRATION || intent.purpose() == Purpose.LOW_REVEAL;
        if (desecration
            && selected != null
            && selected.equals(entry.getKey())
            && !selectedTargets.isEmpty()
            && Collections.disjoint(intent.eligibleTiers(), selectedTargets)) continue;
        boolean targetRepeat =
            repeat
                && entry.getKey().omens().isEmpty()
                && chaosLimit == null
                && RecipeMoves.baseMove(entry.getKey())
                    .action()
                    .equals(WorkbenchCurrency.CHAOS.name());
        if (targetRepeat
            && requestedRepeatTarget != null
            && requestedRepeatTarget != intent.target()) continue;
        var trial = new Trial(entry.getKey(), desecration || targetRepeat ? intent.target() : 0);
        trials.computeIfAbsent(trial, k -> new ArrayList<>()).add(intent);
      }
    var laws = new LinkedHashMap<Trial, Law>();
    var firstLaws = new HashMap<Trial, Law>();
    var safeTargets = new HashSet<Integer>();
    boolean allConsidered = true;
    for (var entry : trials.entrySet()) {
      var trial = entry.getKey();
      var move = trial.move();
      if (selected != null
          && !move.equals(selected)
          && laws.entrySet().stream()
              .filter(l -> l.getKey().move().equals(selected))
              .noneMatch(
                  l -> !Collections.disjoint(l.getValue().removableModifierIds(), protectedIds)))
        break;
      var reusable = selected == null ? knownEssenceDirection(item, trial, laws, trials) : null;
      if (remaining == 0 && reusable == null) {
        markIncomplete();
        trace.budgetSkippedTrials++;
        allConsidered = false;
        var skipped = preparations.computeIfAbsent(trial, k -> new PreparationMass());
        skipped.complete = false;
        skipped.firstKnown = false;
        continue;
      }
      var intents = entry.getValue();
      boolean prepares = intents.stream().anyMatch(Choice::preparation);
      var action =
          move.socketIndex() == null ? move.action() : move.action() + "@" + move.socketIndex();
      // 고정된 적중 단계는 해당 번호의 모든 티어만 열거한다. 전이 법칙은 여전히 전체 작업대 후보를 분모로 쓴다.
      boolean replayHit = move.equals(selected) && !selectedTargets.isEmpty();
      var preparation = preparations.computeIfAbsent(trial, k -> new PreparationMass());
      Law law;
      if (reusable != null) law = reusable;
      else if (repeat
          && move.omens().isEmpty()
          && RecipeMoves.baseMove(move).action().equals(WorkbenchCurrency.CHAOS.name())) {
        // 무제한은 지정 번호가 나올 때만 멈추고, 구형 유한 반복은 원래의 동순위 적중 규칙을 보존한다.
        // 시작 M/H의 제거는 관측 결과 lost에 남긴다. 새 목표 전에 기존 M/H가 빠져도 반복은 이어진다.
        var interested = new HashSet<String>();
        for (var intent : intents)
          interested.addAll(
              intent.purpose() == Purpose.LOW_CHAOS
                  ? intent.eligibleTiers()
                  : allowed.get(intent.target()));
        preparation.chaosTargetTiers.addAll(interested);
        interested.addAll(protectedIds);
        var bounded =
            BoundedChaosRepeat.calculate(
                simulator,
                transitions,
                item,
                WorkbenchCurrency.valueOf(move.action()),
                move.omens(),
                interested,
                protectedIds,
                chaosLimit,
                remaining,
                prior.witness.chaosDummy);
        law = bounded.hits();
        firstLaws.put(trial, bounded.firstHits());
        preparation.firstKnown &= bounded.firstHits().complete();
        remaining -= Math.max(1, bounded.work());
      } else if (move.action().equals(WorkbenchCurrency.DIVINE.name()) && move.omens().isEmpty()) {
        law = terminalDivine ? terminalDivineLaw(item) : divineLaw(item);
      } else if (requestedFracture != null
          && move.omens().isEmpty()
          && move.action().equals(WorkbenchCurrency.FRACTURING.name())) {
        law = transitions.requestedFracture(item, requestedFracture);
        remaining -= Math.max(1, law.outcomes().size());
      } else {
        var interested = replayHit ? selectedTargets : targets;
        if (move.action().equals(WorkbenchCurrency.ESSENCE_BREACH.name())
            && intents.stream().anyMatch(c -> c.target() == 0)) {
          interested = new HashSet<>(interested);
          interested.add(QualityLimitRules.BREACH_ID);
        }
        // Single Chaos retains only hits on the L tiers this action is trying to acquire.
        if (intents.stream()
                .allMatch(c -> c.purpose() == Purpose.LOW_EXALT || c.purpose() == Purpose.LOW_CHAOS)
            || intents.stream()
                .allMatch(c -> c.purpose() == Purpose.QUALITY_CAP_REMOVAL && c.target() > 0)
            || intents.stream()
                .anyMatch(
                    c ->
                        c.purpose() == Purpose.BONE
                            || c.purpose() == Purpose.LOW_REVEAL
                            || c.purpose() == Purpose.DESECRATION
                            || c.purpose() == Purpose.QUALITY_CLEANUP_REVEAL)) {
          interested = new HashSet<>();
          for (var intent : intents) interested.addAll(intent.eligibleTiers());
          if (replayHit) interested.retainAll(selectedTargets);
          if (!revealToRestore.isEmpty()
              && (boneIds.contains(move.action()) || move.action().equals("REVEAL")))
            interested.retainAll(revealToRestore);
        }
        if (intents.stream().anyMatch(c -> c.purpose() == Purpose.BONE)) {
          law =
              transitions.prepareBone(
                  item,
                  action,
                  Set.copyOf(move.omenIds()),
                  interested,
                  remaining,
                  before.size() + 1 < allowed.size());
          remaining -= Math.max(1, law.outcomes().size());
        } else {
          boolean foldRegal =
              RecipeMoves.baseMove(move).action().equals(WorkbenchCurrency.REGAL.name())
                  && plainRegalItem(item)
                  && ((singleBaseChaos
                          && before.isEmpty()
                          && intents.stream().allMatch(c -> c.purpose() == Purpose.LOW_PREPARATION))
                      || (canFinishAtRegal() && before.size() == allowed.size()));
          law =
              cachedSuccessors(
                  item,
                  action,
                  move.omens(),
                  interested,
                  prepares && !replayHit,
                  foldRegal,
                  fixedSteps == null
                      && intents.stream()
                          .anyMatch(c -> c.purpose() == Purpose.FILL_REPLACEMENT_SIDE),
                  qualityFinished
                      && intents.stream()
                          .allMatch(c -> c.purpose() == Purpose.FILL_REPLACEMENT_SIDE)
                      && canFinishWithFill(item, before, intents));
        }
      }
      var actionTrace = trace.actions.computeIfAbsent(move.action(), ignored -> new ActionTrace());
      actionTrace.trials++;
      if (law.unverifiedReason() != null)
        trace.unverifiedTransitions.merge(move.action(), 1, Integer::sum);
      actionTrace.outcomes += law.outcomes().size();
      preparation.complete &= law.complete();
      for (var intent : intents) {
        if (intent.purpose() == Purpose.FILL_REPLACEMENT_SIDE)
          preparation.fillMaterials.addAll(intent.eligibleTiers());
      }
      if (move.action().equals(WorkbenchCurrency.DIVINE.name()))
        divine.add(prior.weight.exact(), law, matchesGoal);
      // 보유 목표가 모두 채워진 지정 분열에서 제왕의 모든 적격 결과는 다음 단계로 이어진다.
      boolean upgradesForFracture =
          requestedFracture != null
              && before.containsValue(requestedFracture)
              && before.size() == allowed.size()
              && RecipeMoves.baseMove(move).action().equals(WorkbenchCurrency.REGAL.name());
      if (prepares
          && !replayHit
          && !upgradesForFracture
          && intents.stream().noneMatch(c -> c.purpose() == Purpose.FRACTURE_PREPARATION))
        countDummyMisses(preparation, item, before, prior.weight, law, intents);

      if (!law.complete()) markIncomplete();
      laws.put(trial, law);
      if (!protectedIds.isEmpty()
          && Collections.disjoint(law.removableModifierIds(), protectedIds)) {
        for (Choice c : intents) {
          // 분열은 기존 목표의 보호 여부만 바꾸며 같은 번호의 소멸·품질 작업을 대체하지 않는다.
          if (c.purpose() == Purpose.FRACTURE) continue;
          if (law.outcomes().stream()
              .anyMatch(
                  o ->
                      (!c.move().omens().contains(WorkbenchOmen.WHITTLING)
                              || RecipeMoves.HiddenSlotLoss.between(item, o.state())
                                  != RecipeMoves.HiddenSlotLoss.LAST)
                          && reaches(c, item, before, o, protectedIds, true, null)))
            safeTargets.add(c.target());
        }
      }
    }
    if (selected == null) {
      for (var entry : trials.entrySet()) {
        var trial = entry.getKey();
        var move = trial.move();
        var cheaper = move.withoutDirection();
        if (cheaper == move) continue;
        var simpler = new Trial(cheaper, trial.target());
        var law = laws.get(trial);
        // 제거 후보·전이 질량뿐 아니라 준비 목적과 다음 화폐까지 일치해야 중복이다.
        var simplerChoices = trials.getOrDefault(simpler, List.of());
        boolean same =
            law != null
                && law.complete()
                && law.equals(laws.get(simpler))
                && (previousSlot == null
                    || previousSlot.replacements().contains(move)
                        == previousSlot.replacements().contains(cheaper))
                && entry.getValue().size() == simplerChoices.size()
                && entry.getValue().stream()
                    .allMatch(c -> simplerChoices.contains(c.withMove(cheaper)));
        if (same) equivalentDirections.merge(move, 1, Integer::sum);
      }
    }
    for (var entry : laws.entrySet()) {
      var trial = entry.getKey();
      var move = trial.move();
      if (selected != null && !selected.equals(move)) continue;
      var law = entry.getValue();
      boolean safe = Collections.disjoint(law.removableModifierIds(), protectedIds);
      if (!safe && !allConsidered) {
        preparations.get(trial).complete = false;
        preparations.get(trial).firstKnown = false;
        continue;
      }
      var intents =
          trials.get(trial).stream()
              .filter(c -> safe || !safeTargets.contains(c.target()))
              .toList();
      // 확인되지 않은 안전 대안이 있으면 불가피한 L 위험이라고 단정할 수 없다.
      if (!safe
          && laws.entrySet().stream()
              .anyMatch(
                  other ->
                      !other.getValue().complete()
                          && Collections.disjoint(
                              other.getValue().removableModifierIds(), protectedIds)
                          && trials.get(other.getKey()).stream()
                              .anyMatch(
                                  candidate ->
                                      candidate.purpose() != Purpose.FRACTURE
                                          && intents.stream()
                                              .anyMatch(
                                                  intent ->
                                                      intent.target() == candidate.target())))) {
        preparations.get(trial).complete = false;
        preparations.get(trial).firstKnown = false;
        continue;
      }
      if (move.omens().contains(WorkbenchOmen.WHITTLING))
        omenParents
            .computeIfAbsent(move, k -> new ArrayList<>())
            .add(new OmenParent(prior, before, protectedIds, intents));
      boolean bounded = firstLaws.containsKey(trial);
      boolean preparingFirstChaos =
          (sameFirstChaosTargets || singleBaseChaos)
              && !intents.isEmpty()
              && intents.stream().allMatch(c -> c.purpose() == Purpose.LOW_PREPARATION);
      Integer maxUses = bounded ? chaosLimit : null;
      boolean repeatUntilHit = bounded && chaosLimit == null;
      var preparation = preparations.get(trial);
      if (law.complete()) preparation.covered = preparation.covered.plus(prior.weight);
      if (bounded) {
        var firstLaw = firstLaws.get(trial);
        if (firstLaw.complete())
          preparation.firstCovered = preparation.firstCovered.plus(prior.weight);
        for (var outcome : firstLaw.outcomes()) {
          var firstWeight = transitionMass(prior.weight, outcome);
          if (!firstLaw.complete())
            preparation.firstCovered = preparation.firstCovered.plus(firstWeight);
          var step =
              observed(
                  move,
                  item,
                  before,
                  protectedIds,
                  intents,
                  outcome,
                  null,
                  maxUses,
                  repeatUntilHit,
                  false);
          if (step != null) preparation.firstWeights.merge(step, firstWeight, RevealTierMass::plus);
        }
      }
      boolean filling =
          intents.stream().anyMatch(c -> c.purpose() == Purpose.FILL_REPLACEMENT_SIDE);
      boolean finalFill = filling && qualityFinished && canFinishWithFill(item, before, intents);
      boolean hasFollowup = intents.stream().anyMatch(c -> c.followup() != null);
      boolean finishingRegal =
          canFinishAtRegal()
              && RecipeMoves.baseMove(move).action().equals(WorkbenchCurrency.REGAL.name())
              && plainRegalItem(item);
      var originalBoard = prior.witness;
      while (fixedSteps == null
          && originalBoard.parent != null
          && !originalBoard
              .state()
              .installedAugments()
              .equals(originalBoard.parent.state().installedAugments())) {
        originalBoard = originalBoard.parent;
      }
      var older = originalBoard.state();
      boolean addedSuffix =
          originalBoard != prior.witness
              && AugmentCraftingRules.suffixBonus(item) > AugmentCraftingRules.suffixBonus(older);
      boolean addedCraft =
          originalBoard != prior.witness
              && AugmentCraftingRules.craftedLimit(item) > AugmentCraftingRules.craftedLimit(older);
      for (var outcome : law.outcomes()) {
        var weight = transitionMass(prior.weight, outcome);
        if (!law.complete()) preparation.covered = preparation.covered.plus(weight);
        if (move.socketIndex() == null
            && addedSuffix
            && !(move.action().equals(WorkbenchCurrency.DIVINE.name()) && needsSuffixRune(item))
            && slots.slots(outcome.state()).usedSuffixes() <= slots.slots(older).maxSuffixes())
          continue;
        if (move.socketIndex() == null
            && addedCraft
            && outcome.state().explicits().stream()
                    .filter(m -> AugmentCraftingRules.crafted(m, simulator.catalog()))
                    .count()
                <= AugmentCraftingRules.craftedLimit(older)) continue;
        boolean dummy =
            disposableChaosSlot(item, outcome.state(), intents)
                || (prior.witness.chaosDummy
                    && !bounded
                    && outcome.state().explicits().equals(item.explicits()));
        // 같은 실물 결과의 관측·더미·우연 적중 판정만 후속 에센스 계획을 공유한다.
        var plans = hasFollowup ? new FollowupPlans(simulator, outcome.state()) : null;
        var step =
            observed(
                move,
                item,
                before,
                protectedIds,
                intents,
                outcome,
                plans,
                maxUses,
                repeatUntilHit,
                dummy);
        if (step == null || (step.tieredExalt() && step.acquired().isEmpty())) continue;
        // 예약 복구용 뼈가 이미 맞춘 목표를 지우면 해당 결과는 실패다. 성공 분모에는 실제 제거 위험을 남긴다.
        if (!revealToRestore.isEmpty() && boneIds.contains(move.action()) && !step.lost().isEmpty())
          continue;
        var reservation = move.action().equals("REVEAL") ? Set.<String>of() : revealToRestore;
        if (previousSlot != null && previousSlot.replacements().contains(move)) {
          boolean removed = outcome.removedModifierIds().contains(previousSlot.modifierId());
          // 엑잘에서 적중한 옵션을 유지하거나 희생하는 두 이력에 같은 결과를 두 번 넣지 않는다.
          if (previousSlot.filler() == EssenceFiller.RETAINED_HIT && removed
              || previousSlot.filler() == EssenceFiller.SACRIFICED_HIT && !removed) continue;
          if (previousSlot.filler() == EssenceFiller.PROTECTIVE_DONOR
              && !Collections.disjoint(before.values(), outcome.removedModifierIds())) continue;
          if (previousSlot.filler() == EssenceFiller.NON_GOAL && !removed) {
            if (!step.consumedDesecratedSlot()
                && !recoverableEssenceLoss(step, before, outcome, previousSlot.modifierId()))
              continue;
            // 기존 M/H가 지워졌어도 미공개 슬롯의 예약은 유지하고, 같은 베이스에서 재획득 후 드러낸다.
            if (reservation.isEmpty()) {
              if (previousReservation == null) {
                var beforeExalt = prior.witness.parent.state();
                previousReservation =
                    moves.reservedHiddenTiers(beforeExalt, card, held(beforeExalt));
              }
              if (previousReservation.isEmpty()) continue;
              reservation = previousReservation;
            }
          }
        }

        var slot =
            hasFollowup
                ? essenceSlot(
                    item, before, protectedIds, outcome, intents, !step.acquired().isEmpty(), plans)
                : null;
        trace.actions.get(move.action()).accepted++;
        if (slot != null && !step.tieredExalt()) {
          var staged = new Step(move, List.of(), List.of(), null, null).asDummy();
          var group = children.computeIfAbsent(staged, ignored -> new Distribution(preparation));
          group.complete &= parentComplete && law.complete();
          group.add(
              outcome.state(),
              weight,
              prior.witness,
              sacrificialKey(item, outcome.state(), slot, reservation, prior.exactItem, plans),
              false,
              false,
              prior.exactItem);
          if (!filling && step.acquired().isEmpty()) continue;
        }
        if (filling) slot = null; // the independent fill can keep either of its new affixes
        if (repeatUntilHit) preparation.repeatHits = preparation.repeatHits.plus(weight);
        var child =
            children.computeIfAbsent(step, ignored -> new Distribution(preparations.get(trial)));
        child.complete &= parentComplete && law.complete();

        boolean luckyHit =
            !filling
                && !step.acquired().isEmpty()
                && intents.stream()
                    .noneMatch(
                        c ->
                            step.acquired().contains(c.target())
                                && (!c.preparation() || c.purpose() == Purpose.DIRECT_UPGRADE)
                                && reaches(c, item, before, outcome, protectedIds, false, plans));
        var key =
            childKey(
                outcome.state(),
                preparingFirstChaos,
                finishingRegal && before.size() + step.acquired().size() == allowed.size());
        if (finalFill && slot == null && step.acquired().isEmpty()) {
          var terminal = stateGroups.terminalKey(outcome.state());
          if (terminal != null) key = new StateKey(terminal, 0);
        }
        if (slot != null || !reservation.isEmpty())
          key =
              new StateKey(
                  key.item(),
                  key.disposableCount(),
                  slot == null
                      ? null
                      : new EssenceSlot(
                          slot.modifierId(), slot.replacements(), EssenceFiller.RETAINED_HIT),
                  reservation);
        if (fixedSteps == null
            && slot == null
            && !reservation.isEmpty()
            && boneIds.contains(move.action()))
          key = finalRevealKey(outcome.state(), key, reservation);
        // 이 그룹은 더미만 제거한 실물 작업대 분기가 엑잘 전 상태로 정확히 돌아오는 것을 검증했다.
        boolean exact =
            prior.exactItem
                || (previousSlot != null
                    && previousSlot.exactBeforeExalt()
                    && outcome.removedModifierIds().contains(previousSlot.modifierId()));
        child.add(outcome.state(), weight, prior.witness, key, luckyHit, dummy, exact);
      }
    }
  }

  /** 같은 부모의 완전한 무징조 제거 풀이 한쪽에만 있으면 방향 지정의 작업대 확률이 이미 결정돼 있다. */
  private Law knownEssenceDirection(
      ItemState item, Trial trial, Map<Trial, Law> laws, Map<Trial, List<Choice>> trials) {
    var move = trial.move();
    if (move.omens().size() != 1 || !Step.replacementEssence(move.action())) return null;
    var omen = move.omens().iterator().next();
    if (omen != WorkbenchOmen.SINISTRAL_CRYSTALLISATION
        && omen != WorkbenchOmen.DEXTRAL_CRYSTALLISATION) return null;
    var currency = WorkbenchCurrency.valueOf(move.action());
    if (currency.replacementEssenceModifiers().isEmpty()
        || (currency.minimumModifierLevel() > 0 && !omen.supportsTieredCurrency())) return null;
    var simpler = new Trial(move.withoutDirection(), trial.target());
    var plain = laws.get(simpler);
    if (plain == null
        || !plain.complete()
        || plain.outcomes().isEmpty()
        || plain.removableModifierIds().isEmpty()
        || !item.desecrated().isEmpty()) return null;
    var choices = trials.get(trial);
    var plainChoices = trials.get(simpler);
    if (choices.size() != plainChoices.size()
        || choices.stream().anyMatch(c -> !plainChoices.contains(c.withMove(simpler.move()))))
      return null;
    var sides = EnumSet.noneOf(AffixType.class);
    var catalog = simulator.forItem(item).catalog();
    for (var id : plain.removableModifierIds())
      sides.add(catalog.find(id).orElseThrow().affixType());
    if (sides.size() != 1) return null;
    return sides.contains(omen.affix()) ? plain : new Law(List.of(), true, Set.of());
  }

  /** 뼈의 방향과 제거 결과를 실물로 평가한 뒤, 예약한 마지막 공개와 수치 조정이 동일한 상태만 묶는다. */
  private StateKey finalRevealKey(ItemState next, StateKey original, Set<String> reserved) {
    if (!card.rarities().contains(next.rarity())
        || next.desecrated().size() != 1
        || next.desecrated().getFirst().modifierId() != null
        || next.observations() != null
        || next.sanctification() != null
        || !next.installedAugments().isEmpty()
        || (minimumQuality != null
            && (!Objects.equals(minimumQuality, 40)
                || !qualityHeld(next, qualityCatalyst)
                || QualityLimitRules.hasBreach(next)))) return original;
    var comparison = stateGroups.terminalKey(next);
    if (comparison == null) return original;
    var acquired = held(next);
    if (acquired.size() + 1 != allowed.size()) return original;
    var lastGoal =
        allowed.entrySet().stream()
            .filter(e -> !acquired.containsKey(e.getKey()))
            .findFirst()
            .orElseThrow();
    if (!lastGoal.getValue().containsAll(reserved)) return original;
    var tier = transitions.singleRevealTier(next, reserved);
    return tier == null ? original : new StateKey(comparison, 0, null, reserved, tier);
  }

  /** 같은 쪽 더미와 미공개 슬롯이 모두 남고, 작업대가 실제로 기존 M/H를 지운 세 번째 결과인지 검사한다. */
  private boolean recoverableEssenceLoss(
      Step step, Map<Integer, String> before, Outcome outcome, String dummyId) {
    if (step.lost().isEmpty()) return false;
    var catalog = simulator.catalog();
    var side = catalog.find(dummyId).orElseThrow().affixType();
    if (outcome.state().desecrated().stream()
        .noneMatch(slot -> slot.modifierId() == null && slot.side() == side)) return false;
    for (var goal : card.options()) {
      if (!step.lost().contains(goal.number())) continue;
      var id = before.get(goal.number());
      if (!outcome.removedModifierIds().contains(id)
          || catalog.find(id).orElseThrow().affixType() != side
          || goal.tiers().get(id).stream()
              .noneMatch(
                  source ->
                      source.frequency() == RouteCards.Frequency.M
                          || source.frequency() == RouteCards.Frequency.H)) return false;
    }
    return true;
  }

  /** 같은 엑잘 전후의 실물과 같은 교체 후보라면 다음 작업대 검증 결과도 같다. */
  private record StagedDraw(ItemState before, ItemState staged, Set<Move> replacements) {}

  /** 요청 내에서 최근 더미 준비의 검증 결과만 공유한다. 빈 맵은 그룹화할 수 없다는 뜻이다. */
  private final LinkedHashMap<StagedDraw, Map<Move, Sacrifice>> stagedDraws =
      new LinkedHashMap<>(128, .75f, true);

  /** 후속 에센스로 엑잘 전 아이템을 복원하는 분기의 대상과 절대 확률을 작업대에서 검증한다. */
  private StateKey sacrificialKey(
      ItemState before,
      ItemState staged,
      EssenceSlot slot,
      Set<String> reserved,
      boolean exactParent,
      FollowupPlans plans) {
    var original = new StateKey(stateGroups.key(staged), 0, slot, reserved);
    // 공개된 훼손은 작업대에서 일반·훼손 표식을 복원하므로 그 슬롯은 자체 상태로 평가한다.
    if (fixedSteps != null
        || slot.filler() != EssenceFiller.NON_GOAL
        || staged.desecrated().stream().anyMatch(hidden -> hidden.modifierId() != null))
      return original;
    var key = new StagedDraw(before, staged, slot.replacements());
    var draws = stagedDraws.get(key);
    if (draws == null) {
      draws = sacrificeDraws(before, staged, slot, plans);
      if (stagedDraws.size() >= 1024) stagedDraws.pollFirstEntry();
      stagedDraws.put(key, draws);
    }
    if (draws.isEmpty()) return original;
    return new StateKey(
        before,
        0,
        new EssenceSlot(null, slot.replacements(), slot.filler(), draws, exactParent),
        reserved);
  }

  /** 더미를 지울 수 있는 각 후속 에센스에 대해 실제 작업대가 지원하는 고정 결과와 제거 분모를 확인한다. */
  private Map<Move, Sacrifice> sacrificeDraws(
      ItemState before, ItemState staged, EssenceSlot slot, FollowupPlans plans) {
    var catalog = simulator.forItem(staged).catalog();
    var side = catalog.find(slot.modifierId()).orElseThrow().affixType();
    // 미공개 슬롯도 지울 수 있다면 더미 생존과 기존 목표 손실까지 개별 판단한다.
    for (var move : slot.replacements()) {
      if (!Step.replacementEssence(move.action())) return Map.of();
      var omen = move.omens().stream().findFirst().orElse(null);
      if (staged.desecrated().stream()
          .anyMatch(hidden -> omen == null || hidden.side() == omen.affix())) return Map.of();
    }
    var sacrifices = new HashMap<Move, Sacrifice>();
    for (var move : slot.replacements()) {
      Sacrifice draw;
      if (staged.desecrated().isEmpty()) {
        var plan = plans.regular.get(move);
        if (plan == null) return Map.of();
        draw =
            sacrificialDraw(
                before,
                side,
                plan.branches(),
                branch -> branch.remaining(),
                branch -> branch.candidates(),
                branch -> branch.probabilityDenominator());
      } else {
        var plan = plans.hidden.get(move);
        if (plan == null) return Map.of();
        draw =
            sacrificialDraw(
                before,
                side,
                plan.branches(),
                branch -> branch.remaining().storedItem(),
                branch -> branch.candidates(),
                branch -> branch.probabilityDenominator());
      }
      if (draw == null) return Map.of();
      sacrifices.put(move, draw);
    }
    return Map.copyOf(sacrifices);
  }

  /** 같은 고정 옵션을 주는 모든 제거 분기에서 더미가 지워지는 절대 확률과 다른 제거 가능 옵션을 확인한다. */
  private static <B> Sacrifice sacrificialDraw(
      ItemState before,
      AffixType side,
      List<B> branches,
      Function<B, ItemState> remainingItem,
      Function<B, List<ModifierDefinition>> candidates,
      ToLongFunction<B> denominator) {
    long donorDenominator = 0;
    String fixedTarget = null;
    int removableOldSlots = 0;
    for (var branch : branches) {
      var possible = candidates.apply(branch);
      if (possible.size() != 1) return null;
      var id = possible.getFirst().id();
      if (fixedTarget != null && !fixedTarget.equals(id)) return null;
      fixedTarget = id;
      var spare = remainingItem.apply(branch);
      if (spare.equals(before)) {
        if (donorDenominator != 0) return null;
        long count = denominator.applyAsLong(branch);
        donorDenominator = count > 0 ? count : branches.size();
      } else {
        // 징조별 L 보호 대안은 제거 분모와 함께 실제로 빠질 수 있는 각 기존 옵션도 비교한다.
        for (int i = 0; i < before.explicits().size(); i++)
          if (!spare.explicits().contains(before.explicits().get(i))) removableOldSlots |= 1 << i;
      }
    }
    return donorDenominator == 0
        ? null
        : new Sacrifice(side, fixedTarget, donorDenominator, removableOldSlots);
  }

  /** 실물 엑잘 결과 하나에 한정해 화폐·징조별 작업대 계획을 재사용한다. 목표 보호와 적격 티어는 호출마다 판정한다. */
  private static final class FollowupPlans {
    /** 이 결과의 증강물과 카탈로그를 적용한 작업대. */
    final WorkbenchSimulator workbench;

    /** 다음 에센스를 적용할 실제 아이템. */
    final ItemState item;

    /** 미공개 슬롯이 있는 아이템에서 검사가 처음 필요할 때 만드는 작업대 상태. */
    AbyssCraftingState abyss;

    /** 일반 작업대에서 확인한 계획. */
    final Map<Move, AutomaticCraftingPlan> regular = new HashMap<>();

    /** 미공개 슬롯 작업대에서 확인한 계획. */
    final Map<Move, AbyssCraftingPlan> hidden = new HashMap<>();

    /** 다른 실물 결과와 계획이 섞이지 않도록 적용할 아이템을 고정한다. */
    FollowupPlans(WorkbenchSimulator simulator, ItemState item) {
      this.workbench = simulator.forItem(item);
      this.item = item;
    }

    /** 같은 결과의 여러 후속 징조가 사용할 미공개 슬롯 상태를 얻는다. */
    AbyssCraftingState abyss() {
      if (abyss == null) abyss = AbyssCraftingState.from(item, workbench.catalog());
      return abyss;
    }

    /** 해당 에센스와 징조의 미공개 슬롯 제거 분기를 처음 조회할 때만 계산한다. */
    AbyssCraftingPlan hiddenPlan(Move move) {
      return hidden.computeIfAbsent(
          move,
          m ->
              workbench.abyssPlan(
                  abyss(), WorkbenchCurrency.valueOf(m.action()), Set.copyOf(m.omenIds())));
    }

    /** 해당 에센스와 징조의 일반 제거 분기를 처음 조회할 때만 계산한다. */
    AutomaticCraftingPlan regularPlan(Move move) {
      return regular.computeIfAbsent(
          move, m -> workbench.recipePlan(item, WorkbenchCurrency.valueOf(m.action()), m.omens()));
    }
  }

  /** 현재 준비로 새로 붙인 한 칸과, 기존 L을 보호하면서 이어갈 에센스를 식별한다. */
  private EssenceSlot essenceSlot(
      ItemState item,
      Map<Integer, String> held,
      Set<String> protectedIds,
      Outcome outcome,
      List<Choice> intents,
      boolean acquiredGoal,
      FollowupPlans plans) {
    var added =
        outcome.state().explicits().stream().filter(m -> !item.explicits().contains(m)).findFirst();
    if (added.isEmpty() || lowIds.contains(added.get().modifierId())) return null;
    var replacements = new HashSet<Move>();
    for (var intent : intents)
      if (intent.followup() != null
          && reaches(intent, item, held, outcome, protectedIds, false, plans))
        replacements.add(intent.followup());
    return replacements.isEmpty()
        ? null
        : new EssenceSlot(
            added.get().modifierId(),
            Set.copyOf(replacements),
            intents.stream().anyMatch(c -> c.purpose() == Purpose.PROTECTIVE_DONOR)
                ? EssenceFiller.PROTECTIVE_DONOR
                : acquiredGoal ? EssenceFiller.SACRIFICED_HIT : EssenceFiller.NON_GOAL);
  }

  /** 모든 목표를 뽑은 제왕 다음에 분열·품질 작업·첫 카오스가 없고, 완료 또는 신성만 남는 카드다. */
  private boolean canFinishAtRegal() {
    return (card.layout() == null || !card.layout().active())
        && !seekFirstChaos
        && minimumQuality == null
        && card.options().size() < 3
        && card.rarities().contains(ItemState.Rarity.RARE);
  }

  /** 마지막 확정 교체 후에는 원래 목표 수치와 최종 신성한 오브의 자격만 남는다. */
  private boolean canFinishWithFill(
      ItemState item, Map<Integer, String> held, List<Choice> choices) {
    if (fixedSteps != null
        || keepForRecovery != null
        || !item.desecrated().isEmpty()
        || held.size() + 1 != allowed.size()
        || (card.layout() != null && card.layout().active())) return false;
    var last =
        card.options().stream()
            .filter(option -> !held.containsKey(option.number()))
            .findFirst()
            .orElseThrow();
    if (!last.tiers().values().stream()
        .flatMap(List::stream)
        .allMatch(source -> source.label().equals("C"))) return false;
    var fills = choices.stream().filter(c -> c.purpose() == Purpose.FILL_REPLACEMENT_SIDE).toList();
    if (fills.isEmpty()) return false;
    var workbench = simulator.forItem(item);
    for (var fill : fills) {
      if (fill.target() != last.number()) return false;
      for (String material : fill.eligibleTiers()) {
        var plan = workbench.recipePlan(item, WorkbenchCurrency.valueOf(material), Set.of());
        if (plan.branches().isEmpty()
            || plan.branches().stream()
                .flatMap(branch -> branch.candidates().stream())
                .anyMatch(candidate -> !last.tiers().containsKey(candidate.id()))) return false;
      }
    }
    return true;
  }

  /** 승급 뒤의 소모·수치 조정이 별도 제작 상태에 영향을 받는 베이스나 아이템은 실물별로 유지한다. */
  private static boolean plainRegalItem(ItemState item) {
    return !BasicJewel.supportedCrafting(item.baseItemId())
        && item.catalystQuality() == null
        && item.sanctification() == null
        && item.observations() == null
        && item.conditions().isEmpty()
        && !item.qualityInfused()
        && item.desecrated().isEmpty()
        && item.installedAugments().isEmpty()
        && item.explicits().stream().noneMatch(m -> m.fractured() || m.crafted());
  }

  /** 제왕으로 목표를 갖췄으면 종료 키를 우선하고, 첫 카오스로 전부 교체할 순수 더미는 개수로 묶는다. */
  private StateKey childKey(ItemState item, boolean preparingFirstChaos, boolean finishedRegal) {
    if (finishedRegal) {
      var terminal = stateGroups.terminalKey(item);
      if (terminal != null) return new StateKey(terminal, 0);
    }
    if (preparingFirstChaos
        && item.rarity() == ItemState.Rarity.RARE
        && !BasicJewel.supportedCrafting(item.baseItemId())
        && item.catalystQuality() == null
        && item.sanctification() == null
        && item.observations() == null
        && item.conditions().isEmpty()
        && !item.qualityInfused()
        && item.desecrated().isEmpty()
        && item.installedAugments().isEmpty()
        && !item.explicits().isEmpty()
        && item.explicits().stream()
            .noneMatch(m -> m.fractured() || m.crafted() || targets.contains(m.modifierId()))) {
      // 마법 단계는 기존 옵션이 제왕 추첨 풀을 바꾸므로 구별한다. 희귀가 된 뒤 이 분기에는 추가 추첨 없이
      // 무조건 한 옵션을 제거하는 행동만 남는다. 마지막 옵션도 제거한 빈 베이스가 카오스 분모다.
      var empty = RecipeStateGroups.withAffixes(item, item.rarity(), List.of());
      return new StateKey(empty, item.explicits().size());
    }
    return new StateKey(stateGroups.key(item), 0);
  }

  /** 같은 원래 분모를 유지하며 확인된 일반 확률 또는 특정 훼손 티어의 조건부 질량을 곱한다. */
  private static RevealTierMass transitionMass(RevealTierMass parent, Outcome outcome) {
    var reveal = outcome.reveal();
    return reveal == null
        ? parent.times(outcome.probability())
        : parent.select(reveal.group(), reveal.tier(), reveal.conditional());
  }

  /** 같은 상태를 만들었어도 보유 옵션이 제거된 뒤 다시 붙었다면 획득 및 제거에 포함한다. */
  private Step observed(
      Move move,
      ItemState item,
      Map<Integer, String> before,
      Set<String> protectedIds,
      List<Choice> intents,
      Outcome outcome,
      FollowupPlans plans,
      Integer maxUses,
      boolean repeatUntilHit,
      boolean dummy) {
    var after = held(outcome.state());
    if ((outcome.state().equals(item)
            && before.equals(after)
            && !move.action().equals(WorkbenchCurrency.DIVINE.name())
            && !move.action().equals(RecipeMoves.QUALITY_WORK)
            && Collections.disjoint(outcome.removedModifierIds(), before.values()))
        || !Collections.disjoint(outcome.removedModifierIds(), protectedIds)) return null;
    var hiddenLoss = RecipeMoves.HiddenSlotLoss.between(item, outcome.state());
    boolean consumedHidden =
        hiddenLoss != RecipeMoves.HiddenSlotLoss.NONE && Step.replacementEssence(move.action());
    boolean whittling = move.omens().contains(WorkbenchOmen.WHITTLING);
    if (intents.stream().noneMatch(c -> c.purpose() == Purpose.LAYOUT_CLEANUP)
        && hiddenLoss.blocks(
            whittling,
            whittling && !Collections.disjoint(before.values(), outcome.removedModifierIds()),
            consumedHidden)) return null;
    if (intents.stream()
        .noneMatch(c -> reaches(c, item, before, outcome, protectedIds, false, plans))) return null;
    if (move.action().equals(WorkbenchCurrency.FRACTURING.name())) {
      if (requestedFracture != null && !hasFracture(outcome.state(), requestedFracture))
        return null;
      var fixed =
          outcome.state().explicits().stream().filter(ModifierInstance::fractured).findFirst();
      return fixed
          .map(
              m ->
                  new Step(move, List.of(), List.of(), null, null)
                      .withFracturedModifier(m.modifierId()))
          .orElse(null);
    }
    if (dummy) {
      // 다음 반복이 바로 제거할 더미의 실제 ID는 물리 상태에만 남긴다.
      after.keySet().retainAll(before.keySet());
    }
    var lost =
        before.entrySet().stream()
            .filter(
                e ->
                    !after.containsKey(e.getKey())
                        || outcome.removedModifierIds().contains(e.getValue()))
            .map(Map.Entry::getKey)
            .toList();
    var acquired =
        after.keySet().stream().filter(n -> !before.containsKey(n) || lost.contains(n)).toList();
    if (whittling
        && acquired.isEmpty()
        && !(outcome.removedModifierIds().contains(QualityLimitRules.BREACH_ID)
            && intents.stream()
                .anyMatch(
                    choice ->
                        choice.purpose() == Purpose.QUALITY_CAP_REMOVAL && choice.target() == 0)))
      return null;
    return new Step(
            move, acquired, lost, maxUses, repeatUntilHit ? intents.getFirst().target() : null)
        .withConsumedDesecratedSlot(consumedHidden);
  }

  /** 첫 카오스 직전에 새로 만든 일반 한 칸은 추첨 목표에 해당해도 그대로 교체한다. 준비에서 확보한 L은 보존한다. */
  private boolean disposableChaosSlot(ItemState before, ItemState after, List<Choice> intents) {
    return intents.stream().anyMatch(c -> c.purpose() == Purpose.LOW_PREPARATION)
        && OneOptionPreparation.ready(after)
        && after.explicits().size() > before.explicits().size()
        && after.explicits().stream()
            .noneMatch(m -> !m.fractured() && lowIds.contains(m.modifierId()));
  }

  /** 저장된 슬롯 확보 재시도는 첫 소멸이 반대쪽 비목표를 제거해 다음 방향 소멸이 여전히 필요한 상태를 재생한다. */
  private void replayOpeningMiss(
      List<Choice> choices, ItemState item, Map<Integer, String> held, Move selected, Move next) {
    var retried = new HashSet<Integer>();
    boolean otherIntent = false;
    for (var choice : choices) {
      if (!choice.move().equals(next)) continue;
      if (choice.purpose() == Purpose.OPEN_SLOT) retried.add(choice.target());
      else otherIntent = true;
    }
    if (retried.isEmpty()) return;
    var side = next.omens().iterator().next().affix();
    var offSide = new HashSet<String>();
    for (var mod : item.explicits()) {
      if (!mod.fractured()
          && !held.containsValue(mod.modifierId())
          && simulator.catalog().find(mod.modifierId()).orElseThrow().affixType() != side)
        offSide.add(mod.modifierId());
    }
    for (int i = 0; i < choices.size(); i++) {
      var intent = choices.get(i);
      if (!intent.move().equals(selected)
          || intent.purpose() != Purpose.OPEN_SLOT
          || !retried.contains(intent.target())) continue;
      // 다음 소멸에 별도 목적도 있다면 첫 소멸이 원래 슬롯을 연 실제 결과도 유지한다.
      var eligible = new HashSet<>(offSide);
      if (otherIntent) eligible.addAll(intent.eligibleTiers());
      choices.set(
          i,
          new Choice(
              intent.target(), selected, true, null, Purpose.OPEN_SLOT, Set.copyOf(eligible)));
    }
  }

  /** 기본 등급 경로에서 합법이었던 한 행동만 선택 등급으로 교체한다. 위험한 제거의 L 보호 여부를 검증할 대안만 함께 둔다. */
  private static LinkedHashMap<Move, List<Choice>> forReplay(
      Map<Move, List<Choice>> choices, Move selected, boolean protectsLow, String originalAction) {
    var selectedBase = RecipeMoves.baseMove(selected);
    var original =
        originalAction == null
            ? null
            : new Move(
                originalAction, selected.omens(), selected.socketIndex(), selected.boneOmens());
    if (original == null) {
      if (choices.containsKey(selected)) original = selected;
      else if (choices.containsKey(selectedBase)) original = selectedBase;
      else
        original =
            choices.keySet().stream()
                .filter(m -> RecipeMoves.baseMove(m).equals(selectedBase))
                .findFirst()
                .orElse(null);
    }
    var candidateIntents = choices.getOrDefault(original, List.of());
    var intents =
        candidateIntents.isEmpty()
                && selected.action().contains("_")
                && (!selected.boneOmens().isEmpty() || selected.action().startsWith("Ancient_"))
            ? choices.values().stream()
                .flatMap(List::stream)
                .filter(
                    c ->
                        c.purpose() == Purpose.BONE
                            && c.move()
                                .action()
                                .substring(c.move().action().indexOf('_') + 1)
                                .equals(
                                    selected
                                        .action()
                                        .substring(selected.action().indexOf('_') + 1)))
                .distinct()
                .toList()
            : candidateIntents;
    var replay = new LinkedHashMap<Move, List<Choice>>();
    if (intents.isEmpty()) return replay;
    replay.put(selected, intents);
    if (!protectsLow) return replay;
    for (var entry : choices.entrySet()) {
      var move = entry.getKey();
      if (RecipeMoves.baseMove(move).equals(selectedBase)) continue;
      var alternatives =
          entry.getValue().stream()
              .filter(c -> intents.stream().anyMatch(i -> i.target() == c.target()))
              .toList();
      if (alternatives.isEmpty()) continue;
      if (RecipeMoves.baseMove(move).action().equals(selectedBase.action()))
        move = new Move(selected.action(), move.omens(), move.socketIndex(), move.boneOmens());
      replay.computeIfAbsent(move, k -> new ArrayList<>()).addAll(alternatives);
    }
    return replay;
  }

  /** 보호·후속 제작 필터보다 먼저, 제거 없는 승급·옵션 추가에서 새 목표가 붙지 않은 질량을 계산한다. */
  private void countDummyMisses(
      PreparationMass prep,
      ItemState item,
      Map<Integer, String> held,
      RevealTierMass prior,
      Law law,
      List<Choice> intents) {
    if (law.outcomes().isEmpty() || !law.removableModifierIds().isEmpty()) return;
    var first = law.outcomes().getFirst().state();
    if (first.rarity() == item.rarity() && first.explicits().size() <= item.explicits().size())
      return;
    prep.dummy = true;
    prep.eligible = sum(prep.eligible, prior.exact());
    boolean essencePreparation = intents.stream().anyMatch(c -> c.followup() != null);
    for (var outcome : law.outcomes()) {
      if (essencePreparation
          && outcome.state().explicits().stream()
              .noneMatch(m -> lowIds.contains(m.modifierId()) && !item.explicits().contains(m))) {
        prep.essenceFillerMass = prep.essenceFillerMass.plus(transitionMass(prior, outcome));
      }
      if (disposableChaosSlot(item, outcome.state(), intents)
          || outcome.state().explicits().stream()
              .noneMatch(
                  m -> targets.contains(m.modifierId()) && !held.containsValue(m.modifierId()))) {
        prep.missedProof = prep.missedProof.plus(transitionMass(prior, outcome));
      }
    }
  }

  /** 룬 장착이 필요한 다음 제작 행위를 판정한다. */
  private boolean usesInstalledRune(ItemState item, String rune, Choice c) {
    if (c.move().action().startsWith("ARTIFICER+") || c.move().socketIndex() != null) return false;
    if (rune.equals("Legacy_of_Serles_Grit"))
      return c.move().action().equals("BLACKSMITHS_WHETSTONE");
    if (rune.equals("Astrids_Creativity")) {
      if (Step.replacementEssence(c.move().action())) return true;
      return card.options().stream()
          .filter(option -> option.number() == c.target())
          .flatMap(option -> option.tiers().values().stream())
          .flatMap(Collection::stream)
          .anyMatch(source -> source.label().equals("C") && c.move().action().equals(source.id()));
    }
    if (rune.equals("Serles_Triumph")) {
      if (c.move().action().equals(WorkbenchCurrency.DIVINE.name())) return needsSuffixRune(item);
      return c.target() > 0
          && allowed.get(c.target()).stream()
              .anyMatch(
                  id ->
                      simulator
                          .catalog()
                          .find(id)
                          .map(d -> d.affixType() == AffixType.SUFFIX)
                          .orElse(false));
    }
    if (!augmentIds.getOrDefault(c.target(), Set.of()).contains(rune)) return false;
    return switch (RecipeMoves.baseMove(c.move()).action()) {
      case "REGAL", "EXALTED", "CHAOS", "TRANSMUTATION", "AUGMENTATION" -> true;
      default -> false;
    };
  }

  private boolean needsSuffixRune(ItemState item) {
    return card.layout() != null
        && card.layout().minFreeSuffixes() != null
        && slots.slots(item).remainingSuffixes()
                - AugmentCraftingRules.effect("Serles_Triumph").suffixBonus()
            < card.layout().minFreeSuffixes();
  }

  private boolean reaches(
      Choice choice,
      ItemState parent,
      Map<Integer, String> before,
      Outcome outcome,
      Set<String> protectedIds,
      boolean requireSafeFollowup,
      FollowupPlans plans) {
    // 동률 시도는 허용하되 실제로 보유 목표를 지운 절사는 재부착해도 실패다. 안전한 대안 검사에도 같은 조건을 쓴다.
    if (choice.move().omens().contains(WorkbenchOmen.WHITTLING)
        && !RecipeMoves.allowsWhittlingRemoval(
            !Collections.disjoint(before.values(), outcome.removedModifierIds()), false))
      return false;
    if (!RecipeMoves.permits(
        choice, before, held(outcome.state()), outcome.removedModifierIds(), lowIds)) return false;

    if (choice.target() == 0
        && choice.move().socketIndex() != null
        && RecipeMoves.runeId(choice.move().action()).equals("Serles_Triumph"))
      return slots.slots(outcome.state()).remainingSuffixes() >= card.layout().minFreeSuffixes();
    if (choice.purpose() == Purpose.FILL_REPLACEMENT_SIDE) return true;
    if (choice.purpose() == Purpose.LAYOUT_CLEANUP) {
      return Collections.disjoint(outcome.removedModifierIds(), before.values())
          && card.layout().violations(outcome.state(), simulator.forItem(outcome.state()).catalog())
              < card.layout().violations(parent, simulator.forItem(parent).catalog());
    }
    if (choice.purpose() == Purpose.QUALITY_CLEANUP_REVEAL) {
      var catalog = simulator.forItem(parent).catalog();
      var prior = AbyssCraftingState.from(parent, catalog);
      var next = AbyssCraftingState.from(outcome.state(), catalog);
      return WhittlingRecovery.OMEN_COMBINATIONS.stream()
          .anyMatch(
              omens -> {
                var priorPool = prior.chaosRemovalCandidates(omens, catalog);
                var nextPool = next.chaosRemovalCandidates(omens, catalog);
                return canRemoveQualityCap(nextPool)
                    && (!canRemoveQualityCap(priorPool) || nextPool.size() < priorPool.size());
              });
    }
    boolean removedCap = outcome.removedModifierIds().contains(QualityLimitRules.BREACH_ID);
    if (choice.purpose() == Purpose.QUALITY_CAP_REMOVAL
        || choice.purpose() == Purpose.FINAL_WHITTLING) {
      if (choice.purpose() == Purpose.QUALITY_CAP_REMOVAL && !removedCap) return false;
      if (choice.purpose() == Purpose.FINAL_WHITTLING && remainingDonor(outcome.state()) != null)
        return false;
      if (choice.target() == 0)
        return Collections.disjoint(before.values(), outcome.removedModifierIds());
      return outcome.state().explicits().stream()
          .anyMatch(
              m ->
                  choice.eligibleTiers().contains(m.modifierId())
                      && !before.containsValue(m.modifierId()));
    }
    if (Objects.equals(minimumQuality, 40)
        && removedCap
        && !(choice.move().omens().isEmpty()
            && RecipeMoves.baseMove(choice.move()).action().equals("CHAOS"))) return false;
    if (choice.purpose() == Purpose.QUALITY_CLEAR || choice.purpose() == Purpose.OPEN_SLOT) {
      return !Collections.disjoint(choice.eligibleTiers(), outcome.removedModifierIds());
    }
    if (!choice.preparation()) {
      return outcome.state().explicits().stream()
          .anyMatch(
              m ->
                  intendedTiers(choice).contains(m.modifierId())
                      && (!before.containsKey(choice.target())
                          || outcome.removedModifierIds().contains(before.get(choice.target()))));
    }
    if (choice.purpose() == Purpose.FRACTURE_PREPARATION)
      return simulator
          .forItem(outcome.state())
          .availability(outcome.state(), WorkbenchCurrency.FRACTURING, Set.of())
          .available();
    if (fixedSteps != null
        && choice.move().omens().contains(WorkbenchOmen.GREATER_EXALTATION)
        && outcome.state().desecrated().stream().anyMatch(slot -> slot.modifierId() == null))
      return true;
    if (fixedSteps != null
        && requestedFracture != null
        && card.options().size() < 3
        && choice.target() == 0
        && choice.followup() == null) return true;
    // 엑잘이 마지막 명시 칸에 목표 대신 더미를 붙이면 이 분기는 실패다. 미공개 훼손 칸도 점유에 포함한다.
    if (choice.followup() == null
        && RecipeMoves.baseMove(choice.move()).action().equals(WorkbenchCurrency.EXALTED.name())
        && outcome.state().explicits().stream()
            .noneMatch(
                m -> targets.contains(m.modifierId()) && !before.containsValue(m.modifierId()))) {
      var capacity = slots.slots(outcome.state());
      if (capacity.remainingPrefixes() == 0 && capacity.remainingSuffixes() == 0) return false;
    }
    if (choice.followup() == null) return true;
    var next = outcome.state();
    var followup = choice.followup();
    if (next.desecrated().stream().anyMatch(slot -> slot.modifierId() == null)) {
      AbyssCraftingState abyss;
      AbyssCraftingPlan plan;
      if (plans == null) {
        var workbench = simulator.forItem(next);
        abyss = AbyssCraftingState.from(next, workbench.catalog());
        plan =
            workbench.abyssPlan(
                abyss,
                WorkbenchCurrency.valueOf(followup.action()),
                Set.copyOf(followup.omenIds()));
      } else {
        abyss = plans.abyss();
        plan = plans.hiddenPlan(followup);
      }
      if (requireSafeFollowup
          && plan.branches().stream()
              .anyMatch(branch -> !keepsProtected(branch.remaining().knownItem(), protectedIds)))
        return false;
      return plan.available()
          && plan.branches().stream()
              .anyMatch(
                  b ->
                      // 준비한 일반 더미가 교체되는 분기에 실제 목표가 붙어야 한다.
                      // 미공개 슬롯 자체를 쓰는 직접 에센스는 별도 행동으로 탐색한다.
                      b.removedSlotId() != null
                          && abyss.slots().stream()
                              .anyMatch(
                                  slot ->
                                      slot.id().equals(b.removedSlotId())
                                          && slot.modifier() != null)
                          && keepsProtected(b.remaining().knownItem(), protectedIds)
                          && b.candidates().stream()
                              .anyMatch(m -> intendedTiers(choice).contains(m.id())));
    }
    var plan =
        plans == null
            ? simulator
                .forItem(next)
                .recipePlan(next, WorkbenchCurrency.valueOf(followup.action()), followup.omens())
            : plans.regularPlan(followup);
    if (requireSafeFollowup
        && plan.branches().stream()
            .anyMatch(branch -> !keepsProtected(branch.remaining(), protectedIds))) return false;
    return plan.status() == com.poe2craft.shared.crafting.domain.AutomaticCraftingPlan.Status.READY
        && plan.branches().stream()
            .anyMatch(
                b ->
                    keepsProtected(b.remaining(), protectedIds)
                        && b.candidates().stream()
                            .anyMatch(m -> intendedTiers(choice).contains(m.id())));
  }

  private static boolean canRemoveQualityCap(List<AbyssCraftingState.Slot> pool) {
    return pool.stream()
        .anyMatch(
            slot ->
                slot.modifier() != null
                    && slot.modifier().modifierId().equals(QualityLimitRules.BREACH_ID));
  }

  /** 작업대가 선택한 제거 이후에도 기존 보호 옵션이 모두 남았는지 검사한다. */
  private static boolean keepsProtected(ItemState item, Set<String> protectedIds) {
    return item.explicits().stream()
        .map(ModifierInstance::modifierId)
        .toList()
        .containsAll(protectedIds);
  }

  /** 품질 상한 준비는 목표 번호 없이도 작업대에서 실제로 붙여야 하는 균열 접두를 검사한다. */
  private Set<String> intendedTiers(Choice choice) {
    return choice.target() == 0
        ? Set.of(QualityLimitRules.BREACH_ID)
        : allowed.get(choice.target());
  }

  /** 해당 카드가 최대 품질 접두 자체를 최종 명시 옵션으로 요구하는지 확인한다. */
  private static boolean requiresQualityCap(RouteCards.Card card) {
    return card.options().stream()
        .anyMatch(o -> o.tiers().containsKey(QualityLimitRules.BREACH_ID));
  }

  /** 추상 품질 작업과 무관하게 실제 아이템에 남은 균열 접두를 검사한다. */
  private static boolean hasQualityCap(ItemState item) {
    return item.explicits().stream()
        .anyMatch(m -> m.modifierId().equals(QualityLimitRules.BREACH_ID));
  }

  private static boolean hasFracture(ItemState item, String modifierId) {
    return item.explicits().stream()
        .anyMatch(m -> m.fractured() && m.modifierId().equals(modifierId));
  }

  /** 실제 시작·후속 아이템이 요청한 종류로 품질 40을 이미 달성했는지 판정한다. */
  private static boolean qualityHeld(ItemState item, WorkbenchCurrency catalyst) {
    if (QualityCurrencyRules.equipment(item.baseItemId())
        && SocketAugments.supports(item.baseItemId(), "Legacy_of_Serles_Grit"))
      return catalyst == null && item.equipmentQuality() != null && item.equipmentQuality() >= 40;
    var quality = item.catalystQuality();
    return quality != null
        && quality.amount() >= 40
        && (catalyst == null || catalyst.catalystType() == quality.type());
  }

  /** 구체적인 명시 옵션을 카드 번호에 투영한다. 시작 목표의 단순 보유는 획득으로 세지 않는다. */
  private Map<Integer, String> held(ItemState item) {
    var result = new TreeMap<Integer, String>();
    for (var opt : card.options())
      for (var instance : item.explicits())
        if (opt.tiers().containsKey(instance.modifierId())
            && (card.layout() == null
                || card.layout().allows(item, simulator.forItem(item).catalog(), instance)))
          result.put(opt.number(), instance.modifierId());
    return result;
  }

  /** 서로 배타적인 두 분기 질량을 더한다. 자료가 없는 분기는 미확정으로 보존한다. */
  private static Fraction sum(Fraction a, Fraction b) {
    return a == null || b == null ? null : a.add(b);
  }

  /** 원래 질량이나 준비 조건부 배수에 미확정 값이 있으면 결과 역시 미확정이다. */
  private static Fraction product(Fraction a, Fraction b) {
    return a == null || b == null ? null : a.multiply(b);
  }

  /** 앞 단계에서 살아 있는 상태에 대한 조건부 비율이다. 분모가 확인되지 않으면 미확정이다. */
  private static Fraction ratio(Fraction value, Fraction denominator) {
    return value == null || denominator == null || denominator.equals(Fraction.ZERO)
        ? null
        : value.divide(denominator);
  }

  /** 정렬·표시할 때만 분수를 실수로 변환한다. */
  static Double decimal(Fraction value) {
    return value == null
        ? null
        : new BigDecimal(value.numerator())
            .divide(new BigDecimal(value.denominator()), MathContext.DECIMAL128)
            .doubleValue();
  }
}
