package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.poe2craft.craftingsupport.search.application.AutomaticSearchService;
import com.poe2craft.craftingsupport.search.application.MethodSearchProtocol;
import com.poe2craft.craftingsupport.search.application.MethodSearchService;
import com.poe2craft.craftingsupport.search.application.PathSearchProtocol.Probability;
import com.poe2craft.craftingsupport.search.application.PriorReleaseSearchCatalog;
import com.poe2craft.craftingsupport.search.infrastructure.AutomaticCurrencyPolicyLoader;
import com.poe2craft.craftingsupport.search.infrastructure.BundledSearchRuntimeFactory;
import com.poe2craft.craftingsupport.search.infrastructure.LocalAutomaticJobRepository;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.item.ModifierDefinition.AffixType;
import com.poe2craft.shared.ruleset.RulesetManifestLoader;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 직전 배포본에서 실제 계산한 저장 결과를 1.0에서 다시 계산하지 않고 읽는다. */
class PriorReleaseAutomaticResultTest {
  @TempDir Path directory;
  private final ObjectMapper json = new ObjectMapper();

  @ParameterizedTest
  @ValueSource(strings = {"798d", "ec73", "9a9c", "5277", "23de", "2412", "bd7f", "ec73-partial"})
  void readsOriginalResultsWithoutResumingOrChangingTheSavedFile(String revision) throws Exception {
    boolean partial = revision.equals("ec73-partial");
    String source = partial ? "ec73" : revision;
    byte[] bytes = partial ? partialRareJob() : fixture("automatic-" + source);
    var expected = json.readTree(fixture("view-" + source));
    var view = readOnlyJob(bytes);
    assertThat(view.complete()).isEqualTo(!partial);
    assertThat(view.operations()).isPositive().isEqualTo(expected.required("operations").asLong());
    if (partial) {
      var prefix =
          view.methods().stream()
              .filter(
                  method ->
                      method.source() == 0 && method.cycle().getFirst().side() == AffixType.PREFIX)
              .findFirst()
              .orElseThrow();
      assertThat(prefix.points())
          .anySatisfy(
              point -> {
                assertThat(point.cycles()).isEqualTo(100);
                assertThat(point.complete()).isFalse();
                assertThat(point.outcomes())
                    .singleElement()
                    .satisfies(
                        outcome -> {
                          assertThat(outcome.kind()).isEqualTo("UNRESOLVED");
                          assertThat(outcome.target()).isNull();
                        });
              });
      assertThat(
              view.candidates().stream()
                  .filter(
                      candidate -> candidate.decisions().getFirst().method().equals(prefix.id())))
          .singleElement()
          .satisfies(
              candidate -> {
                // 동일한 미완료 커서를 ec73에서 조회했을 때 발급한 ID다.
                assertThat(candidate.id()).isEqualTo("38950ede-6954-388d-9747-ba077c3c211a");
                assertThat(candidate.decisions()).hasSize(1);
              });
    } else {
      var output = json.readTree(json.writeValueAsBytes(view));
      assertThat(output.required("nodes")).isEqualTo(expected.required("nodes"));
      assertThat(output.required("methods")).isEqualTo(expected.required("methods"));
      if (source.equals("23de")
          || source.equals("2412")
          || source.equals("bd7f")
          || source.equals("9a9c")
          || source.equals("5277")) {
        assertThat(output.required("candidates")).isEqualTo(expected.required("candidates"));
      } else {
        // ec73에서 같은 저장 결과를 열었을 때 실제로 발급한 오버뷰 계획 ID다.
        assertThat(view.candidates())
            .extracting(AutomaticSearchService.PolicyCandidate::id)
            .containsExactly(
                "232230e9-ac8e-36e3-aa7b-4eeba99e6e7d",
                "52b54475-a18d-3ec4-9d20-7a9631132108",
                "65e7279c-10d0-3a08-a909-80f83c328928");
      }
    }
  }

  @Test
  void readsDc610c26SolarAmuletResultUsingThePreviousCatalog() throws Exception {
    var bytes = fixture("automatic-dc610c26");
    var saved = json.readTree(bytes);
    var start = saved.required("request").required("start");
    assertThat(start.required("item").required("baseItemId").asText())
        .isEqualTo("Metadata/Items/Amulets/FourAmulet9");
    var historicalIdentity = start.required("provenance").required("rulesetIdentity").asText();
    assertThat(historicalIdentity)
        .endsWith("b4aea88d34f66bea1428294c160df1f5e908f3637b84fe0e06fb646ab93118cd")
        .isNotEqualTo(RulesetManifestLoader.load().identity());

    var view = readOnlyJob(bytes);
    var expected = json.readTree(fixture("view-dc610c26"));
    var actual = json.readTree(json.writeValueAsBytes(view));
    for (var field : java.util.List.of("complete", "operations", "nodes", "methods", "candidates"))
      assertThat(actual.required(field)).as(field).isEqualTo(expected.required(field));
  }

