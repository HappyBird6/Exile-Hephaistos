package com.poe2craft.craftingsupport.testroutes.application;

import static com.poe2craft.shared.crafting.domain.QualityLimitRules.BREACH_ID;
import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.CatalystQuality;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.probability.Fraction;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 같은 화폐에서 나온 실제 아이템의 품질 정리 여부와 미공개 슬롯의 복구 가능성을 검증한다. */
class RecipeBranchObservationTest {
  /** 같은 베이스에서 시작 아이템과 작업대 결과를 만드는 검증된 카탈로그다. */
  private final RecipeTransitionsTest fixture = new RecipeTransitionsTest();

  /** 명시 옵션을 전혀 목표로 지정하지 않은 카드다. */
  private final RouteCards.Card emptyCard = new RouteCards.Card(List.of(), 0);

  /** 임시 상한과 비목표 접두를 각각 지우면 같은 품질을 유지하지만 이후 제작해야 할 단계가 달라진다. */
  @Test
  void keepsBothPrefixRemovalStatesWhenOnlyOneCompletesQualityCleanup() {
    var start = qualityAmulet();
    var examples =
        collect(start, emptyCard, 40, "ANNULMENT", Set.of(WorkbenchOmen.SINISTRAL_ANNULMENT));
    assertThat(examples.points()).hasSize(1);
    var outcomes = examples.points().getFirst().outcomes();
    assertThat(outcomes)
        .hasSize(2)
        .allSatisfy(
            outcome -> {
              assertThat(outcome.acquired()).isEmpty();
              assertThat(outcome.lost()).isEmpty();
              assertThat(outcome.blocked()).isFalse();
            });
    var states =
        outcomes.stream().map(outcome -> examples.states().get(outcome.stateIndex())).toList();
    assertThat(states).extracting(ItemState::catalystQuality).containsOnly(start.catalystQuality());
    assertThat(states).allSatisfy(item -> assertThat(item.explicits()).hasSize(1));
    assertThat(states)
        .extracting(item -> item.explicits().getFirst().modifierId())
        .containsExactlyInAnyOrder(BREACH_ID, fixture.life);
  }

  /** 사용자가 상한 자체를 목표로 고르면 소모 결과에 실제 목표 손실과 복구 불가가 함께 표시된다. */
  @Test
  void protectsTheQualityCapWhenItIsAlsoAnExplicitGoal() {
    var source = new RouteCards.Source("C", "ESSENCE_BREACH", null);
    var capGoal = new RouteCards.Option(1, Map.of(BREACH_ID, List.of(source)));
    var examples =
        collect(
            qualityAmulet(),
            new RouteCards.Card(List.of(capGoal), 0),
            40,
            "ANNULMENT",
            Set.of(WorkbenchOmen.SINISTRAL_ANNULMENT));
    assertThat(examples.points()).hasSize(1);
    var outcomes = examples.points().getFirst().outcomes();
    assertThat(outcomes)
        .extracting(RecipeBranchExamples.Outcome::lost)
        .containsExactlyInAnyOrder(List.of(), List.of(1));
    assertThat(outcomes)
        .allSatisfy(
            outcome -> {
              var item = examples.states().get(outcome.stateIndex());
              boolean removed =
                  item.explicits().stream().noneMatch(m -> m.modifierId().equals(BREACH_ID));
              assertThat(outcome.lost()).isEqualTo(removed ? List.of(1) : List.of());
              assertThat(outcome.blocked()).isEqualTo(removed);
            });
  }

  /** 품질 40 작업이 없는 카드에서는 어느 비목표 접두가 소모돼도 같은 관측이다. */
  @Test
  void leavesEquivalentNonGoalRemovalsGroupedWithoutAQualityGoal() {
    var examples =
        collect(
            qualityAmulet(),
            emptyCard,
            null,
            "ANNULMENT",
            Set.of(WorkbenchOmen.SINISTRAL_ANNULMENT));
    assertThat(examples.points()).isEmpty();
  }

