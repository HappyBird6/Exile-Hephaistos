package com.poe2craft.craftingsupport.testroutes;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public final class RouteFilmComparison {
  private RouteFilmComparison() {}

  /**
   * Compare full route records and frame values independently of state indexes and route ordering.
   */
  public static Map<JsonNode, Integer> films(JsonNode view) {
    return films(view, false);
  }

  /**
   * Equal-scoring fracture policies may select different suffix recipes. Compare their decisions,
   * outcomes and scores, and continue comparing ordinary routes in full.
   */
  public static Map<JsonNode, Integer> recommendations(JsonNode view) {
    return films(view, true);
  }

  private static Map<JsonNode, Integer> films(JsonNode view, boolean compareDecisions) {
    var states = new ArrayList<ObjectNode>();
    for (var input : view.required("states")) {
      ObjectNode state = input.deepCopy();
      var conditions = state.withArray("conditions");
      var sorted = conditions.valueStream().map(JsonNode::asText).sorted().toList();
      conditions.removeAll();
      sorted.forEach(conditions::add);
      states.add(state);
    }
    var films = new HashMap<JsonNode, Integer>();
    for (var route : view.required("routes")) {
      ObjectNode film = route.deepCopy();
      var frames = film.putArray("frames");
      for (var index : film.remove("stateIndices")) frames.add(states.get(index.intValue()));
      if (compareDecisions && film.hasNonNull("fractureStrategy")) {
        int decision = film.required("fractureStrategy").required("stepIndex").asInt();
        var steps = film.withArray("steps");
        while (steps.size() > decision + 1) steps.remove(steps.size() - 1);
        while (frames.size() > decision + 1) frames.remove(frames.size() - 1);
      }
      films.merge(film, 1, Integer::sum);
    }
    return films;
  }
}
