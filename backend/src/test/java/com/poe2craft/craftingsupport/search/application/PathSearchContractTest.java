package com.poe2craft.craftingsupport.search.application;

import static com.poe2craft.craftingsupport.search.application.PathSearchProtocol.*;
import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import com.poe2craft.craftingsupport.search.api.PathSearchErrors;
import com.poe2craft.craftingsupport.search.domain.RenewalFirstHit;
import com.poe2craft.shared.probability.Fraction;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * 경로·탐색·Contract 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code sharedWireFixturesRoundTripAndExactOracleAreConsumed()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
class PathSearchContractTest {
  @Test
  void sharedWireFixturesRoundTripAndExactOracleAreConsumed() throws Exception {
    var builder = org.springframework.http.converter.json.Jackson2ObjectMapperBuilder.json();
    new com.poe2craft.bootstrap.CatalogConfiguration().itemStateJson().customize(builder);
    ObjectMapper json = builder.build();
    json.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    var fixture =
        json.readTree(
            Path.of("../docs/contracts/crafting-paths-v1/synthetic-fixtures.json").toFile());
    var types =
        Map.of(
            "createRequest",
            Create.class,
            "jobSnapshot",
            Snapshot.class,
            "graphPage",
            GraphPage.class,
            "mutationRequest",
            Mutation.class,
            "recoveryRequest",
            Recover.class,
            "problem",
            PathSearchErrors.Problem.class);
    var roundTrips = json.createArrayNode();
    for (var example : fixture.get("examples")) {
      if (example.has("expectedInvalid")) continue;
      var type = types.get(example.get("definition").asText());
      assertThat(type).isNotNull();
      var output =
          json.readTree(json.writeValueAsBytes(json.treeToValue(example.get("value"), type)));
      assertThat(output).isEqualTo(example.get("value"));
      if (type == Create.class) {
        var legacyInput = example.get("value").deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) legacyInput.at("/start/item"))
            .remove("desecrated");
        var legacy = json.treeToValue(legacyInput, Create.class);
        assertThat(legacy.start().item().desecrated()).isEmpty();
        assertThat(json.readTree(json.writeValueAsBytes(legacy))).isEqualTo(output);
      }
      roundTrips.add(example.deepCopy());
    }
    for (var point : fixture.path("oracle").path("observations")) {
      long n = Long.parseLong(point.get("attempts").asText());
      var result = RenewalFirstHit.at(Fraction.of(1, 2), Fraction.ZERO, 1, false, false, n, 65536);
      assertThat(Probability.of(result.hit()))
          .isEqualTo(json.treeToValue(point.get("lower"), Probability.class));
    }
    var ranked =
        fixture.get("examples").findValues("value").stream()
            .filter(v -> v.has("rankings") && v.path("recommendations").size() > 1)
            .toList();
    assertThat(ranked).isNotEmpty();
    for (var value : ranked) {
      var snapshot = json.treeToValue(value, Snapshot.class);
      var rankings =
          PathSearchCalculation.rankings(
              snapshot.recommendations(),
              snapshot.rankings().stream().map(Ranking::attempts).toList());
      for (int i = 0; i < rankings.size(); i++)
        assertThat(rankings.get(i).entries()).isEqualTo(snapshot.rankings().get(i).entries());
    }
    Files.createDirectories(Path.of("build/path-search"));
    json.writeValue(Path.of("build/path-search/fixture-roundtrips.json").toFile(), roundTrips);
  }
}
