package com.poe2craft.craftingsupport.search.application;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.search.api.PathSearchErrors;
import com.poe2craft.craftingsupport.search.domain.AutomaticCraftingKernel;
import com.poe2craft.craftingsupport.search.domain.AutomaticMethodGraph;
import com.poe2craft.craftingsupport.search.infrastructure.AutomaticCurrencyPolicyLoader;
import com.poe2craft.shared.crafting.domain.AutomaticCurrencyPolicy;
import com.poe2craft.shared.crafting.domain.BasicCurrencyFixture;
import com.poe2craft.shared.crafting.domain.BasicCurrencyState;
import com.poe2craft.shared.crafting.domain.CraftingEngine;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchDefinitions;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemState;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 자동 탐색 작업의 소유권·수명·진행·취소·저장을 조정한다. 해당 동작과 실패 경계를 검증하는 테스트다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code tiny}: tiny ({@code BasicCurrencyFixture}).
 *   <li>{@code policy}: 정책 ({@code AutomaticCurrencyPolicy}).
 *   <li>{@code kernel}: 전이커널 ({@code AutomaticCraftingKernel}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code service(repository)}: 서비스 처리에서 {@code Clock.systemUTC}을(를) 사용한다. 입력: {@code
 *       repository}(저장소). 반환: {@code AutomaticSearchService}.
 *   <li>{@code service(repository, clock)}: 서비스 처리에서 {@code AutomaticSearchService.Runtime}, {@code
 *       AutomaticMethodGraph.Progress}을(를) 사용한다. 입력: {@code repository}(저장소), {@code clock}(현재 시각
 *       공급자). 반환: {@code AutomaticSearchService}.
 *   <li>{@code request(id)}: 계산·실행에 사용할 요청 값을 구성한다. 입력: {@code id}(식별자). 반환: {@code
 *       MethodSearchProtocol.Create}.
 *   <li>{@code previousPlusOneManualPolicyRemainsAnImmutableObservation()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code currentGraphWithOldManualModelIsImmutableReadOnly()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code incompatibleHistoricalTemplateDoesNotBlockNewRequestsOrAdmission()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code previousChaosPolicyIsReadOnlyWithoutRewritingStoredBytes()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code previousAmuletCatalogIsReadOnlyWithoutRewritingStoredBytes()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code previousFracturePolicyIsReadOnlyWithoutRewritingStoredBytes()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code resumingAnAlreadyFinishedCancelledJobRestoresItsResultWithoutMoreWork()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code activeCapacityExpiresAfterFixedTtl()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는
 *       예외: {@code Exception}.
 *   <li>{@code omittedSavedModifierFlagDefaultsToFalseButExplicitInvalidFlagsAreRejected()}: 이름에
 *       명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code unreadableArchiveDoesNotBlockNewCreationOrResumeAndIsNeverDeleted()}: 이름에 명시한 시나리오의
 *       실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code capacityRejectsWithoutDeletingJobsAndAllowsIdempotentRead()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code completedArchivesRemainReadableWhileNewSearchCompletes()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code concurrentAdmissionIdempotencyAndResumeRespectActiveLimit()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code pausedAdmissionIsReacquiredAndStorageFailureDoesNotConsumeActiveSlot()}: 이름에 명시한
 *       시나리오의 실제 결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code competingCreatesAndCancelResumeRaceAreSerialized()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code restartCommandsCancellationAndOriginalUnknownGoalsArePreserved()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code storageBudgetPausesAtLastDurableCursorAndRetainsQualityContext()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code failedPublicationRollsBackTheMutation()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 * </ul>
 *
 * <p>중첩 타입:
 *
 * <ul>
 *   <li>{@code Repository}: {@code AutomaticSearchServiceTest} 내부의 저장소 처리를 맡는다.
 * </ul>
 */
class AutomaticSearchServiceTest {
  /**
   * {@code AutomaticSearchServiceTest} 내부의 저장소 처리를 맡는다.
   *
   * <p>필드·상수:
   *
   * <ul>
   *   <li>{@code documents}: 문서목록 ({@code Map<String, byte[]>}).
   *   <li>{@code fail}: fail ({@code boolean}).
   *   <li>{@code budget}: 계산예산 ({@code boolean}).
   * </ul>
   *
   * <p>생성자·메서드:
   *
   * <ul>
   *   <li>{@code ids()}: 식별자목록 값을 조회·구성한다. 반환: {@code List<String>}.
   *   <li>{@code read(id)}: 지정한 입력 또는 저장된 값을 읽는다. 입력: {@code id}(식별자). 반환: {@code byte[]}.
   *   <li>{@code save(id, data)}: 현재 값을 저장 경계에 기록한다. 입력: {@code id}(식별자), {@code data}(데이터). 사용하는
   *       예외: {@code IllegalStateException}, {@code AutomaticJobRepository.BudgetExceeded}.
   *   <li>{@code delete(id)}: 삭제 처리에서 {@code documents.remove}을(를) 사용한다. 입력: {@code id}(식별자).
   * </ul>
   */
  static final class Repository implements AutomaticJobRepository {
    final Map<String, byte[]> documents = new LinkedHashMap<>();
    boolean fail;
    boolean budget;

