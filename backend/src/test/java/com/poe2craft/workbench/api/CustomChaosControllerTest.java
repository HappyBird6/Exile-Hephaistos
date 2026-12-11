package com.poe2craft.workbench.api;

import static com.poe2craft.workbench.repeat.RepeatTestWorkbench.*;
import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.poe2craft.shared.crafting.domain.AbyssCraftingState;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.workbench.application.CustomChaosService;
import com.poe2craft.workbench.repeat.RepeatRequestStore;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** 공유 작업대의 제거·추가 분포와 선택형 요청 영수증을 대조한다. */
class CustomChaosControllerTest {
  /** 네 후보의 1/4 제거 확률과 정확한 조건부 가중치 및 중복 영수증을 확인한다. */
  @Test
  void weightsAndReceiptsMatchAnOrdinaryFourModifierChaos() throws Exception {
    var state = ringedRare();
    var controller = controller();
    var preview = controller.choices(request(state, null, Set.of(), null, null, null));
    assertThat(preview.status()).isEqualTo("READY");
    assertThat(preview.removals())
        .hasSize(4)
        .allSatisfy(r -> assertThat(r.probability()).isEqualTo(0.25));
    var branch = preview.removals().getFirst();
    assertThat(
            controller
                .choices(request(state, null, Set.of(), null, branch.slotId(), "not-in-this-pool"))
                .probability())
        .isZero();
    var replacement =
        branch.additions().stream()
            .filter(a -> a.modifierId().equals(branch.modifierId()))
            .findFirst()
            .orElseThrow();
    // 일반 단일 카오스가 이 제거·추가 쌍을 뽑았을 때의 자연 확률을 읽는다.
    var ordinary =
        WORKBENCH.apply(
            state,
            WorkbenchCurrency.CHAOS,
            Set.of(),
            new Random() {
              private boolean additionDrawn;

              @Override
              public int nextInt(int bound) {
                return 0;
              }

              @Override
              public long nextLong(long bound) {
                if (additionDrawn) return super.nextLong(bound);
                additionDrawn = true;
                var simulator = WORKBENCH.simulator(state);
                var slots = AbyssCraftingState.from(state, WORKBENCH.abyssCatalog(state));
                var remaining = slots.remove(branch.slotId(), null, WORKBENCH.abyssCatalog(state));
                long position = 0;
                for (var d : simulator.pool(remaining.knownItem(), WorkbenchCurrency.CHAOS, null)) {
                  if (d.id().equals(replacement.modifierId())) return position;
                  position += d.weight();
                }
                throw new AssertionError(
                    "Re-added family absent after its original member is removed");
              }
            });
    assertThat(ordinary.events()).hasSize(2);
    assertThat(ordinary.events().get(0).modifierId()).isEqualTo(branch.modifierId());
    assertThat(ordinary.events().get(1).modifierId()).isEqualTo(replacement.modifierId());
    assertThat(ordinary.events().get(1).selectionProbability())
        .isEqualTo(replacement.probability());
    var request =
        request(
            state,
            null,
            Set.of(),
            UUID.randomUUID().toString(),
            branch.slotId(),
            replacement.modifierId());
    var applied = controller.apply(request);
    assertThat(applied.getStatusCode().value()).isEqualTo(200);
    assertThat(applied.getBody().path("probability").asDouble())
        .isEqualTo(0.25 * replacement.probability());
    assertThat(controller.apply(request).getBody()).isEqualTo(applied.getBody());
    assertThat(applied.getBody().path("result").path("state").path("explicits")).hasSize(4);
    assertThat(
            controller
                .apply(
                    request(
                        state,
                        null,
                        Set.of(),
                        request.requestId(),
                        branch.slotId(),
                        branch.additions().stream()
                            .filter(a -> !a.modifierId().equals(replacement.modifierId()))
                            .findFirst()
                            .orElseThrow()
                            .modifierId()))
                .getStatusCode()
                .value())
        .isEqualTo(409);
  }

