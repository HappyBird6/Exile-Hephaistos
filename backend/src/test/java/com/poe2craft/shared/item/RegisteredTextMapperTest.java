package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import com.poe2craft.shared.item.text.ItemTextService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Registered·텍스트·변환기 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code parser}: 파서 ({@code ItemTextService}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code legacySkillObservationsUseBundledProofAndRetainUnknownLevel()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code shrineSkillResolvesIdentityAndRetainsExplicitLevelWithoutInventingIt()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code socketObservationsDoNotPretendToBeArtificerCapacityAndRuneEffectsRemainSeparate()}:
 *       이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code everyRegisteredTopBaseWithoutImplicitAcceptsExactNormalIdentity()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code derivedPropertiesRemainInOriginalDocumentAndDoNotBecomeRawModifiers()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code onlyExactCatalogGrantedSkillLinesAreAccepted()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다.
 *   <li>{@code ambiguousNameNeverChoosesAnElementOrFirstCatalog()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다.
 *   <li>{@code mismatchAndUnknownPropertiesDoNotProduceLossyState()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다.
 *   <li>{@code compoundRangesBindByVerifiedEndpointsRatherThanAlphabeticStatOrder()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code multilineAdvancedModifierRemainsOneAffixAndOrphanMetadataStillBlocks()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code qualityAndUnrevealedSlotsSurviveMappingAndAbyssRoundTrip()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code revealedDesecratedHybridRetainsOneMarkedSlot()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다.
 * </ul>
 */
class RegisteredTextMapperTest {
  private final ItemTextService parser = new ItemTextService();

  /** 렌딩 스태프 원본의 스킬 관찰값과 일반 카오스 스킬 옵션을 함께 보존한다. */
  @Test
  void readsRendingStaffWithItsGrantedSkillAndChaosGemModifier() {
    var catalog = ItemCatalogLoader.loadTopBase("rending-staff");
    var input =
        """
        Item Class: Staves
        Rarity: Rare
        Test Staff
        Rending Staff
        --------
        Requires: Level 33, 60 Int
        Grants Skill: Soulrend
        --------
        Item Level: 82
        --------
        +2 to Level of all Chaos Spell Skills
        """;
    var result = new SolarTextMapper(catalog).map(parser.parseText(input));
    assertThat(result.issues()).isEmpty();
    assertThat(result.state().observations().grantedSkills())
        .containsExactly(new ItemObservations.GrantedSkill("Soulrend", null));
    assertThat(result.state().explicits())
        .singleElement()
        .satisfies(
            modifier ->
                assertThat(modifier.values()).containsEntry("chaos_spell_skill_gem_level_+", 2L));
  }

  /** 지팡이 시전 속도는 현행 범위를 우선하고 구버전에만 존재하는 수치도 가져온다. */
  @Test
  void mapsCurrentAndLegacyCastSpeedAcrossAllSixStaves() {
    for (var key :
        List.of(
            "dark-staff",
            "permafrost-staff",
            "reflecting-staff",
            "ravenous-staff",
            "perching-staff",
            "sanctified-staff")) {
      var catalog = ItemCatalogLoader.loadTopBase(key);
      var mapper = new SolarTextMapper(catalog);
      var text =
          """
          Item Class: Staves
          Rarity: Rare
          Test Staff
          %s
          --------
          Item Level: 82
          --------
          %d%% increased Cast Speed
          """;
      var current = mapper.map(parser.parseText(text.formatted(catalog.base().name(), 15)));
      var boundary = mapper.map(parser.parseText(text.formatted(catalog.base().name(), 19)));
      var legacy = mapper.map(parser.parseText(text.formatted(catalog.base().name(), 49)));
      var namedLegacy =
          mapper.map(
              parser.parseText(
                  text.formatted(catalog.base().name(), 19)
                      .replace(
                          "19% increased Cast Speed",
                          "{ Suffix Modifier \"of Talent\" (Tier: 7) }\n19% increased Cast Speed")));
      assertThat(current.issues()).as(key).isEmpty();
      assertThat(boundary.issues()).as(key).isEmpty();
      assertThat(legacy.issues()).as(key).isEmpty();
      assertThat(namedLegacy.issues()).as(key).isEmpty();
      assertThat(current.state().explicits())
          .containsExactly(
              new ModifierInstance(
                  "ordinary:1.0:staves:IncreasedCastSpeedTwoHand1_",
                  Map.of("base_cast_speed_+%", 15L)));
      assertThat(legacy.state().explicits())
          .containsExactly(
              new ModifierInstance(
                  "staves:suffix:of-prestidigitation:IncreasedCastSpeedTwoHand6",
                  Map.of("base_cast_speed_+%", 49L)));
      assertThat(boundary.state().explicits())
          .containsExactly(
              new ModifierInstance(
                  "ordinary:1.0:staves:IncreasedCastSpeedTwoHand2",
                  Map.of("base_cast_speed_+%", 19L)));
      assertThat(namedLegacy.state().explicits())
          .containsExactly(
              new ModifierInstance(
                  "staves:suffix:of-talent:IncreasedCastSpeedTwoHand1_",
                  Map.of("base_cast_speed_+%", 19L)));
    }
  }

  /** 현재 범위와 과거 범위가 겹치면 현재 옵션을 선택하고 과거에만 있었던 수치는 보존한다. */
  @Test
  void mapsBothCurrentAndLegacyQuarterstaffDamageRolls() {
    var mapper = new SolarTextMapper(ItemCatalogLoader.loadTopBase("steelpoint-quarterstaff"));
    var text =
        """
        Item Class: Quarterstaves
        Rarity: Rare
        Test Quarterstaff
        Steelpoint Quarterstaff
        --------
        Item Level: 82
        --------
        { Prefix Modifier "Burnished" (Tier: 8) }
        Adds 6 to %d Physical Damage
        """;
    var current = mapper.map(parser.parseText(text.formatted(12)));
    var previous = mapper.map(parser.parseText(text.formatted(15)));
    assertThat(current.issues()).isEmpty();
    assertThat(previous.issues()).isEmpty();
    assertThat(current.state().explicits())
        .singleElement()
        .satisfies(
            modifier ->
                assertThat(modifier.modifierId())
                    .isEqualTo("ordinary:1.0:quarterstaves:LocalAddedPhysicalDamageTwoHand2"));
    assertThat(previous.state().explicits())
        .singleElement()
        .satisfies(
            modifier ->
                assertThat(modifier.modifierId())
                    .isEqualTo("crossbow:prefix:burnished:LocalAddedPhysicalDamageTwoHand2"));
  }

  /** 공개 범위 안의 실제 수치만 고정 옵션으로 가져온다. */
  @Test
  void mapsOneHandMaceImplicitRollFromClipboard() {
    var catalog = ItemCatalogLoader.loadTopBase("brigand-mace");
    var mapper = new SolarTextMapper(catalog);
    String source =
        "Item Class: One Hand Maces\nRarity: Normal\nBrigand Mace\n--------\nItem Level: 82\n--------\nHits Break %d Armour (implicit)";
    var mapped = mapper.map(parser.parseText(source.formatted(20)));
    assertThat(mapped.issues()).isEmpty();
    assertThat(mapped.state().implicits())
        .containsExactly(
            new ModifierInstance(
                "brigand-mace:implicit:break-armour", Map.of("flat_armour_break_on_hit", 20L)));
    assertThat(mapper.map(parser.parseText(source.formatted(26))).state()).isNull();
  }

  @Test
  void mapsCelestialAlloyClipboardToTheVerifiedIncreasedCriticalChanceStat() {
    var catalog = EquipmentCurrencyCatalog.enrich(ItemCatalogLoader.loadTopBase("brigand-mace"));
    var previousId = "equipment:prefix:alloy-accuracy-critical-chance-hybrid1";
    assertThat(catalog.find(previousId).orElseThrow().tags()).contains("retired_1_0");
    var mapper = new SolarTextMapper(catalog);
    var source =
        """
        Item Class: One Hand Maces
        Rarity: Rare
        Test Mace
        Brigand Mace
        --------
        Item Level: 82
        --------
        Hits Break 20 Armour (implicit)
        --------
        { Prefix Modifier "Verisium" (Tier: 1) }
        +327 to Accuracy Rating
        5% increased Critical Hit Chance
        """;
    var imported = mapper.map(parser.parseText(source));
    assertThat(imported.issues()).isEmpty();
    assertThat(imported.state().explicits())
        .containsExactly(
            new ModifierInstance(
                previousId + "-v2",
                Map.of("accuracy_rating", 327L, "local_critical_strike_chance_+%", 5L)));
  }

  @Test
  void legacySkillObservationsUseBundledProofAndRetainUnknownLevel() {
    assertThat(
            BaseRegistry.observedGrantedSkill(
                "Metadata/Items/Weapons/OneHandWeapons/Wands/FourWand3",
                "Grants Skill: Level 12 Mana Drain"))
        .isEqualTo(new ItemObservations.GrantedSkill("Mana Drain", 12));
    assertThat(
            BaseRegistry.observedGrantedSkill(
                "Metadata/Items/Weapons/OneHandWeapons/Sceptres/FourSceptre1",
                "Grants Skill: Skeletal Warrior"))
        .isEqualTo(new ItemObservations.GrantedSkill("Skeletal Warrior", null));
  }

  @Test
  void shrineSkillResolvesIdentityAndRetainsExplicitLevelWithoutInventingIt() {
    var mapper =
        new SolarTextMapper(
            List.of(
                ItemCatalogLoader.loadTopBase("shrine-fire"),
                ItemCatalogLoader.loadTopBase("shrine-ice"),
                ItemCatalogLoader.loadTopBase("shrine-lightning")));
    for (var pair :
        java.util.Map.of(
                "Fire", "shrine-fire", "Ice", "shrine-ice", "Lightning", "shrine-lightning")
            .entrySet()) {
      String source =
          "Item Class: Sceptres\nRarity: Normal\nShrine Sceptre\n--------\nGrants Skill: Level 17 Purity of "
              + pair.getKey()
              + "\nItem Level: 82";
      var mapped = mapper.map(parser.parseText(source));
      assertThat(mapped.issues()).isEmpty();
      assertThat(mapped.state().baseItemId())
          .isEqualTo(BaseRegistry.topBases().get(pair.getValue()).id());
      assertThat(mapped.state().observations().grantedSkills())
          .containsExactly(new ItemObservations.GrantedSkill("Purity of " + pair.getKey(), 17));
      assertThat(
              mapper
                  .map(parser.parseText(source.replace("Level 17 ", "")))
                  .state()
                  .observations()
                  .grantedSkills()
                  .getFirst()
                  .level())
          .isNull();
      assertThat(mapper.map(parser.parseText(source.replace("Level 17", "Level 0"))).state())
          .isNull();
    }
  }

  @Test
  void socketObservationsDoNotPretendToBeArtificerCapacityAndRuneEffectsRemainSeparate() {
    var catalog = ItemCatalogLoader.loadTopBase("soldier");
    String source =
        "Item Class: Body Armours\nRarity: Normal\nSoldier Cuirass\n--------\nSockets: S S S S\nItem Level: 82\n--------\n20% increased Armour (rune)";
    var mapped = new SolarTextMapper(catalog).map(parser.parseText(source));
    assertThat(mapped.issues()).isEmpty();
    assertThat(mapped.state().augmentSockets()).isNull();
    assertThat(mapped.state().observations().socketCount()).isEqualTo(4);
    assertThat(mapped.state().observations().augmentEffects())
        .containsExactly("20% increased Armour (rune)");
    assertThat(mapped.state().explicits()).isEmpty();
  }

  @Test
  void everyRegisteredTopBaseWithoutImplicitAcceptsExactNormalIdentity() {
    int checked = 0;
    for (var base : BaseRegistry.topBases().values()) {
      var catalog = ItemCatalogLoader.loadTopBase(base.key());
      if (catalog.base().hasImplicit()) continue;
      String source =
          "Item Class: "
              + base.policy().itemClass()
              + "\nRarity: Normal\n"
              + base.name()
              + "\n--------\nItem Level: 82";
      var result = new SolarTextMapper(catalog).map(parser.parseText(source));
      assertThat(result.issues()).as(base.key()).isEmpty();
      assertThat(result.state().baseItemId()).isEqualTo(base.id());
      assertThat(result.state().snapshotId()).isEqualTo(catalog.metadata().snapshotId());
      assertThat(result.state().explicits()).isEmpty();
      checked++;
    }
    assertThat(checked).isGreaterThan(20);
  }

  @Test
  void derivedPropertiesRemainInOriginalDocumentAndDoNotBecomeRawModifiers() {
    String source =
        "Item Class: Body Armours\nRarity: Normal\nSoldier Cuirass\n--------\nArmour: 684 (augmented)\nQuality: +20%\nItem Level: 82";
    var parsed = parser.parseText(source);
    var mapper = new SolarTextMapper(ItemCatalogLoader.loadTopBase("soldier"));
    var result = mapper.map(parsed);
    assertThat(result.issues()).isEmpty();
    assertThat(result.state().explicits()).isEmpty();
    assertThat(parsed.text().originalText()).isEqualTo(source);
    assertThat(mapper.map(parser.parseText(source.replace("684 (augmented)", "unknown"))).state())
        .isNull();
    assertThat(
            mapper.map(parser.parseText(source.replace("+20%", "+50%"))).state().equipmentQuality())
        .isEqualTo(50);
    var overCap = mapper.map(parser.parseText(source.replace("+20%", "+51%")));
    assertThat(overCap.state()).isNull();
    assertThat(overCap.issues())
        .anyMatch(issue -> issue.message().equals("Invalid quality amount."));
  }

  @Test
  void onlyExactCatalogGrantedSkillLinesAreAccepted() {
    String source =
        "Item Class: Sceptres\nRarity: Normal\nOmen Sceptre\n--------\nSpirit: 100\nGrants Skill: Malice\nItem Level: 82";
    var mapper = new SolarTextMapper(ItemCatalogLoader.loadTopBase("omen"));
    assertThat(mapper.map(parser.parseText(source)).issues()).isEmpty();
    assertThat(mapper.map(parser.parseText(source.replace("Malice", "Unknown"))).state()).isNull();
  }

  @Test
  void ambiguousNameNeverChoosesAnElementOrFirstCatalog() {
    var fire = ItemCatalogLoader.loadTopBase("shrine-fire");
    var ice = ItemCatalogLoader.loadTopBase("shrine-ice");
    var mapper = new SolarTextMapper(List.of(fire, ice));
    var result =
        mapper.map(
            parser.parseText(
                "Item Class: Sceptres\nRarity: Normal\nShrine Sceptre\n--------\nItem Level: 82"));
    assertThat(result.mapped()).isFalse();
    assertThat(result.state()).isNull();
  }

  @Test
  void mismatchAndUnknownPropertiesDoNotProduceLossyState() {
    var catalog = ItemCatalogLoader.loadTopBase("soldier");
    var mapper = new SolarTextMapper(catalog);
    var source =
        "Item Class: Body Armours\nRarity: Normal\nSoldier Cuirass\n--------\nItem Level: 82";
    assertThat(mapper.map(parser.parseText(source.replace("Body Armours", "Amulets"))).mapped())
        .isFalse();
    var withQuality = source + "\nQuality: +20%";
    var parsed = parser.parseText(withQuality);
    assertThat(mapper.map(parsed).state().equipmentQuality()).isEqualTo(20);
    assertThat(parsed.text().originalText()).isEqualTo(withQuality);
    for (var suffix : List.of("\nDesecrated Prefix", "\nDesecrated Suffix", "\nCorrupted")) {
      var special = parser.parseText(source + suffix);
      assertThat(mapper.map(special).state()).isNull();
      assertThat(special.text().originalText()).isEqualTo(source + suffix);
    }
  }

  @Test
  void compoundRangesBindByVerifiedEndpointsRatherThanAlphabeticStatOrder() {
    var catalog = ItemCatalogLoader.loadRing();
    var definition = catalog.find("iron-ring:prefix:burnished").orElseThrow();
    String source =
        "Item Class: Rings\nRarity: Rare\nTest Ring\nIron Ring\n--------\nItem Level: 82"
            + "\n--------\nAdds 1 to 4 Physical Damage to Attacks (implicit)\n--------\n"
            + "{ Prefix Modifier \""
            + definition.name()
            + "\" (Tier: "
            + definition.tier()
            + ") }\n"
            + "Adds 3(2-3) to 5(4-6) Physical Damage to Attacks (fractured)";
    var result = new SolarTextMapper(catalog).map(parser.parseText(source));
    assertThat(result.issues()).isEmpty();
    assertThat(result.state().explicits())
        .containsExactly(
            new ModifierInstance(
                definition.id(),
                java.util.Map.of(
                    "attack_minimum_added_physical_damage",
                    3L,
                    "attack_maximum_added_physical_damage",
                    5L),
                true));
    assertThat(result.state().implicits()).hasSize(1);
    assertThat(
            new SolarTextMapper(catalog)
                .map(
                    parser.parseText(
                        source.replace("{ Prefix Modifier", "{ Desecrated Prefix Modifier")))
                .mapped())
        .isFalse();
    assertThat(
            new SolarTextMapper(catalog)
                .map(parser.parseText(source.replace("5(4-6)", "5(3-6)")))
                .mapped())
        .isFalse();
  }

  @Test
  void multilineAdvancedModifierRemainsOneAffixAndOrphanMetadataStillBlocks() {
    var catalog = ItemCatalogLoader.loadTopBase("soldier");
    var definition = catalog.find("rusted-cuirass:prefix:oyster-s").orElseThrow();
    String source =
        "Item Class: Body Armours\nRarity: Rare\nTest Armour\nSoldier Cuirass\n--------\nItem Level: 82\n--------\n"
            + "{ Prefix Modifier \""
            + definition.name()
            + "\" (Tier: "
            + definition.tier()
            + ") }\n"
            + "10% increased Armour\n+8 to maximum Life";
    var parsed = parser.parseText(source);
    var result = new SolarTextMapper(catalog).map(parsed);
    assertThat(result.issues()).isEmpty();
    assertThat(result.state().explicits())
        .containsExactly(
            new ModifierInstance(
                definition.id(),
                java.util.Map.of(
                    "base_maximum_life", 8L, "local_physical_damage_reduction_rating_+%", 10L)));
    assertThat(parsed.text().originalText()).isEqualTo(source);
    assertThat(
            new SolarTextMapper(catalog)
                .map(parser.parseText(source + "\n{ Prefix Modifier \"Unknown\" (Tier: 1) }"))
                .mapped())
        .isFalse();
  }

  @Test
  void qualityAndUnrevealedSlotsSurviveMappingAndAbyssRoundTrip() {
    var catalog = ItemCatalogLoader.loadTopBase("soldier");
    var source =
        "Item Class: Body Armours\nRarity: Rare\nTest Armour\nSoldier Cuirass\n--------\nQuality: +20% (augmented)\nItem Level: 82\n--------\nDesecrated Prefix\nDesecrated Suffix";
    var parsed = parser.parseText(source);
    var result = new SolarTextMapper(catalog).map(parsed);
    assertThat(result.issues()).isEmpty();
    assertThat(result.state().equipmentQuality()).isEqualTo(20);
    assertThat(result.state().desecrated()).hasSize(2).allMatch(s -> s.modifierId() == null);
    var abyss = AbyssCraftingState.from(result.state(), catalog);
    assertThat(abyss.storedItem()).isEqualTo(result.state());
    assertThat(parsed.text().originalText()).isEqualTo(source);
    var tooMany = source + "\nDesecrated Prefix\nDesecrated Prefix\nDesecrated Prefix";
    assertThat(new SolarTextMapper(catalog).map(parser.parseText(tooMany)).mapped()).isFalse();
  }

  @Test
  void revealedDesecratedHybridRetainsOneMarkedSlot() {
    var catalog = ItemCatalogLoader.loadTopBase("soldier");
    var d = catalog.find("rusted-cuirass:prefix:oyster-s").orElseThrow();
    String source =
        "Item Class: Body Armours\nRarity: Rare\nTest Armour\nSoldier Cuirass\n--------\nItem Level: 82\n--------\n"
            + "{ Desecrated Prefix Modifier \""
            + d.name()
            + "\" (Tier: "
            + d.tier()
            + ") }\n"
            + "10% increased Armour\n+8 to maximum Life";
    var result = new SolarTextMapper(catalog).map(parser.parseText(source));
    assertThat(result.issues()).isEmpty();
    assertThat(result.state().desecrated()).hasSize(1);
    assertThat(result.state().desecrated().getFirst().modifierId()).isEqualTo(d.id());
    assertThat(AbyssCraftingState.from(result.state(), catalog).storedItem())
        .isEqualTo(result.state());
  }
}