    public List<String> ids() {
      return List.copyOf(documents.keySet());
    }

    public byte[] read(String id) {
      return documents.get(id).clone();
    }

    public void save(String id, byte[] data) {
      if (fail) throw new IllegalStateException("storage failure");
      if (budget) {
        budget = false;
        throw new AutomaticJobRepository.BudgetExceeded();
      }
      documents.put(id, data.clone());
    }

    public void delete(String id) {
      documents.remove(id);
    }
  }

  final BasicCurrencyFixture tiny = new BasicCurrencyFixture();
  final AutomaticCurrencyPolicy policy = AutomaticCurrencyPolicyLoader.load();
  final AutomaticCraftingKernel kernel =
      new AutomaticCraftingKernel(
          policy,
          tiny.catalog,
          new WorkbenchSimulator(tiny.catalog, new CraftingEngine(tiny.catalog)),
          "amulets");

  AutomaticSearchService service(Repository repository) {
    return service(repository, Clock.systemUTC());
  }

  AutomaticSearchService service(Repository repository, Clock clock) {
    return service(repository, clock, kernel);
  }

  // 이 두 호환성 검사는 품질 정책만 달랐던 시점의 모델 쌍을 사용한다.
  private AutomaticSearchService qualityPolicyService(Repository repository) {
    var simulator =
        org.mockito.Mockito.spy(
            new WorkbenchSimulator(tiny.catalog, new CraftingEngine(tiny.catalog)));
    var model = HistoricalWorkbenchModelTest.qualityPolicyModel(simulator.automaticIdentity());
    org.mockito.Mockito.doReturn(model).when(simulator).automaticIdentity();
    return service(
        repository,
        Clock.systemUTC(),
        new AutomaticCraftingKernel(policy, tiny.catalog, simulator, "amulets"));
  }

  private AutomaticSearchService service(
      Repository repository, Clock clock, AutomaticCraftingKernel activeKernel) {
    return new AutomaticSearchService(
        new ObjectMapper(),
        repository,
        policy,
        request ->
            new AutomaticSearchService.Runtime(
                activeKernel,
                item ->
                    new AutomaticMethodGraph.Progress(
                        GoalFilter.Status.NO_MATCH, List.of(GoalFilter.Status.NO_MATCH)),
                new ObjectMapper().valueToTree(request.goal()).toString()),
        clock);
  }

  MethodSearchProtocol.Create request(String id) {
    return new MethodSearchProtocol.Create(
        2,
        id,
        new BasicCurrencyState(
            tiny.item(ItemState.Rarity.RARE, List.of()), tiny.kernel.provenance()),
        new GoalFilter(
            1,
            "test",
            new GoalFilter.General(
                tiny.catalog.base().id(),
                new GoalFilter.Range(null, null),
                List.of(ItemState.Rarity.RARE)),
            List.of(
                new GoalFilter.Group(
                    "g",
                    GoalFilter.Type.AND,
                    false,
                    null,
                    List.of(
                        new GoalFilter.Entry(
                            "e",
                            "unknown-kept",
                            "flat",
                            new GoalFilter.Range(null, null),
                            null,
                            false))))),
        List.of());
  }

  /** 이전에 생성한 현재 그래프의 Total 요청은 읽기만 허용하고 저장 바이트를 보존한다. */
  @Test
  void savedTotalShowsItsExistingGraphAndPreventsResumingIt() throws Exception {
    var repository = new Repository();
    var old = request("retired-total");
    var json = new ObjectMapper();
    var payload = (com.fasterxml.jackson.databind.node.ObjectNode) json.valueToTree(old);
    var row =
        (com.fasterxml.jackson.databind.node.ObjectNode) payload.at("/goal/groups/0/entries/0");
    row.put("statId", "hephaistos:v1:pseudo:total_strength");
    var savedInput = json.treeToValue(payload, MethodSearchProtocol.Create.class);
    String id;
    try (var before = service(repository)) {
      id = before.create("owner", savedInput).id();
    }
    var original = repository.read(id);
    try (var now = service(repository)) {
      var view = now.get("owner", id);
      assertThat(view.reason()).isEqualTo("LEGACY_READ_ONLY");
      assertThat(view.canResume()).isFalse();
      assertThat(now.original("owner", id).goal()).isEqualTo(savedInput.goal());
      assertThatThrownBy(
              () ->
                  now.control(
                      "owner",
                      id,
                      new AutomaticSearchService.Control(
                          "resume-retired", view.revision(), view.generation(), "RESUME")))
          .hasMessage("RECALCULATION_REQUIRED");
      assertThat(repository.read(id)).isEqualTo(original);
    }
  }

