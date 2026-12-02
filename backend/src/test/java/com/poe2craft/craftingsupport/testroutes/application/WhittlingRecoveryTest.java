package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.shared.crafting.domain.AutomaticCraftingPlan;
import com.poe2craft.shared.crafting.domain.BasicCurrencyFixture;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/** 요구 레벨·방향·분열·보호 이력이 다른 실제 작업대 분기를 이용해 절사 카오스 미적중의 세부 판정을 검증한다. */
class WhittlingRecoveryTest {
  /** 모두 가중치 1의 고정 수치를 사용한다. 옵션 티어 번호는 같고 제거를 결정하는 요구 레벨만 다르다. */
  private final BasicCurrencyFixture fixture = new BasicCurrencyFixture();

  private final WorkbenchSimulator workbench = workbench();

  /** 접두와 접미의 최저 요구 레벨을 독립적으로 바꿀 수 있는 카탈로그를 만든다. */
  private WorkbenchSimulator workbench() {
    var catalog =
        fixture.catalog(
            List.of(
                fixture.implicit,
                tier("old", AffixType.PREFIX, 5),
                tier("prefix10", AffixType.PREFIX, 10),
                tier("prefix30", AffixType.PREFIX, 30),
                tier("prefix30-tie", AffixType.PREFIX, 30),
                tier("suffix10", AffixType.SUFFIX, 10),
                tier("suffix30", AffixType.SUFFIX, 30),
                tier("suffix50", AffixType.SUFFIX, 50),
                tier("desired", AffixType.SUFFIX, 40)));
    return new WorkbenchSimulator(catalog, new CraftingEngine(catalog));
  }

  /** 정의의 requiredItemLevel은 주어진 원본 레벨이며 각 id의 계열은 서로 충돌하지 않는다. */
  private static ModifierDefinition tier(String id, AffixType side, int requiredItemLevel) {
    return new ModifierDefinition(
        id,
        id,
        ModifierDefinition.Layer.EXPLICIT,
        side,
        Set.of(id),
        requiredItemLevel,
        1,
        1,
        id,
        List.of(new ModifierDefinition.StatRange(id, 1, 1)),
        Set.of(),
        "https://example.test/" + id);
  }

  /** 미적중 후 실제로 붙어 있는 비분열 옵션과 암시 옵션을 보존해 희귀 아이템을 만든다. */
  private ItemState rare(String... ids) {
    return fixture.item(
        ItemState.Rarity.RARE, java.util.Arrays.stream(ids).map(id -> fixture.mod(id, 1)).toList());
  }

  /** 일반 카오스로 미적중한 한 목표만 확인하는 고정 재생 조건을 사용한다. */
  private WhittlingRecovery.Kind retryDesired(
      Set<WorkbenchOmen> omens,
      ItemState item,
      String added,
      Set<String> removed,
      Set<String> protectedIds) {
    return WhittlingRecovery.afterMiss(
            workbench,
            WorkbenchCurrency.CHAOS,
            omens,
            item,
            added,
            removed,
            protectedIds,
            null,
            false)
        .apply(Set.of("desired"));
  }

  /** 원래 왼쪽 말소를 썼어도 반대쪽에서 새 옵션을 제거할 수 있으면 새 회차를 시작할 수 있다. */
  @Test
  void retriesTheMissOnTheOppositeSideOfTheSameItem() {
    var start = rare("prefix10", "suffix50", "old");
    var original = Set.of(WorkbenchOmen.WHITTLING, WorkbenchOmen.SINISTRAL_ERASURE);
    var miss =
        new RecipeTransitions(workbench)
            .successors(start, "CHAOS", original, Set.of("suffix30"), 100, false)
            .outcomes()
            .getFirst();
    assertThat(miss.removedModifierIds()).containsExactly("old");
    assertThat(
            retryDesired(
                original,
                miss.state(),
                "suffix30",
                miss.removedModifierIds(),
                Set.of("prefix10", "suffix50")))
        .isEqualTo(WhittlingRecovery.Kind.RECOVERABLE);
  }

  /** 접두 최저가 동률이면 보호 접두와 새 접두 중 새 접두를 지울 확률이 실제로 있으므로 재시도 가능하다. */
  @Test
  void acceptsATieForTheNewModifierButRejectsAnAlreadyLostProtectedOne() {
    var item = rare("prefix30", "suffix10", "prefix30-tie");
    var omens = Set.of(WorkbenchOmen.WHITTLING, WorkbenchOmen.SINISTRAL_ERASURE);
    var removals = workbench.recipePlan(item, WorkbenchCurrency.CHAOS, omens).branches();
    assertThat(removals).hasSize(2);
    assertThat(retryDesired(omens, item, "prefix30-tie", Set.of("old"), Set.of("prefix30")))
        .isEqualTo(WhittlingRecovery.Kind.RECOVERABLE);
    // 보호 옵션을 방금 지우고 같은 ID가 다시 붙었어도 제거 사건은 되돌릴 수 없다.
    assertThat(retryDesired(omens, item, "prefix30", Set.of("prefix30"), Set.of("prefix30")))
        .isEqualTo(WhittlingRecovery.Kind.FAILURE);
  }

