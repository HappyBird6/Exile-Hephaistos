package com.poe2craft.workbench.api;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.poe2craft.bootstrap.CatalogConfiguration;
import com.poe2craft.bootstrap.http.CraftingErrors;
import com.poe2craft.shared.crafting.application.CatalogCraftingService;
import com.poe2craft.shared.crafting.domain.*;
import com.poe2craft.shared.item.*;
import com.poe2craft.shared.item.text.ItemTextService;
import com.poe2craft.shared.ruleset.api.RulesetBoundary;
import com.poe2craft.workbench.application.ModifierReferenceService;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

// Keep the real HTTP filters; mock only their external Redis dependency.
/**
 * 작업대의 후보 옵션·세션 호환성 등 조회용 API를 제공한다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code mvc}: MVC검증기 ({@code MockMvc}).
 *   <li>{@code json}: 이 경계의 JSON 읽기·쓰기 변환기 ({@code ObjectMapper}).
 *   <li>{@code crafting}: 제작 ({@code CatalogCraftingService}).
 *   <li>{@code references}: 참조목록 ({@code ModifierReferenceService}).
 *   <li>{@code catalog}: 이 인스턴스가 사용하는 검증된 카탈로그 ({@code ItemCatalog}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code request(path, body)}: 계산·실행에 사용할 요청 값을 구성한다. 입력: {@code path}(경로), {@code body}(본문).
 *       반환: {@code JsonNode}. 사용하는 예외: {@code Exception}.
 *   <li>{@code rare()}: 희귀 값을 조회·구성한다. 반환: {@code ItemState}.
 *   <li>{@code staticBasisSurvivesAnotherReplicaAndIgnoresOnlyEligibilityState()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code poolDeltaReconstructsFullReferenceAndRerollsReuseEligibility()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code rebasingPreservesFractureCraftedQualityInfusionAndUnrevealedSlots()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code rebasingPreservesInstalledRunesAndEquipmentInfusion()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code oldSnapshotCanBecomeANewCheckpointWithoutChangingRollsOrInput()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code rejectsUnknownFieldsAndDoesNotClampUnknownOrOutOfRangeModifiers()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code legacyCheckpointIsValidatedWithoutClaimingSameRules()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code preservesHiddenSlotsAndOffersAndRejectsInconsistentAbyss()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code poolUsesExactExecutionCandidatesAndKeepsExcludedDefinitions()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code hiddenSlotsUseExecutionAndRevealCandidates()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code perItemKeyIgnoresCosmeticsAndSnapshotButDetectsMechanicalChanges()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code fullHiddenSideExplainsCapacityAndDoesNotBlockRevealIntoReservedSlots()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code everyReviewedCatalogUsesTheSameOrdinaryCandidatesAsItsSimulator()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code referenceEndpointsStillRequireCurrentTransportIdentity()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code candidateReferencePreservesCatalystQualityWithKnownAndHiddenSlots()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
@org.springframework.test.context.bean.override.mockito.MockitoBean(
    types = org.springframework.data.redis.core.StringRedisTemplate.class)
@WebMvcTest(WorkbenchReferenceController.class)
@Import({CatalogConfiguration.class, CraftingErrors.class, ModifierReferenceService.class})
class WorkbenchReferenceControllerTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired CatalogCraftingService crafting;
  @Autowired ModifierReferenceService references;
  @Autowired ItemCatalog catalog;

  private JsonNode request(String path, Object body) throws Exception {
    return json.readTree(
        mvc.perform(
                post("/api/v1/crafting/workbench/" + path)
                    .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(body)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  private ItemState rare() {
    var root = SolarAmulet.initial(catalog);
    return new ItemState(
        root.snapshotId(),
        root.baseItemId(),
        root.itemLevel(),
        ItemState.Rarity.RARE,
        root.implicits(),
        List.of(),
        Set.of());
  }

  @Test
  void staticBasisSurvivesAnotherReplicaAndIgnoresOnlyEligibilityState() {
    var root = rare();
    var initial = references.describe(root, true);
    var otherReplica = new ModifierReferenceService(crafting);
    var update = otherReplica.update(initial.staticRevision(), root, true);
    assertThat(update.reset()).isFalse();
    assertThat(update.staticRevision()).isEqualTo(initial.staticRevision());
    var staticPool = otherReplica.describe(root, false);
    var lower =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            1,
            root.rarity(),
            root.implicits(),
            List.of(),
            Set.of());
    assertThat(otherReplica.describe(lower, false)).isSameAs(staticPool);
    assertThat(otherReplica.describe(lower, true).revision()).isNotEqualTo(initial.revision());
    var coldReplica = new ModifierReferenceService(crafting);
    var recovery = coldReplica.update(initial.revision(), lower, initial.staticRevision());
    assertThat(recovery.reset()).isFalse();
    assertThat(recovery.entries()).isEmpty();
    assertThat(recovery.groups()).isNotEmpty();
    var rebuilt = new ArrayList<>(staticPool.entries());
    rebuilt.sort(Comparator.comparing(e -> e.kind() + ":" + e.modifierId()));
    var indices = new HashSet<Integer>();
    for (var group : recovery.groups()) {
      for (int index : group.indices()) {
        assertThat(indices.add(index)).isTrue();
        var entry = rebuilt.get(index);
        rebuilt.set(
            index,
            new ModifierReferenceService.Entry(
                entry.modifierId(),
                entry.kind(),
                group.eligible(),
                group.reasons(),
                entry.actions()));
      }
    }
    assertThat(rebuilt)
        .containsExactlyInAnyOrderElementsOf(coldReplica.describe(lower, true).entries());
    assertThat(otherReplica.update("wrong-basis", root, true).reset()).isTrue();
  }

  @Test
  void poolDeltaReconstructsFullReferenceAndRerollsReuseEligibility() {
    var root = rare();
    var before = references.describe(root, true);
    var d = catalog.find("amulet:prefix:hale").orElseThrow();
    var rolls = new HashMap<String, Long>();
    d.stats().forEach(stat -> rolls.put(stat.id(), stat.min()));
    var changed =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            root.itemLevel(),
            root.rarity(),
            root.implicits(),
            List.of(new ModifierInstance(d.id(), rolls)),
            Set.of());
    var update = references.update(before.revision(), changed);
    assertThat(update.reset()).isFalse();
    assertThat(update.entries()).isNotEmpty().hasSizeLessThan(before.entries().size());
    var reconstructed = new HashMap<String, ModifierReferenceService.Entry>();
    before.entries().forEach(e -> reconstructed.put(e.kind() + ":" + e.modifierId(), e));
    update.removed().forEach(reconstructed::remove);
    update.entries().forEach(e -> reconstructed.put(e.kind() + ":" + e.modifierId(), e));
    var after = references.describe(changed, true);
    assertThat(reconstructed.values()).containsExactlyInAnyOrderElementsOf(after.entries());
    var maxRolls = new HashMap<String, Long>();
    d.stats().forEach(stat -> maxRolls.put(stat.id(), stat.max()));
    var rerolled =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            root.itemLevel(),
            root.rarity(),
            root.implicits(),
            List.of(new ModifierInstance(d.id(), maxRolls)),
            Set.of());
    assertThat(references.describe(rerolled, true)).isSameAs(after);
    assertThat(references.update(after.revision(), rerolled).entries()).isEmpty();
    assertThat(references.update("evicted-revision", changed).reset()).isTrue();
    assertThat(references.update("evicted-revision", changed).entries()).isEqualTo(after.entries());
    assertThat(references.describe(changed, false)).isNotSameAs(after);
    var hidden =
        AbyssCraftingState.from(changed, crafting.abyssCatalog(changed))
            .addUnrevealed(
                "hidden", ModifierDefinition.AffixType.PREFIX, crafting.abyssCatalog(changed))
            .storedItem();
    assertThat(references.describe(hidden, true)).isNotSameAs(after);
  }

  @Test
  void rebasingPreservesFractureCraftedQualityInfusionAndUnrevealedSlots() throws Exception {
    var root = rare();
    var state =
        new ItemState(
                root.snapshotId(),
                root.baseItemId(),
                100,
                root.rarity(),
                root.implicits(),
                List.of(
                    new ModifierInstance(
                        QualityLimitRules.BREACH_ID,
                        Map.of(QualityLimitRules.STAT_ID, 20L),
                        false,
                        true),
                    new ModifierInstance(
                        "amulet:suffix:of-the-overseer",
                        Map.of("minion_skill_gem_level_+", 3L),
                        true)),
                Set.of(),
                null,
                new CatalystQuality(CatalystQuality.Type.NECROTIC, 50))
            .withQualityInfused(true);
    var abyss =
        AbyssCraftingState.from(state, crafting.abyssCatalog(state))
            .addUnrevealed(
                "pending-reveal",
                ModifierDefinition.AffixType.PREFIX,
                crafting.abyssCatalog(state));
    var input = (ObjectNode) json.valueToTree(abyss.storedItem());
    input.put("snapshotId", "previous-season");
    var before = input.deepCopy();
    var response =
        request(
            "session-compatibility", Map.of("state", input, "compatibilityId", "previous-rule"));
    assertThat(response.path("compatible").asBoolean()).as(response.toString()).isTrue();
    assertThat(response.path("sameRules").asBoolean()).isFalse();
    assertThat(input).isEqualTo(before);
    before.put("snapshotId", response.path("state").path("snapshotId").asText());
    assertThat(response.path("state")).isEqualTo(json.readTree(before.toString()));
    assertThat(response.path("abyss").path("slots").toString()).contains("pending-reveal");
  }

  @Test
  void rebasingPreservesInstalledRunesAndEquipmentInfusion() throws Exception {
    var f = new StockyCraftingFixture();
    var base = f.root;
    var state =
        new ItemState(
                base.snapshotId(),
                base.baseItemId(),
                82,
                base.rarity(),
                base.implicits(),
                base.explicits(),
                Set.of(),
                2)
            .withEquipmentQuality(30)
            .withQualityInfused(true);
    state = SocketAugments.install(state, 0, "Perfect_Desert_Rune");
    var input = (ObjectNode) json.valueToTree(state);
    input.put("snapshotId", "previous-season");
    var response = request("session-compatibility", Map.of("state", input));
    assertThat(response.path("compatible").asBoolean()).as(response.toString()).isTrue();
    var expected = input.deepCopy();
    expected.put("snapshotId", response.path("state").path("snapshotId").asText());
    assertThat(response.path("state")).isEqualTo(json.readTree(expected.toString()));
  }

  /** 복원한 장비의 접미 한도·추첨 풀이 바뀌면 초기 베이스와 장비 각각의 규칙 키를 돌려준다. */
  @ParameterizedTest
  @CsvSource({"fortified-hammer,Serles_Triumph", "massive,Kolrs_Hunt"})
  void legacyCheckpointUsesEquippedRulesAndIdentifiesTheInitialBase(String base, String augment)
      throws Exception {
    var initial = crafting.initial(base, 82);
    var rare =
        new ItemState(
            initial.metadata().snapshotId(),
            initial.state().baseItemId(),
            82,
            ItemState.Rarity.RARE,
            initial.state().implicits(),
            List.of(),
            Set.of(),
            1);
    var equipped =
        SocketAugments.install(rare, 0, augment)
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot(
                        "legacy-suffix", ModifierDefinition.AffixType.SUFFIX, null)));
    var equippedKey = crafting.simulator(equipped).compatibilityId();
    assertThat(equippedKey).isNotEqualTo(initial.compatibilityId());
    var input = (ObjectNode) json.valueToTree(equipped);
    input.put("snapshotId", "previous-season");
    for (var previous : List.of(initial.compatibilityId(), equippedKey)) {
      var response =
          request("session-compatibility", Map.of("state", input, "compatibilityId", previous));
      assertThat(response.required("compatible").booleanValue()).isTrue();
      assertThat(response.required("baseCompatibilityId").textValue())
          .isEqualTo(initial.compatibilityId());
      assertThat(response.required("compatibilityId").textValue()).isEqualTo(equippedKey);
      assertThat(response.required("sameRules").booleanValue())
          .isEqualTo(previous.equals(equippedKey));
      assertThat(response.requiredAt("/state/installedAugments"))
          .isEqualTo(input.required("installedAugments"));
      assertThat(response.requiredAt("/abyss/slots/0/id").textValue()).isEqualTo("legacy-suffix");
    }
  }

  @Test
  void oldSnapshotCanBecomeANewCheckpointWithoutChangingRollsOrInput() throws Exception {
    var state = (ObjectNode) json.valueToTree(rare());
    state.put("snapshotId", "old-snapshot");
    var before = state.deepCopy();
    var response =
        request(
            "session-compatibility",
            Map.of(
                "state", state, "compatibilityId", crafting.simulator(rare()).compatibilityId()));
    assertThat(response.path("compatible").asBoolean()).isTrue();
    assertThat(response.path("sameRules").asBoolean()).isTrue();
    assertThat(state).isEqualTo(before);
    state.put("snapshotId", catalog.metadata().snapshotId());
    assertThat(response.get("state")).isEqualTo(json.readTree(json.writeValueAsBytes(state)));
  }

  @Test
  void rejectsUnknownFieldsAndDoesNotClampUnknownOrOutOfRangeModifiers() throws Exception {
    var original = (ObjectNode) json.valueToTree(rare());
    var unknown = original.deepCopy().put("futureProperty", 10);
    assertThat(
            request("session-compatibility", Map.of("state", unknown))
                .path("compatible")
                .asBoolean())
        .isFalse();
    for (var modifier :
        List.of(
            new ModifierInstance("unknown-id", Map.of("life", 10L)),
            new ModifierInstance("amulet:prefix:hale", Map.of("base_maximum_life", 999999L)))) {
      var invalid = original.deepCopy();
      invalid.set("explicits", json.valueToTree(List.of(modifier)));
      assertThat(
              request("session-compatibility", Map.of("state", invalid))
                  .path("compatible")
                  .asBoolean())
          .isFalse();
      assertThat(invalid.get("explicits")).isEqualTo(json.valueToTree(List.of(modifier)));
    }
  }

  @Test
  void legacyCheckpointIsValidatedWithoutClaimingSameRules() throws Exception {
    var response = request("session-compatibility", Map.of("state", rare()));
    assertThat(response.path("compatible").asBoolean()).isTrue();
    assertThat(response.path("sameRules").asBoolean()).isFalse();
  }

  @Test
  void preservesHiddenSlotsAndOffersAndRejectsInconsistentAbyss() throws Exception {
    var abyss =
        AbyssCraftingState.from(rare(), crafting.abyssCatalog(rare()))
            .addUnrevealed(
                "hidden", ModifierDefinition.AffixType.PREFIX, crafting.abyssCatalog(rare()));
    var revealCatalog = crafting.abyssCatalog(rare());
    var offered =
        abyss.eligibleRevealIds("hidden", revealCatalog).stream()
            .limit(3)
            .map(
                id -> {
                  var definition = revealCatalog.find(id).orElseThrow();
                  var rolls = new HashMap<String, Long>();
                  definition.stats().forEach(stat -> rolls.put(stat.id(), stat.min()));
                  return new ModifierInstance(id, rolls);
                })
            .toList();
    abyss =
        new AbyssCraftingState(
            abyss.item(), abyss.slots(), new AbyssCraftingState.Offer("hidden", offered));
    var state = (ObjectNode) json.valueToTree(abyss.storedItem());
    var saved = (ObjectNode) json.valueToTree(abyss);
    state.put("snapshotId", "past");
    ((ObjectNode) saved.get("item")).put("snapshotId", "past");
    var response = request("session-compatibility", Map.of("state", state, "abyss", saved));
    assertThat(response.path("compatible").asBoolean()).isTrue();
    assertThat(response.get("abyss").get("slots")).isEqualTo(saved.get("slots"));
    assertThat(response.get("abyss").get("offer"))
        .isEqualTo(json.readTree(json.writeValueAsBytes(saved.get("offer"))));
    ((ObjectNode) saved.get("item")).put("snapshotId", "different");
    assertThat(
            request("session-compatibility", Map.of("state", state, "abyss", saved))
                .path("compatible")
                .asBoolean())
        .isFalse();
  }

  @Test
  void poolUsesExactExecutionCandidatesAndKeepsExcludedDefinitions() {
    var root = rare();
    var d = catalog.find("amulet:prefix:hale").orElseThrow();
    var values = new HashMap<String, Long>();
    d.stats().forEach(s -> values.put(s.id(), s.min()));
    var state =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            20,
            root.rarity(),
            root.implicits(),
            List.of(new ModifierInstance(d.id(), values)),
            Set.of());
    var entries = references.describe(state, true).entries();
    assertThat(
            entries.stream()
                .filter(e -> e.kind().equals("ordinary") && e.eligible())
                .map(ModifierReferenceService.Entry::modifierId))
        .containsExactlyInAnyOrderElementsOf(
            crafting.simulator(state).pool(state, WorkbenchCurrency.EXALTED, null).stream()
                .map(ModifierDefinition::id)
                .toList());
    assertThat(
            entries.stream()
                .filter(e -> e.modifierId().equals(d.id()) && e.kind().equals("ordinary"))
                .findFirst()
                .orElseThrow()
                .reasons())
        .contains("FAMILY_OCCUPIED");
    assertThat(entries).anyMatch(e -> e.reasons().contains("ITEM_LEVEL"));
    assertThat(references.describe(state, false).entries())
        .allMatch(ModifierReferenceService.Entry::eligible);
  }

  @Test
  void hiddenSlotsUseExecutionAndRevealCandidates() {
    var current = crafting.abyssCatalog(rare());
    var abyss =
        AbyssCraftingState.from(rare(), current)
            .addUnrevealed("hidden", ModifierDefinition.AffixType.PREFIX, current);
    var entries = references.describe(abyss.storedItem(), true).entries();
    var expected =
        new AbyssProbabilityComparison(current).pool(abyss, WorkbenchCurrency.EXALTED, null);
    assertThat(
            entries.stream()
                .filter(e -> e.kind().equals("ordinary") && e.eligible())
                .map(ModifierReferenceService.Entry::modifierId))
        .containsExactlyInAnyOrderElementsOf(
            expected.stream().map(ModifierDefinition::id).toList());
    var reveal = Set.copyOf(abyss.eligibleRevealIds("hidden", current));
    assertThat(entries.stream().filter(e -> e.kind().equals("desecrated") && e.eligible()))
        .allMatch(e -> reveal.contains(e.modifierId()));
  }

  @Test
  void keepsRetiredWandModifierForStoredItemsButOmitsItFromBothReferenceModes() throws Exception {
    var initial = crafting.initial("dueling", 82).state();
    var item =
        new ItemState(
            initial.snapshotId(),
            initial.baseItemId(),
            initial.itemLevel(),
            ItemState.Rarity.RARE,
            initial.implicits(),
            List.of(),
            Set.of());
    var current = crafting.abyssCatalog(item);
    var retired = "reveal:AbyssModWandUlamanPrefixBleedMagnitude";
    var damageOverTime = "reveal:AbyssModWandUlamanPrefixDamageOverTime";
    assertThat(current.find(retired)).isPresent();
    for (var dynamic : List.of(false, true)) {
      var response = request("modifier-pools", Map.of("state", item, "dynamic", dynamic));
      var entries = new ArrayList<String>();
      response.required("entries").forEach(row -> entries.add(row.required("modifierId").asText()));
      assertThat(entries).contains(damageOverTime).doesNotContain(retired);
    }
  }

  @Test
  void perItemKeyIgnoresCosmeticsAndSnapshotButDetectsMechanicalChanges() {
    var original = crafting.abyssCatalog(rare());
    var simulator = crafting.simulator(rare());
    var first = ItemRulesetIdentity.of(original, simulator, Set.of());
    var m = original.metadata();
    var metadata =
        new ItemCatalog.Metadata(
            "new-snapshot",
            "new-date",
            m.sourceUrl(),
            m.weightPolicy(),
            m.rawSha256(),
            m.detailsSha256(),
            m.prefixCount(),
            m.suffixCount(),
            m.prefixWeight(),
            m.suffixWeight());
    var b = original.base();
    var base =
        new ItemCatalog.BaseItem(
            b.id(),
            "Different display name",
            b.sourceUrl(),
            b.implicitModifierId(),
            b.magicPrefixes(),
            b.magicSuffixes(),
            b.rarePrefixes(),
            b.rareSuffixes());
    var cosmetic =
        original.modifiers().values().stream()
            .map(
                d ->
                    new ModifierDefinition(
                        d.id(),
                        "Translated",
                        d.layer(),
                        d.affixType(),
                        d.familyIds(),
                        d.requiredItemLevel(),
                        d.weight(),
                        d.tier(),
                        "Translated text",
                        d.stats(),
                        d.tags(),
                        d.sourceUrl()))
            .toList();
    assertThat(
            ItemRulesetIdentity.of(new ItemCatalog(metadata, base, cosmetic), simulator, Set.of()))
        .isEqualTo(first);
    var smaller =
        new ItemCatalog.BaseItem(
            b.id(),
            b.name(),
            b.sourceUrl(),
            b.implicitModifierId(),
            b.magicPrefixes(),
            b.magicSuffixes(),
            2,
            b.rareSuffixes());
    assertThat(
            ItemRulesetIdentity.of(
                new ItemCatalog(metadata, smaller, cosmetic), simulator, Set.of()))
        .isNotEqualTo(first);
  }

  @Test
  void fullHiddenSideExplainsCapacityAndDoesNotBlockRevealIntoReservedSlots() {
    var current = crafting.abyssCatalog(rare());
    var abyss = AbyssCraftingState.from(rare(), current);
    for (int i = 0; i < 3; i++)
      abyss = abyss.addUnrevealed("hidden-" + i, ModifierDefinition.AffixType.PREFIX, current);
    var entries = references.describe(abyss.storedItem(), true).entries();
    assertThat(
            entries.stream()
                .filter(
                    e ->
                        e.kind().equals("ordinary")
                            && current.find(e.modifierId()).orElseThrow().affixType()
                                == ModifierDefinition.AffixType.PREFIX))
        .allMatch(e -> !e.eligible() && e.reasons().contains("AFFIX_FULL"));
    assertThat(entries.stream().filter(e -> e.kind().equals("desecrated")))
        .anyMatch(ModifierReferenceService.Entry::eligible);
  }

  @Test
  void everyReviewedCatalogUsesTheSameOrdinaryCandidatesAsItsSimulator() {
    for (var current : crafting.reviewedCatalogs()) {
      var implicits = new ArrayList<ModifierInstance>();
      if (current.base().hasImplicit()) {
        var d = current.find(current.base().implicitModifierId()).orElseThrow();
        var values = new HashMap<String, Long>();
        d.stats().forEach(stat -> values.put(stat.id(), stat.max()));
        implicits.add(new ModifierInstance(d.id(), values));
      }
      for (int level : List.of(1, 82)) {
        var state =
            new ItemState(
                current.metadata().snapshotId(),
                current.base().id(),
                level,
                ItemState.Rarity.RARE,
                implicits,
                List.of(),
                Set.of());
        var actual = references.describe(state, true).entries();
        assertThat(actual).allMatch(e -> e.eligible() == e.reasons().isEmpty());
        assertThat(
                actual.stream()
                    .filter(e -> e.kind().equals("ordinary") && e.eligible())
                    .map(ModifierReferenceService.Entry::modifierId))
            .as(current.base().id() + " level " + level)
            .containsExactlyInAnyOrderElementsOf(
                crafting.simulator(state).pool(state, WorkbenchCurrency.EXALTED, null).stream()
                    .map(ModifierDefinition::id)
                    .toList());
      }
    }
  }

  @Test
  void referenceEndpointsStillRequireCurrentTransportIdentity() throws Exception {
    for (String path : List.of("modifier-pools", "session-compatibility"))
      mvc.perform(
              post("/api/v1/crafting/workbench/" + path)
                  .header(RulesetBoundary.HEADER, "old-rules")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(json.writeValueAsBytes(Map.of("state", rare()))))
          .andExpect(status().isUnprocessableEntity());
  }

  /** 미확인 증강물과 미공개 슬롯이 있는 장비는 참조 정의를 볼 수 있지만 동적 부여 후보는 없다. */
  @Test
  void unresolvedAugmentAndHiddenSlotKeepDefinitionsButDisableAllAcquisitions() throws Exception {
    var hidden =
        rare()
            .withDesecrated(
                List.of(
                    new ItemState.DesecratedSlot(
                        "explicit-0", ModifierDefinition.AffixType.SUFFIX, null, 40, "ALTERED")));
    var unresolved =
        hidden.withObservations(
            new ItemObservations(null, List.of("Unknown installed modifier effect"), List.of()));
    var dynamic =
        json.treeToValue(
            request("modifier-pools", Map.of("state", unresolved, "dynamic", true)),
            ModifierReferenceService.Reference.class);
    var definitions = request("modifier-pools", Map.of("state", unresolved, "dynamic", false));
    assertThat(definitions)
        .isEqualTo(request("modifier-pools", Map.of("state", hidden, "dynamic", false)));
    var all = json.treeToValue(definitions, ModifierReferenceService.Reference.class);
    assertThat(all.entries())
        .extracting(ModifierReferenceService.Entry::kind)
        .contains("ordinary", "desecrated", "essence");
    assertThat(all.entries())
        .allSatisfy(
            entry -> {
              assertThat(entry.eligible()).isTrue();
              assertThat(entry.reasons()).isEmpty();
            });
    assertThat(dynamic.staticRevision()).isEqualTo(all.revision());
    assertThat(dynamic.entries())
        .usingRecursiveComparison()
        .ignoringFields("eligible", "reasons")
        .isEqualTo(all.entries());
    assertThat(dynamic.entries())
        .allSatisfy(
            entry -> {
              assertThat(entry.eligible()).isFalse();
              assertThat(entry.reasons()).containsExactly("STATE_RESTRICTION");
            });
    var resolved =
        json.treeToValue(
            request("modifier-pools", Map.of("state", hidden, "dynamic", true)),
            ModifierReferenceService.Reference.class);
    assertThat(resolved.entries()).anyMatch(ModifierReferenceService.Entry::eligible);
    // 정적 정의가 캐시된 뒤에도 변환 전 원본의 공개 표식과 변환된 슬롯 구조를 모두 검사한다.
    ObjectNode wrongRarity = json.valueToTree(unresolved);
    wrongRarity.put("rarity", "MAGIC");
    ObjectNode missingModifier = json.valueToTree(unresolved);
    ((ObjectNode) missingModifier.requiredAt("/desecrated/0"))
        .put("modifierId", "amulet:suffix:of-the-brute");
    for (var invalid : List.of(wrongRarity, missingModifier)) {
      for (boolean mode : List.of(false, true)) {
        mvc.perform(
                post("/api/v1/crafting/workbench/modifier-pools")
                    .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(Map.of("state", invalid, "dynamic", mode))))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("INVALID_CRAFTING_REQUEST"));
      }
    }
  }

  /** 타락·훼손 아이템은 읽을 수 있고, 증강물이 확인된 경우 기존 슬롯에서 실제 공개할 수 있는 후보를 표시한다. */
  @Test
  void corruptedDesecratedClipboardItemsKeepReferencesWithAndWithoutUnresolvedAugments()
      throws Exception {
    var text =
        """
        Item Class: Amulets
        Rarity: Rare
        Workbench Item
        Solar Amulet
        --------
        Item Level: 82
        --------
        +15 to Spirit (implicit)
        --------
        Desecrated Prefix (Minimum Modifier Level: 40) (Reveal Pool: ALTERED)
        --------
        Corrupted
        """;
    var mapped = new SolarTextMapper(catalog).map(new ItemTextService().parseText(text));
    assertThat(mapped.issues()).isEmpty();
    var corrupted = mapped.state();
    assertThat(corrupted.conditions()).containsExactly(ItemState.Condition.CORRUPTED);
    assertThat(corrupted.desecrated().getFirst().revealPool()).isEqualTo("ALTERED");
    var unresolved =
        corrupted.withObservations(
            new ItemObservations(null, List.of("Unknown installed modifier effect"), List.of()));
    var definitions = request("modifier-pools", Map.of("state", rare(), "dynamic", false));
    var current = crafting.abyssCatalog(corrupted);
    var abyss = AbyssCraftingState.from(corrupted, current);
    var hiddenId = corrupted.desecrated().getFirst().id();
    var eligibleReveals = abyss.eligibleRevealIds(hiddenId, current);
    assertThat(eligibleReveals).isNotEmpty();
    for (var state : List.of(corrupted, unresolved)) {
      assertThat(request("modifier-pools", Map.of("state", state, "dynamic", false)))
          .isEqualTo(definitions);
      var dynamic =
          json.treeToValue(
              request("modifier-pools", Map.of("state", state, "dynamic", true)),
              ModifierReferenceService.Reference.class);
      assertThat(dynamic.entries()).hasSize(definitions.required("entries").size());
      if (state == unresolved) {
        assertThat(dynamic.entries())
            .allSatisfy(
                entry -> {
                  assertThat(entry.eligible()).isFalse();
                  assertThat(entry.reasons()).containsExactly("STATE_RESTRICTION");
                });
      } else {
        var revealEntries =
            dynamic.entries().stream().filter(e -> e.kind().equals("desecrated")).toList();
        assertThat(revealEntries)
            .anyMatch(ModifierReferenceService.Entry::eligible)
            .allSatisfy(
                entry ->
                    assertThat(entry.eligible())
                        .isEqualTo(eligibleReveals.contains(entry.modifierId())));
        assertThat(dynamic.entries())
            .filteredOn(e -> !e.kind().equals("desecrated"))
            .allSatisfy(
                entry -> {
                  assertThat(entry.eligible()).isFalse();
                  assertThat(entry.reasons()).containsExactly("STATE_RESTRICTION");
                });
      }
    }
    var missingModifier =
        new ItemState.DesecratedSlot(
            "orphan", ModifierDefinition.AffixType.PREFIX, "amulet:prefix:hale");
    for (var invalid :
        List.of(
            unresolved.withDesecrated(List.of(missingModifier)),
            corrupted.withDesecrated(List.of()),
            unresolved.withConditions(
                Set.of(ItemState.Condition.CORRUPTED, ItemState.Condition.MIRRORED)))) {
      for (boolean dynamic : List.of(false, true))
        mvc.perform(
                post("/api/v1/crafting/workbench/modifier-pools")
                    .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(Map.of("state", invalid, "dynamic", dynamic))))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("INVALID_CRAFTING_REQUEST"));
    }
  }

  @Test
  void candidateReferencePreservesCatalystQualityWithKnownAndHiddenSlots() throws Exception {
    var plain = rare();
    var quality =
        crafting.apply(plain, WorkbenchCurrency.CATALYST_FLESH, Set.of(), new Random(23)).state();
    for (boolean hidden : List.of(false, true)) {
      var state =
          hidden
              ? quality.withDesecrated(
                  List.of(
                      new ItemState.DesecratedSlot(
                          "hidden", ModifierDefinition.AffixType.SUFFIX, null)))
              : quality;
      var before = json.valueToTree(state);
      var response = request("modifier-pools", Map.of("state", state, "dynamic", true));
      assertThat(response.path("entries").size()).isPositive();
      assertThat(json.<JsonNode>valueToTree(state)).isEqualTo(before);
      assertThat(state.catalystQuality()).isEqualTo(quality.catalystQuality());
    }
  }
}
