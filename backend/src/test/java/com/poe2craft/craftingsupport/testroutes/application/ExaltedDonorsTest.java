package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Chance;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import java.util.List;
import org.junit.jupiter.api.Test;

class ExaltedDonorsTest {
  @Test
  void selectsTheExaltOnlyWhenBothVerifiedPathsImmediatelyConsumeTheSameGuaranteedDonor() {
    var fixture = new RecipeTransitionsTest();
    var rare = ItemState.Rarity.RARE;
    var start = fixture.item(rare, fixture.strength);
    var boneItem =
        start.withDesecrated(
            List.of(new ItemState.DesecratedSlot("hidden", AffixType.PREFIX, null)));
    var after = fixture.item(rare, fixture.strength, fixture.defences);
    var states = List.of(fixture.item(rare, fixture.strength, fixture.life), boneItem, after);
    var chance = new Chance(1d, null);
    var exalt =
        new Step(
            "EXALTED",
            List.of(WorkbenchOmen.SINISTRAL_EXALTATION.id()),
            List.of(),
            List.of(),
            null,
            chance,
            null,
            null,
            null,
            null,
            false,
            true,
            null,
            chance,
            false,
            null,
            false);
    var bone =
        new Step(
            "Preserved_Collarbone",
            List.of("Omen_of_Sinistral_Necromancy"),
            List.of(),
            List.of(),
            null,
            chance,
            null,
            null);
    var replacement =
        new Step(
            "PERFECT_ESSENCE_ENHANCEMENT",
            List.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()),
            List.of(2),
            List.of(),
            null,
            chance,
            null,
            null);
    var ordinary = new Route(0, List.of(2), List.of(exalt, replacement), 1d, List.of(0, 2));
    var consumed =
        new Route(
            0,
            List.of(2),
            List.of(bone, replacement.withConsumedDesecratedSlot(true)),
            1d,
            List.of(1, 2));
    assertThat(ExaltedDonors.prefer(fixture.catalog, start, states, List.of(consumed, ordinary)))
        .containsExactly(ordinary);
    assertThat(ExaltedDonors.prefer(fixture.catalog, start, states, List.of(consumed)))
        .containsExactly(consumed);
    var uncertainReplacement =
        new Step(
            replacement.action(),
            replacement.omens(),
            replacement.acquired(),
            List.of(),
            null,
            new Chance(0.5, null),
            null,
            null);
    var risky =
        new Route(
            0,
            List.of(2),
            List.of(bone, uncertainReplacement.withConsumedDesecratedSlot(true)),
            0.5,
            List.of(1, 2));
    var uncertainExalt =
        new Route(0, List.of(2), List.of(exalt, uncertainReplacement), 0.5, List.of(0, 2));
    assertThat(ExaltedDonors.prefer(fixture.catalog, start, states, List.of(risky, uncertainExalt)))
        .containsExactly(risky, uncertainExalt);
    var reveal = new Step("REVEAL", List.of(), List.of(1), List.of(), null, chance, null, null);
    var reserved = new Route(0, List.of(1), List.of(bone, reveal), 1d, List.of(1, 0));
    assertThat(ExaltedDonors.prefer(fixture.catalog, start, states, List.of(reserved, ordinary)))
        .containsExactly(reserved, ordinary);
  }

  @Test
  void everyReplacementEssencePrefersTheVerifiedExaltEvenWhenTheBonePrecedesTheTargetDraw() {
    var fixture = new RecipeTransitionsTest();
    var rare = ItemState.Rarity.RARE;
    var start = fixture.item(rare);
    var rolled = fixture.item(rare, fixture.strength);
    var staged = fixture.item(rare, fixture.strength, fixture.life);
    var after = fixture.item(rare, fixture.strength, fixture.defences);
    var hidden = List.of(new ItemState.DesecratedSlot("new", AffixType.PREFIX, null));
    var states =
        List.of(start.withDesecrated(hidden), rolled.withDesecrated(hidden), rolled, staged, after);
    var certain = new Chance(1.0, null);
    var draw =
        new Step(
            "PERFECT_EXALTED",
            List.of(),
            List.of(1),
            List.of(),
            null,
            new Chance(.25, null),
            null,
            null);
    var bone =
        new Step(
            "Preserved_Collarbone", List.of(), List.of(), List.of(), null, certain, null, null);
    var dummy =
        new Step(
            "EXALTED", List.of(), List.of(), List.of(), null, certain, null, null, null, null,
            false, true, null, certain, false, null, false);
    for (var currency : WorkbenchCurrency.values()) {
      if (!Step.replacementEssence(currency.name())) continue;
      var replacement =
          new Step(
              currency.name(),
              List.of(WorkbenchOmen.SINISTRAL_CRYSTALLISATION.id()),
              List.of(2),
              List.of(),
              null,
              certain,
              null,
              null);
      var ordinary =
          new Route(0, List.of(1, 2), List.of(draw, dummy, replacement), .25, List.of(2, 3, 4));
      var spent =
          new Route(
              0,
              List.of(1, 2),
              List.of(bone, draw, replacement.withConsumedDesecratedSlot(true)),
              .25,
              List.of(0, 1, 4));
      assertThat(ExaltedDonors.prefer(fixture.catalog, start, states, List.of(spent, ordinary)))
          .as(currency.name())
          .containsExactly(ordinary);
      var recovery = new ExaltedDonors.Recovery(fixture.catalog, 0);
      var spentFrames = List.of(start, states.get(0), states.get(1), after);
      assertThat(recovery.consider(spent, spentFrames)).isSameAs(spent);
      assertThat(recovery.needsAlternative()).isTrue();
      assertThat(recovery.consider(ordinary, List.of(start, rolled, staged, after)))
          .isSameAs(ordinary);
      assertThat(recovery.needsAlternative()).isFalse();
      // 이미 일어난 훼손은 복구 분기가 다시 선택할 준비 화폐가 아니다.
      var historical = new ExaltedDonors.Recovery(fixture.catalog, 1);
      historical.consider(spent, spentFrames);
      assertThat(historical.needsAlternative()).isFalse();

      var easierDraw =
          new Step(
              draw.action(),
              draw.omens(),
              draw.acquired(),
              draw.lost(),
              null,
              new Chance(.5, null),
              null,
              null);
      var better =
          new Route(
              0,
              ordinary.order(),
              List.of(easierDraw, dummy, replacement),
              .5,
              ordinary.stateIndices());
      assertThat(ExaltedDonors.prefer(fixture.catalog, start, states, List.of(spent, better)))
          .as(currency.name())
          .containsExactly(better);
      var usefulBone =
          new Route(
              0,
              spent.order(),
              List.of(bone, easierDraw, spent.steps().getLast()),
              .5,
              spent.stateIndices());
      assertThat(
              ExaltedDonors.prefer(fixture.catalog, start, states, List.of(usefulBone, ordinary)))
          .as(currency.name())
          .containsExactly(usefulBone, ordinary);
    }
  }
}
