package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.ModifierInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** 승급의 실제 목표 적중과 준비만 끝난 결과를 같은 시작 상태에서 검증한다. */
class RecipeUpgradeBranchesTest {
  /** 접미가 가득 차면 기본 엑잘의 접두 더미를 교체해, 기존 미공개 접두를 마지막 공개까지 보존할 수 있다. */
  @Test
  void addsOnePrefixDummyAlongsideTheReservedRevealAndReplaysBothRemovalResults() {
    var fixture = new RecipeTransitionsTest();
    String melee = "amulet:suffix:of-battle";
    String cold = "amulet:suffix:of-haast";
    var base =
        fixture
            .item(ItemState.Rarity.RARE, melee, cold, fixture.strength)
            .withDesecrated(
                List.of(new ItemState.DesecratedSlot("reserved", AffixType.PREFIX, null)));
    String essence = "PERFECT_ESSENCE_ENHANCEMENT";
    String prefixRemoval = WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id();
    var options = new ArrayList<RouteCards.Option>();
    for (var suffix : base.explicits()) {
      options.add(
          new RouteCards.Option(
              options.size() + 1,
              Map.of(
                  suffix.modifierId(),
                  List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M)))));
    }
    options.add(
        new RouteCards.Option(
            4, Map.of(fixture.defences, List.of(new RouteCards.Source("C", essence, null)))));
    options.add(
        new RouteCards.Option(
            5,
            Map.of(
                fixture.life, List.of(new RouteCards.Source("D", "Preserved_Collarbone", null)))));
    var card = new RouteCards.Card(options, 0);
    var targets = Set.of(melee, cold, fixture.strength, fixture.defences, fixture.life);
    Predicate<ItemState> complete =
        item ->
            item.explicits().stream()
                .map(ModifierInstance::modifierId)
                .toList()
                .containsAll(targets);
    var search =
        RecipeRoutePlanner.calculate(
            fixture.workbench, base, List.of(card), complete, 100_000, true, null);
    var keep =
        search.routes().stream()
            .filter(
                r ->
                    r.steps().stream()
                        .map(RecipeRoutePlanner.Step::action)
                        .toList()
                        .equals(List.of("EXALTED", essence, "REVEAL")))
            .filter(
                r ->
                    r.steps().getFirst().dummy()
                        && r.steps().get(1).omens().equals(List.of(prefixRemoval)))
            .toList();
    assertThat(keep)
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.steps().getFirst().omens()).isEmpty();
              assertThat(r.steps().get(1).consumedDesecratedSlot()).isFalse();
              assertThat(r.steps().get(1).chance().probability()).isEqualTo(.5);
              assertThat(r.probability()).isEqualTo(.5);
              assertThat(search.states().get(r.stateIndices().get(1)).desecrated())
                  .isEqualTo(base.desecrated());
            });
    var spend =
        search.routes().stream()
            .filter(
                r ->
                    r.steps().getFirst().action().equals(essence)
                        && r.steps().getFirst().omens().equals(List.of(prefixRemoval))
                        && r.steps().getFirst().consumedDesecratedSlot())
            .filter(
                r ->
                    r.steps().stream()
                        .map(RecipeRoutePlanner.Step::action)
                        .toList()
                        .equals(List.of(essence, "Preserved_Collarbone", "REVEAL")))
            .findFirst()
            .orElseThrow();
    assertThat(spend.probability()).isOne();
    assertThat(search.states().get(spend.stateIndices().getFirst()).desecrated()).isEmpty();
    var rebuilt =
        search.routes().stream()
            .filter(
                r ->
                    r.steps().stream()
                        .map(RecipeRoutePlanner.Step::action)
                        .toList()
                        .equals(List.of("EXALTED", essence, "Preserved_Collarbone", "REVEAL")))
            .filter(
                r ->
                    r.steps().getFirst().equals(keep.getFirst().steps().getFirst())
                        && r.steps().get(1).omens().equals(List.of(prefixRemoval))
                        && r.steps().get(1).consumedDesecratedSlot())
            .toList();
    // 생명력 목표를 엑잘에서 이미 얻은 질량은 별도 럭키 경로에 속한다. 낮은 생명력 티어가 남으면 마지막 공개를 막는다.
    var exalt =
        fixture
            .workbench
            .abyssPlan(
                AbyssCraftingState.from(base, fixture.catalog), WorkbenchCurrency.EXALTED, Set.of())
            .branches()
            .getFirst();
    var life = fixture.catalog.find(fixture.life).orElseThrow();
    long total = exalt.candidates().stream().mapToLong(ModifierDefinition::weight).sum();
    long unblocked =
        exalt.candidates().stream()
            .filter(d -> java.util.Collections.disjoint(d.familyIds(), life.familyIds()))
            .mapToLong(ModifierDefinition::weight)
            .sum();
    double hiddenAndNonGoal = (total - life.weight()) / (2.0 * total);
    double recovered = unblocked / (2.0 * total);
    assertThat(recovered).isPositive().isLessThan(hiddenAndNonGoal);
    assertThat(rebuilt)
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.steps().get(1).chance().probability()).isEqualTo(hiddenAndNonGoal);
              assertThat(r.probability()).isEqualTo(recovered);
              assertThat(r.steps().get(1).acquired()).containsExactly(4);
              var staged = search.states().get(r.stateIndices().getFirst());
              var after = search.states().get(r.stateIndices().get(1));
              assertThat(after.desecrated()).isEmpty();
              assertThat(after.explicits()).containsAll(staged.explicits());
              assertThat(search.states().get(r.stateIndices().get(2)).desecrated())
                  .singleElement()
                  .satisfies(slot -> assertThat(slot.modifierId()).isNull());
            });
    var lucky =
        search.routes().stream()
            .filter(
                r ->
                    r.steps().size() == 2
                        && r.steps().getFirst().action().equals("EXALTED")
                        && r.steps().getFirst().acquired().equals(List.of(5))
                        && r.steps().getFirst().omens().isEmpty()
                        && r.steps().getLast().omens().equals(List.of(prefixRemoval))
                        && r.steps().getLast().consumedDesecratedSlot())
            .toList();
    assertThat(lucky)
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.lucky()).isTrue();
              assertThat(r.probability()).isEqualTo(life.weight() / (2.0 * total));
            });
    var noNewBone = new ArrayList<>(keep.getFirst().steps());
    noNewBone.set(1, noNewBone.get(1).withConsumedDesecratedSlot(true));
    assertThat(
            RecipeRoutePlanner.evaluateFixed(
                    fixture.workbench, base, card, complete, 100_000, true, null, noNewBone)
                .routes())
        .isEmpty();
    var legacy = new ArrayList<>(keep.getFirst().steps());
    legacy.set(
        0,
        new RecipeRoutePlanner.Step(
            "EXALTED",
            List.of(WorkbenchOmen.SINISTRAL_EXALTATION.id()),
            List.of(),
            List.of(),
            null));
    for (var steps :
        List.of(
            keep.getFirst().steps(),
            spend.steps(),
            legacy,
            rebuilt.getFirst().steps(),
            lucky.getFirst().steps())) {
      var replay =
          RecipeRoutePlanner.evaluateFixed(
              fixture.workbench, base, card, complete, 100_000, true, null, steps);
      assertThat(replay.routes())
          .singleElement()
          .satisfies(
              r -> {
                assertThat(r.probability()).isEqualTo(steps.getLast().reachChance().probability());
                assertThat(r.steps().getFirst().omens()).isEqualTo(steps.getFirst().omens());
                assertThat(complete.test(replay.states().get(r.stateIndices().getLast()))).isTrue();
              });
    }
    // 재뼈가 접두 예약을 복구한 뒤에도 비어 있는 접미에 남은 목표를 붙이고 마지막에 공개할 수 있다.
    var twoSuffixes =
        RecipeStateGroups.withAffixes(
            base,
            base.rarity(),
            base.explicits().stream()
                .filter(m -> !m.modifierId().equals(fixture.strength))
                .toList());
    int strength =
        options.stream()
            .filter(o -> o.tiers().containsKey(fixture.strength))
            .findFirst()
            .orElseThrow()
            .number();
    // 새 뼈만 보면 M 힘이 H 생명력보다 우선이어도, 소모한 접두 슬롯의 원래 예약은 생명력이다.
    var competing = new ArrayList<>(options);
    var bone = new RouteCards.Source("D", "Preserved_Collarbone", null);
    competing.set(
        strength - 1,
        new RouteCards.Option(
            strength,
            Map.of(
                fixture.strength,
                List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M), bone))));
    competing.set(
        4,
        new RouteCards.Option(
            5,
            Map.of(
                fixture.life,
                List.of(new RouteCards.Source("B", null, RouteCards.Frequency.H), bone))));
    var fillStrength =
        new RecipeRoutePlanner.Step(
            "EXALTED",
            List.of(WorkbenchOmen.DEXTRAL_EXALTATION.id()),
            List.of(strength),
            List.of(),
            null);
    var repair =
        List.of(
            legacy.getFirst(),
            rebuilt.getFirst().steps().get(1),
            new RecipeRoutePlanner.Step(
                "Preserved_Collarbone",
                List.of("Omen_of_Sinistral_Necromancy"),
                List.of(),
                List.of(),
                null),
            fillStrength,
            keep.getFirst().steps().getLast());
    var moreGoals =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench,
            twoSuffixes,
            new RouteCards.Card(competing, 0),
            complete,
            100_000,
            true,
            null,
            repair);
    assertThat(moreGoals.routes())
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.probability()).isPositive();
              assertThat(r.steps().stream().map(RecipeRoutePlanner.Step::acquired))
                  .containsExactly(List.of(), List.of(4), List.of(), List.of(strength), List.of(5));
              assertThat(moreGoals.states().get(r.stateIndices().get(3)).desecrated())
                  .singleElement()
                  .satisfies(s -> assertThat(s.modifierId()).isNull());
            });
  }

  /** 같은 쪽 더미·미공개 슬롯·기존 목표 중 기존 M/H가 지워지면 그 옵션을 다시 얻은 경우만 완주한다. */
  @Test
  void replacementCanLoseAndRegainAnExistingGoalBesideTheReservedSlot() {
    var fixture = new RecipeTransitionsTest();
    String mana = "amulet:prefix:azure";
    var suffixes = List.of(fixture.strength, "amulet:suffix:of-battle", "amulet:suffix:of-haast");
    var base =
        fixture
            .item(ItemState.Rarity.RARE, mana, suffixes.get(0), suffixes.get(1), suffixes.get(2))
            .withDesecrated(
                List.of(new ItemState.DesecratedSlot("reserved", AffixType.PREFIX, null)));
    var essence = "PERFECT_ESSENCE_ENHANCEMENT";
    var goals = new ArrayList<RouteCards.Option>();
    var ids =
        List.of(
            mana,
            suffixes.get(0),
            suffixes.get(1),
            suffixes.get(2),
            fixture.defences,
            fixture.life);
    for (int i = 0; i < ids.size(); i++) {
      var source =
          switch (i) {
            case 4 -> new RouteCards.Source("C", essence, null);
            case 5 -> new RouteCards.Source("D", "Preserved_Collarbone", null);
            default -> new RouteCards.Source("B", null, RouteCards.Frequency.M);
          };
      goals.add(new RouteCards.Option(i + 1, Map.of(ids.get(i), List.of(source))));
    }
    var card = new RouteCards.Card(goals, 0);
    Predicate<ItemState> reached =
        item ->
            item.explicits().stream().map(ModifierInstance::modifierId).toList().containsAll(ids);
    var selected =
        List.of(
            new RecipeRoutePlanner.Step("EXALTED", List.of(), List.of(), List.of(), null),
            new RecipeRoutePlanner.Step(
                essence,
                List.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()),
                List.of(5),
                List.of(1),
                null),
            new RecipeRoutePlanner.Step(
                "ANNULMENT",
                List.of(WorkbenchOmen.SINISTRAL_ANNULMENT.id()),
                List.of(),
                List.of(),
                null),
            new RecipeRoutePlanner.Step("EXALTED", List.of(), List.of(1), List.of(), null),
            new RecipeRoutePlanner.Step("REVEAL", List.of(), List.of(6), List.of(), null));
    var replay =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench, base, card, reached, 100_000, true, null, selected);
    var recovered = replay.routes().getFirst();
    var search =
        RecipeRoutePlanner.calculate(
            fixture.workbench, base, List.of(card), reached, 100_000, true, null);
    assertThat(search.routes())
        .anySatisfy(
            r -> {
              assertThat(r.steps())
                  .extracting(RecipeRoutePlanner.Step::action)
                  .containsExactlyElementsOf(
                      selected.stream().map(RecipeRoutePlanner.Step::action).toList());
              assertThat(r.steps().get(1).omens()).isEqualTo(selected.get(1).omens());
              assertThat(r.steps().get(1).lost()).containsExactly(1);
              assertThat(r.steps().get(2).omens()).isEqualTo(selected.get(2).omens());
              assertThat(r.probability()).isEqualTo(recovered.probability());
            });
    var afterEssence = replay.states().get(recovered.stateIndices().get(1));
    assertThat(afterEssence.desecrated()).isEqualTo(base.desecrated());
    assertThat(afterEssence.explicits())
        .extracting(ModifierInstance::modifierId)
        .doesNotContain(mana);
    assertThat(recovered.steps().get(1).consumedDesecratedSlot()).isFalse();
    // 기존 마나를 잃는 에센스의 세 제거 대상은 기존 마나·미공개 슬롯·엑잘 더미다.
    // 더미가 목표 생명력에 적중했다면 해당 질량은 별도 럭키 경로에서만 후속 에센스에 들어간다.
    var firstPool =
        fixture
            .workbench
            .abyssPlan(
                AbyssCraftingState.from(base, fixture.catalog), WorkbenchCurrency.EXALTED, Set.of())
            .branches()
            .getFirst()
            .candidates();
    long firstTotal = firstPool.stream().mapToLong(ModifierDefinition::weight).sum();
    long firstMiss =
        firstPool.stream()
            .filter(d -> !d.id().equals(fixture.life))
            .mapToLong(ModifierDefinition::weight)
            .sum();
    assertThat(recovered.steps().get(1).chance().probability())
        .isEqualTo(firstMiss / (3d * firstTotal));
    assertThat(recovered.steps().get(2).chance().probability()).isEqualTo(1d / 3);
    var open = replay.states().get(recovered.stateIndices().get(2));
    var redraw =
        fixture
            .workbench
            .abyssPlan(
                AbyssCraftingState.from(open, fixture.catalog), WorkbenchCurrency.EXALTED, Set.of())
            .branches()
            .getFirst()
            .candidates();
    long manaWeight =
        redraw.stream().filter(d -> d.id().equals(mana)).findFirst().orElseThrow().weight();
    long redrawTotal = redraw.stream().mapToLong(ModifierDefinition::weight).sum();
    assertThat(recovered.probability())
        .isEqualTo((double) firstMiss * manaWeight / (9d * firstTotal * redrawTotal));
    assertThat(reached.test(replay.states().get(recovered.stateIndices().getLast()))).isTrue();

    var low = new ArrayList<>(goals);
    low.set(
        0,
        new RouteCards.Option(
            1, Map.of(mana, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L)))));
    assertThat(
            RecipeRoutePlanner.evaluateFixed(
                    fixture.workbench,
                    base,
                    new RouteCards.Card(low, 0),
                    reached,
                    100_000,
                    true,
                    null,
                    selected)
                .routes())
        .isEmpty();
  }

  /** 냉기 승급은 의도한 획득이다. 추가 접미가 제거되면 냉기를 유지하며 냉기가 제거된 경우에만 다시 얻는다. */
  @Test
  void replacementKeepsOrLosesTheActualUpgradeEssenceGoal() {
    var fixture = new RecipeTransitionsTest();
    String spirit = "amulet:prefix:countess";
    String cold = "amulet:suffix:of-the-yeti";
    var target =
        new RouteCards.Card(
            List.of(
                new RouteCards.Option(
                    1,
                    Map.of(
                        spirit, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.L)))),
                new RouteCards.Option(
                    2,
                    Map.of(
                        fixture.defences,
                        List.of(new RouteCards.Source("C", "PERFECT_ESSENCE_ENHANCEMENT", null)))),
                new RouteCards.Option(
                    3,
                    Map.of(
                        cold,
                        List.of(
                            new RouteCards.Source("B", null, RouteCards.Frequency.M),
                            new RouteCards.Source("E", "ESSENCE_THAWING", null))))),
            0);
    Predicate<ItemState> complete =
        item ->
            item.explicits().stream()
                .map(ModifierInstance::modifierId)
                .toList()
                .containsAll(List.of(spirit, cold, fixture.defences));
    var upgrade =
        new RecipeRoutePlanner.Step("ESSENCE_THAWING", List.of(), List.of(3), List.of(), null);
    var suffix =
        new RecipeRoutePlanner.Step(
            "EXALTED", List.of("Omen_of_Dextral_Exaltation"), List.of(), List.of(), null);
    var keep =
        new RecipeRoutePlanner.Step(
            "PERFECT_ESSENCE_ENHANCEMENT",
            List.of("Omen_of_Dextral_Crystallisation"),
            List.of(2),
            List.of(),
            null);
    var lose =
        new RecipeRoutePlanner.Step(keep.action(), keep.omens(), List.of(2), List.of(3), null);
    var recover = new RecipeRoutePlanner.Step("EXALTED", List.of(), List.of(3), List.of(), null);
    var magic = fixture.item(ItemState.Rarity.MAGIC, spirit);
    var recovered =
        RecipeRoutePlanner.evaluateFixed(
            fixture.workbench,
            magic,
            target,
            complete,
            10000,
            true,
            null,
            List.of(upgrade, lose, recover));
    assertThat(recovered.routes())
        .singleElement()
        .satisfies(
            route -> {
              assertThat(route.lucky()).isFalse();
              assertThat(route.order()).containsExactly(3, 2, 3);
              assertThat(route.steps().get(1).lost()).containsExactly(3);
              assertThat(recovered.states().get(route.stateIndices().get(1)).explicits())
                  .extracting(ModifierInstance::modifierId)
                  .containsExactlyInAnyOrder(spirit, fixture.defences);
            });

    for (boolean fromNormal : List.of(false, true)) {
      var steps = new ArrayList<RecipeRoutePlanner.Step>();
      if (fromNormal)
        steps.add(
            new RecipeRoutePlanner.Step("TRANSMUTATION", List.of(), List.of(1), List.of(), null));
      steps.addAll(List.of(upgrade, suffix, keep));
      var kept =
          RecipeRoutePlanner.evaluateFixed(
              fixture.workbench,
              fromNormal ? fixture.item(ItemState.Rarity.NORMAL) : magic,
              target,
              complete,
              10000,
              true,
              null,
              steps);
      assertThat(kept.routes())
          .singleElement()
          .satisfies(
              route -> {
                assertThat(route.lucky()).isEqualTo(fromNormal);
                assertThat(route.order()).isEqualTo(fromNormal ? List.of(1, 3, 2) : List.of(3, 2));
                int essenceIndex = fromNormal ? 1 : 0;
                var essence = route.steps().get(essenceIndex);
                assertThat(essence.acquired()).containsExactly(3);
                assertThat(essence.dummy()).isFalse();
                assertThat(essence.chance().probability()).isEqualTo(1);
                var filler = route.steps().get(essenceIndex + 1);
                assertThat(filler.dummy()).isTrue();
                assertThat(filler.chance().probability()).isEqualTo(1);
                assertThat(route.steps().getLast().lost()).isEmpty();
                assertThat(route.steps().getLast().chance().probability()).isEqualTo(0.5);
                var frames =
                    route.stateIndices().subList(essenceIndex, steps.size()).stream()
                        .map(i -> kept.states().get(i).explicits())
                        .toList();
                var coldMod =
                    frames.getFirst().stream()
                        .filter(m -> m.modifierId().equals(cold))
                        .findFirst()
                        .orElseThrow();
                assertThat(frames).allSatisfy(mods -> assertThat(mods).contains(coldMod));
                var filled = kept.states().get(route.stateIndices().get(essenceIndex + 1));
                assertThat(
                        new RecipeMoves(fixture.workbench)
                            .choices(filled, target, Map.of(1, spirit, 3, cold)))
                    .noneMatch(c -> c.target() == 2 && c.followup() != null);
              });
    }
  }

  /** 기본 제왕의 목표 적중과 빗나간 뒤의 기본 엑잘 적중이 별도 경로이고 상위 등급은 생성하지 않는다. */
  @Test
  void branchesOnTheActualRegalOutcomeAndUsesTheGradePool() {
    var fixture = new RecipeTransitionsTest();
    var start = fixture.item(ItemState.Rarity.MAGIC, fixture.strength);
    var option =
        new RouteCards.Option(
            1,
            Map.of(
                fixture.life, List.of(new RouteCards.Source("B", null, RouteCards.Frequency.M))));
    var result =
        RecipeRoutePlanner.calculate(
            fixture.workbench,
            start,
            List.of(new RouteCards.Card(List.of(option), 0)),
            item -> item.explicits().stream().anyMatch(m -> m.modifierId().equals(fixture.life)),
            100000,
            true,
            null);
    var direct =
        result.routes().stream()
            .filter(r -> r.steps().size() == 1)
            .map(r -> r.steps().getFirst())
            .filter(s -> s.omens().isEmpty() && s.action().endsWith("REGAL"))
            .toList();
    assertThat(direct).extracting(RecipeRoutePlanner.Step::action).containsExactly("REGAL");
    assertThat(result.routes().stream().flatMap(r -> r.steps().stream()))
        .allMatch(s -> !s.action().startsWith("GREATER_") && !s.action().startsWith("PERFECT_"));
    assertThat(direct).allSatisfy(s -> assertThat(s.acquired()).containsExactly(1));
    var throughMiss =
        result.routes().stream()
            .filter(
                r ->
                    r.steps().size() == 2
                        && r.steps().getFirst().action().endsWith("REGAL")
                        && r.steps().getLast().action().equals("EXALTED")
                        && r.steps().stream().allMatch(s -> s.omens().isEmpty()))
            .toList();
    assertThat(throughMiss).extracting(r -> r.steps().getFirst().action()).containsExactly("REGAL");
    for (var route : throughMiss) {
      var upgraded = result.states().get(route.stateIndices().getFirst());
      assertThat(upgraded.rarity()).isEqualTo(ItemState.Rarity.RARE);
      assertThat(upgraded.explicits()).hasSize(2);
      assertThat(upgraded.explicits()).noneMatch(m -> m.modifierId().equals(fixture.life));
      assertThat(route.steps().getFirst().acquired()).isEmpty();
      assertThat(route.steps().getLast().acquired()).containsExactly(1);
      assertThat(route.order()).containsExactly(1);
    }
  }

  /** 선택한 화폐의 징조·홈은 유지되며, 재생에서는 각 등급의 실제 작업대 추첨 풀을 사용한다. */
  @Test
  void mapsOnlyTheFiveGradedOrbFamiliesAndChecksTheSelectedRollPool() {
    var omens = Set.of(WorkbenchOmen.SINISTRAL_CORONATION);
    for (var family : List.of("TRANSMUTATION", "AUGMENTATION", "REGAL", "EXALTED", "CHAOS")) {
      var basic = new RecipeMoves.Move(family, omens, 1);
      for (var prefix : List.of("GREATER_", "PERFECT_")) {
        assertThat(RecipeMoves.baseMove(new RecipeMoves.Move(prefix + family, omens, 1)))
            .isEqualTo(basic);
      }
    }
    for (var material :
        List.of("REGAL", "GREATER_ESSENCE_BODY", "PERFECT_ESSENCE_ENHANCEMENT", "REVEAL")) {
      var original = new RecipeMoves.Move(material);
      assertThat(RecipeMoves.baseMove(original)).isSameAs(original);
    }
    var fixture = new RecipeTransitionsTest();
    var start = fixture.item(ItemState.Rarity.MAGIC, fixture.strength);
    assertThat(
            fixture
                .law
                .successors(start, "GREATER_REGAL", omens, Set.of(fixture.life), 100, false)
                .outcomes())
        .isNotEmpty();
    assertThat(
            fixture
                .law
                .successors(start, "PERFECT_REGAL", omens, Set.of(fixture.life), 100, false)
                .outcomes())
        .isEmpty();
  }
}
