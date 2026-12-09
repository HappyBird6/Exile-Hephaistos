package com.poe2craft.craftingsupport.search.application;

import com.poe2craft.craftingsupport.goal.domain.GoalFilter.Status;
import com.poe2craft.craftingsupport.search.domain.AutomaticCraftingKernel;
import com.poe2craft.craftingsupport.search.domain.AutomaticMethodExecution;
import com.poe2craft.craftingsupport.search.domain.AutomaticMethodGraph;
import com.poe2craft.craftingsupport.search.domain.AutomaticPolicyCandidates;
import com.poe2craft.craftingsupport.search.domain.CertifiedInterval;
import com.poe2craft.craftingsupport.search.domain.CertifiedMethodRunner;
import com.poe2craft.craftingsupport.search.domain.ExactMethodRunner;
import com.poe2craft.craftingsupport.search.domain.ExactMethodRunner.Exit;
import com.poe2craft.craftingsupport.search.domain.TerminalAdditionClasses;
import com.poe2craft.craftingsupport.search.domain.TierCell;
import com.poe2craft.shared.crafting.domain.AutomaticCraftingAction;
import com.poe2craft.shared.crafting.domain.CoupledStatRollModel;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.probability.Fraction;
import java.util.*;

/**
 * 과거 관측 결과를 새 정책으로 재실행하지 않고 읽는다.
 *
 * <p>기존 계약: Historical observations are immutable; never restore a cursor under a new policy.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code read(disk, runtime)}: 지정한 입력 또는 저장된 값을 읽는다. 입력: {@code disk}(디스크), {@code
 *       runtime}(실행환경). 반환: {@code AutomaticSearchService.View}. 사용하는 예외: {@code
 *       PathSearchProtocol.Rejected}.
 *   <li>{@code provisional(saved, horizon)}: provisional 처리에서 {@code saved.template}, {@code
 *       CertifiedMethodRunner.restoreCursor}을(를) 사용한다. 입력: {@code saved}(저장된), {@code
 *       horizon}(계산기간). 반환: {@code
 *       CertifiedMethodRunner.Observation<AutomaticMethodExecution.State,
 *       AutomaticCraftingAction>}. 사용하는 예외: {@code IllegalStateException}.
 *   <li>{@code transportedTiers(from, to, state)}: transported·티어목록 처리에서 {@code state.tiers},
 *       {@code from.item}을(를) 사용한다. 입력: {@code from}(원본), {@code to}(대상), {@code state}(상태). 반환:
 *       {@code Map<String, TierCell>}.
 *   <li>{@code transport(from, to, law, kernel)}: 전송 처리에서 {@code law.forEach}, {@code
 *       result.merge}을(를) 사용한다. 입력: {@code from}(원본), {@code to}(대상), {@code law}(분포), {@code
 *       kernel}(전이커널). 반환: {@code Map<AutomaticMethodExecution.State, CertifiedInterval>}.
 *   <li>{@code transportedRetention(from, to, state, kernel)}: transported·보유량 처리에서 {@code
 *       state.retainedFromRoot}, {@code from.item}을(를) 사용한다. 입력: {@code from}(원본), {@code to}(대상),
 *       {@code state}(상태), {@code kernel}(전이커널). 반환: {@code Set<String>}.
 * </ul>
 */