  /** 방향과 절사 징조 및 분열이 실제 제거 후보와 동일하게 반영되는지 확인한다. */
  @Test
  void removalEligibilityTracksFracturesAndDirectionAndLowestLevel() {
    var root = ringedRare();
    var state =
        WORKBENCH
            .apply(
                WORKBENCH.apply(root, WorkbenchCurrency.EXALTED, Set.of(), new Random(2)).state(),
                WorkbenchCurrency.FRACTURING,
                Set.of(),
                new Random(3))
            .state();
    var catalog = WORKBENCH.abyssCatalog(state);
    var controller = controller();
    for (var active :
        List.of(
            Set.<String>of(),
            Set.of(WorkbenchOmen.WHITTLING.id()),
            Set.of(WorkbenchOmen.SINISTRAL_ERASURE.id()),
            Set.of(WorkbenchOmen.DEXTRAL_ERASURE.id()))) {
      var oracle =
          WORKBENCH
              .simulator(state)
              .chaosRemovalCandidates(
                  state,
                  WorkbenchCurrency.CHAOS,
                  active.stream()
                      .map(WorkbenchOmen::fromId)
                      .collect(java.util.stream.Collectors.toSet()));
      var preview = controller.choices(request(state, null, active, null, null, null));
      assertThat(preview.removals())
          .map(CustomChaosService.Removal::modifierId)
          .containsExactlyInAnyOrderElementsOf(
              oracle.stream().map(ModifierInstance::modifierId).toList());
      assertThat(preview.removals())
          .allSatisfy(branch -> assertThat(branch.probability()).isEqualTo(1.0 / oracle.size()));
    }
    var one = root.explicits().getFirst();
    var single =
        new ItemState(
            root.snapshotId(),
            root.baseItemId(),
            root.itemLevel(),
            root.rarity(),
            root.implicits(),
            List.of(one),
            root.conditions());
    var preview = controller.choices(request(single, null, Set.of(), null, null, null));
    assertThat(preview.removals())
        .singleElement()
        .satisfies(r -> assertThat(r.probability()).isOne());
    assertThat(catalog.find(one.modifierId()).orElseThrow().layer())
        .isEqualTo(ModifierDefinition.Layer.EXPLICIT);
  }

  /** 미공개 훼손 슬롯을 실제 후보로 사용해도 다른 슬롯과 활성 징조는 영수증에 보존된다. */
  @Test
  void hiddenRemovalUsesItsOwnBranchAndKeepsOtherSlots() throws Exception {
    var source = ringedHidden();
    var item = source.storedItem();
    var omitted =
        source.slots().stream().filter(s -> s.modifier() == null).findFirst().orElseThrow();
    var omens = Set.of(WorkbenchOmen.WHITTLING.id());
    var controller = controller();
    var preview = controller.choices(request(item, source, omens, null, null, null));
    var branch =
        preview.removals().stream()
            .filter(b -> b.slotId().equals(omitted.id()))
            .findFirst()
            .orElseThrow();
    assertThat(branch.modifierId()).isNull();
    var addition = branch.additions().getFirst();
    var result =
        controller.apply(
            request(
                item,
                source,
                omens,
                UUID.randomUUID().toString(),
                omitted.id(),
                addition.modifierId()));
    assertThat(result.getStatusCode().value()).isEqualTo(200);
    var saved = JSON.treeToValue(result.getBody().path("abyss"), AbyssCraftingState.class);
    assertThat(saved.slots())
        .containsAll(source.slots().stream().filter(s -> !s.id().equals(omitted.id())).toList());
    assertThat(
            saved.slots().stream()
                .filter(s -> s.id().equals(omitted.id()))
                .findFirst()
                .orElseThrow()
                .modifier()
                .modifierId())
        .isEqualTo(addition.modifierId());
    assertThat(result.getBody().path("probability").asDouble())
        .isEqualTo(branch.probability() * addition.probability());
  }

  /** 작업대의 동일한 HTTP 입력 객체를 구성한다. */
  private CustomChaosService.Request request(
      ItemState item,
      AbyssCraftingState abyss,
      Set<String> omens,
      String id,
      String slot,
      String modifier) {
    return new CustomChaosService.Request(
        JSON.valueToTree(item),
        JSON.valueToTree(abyss),
        WorkbenchCurrency.CHAOS,
        omens,
        id,
        slot,
        modifier);
  }

  /** 테스트마다 독립된 한 번 실행 영수증 저장소를 둔다. */
  private CustomChaosController controller() {
    var receipts = new HashMap<String, JsonNode>();
    var digests = new HashMap<String, String>();
    return new CustomChaosController(
        WORKBENCH,
        JSON,
        new RepeatRequestStore() {
          @Override
          public JsonNode execute(
              String id, String digest, Function<BooleanSupplier, JsonNode> operation) {
            if (!digests.containsKey(id)) digests.put(id, digest);
            if (!digests.get(id).equals(digest))
              throw new com.poe2craft.workbench.repeat.RepeatRejected(
                  409, "CONFLICT", "Request ID conflict");
            return receipts.computeIfAbsent(id, key -> operation.apply(() -> false));
          }

          @Override
          public void cancel(String id) {}
        });
  }
}