  /** 일반 소멸로 예약 슬롯을 잃는 분기만 즉시 종료된다. 같은 슬롯을 쓴 교체 에센스는 재훼손으로 이어질 수 있다. */
  @ParameterizedTest
  @CsvSource({"ANNULMENT, true", "PERFECT_ESSENCE_ENHANCEMENT, false"})
  void checksLossOfTheLastUnrevealedSlotForEachAction(String action, boolean terminalLoss) {
    var start =
        fixture
            .item(ItemState.Rarity.RARE, fixture.life)
            .withDesecrated(
                List.of(new ItemState.DesecratedSlot("reserved", AffixType.PREFIX, null)));
    var examples = collect(start, emptyCard, null, action, Set.of());
    assertThat(examples.points()).hasSize(1);
    var outcomes = examples.points().getFirst().outcomes();
    assertThat(outcomes)
        .extracting(RecipeBranchExamples.Outcome::consumedDesecratedSlot)
        .containsExactlyInAnyOrder(false, true);
    for (var outcome : outcomes) {
      var after = examples.states().get(outcome.stateIndex());
      assertThat(after.desecrated().isEmpty()).isEqualTo(outcome.consumedDesecratedSlot());
      assertThat(after.explicits().stream().anyMatch(m -> m.modifierId().equals(fixture.life)))
          .isEqualTo(outcome.consumedDesecratedSlot());
      assertThat(outcome.lost()).isEmpty();
      assertThat(outcome.blocked()).isEqualTo(terminalLoss && outcome.consumedDesecratedSlot());
    }
  }

  /** 두 미공개 슬롯에서 한 칸만 소멸되면 남은 슬롯을 여전히 마지막에 공개할 수 있다. */
  @Test
  void allowsAnnulmentWhenASecondUnrevealedSlotSurvives() {
    var prefix = new ItemState.DesecratedSlot("prefix", AffixType.PREFIX, null);
    var suffix = new ItemState.DesecratedSlot("suffix", AffixType.SUFFIX, null);
    var start =
        fixture.item(ItemState.Rarity.RARE, fixture.life).withDesecrated(List.of(prefix, suffix));
    var examples =
        collect(start, emptyCard, null, "ANNULMENT", Set.of(WorkbenchOmen.SINISTRAL_ANNULMENT));
    assertThat(examples.points()).hasSize(1);
    var outcomes = examples.points().getFirst().outcomes();
    assertThat(outcomes)
        .extracting(RecipeBranchExamples.Outcome::consumedDesecratedSlot)
        .containsExactlyInAnyOrder(false, true);
    for (var outcome : outcomes) {
      var after = examples.states().get(outcome.stateIndex());
      assertThat(after.desecrated()).contains(suffix);
      assertThat(after.desecrated().contains(prefix)).isEqualTo(!outcome.consumedDesecratedSlot());
      assertThat(outcome.blocked()).isFalse();
    }
  }

  /** 상한과 비목표 생명력 접두를 이용해 이미 기폭제 40개를 적용한 아이템을 복원한다. */
  private ItemState qualityAmulet() {
    var base = fixture.item(ItemState.Rarity.RARE, BREACH_ID, fixture.life);
    return new ItemState(
        base.snapshotId(),
        base.baseItemId(),
        base.itemLevel(),
        base.rarity(),
        base.implicits(),
        base.explicits(),
        base.conditions(),
        null,
        new CatalystQuality(CatalystQuality.Type.FLESH, 40));
  }

  /** 두 균등한 작업대 결과 중 하나가 경로에 실렸을 때 다른 관측이 실제 아이템 상태로 추가되는지 확인한다. */
  private RecipeBranchExamples.Examples collect(
      ItemState start,
      RouteCards.Card card,
      Integer quality,
      String action,
      Set<WorkbenchOmen> omens) {
    var workbench = new RecipeTransitions(fixture.workbench, true, Set.of(), card.options());
    var draw = workbench.successors(start, action, omens, Set.of(), 100);
    assertThat(draw.complete()).isTrue();
    assertThat(draw.outcomes())
        .hasSize(2)
        .extracting(RecipeTransitions.Outcome::probability)
        .containsOnly(Fraction.of(1, 2));
    var step =
        new RecipeRoutePlanner.Step(
            action,
            omens.stream().map(WorkbenchOmen::id).toList(),
            List.of(),
            List.of(),
            null,
            new RecipeRoutePlanner.Chance(0.5, null),
            null,
            null);
    var route = new RecipeRoutePlanner.Route(0, List.of(), List.of(step), 0.5, List.of(0));
    return RecipeBranchExamples.collect(
        fixture.workbench,
        start,
        List.of(card),
        List.of(route),
        List.of(draw.outcomes().getFirst().state()),
        quality,
        100);
  }
}