final class SavedAutomaticResultReader {
  static AutomaticSearchService.View read(
      AutomaticSearchService.Disk disk, AutomaticSearchService.Runtime runtime) {
    var graph = Objects.requireNonNull(disk.graph());
    boolean jointVersion =
        AutomaticMethodGraph.VERSION.equals(graph.version())
            || "goal-directed-milestone-graph-v17-strict-exalted".equals(graph.version())
            || "goal-directed-milestone-graph-v16-common-desecrated-slots".equals(graph.version())
            || "goal-directed-milestone-graph-v15-abyss-fractured-first-affix"
                .equals(graph.version())
            || "goal-directed-milestone-graph-v14-amulet-evaluation".equals(graph.version())
            || "goal-directed-milestone-graph-v13-initial-chaos-stage".equals(graph.version())
            || "goal-directed-milestone-graph-v12-joint-attribute-laws".equals(graph.version());
    boolean qualityVersion =
        jointVersion
            || "goal-directed-milestone-graph-v11-tier-laws".equals(graph.version())
            || "goal-directed-milestone-graph-v10-quality-goal".equals(graph.version());
    var goalVersion = disk.request().goal().catalogVersion();
    var baseId = disk.request().start().item().baseItemId();
    boolean archivedInventory = AutomaticSearchService.isArchivedGoalCatalog(goalVersion);
    var savedModel = graph.identity().model();
    var currentModel = runtime.kernel().identity().model();
    if (archivedInventory) {
      savedModel = HistoricalWorkbenchModel.forBase(savedModel, baseId);
      currentModel = HistoricalWorkbenchModel.forBase(currentModel, baseId);
    }
    if (!graph.identity().catalogDigest().equals(runtime.kernel().identity().catalogDigest())
        || !(PriorReleaseSearchCatalog.supports(disk.request())
            ? Objects.equals(savedModel, currentModel)
            : HistoricalWorkbenchModel.matchesReadOnly(
                savedModel, currentModel, graph.identity().catalogDigest()))
        || !LegacyAutomaticResultReader.sameGoal(graph.objective(), runtime.objective()))
      throw new PathSearchProtocol.Rejected(409, "RECALCULATION_REQUIRED");
    if (!AutomaticSearchService.VERSION.equals(disk.version())
        || graph.nodes().isEmpty()
        || graph.nodes().size() > 50000
        || graph.executions().size() > 50000)
      throw new PathSearchProtocol.Rejected(409, "RECALCULATION_REQUIRED");
    var views = new ArrayList<AutomaticMethodGraph.MethodView>();
    var byId = new LinkedHashMap<String, AutomaticMethodGraph.MethodCursor>();
    var completeForPolicy = new HashSet<String>();
    long retained = graph.nodes().size() + graph.executions().size();
    for (var saved : graph.executions()) {
      if (saved.source() < 0
          || saved.source() >= graph.nodes().size()
          || byId.putIfAbsent(saved.id(), saved) != null)
        throw new PathSearchProtocol.Rejected(409, "RECALCULATION_REQUIRED");
      var owner = saved.owner() == null ? saved : Objects.requireNonNull(byId.get(saved.owner()));
      var template = Objects.requireNonNull(owner.execution()).template();
      if (qualityVersion
          && (!(AutomaticMethodExecution.VERSION.equals(owner.execution().version())
                  || "automatic-method-execution-v5-tier-laws".equals(owner.execution().version())
                  || "automatic-method-execution-v4-prepared-renewal"
                      .equals(owner.execution().version()))
              || !CertifiedMethodRunner.CURSOR_VERSION.equals(
                  owner.execution().header().version())))
        throw new PathSearchProtocol.Rejected(409, "RECALCULATION_REQUIRED");
      var points =
          new LinkedHashMap<
              Integer,
              CertifiedMethodRunner.Observation<
                  AutomaticMethodExecution.State, AutomaticCraftingAction>>();
      for (var point : owner.points()) {
        if (!List.of(1L, 100L, 300L, 500L).contains(point.cycles())
            || point.outcomes().size() > 100000)
          throw new PathSearchProtocol.Rejected(409, "RECALCULATION_REQUIRED");
        var decoded = AutomaticMethodGraph.decode(point);
        if (!decoded.mass().contains(Fraction.ONE))
          throw new PathSearchProtocol.Rejected(409, "RECALCULATION_REQUIRED");
        if (saved.owner() != null) {
          var from = graph.nodes().get(owner.source());
          var to = graph.nodes().get(saved.source());
          var exits =
              new EnumMap<Exit, Map<AutomaticMethodExecution.State, CertifiedInterval>>(Exit.class);
          decoded
              .exits()
              .forEach((kind, law) -> exits.put(kind, transport(from, to, law, runtime.kernel())));
          decoded =
              new CertifiedMethodRunner.Observation<>(
                  decoded.cycles(),
                  exits,
                  transport(from, to, decoded.active(), runtime.kernel()),
                  decoded.initialUses(),
                  decoded.cycleUses(),
                  decoded.mass());
        }
        points.put(Math.toIntExact(point.cycles()), decoded);
        retained += point.outcomes().size();
      }
      var header = owner.execution().header();
      var completed = new HashSet<>(points.keySet());
      if (completed.contains(100) || completeObservation(header, 100))
        completeForPolicy.add(saved.id());
      if (jointVersion)
        for (int horizon : List.of(1, 100))
          if (!points.containsKey(horizon) && horizon >= header.cycles()) {
            var point =
                AutomaticMethodGraph.sessionOutcomePoint(
                    graph.rareOutcomePolicy(),
                    template,
                    provisional(owner.execution(), horizon),
                    completeObservation(header, horizon),
                    runtime.kernel(),
                    (item, quality) ->
                        AutomaticMethodGraph.qualityProgress(
                            runtime.kernel(), item, quality, runtime.evaluate().apply(item)));
            if (saved.owner() != null) {
              var from = graph.nodes().get(owner.source());
              var to = graph.nodes().get(saved.source());
              var exits =
                  new EnumMap<Exit, Map<AutomaticMethodExecution.State, CertifiedInterval>>(
                      Exit.class);
              point
                  .exits()
                  .forEach(
                      (kind, law) -> exits.put(kind, transport(from, to, law, runtime.kernel())));
              point =
                  new CertifiedMethodRunner.Observation<>(
                      point.cycles(),
                      exits,
                      transport(from, to, point.active(), runtime.kernel()),
                      point.initialUses(),
                      point.cycleUses(),
                      point.mass());
            }
            points.put(horizon, point);
          }
      boolean single =
          header.cycles() <= 1
              && header.atBoundary()
              && header.boundaryMass().zero()
              && header.flight() == null
              && !points.isEmpty()
              && points.values().stream().allMatch(point -> point.active().isEmpty());
      if (single && !points.containsKey(1)) {
        var first = points.values().iterator().next();
        points.put(
            1,
            new CertifiedMethodRunner.Observation<>(
                1,
                first.exits(),
                first.active(),
                first.initialUses(),
                first.cycleUses(),
                first.mass()));
      }
      if (single) completed.add(1);
      views.add(
          new AutomaticMethodGraph.MethodView(
              saved.id(),
              saved.source(),
              template,
              template.cycle().size() == 1
                      && template.cycle().getFirst().currency() == WorkbenchCurrency.CHAOS
                  ? "REPEATABLE"
                  : single
                      ? "SINGLE_PASS"
                      : header.cycles() > 1
                              || (jointVersion
                                  && completed.contains(1)
                                  && !points.get(1).active().isEmpty())
                          ? "REPEATABLE"
                          : "PENDING",
              points,
              owner.execution().unresolvedReasons(),
              completed,
              qualityVersion && template.boundedChaos()
                  ? points.values().stream()
                      .flatMap(point -> point.active().keySet().stream())
                      .map(AutomaticMethodExecution.State::item)
                      .collect(java.util.stream.Collectors.toSet())
                  : Set.of(),
              owner.finished()));
    }
    var nodes = new ArrayList<AutomaticMethodGraph.NodeView>();
    var attributes =
        jointVersion
            ? AutomaticMethodGraph.savedAttributeSupports(graph.nodes(), runtime.kernel())
            : Map.<Integer, Map<String, List<AutomaticMethodGraph.AttributeOption>>>of();
    for (int i = 0; i < graph.nodes().size(); i++) {
      var saved = graph.nodes().get(i);
      int quality = Math.max(saved.quality40() ? 40 : 0, saved.abstractQuality());
      if (quality < 0 || quality > ItemState.MAXIMUM_QUALITY)
        throw new PathSearchProtocol.Rejected(409, "RECALCULATION_REQUIRED");
      var raw = runtime.evaluate().apply(saved.item());
      if (qualityVersion)
        raw = AutomaticMethodGraph.qualityProgress(runtime.kernel(), saved.item(), quality, raw);
      var progress =
          (qualityVersion
                      ? runtime.kernel().workedQuality(saved.item(), quality) < 40
                      : !saved.quality40())
                  && AutomaticCraftingKernel.hasQualityCap(saved.item())
                  && raw.goal() == Status.MATCH
              ? new AutomaticMethodGraph.Progress(Status.NO_MATCH, raw.entries())
              : raw;
      final int source = i;
      nodes.add(
          new AutomaticMethodGraph.NodeView(
              i,
              saved.depth(),
              saved.item(),
              AutomaticMethodGraph.tierView(saved.tiers()),
              runtime.kernel().rollBands(saved.item()),
              saved.quality40(),
              quality,
              progress,
              saved.discovered(),
              saved.discovered()
                  && views.stream()
                      .filter(method -> method.source() == source)
                      .allMatch(AutomaticMethodGraph.MethodView::finished),
              jointVersion
                  ? saved.members().stream()
                      .map(
                          m ->
                              new AutomaticMethodGraph.MemberView(
                                  m.item(),
                                  AutomaticMethodGraph.tierView(m.tiers()),
                                  runtime.kernel().rollBands(m.item())))
                      .toList()
                  : List.of(),
              attributes.getOrDefault(i, Map.of()),
              jointVersion ? saved.joint() : Set.of()));
    }
    boolean complete = disk.status().equals("COMPLETE");
    return new AutomaticSearchService.View(
        AutomaticSearchService.VERSION,
        disk.id(),
        disk.revision(),
        disk.generation(),
        complete ? "COMPLETE" : "PARTIAL",
        "LEGACY_READ_ONLY",
        complete,
        false,
        graph.operations(),
        retained,
        null,
        List.copyOf(nodes),
        AutomaticSearchService.arrows(nodes, views),
        List.of(),
        graph.executions().stream()
            .filter(e -> e.execution() != null)
            .flatMap(e -> e.execution().assumptions().stream())
            .map(WorkbenchSimulator.Assumption::id)
            .filter(CoupledStatRollModel.ID::equals)
            .distinct()
            .sorted()
            .toList(),
        candidates(graph, nodes, views, completeForPolicy),
        graph.rareOutcomePolicy());
  }

