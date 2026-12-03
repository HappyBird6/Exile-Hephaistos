package com.poe2craft.craftingsupport.testroutes.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Chance;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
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
}
