package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.search.application.AutomaticKernelFactory;
import com.poe2craft.craftingsupport.search.domain.AutomaticCraftingKernel;
import com.poe2craft.craftingsupport.search.domain.AutomaticMethodExecution;
import com.poe2craft.craftingsupport.search.domain.AutomaticMethodGraph;
import com.poe2craft.craftingsupport.search.domain.CertifiedInterval;
import com.poe2craft.craftingsupport.search.domain.ExactMethodRunner.Exit;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingAction;
import com.poe2craft.shared.crafting.domain.AutomaticCurrencyPolicy;
import com.poe2craft.shared.crafting.domain.QualityLimitRules;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.CatalystQuality;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 자동·품질·목표목록 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code fixture}: 검증사례 ({@code GoalDirectedPlannerScenariosTest}).
 *   <li>{@code root}: 시작점 ({@code ItemState}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code quality20NeedsWorkButNoBreachAndRoundTripsTheExactCursor()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code qualityAbove20RequiresCapThenWorkAndCapMayRemain()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다.
 *   <li>{@code alreadyKnownQuality40WithTheCapDoesNotInventAnotherQualityWorkCost()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code qualityPrerequisiteCanReplaceAnAlreadyMatchedAffixAndReacquireItAfterWork()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code knownQualityAloneDoesNotRequireAnUnimplementedAffixScalingProjection()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code oldGoalJsonHasNoNewRequiredFieldAndNewQualityIsValidatedAndPreserved()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
class AutomaticQualityGoalsTest {
  final GoalDirectedPlannerScenariosTest fixture = new GoalDirectedPlannerScenariosTest();
  final ItemState root = fixture.item(ItemState.Rarity.RARE, 82, List.of(fixture.life()));

  @Test
  void quality20NeedsWorkButNoBreachAndRoundTripsTheExactCursor() {
    var goal = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L));
    var kernel = fixture.kernel(root, goal).withQualityGoal(20);
    try (var graph =
        new AutomaticMethodGraph(
            root,
            GoalDirectedPlannerScenariosTest.policy,
            kernel,
            fixture.evaluation(root, goal),
            CertifiedInterval.Precision.standard(),
            64,
            128,
            20000,
            5000)) {
      assertThat(graph.nodes().getFirst().progress().goal()).isEqualTo(GoalFilter.Status.NO_MATCH);
      for (int i = 0; i < 1000 && !graph.finished() && !graph.resourceLimited(); i++) graph.step();
      graph.publishProgress();
      assertThat(graph.nodes())
          .anyMatch(
              n -> n.abstractQuality() == 20 && n.progress().goal() == GoalFilter.Status.MATCH);
      assertThat(graph.methods())
          .noneMatch(
              m ->
                  m.template().initial().stream()
                      .anyMatch(a -> a.currency() == WorkbenchCurrency.ESSENCE_BREACH));
      assertThat(graph.methods())
          .anyMatch(
              m ->
                  m.template().cycle().getFirst().purpose()
                      == AutomaticCurrencyPolicy.Purpose.QUALITY_BASE_CHECKPOINT);
      try (var restored =
          AutomaticMethodGraph.restore(
              graph.checkpoint("quality20"),
              "quality20",
              GoalDirectedPlannerScenariosTest.policy,
              kernel,
              fixture.evaluation(root, goal))) {
        assertThat(restored.nodes()).isEqualTo(graph.nodes());
        assertThat(restored.methods()).isEqualTo(graph.methods());
      }
    }
  }

  @Test
  void qualityAbove20RequiresCapThenWorkAndCapMayRemain() {
    var goal = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L));
    var kernel = fixture.kernel(root, goal).withQualityGoal(30);
    var breach =
        new AutomaticCraftingAction(
            WorkbenchCurrency.ESSENCE_BREACH, Set.of(), AutomaticCurrencyPolicy.Purpose.ORDINARY);
    var work =
        new AutomaticCraftingAction(
            WorkbenchCurrency.ESSENCE_BREACH,
            Set.of(),
            AutomaticCurrencyPolicy.Purpose.QUALITY_CHECKPOINT);
    assertThat(kernel.expand(root, work, 5000).status())
        .isEqualTo(AutomaticCraftingKernel.Status.UNAVAILABLE);
    var law = kernel.expand(root, breach, 5000);
    assertThat(law.status()).isEqualTo(AutomaticCraftingKernel.Status.COMPLETE);
    var cap = law.outcomes().getFirst().item();
    assertThat(AutomaticCraftingKernel.hasQualityCap(cap)).isTrue();
    assertThat(cap.catalystQuality()).isNull();
    var expected =
        new ModifierInstance(
            QualityLimitRules.BREACH_ID, Map.of(QualityLimitRules.STAT_ID, 20L), true, true);
    assertThat(cap.explicits()).containsExactly(expected);
    var deferred = kernel.expandDeferred(root, Map.of(), breach, 5000);
    assertThat(deferred.outcomes())
        .singleElement()
        .satisfies(
            outcome -> {
              assertThat(outcome.item()).isEqualTo(cap);
              assertThat(outcome.probability()).isEqualTo(law.outcomes().getFirst().probability());
              assertThat(outcome.tiers()).isEmpty();
            });
    var hiddenSlot =
        new ItemState.DesecratedSlot("hidden", ModifierDefinition.AffixType.SUFFIX, null);
    var hidden = root.withDesecrated(List.of(hiddenSlot));
    var directionalBreach =
        new AutomaticCraftingAction(
            WorkbenchCurrency.ESSENCE_BREACH,
            Set.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION),
            AutomaticCurrencyPolicy.Purpose.ORDINARY);
    assertThat(kernel.expand(hidden, directionalBreach, 5000).outcomes())
        .singleElement()
        .satisfies(
            outcome -> {
              assertThat(outcome.item().explicits()).containsExactly(expected);
              assertThat(outcome.item().desecrated()).containsExactly(hiddenSlot);
            });
    var annul =
        new AutomaticCraftingAction(
            WorkbenchCurrency.ANNULMENT, Set.of(), AutomaticCurrencyPolicy.Purpose.ORDINARY);
    assertThat(kernel.expand(cap, annul, 5000).outcomes()).isEmpty();
    assertThat(kernel.expand(cap, breach, 5000).outcomes()).isEmpty();
    try (var execution =
        new AutomaticMethodExecution(
            cap,
            new AutomaticMethodExecution.Template("quality40", List.of(), List.of(work)),
            kernel,
            (item, quality) -> quality >= 30 ? Optional.of(Exit.GOAL) : Optional.empty(),
            CertifiedInterval.Precision.standard(),
            5000,
            AutomaticMethodExecution.PreparationSuccess.STOP_ON_FIRST_HIT,
            false,
            0)) {
      execution.beginCycle();
      while (!execution.atBoundary()) execution.step(64);
      assertThat(execution.observation().exits().get(Exit.GOAL).keySet())
          .allMatch(
              s ->
                  s.abstractQuality() == 40
                      && s.quality40()
                      && AutomaticCraftingKernel.hasQualityCap(s.item()));
      assertThat(AutomaticMethodExecution.materialUses(execution.observation().cycleUses()))
          .containsOnlyKeys("WORK:QUALITY_40");
    }
  }

  @Test
  void breachRingWithAnExistingFractureReachesQuality40FromItsImplicit() {
    var workbench = GoalDirectedPlannerScenariosTest.workbench;
    var initial = workbench.initial("breach-ring", 82);
    var base = initial.state();
    var catalog =
        workbench.reviewedCatalogs().stream()
            .filter(candidate -> candidate.base().id().equals(base.baseItemId()))
            .findFirst()
            .orElseThrow();
    var affix =
        catalog.modifiers().values().stream()
            .filter(
                definition ->
                    definition.layer() == ModifierDefinition.Layer.EXPLICIT
                        && definition.weight() > 0
                        && definition.requiredItemLevel() <= 82
                        && definition.stats().size() == 1)
            .findFirst()
            .orElseThrow();
    var range = affix.stats().getFirst();
    var locked = new ModifierInstance(affix.id(), Map.of(range.id(), range.min()), true);
    var ring =
        new ItemState(
            base.snapshotId(),
            base.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            base.implicits(),
            List.of(locked),
            base.conditions(),
            initial.augmentSockets());
    assertThat(QualityLimitRules.describe(ring, catalog).maximumQuality()).isEqualTo(40);
    var catalyst =
        workbench.apply(ring, WorkbenchCurrency.CATALYST_REAVER, Set.of(), new Random(1));
    assertThat(catalyst.applied()).isTrue();
    assertThat(catalyst.state().catalystQuality().amount()).isEqualTo(40);
    assertThat(catalyst.state().explicits()).containsExactly(locked);
    var policy = GoalDirectedPlannerScenariosTest.policy;
    var kernel = new AutomaticKernelFactory(workbench).create(ring, policy).withQualityGoal(40);
    var essence =
        new AutomaticCraftingAction(
            WorkbenchCurrency.ESSENCE_BREACH, Set.of(), AutomaticCurrencyPolicy.Purpose.ORDINARY);
    assertThat(kernel.expand(ring, essence, 100).outcomes()).isEmpty();

    try (var graph =
        new AutomaticMethodGraph(
            ring,
            policy,
            kernel,
            item -> new AutomaticMethodGraph.Progress(GoalFilter.Status.MATCH, List.of()),
            CertifiedInterval.Precision.standard(),
            64,
            128,
            20000,
            5000)) {
      fixture.exhaust(graph);
      assertThat(graph.methods())
          .singleElement()
          .satisfies(
              method -> {
                assertThat(method.template().initial()).isEmpty();
                assertThat(method.template().cycle())
                    .extracting(AutomaticCraftingAction::purpose)
                    .containsExactly(AutomaticCurrencyPolicy.Purpose.QUALITY_CHECKPOINT);
              });
      assertThat(graph.nodes())
          .anySatisfy(
              node -> {
                assertThat(node.abstractQuality()).isEqualTo(40);
                assertThat(node.progress().goal()).isEqualTo(GoalFilter.Status.MATCH);
                assertThat(node.item()).isEqualTo(ring);
              });
    }
  }

  /** 시작 장비의 실제 품질을 별도 작업 없이 목표에 반영한다. */
  @Test
  void appliedEquipmentQualitySatisfiesTheGoalWithoutAbstractWork() {
    var workbench = GoalDirectedPlannerScenariosTest.workbench;
    var base = workbench.initial("fortified-hammer", 82).state();
    var equipment =
        new ItemState(
                base.snapshotId(),
                base.baseItemId(),
                82,
                ItemState.Rarity.RARE,
                base.implicits(),
                List.of(),
                base.conditions(),
                null)
            .withEquipmentQuality(50);
    var policy = GoalDirectedPlannerScenariosTest.policy;
    var kernel =
        new AutomaticKernelFactory(workbench).create(equipment, policy).withQualityGoal(50);
    try (var graph =
        new AutomaticMethodGraph(
            equipment,
            policy,
            kernel,
            item -> new AutomaticMethodGraph.Progress(GoalFilter.Status.MATCH, List.of()),
            CertifiedInterval.Precision.standard(),
            64,
            128,
            20000,
            5000)) {
      assertThat(graph.nodes().getFirst().progress().goal()).isEqualTo(GoalFilter.Status.MATCH);
      assertThat(graph.methods()).isEmpty();
    }
  }

  /** 품질 35인 균열 반지에서는 기폭제 없이 주입 한 번으로 품질 45에 도달한다. */
  @Test
  void infuserAloneReachesQualityFortyFiveFromThirtyFive() {
    var workbench = GoalDirectedPlannerScenariosTest.workbench;
    var base = workbench.initial("breach-ring", 82).state();
    var ring =
        new ItemState(
            base.snapshotId(),
            base.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            base.implicits(),
            List.of(),
            base.conditions(),
            null,
            new CatalystQuality(CatalystQuality.Type.REAVER, 35));
    var policy = GoalDirectedPlannerScenariosTest.policy;
    var kernel = new AutomaticKernelFactory(workbench).create(ring, policy).withQualityGoal(45);
    try (var graph =
        new AutomaticMethodGraph(
            ring,
            policy,
            kernel,
            item -> new AutomaticMethodGraph.Progress(GoalFilter.Status.MATCH, List.of()),
            CertifiedInterval.Precision.standard(),
            64,
            128,
            20000,
            5000)) {
      fixture.exhaust(graph);
      assertThat(graph.methods())
          .singleElement()
          .satisfies(
              method -> {
                assertThat(method.template().initial()).isEmpty();
                assertThat(method.template().cycle())
                    .extracting(AutomaticCraftingAction::currency)
                    .containsExactly(WorkbenchCurrency.VAAL_CATALYSING_INFUSER);
              });
      assertThat(graph.nodes())
          .anySatisfy(
              node -> {
                assertThat(node.progress().goal()).isEqualTo(GoalFilter.Status.MATCH);
                assertThat(node.item().catalystQuality().amount()).isEqualTo(45);
              });
    }
  }

  @Test
  void qualityFiftyUsesTheRealCatalystAndInfuserAndSurvivesGraphRestore() throws Exception {
    var workbench = GoalDirectedPlannerScenariosTest.workbench;
    var start =
        workbench.apply(root, WorkbenchCurrency.CATALYST_FLESH, Set.of(), new Random(1)).state();
    assertThat(start.catalystQuality().amount()).isEqualTo(20);
    var policy = GoalDirectedPlannerScenariosTest.policy;
    var kernel = new AutomaticKernelFactory(workbench).create(start, policy).withQualityGoal(50);
    java.util.function.Function<ItemState, AutomaticMethodGraph.Progress> evaluate =
        item -> new AutomaticMethodGraph.Progress(GoalFilter.Status.MATCH, List.of());
    try (var graph =
        new AutomaticMethodGraph(
            start,
            policy,
            kernel,
            evaluate,
            CertifiedInterval.Precision.standard(),
            64,
            128,
            20000,
            5000)) {
      fixture.exhaust(graph);
      assertThat(graph.complete()).isTrue();
      assertThat(graph.nodes())
          .anySatisfy(
              node -> {
                assertThat(node.progress().goal()).isEqualTo(GoalFilter.Status.MATCH);
                assertThat(node.item().catalystQuality())
                    .isEqualTo(new CatalystQuality(CatalystQuality.Type.FLESH, 50));
                assertThat(node.item().qualityInfused()).isTrue();
                assertThat(node.item().explicits())
                    .contains(
                        new ModifierInstance(
                            QualityLimitRules.BREACH_ID,
                            Map.of(QualityLimitRules.STAT_ID, 20L),
                            true,
                            true));
              });
      assertThat(graph.methods())
          .anySatisfy(
              method -> {
                assertThat(method.template().initial())
                    .extracting(AutomaticCraftingAction::currency)
                    .containsExactly(WorkbenchCurrency.CATALYST_FLESH);
                assertThat(method.template().cycle())
                    .extracting(AutomaticCraftingAction::currency)
                    .containsExactly(WorkbenchCurrency.VAAL_CATALYSING_INFUSER);
                assertThat(method.points().get(1).initialUses().values())
                    .singleElement()
                    .satisfies(
                        uses ->
                            assertThat(
                                    uses.contains(
                                        com.poe2craft.shared.probability.Fraction.of(40, 1)))
                                .isTrue());
              });
      var json = new ObjectMapper();
      var checkpoint = graph.checkpoint("quality50");
      var persisted = json.readValue(json.writeValueAsBytes(checkpoint), checkpoint.getClass());
      try (var restored =
          AutomaticMethodGraph.restore(persisted, "quality50", policy, kernel, evaluate)) {
        assertThat(restored.nodes()).isEqualTo(graph.nodes());
        assertThat(restored.methods()).isEqualTo(graph.methods());
      }
    }
  }

  @Test
  void alreadyKnownQuality40WithTheCapDoesNotInventAnotherQualityWorkCost() {
    var explicits = new ArrayList<>(root.explicits());
    explicits.add(
        new ModifierInstance(QualityLimitRules.BREACH_ID, Map.of(QualityLimitRules.STAT_ID, 20L)));
    var typed =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            root.itemLevel(),
            root.rarity(),
            root.implicits(),
            explicits,
            root.conditions(),
            root.augmentSockets(),
            new CatalystQuality(CatalystQuality.Type.FLESH, 40));
    var goal = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L));
    try (var graph =
        new AutomaticMethodGraph(
            typed,
            GoalDirectedPlannerScenariosTest.policy,
            fixture.kernel(root, goal).withQualityGoal(30),
            item -> new AutomaticMethodGraph.Progress(GoalFilter.Status.MATCH, List.of()),
            CertifiedInterval.Precision.standard(),
            64,
            128,
            20000,
            5000)) {
      assertThat(graph.nodes().getFirst().progress().goal()).isEqualTo(GoalFilter.Status.MATCH);
      assertThat(graph.finished()).isTrue();
      assertThat(graph.methods()).isEmpty();
    }
  }

  @Test
  void qualityPrerequisiteCanReplaceAnAlreadyMatchedAffixAndReacquireItAfterWork() {
    var goal = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L));
    var kernel = fixture.kernel(root, goal).withQualityGoal(30);
    try (var graph =
        new AutomaticMethodGraph(
            root,
            GoalDirectedPlannerScenariosTest.policy,
            kernel,
            fixture.evaluation(root, goal),
            CertifiedInterval.Precision.standard(),
            64,
            128,
            20000,
            5000)) {
      fixture.exhaust(graph);
      assertThat(graph.finished())
          .as(
              "%s; goals=%s; methods=%s",
              graph.resources(),
              graph.nodes().stream()
                  .filter(n -> n.progress().goal() == GoalFilter.Status.MATCH)
                  .count(),
              graph.methods().stream().map(m -> m.source() + ":" + m.template().cycle()).toList())
          .isTrue();
      assertThat(graph.nodes())
          .anyMatch(
              n ->
                  n.abstractQuality() == 40
                      && n.progress().goal() == GoalFilter.Status.MATCH
                      && n.item().explicits().stream()
                          .anyMatch(
                              m -> m.values().containsKey(GoalDirectedPlannerScenariosTest.LIFE)));
      var completed = graph.nodes().stream().filter(n -> n.abstractQuality() == 40).toList();
      assertThat(graph.methods())
          .noneMatch(
              m ->
                  completed.stream().anyMatch(n -> n.id() == m.source())
                      && m.template().cycle().getFirst().purpose()
                          == AutomaticCurrencyPolicy.Purpose.QUALITY_CHECKPOINT);
    }
  }

  @Test
  void knownQualityAloneDoesNotRequireAnUnimplementedAffixScalingProjection() {
    var typed =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            root.itemLevel(),
            root.rarity(),
            root.implicits(),
            root.explicits(),
            root.conditions(),
            root.augmentSockets(),
            new CatalystQuality(CatalystQuality.Type.FLESH, 20));
    var context = new GoalFilter.Context(root.snapshotId(), root.baseItemId(), root.itemLevel());
    var catalog = GoalDirectedPlannerScenariosTest.goals.catalog(context);
    for (int minimum : List.of(20, 21)) {
      var goal =
          new GoalFilter(
              1,
              catalog.catalogVersion(),
              new GoalFilter.General(
                  root.baseItemId(),
                  new GoalFilter.Range(null, null),
                  List.of(ItemState.Rarity.RARE),
                  minimum),
              List.of());
      assertThat(GoalDirectedPlannerScenariosTest.goals.evaluate(typed, goal).status())
          .isEqualTo(minimum == 20 ? GoalFilter.Status.MATCH : GoalFilter.Status.NO_MATCH);
    }
    var affixGoal = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L));
    assertThat(GoalDirectedPlannerScenariosTest.goals.evaluate(typed, affixGoal).status())
        .isEqualTo(GoalFilter.Status.UNSUPPORTED);
  }

  @Test
  void oldGoalJsonHasNoNewRequiredFieldAndNewQualityIsValidatedAndPreserved() throws Exception {
    var json = new ObjectMapper();
    var old = fixture.goal(root, Map.of(GoalDirectedPlannerScenariosTest.LIFE, 1L));
    var text = json.writeValueAsString(old);
    assertThat(text).doesNotContain("\"quality\"");
    assertThat(json.readValue(text, GoalFilter.class)).isEqualTo(old);
    var general = old.general();
    for (int quality : List.of(0, 20, 21, 30, 40, 50)) {
      var goal =
          new GoalFilter(
              old.version(),
              old.catalogVersion(),
              new GoalFilter.General(
                  general.baseItemId(), general.itemLevel(), general.rarities(), quality),
              old.groups());
      assertThat(
              GoalDirectedPlannerScenariosTest.goals
                  .validate(new GoalFilter.Context(root.snapshotId(), root.baseItemId(), 82), goal)
                  .valid())
          .isTrue();
      assertThat(json.readValue(json.writeValueAsString(goal), GoalFilter.class)).isEqualTo(goal);
    }
    var invalid =
        new GoalFilter(
            old.version(),
            old.catalogVersion(),
            new GoalFilter.General(
                general.baseItemId(), general.itemLevel(), general.rarities(), 51),
            old.groups());
    assertThatThrownBy(
            () ->
                GoalDirectedPlannerScenariosTest.goals.validate(
                    new GoalFilter.Context(root.snapshotId(), root.baseItemId(), 82), invalid))
        .hasMessageContaining("Invalid goal");
  }
}