  /** 저장된 관측을 정책 모델로 복원한다. 작업을 재개하거나 화폐 전이를 실행하지 않는다. */
  private static List<AutomaticSearchService.PolicyCandidate> candidates(
      AutomaticMethodGraph.Checkpoint saved,
      List<AutomaticMethodGraph.NodeView> nodes,
      List<AutomaticMethodGraph.MethodView> methods,
      Set<String> completeForPolicy) {
    final int horizon = 100;
    var aliases = new HashMap<AutomaticMethodGraph.Identity, Integer>();
    var outgoing = new HashMap<Integer, List<AutomaticMethodGraph.MethodView>>();
    for (var method : methods)
      outgoing.computeIfAbsent(method.source(), ignored -> new ArrayList<>()).add(method);
    for (var node : nodes) {
      var row = saved.nodes().get(node.id());
      if (node.id() != 0)
        aliases.put(
            new AutomaticMethodGraph.Identity(
                row.item(), row.quality40(), node.abstractQuality(), row.tiers()),
            node.id());
      for (var alias : row.members()) aliases.put(alias, node.id());
    }
    var model = new LinkedHashMap<Integer, AutomaticPolicyCandidates.State>();
    for (var node : nodes) {
      var actions = new ArrayList<AutomaticPolicyCandidates.Action>();
      var status = node.progress().goal();
      boolean open =
          !saved.nodes().get(node.id()).discovered()
              || status == Status.UNKNOWN
              || status == Status.UNSUPPORTED;
      for (var method : outgoing.getOrDefault(node.id(), List.of())) {
        var point = method.points().get(horizon);
        boolean complete = completeForPolicy.contains(method.id());
        if (!complete || point == null) open = true;
        if (point == null) continue;
        actions.add(
            AutomaticMethodGraph.policyAction(
                method.id(),
                method.template(),
                point,
                complete,
                state -> {
                  var target =
                      aliases.get(
                          new AutomaticMethodGraph.Identity(
                              state.item(),
                              state.quality40(),
                              state.abstractQuality(),
                              state.tiers()));
                  if (target == null) return AutomaticPolicyCandidates.UNRESOLVED;
                  var next = nodes.get(target);
                  if (saved.nodes().get(target).discovered()
                      && !outgoing.containsKey(target)
                      && next.progress().goal() == Status.NO_MATCH
                      && next.item().desecrated().stream()
                          .anyMatch(slot -> slot.modifierId() == null))
                    return AutomaticPolicyCandidates.REBASE;
                  return target;
                }));
      }
      model.put(
          node.id(), new AutomaticPolicyCandidates.State(status == Status.MATCH, open, actions));
    }
    int bits = saved.precision().fractionalBits();
    var strategy = AutomaticMethodGraph.policyStrategy(model, bits);
    for (int i = 0; i < 16; i++) strategy.refine();
    return AutomaticResultProjection.projectCandidates(
        new AutomaticPolicyCandidates(model, strategy, bits)
            .top(AutomaticPolicyCandidates.MAX_ALTERNATIVES));
  }