  @Test
  void readsE119SolarAmuletResultBeforeOrdinaryPoolActivation() throws Exception {
    var bytes = fixture("automatic-e119cd4a");
    var identity =
        json.readTree(bytes)
            .required("request")
            .required("start")
            .required("provenance")
            .required("rulesetIdentity")
            .asText();
    assertThat(identity).contains("20ce2ffe").isNotEqualTo(RulesetManifestLoader.load().identity());
    var view = readOnlyJob(bytes);
    var expected = json.readTree(fixture("view-e119cd4a"));
    var actual = json.readTree(json.writeValueAsBytes(view));
    for (var field : java.util.List.of("complete", "operations", "nodes", "methods", "candidates"))
      assertThat(actual.required(field)).as(field).isEqualTo(expected.required(field));
  }

  /** 신규 1.0 베이스 등록 전에 생성된 자동 제작 결과의 기록과 확률을 보존한다. */
  @ParameterizedTest
  @ValueSource(strings = {"2b35a77d", "12839c87"})
  void readsSavedResultFromBeforeFullTransition(String revision) throws Exception {
    var bytes = fixture("automatic-" + revision);
    var expected = json.readTree(fixture("view-" + revision));
    var actual = json.readTree(json.writeValueAsBytes(readOnlyJob(bytes)));
    for (var field : java.util.List.of("complete", "operations", "nodes", "methods", "candidates"))
      assertThat(actual.required(field)).as(field).isEqualTo(expected.required(field));
  }