  /** 같은 제거 결과를 공유해도 목표마다 복구 여부가 다르며 필요한 방향의 풀만 각각 한 번 계산한다. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void reusesOnlyThePlansNeededByTheMissedTargets(boolean hiddenSlot) {
    var item = rare("prefix10", "suffix30", "desired");
    if (hiddenSlot)
      item =
          item.withDesecrated(
              List.of(new ItemState.DesecratedSlot("hidden", AffixType.SUFFIX, null, 40, null)));
    var bench = Mockito.spy(workbench);
    var retry =
        WhittlingRecovery.afterMiss(
            bench,
            WorkbenchCurrency.CHAOS,
            Set.of(WorkbenchOmen.WHITTLING),
            item,
            "prefix10",
            Set.of("old"),
            Set.of("desired"),
            null,
            true);
    assertThat(retry.apply(Set.of("prefix30"))).isEqualTo(WhittlingRecovery.Kind.RECOVERABLE);
    // 일반은 절사 단독, 미공개 접미가 있으면 좌측 말소에서 첫 목표를 얻어 즉시 멈춘다.
    if (hiddenSlot)
      Mockito.verify(bench)
          .abyssPlan(
              Mockito.any(),
              Mockito.eq(WorkbenchCurrency.CHAOS),
              Mockito.eq(
                  Set.of(WorkbenchOmen.WHITTLING.id(), WorkbenchOmen.SINISTRAL_ERASURE.id())));
    else
      Mockito.verify(bench)
          .recipePlan(item, WorkbenchCurrency.CHAOS, Set.of(WorkbenchOmen.WHITTLING));
    // desired가 남아 있어 두 번째 목표는 막히지만 같은 풀에서 세 번째 목표는 여전히 복구 가능하다.
    assertThat(retry.apply(Set.of("desired"))).isEqualTo(WhittlingRecovery.Kind.FAILURE);
    assertThat(retry.apply(Set.of("prefix30-tie"))).isEqualTo(WhittlingRecovery.Kind.RECOVERABLE);
    if (hiddenSlot) Mockito.verify(bench).abyssPlan(Mockito.any(), Mockito.any(), Mockito.anySet());
    else
      Mockito.verify(bench, Mockito.times(2))
          .recipePlan(Mockito.any(), Mockito.any(), Mockito.anySet());
  }

  /** 미검증 방향이 있어도 다른 방향의 실제 적중은 복구 가능하며 나머지 목표는 미확정으로 남긴다. */
  @Test
  void retainsAnUnknownPoolAcrossTargetChecks() {
    var item = rare("prefix10", "desired");
    var bench = Mockito.spy(workbench);
    var omens = Set.of(WorkbenchOmen.WHITTLING);
    Mockito.doReturn(
            new AutomaticCraftingPlan(
                AutomaticCraftingPlan.Status.UNSUPPORTED, "unknown", List.of(), false, ""))
        .when(bench)
        .recipePlan(item, WorkbenchCurrency.CHAOS, omens);
    var retry =
        WhittlingRecovery.afterMiss(
            bench,
            WorkbenchCurrency.CHAOS,
            omens,
            item,
            "prefix10",
            Set.of("old"),
            Set.of(),
            null,
            true);
    assertThat(retry.apply(Set.of("desired"))).isEqualTo(WhittlingRecovery.Kind.UNKNOWN);
    assertThat(retry.apply(Set.of("prefix30"))).isEqualTo(WhittlingRecovery.Kind.RECOVERABLE);
    Mockito.verify(bench).recipePlan(item, WorkbenchCurrency.CHAOS, omens);
  }

  /** 같은 쪽에 더 낮은 기존 옵션이 남아 있으면 실패하고, 그 옵션이 분열이면 새 옵션은 제거할 수 있다. */
  @Test
  void followsTheActualUnfracturedRemovalCandidates() {
    var omens = Set.of(WorkbenchOmen.WHITTLING);
    var item = rare("prefix10", "suffix10", "prefix30");
    assertThat(retryDesired(omens, item, "prefix30", Set.of("old"), Set.of()))
        .isEqualTo(WhittlingRecovery.Kind.FAILURE);
    var fractured =
        fixture.item(
            ItemState.Rarity.RARE,
            List.of(
                new ModifierInstance("prefix10", Map.of("prefix10", 1L), true),
                fixture.mod("suffix10", 1),
                fixture.mod("prefix30", 1)));
    assertThat(retryDesired(omens, fractured, "prefix30", Set.of("old"), Set.of("prefix10")))
        .isEqualTo(WhittlingRecovery.Kind.RECOVERABLE);
  }

  /** 새 옵션을 지워도 목표와 같은 계열이 이미 남아 있으면 실제 다음 풀에서 목표는 나올 수 없다. */
  @Test
  void requiresTargetWeightInThePoolAfterRemovingTheNewModifier() {
    var item = rare("desired", "prefix10");
    assertThat(
            retryDesired(
                Set.of(WorkbenchOmen.WHITTLING), item, "prefix10", Set.of("old"), Set.of()))
        .isEqualTo(WhittlingRecovery.Kind.FAILURE);
  }

  /** 남은 미공개 슬롯과 다른 쪽은 방향 지정으로 새 옵션을 지울 수 있고, 같은 쪽에서는 슬롯이 먼저 소모된다. */
  @Test
  void aHiddenLevelOneSlotBlocksRetryOnlyOnTheSideOfTheMiss() {
    for (var side : List.of(AffixType.PREFIX, AffixType.SUFFIX)) {
      var item =
          rare("prefix10")
              .withDesecrated(
                  List.of(new ItemState.DesecratedSlot("hidden", side, null, 40, null)));
      assertThat(
              retryDesired(
                  Set.of(WorkbenchOmen.WHITTLING), item, "prefix10", Set.of("old"), Set.of()))
          .isEqualTo(
              side == AffixType.PREFIX
                  ? WhittlingRecovery.Kind.FAILURE
                  : WhittlingRecovery.Kind.RECOVERABLE);
    }
  }
}
