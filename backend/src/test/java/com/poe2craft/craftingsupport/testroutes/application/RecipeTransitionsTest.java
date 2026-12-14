package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.shared.crafting.domain.*;
import com.poe2craft.shared.item.*;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import com.poe2craft.shared.probability.Fraction;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/** 태양의 목걸이에서 후보 선별 전 확률, 보호 징조, 미관측 공개와 승급 전이를 대조한다. */
class RecipeTransitionsTest {
  final ItemCatalog catalog = ItemCatalogLoader.loadDefault();
  private final WorkbenchDefinitions.BaseTargets targets =
      WorkbenchDefinitions.active().targets(catalog.base().id());
  final WorkbenchSimulator workbench =
      new WorkbenchSimulator(
          catalog, new CraftingEngine(catalog), Set.of(), targets.fixed(), targets.replacements());
  final RecipeTransitions law = new RecipeTransitions(workbench);
  final String life = "ordinary:1.0:amulets:IncreasedLife7";
  final String strength = "amulet:suffix:of-the-brute";
  final String defences = "amulet:prefix:essence-global-defences";

  @ParameterizedTest
  @EnumSource(
      value = WorkbenchOmen.class,
      names = {"SINISTRAL_EXALTATION", "DEXTRAL_EXALTATION"})
  void doubleDirectionalExaltUsesTheConditionalPoolAndPreservesHiddenSlots(
      WorkbenchOmen direction) {
    var start =
        item(
                ItemState.Rarity.RARE,
                direction == WorkbenchOmen.SINISTRAL_EXALTATION ? strength : life)
            .withDesecrated(List.of(new ItemState.DesecratedSlot("bone", direction.affix(), null)));
    var currency = WorkbenchCurrency.PERFECT_EXALTED;
    var omens = Set.of(direction, WorkbenchOmen.GREATER_EXALTATION);
    var ids = Set.of(direction.id(), WorkbenchOmen.GREATER_EXALTATION.id());
    var draws = new RecipeTransitions(workbench, true);
    var executor = new AbyssCurrencyExecutor(catalog, workbench);
    var checkpoint = AbyssCraftingState.from(start, catalog);
    var chosen = executor.exaltChoices(checkpoint, currency, ids).getFirst();
    var target = chosen.modifierId();
    var all = draws.successors(start, currency.name(), omens, Set.of(target), 50000);
    assertThat(all.complete()).isTrue();
    assertThat(all.outcomes())
        .isNotEmpty()
        .allSatisfy(
            o -> {
              assertThat(o.state().explicits()).hasSize(3);
              assertThat(o.state().desecrated()).isEqualTo(start.desecrated());
            });
    assertThat(
            all.outcomes().stream()
                .map(RecipeTransitions.Outcome::probability)
                .reduce(Fraction.ZERO, Fraction::add))
        .isEqualTo(Fraction.ONE);
    var hits = draws.successors(start, currency.name(), omens, Set.of(target), 50000, false);
    var hitMass =
        hits.outcomes().stream()
            .map(RecipeTransitions.Outcome::probability)
            .reduce(Fraction.ZERO, Fraction::add);
    assertThat(hits.outcomes())
        .allMatch(o -> o.state().explicits().stream().anyMatch(m -> m.modifierId().equals(target)));
    assertThat(hitMass.numerator().doubleValue() / hitMass.denominator().doubleValue())
        .isCloseTo(chosen.probability(), org.assertj.core.data.Offset.offset(1e-12));
    var limited = draws.successors(start, currency.name(), omens, Set.of(target), 1);
    assertThat(limited.complete()).isFalse();
    assertThat(limited.outcomes()).containsExactly(all.outcomes().getFirst());
    var used = executor.apply(checkpoint, currency, ids, new Random(39));
    assertThat(used.applied()).isTrue();
    assertThat(used.consumedOmens()).containsExactlyInAnyOrderElementsOf(ids);
    assertThat(used.state().slots()).hasSize(4);
    var full = used.state().storedItem();
    assertThat(draws.successors(full, currency.name(), omens, Set.of(target), 30).outcomes())
        .isEmpty();

    var once = item(ItemState.Rarity.RARE, strength, life).withDesecrated(start.desecrated());
    var single =
        executor.apply(AbyssCraftingState.from(once, catalog), currency, ids, new Random(1));
    assertThat(single.applied()).isTrue();
    assertThat(single.state().slots()).hasSize(4);
    assertThat(single.remainingOmens()).containsExactly(WorkbenchOmen.GREATER_EXALTATION.id());
  }