  /** 공개 시점에 전체 조건부 분포가 확보됐는지 저장 커서에서 판정한다. */
  private static boolean completeObservation(
      CertifiedMethodRunner.CursorHeader<AutomaticMethodExecution.State> header, int horizon) {
    return header.atBoundary() && (header.cycles() == horizon || header.boundaryMass().zero());
  }

  /** Decode saved accumulators only. Neither selector nor transition may ever execute. */
  private static CertifiedMethodRunner.Observation<
          AutomaticMethodExecution.State, AutomaticCraftingAction>
      provisional(AutomaticMethodExecution.Checkpoint saved, int horizon) {
    var initial =
        saved.template().initial().stream()
            .<java.util.function.Function<AutomaticMethodExecution.State, AutomaticCraftingAction>>
                map(a -> s -> a)
            .toList();
    var cycle =
        saved.template().cycle().stream()
            .<java.util.function.Function<AutomaticMethodExecution.State, AutomaticCraftingAction>>
                map(a -> s -> a)
            .toList();
    var template = new ExactMethodRunner.Template<>(saved.template().id(), initial, cycle);
    try (var restore =
        CertifiedMethodRunner.restoreCursor(
            saved.header(),
            template,
            (state, action) -> {
              throw new IllegalStateException("Historical transitions cannot execute");
            },
            state -> {
              throw new IllegalStateException("Historical classifiers cannot execute");
            },
            saved.precision(),
            LinkedHashMap::new)) {
      saved.rows().forEach(restore::accept);
      var runner = restore.finish();
      if (runner.atBoundary()) {
        boolean absorbed = runner.absorbed();
        if (absorbed || runner.cycles() == horizon) {
          var point =
              AutomaticMethodExecution.withExpectedChaosUses(
                  saved.template(), runner.observation());
          return absorbed ? point.atLaterAbsorbedBoundary(horizon) : point;
        }
      }
      var point =
          runner.provisional(
              horizon,
              new AutomaticMethodExecution.State(
                  saved.root(),
                  false,
                  saved.initialQuality40(),
                  saved.initialAbstractQuality(),
                  saved.initialTiers(),
                  saved.symbolicSource()
                      ? saved.root().explicits().stream()
                          .map(ModifierInstance::modifierId)
                          .collect(java.util.stream.Collectors.toSet())
                      : Set.of()));
      return new CertifiedMethodRunner.Observation<>(
          horizon,
          point.exits(),
          point.active(),
          AutomaticMethodExecution.usageBounds(
              point.initialUses(),
              saved.template().initial(),
              1,
              saved.precision().fractionalBits()),
          AutomaticMethodExecution.usageBounds(
              point.cycleUses(),
              saved.template().cycle(),
              horizon,
              saved.precision().fractionalBits()),
          point.mass());
    }
  }

