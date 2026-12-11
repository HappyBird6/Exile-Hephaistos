package com.poe2craft.workbench.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.crafting.application.CraftingOperations;
import com.poe2craft.shared.crafting.domain.AbyssCraftingPlan;
import com.poe2craft.shared.crafting.domain.AbyssCurrencyExecutor;
import com.poe2craft.shared.crafting.domain.CraftingItemState;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.item.CatalogReleaseAvailability;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.workbench.application.WorkbenchStateReader;
import com.poe2craft.workbench.repeat.ChaosRepeatSubmission;
import com.poe2craft.workbench.repeat.RepeatRejected;
import com.poe2craft.workbench.repeat.RepeatRequestStore;
import java.security.SecureRandom;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** C카오스의 반복 목표, 조건부 교체 미리보기와 중복 방지 적용을 제공한다. */
@RestController
@RequestMapping("/api/v1/crafting/workbench/custom-chaos")
public final class CustomChaosController {
  private final CraftingOperations crafting;
  private final WorkbenchStateReader reader;
  private final RepeatRequestStore requests;
  private final ObjectMapper json;
  private final SecureRandom random = new SecureRandom();

  /** 공통 아이템 계약, 확률 엔진 및 요청별 영수증 저장소를 연결한다. */
  public CustomChaosController(
      CraftingOperations crafting, ObjectMapper json, RepeatRequestStore requests) {
    this.crafting = crafting;
    this.reader = new WorkbenchStateReader(crafting, json);
    this.requests = requests;
    this.json = json;
  }

  /** 상태와 화폐·징조를 전달한다. 적용 시 requestId, slotId, modifierId가 필요하다. */
  public record Request(
      JsonNode state,
      JsonNode abyss,
      WorkbenchCurrency action,
      Set<String> activeOmens,
      String requestId,
      String slotId,
      String modifierId) {}

  /** 하나의 제거 분기에서 가능한 새 옵션과 그 조건부 확률이다. */
  public record Addition(String modifierId, double probability) {}

  /** 슬롯 ID로 제거 결과를 선택한다. 미공개 슬롯의 modifierId는 null이다. */
  public record Removal(
      String slotId,
      String modifierId,
      String side,
      double probability,
      List<Addition> additions) {}

  /** 후보와 두 ID를 지정한 경우 교체 확률을 반환한다. 0은 불일치, null은 계산할 분포나 선택이 없음을 뜻한다. */
  public record Preview(
      String status,
      String reason,
      List<String> repeatTargets,
      List<Removal> removals,
      Double probability) {}

  /** 일반 영수증과 훼손 상태 및 선택한 교체의 자연 확률을 반환한다. */
  public record Applied(
      com.poe2craft.shared.crafting.domain.WorkbenchSimulator.Result result,
      com.poe2craft.shared.crafting.domain.AbyssCraftingState abyss,
      String removedModifierId,
      String removedSlotId,
      String modifierId,
      double probability) {}

  /** 해석이 끝난 공통 상태, 후보 계획과 실행기를 한 번 초기화한다. */
  private record Prepared(
      CraftingItemState current,
      AbyssCurrencyExecutor executor,
      AbyssCraftingPlan plan,
      boolean probabilityPending,
      List<String> repeatTargets,
      Set<String> activeOmens) {}

  /** 준비된 카탈로그에서 해당 등급의 후보와 제거 확률을 확인한다. */
  @PostMapping("/choices")
  public Preview choices(@RequestBody Request request) {
    var prepared = prepare(request);
    var plan = prepared.plan();
    if (!plan.available())
      return new Preview(
          prepared.probabilityPending() ? "UNCONFIRMED" : "UNAVAILABLE",
          plan.reason(),
          prepared.repeatTargets(),
          List.of(),
          null);
    Double probability = null;
    if (request.slotId() != null && request.modifierId() != null)
      probability =
          plan.branches().stream()
              .filter(b -> b.removedSlotId().equals(request.slotId()))
              .mapToDouble(
                  b ->
                      b.removalProbability()
                          * AbyssCurrencyExecutor.chaosAdditionProbability(b, request.modifierId()))
              .findFirst()
              .orElse(0);
    return new Preview(
        "READY",
        "",
        prepared.repeatTargets(),
        plan.branches().stream()
            .map(
                branch -> {
                  var slot =
                      prepared.current().slots().slots().stream()
                          .filter(s -> s.id().equals(branch.removedSlotId()))
                          .findFirst()
                          .orElseThrow();
                  double weight = branch.candidates().stream().mapToLong(d -> d.weight()).sum();
                  return new Removal(
                      slot.id(),
                      slot.modifier() == null ? null : slot.modifier().modifierId(),
                      slot.side().name(),
                      branch.removalProbability(),
                      branch.candidates().stream()
                          .filter(d -> d.weight() > 0)
                          .map(d -> new Addition(d.id(), d.weight() / weight))
                          .toList());
                })
            .toList(),
        probability);
  }

