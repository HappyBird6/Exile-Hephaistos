package com.poe2craft.craftingsupport.goal.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.craftingsupport.goal.api.dto.GradeRouteRequest;
import com.poe2craft.craftingsupport.goal.api.dto.TestRouteRequest;
import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService;
import com.poe2craft.shared.item.ItemStateWireDefaults;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

/** 테스트 탭의 아이템·목표 요청을 기존 필터 형식으로 읽고 규칙 기반 결과를 반환한다. */
@RestController
@RequestMapping("/api/v1/crafting/support/goal-filters/test-routes")
public final class TestRouteController {
  /** 요청이 처리되는 동안 공개된 경로만 보관하는 조회 목록이다. */
  private final RouteProgress progress = new RouteProgress();

  private final TestRouteService routes;
  private final GoalRequestReader reader;

  /** routes는 테스트 전용 계산 서비스이고 reader는 수치·필드 타입을 검사한다. */
  public TestRouteController(TestRouteService routes, ObjectMapper json) {
    this.routes = routes;
    reader = new GoalRequestReader(json);
  }

  /** 새 작업을 저장하지 않고 현재 요청의 시작 아이템에서 검증한 경로와 옵션 번호표를 반환한다. */
  @PostMapping(consumes = "application/json")
  public TestRouteService.View calculate(
      @RequestBody JsonNode body,
      @RequestHeader(value = "X-Route-Progress", required = false) UUID token,
      HttpServletRequest request) {
    ItemStateWireDefaults.normalizeOwned(body);
    var input = reader.decode(body, TestRouteRequest.class);
    var catalyst = reader.qualityCatalyst(input.qualityCatalyst());
    if (token == null)
      return routes.calculate(input.item(), input.goal(), null, List.of(), catalyst);
    return progress.collect(
        request,
        token,
        sink -> routes.calculate(input.item(), input.goal(), null, List.of(), catalyst, sink));
  }

  /** 클라이언트가 마지막으로 수신한 위치 이후의 완주 기록만 조회한다. */
  @GetMapping("/progress")
  public List<Route> progress(
      @RequestHeader("X-Route-Progress") UUID token,
      @RequestParam(defaultValue = "0") int offset,
      HttpServletRequest request) {
    return progress.read(request, token, offset);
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
    return routes.calculate(
        input.item(),
        input.goal(),
        input.cardIndex(),
        input.steps().stream().map(GradeRouteRequest.GradeStep::step).toList(),
        reader.qualityCatalyst(input.qualityCatalyst()));
  }
}
