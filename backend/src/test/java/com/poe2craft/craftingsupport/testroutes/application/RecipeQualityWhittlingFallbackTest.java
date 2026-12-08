package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.DesecrationCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 태양 목걸이의 정신력 +47 L을 임시 품질 접두 대신 추첨하는 최후 수단을 검증한다. */
class RecipeQualityWhittlingFallbackTest {
  /** 이미 보유하여 보호하는 근접 레벨 +3의 명시 접미다. */
  private static final String MELEE = "amulet:suffix:of-battle";

  /** 새로 획득할 정신력 +47 이상 티어다. */
  private static final String SPIRIT = "amulet:prefix:countess";

  /** 레벨 82 태양 목걸이의 기본 카탈로그와 작업대 전이를 재사용한다. */
  private final RecipeTransitionsTest fixture = new RecipeTransitionsTest();

  /** 실제 아이템에 남은 명시 옵션으로 목표 달성을 검증한다. */
  private List<String> ids(ItemState item) {
    return item.explicits().stream().map(ModifierInstance::modifierId).toList();
  }

  /** 해당 희소 티어가 테스트 탭의 보존된 쇄골로 공개 가능한지 원본 카탈로그에서 확인한다. */
  private RouteCards.Option low(int number, String id, ItemState item) {
    var definition = fixture.catalog.find(id).orElseThrow();
    String bone = "Preserved_Collarbone";
    assertThat(DesecrationCurrency.sources(item.baseItemId(), item.itemLevel(), definition, true))
        .contains(bone);
    return new RouteCards.Option(
        number,
        Map.of(
            id,
            List.of(
                new RouteCards.Source("B", null, RouteCards.Frequency.L),
                new RouteCards.Source("D", bone, null))));
  }

  /** 보유한 근접 레벨이 공개된 훼손 접미인 정상 체크포인트를 구성한다. */
  private ItemState revealedMelee(String... mods) {
    var item =
        fixture
            .item(ItemState.Rarity.RARE, mods)
            .withDesecrated(
                List.of(new ItemState.DesecratedSlot("revealed", AffixType.SUFFIX, MELEE)));
    assertThat(new ItemStateValidator(fixture.catalog).validate(item)).isEmpty();
    AbyssCraftingState.from(item, fixture.catalog).validate(fixture.catalog);
    return item;
  }

  /** 품질 작업 후 지정 번호의 정신력 목표를 절사로 획득하는 고정 실행열이다. */
  private List<RecipeRoutePlanner.Step> fixedSteps(int target) {
    return List.of(
        new RecipeRoutePlanner.Step("QUALITY_40", List.of(), List.of(), List.of(), null),
        new RecipeRoutePlanner.Step(
            "CHAOS", List.of(WorkbenchOmen.WHITTLING.id()), List.of(target), List.of(), null));
  }

  @Test
  void replacesAnOrdinaryFamilyBlockerWithTheFinalPerfectChaosDraw() {
    String blocker = "amulet:prefix:lady-s";
    var start = revealedMelee(blocker, MELEE);
    var card = new RouteCards.Card(List.of(low(1, MELEE, start), low(2, SPIRIT, start)), 0);
    var found =
        RecipeRoutePlanner.calculate(
            fixture.workbench,
            start,
            List.of(card),
            s -> ids(s).containsAll(List.of(MELEE, SPIRIT)),
            12000,
            true,
            null);
    var route =
        found.routes().stream()
            .filter(
                r -> r.steps().size() == 1 && r.steps().getFirst().action().equals("PERFECT_CHAOS"))
            .findFirst()
            .orElseThrow();
    assertThat(ids(found.states().get(route.stateIndices().getLast())))
        .containsExactlyInAnyOrder(MELEE, SPIRIT);
    var proof =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench,
            start,
            card,
            s -> ids(s).contains(SPIRIT),
            12000,
            true,
            null,
            route.steps());
    assertThat(proof.routes().getFirst().steps()).isEqualTo(route.steps());
    var blocked = revealedMelee(blocker, "amulet:prefix:hale", MELEE);
    var none =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench,
            blocked,
            card,
            s -> ids(s).contains(SPIRIT),
            12000,
            true,
            null,
            route.steps());
    assertThat(none.routes()).isEmpty();
  }

  @Test
  void countsBothSafeEssenceDonorsWithoutSacrificingTheRequiredFreePrefix() {
    String cold = "amulet:suffix:of-haast";
    var moves = new RecipeMoves(fixture.workbench);
    var essence = WorkbenchCurrency.PERFECT_ESSENCE_ENHANCEMENT;
    var direction = Set.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION);
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        SPIRIT, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L)))),
                new RouteCards.Option(
                    2,
                    Map.of(
                        fixture.defences,
                        List.of(new RouteCards.Source("C", essence.name(), null)))),
                new RouteCards.Option(
                    3,
                    Map.of(
                        MELEE, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L))))),
            0);
    var two = fixture.item(ItemState.Rarity.RARE, SPIRIT, "amulet:prefix:azure", MELEE, cold);
    var three =
        fixture.item(
            ItemState.Rarity.RARE, SPIRIT, "amulet:prefix:azure", fixture.life, MELEE, cold);
    var before = fixture.workbench.recipePlan(two, essence, direction).branches();
    var after = fixture.workbench.recipePlan(three, essence, direction).branches();
    assertThat(before)
        .hasSize(2)
        .filteredOn(branch -> ids(branch.remaining()).contains(SPIRIT))
        .hasSize(1);
    assertThat(after)
        .hasSize(3)
        .filteredOn(branch -> ids(branch.remaining()).contains(SPIRIT))
        .hasSize(2);
    assertThat(moves.choices(two, card, Map.of(1, SPIRIT, 3, MELEE)))
        .anyMatch(choice -> choice.purpose() == RecipeMoves.Purpose.PROTECTIVE_DONOR);
    var reserveOnePrefix =
        new RouteCards.Card(
            card.options(), 0, card.rarities(), new GoalFilter.Layout(1, null, null, null));
    assertThat(moves.choices(two, reserveOnePrefix, Map.of(1, SPIRIT, 3, MELEE)))
        .noneMatch(choice -> choice.purpose() == RecipeMoves.Purpose.PROTECTIVE_DONOR);
  }
}
