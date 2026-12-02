package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** 에센스에 소모된 뼈를 복구할 때 임시 계열 충돌과 최종 공개의 실제 차단을 구분한다. */
class RecipeDeferredRecoveryTest {
  private final RecipeTransitionsTest fixture = new RecipeTransitionsTest();
  private static final String BONE = "Preserved_Collarbone";
  private static final String ESSENCE = "PERFECT_ESSENCE_ENHANCEMENT";
  private static final String COLD = "amulet:suffix:of-haast";
  private static final String MANA = "amulet:prefix:azure";

  /** 낮은 생명력 더미로 막힌 뼈도 예약하고, 마나 자리를 여는 소멸에서 더미가 지워지면 생명력을 공개한다. */
  @Test
  void reservesLifeBeforeRemovingTheBlockingDummyForMana() {
    var start =
        fixture
            .item(ItemState.Rarity.RARE, COLD, fixture.strength, "amulet:suffix:of-battle")
            .withDesecrated(
                List.of(new ItemState.DesecratedSlot("reserved", AffixType.PREFIX, null)));
    var card = goals(MANA);
    var plan =
        List.of(
            step("EXALTED", List.of(), null),
            step(ESSENCE, List.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()), 2)
                .withConsumedDesecratedSlot(true),
            step(BONE, List.of(), null),
            step("ANNULMENT", List.of(WorkbenchOmen.SINISTRAL_ANNULMENT.id()), null),
            step("EXALTED", List.of(), 4),
            step("REVEAL", List.of(), 3));
    var fixed =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench, start, card, completed(card), 100_000, true, null, plan);
    var route = fixed.routes().getFirst();
    // 엑잘이 목표를 직접 붙인 럭키 결과를 빼고, 에센스가 숨은 칸을 지운 절반을 복구한다.
    var candidates = exaltPool(start);
    long total = candidates.stream().mapToLong(ModifierDefinition::weight).sum();
    long nonGoal =
        candidates.stream()
            .filter(m -> !m.id().equals(MANA) && !m.id().equals(fixture.life))
            .mapToLong(ModifierDefinition::weight)
            .sum();
    assertThat(candidates).anyMatch(m -> m.id().equals("amulet:prefix:hale"));
    assertThat(route.steps().get(2).chance().probability()).isOne();
    assertThat(route.steps().get(2).reachChance().probability()).isEqualTo(nonGoal / (2.0 * total));
    // 소멸 후보는 더미·제작 접두·숨은 칸이다. 더미만 지워야 원래 예약과 제작 접두를 함께 보존한다.
    assertThat(route.steps().get(3).chance().probability()).isCloseTo(1.0 / 3, offset(1e-14));
    var afterAnnul = fixed.states().get(route.stateIndices().get(3));
    double mana =
        fixture.catalog.find(MANA).orElseThrow().weight()
            / (double) exaltPool(afterAnnul).stream().mapToLong(ModifierDefinition::weight).sum();
    double expected = nonGoal / (2.0 * total) / 3 * mana;
    assertThat(route.probability()).isCloseTo(expected, offset(1e-14));
    var search =
        RecipeRoutePlanner.calculate(
            fixture.workbench, start, List.of(card), completed(card), 100_000, true, null);
    assertThat(search.routes().stream().filter(found -> found.steps().equals(route.steps())))
        .singleElement()
        .satisfies(found -> assertThat(found.probability()).isCloseTo(expected, offset(1e-14)));
  }

  /** 다른 목표들을 모두 갖췄더라도 낮은 생명력이 그대로 남아 있는 실제 아이템은 마지막 생명력을 공개할 수 없다. */
  @Test
  void aRemainingLowerLifeTierBlocksTerminalReveal() {
    var card = goals(fixture.strength);
    var blocked =
        fixture
            .item(
                ItemState.Rarity.RARE,
                COLD,
                fixture.strength,
                "amulet:prefix:hale",
                fixture.defences)
            .withDesecrated(
                List.of(new ItemState.DesecratedSlot("rebuilt", AffixType.PREFIX, null)));
    var fixed =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench,
            blocked,
            card,
            completed(card),
            100,
            true,
            null,
            List.of(step("REVEAL", List.of(), 3)));
    assertThat(fixed.routes()).isEmpty();
  }

  /** 미공개 슬롯이 있고 같은 쪽에 L이 있어도, 검증된 방향 소멸의 성공 분기는 저장된 확률로 다시 실행된다. */
  @Test
  void replaysDirectionalAnnulmentWithALowerLevelHiddenWhittlingAlternative() {
    String melee = "amulet:suffix:of-battle";
    String chaos = "amulet:suffix:of-exile";
    var start =
        fixture
            .item(ItemState.Rarity.RARE, melee, "amulet:suffix:of-anger")
            .withDesecrated(
                List.of(new ItemState.DesecratedSlot("reserved", AffixType.SUFFIX, null)));
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        melee, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L)))),
                new RouteCards.Option(
                    2,
                    Map.of(
                        chaos, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M)))),
                new RouteCards.Option(
                    3, Map.of(COLD, List.of(new RouteCards.Source("D", BONE, null))))),
            0);
    var plan =
        List.of(
            step("ANNULMENT", List.of(WorkbenchOmen.DEXTRAL_ANNULMENT.id()), null),
            step("EXALTED", List.of(WorkbenchOmen.DEXTRAL_EXALTATION.id()), 2),
            step("REVEAL", List.of(), 3));
    var fixed =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench, start, card, completed(card), 2000, true, null, plan);
    assertThat(fixed.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.steps().getFirst().chance().probability())
                  .isCloseTo(1d / 3, offset(1e-12));
              assertThat(route.probability()).isPositive();
            });
  }

  /** 실제 작업대의 점유한 숨은 칸과 같은 계열 차단까지 반영한 기본 엑잘 후보다. */
  private List<ModifierDefinition> exaltPool(ItemState item) {
    return fixture
        .workbench
        .abyssPlan(
            AbyssCraftingState.from(item, fixture.catalog), WorkbenchCurrency.EXALTED, Set.of())
        .branches()
        .getFirst()
        .candidates();
  }

  /** 냉기 보존, 에센스 방어력, 공개할 생명력, 별도로 추첨할 한 목표로 카드를 구성한다. */
  private RouteCards.Card goals(String extra) {
    return new RouteCards.Card(
        List.of(
            new RouteCards.Option(
                1, Map.of(COLD, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L)))),
            new RouteCards.Option(
                2, Map.of(fixture.defences, List.of(new RouteCards.Source("C", ESSENCE, null)))),
            new RouteCards.Option(
                3, Map.of(fixture.life, List.of(new RouteCards.Source("D", BONE, null)))),
            new RouteCards.Option(
                4,
                Map.of(extra, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))))),
        0);
  }

  /** 카드의 실제 네 옵션이 모두 있는 아이템에서만 경로를 종료한다. */
  private static Predicate<ItemState> completed(RouteCards.Card card) {
    return i ->
        card.options().stream()
            .allMatch(
                o ->
                    i.explicits().stream()
                        .map(ModifierInstance::modifierId)
                        .anyMatch(o.tiers()::containsKey));
  }

  /** 목표 번호가 없는 준비와 단일 목표를 획득하는 고정 재생 단계를 만든다. */
  private static RecipeRoutePlanner.Step step(String action, List<String> omens, Integer acquired) {
    return new RecipeRoutePlanner.Step(
        action, omens, acquired == null ? List.of() : List.of(acquired), List.of(), null);
  }
}