  @Test
  void previousPlusOneManualPolicyRemainsAnImmutableObservation() throws Exception {
    var repository = new Repository();
    var json = new ObjectMapper();
    String id;
    try (var service = qualityPolicyService(repository)) {
      id = service.create("owner", request("previous-quality-policy")).id();
    }
    var document =
        (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(repository.read(id));
    var model =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            document.path("graph").path("identity").path("model");
    model.put(
        "ruleVersion",
        model
            .path("ruleVersion")
            .asText()
            .replace(
                "user-selected-equipment-quality-maximum-v2",
                "user-selected-equipment-quality-plus-one-v1"));
    repository.save(id, json.writeValueAsBytes(document));
    var before = repository.read(id);
    try (var service = qualityPolicyService(repository)) {
      var view = service.get("owner", id);
      assertThat(view.reason()).isEqualTo("LEGACY_READ_ONLY");
      assertThat(view.canResume()).isFalse();
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner",
                      id,
                      new AutomaticSearchService.Control(
                          "resume-old-policy", view.revision(), view.generation(), "RESUME")))
          .hasMessage("RECALCULATION_REQUIRED");
      assertThat(repository.read(id)).isEqualTo(before);
    }
  }

  @Test
  void currentGraphWithOldManualModelIsImmutableReadOnly() throws Exception {
    var repository = new Repository();
    var json = new ObjectMapper();
    String id;
    try (var service = qualityPolicyService(repository)) {
      id = service.create("owner", request("pre-manual-additions")).id();
    }
    var document =
        (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(repository.read(id));
    var model =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            document.path("graph").path("identity").path("model");
    model.put(
        "ruleVersion",
        model
            .path("ruleVersion")
            .asText()
            .replaceFirst("-sanctification-independent-stat-percent-v1-.*$", ""));
    var defs = (com.fasterxml.jackson.databind.node.ObjectNode) model.path("definitions");
    defs.putObject("baseTargets");
    var currencies = defs.putArray("currencies");
    for (var currency : kernel.identity().model().definitions().currencies())
      if (currency.id() != WorkbenchCurrency.ARMOURERS_SCRAP
          && currency.id() != WorkbenchCurrency.BLACKSMITHS_WHETSTONE)
        currencies.add(json.valueToTree(currency));
    var omens = defs.putArray("omens");
    for (var omen : kernel.identity().model().definitions().omens())
      if (omen.key() != WorkbenchOmen.SANCTIFICATION) omens.add(json.valueToTree(omen));
    repository.save(id, json.writeValueAsBytes(document));
    var before = repository.read(id);
    try (var service = qualityPolicyService(repository)) {
      var view = service.get("owner", id);
      assertThat(view.reason()).isEqualTo("LEGACY_READ_ONLY");
      assertThat(view.canResume()).isFalse();
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner",
                      id,
                      new AutomaticSearchService.Control(
                          "resume-old", view.revision(), view.generation(), "RESUME")))
          .isInstanceOf(PathSearchProtocol.Rejected.class);
      assertThat(repository.read(id)).isEqualTo(before);
    }
  }

  @Test
  void incompatibleHistoricalTemplateDoesNotBlockNewRequestsOrAdmission() throws Exception {
    var repository = new Repository();
    var json = new ObjectMapper();
    String oldId;
    try (var service = service(repository)) {
      oldId = service.create("old-owner", request("old-request")).id();
    }
    var document =
        (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(repository.read(oldId));
    var graph = (com.fasterxml.jackson.databind.node.ObjectNode) document.get("graph");
    graph.put("version", "goal-directed-milestone-graph-v16-common-desecration");
    var execution = graph.withArray("executions").addObject().putObject("execution");
    var template = execution.putObject("template");
    template.put("id", "historical-standalone-dummy").putArray("initial");
    var action = template.putArray("cycle").addObject();
    action.put("currency", "EXALTED").putArray("omens");
    action.put("purpose", "TEMPORARY_AFFIX_FOR_REMOVAL");
    repository.save(oldId, json.writeValueAsBytes(document));
    var before = repository.read(oldId);
    try (var service = service(repository)) {
      assertThatThrownBy(() -> service.get("old-owner", oldId))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              e -> assertThat(e.code()).isEqualTo("RECALCULATION_REQUIRED"));
      // A new request from either owner must not decode the incompatible template.
      var created = service.create("old-owner", request("new-request"));
      assertThat(created.status()).isEqualTo("READY");
      assertThat(service.create("old-owner", request("new-request")).id()).isEqualTo(created.id());
      assertThat(service.create("different-owner", request("new-request")).id())
          .isNotEqualTo(created.id());
      assertThatThrownBy(() -> service.create("old-owner", request("old-request")))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              e -> assertThat(e.code()).isEqualTo("RECALCULATION_REQUIRED"));
    }
    assertThat(repository.read(oldId)).isEqualTo(before);
  }

  @Test
  void previousChaosPolicyIsReadOnlyWithoutRewritingStoredBytes() throws Exception {
    var repository = new Repository();
    String id;
    try (var service = service(repository)) {
      id = service.create("owner", request("old-chaos")).id();
    }
    var json = new ObjectMapper();
    var document =
        (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(repository.read(id));
    var graph = (com.fasterxml.jackson.databind.node.ObjectNode) document.get("graph");
    graph.put("version", "goal-directed-milestone-graph-v12-joint-attribute-laws");
    ((com.fasterxml.jackson.databind.node.ObjectNode) graph.get("identity"))
        .put("policyVersion", "approved-187-2026-10-28-six-affix-v5");
    repository.save(id, json.writeValueAsBytes(document));
    var before = repository.read(id);
    try (var service = service(repository)) {
      assertThatCode(() -> service.get("owner", id)).doesNotThrowAnyException();
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner",
                      id,
                      new AutomaticSearchService.Control("resume-old", 1, 1, "RESUME")))
          .isInstanceOf(PathSearchProtocol.Rejected.class);
    }
    assertThat(repository.read(id)).isEqualTo(before);
  }

  @Test
  void previousAmuletCatalogIsReadOnlyWithoutRewritingStoredBytes() throws Exception {
    var repository = new Repository();
    String id;
    try (var service = service(repository)) {
      id = service.create("owner", request("old-chaos")).id();
    }
    var json = new ObjectMapper();
    var document =
        (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(repository.read(id));
    var graph = (com.fasterxml.jackson.databind.node.ObjectNode) document.get("graph");
    graph.put("version", "goal-directed-milestone-graph-v13-initial-chaos-stage");
    ((com.fasterxml.jackson.databind.node.ObjectNode) graph.get("identity"))
        .put("policyVersion", "approved-187-2026-10-28-first-affix-v6");
    repository.save(id, json.writeValueAsBytes(document));
    var before = repository.read(id);
    try (var service = service(repository)) {
      assertThatCode(() -> service.get("owner", id)).doesNotThrowAnyException();
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner",
                      id,
                      new AutomaticSearchService.Control("resume-old", 1, 1, "RESUME")))
          .isInstanceOf(PathSearchProtocol.Rejected.class);
    }
    assertThat(repository.read(id)).isEqualTo(before);
  }

  @Test
  void previousFracturePolicyIsReadOnlyWithoutRewritingStoredBytes() throws Exception {
    var repository = new Repository();
    String id;
    try (var service = service(repository)) {
      id = service.create("owner", request("old-chaos")).id();
    }
    var json = new ObjectMapper();
    var document =
        (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(repository.read(id));
    var graph = (com.fasterxml.jackson.databind.node.ObjectNode) document.get("graph");
    graph.put("version", "goal-directed-milestone-graph-v14-amulet-evaluation");
    ((com.fasterxml.jackson.databind.node.ObjectNode) graph.get("identity"))
        .put("policyVersion", "approved-187-2026-10-28-first-affix-v6");
    repository.save(id, json.writeValueAsBytes(document));
    var before = repository.read(id);
    try (var service = service(repository)) {
      assertThatCode(() -> service.get("owner", id)).doesNotThrowAnyException();
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner",
                      id,
                      new AutomaticSearchService.Control("resume-old", 1, 1, "RESUME")))
          .isInstanceOf(PathSearchProtocol.Rejected.class);
    }
    assertThat(repository.read(id)).isEqualTo(before);
  }

  @Test
  void resumingAnAlreadyFinishedCancelledJobRestoresItsResultWithoutMoreWork() {
    var repository = new Repository();
    try (var service = service(repository)) {
      var completed = service.create("owner", request("finished-before-cancel"));
      // ADVANCE는 시간 단위로 양보한다. 완료된 작업만 취소하고 이후 연산 수가 보존되는지 검증한다.
      for (int i = 0; i < 20 && completed.status().equals("READY"); i++) {
        var previous = completed;
        completed =
            service.control(
                "owner",
                previous.id(),
                new AutomaticSearchService.Control(
                    "advance-" + i, previous.revision(), previous.generation(), "ADVANCE"));
        assertThat(completed.revision()).isEqualTo(previous.revision() + 1);
      }
      assertThat(completed.status()).isEqualTo("COMPLETE");
      assertThat(completed.reason()).isEqualTo("NO_PLAN_IN_SUPPORTED_SCOPE");
      assertThat(completed.nodes()).anyMatch(n -> !n.item().desecrated().isEmpty());
      var cancelled =
          service.control(
              "owner",
              completed.id(),
              new AutomaticSearchService.Control(
                  "cancel", completed.revision(), completed.generation(), "CANCEL"));
      assertThat(cancelled.status()).isEqualTo("CANCELLED");
      var command =
          new AutomaticSearchService.Control(
              "resume", cancelled.revision(), cancelled.generation(), "RESUME");
      var resumed = service.control("owner", cancelled.id(), command);
      assertThat(resumed.status()).isEqualTo(completed.status());
      assertThat(resumed.reason()).isEqualTo(completed.reason());
      assertThat(resumed.operations()).isEqualTo(completed.operations());
      assertThat(resumed.resources()).isEqualTo(completed.resources());
      assertThat(resumed.nodes()).isEqualTo(completed.nodes());
      assertThat(resumed.methods()).isEqualTo(completed.methods());
      assertThat(service.control("owner", resumed.id(), command)).isEqualTo(resumed);
    }
  }

  @Test
  void activeCapacityExpiresAfterFixedTtl() throws Exception {
    var repository = new Repository();
    var json = new ObjectMapper();
    var now = Instant.parse("2026-10-19T00:00:00Z");
    try (var service = service(repository, Clock.fixed(now, ZoneOffset.UTC))) {
      for (int i = 0; i < 16; i++) service.create("owner", request("ttl-" + i));
    }
    var before = new LinkedHashMap<>(repository.documents);
    try (var service = service(repository, Clock.fixed(now.plusSeconds(86399), ZoneOffset.UTC))) {
      assertThatThrownBy(() -> service.create("owner", request("before-expiry")))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              e -> {
                assertThat(e.code()).isEqualTo("JOB_CAPACITY");
                assertThat(e.retryAfterSeconds()).isNull();
              });
      assertThat(repository.documents).containsExactlyEntriesOf(before);
    }
    try (var service = service(repository, Clock.fixed(now.plusSeconds(86401), ZoneOffset.UTC))) {
      var created = service.create("owner", request("after-expiry"));
      assertThat(repository.ids()).hasSize(17).contains(created.id());
      before.forEach((id, bytes) -> assertThat(repository.read(id)).isEqualTo(bytes));
      assertThat(json.readTree(repository.read(created.id())).get("expires").asLong())
          .isEqualTo(now.plusSeconds(172801).toEpochMilli());
    }
  }

  @Test
  void omittedSavedModifierFlagDefaultsToFalseButExplicitInvalidFlagsAreRejected()
      throws Exception {
    var repository = new Repository();
    var mapper = new ObjectMapper();
    String id;
    try (var first = service(repository)) {
      id = first.create("owner", request("flag-default")).id();
    }
    var tree = mapper.readTree(repository.documents.get(id));
    var modifier =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            tree.path("request").path("start").path("item").path("implicits").path(0);
    modifier.remove("crafted");
    repository.documents.put(id, mapper.writeValueAsBytes(tree));
    try (var restored = service(repository)) {
      assertThat(restored.get("owner", id).id()).isEqualTo(id);
      assertThat(restored.create("owner", request("flag-default")).id()).isEqualTo(id);
      for (var invalid : List.of(mapper.nullNode(), mapper.getNodeFactory().textNode("false"))) {
        modifier.set("crafted", invalid);
        repository.documents.put(id, mapper.writeValueAsBytes(tree));
        assertThatThrownBy(() -> restored.get("owner", id))
            .isInstanceOfSatisfying(
                PathSearchProtocol.Rejected.class,
                e -> assertThat(e.code()).isEqualTo("RECALCULATION_REQUIRED"));
      }
    }
  }

  /** 수동 식각기 이전 판본의 자동 모델과 같은 커서를 디스크에서 읽고 제작을 재개한다. */
  @Test
  void reloadsAndResumesTheAutomaticRosterFromBeforeEtching() throws Exception {
    var repository = new Repository();
    String id;
    try (var first = service(repository)) {
      var created = first.create("owner", request("before-etcher"));
      id = created.id();
      first.control(
          "owner",
          id,
          new AutomaticSearchService.Control(
              "cancel", created.revision(), created.generation(), "CANCEL"));
    }
    var mapper = new ObjectMapper();
    var saved = mapper.readTree(repository.read(id));
    var model =
        mapper.treeToValue(
            saved.at("/graph/identity/model/definitions"), WorkbenchDefinitions.Document.class);
    var manual = WorkbenchDefinitions.active().document();
    var beforeEtcher =
        manual.currencies().stream()
            .filter(c -> c.id() != WorkbenchCurrency.ARCANISTS_ETCHER)
            .toList();
    assertThat(beforeEtcher).hasSize(manual.currencies().size() - 1);
    assertThat(model)
        .isEqualTo(
            new WorkbenchDefinitions.Document(
                manual.schemaVersion(),
                manual.ruleVersion(),
                beforeEtcher,
                manual.omens(),
                manual.baseTargets()));
    try (var restarted = service(repository)) {
      var cancelled = restarted.get("owner", id);
      var resumed =
          restarted.control(
              "owner",
              id,
              new AutomaticSearchService.Control(
                  "resume-old", cancelled.revision(), cancelled.generation(), "RESUME"));
      assertThat(resumed.status()).isEqualTo("READY");
    }
  }

  @Test
  void unreadableArchiveDoesNotBlockNewCreationOrResumeAndIsNeverDeleted() throws Exception {
    var repository = new Repository();
    String broken = UUID.randomUUID().toString();
    byte[] archive =
        "{\"version\":\"historical\",\"request\":{}}"
            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
    repository.documents.put(broken, archive);
    try (var service = service(repository)) {
      var created = service.create("owner", request("new-after-unreadable"));
      assertThat(created.status()).isEqualTo("READY");
      assertThat(service.create("owner", request("new-after-unreadable")).id())
          .isEqualTo(created.id());
      var cancelled =
          service.control(
              "owner",
              created.id(),
              new AutomaticSearchService.Control(
                  "cancel", created.revision(), created.generation(), "CANCEL"));
      var resumed =
          service.control(
              "owner",
              created.id(),
              new AutomaticSearchService.Control(
                  "resume", cancelled.revision(), cancelled.generation(), "RESUME"));
      assertThat(resumed.status()).isEqualTo("READY");
      assertThatThrownBy(() -> service.get("owner", broken))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              e -> assertThat(e.code()).isEqualTo("RECALCULATION_REQUIRED"));
      assertThat(repository.documents.get(broken)).containsExactly(archive);
    }
  }

  @Test
  void capacityRejectsWithoutDeletingJobsAndAllowsIdempotentRead() {
    var repository = new Repository();
    try (var service = service(repository)) {
      for (int i = 0; i < 16; i++) service.create("owner", request("capacity-" + i));
      var before = new LinkedHashMap<>(repository.documents);
      assertThatThrownBy(() -> service.create("owner", request("extra")))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              e -> {
                assertThat(e.status()).isEqualTo(429);
                assertThat(e.code()).isEqualTo("JOB_CAPACITY");
                assertThat(e.retryAfterSeconds()).isNull();
                var response = new PathSearchErrors().rejected(e);
                assertThat(response.getHeaders().getFirst("Retry-After")).isNull();
                assertThat(response.getBody().code()).isEqualTo("JOB_CAPACITY");
              });
      assertThat(repository.documents).containsExactlyEntriesOf(before);
      assertThat(service.create("owner", request("capacity-0")).id())
          .isEqualTo(repository.ids().getFirst());
    }
  }

  @Test
  void completedArchivesRemainReadableWhileNewSearchCompletes() throws Exception {
    var repository = new Repository();
    var json = new ObjectMapper();
    var views = new ArrayList<AutomaticSearchService.View>();
    try (var service =
        new AutomaticSearchService(
            json,
            repository,
            policy,
            request ->
                new AutomaticSearchService.Runtime(
                    kernel,
                    item ->
                        new AutomaticMethodGraph.Progress(
                            GoalFilter.Status.MATCH, List.of(GoalFilter.Status.MATCH)),
                    new ObjectMapper().valueToTree(request.goal()).toString()),
            Clock.systemUTC())) {
      for (int i = 0; i < 16; i++) {
        var created = service.create("owner", request("complete-" + i));
        var done =
            service.control(
                "owner",
                created.id(),
                new AutomaticSearchService.Control("finish", 1, 1, "ADVANCE"));
        assertThat(done.status()).isEqualTo("COMPLETE");
        views.add(done);
      }
      var before = new LinkedHashMap<>(repository.documents);
      var created = service.create("owner", request("new"));
      var done =
          service.control(
              "owner", created.id(), new AutomaticSearchService.Control("finish", 1, 1, "ADVANCE"));
      assertThat(done.status()).isEqualTo("COMPLETE");
      assertThat(repository.ids()).hasSize(17);
      for (var old : views) {
        assertThat(service.get("owner", old.id())).isEqualTo(old);
        assertThat(repository.read(old.id())).containsExactly(before.get(old.id()));
      }
      assertThat(service.create("owner", request("complete-0"))).isEqualTo(views.getFirst());
    }
  }

  @Test
  void concurrentAdmissionIdempotencyAndResumeRespectActiveLimit() throws Exception {
    var repository = new Repository();
    try (var service = service(repository);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(4)) {
      for (int i = 0; i < 15; i++) service.create("owner", request("active-" + i));
      var gate = new java.util.concurrent.CountDownLatch(1);
      var futures = new ArrayList<java.util.concurrent.Future<AutomaticSearchService.View>>();
      for (int i = 0; i < 4; i++)
        futures.add(
            executor.submit(
                () -> {
                  gate.await();
                  return service.create("owner", request("same-request"));
                }));
      gate.countDown();
      var same = futures.getFirst().get();
      for (var future : futures) assertThat(future.get()).isEqualTo(same);
      assertThat(repository.ids()).hasSize(16);
      var cancelled =
          service.control(
              "owner",
              same.id(),
              new AutomaticSearchService.Control(
                  "cancel", same.revision(), same.generation(), "CANCEL"));
      var replacement = service.create("owner", request("replacement"));
      var before = repository.read(same.id());
      var resume =
          new AutomaticSearchService.Control(
              "resume", cancelled.revision(), cancelled.generation(), "RESUME");
      assertThatThrownBy(() -> service.control("owner", same.id(), resume))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              error -> assertThat(error.code()).isEqualTo("JOB_CAPACITY"));
      assertThat(repository.read(same.id())).containsExactly(before);
      service.control(
          "owner", replacement.id(), new AutomaticSearchService.Control("cancel", 1, 1, "CANCEL"));
      var resumed = service.control("owner", same.id(), resume);
      assertThat(resumed.status()).isEqualTo("READY");
      assertThat(service.control("owner", same.id(), resume)).isEqualTo(resumed);
      assertThatThrownBy(() -> service.create("owner", request("overflow")))
          .isInstanceOf(PathSearchProtocol.Rejected.class);
      var stale =
          new AutomaticSearchService.Control(
              "late-cancel", cancelled.revision(), cancelled.generation(), "CANCEL");
      assertThatThrownBy(() -> service.control("owner", same.id(), stale))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              error -> assertThat(error.code()).isEqualTo("STALE_REVISION"));
    }
  }

  @Test
  void pausedAdmissionIsReacquiredAndStorageFailureDoesNotConsumeActiveSlot() throws Exception {
    var repository = new Repository();
    var json = new ObjectMapper();
    String pausedId;
    try (var service = service(repository)) {
      var paused = service.create("owner", request("paused"));
      pausedId = paused.id();
    }
    var document =
        (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(repository.read(pausedId));
    document.put("status", "PAUSED");
    document.put("reason", "RESOURCE_BUDGET");
    repository.save(pausedId, json.writeValueAsBytes(document));
    try (var service = service(repository)) {
      for (int i = 0; i < 16; i++) service.create("owner", request("active-" + i));
      assertThat(service.get("owner", pausedId).status()).isEqualTo("PAUSED");
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner",
                      pausedId,
                      new AutomaticSearchService.Control("resume", 1, 1, "RESUME")))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              error -> assertThat(error.code()).isEqualTo("JOB_CAPACITY"));
    }
    var empty = new Repository();
    try (var service = service(empty)) {
      empty.budget = true;
      assertThatThrownBy(() -> service.create("owner", request("storage-full")))
          .isInstanceOfSatisfying(
              PathSearchProtocol.Rejected.class,
              error -> assertThat(error.code()).isEqualTo("JOB_STORAGE_CAPACITY"));
      assertThat(empty.ids()).isEmpty();
      assertThat(service.create("owner", request("retry")).status()).isEqualTo("READY");
    }
  }

  @Test
  void competingCreatesAndCancelResumeRaceAreSerialized() throws Exception {
    var repository = new Repository();
    try (var service = service(repository);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(4)) {
      for (int i = 0; i < 15; i++) service.create("owner", request("ready-" + i));
      var gate = new java.util.concurrent.CountDownLatch(1);
      var futures = new ArrayList<java.util.concurrent.Future<Object>>();
      for (int i = 0; i < 4; i++) {
        var key = "competing-" + i;
        futures.add(
            executor.submit(
                () -> {
                  gate.await();
                  try {
                    return service.create("owner", request(key));
                  } catch (PathSearchProtocol.Rejected error) {
                    return error.code();
                  }
                }));
      }
      gate.countDown();
      var outcomes = new ArrayList<Object>();
      for (var future : futures) outcomes.add(future.get());
      assertThat(outcomes.stream().filter(v -> v instanceof AutomaticSearchService.View))
          .hasSize(1);
      assertThat(outcomes.stream().filter(v -> v.equals("JOB_CAPACITY"))).hasSize(3);
      var winner =
          (AutomaticSearchService.View)
              outcomes.stream()
                  .filter(v -> v instanceof AutomaticSearchService.View)
                  .findFirst()
                  .orElseThrow();
      var cancelled =
          service.control(
              "owner",
              winner.id(),
              new AutomaticSearchService.Control("cancel-first", 1, 1, "CANCEL"));
      var race = new java.util.concurrent.CountDownLatch(1);
      var controls = new ArrayList<java.util.concurrent.Future<Object>>();
      for (var operation : List.of("CANCEL", "RESUME"))
        controls.add(
            executor.submit(
                () -> {
                  race.await();
                  try {
                    return service.control(
                        "owner",
                        winner.id(),
                        new AutomaticSearchService.Control(
                            operation, cancelled.revision(), cancelled.generation(), operation));
                  } catch (PathSearchProtocol.Rejected error) {
                    return error.code();
                  }
                }));
      race.countDown();
      var results = new ArrayList<Object>();
      for (var future : controls) results.add(future.get());
      assertThat(results.stream().filter(v -> v instanceof AutomaticSearchService.View)).hasSize(1);
      assertThat(results.stream().filter(v -> v.equals("STALE_REVISION"))).hasSize(1);
      assertThat(repository.ids()).hasSize(16);
    }
  }

  @Test
  void restartCommandsCancellationAndOriginalUnknownGoalsArePreserved() {
    var repository = new Repository();
    var request = request("original");
    String id;
    AutomaticSearchService.View saved;
    try (var service = service(repository)) {
      var created = service.create("owner", request);
      id = created.id();
      assertThat(service.create("owner", request)).isEqualTo(created);
      var advance =
          new AutomaticSearchService.Control(
              "advance", created.revision(), created.generation(), "ADVANCE");
      saved = service.control("owner", id, advance);
      assertThat(service.control("owner", id, advance)).isEqualTo(saved);
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner", id, new AutomaticSearchService.Control("stale", 1, 1, "ADVANCE")))
          .isInstanceOf(PathSearchProtocol.Rejected.class);
      assertThatThrownBy(() -> service.get("other", id))
          .isInstanceOf(PathSearchProtocol.Rejected.class);
    }
    try (var service = service(repository)) {
      assertThat(service.get("owner", id)).isEqualTo(saved);
      assertThat(service.original("owner", id)).isEqualTo(request);
      var cancelled =
          service.control(
              "owner",
              id,
              new AutomaticSearchService.Control(
                  "cancel", saved.revision(), saved.generation(), "CANCEL"));
      assertThat(cancelled.status()).isEqualTo("CANCELLED");
      assertThat(cancelled.generation()).isGreaterThan(saved.generation());
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner",
                      id,
                      new AutomaticSearchService.Control(
                          "late", cancelled.revision(), saved.generation(), "ADVANCE")))
          .isInstanceOf(PathSearchProtocol.Rejected.class);
      var edited = service.create("owner", request("edited"));
      assertThat(edited.id()).isNotEqualTo(id);
      assertThat(edited.operations()).isZero();
    }
  }

  @Test
  void storageBudgetPausesAtLastDurableCursorAndRetainsQualityContext() {
    var repository = new Repository();
    String id;
    try (var service = service(repository)) {
      var original =
          service.create("owner", new AutomaticSearchService.Input(request("budget"), true));
      id = original.id();
      repository.budget = true;
      var paused =
          service.control(
              "owner", id, new AutomaticSearchService.Control("advance", 1, 1, "ADVANCE"));
      assertThat(paused.status()).isEqualTo("PAUSED");
      assertThat(paused.reason()).isEqualTo("STORAGE_BUDGET");
      assertThat(paused.operations()).isEqualTo(original.operations());
      assertThat(paused.complete()).isFalse();
    }
    try (var service = service(repository)) {
      assertThat(service.originalInput("owner", id).abstractQuality40()).isTrue();
      assertThat(service.get("owner", id).nodes().getFirst().quality40()).isTrue();
    }
  }

  @Test
  void failedPublicationRollsBackTheMutation() {
    var repository = new Repository();
    try (var service = service(repository)) {
      var original = service.create("owner", request("rollback"));
      repository.fail = true;
      assertThatThrownBy(
              () ->
                  service.control(
                      "owner",
                      original.id(),
                      new AutomaticSearchService.Control("cancel", 1, 1, "CANCEL")))
          .isInstanceOf(IllegalStateException.class);
      repository.fail = false;
      assertThat(service.get("owner", original.id())).isEqualTo(original);
    }
  }
}