  /** 동일한 Solar 입력에 이전 세 버전의 규칙과 목표 서명을 적용한다. */
  @ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "reviewed-equipment-1.0-v3-f1d4dbc88e3a85bc84377ec0860512630a1d586c2c254a3033a0098b7cc0d318,hephaistos-goal-v1-98064e12e04a2633cfedad2a79937c1aedc95c79f51a35a3e430bec7c2543761",
    "reviewed-equipment-1.0-v3-95041964ecce6682582f735a4f6ae9d548d76e6c8d4ea4c508904a4659614cf5,hephaistos-goal-v1-1c93ca1d018d30b1f72316c71f171a7ad9919937e1a7b1a17ca96fe7612eed7d",
    "reviewed-equipment-1.0-v3-c320c8dec03e61e3db02e525a6be3413ce6692fbc543b79fbb0580d8456a0e14,hephaistos-goal-v1-05443eb97a784c01a9d77f0ca4acf079d73b238400cadffecea47601fe861ad5"
  })
  void opensPriorRuneCatalogOnlyForItsOriginalGoalVersion(String identity, String version)
      throws Exception {
    var request = (ObjectNode) json.readTree(fixture("automatic-12839c87")).required("request");
    ((ObjectNode) request.at("/start/provenance")).put("rulesetIdentity", identity);
    var goal = (ObjectNode) request.required("goal");
    goal.put("catalogVersion", version);
    var saved = json.treeToValue(request, MethodSearchProtocol.Create.class);
    assertThat(PriorReleaseSearchCatalog.supports(saved)).isTrue();
    assertThat(PriorReleaseSearchCatalog.open(saved).catalog().base().id())
        .isEqualTo(saved.start().item().baseItemId());
    goal.put("catalogVersion", "different");
    var incompatible = json.treeToValue(request, MethodSearchProtocol.Create.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> PriorReleaseSearchCatalog.open(incompatible))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void countsExpectedChaosInUnpublishedObservationsAndPolicy() throws Exception {
    var saved = (ObjectNode) json.readTree(fixture("automatic-23de"));
    saved.put("status", "PAUSED");
    var graph = (ObjectNode) saved.required("graph");
    var method = (ObjectNode) graph.required("executions").get(0);
    String methodId = "first-hit-chaos";
    method.put("id", methodId);
    ((ArrayNode) graph.required("ready")).add(methodId);
    method.put("finished", false);
    ((ArrayNode) method.required("points")).removeAll();
    var execution = (ObjectNode) method.required("execution");
    var chaos = json.createObjectNode().put("currency", "CHAOS").put("purpose", "GOAL_ACQUISITION");
    chaos.putArray("omens");
    var template = (ObjectNode) execution.required("template");
    template.put("id", methodId);
    ((ArrayNode) template.required("cycle")).set(0, chaos);
    var rows = (ArrayNode) execution.required("rows");
    var firstHit = (ObjectNode) rows.get(0);
    assertThat(firstHit.required("exit").asText()).isEqualTo("GOAL");
    var half = (ObjectNode) firstHit.required("mass");
    half.put("lowerUnits", BigInteger.ONE.shiftLeft(63));
    half.put("upperUnits", BigInteger.ONE.shiftLeft(63));
    ((ObjectNode) firstHit.required("state"))
        .putObject("expectedChaos")
        .put("numerator", 2)
        .put("denominator", 1);
    var laterHit = firstHit.deepCopy();
    ((ObjectNode) laterHit.required("state").required("expectedChaos")).put("numerator", 6);
    rows.add(laterHit);
    ((ObjectNode) execution.required("header"))
        .put("templateId", methodId)
        .put("absorbedEntries", 2);
    assertThat(rows.get(1).required("kind").asText()).isEqualTo("CYCLE_USE");
    ((ObjectNode) rows.get(1)).set("action", chaos);

    // Two equally likely stops use an expected two and six orbs. The cursor charged one orb.
    var expected = new Probability("4", "1");
    var view = readOnlyJob(json.writeValueAsBytes(saved));
    assertThat(view.complete()).isFalse();
    var restored =
        view.methods().stream().filter(m -> m.id().equals(methodId)).findFirst().orElseThrow();
    assertThat(restored.cycle().getFirst().currency()).isEqualTo(WorkbenchCurrency.CHAOS);
    assertThat(restored.points())
        .extracting(AutomaticSearchService.PointView::cycles)
        .containsExactly(1, 100);
    assertThat(restored.points())
        .allSatisfy(
            point -> {
              var uses = point.cycleUses().get("CHAOS");
              assertThat(uses.lower()).isEqualTo(expected);
              assertThat(uses.upper()).isEqualTo(expected);
            });
    assertThat(view.candidates())
        .anySatisfy(
            candidate -> {
              assertThat(candidate.decisions().getFirst().method()).isEqualTo(methodId);
              assertThat(candidate.expectedUses().get("CHAOS").lower()).isEqualTo(expected);
            });
  }

  private AutomaticSearchService.View readOnlyJob(byte[] bytes) throws Exception {
    var saved = json.readTree(bytes);
    String id = saved.required("id").asText();
    var repository = new LocalAutomaticJobRepository(directory);
    repository.save(id, bytes);
    var clock =
        Clock.fixed(Instant.ofEpochMilli(saved.required("expires").asLong() - 1), ZoneOffset.UTC);

    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var policy = AutomaticCurrencyPolicyLoader.load();
    AutomaticSearchService.View view;
    try (var legacy =
        new MethodSearchService(
            workbench.reviewedCatalogs(), goals, RulesetManifestLoader.load().identity(), json)) {
      var factory = new BundledSearchRuntimeFactory(workbench, goals, legacy, json, policy);
      try (var service =
          new AutomaticSearchService(
              json, repository, policy, factory::create, clock, factory::historical)) {
        view = service.get("prior-release-test", id);
        assertThat(view.reason()).isEqualTo("LEGACY_READ_ONLY");
        assertThat(view.canResume()).isFalse();
        assertThat(view.candidates())
            .isNotEmpty()
            .allSatisfy(
                candidate -> {
                  assertThat(candidate.decisions()).isNotEmpty();
                  assertThat(candidate.decisions().getFirst().node()).isZero();
                  assertThat(view.methods())
                      .anyMatch(
                          method -> method.id().equals(candidate.decisions().getFirst().method()));
                });
        assertThatThrownBy(
                () ->
                    service.control(
                        "prior-release-test",
                        id,
                        new AutomaticSearchService.Control(
                            "try-resume", view.revision(), view.generation(), "RESUME")))
            .hasMessage("RECALCULATION_REQUIRED");
        assertThatThrownBy(() -> service.get("different-owner", id)).hasMessage("JOB_NOT_FOUND");
      }
    }
    assertThat(Files.readAllBytes(directory.resolve(id + ".json"))).containsExactly(bytes);
    return view;
  }

  /** 기존 커서의 중간 결과 절반이 확정됐고 나머지는 다음 회차를 기다리는 저장 상태다. */
  private byte[] partialRareJob() throws Exception {
    var saved = (ObjectNode) json.readTree(fixture("automatic-ec73"));
    saved.put("status", "PAUSED");
    var graph = (ObjectNode) saved.required("graph");
    ((ObjectNode) graph.required("rareOutcomePolicy")).put("enabled", true);
    var method = (ObjectNode) graph.required("executions").get(1);
    ((ArrayNode) graph.required("ready")).add(method.required("id").asText());
    method.put("finished", false);
    ((ArrayNode) method.required("points")).removeAll();
    var execution = (ObjectNode) method.required("execution");
    var header = (ObjectNode) execution.required("header");
    var half =
        json.createObjectNode()
            .put("fractionalBits", 64)
            .put("lowerUnits", BigInteger.ONE.shiftLeft(63))
            .put("upperUnits", BigInteger.ONE.shiftLeft(63));
    header.set("absorbedMass", half);
    header.set("boundaryMass", half);
    var rows = (ArrayNode) execution.required("rows");
    var checkpoint = (ObjectNode) rows.get(0);
    assertThat(checkpoint.required("exit").asText()).isEqualTo("CHECKPOINT");
    checkpoint.set("mass", half);
    var boundary = checkpoint.deepCopy();
    boundary.put("kind", "BOUNDARY").putNull("exit");
    ((ObjectNode) boundary.required("state")).set("item", execution.required("root"));
    rows.add(boundary);
    return json.writeValueAsBytes(saved);
  }

  /** 압축만 푼다. 저장 JSON의 시각, 정책 또는 그래프를 테스트에서 수정하지 않는다. */
  private byte[] fixture(String name) throws Exception {
    try (var input =
        new GZIPInputStream(
            getClass().getResourceAsStream("/release-history/" + name + ".json.gz"))) {
      return input.readAllBytes();
    }
  }
}
