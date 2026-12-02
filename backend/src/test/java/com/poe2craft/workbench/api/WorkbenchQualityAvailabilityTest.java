package com.poe2craft.workbench.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.poe2craft.bootstrap.CatalogConfiguration;
import com.poe2craft.bootstrap.http.CraftingErrors;
import com.poe2craft.shared.crafting.application.CraftingOperations;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.CatalystQuality;
import com.poe2craft.shared.item.ItemObservations;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.item.text.ItemTextService;
import com.poe2craft.shared.ruleset.api.RulesetBoundary;
import com.poe2craft.workbench.application.ModifierReferenceService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 실제 장비 카탈로그로 일반·훼손 작업대의 품질 화폐 사용 가능 목록과 실행 결과를 대조한다. */
@MockitoBean(types = StringRedisTemplate.class)
@WebMvcTest(WorkbenchController.class)
@Import({
  CatalogConfiguration.class,
  CraftingErrors.class,
  ItemTextService.class,
  ModifierReferenceService.class
})
class WorkbenchQualityAvailabilityTest {
  /** 운영 컨트롤러의 실제 HTTP 입출력을 검증한다. */
  @Autowired MockMvc mvc;

  /** 운영 설정으로 요청과 결과 JSON을 변환한다. */
  @Autowired ObjectMapper mapper;

  /** 장비별 초기 아이템과 훼손용 카탈로그를 제공한다. */
  @Autowired CraftingOperations crafting;

  /** 식별이 필요한 증강물과 표시 전용 관측을 구분해 품질 결과와 훼손 슬롯·비활성 징조의 보존을 확인한다. */
  @ParameterizedTest
  @CsvSource({
    "body,ARMOURERS_SCRAP",
    "bow,BLACKSMITHS_WHETSTONE",
    "wand,ARCANISTS_ETCHER",
    "body,VAAL_ARMOURERS_INFUSER",
    "bow,VAAL_BLACKSMITHS_INFUSER",
    "wand,VAAL_ARCANISTS_INFUSER",
    "solar,VAAL_CATALYSING_INFUSER"
  })
  void qualityListingMatchesOrdinaryAndDesecratedExecution(String base, String action)
      throws Exception {
    var initial = crafting.initial(base, 82).state();
    boolean jewellery = base.equals("solar");
    var rare =
        new ItemState(
            initial.snapshotId(),
            initial.baseItemId(),
            82,
            ItemState.Rarity.RARE,
            initial.implicits(),
            List.of(),
            Set.of(),
            null,
            jewellery ? new CatalystQuality(CatalystQuality.Type.FLESH, 7) : null,
            List.of(),
            jewellery ? null : 7);
    var omens = List.of(WorkbenchOmen.WHITTLING.id());
    var path = "$[?(@.action == '" + action + "')]";
    var unresolved =
        new ItemObservations(null, List.of("Unknown installed modifier effect"), List.of());
    var plain = rare.withObservations(unresolved);
    request("actions", Map.of("state", plain, "activeOmens", omens))
        .andExpect(status().isOk())
        .andExpect(jsonPath(path + ".available", contains(true)));
    var plainResult =
        request("apply", Map.of("state", plain, "action", action, "activeOmens", omens))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.applied").value(true))
            .andExpect(jsonPath("$.consumedOmens").isEmpty())
            .andExpect(jsonPath("$.remainingOmens", contains(WorkbenchOmen.WHITTLING.id())))
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    var expected = (ObjectNode) mapper.readTree(plainResult).required("state");
    assertThat(expected.required("observations")).isEqualTo(mapper.valueToTree(unresolved));
    assertThat(
            expected
                .requiredAt(jewellery ? "/catalystQuality/amount" : "/equipmentQuality")
                .asInt())
        .isEqualTo(action.endsWith("_INFUSER") ? 17 : 20);

    var hidden =
        AbyssCraftingState.from(
            rare.withDesecrated(
                List.of(new ItemState.DesecratedSlot("hidden", AffixType.SUFFIX, null, 40))),
            crafting.abyssCatalog(rare));
    var displayOnly =
        new ItemObservations(null, List.of("+10% to Fire Resistance (rune)"), List.of());
    for (var observed : List.of(unresolved, displayOnly)) {
      var slots =
          new AbyssCraftingState(hidden.item().withObservations(observed), hidden.slots(), null);
      boolean available = observed.equals(displayOnly);
      var listed =
          request("actions", Map.of("state", slots.storedItem(), "activeOmens", omens))
              .andExpect(status().isOk())
              .andExpect(jsonPath(path + ".available", contains(available)));
      var applied =
          request("abyss/currency", Map.of("state", slots, "action", action, "activeOmens", omens));
      if (!available) {
        listed.andExpect(
            jsonPath(path + ".reason", contains(containsString("Installed Augment effects"))));
        applied.andExpect(status().isUnprocessableEntity());
        continue;
      }
      var bytes =
          applied
              .andExpect(status().isOk())
              .andExpect(jsonPath("$.applied").value(true))
              .andExpect(jsonPath("$.consumedOmens").isEmpty())
              .andExpect(jsonPath("$.remainingOmens", contains(WorkbenchOmen.WHITTLING.id())))
              .andReturn()
              .getResponse()
              .getContentAsByteArray();
      var after = mapper.readTree(bytes).required("state");
      assertThat(after.required("slots")).isEqualTo(mapper.valueToTree(hidden.slots()));
      var expectedItem = expected.deepCopy();
      expectedItem.set("observations", mapper.valueToTree(displayOnly));
      assertThat(after.required("item")).isEqualTo(expectedItem);
    }
  }

  /** 실제 규칙 헤더로 작업대 요청을 보내 응답 상태·본문을 검사할 수 있게 한다. */
  private ResultActions request(String endpoint, Map<String, ?> input) throws Exception {
    return mvc.perform(
        post("/api/v1/crafting/workbench/" + endpoint)
            .header(RulesetBoundary.HEADER, RulesetBoundary.identity())
            .contentType(MediaType.APPLICATION_JSON)
            .content(mapper.writeValueAsBytes(input)));
  }
}
