package com.poe2craft.craftingsupport.goal.api;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** 실행 중인 요청의 조회 범위와 종료 뒤 자원 정리를 검증한다. */
class RouteProgressTest {
  /** 누적된 기록의 위치, 세션 격리, 오류 발생 뒤의 정리를 함께 확인한다. */
  @Test
  void readsOnlyOwnedBatchAndReleasesOnFailure() {
    var progress = new RouteProgress();
    var token = UUID.randomUUID();
    var owner = new MockHttpServletRequest();
    owner.getSession();
    var other = new MockHttpServletRequest();
    var route = new Route(0, List.of(), List.of(), 1.0, List.of());
    assertThatThrownBy(
            () ->
                progress.collect(
                    owner,
                    token,
                    sink -> {
                      sink.accept(route);
                      sink.accept(route);
                      assertThat(progress.read(owner, token, 0)).containsExactly(route, route);
                      assertThat(progress.read(owner, token, 1)).containsExactly(route);
                      assertThat(progress.read(other, token, 0)).isEmpty();
                      assertThat(progress.read(owner, UUID.randomUUID(), 0)).isEmpty();
                      throw new IllegalStateException("stopped");
                    }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(progress.read(owner, token, 0)).isEmpty();
  }
}