  @Test
  void doubleDirectionalExaltNeedsNoDirectionOmenWhenTheOtherSideIsFull() {
    var start =
        item(ItemState.Rarity.RARE, life, strength, "amulet:suffix:of-the-penguin")
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot(
                        "bone", ModifierDefinition.AffixType.SUFFIX, null)));
    var draws = new RecipeTransitions(workbench, true);
    var currency = WorkbenchCurrency.PERFECT_EXALTED;
    var greater = WorkbenchOmen.GREATER_EXALTATION;
    var explicit =
        draws.successors(
            start,
            currency.name(),
            Set.of(WorkbenchOmen.SINISTRAL_EXALTATION, greater),
            Set.of(),
            50000);
    var forced = draws.successors(start, currency.name(), Set.of(greater), Set.of(), 50000);
    assertThat(forced).isEqualTo(explicit);
    assertThat(forced.complete()).isTrue();
    assertThat(forced.outcomes()).isNotEmpty();
    var executor = new AbyssCurrencyExecutor(catalog, workbench);
    var used =
        executor.apply(
            AbyssCraftingState.from(start, catalog),
            currency,
            Set.of(greater.id()),
            new Random(56));
    assertThat(used.applied()).isTrue();
    assertThat(used.consumedOmens()).containsExactly(greater.id());
    assertThat(used.state().slots()).hasSize(6);
    assertThat(used.state().storedItem().desecrated()).isEqualTo(start.desecrated());
  }

  /** 빈 희귀 아이템에서 교체형 에센스를 곧바로 사용하는 후보는 확정적으로 불가능하다. */
  @Test
  void replacementEssenceWithoutRemovableAffixesHasNoOutcomes() {
    var rare = item(ItemState.Rarity.RARE);
    for (String essence : List.of("ESSENCE_BREACH", "PERFECT_ESSENCE_ENHANCEMENT")) {
      var result = law.successors(rare, essence, Set.of(), Set.of(defences), 100);
      assertThat(result.complete()).isTrue();
      assertThat(result.outcomes()).isEmpty();
    }
  }

  /** 분열은 후보별로 같은 실제 분모를 유지한다. 숨겨진 칸과 목표 적중만 남긴 작은 예산을 함께 확인한다. */
  @Test
  void fractureDrawsFromEveryKnownExplicitBeforeRevealAndKeepsTheDenominatorWhenLimited() {
    var before =
        item(ItemState.Rarity.RARE, life, strength, defences, "amulet:suffix:of-the-penguin")
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot(
                        "bone", ModifierDefinition.AffixType.SUFFIX, null)));
    var full = law.successors(before, "FRACTURING", Set.of(), Set.of(defences), 20);
    assertThat(full.complete()).isTrue();
    assertThat(full.outcomes())
        .hasSize(4)
        .allSatisfy(
            o -> {
              assertThat(o.probability()).isEqualTo(Fraction.of(1, 4));
              assertThat(o.removedModifierIds()).isEmpty();
              assertThat(o.state().desecrated()).isEqualTo(before.desecrated());
            });
    var limited = law.successors(before, "FRACTURING", Set.of(), Set.of(defences), 1);
    assertThat(limited.complete()).isFalse();
    assertThat(limited.outcomes())
        .singleElement()
        .satisfies(
            hit -> {
              assertThat(hit.probability()).isEqualTo(Fraction.of(1, 4));
              assertThat(hit.state().explicits())
                  .filteredOn(ModifierInstance::fractured)
                  .extracting(ModifierInstance::modifierId)
                  .containsExactly(defences);
            });
    var four =
        item(ItemState.Rarity.RARE, life, strength, defences, "amulet:suffix:of-the-penguin");
    assertThat(law.successors(four, "FRACTURING", Set.of(), Set.of(life), 20).outcomes())
        .hasSize(4)
        .allMatch(o -> o.probability().equals(Fraction.of(1, 4)));
    var revealed =
        four.withDesecrated(
            List.of(
                new ItemState.DesecratedSlot("bone", ModifierDefinition.AffixType.PREFIX, life)));
    assertThat(law.successors(revealed, "FRACTURING", Set.of(), Set.of(life), 20).outcomes())
        .isEmpty();
  }

  /** 완주 목록에 없는 제거 결과도 작업대가 만든 상태로 남고, 같은 입력의 여러 경로는 관측 사전을 공유한다. */
  @Test
  void keepsTheActualAnnulledItemWhenOnlyOneOutcomeHasACompletion() {
    var before = item(ItemState.Rarity.RARE, life, strength);
    var actual = law.successors(before, "ANNULMENT", Set.of(), Set.of(), 100);
    var keepLife =
        actual.outcomes().stream()
            .filter(o -> o.removedModifierIds().contains(strength))
            .findFirst()
            .orElseThrow()
            .state();
    var lostLife =
        actual.outcomes().stream()
            .filter(o -> o.removedModifierIds().contains(life))
            .findFirst()
            .orElseThrow()
            .state();
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        life, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L))))),
            0);
    var step =
        new RecipeRoutePlanner.Step(
            "ANNULMENT",
            List.of(),
            List.of(),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(0.5, null),
            null,
            null);
    var route = new RecipeRoutePlanner.Route(0, List.of(), List.of(step), 0.5, List.of(0));
    var examples =
        RecipeBranchExamples.collect(
            workbench, before, List.of(card), List.of(route, route), List.of(keepLife), null, 100);
    assertThat(examples.states()).containsExactly(keepLife, lostLife);
    assertThat(examples.points())
        .singleElement()
        .satisfies(
            point -> {
              assertThat(point.routeIndex()).isZero();
              assertThat(point.stepIndex()).isZero();
              assertThat(point.outcomes())
                  .containsExactlyInAnyOrder(
                      new RecipeBranchExamples.Outcome(0, List.of(), List.of(), false, false),
                      new RecipeBranchExamples.Outcome(1, List.of(), List.of(1), false, true));
            });
  }

  /** 목표 티어의 가중치를 더하되 새 수치는 입력 방향과 그 화폐의 실제 후보에서 고른다. 시작 보유 수치는 보존한다. */
  @Test
  void eachAcquisitionUsesTheAvailableTierBoundaryAndKeepsOtherValues() {
    String top = "amulet:prefix:countess";
    String next = "amulet:prefix:marchioness";
    String spirit = SolarAmulet.SPIRIT_STAT;
    var base = List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M));
    var tiers = Map.of(top, base, next, base);
    var initial = item(ItemState.Rarity.RARE, strength);
    var stat = catalog.find(strength).orElseThrow().stats().getFirst();
    var held = new ModifierInstance(strength, Map.of(stat.id(), stat.max()));
    var rare = RecipeStateGroups.withAffixes(initial, initial.rarity(), List.of(held));
    for (var bounds : List.of(List.of(true, false), List.of(false, true), List.of(true, true))) {
      var configured =
          new RecipeTransitions(
              workbench,
              false,
              Set.of(spirit),
              List.of(new RouteCards.Option(1, tiers, bounds.getFirst(), bounds.getLast())));
      var selected = configured.successors(rare, "EXALTED", Set.of(), tiers.keySet(), 1, false);
      long pool =
          workbench.pool(rare, WorkbenchCurrency.EXALTED, null).stream()
              .mapToLong(ModifierDefinition::weight)
              .sum();
      assertThat(selected.complete()).isTrue();
      var expected =
          bounds.getFirst()
              ? new ModifierInstance(next, Map.of(spirit, 43L))
              : new ModifierInstance(top, Map.of(spirit, 50L));
      assertThat(selected.outcomes())
          .singleElement()
          .satisfies(
              hit -> {
                assertThat(hit.probability()).isEqualTo(Fraction.of(900, pool));
                assertThat(hit.state().explicits()).containsExactly(expected, held);
              });
    }
    var minimumGoal =
        new RecipeTransitions(
            workbench,
            false,
            Set.of(spirit),
            List.of(new RouteCards.Option(1, tiers, true, false)));
    var perfect =
        minimumGoal.successors(rare, "PERFECT_EXALTED", Set.of(), tiers.keySet(), 1, false);
    var actualPool = workbench.pool(rare, WorkbenchCurrency.PERFECT_EXALTED, null);
    assertThat(actualPool).extracting(ModifierDefinition::id).contains(top).doesNotContain(next);
    assertThat(perfect.outcomes())
        .singleElement()
        .satisfies(
            hit -> {
              long total = actualPool.stream().mapToLong(ModifierDefinition::weight).sum();
              assertThat(hit.probability()).isEqualTo(Fraction.of(400, total));
              assertThat(hit.state().explicits())
                  .containsExactly(new ModifierInstance(top, Map.of(spirit, 47L)), held);
            });
    var both = Map.of(life, base, "ordinary:1.0:amulets:IncreasedLife8", base);
    var essence =
        new RecipeTransitions(
            workbench, false, Set.of(), List.of(new RouteCards.Option(1, both, true, false)));
    var result =
        essence.successors(
            item(ItemState.Rarity.MAGIC, strength),
            "GREATER_ESSENCE_BODY",
            Set.of(),
            both.keySet(),
            1,
            false);
    assertThat(result.complete()).isTrue();
    assertThat(result.outcomes())
        .singleElement()
        .satisfies(
            hit -> {
              assertThat(hit.probability()).isEqualTo(Fraction.ONE);
              assertThat(hit.state().explicits())
                  .contains(minimum(catalog.find(life).orElseThrow()));
            });
  }

  /** 절사의 접두·접미 동률 제거 및 등급별 교체 분포를 숫자를 전부 굴린 결과와 대조한다. */
  @Test
  void whittlingIdentityLawPreservesTiesReacquisitionAndGradedWeights() {
    String prefix = "amulet:prefix:hale";
    var start = item(ItemState.Rarity.RARE, prefix, strength);
    assertThat(catalog.find(prefix).orElseThrow().requiredItemLevel())
        .isEqualTo(catalog.find(strength).orElseThrow().requiredItemLevel());
    record Replacement(Set<String> removed, String added) {}
    for (var action :
        List.of(
            WorkbenchCurrency.CHAOS,
            WorkbenchCurrency.GREATER_CHAOS,
            WorkbenchCurrency.PERFECT_CHAOS)) {
      var omens =
          action == WorkbenchCurrency.CHAOS
              ? Set.of(WorkbenchOmen.WHITTLING)
              : Set.of(WorkbenchOmen.WHITTLING, WorkbenchOmen.SINISTRAL_ERASURE);
      var move = new RecipeMoves.Move(action.name(), omens, null);
      var byIdentity = WhittlingOutcomeLaw.calculate(workbench, start, move, 1_000);
      var byValue = law.successors(start, action.name(), omens, Set.of(), 20_000);
      assertThat(byIdentity.complete()).isTrue();
      assertThat(byValue.complete()).isTrue();
      var weighted = new HashMap<Replacement, Fraction>();
      for (var o : byValue.outcomes())
        weighted.merge(
            new Replacement(o.removedModifierIds(), WhittlingOutcomeLaw.addedId(start, o)),
            o.probability(),
            Fraction::add);
      var actual = new HashMap<Replacement, Fraction>();
      for (var o : byIdentity.outcomes()) {
        var added = WhittlingOutcomeLaw.addedId(start, o);
        assertThat(o.state().explicits()).hasSize(start.explicits().size());
        assertThat(
                o.state().explicits().stream().filter(m -> !m.modifierId().equals(added)).toList())
            .isEqualTo(
                start.explicits().stream()
                    .filter(m -> !o.removedModifierIds().contains(m.modifierId()))
                    .toList());
        actual.merge(
            new Replacement(o.removedModifierIds(), added), o.probability(), Fraction::add);
      }
      assertThat(actual).isEqualTo(weighted);
      var plan = workbench.recipePlan(start, action, omens);
      for (var branch : plan.branches()) {
        String removed =
            start.explicits().stream()
                .filter(m -> !branch.remaining().explicits().contains(m))
                .findFirst()
                .orElseThrow()
                .modifierId();
        long branchWeight =
            branch.candidates().stream().mapToLong(ModifierDefinition::weight).sum();
        for (var candidate : branch.candidates())
          assertThat(actual.get(new Replacement(Set.of(removed), candidate.id())))
              .isEqualTo(Fraction.of(candidate.weight(), branchWeight * plan.branches().size()));
      }
      assertThat(byIdentity.outcomes()).hasSizeLessThan(byValue.outcomes().size());
      assertThat(actual.values().stream().reduce(Fraction.ZERO, Fraction::add))
          .isEqualTo(Fraction.ONE);
      if (action == WorkbenchCurrency.CHAOS) {
        assertThat(actual)
            .containsKeys(
                new Replacement(Set.of(prefix), prefix),
                new Replacement(Set.of(strength), strength));
        assertThat(
                actual.entrySet().stream()
                    .filter(e -> e.getKey().removed().contains(prefix))
                    .map(Map.Entry::getValue)
                    .reduce(Fraction.ZERO, Fraction::add))
            .isEqualTo(Fraction.of(1, 2));
      } else assertThat(byIdentity.removableModifierIds()).containsExactly(prefix);
      var partial = WhittlingOutcomeLaw.calculate(workbench, start, move, 2);
      assertThat(partial.complete()).isFalse();
      assertThat(partial.outcomes()).isEqualTo(byIdentity.outcomes().subList(0, 2));
      assertThat(partial.removableModifierIds()).isEqualTo(byIdentity.removableModifierIds());
    }
  }

  /** 공개 풀의 최소 레벨이 높아도 미공개 접두는 1레벨 접미와 동률이며 각 제거 분모를 그대로 유지한다. */
  @Test
  void whittlingSharesEqualMassBetweenLevelOneModifierAndHiddenSlot() {
    var hidden =
        item(ItemState.Rarity.RARE, strength)
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot(
                        "hidden", ModifierDefinition.AffixType.PREFIX, null, 40, null)));
    var move = new RecipeMoves.Move(WorkbenchCurrency.CHAOS, WorkbenchOmen.WHITTLING);
    var result = WhittlingOutcomeLaw.calculate(workbench, hidden, move, 1_000);
    assertThat(result.complete()).isTrue();
    assertThat(result.removableModifierIds()).containsExactly(strength);
    for (boolean consumed : List.of(false, true)) {
      var outcomes =
          result.outcomes().stream()
              .filter(o -> o.state().desecrated().isEmpty() == consumed)
              .toList();
      assertThat(outcomes)
          .allSatisfy(
              o ->
                  assertThat(o.removedModifierIds())
                      .isEqualTo(consumed ? Set.of() : Set.of(strength)));
      assertThat(
              outcomes.stream()
                  .map(RecipeTransitions.Outcome::probability)
                  .reduce(Fraction.ZERO, Fraction::add))
          .isEqualTo(Fraction.of(1, 2));
    }
  }

  /** 명시 옵션 ID마다 카탈로그의 최소 수치를 부여한다. */
  ItemState item(ItemState.Rarity rarity, String... ids) {
    var root = SolarAmulet.initial(catalog, 82, 12);
    var explicit =
        Arrays.stream(ids)
            .map(
                id -> {
                  var d = catalog.find(id).orElseThrow();
                  var values = new HashMap<String, Long>();
                  d.stats().forEach(stat -> values.put(stat.id(), stat.min()));
                  return new ModifierInstance(id, values);
                })
            .toList();
    return new ItemState(
        root.snapshotId(),
        root.baseItemId(),
        root.itemLevel(),
        rarity,
        root.implicits(),
        explicit,
        Set.of());
  }

  /** 결정화 징조가 지정한 방향의 교체 가능한 옵션이 없으면 해당 에센스의 결과는 0이다. 미검증 징조는 별도로 남긴다. */
  @Test
  void directionalEssenceWithoutAMutableSlotIsAProvenMiss() {
    var suffixes = item(ItemState.Rarity.RARE, strength, "amulet:suffix:of-the-starfish");
    var action = WorkbenchCurrency.PERFECT_ESSENCE_ENHANCEMENT;
    var prefix = Set.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION);
    assertThat(workbench.availability(suffixes, action, prefix).available()).isFalse();
    var blocked = law.successors(suffixes, action.name(), prefix, Set.of(defences), 20, false);
    assertThat(blocked.outcomes()).isEmpty();
    assertThat(blocked.complete()).isTrue();
    var allowed =
        law.successors(
            suffixes,
            action.name(),
            Set.of(WorkbenchOmen.DEXTRAL_CRYSTALLISATION),
            Set.of(defences),
            200,
            false);
    assertThat(allowed.complete()).isTrue();
    assertThat(allowed.outcomes()).isNotEmpty();
    // 접미를 지울 수 있어도 비어 있지 않은 접두 세 자리에 목표 접두를 추가할 수 없다.
    var fullPrefixes =
        item(
            ItemState.Rarity.RARE,
            life,
            "amulet:prefix:azure",
            "ordinary:1.0:amulets:SpellDamage2",
            strength);
    var noRoom =
        law.successors(
            fullPrefixes,
            action.name(),
            Set.of(WorkbenchOmen.DEXTRAL_CRYSTALLISATION),
            Set.of(defences),
            20,
            false);
    assertThat(noRoom.complete()).isTrue();
    assertThat(noRoom.outcomes()).isEmpty();
    var unknown =
        law.successors(
            suffixes,
            action.name(),
            Set.of(WorkbenchOmen.SINISTRAL_EXALTATION),
            Set.of(defences),
            20,
            false);
    assertThat(unknown.outcomes()).isEmpty();
    assertThat(unknown.complete()).isFalse();
  }

  /** 직접 적중만 요청해도 분모는 작업대의 전체 엑잘 풀이다. */
  @Test
  void filteredAdditionRetainsTheOriginalPoolDenominatorAndValues() {
    var empty = item(ItemState.Rarity.RARE);
    var result = law.successors(empty, "EXALTED", Set.of(), Set.of(life), 100, false);
    assertThat(result.complete()).isTrue();
    assertThat(result.outcomes()).hasSize(20);
    var actual =
        result.outcomes().stream()
            .map(RecipeTransitions.Outcome::probability)
            .reduce(Fraction.ZERO, Fraction::add);
    var eligible = workbench.pool(empty, WorkbenchCurrency.EXALTED, null);
    assertThat(actual)
        .isEqualTo(
            Fraction.of(
                catalog.find(life).orElseThrow().weight(),
                eligible.stream().mapToLong(ModifierDefinition::weight).sum()));
    assertThat(result.outcomes())
        .allMatch(o -> o.state().explicits().getFirst().modifierId().equals(life));
  }

  /** 후보가 있어도 가중치 합이 0이면 미확정이다. 같은 후보를 균등 추첨하면 실제 굴림 질량을 갖는다. */
  @Test
  void zeroWeightCandidatesNeedAUniformDrawToProduceAnOutcome() {
    var rare = item(ItemState.Rarity.RARE);
    var zero = catalog.find(defences).orElseThrow();
    assertThat(zero.weight()).isZero();
    var branch = new AutomaticCraftingPlan.Branch(rare, List.of(zero));
    var sampler = Mockito.spy(workbench);
    var transitions = new RecipeTransitions(sampler, true);
    Mockito.doReturn(
            new AutomaticCraftingPlan(
                AutomaticCraftingPlan.Status.READY, "", List.of(branch), false, ""))
        .when(sampler)
        .recipePlan(rare, WorkbenchCurrency.EXALTED, Set.of());
    for (boolean includeMisses : List.of(false, true)) {
      var weighted =
          transitions.successors(rare, "EXALTED", Set.of(), Set.of(life), 100, includeMisses);
      assertThat(weighted.complete()).isFalse();
      assertThat(weighted.outcomes()).isEmpty();
    }
    Mockito.doReturn(
            new AutomaticCraftingPlan(
                AutomaticCraftingPlan.Status.READY, "", List.of(branch), true, ""))
        .when(sampler)
        .recipePlan(rare, WorkbenchCurrency.EXALTED, Set.of());
    var uniform = transitions.successors(rare, "EXALTED", Set.of(), Set.of(life), 100, true);
    assertThat(uniform.complete()).isTrue();
    assertThat(uniform.outcomes())
        .singleElement()
        .satisfies(
            outcome -> {
              assertThat(outcome.probability()).isEqualTo(Fraction.ONE);
              assertThat(outcome.state().explicits())
                  .extracting(ModifierInstance::modifierId)
                  .containsExactly(defences);
            });
  }

  /** 수치 열거가 중단되어도 적법한 제거 후보 전체를 검사한다. */
  @Test
  void allPossibleLossesRemainVisibleAtTheRollBudget() {
    var start = item(ItemState.Rarity.RARE, life, strength);
    var unsafe =
        law.successors(start, "PERFECT_ESSENCE_ENHANCEMENT", Set.of(), Set.of(defences), 1, false);
    assertThat(unsafe.removableModifierIds()).containsExactlyInAnyOrder(life, strength);
    assertThat(unsafe.complete()).isFalse();
    var safe =
        law.successors(
            start,
            "PERFECT_ESSENCE_ENHANCEMENT",
            Set.of(WorkbenchOmen.DEXTRAL_CRYSTALLISATION),
            Set.of(defences),
            50,
            false);
    assertThat(safe.removableModifierIds()).containsExactly(strength);
    assertThat(safe.outcomes())
        .isNotEmpty()
        .allMatch(o -> o.state().explicits().stream().anyMatch(m -> m.modifierId().equals(life)));
    assertThat(
            safe.outcomes().stream()
                .map(RecipeTransitions.Outcome::probability)
                .reduce(Fraction.ZERO, Fraction::add))
        .isEqualTo(Fraction.ONE);
  }

  /** 승급 에센스는 신규 일반 명시 옵션을 남긴다. */
  @Test
  void upgradeAddsOrdinaryTarget() {
    var result =
        law.successors(
            item(ItemState.Rarity.MAGIC, strength),
            "GREATER_ESSENCE_BODY",
            Set.of(),
            Set.of(life),
            100,
            false);
    assertThat(result.complete()).isTrue();
    assertThat(result.outcomes())
        .hasSize(20)
        .allMatch(
            o ->
                o.state().rarity() == ItemState.Rarity.RARE
                    && o.state().explicits().stream().noneMatch(ModifierInstance::crafted));
  }

  /** 뼈의 두 방향 중 접두만 성공한다. 공개할 수 있는 목표 옵션의 각 실제 수치는 작업대의 질량을 유지한다. */
  @Test
  void boneSideSelectionPrecedesGuaranteedEligibleModifier() {
    var start = item(ItemState.Rarity.RARE);
    var prepared = law.successors(start, "Preserved_Collarbone", Set.of(), Set.of(life), 1, false);
    assertThat(prepared.complete()).isTrue();
    var opened = prepared.outcomes().getFirst();
    assertThat(prepared.outcomes()).hasSize(1);
    assertThat(opened.probability()).isEqualTo(Fraction.of(1, 2));
    assertThat(opened.state().explicits()).isEmpty();
    var slot = opened.state().desecrated().getFirst();
    assertThat(slot.modifierId()).isNull();
    assertThat(slot.side()).isEqualTo(ModifierDefinition.AffixType.PREFIX);
    assertThat(law.successors(start, "REVEAL", Set.of(), Set.of(life), 32).outcomes()).isEmpty();
    assertThat(
            law.successors(opened.state(), "Preserved_Collarbone", Set.of(), Set.of(life), 32)
                .outcomes())
        .isEmpty();
    assertThat(law.singleRevealTier(opened.state(), Set.of(life))).isEqualTo(life);
    assertThat(law.singleRevealTier(opened.state(), Set.of(life, strength))).isEqualTo(life);
    assertThat(law.singleRevealTier(opened.state(), Set.of(strength))).isNull();
    assertThat(
            law.singleRevealTier(
                opened.state(), Set.of(life, "ordinary:1.0:amulets:IncreasedLife8")))
        .isNull();
    var revealed = law.successors(opened.state(), "REVEAL", Set.of(), Set.of(life), 32);
    assertThat(revealed.complete()).isTrue();
    assertThat(revealed.outcomes())
        .hasSize(20)
        .allSatisfy(
            o -> {
              assertThat(o.probability()).isEqualTo(Fraction.of(1, 20));
              assertThat(o.removedModifierIds()).isEmpty();
              assertThat(o.state().desecrated().getFirst().id()).isEqualTo(slot.id());
              assertThat(o.state().desecrated().getFirst().modifierId()).isEqualTo(life);
            });
  }

  /** 여섯 칸이 모두 차면 같은 생명력 계열을 먼저 지워야 목표 티어를 고를 수 있다. 나머지 다섯 제거도 분모에 둔다. */
  @Test
  void fullBoneRetainsAllRemovalChoicesBeforeSelectingTheTarget() {
    var five = new RecipeLightTransitionTest().fiveModifiers();
    var mods = new ArrayList<>(five.explicits());
    mods.add(minimum(catalog.find(life).orElseThrow()));
    var full = workbench.finishBasicCurrency(five, mods);
    var target = "ordinary:1.0:amulets:IncreasedLife8";
    var law =
        new RecipeTransitions(workbench, true)
            .successors(full, "Preserved_Collarbone", Set.of(), Set.of(target), 100, false);
    assertThat(law.complete()).isTrue();
    assertThat(law.removableModifierIds()).hasSize(6);
    assertThat(law.outcomes())
        .singleElement()
        .satisfies(
            o -> {
              assertThat(o.removedModifierIds()).containsExactly(life);
              assertThat(o.probability()).isEqualTo(Fraction.of(1, 6));
              assertThat(o.state().explicits()).containsAll(five.explicits());
            });
  }

  /** 일반 Divine은 비분열 생명력과 힘 양쪽을 다시 굴린다. */
  @Test
  void divineKeepsTheJointStateDistribution() {
    var start = item(ItemState.Rarity.RARE, life, strength);
    var result = law.successors(start, "DIVINE", Set.of(), Set.of(life, strength), 100);
    assertThat(result.complete()).isTrue();
    assertThat(result.outcomes())
        .hasSize(80)
        .allMatch(o -> o.probability().equals(Fraction.of(1, 80)));
    assertThat(result.outcomes())
        .extracting(RecipeTransitions.Outcome::state)
        .doesNotHaveDuplicates();
  }

  /** 합금에서 징조를 생략해 제거되거나 보존되는 두 경로는 같은 제작 확률의 일부이다. */
  @Test
  void alloyReplacementPlacesACraftedAffix() {
    var target = "amulet:prefix:alloy-maximum-runic-ward";
    var result =
        law.successors(
            item(ItemState.Rarity.RARE, life, strength),
            "RUNIC_ALLOY",
            Set.of(),
            Set.of(target),
            50,
            false);
    assertThat(result.complete()).isTrue();
    assertThat(result.outcomes())
        .hasSize(10)
        .allMatch(
            o ->
                o.probability().equals(Fraction.of(1, 10))
                    && o.state().explicits().stream()
                        .anyMatch(m -> m.modifierId().equals(target) && m.crafted()));
  }

  /** 수치가 없는 목표에서는 티어 내부 결과가 같은 상태로 투영되며 전체 확률을 보존한다. */
  @Test
  void presenceOnlyProjectionAggregatesWithoutChangingTheTierProbability() {
    var empty = item(ItemState.Rarity.RARE);
    var projected =
        new RecipeTransitions(workbench, true)
            .successors(empty, "EXALTED", Set.of(), Set.of(life), 1, false);
    var full = law.successors(empty, "EXALTED", Set.of(), Set.of(life), 25, false);
    assertThat(projected.complete()).isTrue();
    assertThat(projected.outcomes())
        .singleElement()
        .satisfies(
            o -> {
              assertThat(o.state()).isEqualTo(full.outcomes().getFirst().state());
              assertThat(o.probability())
                  .isEqualTo(
                      full.outcomes().stream()
                          .map(RecipeTransitions.Outcome::probability)
                          .reduce(Fraction.ZERO, Fraction::add));
            });
  }

  /** 태양 목걸이 진화에서 정신력은 티어별 수치를 보존한다. 다른 옵션의 모든 수치를 합쳐도 같은 원래 추첨 확률이다. */
  @Test
  void numericSpiritGoalGroupsOnlyIrrelevantTransmutationRolls() {
    String spirit = "base_spirit_from_equipment";
    var start = SolarAmulet.initial(catalog, 82, 15);
    var full = law.successors(start, "TRANSMUTATION", Set.of(), Set.of(), 10000, true);
    var projected =
        new RecipeTransitions(workbench, false, Set.of(spirit))
            .successors(start, "TRANSMUTATION", Set.of(), Set.of(), 10000, true);
    assertThat(full.complete()).isTrue();
    assertThat(projected.complete()).isTrue();
    assertThat(projected.outcomes().size()).isLessThan(full.outcomes().size());
    record Choice(String tier, Long spiritRoll) {}
    var expected = new HashMap<Choice, Fraction>();
    var actual = new HashMap<Choice, Fraction>();
    var witnesses = new HashSet<ItemState>();
    for (var outcome : full.outcomes()) {
      var mod = outcome.state().explicits().getFirst();
      expected.merge(
          new Choice(mod.modifierId(), mod.values().get(spirit)),
          outcome.probability(),
          Fraction::add);
      witnesses.add(outcome.state());
    }
    for (var outcome : projected.outcomes()) {
      var mod = outcome.state().explicits().getFirst();
      assertThat(witnesses).contains(outcome.state());
      actual.merge(
          new Choice(mod.modifierId(), mod.values().get(spirit)),
          outcome.probability(),
          Fraction::add);
    }
    assertThat(actual).isEqualTo(expected);
  }

  /** 신성한 오브가 정신력과 힘을 함께 재굴림할 때도 정신력의 네 수치와 확률은 그대로다. */
  @Test
  void divineKeepsTargetNumericDistributionWhenAnotherRollIsIrrelevant() {
    String spirit = "base_spirit_from_equipment";
    var start = item(ItemState.Rarity.RARE, "amulet:prefix:countess", strength);
    var grouped =
        new RecipeTransitions(workbench, false, Set.of(spirit))
            .successors(start, "DIVINE", Set.of(), Set.of(), 4);
    assertThat(grouped.complete()).isTrue();
    assertThat(grouped.outcomes())
        .hasSize(4)
        .allSatisfy(o -> assertThat(o.probability()).isEqualTo(Fraction.of(1, 4)));
    assertThat(grouped.outcomes())
        .extracting(
            o ->
                o.state().explicits().stream()
                    .filter(m -> m.values().containsKey(spirit))
                    .findFirst()
                    .orElseThrow()
                    .values()
                    .get(spirit))
        .containsExactlyInAnyOrder(47L, 48L, 49L, 50L);
    var full = law.successors(start, "DIVINE", Set.of(), Set.of(), 1000);
    assertThat(full.complete()).isTrue();
    assertThat(full.outcomes().size()).isGreaterThan(grouped.outcomes().size());
    assertThat(full.outcomes().stream().map(RecipeTransitions.Outcome::state).toList())
        .containsAll(grouped.outcomes().stream().map(RecipeTransitions.Outcome::state).toList());
  }

  /** 장착 전후의 같은 엑잘에서 증강물 전용 풀의 실제 자격이 달라진다. */
  @Test
  void socketPreparationUnlocksTheActualAugmentPool() {
    var wand = AugmentCraftingRules.enrich(ItemCatalogLoader.loadTopBase("acrid"));
    var sim = new WorkbenchSimulator(wand, new CraftingEngine(wand));
    var transitions = new RecipeTransitions(sim);
    var start =
        new ItemState(
            wand.metadata().snapshotId(),
            wand.base().id(),
            82,
            ItemState.Rarity.RARE,
            wand.base().hasImplicit()
                ? List.of(minimum(wand.find(wand.base().implicitModifierId()).orElseThrow()))
                : List.of(),
            List.of(),
            Set.of(),
            0);
    var targets = AugmentCraftingRules.poolSources(wand.base().id()).get("Thruds_Might");
    var before = transitions.successors(start, "EXALTED", Set.of(), targets, 20, false);
    assertThat(before.outcomes()).isEmpty();
    var opened = transitions.successors(start, "ARTIFICER", Set.of(), targets, 20);
    assertThat(opened.outcomes()).hasSize(1);
    var socket = opened.outcomes().getFirst().state();
    var ordinaryRune = transitions.successors(socket, "Perfect_Desert_Rune", Set.of(), targets, 20);
    assertThat(ordinaryRune.outcomes()).hasSize(1);
    var occupied = ordinaryRune.outcomes().getFirst().state();
    assertThat(transitions.successors(occupied, "Thruds_Might", Set.of(), targets, 20).outcomes())
        .isEmpty();
    assertThat(transitions.successors(occupied, "Thruds_Might@1", Set.of(), targets, 20).outcomes())
        .isEmpty();
    var target = targets.stream().sorted().findFirst().orElseThrow();
    var source = new RouteCards.Source("A", "Thruds_Might", RouteCards.Frequency.M);
    var card =
        new RouteCards.Card(List.of(new RouteCards.Option(1, Map.of(target, List.of(source)))), 0);
    var route =
        RecipeRoutePlanner.calculate(
            sim,
            occupied,
            List.of(card),
            state -> state.explicits().stream().anyMatch(m -> m.modifierId().equals(target)),
            10000,
            true,
            null);
    assertThat(route.routes())
        .anySatisfy(
            r -> {
              assertThat(r.steps().getFirst().action()).isEqualTo("Thruds_Might");
              assertThat(r.steps().getFirst().socketIndex()).isZero();
              assertThat(r.steps().getFirst().acquired()).isEmpty();
              assertThat(r.order()).containsExactly(1);
              assertThat(r.probability()).isPositive();
            });
    var installed = transitions.successors(occupied, "Thruds_Might@0", Set.of(), targets, 20);
    assertThat(installed.outcomes()).hasSize(1);
    assertThat(
            transitions
                .successors(
                    installed.outcomes().getFirst().state(),
                    "EXALTED",
                    Set.of(),
                    targets,
                    20,
                    false)
                .outcomes())
        .isNotEmpty();
  }

  /** 실제 완드의 전용 풀이 장착 전에는 닫혀 있고, 홈을 열고 장착한 뒤에만 한 옵션 카오스 반복이 성립한다. */
  @Test
  void initialChaosCanOpenASocketAndInstallTheRequiredAugmentFirst() {
    var catalog = AugmentCraftingRules.enrich(ItemCatalogLoader.loadTopBase("acrid"));
    var sim = new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
    var rune = "Thruds_Might";
    var targets = AugmentCraftingRules.poolSources(catalog.base().id()).get(rune);
    var target = targets.stream().sorted().findFirst().orElseThrow();
    var placeholder =
        catalog.modifiers().values().stream()
            .filter(
                d ->
                    d.layer() == ModifierDefinition.Layer.EXPLICIT
                        && d.weight() > 0
                        && d.requiredItemLevel() <= 82
                        && !targets.contains(d.id()))
            .min(Comparator.comparing(ModifierDefinition::id))
            .orElseThrow();
    var start =
        new ItemState(
            catalog.metadata().snapshotId(),
            catalog.base().id(),
            82,
            ItemState.Rarity.RARE,
            catalog.base().hasImplicit()
                ? List.of(minimum(catalog.find(catalog.base().implicitModifierId()).orElseThrow()))
                : List.of(),
            List.of(minimum(placeholder)),
            Set.of(),
            0);
    var plan = sim.forItem(start).recipePlan(start, WorkbenchCurrency.CHAOS, Set.of());
    assertThat(plan.branches())
        .singleElement()
        .satisfies(b -> assertThat(b.candidates()).noneMatch(d -> d.id().equals(target)));
    for (var frequency : List.of(RouteCards.Frequency.L, RouteCards.Frequency.M)) {
      var opt =
          new RouteCards.Option(
              1, Map.of(target, List.of(new RouteCards.Source("A", rune, frequency))));
      var card = new RouteCards.Card(List.of(opt), 0);
      java.util.function.Predicate<ItemState> done =
          item -> item.explicits().stream().anyMatch(m -> m.modifierId().equals(target));
      var search = RecipeRoutePlanner.calculate(sim, start, List.of(card), done, 20000, true, null);
      var found =
          search.routes().stream()
              .filter(
                  r ->
                      r.steps().size() == 2
                          && r.steps().stream()
                              .map(RecipeRoutePlanner.Step::action)
                              .toList()
                              .equals(List.of("ARTIFICER+" + rune, "CHAOS"))
                          && r.steps().getLast().repeatUntilHit()
                          && r.steps().getLast().omens().isEmpty())
              .findFirst()
              .orElseThrow();
      var picked =
          found.steps().stream()
              .map(
                  s ->
                      new RecipeRoutePlanner.Step(
                          s.action(),
                          s.omens(),
                          s.acquired(),
                          s.lost(),
                          s.socketIndex(),
                          s.maxUses(),
                          null,
                          s.repeatUntilHit()))
              .toList();
      var historical =
          List.of(
              new RecipeRoutePlanner.Step(
                  "ARTIFICER", List.of(), List.of(), List.of(), null, null, null, null),
              new RecipeRoutePlanner.Step(
                  rune, List.of(), List.of(), List.of(), null, null, null, null),
              picked.getLast());
      assertThat(
              RecipeRoutePlanner.evaluateFixed(
                      sim, start, card, done, 20000, true, null, historical)
                  .routes())
          .singleElement()
          .satisfies(r -> assertThat(r.probability()).isEqualTo(found.probability()));
      var replay =
          RecipeRoutePlanner.evaluateFixed(sim, start, card, done, 20000, true, null, picked);
      assertThat(replay.routes())
          .singleElement()
          .satisfies(
              r -> {
                assertThat(r.steps()).isEqualTo(found.steps());
                assertThat(r.probability()).isEqualTo(found.probability());
                var installed = replay.states().get(r.stateIndices().getFirst());
                var acquired = replay.states().get(r.stateIndices().getLast());
                assertThat(installed.augmentSockets()).isEqualTo(1);
                assertThat(installed.installedAugments())
                    .singleElement()
                    .satisfies(a -> assertThat(a.augmentId()).isEqualTo(rune));
                assertThat(installed.explicits()).isEqualTo(start.explicits());
                assertThat(acquired.installedAugments()).isEqualTo(installed.installedAugments());
                assertThat(done.test(acquired)).isTrue();
                var actualPool =
                    sim.forItem(installed)
                        .recipePlan(installed, WorkbenchCurrency.CHAOS, Set.of())
                        .branches()
                        .getFirst()
                        .candidates();
                int weight =
                    actualPool.stream()
                        .filter(d -> d.id().equals(target))
                        .findFirst()
                        .orElseThrow()
                        .weight();
                double first =
                    (double) weight
                        / actualPool.stream().mapToLong(ModifierDefinition::weight).sum();
                assertThat(r.steps().getLast().chance().probability()).isEqualTo(1.0);
                assertThat(r.steps().getLast().expectedUses())
                    .isCloseTo(1.0 / first, org.assertj.core.data.Offset.offset(1e-7));
                assertThat(r.probability()).isEqualTo(1.0);
              });
    }
  }

  @org.junit.jupiter.api.Nested
  class HistoricalJewelRecipe extends JewelAlgorithmFixture {
    /** 감정액은 해당 주얼의 교체 후 적격 결과만 분모에 포함한다. */
    @Test
    void jewelLiquidUsesEligibleReplacementLaw() {
      var jewel = jewel("time-lost-ruby");
      var sim = new WorkbenchSimulator(jewel, new CraftingEngine(jewel));
      var start =
          new ItemState(
              jewel.metadata().snapshotId(),
              jewel.base().id(),
              82,
              ItemState.Rarity.RARE,
              List.of(minimum(jewel.find(jewel.base().implicitModifierId()).orElseThrow())),
              List.of(
                  minimum(
                      jewel.modifiers().values().stream()
                          .filter(
                              m ->
                                  m.affixType() == ModifierDefinition.AffixType.PREFIX
                                      && m.weight() > 0)
                          .findFirst()
                          .orElseThrow())),
              Set.of());
      var currency =
          sim.baseMaterialActions().stream()
              .filter(WorkbenchCurrency::isLiquid)
              .findFirst()
              .orElseThrow();
      var result =
          new RecipeTransitions(sim).successors(start, currency.name(), Set.of(), Set.of(), 250);
      assertThat(result.outcomes())
          .isNotEmpty()
          .allMatch(o -> o.state().explicits().getFirst().crafted());
      assertThat(result.complete()).isTrue();
      assertThat(
              result.outcomes().stream()
                  .map(RecipeTransitions.Outcome::probability)
                  .reduce(Fraction.ZERO, Fraction::add))
          .isEqualTo(Fraction.ONE);
    }
  }

  /** 옵션 정의의 검증된 최소 수치 인스턴스를 생성한다. */
  static ModifierInstance minimum(ModifierDefinition definition) {
    var values = new TreeMap<String, Long>();
    definition.stats().forEach(s -> values.put(s.id(), s.min()));
    return new ModifierInstance(definition.id(), values);
  }

  @Test
  void recognizesKnownEssenceRarityRefusalWithAHiddenSlot() {
    var hidden =
        item(ItemState.Rarity.RARE, strength)
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot(
                        "bone", ModifierDefinition.AffixType.PREFIX, null)));
    var essence = law.successors(hidden, "GREATER_ESSENCE_BODY", Set.of(), Set.of(life), 20);
    assertThat(essence.outcomes()).isEmpty();
    assertThat(essence.complete()).isTrue();
    assertThat(essence.unverifiedReason()).isNull();
  }

  @Test
  void doubleExaltKeepsTheJointWeightsAndPriorityAtTheOutcomeLimit() {
    var start = item(ItemState.Rarity.RARE, life, strength, "amulet:suffix:of-the-penguin");
    var transitions = new RecipeTransitions(workbench, true);
    for (var additionalOmen :
        List.of(WorkbenchOmen.SINISTRAL_EXALTATION, WorkbenchOmen.HOMOGENISING_EXALTATION)) {
      var omens = Set.of(WorkbenchOmen.GREATER_EXALTATION, additionalOmen);
      var currency = WorkbenchCurrency.PERFECT_EXALTED;
      var expected = new HashMap<List<String>, Fraction>();
      var first = workbench.exaltSequencePool(start, start, currency, omens);
      var target = first.getFirst().id();
      long firstTotal = first.stream().mapToLong(ModifierDefinition::weight).sum();
      for (var a : first) {
        var mods = new ArrayList<>(start.explicits());
        mods.add(minimum(a));
        var intermediate = workbench.finishBasicCurrency(start, mods);
        var second = workbench.exaltSequencePool(start, intermediate, currency, omens);
        long secondTotal = second.stream().mapToLong(ModifierDefinition::weight).sum();
        for (var b : second) {
          var pair = java.util.stream.Stream.of(a.id(), b.id()).sorted().toList();
          var weight =
              Fraction.of(a.weight(), firstTotal).multiply(Fraction.of(b.weight(), secondTotal));
          expected.merge(pair, weight, Fraction::add);
        }
      }
      var full = transitions.successors(start, currency.name(), omens, Set.of(target), 10000);
      assertThat(full.complete()).isTrue();
      assertThat(full.outcomes()).isNotEmpty();
      var actual = new HashMap<List<String>, Fraction>();
      for (var outcome : full.outcomes()) {
        var pair =
            outcome.state().explicits().stream()
                .filter(m -> !start.explicits().contains(m))
                .map(ModifierInstance::modifierId)
                .sorted()
                .toList();
        actual.merge(pair, outcome.probability(), Fraction::add);
      }
      assertThat(actual).isEqualTo(expected);
      var limited = transitions.successors(start, currency.name(), omens, Set.of(target), 1);
      assertThat(limited.complete()).isFalse();
      assertThat(limited.outcomes())
          .singleElement()
          .satisfies(
              outcome -> {
                assertThat(full.outcomes()).contains(outcome);
                assertThat(outcome.state().explicits())
                    .anyMatch(m -> m.modifierId().equals(target));
              });
      var prefix =
          transitions.successors(start, currency.name(), omens, Set.of(target), first.size());
      assertThat(prefix.complete()).isFalse();
      assertThat(prefix.outcomes())
          .containsExactlyElementsOf(full.outcomes().subList(0, first.size()));
      var exact =
          transitions.successors(
              start, currency.name(), omens, Set.of(target), full.outcomes().size());
      assertThat(exact).isEqualTo(full);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"none", "held-family", "wrong-side"})
  void smallDoubleExaltBudgetDoesNotBuildEveryIntermediatePool(String targetType) {
    var start = item(ItemState.Rarity.RARE, life, strength);
    var omens =
        targetType.equals("wrong-side")
            ? Set.of(WorkbenchOmen.GREATER_EXALTATION, WorkbenchOmen.DEXTRAL_EXALTATION)
            : Set.of(WorkbenchOmen.GREATER_EXALTATION);
    Set<String> targets =
        switch (targetType) {
          case "held-family" -> Set.of(life, "ordinary:1.0:amulets:IncreasedLife8");
          case "wrong-side" -> Set.of("amulet:prefix:countess");
          default -> Set.of();
        };
    var currency = WorkbenchCurrency.EXALTED;
    int budget = 8;
    var expected =
        new RecipeTransitions(workbench, true)
            .successors(start, currency.name(), omens, Set.of(), budget);
    var observed = org.mockito.Mockito.spy(workbench);
    org.mockito.Mockito.doReturn(observed).when(observed).forItem(start);
    var result =
        new RecipeTransitions(observed, true)
            .successors(start, currency.name(), omens, targets, budget);
    assertThat(result).isEqualTo(expected);
    assertThat(result.complete()).isFalse();
    assertThat(result.outcomes()).hasSize(budget);
    org.mockito.Mockito.verify(observed, org.mockito.Mockito.times(1))
        .exaltSequencePool(
            org.mockito.ArgumentMatchers.eq(start),
            org.mockito.ArgumentMatchers.argThat(item -> item.explicits().size() == 3),
            org.mockito.ArgumentMatchers.eq(currency),
            org.mockito.ArgumentMatchers.eq(omens));
  }

  @Test
  void revealOnlyBowTargetDoesNotRequireAnExaltPriorityPass() {
    var bow = ItemCatalogLoader.loadTopBase("obliterator");
    var simulator = new WorkbenchSimulator(bow, new CraftingEngine(bow));
    var target = "reveal:AbyssModBowSpearAmanamuSuffixChancePierceAdditionalTime";
    assertThat(simulator.catalog().find(target).orElseThrow().weight()).isZero();
    var start =
        new ItemState(
            bow.metadata().snapshotId(),
            bow.base().id(),
            82,
            ItemState.Rarity.RARE,
            bow.base().hasImplicit()
                ? List.of(minimum(bow.find(bow.base().implicitModifierId()).orElseThrow()))
                : List.of(),
            List.of(),
            Set.of(),
            0);
    var omens = Set.of(WorkbenchOmen.GREATER_EXALTATION);
    var action = WorkbenchCurrency.EXALTED;
    int budget = 32;
    var expected =
        new RecipeTransitions(simulator, true)
            .successors(start, action.name(), omens, Set.of(), budget);
    var observed = org.mockito.Mockito.spy(simulator);
    org.mockito.Mockito.doReturn(observed).when(observed).forItem(start);
    var actual =
        new RecipeTransitions(observed, true)
            .successors(start, action.name(), omens, Set.of(target), budget);
    assertThat(actual).isEqualTo(expected);
    assertThat(actual.outcomes()).hasSize(budget);
    org.mockito.Mockito.verify(observed, org.mockito.Mockito.times(1))
        .exaltSequencePool(
            org.mockito.ArgumentMatchers.eq(start),
            org.mockito.ArgumentMatchers.argThat(item -> item.explicits().size() == 1),
            org.mockito.ArgumentMatchers.eq(action),
            org.mockito.ArgumentMatchers.eq(omens));
  }
}
