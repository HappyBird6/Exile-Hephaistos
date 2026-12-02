package com.poe2craft.craftingsupport.goal.api;

import com.poe2craft.craftingsupport.testroutes.application.RecipeRoutePlanner.Route;
import com.poe2craft.craftingsupport.testroutes.application.TestRouteService.View;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** 처리 중인 탐색의 결과를 등록하고 같은 요청의 읽기 위치부터 복사한다. */
final class RouteProgress {
  /** 최종 응답 또는 예외로 종료하면 해당 요청의 기록을 제거한다. */
  private final ConcurrentMap<String, List<Route>> active = new ConcurrentHashMap<>();

  /** 손님은 요청별 임의 토큰으로 구분하고 회원은 로그인 세션까지 일치해야 한다. */
  private static String key(HttpServletRequest request, UUID token) {
    var session = request.getSession(false);
    return (session == null ? "" : session.getId()) + "/" + token;
  }

  /** 계산을 한 번 실행하고 수집된 완주 기록은 종료 시 해제한다. */
  View collect(HttpServletRequest request, UUID token, Function<Consumer<Route>, View> search) {
    String id = key(request, token);
    var batch = Collections.synchronizedList(new ArrayList<Route>());
    if (active.putIfAbsent(id, batch) != null) throw new MalformedPayload();
    try {
      return search.apply(batch::add);
    } finally {
      active.remove(id, batch);
    }
  }

  /** 같은 작업에서 아직 읽지 않은 결과만 요청 순서로 반환한다. */
  List<Route> read(HttpServletRequest request, UUID token, int offset) {
    if (offset < 0) throw new MalformedPayload();
    var batch = active.get(key(request, token));
    if (batch == null) return List.of();
    synchronized (batch) {
      return List.copyOf(batch.subList(Math.min(offset, batch.size()), batch.size()));
    }
  }
}
