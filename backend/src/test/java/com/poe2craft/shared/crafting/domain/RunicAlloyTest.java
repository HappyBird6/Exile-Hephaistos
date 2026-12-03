package com.poe2craft.shared.crafting.domain;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * Runic·합금 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code fixture}: 검증사례 ({@code HysteriaEssenceTest}).
 *   <li>{@code simulator}: 공통 제작 규칙 실행기 ({@code WorkbenchSimulator}).
 *   <li>{@code action}: 실행할 화폐·제작 행동 ({@code WorkbenchCurrency}).
 *   <li>{@code target}: 대상; 초기값 {@code "amulet:prefix:alloy-maximum-runic-ward"} ({@code String}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code
 *       addsOneCombinedDefencesStatAndSamplesEveryUnlockedSideCandidateWithSeparateAssumptions()}:
 *       이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code blocksWrongRarityLevelLockedOverlapAndIncompletePrefixBranchesWithoutDrawing()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code AssertionError}.
 *   <li>{@code levelThirteenAndPairedCrystallisationAreIndependentOfAlloyEligibility()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code craftedCapBlocksReplacementAndPreservesFracturedEssenceAndOmens()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code
 *       defencesPrefixCanFractureAndIsPreservedByDivineChaosAnnulmentAndOtherPerfectEssence()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 */
class RunicAlloyTest {
  final HysteriaEssenceTest fixture = new HysteriaEssenceTest();
  final WorkbenchSimulator simulator = fixture.simulator;
  final WorkbenchCurrency action = WorkbenchCurrency.RUNIC_ALLOY;
  final String target = "amulet:prefix:alloy-maximum-runic-ward";

  @Test
  void addsOneCombinedDefencesStatAndSamplesEveryUnlockedSideCandidateWithSeparateAssumptions() {
    var before =
        fixture.rare(
            72,
            "amulet:prefix:hale",
            "amulet:prefix:hale",
            "amulet:prefix:adept-s",
            "amulet:suffix:of-the-brute",
            "amulet:suffix:of-the-penguin");
    for (var omen :
        Arrays.asList(
            null, WorkbenchOmen.SINISTRAL_CRYSTALLISATION, WorkbenchOmen.DEXTRAL_CRYSTALLISATION)) {
      var ids = new HashSet<>(Set.of(WorkbenchOmen.BLESSED.id()));
      if (omen != null) ids.add(omen.id());
      ModifierDefinition.AffixType side = null;
      var eligible =
          before.explicits().stream()
              .filter(m -> !m.fractured())
              .filter(
                  m ->
                      side == null
                          || fixture.catalog.find(m.modifierId()).orElseThrow().affixType() == side)
              .toList();
      var seen = new HashSet<String>();
      var rolls = new HashSet<Long>();
      for (int seed = 0; seed < 100; seed++) {
        var result = simulator.apply(before, action, ids, new Random(seed * 104729L));
        assertThat(result.applied()).isTrue();
        assertThat(result.events()).hasSize(2);
        var removed = result.events().getFirst();
        var added = result.events().getLast();
        assertThat(removed.kind()).isEqualTo("REMOVE");
        assertThat(removed.selectionProbability()).isEqualTo(1.0 / eligible.size());
        assertThat(eligible.stream().map(ModifierInstance::modifierId))
            .contains(removed.modifierId());
        assertThat(added.kind()).isEqualTo("ADD");
        assertThat(added.modifierId()).isEqualTo(target);
        assertThat(added.selectionProbability()).isEqualTo(1);
        assertThat(added.values()).hasSize(1).containsKey("maximum_ward_+%");
        assertThat(added.values().values()).allMatch(v -> v >= 6 && v <= 10);
        assertThat(result.assumptions().stream().map(WorkbenchSimulator.Assumption::id))
            .containsExactly("uniform-removal-v1", "uniform-integer-roll-v1");
        assertThat(result.assumptions().getFirst().n()).isEqualTo(eligible.size());
        assertThat(result.assumptions().getFirst().candidates())
            .containsExactlyElementsOf(
                eligible.stream().map(ModifierInstance::modifierId).toList());
        assertThat(result.assumptions().getLast().n()).isEqualTo(5);
        assertThat(result.assumptions().getLast().min()).isEqualTo(6);
        assertThat(result.assumptions().getLast().max()).isEqualTo(10);
        assertThat(result.state().implicits()).isEqualTo(before.implicits());
        for (var old : before.explicits())
          if (!old.modifierId().equals(removed.modifierId()))
            assertThat(result.state().explicits()).contains(old);
        assertThat(result.state().explicits()).hasSize(before.explicits().size());
        assertThat(result.remainingOmens()).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(result.consumedOmens()).isEmpty();
        assertThat(new ItemStateValidator(fixture.catalog).validateForGeneration(result.state()))
            .isEmpty();
        seen.add(removed.modifierId());
        rolls.addAll(added.values().values());
      }
      assertThat(seen)
          .containsExactlyInAnyOrderElementsOf(
              eligible.stream().map(ModifierInstance::modifierId).toList());
      assertThat(rolls).hasSize(5);
    }
  }

  @Test
  void blocksWrongRarityLevelLockedOverlapAndPreservesSuffixesOnFullPrefixes() {
    var full =
        fixture.rare(
            82,
            "",
            "amulet:prefix:hale",
            "amulet:prefix:adept-s",
            "amulet:prefix:azure",
            "amulet:suffix:of-the-brute");
    var magic =
        new ItemState(
            fixture.root.snapshotId(),
            fixture.root.baseItemId(),
            82,
            ItemState.Rarity.MAGIC,
            fixture.root.implicits(),
            List.of(),
            fixture.root.conditions());
    for (var before :
        List.of(
            fixture.root,
            magic,
            fixture.rare(82, ""),
            fixture.rare(12, "", "amulet:suffix:of-the-brute"),
            fixture.rare(82, target, target),
            fixture.rare(82, "", target, "amulet:suffix:of-the-brute"))) {
      var result =
          simulator.apply(
              before,
              action,
              Set.of(WorkbenchOmen.BLESSED.id()),
              new Random(1) {
                @Override
                public int nextInt(int bound) {
                  throw new AssertionError("Blocked action must not draw");
                }
              });
      assertThat(result.applied()).isFalse();
      assertThat(result.state()).isEqualTo(before);
      assertThat(result.events()).isEmpty();
      assertThat(result.assumptions()).isEmpty();
      assertThat(result.consumedOmens()).isEmpty();
    }
    for (var omens :
        List.of(
            Set.<String>of(),
            Set.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()),
            Set.of(WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id()))) {
      var result = simulator.apply(full, action, omens, new Random(1));
      assertThat(result.applied()).isTrue();
      assertThat(result.consumedOmens()).isEmpty();
      assertThat(result.events().getFirst().selectionProbability()).isEqualTo(1d / 3);
      assertThat(result.events().getFirst().modifierId()).startsWith("amulet:prefix:");
    }
    var abyss =
        simulator.abyssPlan(AbyssCraftingState.from(full, fixture.catalog), action, Set.of());
    assertThat(abyss.available()).isTrue();
    assertThat(abyss.branches())
        .hasSize(3)
        .allSatisfy(
            branch -> {
              assertThat(branch.removalProbability()).isEqualTo(1d / 3);
              assertThat(branch.remaining().knownItem().explicits())
                  .extracting(ModifierInstance::modifierId)
                  .contains("amulet:suffix:of-the-brute");
            });
    assertThat(
            simulator
                .apply(
                    fixture.rare(82, "", "amulet:prefix:hale"),
                    action,
                    Set.of(WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id()),
                    new Random(1))
                .applied())
        .isTrue();
  }

  @Test
  void levelThirteenAndPairedCrystallisationAreIndependentOfAlloyEligibility() {
    var before = fixture.rare(13, "", "amulet:prefix:hale", "amulet:suffix:of-the-brute");
    var pair =
        Set.of(
            WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id(),
            WorkbenchOmen.DEXTRAL_CRYSTALLISATION.id());
    var result = simulator.apply(before, action, pair, new Random(4));
    assertThat(result.applied()).isTrue();
    assertThat(result.consumedOmens()).isEmpty();
    assertThat(result.remainingOmens()).containsExactlyInAnyOrderElementsOf(pair);
    assertThat(result.assumptions().getFirst().n()).isEqualTo(2);
    assertThat(action.replacementEssenceModifiers()).isEmpty();
    assertThat(action.replacementModifiers()).containsExactly(target);
    assertThat(action.replacementSource()).isEqualTo("https://poe2db.tw/us/Runic_Alloy");
  }

  @Test
  void craftedCapBlocksReplacementAndPreservesFracturedEssenceAndOmens() {
    var other = "amulet:suffix:essence-percent-strength";
    var before = fixture.rare(82, other, target, other);
    var result =
        simulator.apply(
            before,
            action,
            Set.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id(), WorkbenchOmen.WHITTLING.id()),
            new Random(5));
    assertThat(result.applied()).isFalse();
    assertThat(result.events()).isEmpty();
    assertThat(result.state()).isEqualTo(before);
    assertThat(result.reason()).contains("Crafted modifier limit");
    assertThat(result.state().explicits()).contains(before.explicits().getLast());
    assertThat(result.remainingOmens())
        .containsExactlyInAnyOrder(
            WorkbenchOmen.WHITTLING.id(), WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id());
  }

  @Test
  void defencesPrefixCanFractureAndIsPreservedByDivineChaosAnnulmentAndOtherPerfectEssence() {
    var before =
        fixture.rare(
            82,
            "",
            target,
            "amulet:prefix:hale",
            "amulet:suffix:of-the-brute",
            "amulet:suffix:of-the-penguin");
    ItemState locked = null;
    for (int seed = 0; seed < 100; seed++) {
      var result =
          simulator.apply(
              before, WorkbenchCurrency.FRACTURING, Set.of(), new Random(seed * 104729L));
      if (result.events().getFirst().modifierId().equals(target)) {
        locked = result.state();
        assertThat(result.events().getFirst().selectionProbability()).isEqualTo(0.25);
        break;
      }
    }
    assertThat(locked).isNotNull();
    var special =
        locked.explicits().stream().filter(ModifierInstance::fractured).findFirst().orElseThrow();
    for (var currency :
        List.of(
            WorkbenchCurrency.DIVINE,
            WorkbenchCurrency.CHAOS,
            WorkbenchCurrency.ANNULMENT,
            WorkbenchCurrency.PERFECT_ESSENCE_INFINITE))
      for (int seed = 0; seed < 30; seed++) {
        var result = simulator.apply(locked, currency, Set.of(), new Random(seed * 104729L));
        assertThat(result.applied())
            .isEqualTo(currency != WorkbenchCurrency.PERFECT_ESSENCE_INFINITE);
        assertThat(result.state().explicits()).contains(special);
        assertThat(result.events())
            .noneMatch(e -> e.kind().equals("REMOVE") && e.modifierId().equals(target));
        if (currency == WorkbenchCurrency.CHAOS)
          assertThat(result.events().stream().filter(e -> e.kind().equals("ADD")))
              .allMatch(e -> fixture.catalog.find(e.modifierId()).orElseThrow().weight() > 0);
      }
    assertThat(simulator.apply(locked, action, Set.of(), new Random(1)).applied()).isFalse();
  }
}
