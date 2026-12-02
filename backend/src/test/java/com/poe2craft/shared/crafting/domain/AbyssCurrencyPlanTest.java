package com.poe2craft.shared.crafting.domain;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 훼손·화폐·계획 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code fixture}: 검증사례 ({@code HysteriaEssenceTest}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code dummySharesEssenceRemovalRiskAndCanBeRemovedWithoutLosingTheUsefulAffix()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code removalSideRestrictionsIncludeOnlyTheMatchingDummy()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 *   <li>{@code twoUsefulPrefixesPlusDummyForceFollowingAdditionOntoSuffixes()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class AbyssCurrencyPlanTest {
  final HysteriaEssenceTest fixture = new HysteriaEssenceTest();

  @Test
  void dummySharesEssenceRemovalRiskAndCanBeRemovedWithoutLosingTheUsefulAffix() {
    var start =
        AbyssCraftingState.from(fixture.rare(82, "", "amulet:prefix:hale"), fixture.catalog);
    var state = start.addUnrevealed("abyss", AffixType.SUFFIX, fixture.catalog);
    var plan = fixture.simulator.abyssPlan(state, WorkbenchCurrency.ESSENCE_HYSTERIA, Set.of());
    assertThat(plan.available()).isTrue();
    assertThat(plan.branches()).hasSize(2).allMatch(b -> b.removalProbability() == .5);
    var dummy =
        plan.branches().stream()
            .filter(b -> b.removedSlotId().equals("abyss"))
            .findFirst()
            .orElseThrow();
    assertThat(dummy.remaining().knownItem()).isEqualTo(start.knownItem());
    assertThat(dummy.candidates())
        .extracting(ModifierDefinition::id)
        .containsExactly(fixture.target);
    var outcomes = new HashSet<String>();
    for (int seed = 0; seed < 100; seed++) {
      var result =
          fixture.simulator.applyAbyss(
              state, WorkbenchCurrency.ESSENCE_HYSTERIA, Set.of(), new Random(seed * 104729L));
      assertThat(result.slots()).hasSize(2);
      result.validate(fixture.catalog);
      outcomes.add(
          result.slots().stream().anyMatch(s -> s.modifier() == null)
              ? "kept-dummy"
              : "removed-dummy");
    }
    assertThat(outcomes).containsExactlyInAnyOrder("kept-dummy", "removed-dummy");
  }

  @Test
  void removalSideRestrictionsIncludeOnlyTheMatchingDummy() {
    var state =
        AbyssCraftingState.from(fixture.rare(82, "", "amulet:prefix:hale"), fixture.catalog)
            .addUnrevealed("abyss", AffixType.SUFFIX, fixture.catalog);
    var plan =
        fixture.simulator.abyssPlan(
            state,
            WorkbenchCurrency.ESSENCE_HYSTERIA,
            Set.of(WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id()));
    assertThat(plan.branches()).hasSize(1);
    assertThat(plan.branches().getFirst().removedSlotId()).isEqualTo("abyss");
    assertThat(plan.branches().getFirst().removalProbability()).isEqualTo(1);
  }

  /** 공개 최소 레벨 40인 접미, 1레벨 생명력 접두, 분열된 1레벨 접미와 일반 14레벨 접미를 준비한다. */
  private AbyssCraftingState levelTie() {
    var fractured = "amulet:suffix:of-the-brute";
    var original =
        AbyssCraftingState.from(
            fixture.rare(
                82, fractured, "amulet:prefix:hale", fractured, "amulet:suffix:of-the-penguin"),
            fixture.catalog);
    var slots = new ArrayList<>(original.slots());
    slots.add(new AbyssCraftingState.Slot("hidden", AffixType.SUFFIX, null, true, 40));
    return new AbyssCraftingState(original.item(), slots, null);
  }

  /** 카오스 등급마다 동일한 제거 동률을 사용하고, 이후 추가 풀과 실제 수치 굴림은 해당 등급의 작업대와 일치한다. */
  @ParameterizedTest
  @EnumSource(
      value = WorkbenchCurrency.class,
      names = {"CHAOS", "GREATER_CHAOS", "PERFECT_CHAOS"})
  void whittlingUsesLevelOneForTheHiddenSlotAndConditionalChaosWeights(WorkbenchCurrency chaos) {
    var start = levelTie();
    var omens = Set.of(WorkbenchOmen.WHITTLING.id());
    var plan = fixture.simulator.abyssPlan(start, chaos, omens);
    assertThat(plan.available()).isTrue();
    assertThat(plan.branches())
        .extracting(AbyssCraftingPlan.Branch::removedSlotId)
        .containsExactly("explicit-0", "hidden");
    for (var branch : plan.branches()) {
      assertThat(branch.removalProbability()).isEqualTo(0.5);
      assertThat(branch.uniformSelection()).isFalse();
      // 상태에 남은 미공개 접미까지 포함해, 태양의 목걸이에서 세 칸이 찬 방향은 추가할 수 없다.
      var expectedPool =
          fixture.simulator.pool(branch.remaining().knownItem(), chaos, null).stream()
              .filter(d -> branch.remaining().count(d.affixType()) < 3)
              .toList();
      assertThat(branch.candidates()).isNotEmpty().containsExactlyElementsOf(expectedPool);
    }
    var executor = new AbyssCurrencyExecutor(fixture.catalog, fixture.simulator);
    var sampled = new HashSet<String>();
    for (int seed = 0; seed < 8; seed++) {
      var roll = seed * 104729L;
      var actual =
          executor.apply(
              start,
              chaos,
              Set.of(WorkbenchOmen.WHITTLING.id(), WorkbenchOmen.BLESSED.id()),
              new Random(roll));
      assertThat(actual.applied()).isTrue();
      assertThat(actual.consumedOmens()).containsExactly(WorkbenchOmen.WHITTLING.id());
      assertThat(actual.remainingOmens()).containsExactly(WorkbenchOmen.BLESSED.id());
      assertThat(actual.state())
          .isEqualTo(fixture.simulator.applyAbyss(start, chaos, omens, new Random(roll)));
      var added = actual.state().slots().getLast();
      var branch =
          plan.branches().stream()
              .filter(b -> b.removedSlotId().equals(added.id()))
              .findFirst()
              .orElseThrow();
      assertThat(branch.candidates())
          .extracting(ModifierDefinition::id)
          .contains(added.modifier().modifierId());
      assertThat(actual.state().slots()).containsAll(branch.remaining().slots());
      sampled.add(added.id());
    }
    assertThat(sampled).containsExactlyInAnyOrder("explicit-0", "hidden");
  }

  /** 두 미공개 슬롯도 각각 별도 제거 결과이며, 살아남은 슬롯은 원래 공개 조건을 유지한다. */
  @Test
  void whittlingKeepsEachHiddenSlotInTheTie() {
    var start = levelTie().addUnrevealed("second", AffixType.PREFIX, fixture.catalog);
    var plan =
        fixture.simulator.abyssPlan(
            start, WorkbenchCurrency.CHAOS, Set.of(WorkbenchOmen.WHITTLING.id()));
    assertThat(plan.branches())
        .extracting(AbyssCraftingPlan.Branch::removedSlotId)
        .containsExactly("explicit-0", "hidden", "second");
    for (var branch : plan.branches()) {
      assertThat(branch.removalProbability()).isEqualTo(1.0 / 3);
      assertThat(branch.remaining().slots())
          .containsExactlyElementsOf(
              start.slots().stream().filter(s -> !s.id().equals(branch.removedSlotId())).toList());
    }
  }

  /** 지정 방향 안에서 최저 레벨을 고르며 공개 이후에는 같은 슬롯의 실제 옵션 레벨을 따른다. */
  @Test
  void directionalWhittlingUsesTheActualLevelAfterReveal() {
    var start = levelTie();
    var suffix = Set.of(WorkbenchOmen.WHITTLING.id(), WorkbenchOmen.DEXTRAL_ERASURE.id());
    var prefix = Set.of(WorkbenchOmen.WHITTLING.id(), WorkbenchOmen.SINISTRAL_ERASURE.id());
    for (var entry : Map.of(suffix, "hidden", prefix, "explicit-0").entrySet()) {
      var plan = fixture.simulator.abyssPlan(start, WorkbenchCurrency.CHAOS, entry.getKey());
      assertThat(plan.branches())
          .singleElement()
          .satisfies(
              b -> {
                assertThat(b.removedSlotId()).isEqualTo(entry.getValue());
                assertThat(b.removalProbability()).isEqualTo(1);
              });
    }
    var roll = fixture.rare(82, "", "amulet:suffix:of-the-rainbow").explicits().getFirst();
    var revealed = start.selectDirect("hidden", roll, fixture.catalog);
    var plan = fixture.simulator.abyssPlan(revealed, WorkbenchCurrency.CHAOS, suffix);
    assertThat(plan.branches())
        .extracting(AbyssCraftingPlan.Branch::removedSlotId)
        .containsExactly("explicit-2");
  }

  @Test
  void twoUsefulPrefixesPlusDummyForceFollowingAdditionOntoSuffixes() {
    var state =
        AbyssCraftingState.from(
                fixture.rare(82, "", "amulet:prefix:hale", "amulet:prefix:adept-s"),
                fixture.catalog)
            .addUnrevealed("abyss", AffixType.PREFIX, fixture.catalog);
    var result =
        fixture.simulator.applyAbyss(state, WorkbenchCurrency.EXALTED, Set.of(), new Random(1));
    assertThat(result.slots()).containsAll(state.slots());
    assertThat(result.count(AffixType.PREFIX)).isEqualTo(3);
    assertThat(result.count(AffixType.SUFFIX)).isEqualTo(1);
  }
}