  /** 입력이 동일한 요청은 이미 작성한 영수증을 돌려주며 화폐를 두 번 실행하지 않는다. */
  @PostMapping("/apply")
  public ResponseEntity<JsonNode> apply(@RequestBody Request request) throws java.io.IOException {
    if (request.requestId() == null
        || !UUID.fromString(request.requestId()).toString().equals(request.requestId()))
      throw new IllegalArgumentException("Invalid Chaos request ID");
    var digest =
        ChaosRepeatSubmission.sha256(json.writeValueAsBytes(List.of("custom-chaos", request)));
    try {
      var reply =
          requests.execute(
              request.requestId(),
              digest,
              cancelled -> {
                if (cancelled.getAsBoolean())
                  throw new RepeatRejected(
                      409, "CUSTOM_CHAOS_CANCELLED", "The operation was cancelled.");
                try {
                  return json.valueToTree(execute(request));
                } catch (IllegalArgumentException unavailable) {
                  throw new RepeatRejected(
                      422, "CUSTOM_CHAOS_UNAVAILABLE", "This replacement is unavailable.");
                }
              });
      if (reply.has("rejectedStatus"))
        return ResponseEntity.status(reply.path("rejectedStatus").asInt()).body(reply);
      return ResponseEntity.ok(reply);
    } catch (RepeatRejected rejected) {
      return ResponseEntity.status(rejected.status())
          .body(json.createObjectNode().put("code", rejected.code()));
    }
  }

  /** 확정 시 후보를 다시 검사하고 선택한 분기·티어만 실행한다. */
  private Applied execute(Request request) {
    var prepared = prepare(request);
    var branch =
        prepared.plan().branches().stream()
            .filter(b -> Objects.equals(b.removedSlotId(), request.slotId()))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Choose an eligible removal"));
    var additionProbability =
        AbyssCurrencyExecutor.chaosAdditionProbability(branch, request.modifierId());
    if (additionProbability <= 0) throw new IllegalArgumentException("Choose an eligible addition");
    var slots = prepared.current().slots();
    var removed =
        slots.slots().stream()
            .filter(s -> s.id().equals(request.slotId()))
            .findFirst()
            .orElseThrow();
    var result =
        prepared
            .executor()
            .applyChosenChaos(
                slots,
                request.action(),
                prepared.activeOmens(),
                branch,
                request.modifierId(),
                random);
    return new Applied(
        result.receipt(),
        request.abyss() != null && !request.abyss().isNull()
                || !prepared.current().item().desecrated().isEmpty()
            ? result.outcome().state()
            : null,
        removed.modifier() == null ? null : removed.modifier().modifierId(),
        removed.id(),
        request.modifierId(),
        branch.removalProbability() * additionProbability);
  }

  /** 기존 아이템·카탈로그 검증을 사용하고 1.0 추첨 미확정을 일반 적용 불가와 구별한다. */
  private Prepared prepare(Request request) {
    if (request.action() == null
        || !Set.of(
                WorkbenchCurrency.CHAOS,
                WorkbenchCurrency.GREATER_CHAOS,
                WorkbenchCurrency.PERFECT_CHAOS)
            .contains(request.action())) throw new IllegalArgumentException("Expected a Chaos Orb");
    ItemState item = reader.concreteState(request.state(), true);
    var catalog = crafting.abyssCatalog(item);
    var current =
        CraftingItemState.resolve(item, reader.optionalAbyssState(request.abyss()), catalog);
    var simulator = crafting.simulator(item);
    var executor = new AbyssCurrencyExecutor(catalog, simulator);
    var active =
        request.activeOmens() == null ? Set.<String>of() : Set.copyOf(request.activeOmens());
    var repeatTargets = simulator.chaosRepeatTargets(item, request.action());
    var pending =
        CatalogReleaseAvailability.materialProbabilityPending(
            item.baseItemId(), request.action().name());
    return new Prepared(
        current,
        executor,
        pending
            ? AbyssCraftingPlan.blocked("PROBABILITY_UNCONFIRMED")
            : executor.chaosChoices(current.slots(), request.action(), active),
        pending,
        repeatTargets,
        active);
  }
}
