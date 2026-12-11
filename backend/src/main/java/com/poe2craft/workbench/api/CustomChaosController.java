package com.poe2craft.workbench.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.shared.crafting.application.CraftingOperations;
import com.poe2craft.workbench.application.CustomChaosService;
import com.poe2craft.workbench.repeat.RepeatRequestStore;
import java.io.IOException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** C카오스의 후보 조회와 단일 교체 HTTP 요청을 서비스에 전달한다. */
@RestController
@RequestMapping("/api/v1/crafting/workbench/custom-chaos")
public final class CustomChaosController {
  private final CustomChaosService service;

  /** 카탈로그와 중복 요청 저장소를 사용하는 C카오스 서비스를 구성한다. */
  public CustomChaosController(
      CraftingOperations crafting, ObjectMapper json, RepeatRequestStore requests) {
    service = new CustomChaosService(crafting, json, requests);
  }

  /** 반복 목표 후보와 제거 이후의 확률 분포를 응답한다. */
  @PostMapping("/choices")
  public CustomChaosService.Preview choices(@RequestBody CustomChaosService.Request request) {
    return service.choices(request);
  }

  /** 이미 완료된 요청의 영수증을 포함해 선택 교체의 처리 결과를 응답한다. */
  @PostMapping("/apply")
  public ResponseEntity<JsonNode> apply(@RequestBody CustomChaosService.Request request)
      throws IOException {
    var result = service.apply(request);
    return ResponseEntity.status(result.status()).body(result.body());
  }
}
