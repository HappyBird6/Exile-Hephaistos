package com.poe2craft.shared.item;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.item.infrastructure.ItemCatalogLoader;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 공개된·방어구·가중치목록 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code RESTORED_POOLS}: 후보풀목록 ({@code Set<String>}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code historicalPoolsMatchPreservedSourceWeights()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *       사용하는 예외: {@code Exception}.
 * </ul>
 */
class PublishedArmourWeightsTest {
  private static final Set<String> RESTORED_POOLS =
      Set.of(
          "adherent-cuffs",
          "ancestral-tiara",
          "austere-garb",
          "blacksteel-gauntlets",
          "blacksteel-sabatons",
          "conjurer-mantle",
          "corsair-coat",
          "cryptic-crown",
          "daggerfoot-shoes",
          "dastard-armour",
          "death-mail",
          "death-mantle",
          "drakeskin-boots",
          "faithful-leggings",
          "falconers-jacket",
          "feathered-raiment",
          "flowing-raiment",
          "freebooter-cap",
          "gladiatorial-helm",
          "grinning-mask",
          "mail-coat",
          "massive-mitts",
          "polished-bracers",
          "rambler-jacket",
          "sacramental-robe",
          "seastorm-mantle",
          "sekhema-sandals",
          "shrouded-mail-cold",
          "shrouded-mail-fire",
          "shrouded-mail-lightning",
          "sirenscale-gloves",
          "sleek-jacket",
          "slipstrike-vest",
          "tasalian-greaves",
          "thane-mail",
          "vile-robe",
          "war-wraps",
          "wolfskin-mantle",
          "wyrmscale-coat");

  @Test
  void historicalPoolsMatchPreservedSourceWeights() throws Exception {
    int checked = 0;
    int updated = 0;
    var mapper = new ObjectMapper();
    for (var base : BaseRegistry.topBases().values()) {
      if (!RESTORED_POOLS.contains(base.pool())) continue;
      var catalog = ItemCatalogLoader.loadTopBase(base.key());
      assertThat(catalog.metadata().usesIndividualWeights()).isTrue();
      if (catalog.metadata().weightPolicy().equals("VERIFIED_1_0_ORDINARY_WEIGHTS")) {
        // The versioned data tests compare these active pools against the 1.0 evidence.
        updated++;
        continue;
      }
      try (var input =
          getClass().getResourceAsStream("/catalog/" + base.pool() + "/base.raw.json")) {
        assertThat(input).as("보존된 원본 %s", base.pool()).isNotNull();
        var source = mapper.readTree(input);
        for (var d : catalog.modifiers().values()) {
          if (d.weight() <= 0 || d.layer() != ModifierDefinition.Layer.EXPLICIT) continue;
          var weights = new HashSet<Long>();
          for (var row : source) {
            if (row.path("Name").asText().equals(d.name())
                && row.path("Level").asInt() == d.requiredItemLevel()
                && row.path("ModGenerationTypeID").asInt()
                    == (d.affixType() == ModifierDefinition.AffixType.PREFIX ? 1 : 2)) {
              long published = row.path("DropChance").asLong();
              weights.add(published == 1 ? 250 : published);
            }
          }
          assertThat(weights).as(base.key() + ":" + d.id()).containsExactly((long) d.weight());
        }
      }
      assertThat(
              catalog.modifiers().values().stream()
                  .filter(d -> d.weight() > 0)
                  .map(ModifierDefinition::weight)
                  .distinct()
                  .count())
          .isGreaterThan(1);
      checked++;
    }
    assertThat(checked).isEqualTo(11);
    assertThat(updated).isEqualTo(28);
  }
}
