package com.poe2craft.craftingsupport.goal.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.craftingsupport.goal.api.dto.GradeRouteRequest;
import com.poe2craft.craftingsupport.goal.api.dto.TestRouteRequest;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Step;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.item.ItemStateWireDefaults;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.web.bind.annotation.*;

/** 테스트 탭의 아이템·목표 요청을 기존 필터 형식으로 읽고 규칙 기반 결과를 반환한다. */
@RestController
@RequestMapping("/api/v1/crafting/support/goal-filters/routes")
public final class TestRouteController {
  private final TestRouteService routes;
  private final GoalRequestReader reader;

  /** routes는 테스트 전용 계산 서비스이고 reader는 수치·필드 타입을 검사한다. */
  public TestRouteController(TestRouteService routes, ObjectMapper json) {
    this.routes = routes;
    reader = new GoalRequestReader(json);
  }

  /** 새 작업을 저장하지 않고 현재 요청의 시작 아이템에서 검증한 경로와 옵션 번호표를 반환한다. */
  @PostMapping(consumes = "application/json")
  public TestRouteService.View calculate(@RequestBody JsonNode body) {
    ItemStateWireDefaults.normalizeOwned(body);
    var input = reader.decode(body, TestRouteRequest.class);
    return routes.calculate(
        input.item(),
        input.goal(),
        null,
        List.of(),
        reader.qualityCatalyst(input.qualityCatalyst()),
        input.fractureModifierId());
  }

  /** 기본 경로 전체를 재탐색하지 않고 요청한 단계와 등급의 조합만 작업대 규칙으로 검증한다. */
  @PostMapping(path = "/grade", consumes = "application/json")
  public TestRouteService.View grade(@RequestBody JsonNode body) {
    ItemStateWireDefaults.normalizeOwned(body);
    var input = reader.decode(body, GradeRouteRequest.class);
    if (input.item() == null
        || input.goal() == null
        || input.cardIndex() == null
        || input.cardIndex() < 0
        || input.steps() == null
        || input.steps().stream().anyMatch(Objects::isNull)
        // 생략된 관측은 false다. 명시적인 null이 Jackson의 primitive 기본값으로 재생되지 않게 한다.
        || body.path("steps").findValues("consumedDesecratedSlot").stream()
            .anyMatch(JsonNode::isNull)) throw new MalformedPayload();
    var steps = input.steps().stream().map(GradeRouteRequest.GradeStep::step).toList();
    var finish = input.exaltFinishFrom();
    if (finish != null && !validExaltFinish(steps, finish)) throw new MalformedPayload();
    return routes.calculate(
        input.item(),
        input.goal(),
        input.cardIndex(),
        steps,
        reader.qualityCatalyst(input.qualityCatalyst()),
        null,
        finish);
  }

  /** 엑잘 마무리에는 엑잘 배열과 선택적으로 마지막 수치 보정 한 단계가 있다. */
  private static boolean validExaltFinish(List<Step> steps, int from) {
    if (from < 0 || from >= steps.size()) return false;
    int end = steps.size();
    var last = steps.getLast();
    if (last.action().equals("DIVINE")) {
      if (!last.omens().isEmpty() || !last.acquired().isEmpty() || !last.lost().isEmpty())
        return false;
      end--;
    }
    return from < end
        && steps.subList(from, end).stream().allMatch(TestRouteController::validExaltDraw);
  }

  private static boolean validExaltDraw(Step step) {
    var omens =
        Set.of(
            WorkbenchOmen.GREATER_EXALTATION.id(),
            WorkbenchOmen.SINISTRAL_EXALTATION.id(),
            WorkbenchOmen.DEXTRAL_EXALTATION.id());
    return Set.of("EXALTED", "GREATER_EXALTED", "PERFECT_EXALTED").contains(step.action())
        && step.lost().isEmpty()
        && !step.acquired().isEmpty()
        && step.omens().size() <= 1
        && omens.containsAll(step.omens());
  }
}