  private static Map<String, TierCell> transportedTiers(
      AutomaticMethodGraph.NodeCursor from,
      AutomaticMethodGraph.NodeCursor to,
      AutomaticMethodExecution.State state) {
    var tiers = new HashMap<>(state.tiers());
    from.item().explicits().forEach(m -> tiers.remove(m.modifierId()));
    tiers.putAll(to.tiers());
    return Map.copyOf(tiers);
  }

  private static Map<AutomaticMethodExecution.State, CertifiedInterval> transport(
      AutomaticMethodGraph.NodeCursor from,
      AutomaticMethodGraph.NodeCursor to,
      Map<AutomaticMethodExecution.State, CertifiedInterval> law,
      AutomaticCraftingKernel kernel) {
    var result = new LinkedHashMap<AutomaticMethodExecution.State, CertifiedInterval>();
    law.forEach(
        (state, mass) ->
            result.merge(
                new AutomaticMethodExecution.State(
                    TerminalAdditionClasses.transport(from.item(), to.item(), state.item()),
                    state.temporaryPreparation(),
                    state.quality40(),
                    state.abstractQuality(),
                    transportedTiers(from, to, state),
                    transportedRetention(from, to, state, kernel)),
                mass,
                CertifiedInterval::add));
    return result;
  }

  private static Set<String> transportedRetention(
      AutomaticMethodGraph.NodeCursor from,
      AutomaticMethodGraph.NodeCursor to,
      AutomaticMethodExecution.State state,
      AutomaticCraftingKernel kernel) {
    var result = new HashSet<String>();
    for (var id : state.retainedFromRoot()) {
      var before =
          from.item().explicits().stream()
              .filter(m -> m.modifierId().equals(id))
              .findFirst()
              .orElseThrow();
      to.item().explicits().stream()
          .filter(m -> kernel.attributeKey(m).equals(kernel.attributeKey(before)))
          .findFirst()
          .ifPresent(m -> result.add(m.modifierId()));
    }
    return Set.copyOf(result);
  }
}
