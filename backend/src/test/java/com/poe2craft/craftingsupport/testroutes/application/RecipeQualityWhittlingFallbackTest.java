package com.poe2craft.craftingsupport.testroutes.application;

import static com.poe2craft.shared.crafting.domain.QualityLimitRules.BREACH_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.DesecrationCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ItemStateValidator;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.probability.Fraction;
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

  /** 단일 옵션이면 직접 반복하고, 상한 제거와 마지막 추첨이 필요하면 완벽 카오스로도 끝낼 수 있다. */
  @Test
  void offersFinalCapReplacementAlongsideOtherDrawsButPreservesTheFirstChaosRepeat() {
    verifyCapAlternative(
        fixture.item(ItemState.Rarity.RARE, BREACH_ID), Map.of(), RecipeMoves.Purpose.LOW_CHAOS);
    verifyCapAlternative(
        revealedMelee(BREACH_ID, fixture.life, MELEE),
        Map.of(1, MELEE),
        RecipeMoves.Purpose.LOW_EXALT);
    verifyCapAlternative(
        fixture.item(
            ItemState.Rarity.RARE,
            BREACH_ID,
            fixture.life,
            "amulet:prefix:azure",
            MELEE,
            fixture.strength,
            "amulet:suffix:of-the-yeti"),
        Map.of(1, MELEE),
        RecipeMoves.Purpose.BONE);
  }

  /** 기존 대안의 존재와 실제 제거 후 완벽 카오스의 완주 상태를 함께 확인한다. */
  private void verifyCapAlternative(
      ItemState start, Map<Integer, String> held, RecipeMoves.Purpose alternative) {
    int target = held.size() + 1;
    var spirit = low(target, SPIRIT, start);
    var card =
        new RouteCards.Card(
            held.isEmpty() ? List.of(spirit) : List.of(low(1, MELEE, start), spirit), 0);
    var choices = new RecipeMoves(fixture.workbench).choices(start, card, held);
    assertThat(choices).anyMatch(c -> c.target() == target && c.purpose() == alternative);
    var whittle =
        new RecipeRoutePlanner.Step(
            "PERFECT_CHAOS",
            List.of(WorkbenchOmen.WHITTLING.id()),
            List.of(target),
            List.of(),
            null);
    var result =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench,
            start,
            card,
            s -> ids(s).contains(SPIRIT),
            12000,
            true,
            40,
            List.of(fixedSteps(target).getFirst(), whittle));
    if (alternative == RecipeMoves.Purpose.LOW_CHAOS) {
      assertThat(result.routes()).isEmpty();
    } else {
      var route = result.routes().getFirst();
      assertThat(ids(result.states().get(route.stateIndices().getLast())))
          .contains(SPIRIT, MELEE)
          .doesNotContain(BREACH_ID);
      assertThat(route.steps().getLast().omenOutcomes().success().probability())
          .isEqualTo(route.probability());
    }
  }

  @Test
  void usesTheRevealedRemovalLevelAndCountsBothSafeEssenceDonors() {
    String cold = "amulet:suffix:of-haast";
    var original = fixture.item(ItemState.Rarity.RARE, SPIRIT, BREACH_ID, MELEE, cold);
    var whittling = Set.of(WorkbenchOmen.WHITTLING);
    assertThat(
            AbyssCraftingState.from(original, fixture.catalog)
                .chaosRemovalCandidates(whittling, fixture.catalog))
        .singleElement()
        .satisfies(slot -> assertThat(slot.modifier().modifierId()).isEqualTo(BREACH_ID));

    var hidden =
        original.withDesecrated(
            List.of(new ItemState.DesecratedSlot("hidden", AffixType.SUFFIX, null)));
    var hiddenState = AbyssCraftingState.from(hidden, fixture.catalog);
    assertThat(hiddenState.chaosRemovalCandidates(whittling, fixture.catalog))
        .anyMatch(slot -> slot.modifier() == null);
    assertThat(
            hiddenState.chaosRemovalCandidates(
                Set.of(WorkbenchOmen.WHITTLING, WorkbenchOmen.SINISTRAL_ERASURE), fixture.catalog))
        .singleElement()
        .satisfies(slot -> assertThat(slot.modifier().modifierId()).isEqualTo(BREACH_ID));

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
    assertThat(moves.qualityCleanup(original, card, Map.of(1, SPIRIT, 3, MELEE), false, false))
        .anyMatch(choice -> choice.target() == 0 && choice.move().omens().equals(whittling));
    var cleanup =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench,
            original,
            card,
            state -> ids(state).containsAll(List.of(SPIRIT, MELEE, cold, fixture.defences)),
            12000,
            true,
            40,
            List.of(
                fixedSteps(2).getFirst(),
                new RecipeRoutePlanner.Step(
                    "CHAOS", List.of(WorkbenchOmen.WHITTLING.id()), List.of(), List.of(), null),
                new RecipeRoutePlanner.Step(
                    essence.name(),
                    List.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()),
                    List.of(2),
                    List.of(),
                    null)));
    assertThat(cleanup.routes())
        .anySatisfy(
            route -> {
              var afterWhittling = cleanup.states().get(route.stateIndices().get(1));
              assertThat(ids(afterWhittling))
                  .contains(SPIRIT, MELEE, cold)
                  .doesNotContain(BREACH_ID, fixture.defences);
              assertThat(route.steps().get(1).acquired()).isEmpty();
              assertThat(route.steps().get(1).chance().probability()).isOne();
              assertThat(
                      route.probability() == null
                          ? route.probabilityBounds().lower()
                          : route.probability())
                  .isPositive();
            });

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
  void replaysFinalCapAndFamilyReplacementsUsingTheSelectedGreaterChaosPool() {
    for (String blocker : List.of(BREACH_ID, "amulet:prefix:lady-s")) {
      var start = revealedMelee(blocker, fixture.life, MELEE);
      var card = new RouteCards.Card(List.of(low(1, MELEE, start), low(2, SPIRIT, start)), 0);
      var whittle =
          new RecipeRoutePlanner.Step(
              "GREATER_CHAOS",
              List.of(WorkbenchOmen.WHITTLING.id()),
              List.of(2),
              List.of(),
              null,
              null,
              "PERFECT_CHAOS");
      boolean quality = blocker.equals(BREACH_ID);
      var steps = quality ? List.of(fixedSteps(2).getFirst(), whittle) : List.of(whittle);
      var result =
          RecipeRoutePlanner.evaluateFixed(
              fixture.workbench,
              start,
              card,
              s -> ids(s).contains(SPIRIT),
              12000,
              true,
              quality ? 40 : null,
              steps);
      var route = result.routes().getFirst();
      var actual = route.steps().getLast();
      assertThat(actual.action()).isEqualTo("GREATER_CHAOS");
      assertThat(ids(result.states().get(route.stateIndices().getLast())))
          .contains(MELEE, SPIRIT)
          .doesNotContain(blocker);
      var law =
          new RecipeTransitions(fixture.workbench, true)
              .successors(
                  start,
                  "GREATER_CHAOS",
                  Set.of(WorkbenchOmen.WHITTLING),
                  Set.of(SPIRIT),
                  12000,
                  false);
      assertThat(law.complete()).isTrue();
      var hit =
          law.outcomes().stream()
              .filter(
                  outcome ->
                      outcome.removedModifierIds().contains(blocker)
                          && ids(outcome.state()).contains(SPIRIT))
              .map(RecipeTransitions.Outcome::probability)
              .reduce(Fraction.ZERO, Fraction::add);
      assertThat(route.probability()).isCloseTo(RecipeRoutePlanner.decimal(hit), offset(1e-14));
    }
  }

  /** 미공개 접미와 동률인 임시 품질 접두를 제거할 수 있는 절사 조합만 후보로 남는다. */
  @Test
  void whittlingCanReplaceTheTemporaryCapAlongsideAHiddenSuffix() {
    var start =
        fixture
            .item(ItemState.Rarity.RARE, BREACH_ID, fixture.strength)
            .withDesecrated(List.of(new ItemState.DesecratedSlot("open", AffixType.SUFFIX, null)));
    var card =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        fixture.life,
                        List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))))),
            0);
    var moves = new RecipeMoves(fixture.workbench);
    var choices = moves.qualityCleanup(start, card, Map.of(), false, true);
    assertThat(choices)
        .filteredOn(c -> c.move().omens().contains(WorkbenchOmen.WHITTLING))
        .allMatch(c -> c.purpose() == RecipeMoves.Purpose.QUALITY_CAP_REMOVAL && c.target() == 1)
        .extracting(c -> c.move().omens())
        .containsExactlyInAnyOrder(
            Set.of(WorkbenchOmen.WHITTLING),
            Set.of(WorkbenchOmen.WHITTLING, WorkbenchOmen.SINISTRAL_ERASURE));
  }

  /** 채워진 접두와 이미 사용한 훼손 슬롯에서 희소 옵션을 보존하며 상한만 정신력으로 바꾸고 같은 실행을 재생한다. */
  @Test
  void searchesAndReplaysTheCapReplacementAfterTheOtherLowMethodsAreBlocked() {
    var start = revealedMelee(BREACH_ID, fixture.life, "amulet:prefix:azure", MELEE);
    var card = new RouteCards.Card(List.of(low(1, MELEE, start), low(2, SPIRIT, start)), 0);
    var existing = new RecipeMoves(fixture.workbench).choices(start, card, Map.of(1, MELEE));
    assertThat(existing)
        .noneMatch(
            c ->
                c.target() == 2
                    && (c.purpose() == RecipeMoves.Purpose.LOW_CHAOS
                        || c.purpose() == RecipeMoves.Purpose.LOW_EXALT
                        || c.purpose() == RecipeMoves.Purpose.BONE
                        || c.purpose() == RecipeMoves.Purpose.LOW_REVEAL));
    var found =
        RecipeRoutePlanner.calculate(
            fixture.workbench,
            start,
            List.of(card),
            s -> ids(s).containsAll(List.of(MELEE, SPIRIT)),
            12000,
            true,
            40);
    var route =
        found.routes().stream()
            .filter(
                r ->
                    r.steps().size() == 2
                        && r.steps().getFirst().action().equals("QUALITY_40")
                        && r.steps().getLast().action().equals("CHAOS")
                        && r.steps()
                            .getLast()
                            .omens()
                            .equals(List.of(WorkbenchOmen.WHITTLING.id())))
            .findFirst()
            .orElseThrow();
    var replaced = found.states().get(route.stateIndices().getLast());
    assertThat(replaced.explicits())
        .extracting(ModifierInstance::modifierId)
        .containsExactlyInAnyOrder(fixture.life, "amulet:prefix:azure", MELEE, SPIRIT);
    assertThat(replaced.desecrated()).isEqualTo(start.desecrated());
    assertThat(route.steps().getLast().acquired()).containsExactly(2);
    assertThat(route.steps().getLast().lost()).isEmpty();
    assertThat(route.steps().getLast().omenOutcomes()).isNotNull();
    var replay =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench,
            start,
            card,
            s -> ids(s).containsAll(List.of(MELEE, SPIRIT)),
            12000,
            true,
            40,
            fixedSteps(2));
    var fixed = replay.routes().getFirst();
    assertThat(fixed.steps()).isEqualTo(route.steps());
    assertThat(replay.states().get(fixed.stateIndices().getLast())).isEqualTo(replaced);
  }
}
