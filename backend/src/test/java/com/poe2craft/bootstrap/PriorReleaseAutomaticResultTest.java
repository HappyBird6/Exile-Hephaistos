package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poe2craft.craftingsupport.search.application.AutomaticSearchService;
import com.poe2craft.craftingsupport.search.application.MethodSearchService;
import com.poe2craft.craftingsupport.search.infrastructure.AutomaticCurrencyPolicyLoader;
import com.poe2craft.craftingsupport.search.infrastructure.BundledSearchRuntimeFactory;
import com.poe2craft.craftingsupport.search.infrastructure.LocalAutomaticJobRepository;
import com.poe2craft.shared.ruleset.RulesetManifestLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 직전 배포본에서 실제 계산한 저장 결과를 1.0에서 다시 계산하지 않고 읽는다. */
class PriorReleaseAutomaticResultTest {
  @TempDir Path directory;
  private final ObjectMapper json = new ObjectMapper();

  @ParameterizedTest
  @ValueSource(strings = {"798d", "ec73"})
  void readsOriginalResultsWithoutResumingOrChangingTheSavedFile(String revision) throws Exception {
    byte[] bytes = fixture("automatic-" + revision);
    var saved = json.readTree(bytes);
    var expected = json.readTree(fixture("view-" + revision));
    String id = saved.required("id").asText();
    var repository = new LocalAutomaticJobRepository(directory);
    repository.save(id, bytes);
    var clock =
        Clock.fixed(Instant.ofEpochMilli(saved.required("expires").asLong() - 1), ZoneOffset.UTC);

    var config = new CatalogConfiguration();
    var solar = config.itemCatalog(config.workbenchDefinitions());
    var workbench =
        config.workbenchService(
            solar, config.workbenchSimulator(solar, config.craftingEngine(solar)));
    var goals = new CraftingSupportConfiguration().goalFilterService(workbench);
    var policy = AutomaticCurrencyPolicyLoader.load();
    try (var legacy =
        new MethodSearchService(
            workbench.reviewedCatalogs(), goals, RulesetManifestLoader.load().identity(), json)) {
      var factory = new BundledSearchRuntimeFactory(workbench, goals, legacy, json, policy);
      try (var service =
          new AutomaticSearchService(
              json, repository, policy, factory::create, clock, factory::historical)) {
        var view = service.get("prior-release-test", id);
        assertThat(view.reason()).isEqualTo("LEGACY_READ_ONLY");
        assertThat(view.complete()).isTrue();
        assertThat(view.canResume()).isFalse();
        assertThat(view.operations())
            .isPositive()
            .isEqualTo(expected.required("operations").asLong());
        var output = json.readTree(json.writeValueAsBytes(view));
        assertThat(output.required("nodes")).isEqualTo(expected.required("nodes"));
        assertThat(output.required("methods")).isEqualTo(expected.required("methods"));
        assertThatThrownBy(
                () ->
                    service.control(
                        "prior-release-test",
                        id,
                        new AutomaticSearchService.Control(
                            "try-resume", view.revision(), view.generation(), "RESUME")))
            .hasMessage("RECALCULATION_REQUIRED");
        assertThatThrownBy(() -> service.get("different-owner", id)).hasMessage("JOB_NOT_FOUND");
      }
    }
    assertThat(Files.readAllBytes(directory.resolve(id + ".json"))).containsExactly(bytes);
  }

  /** 압축만 푼다. 저장 JSON의 시각, 정책 또는 그래프를 테스트에서 수정하지 않는다. */
  private byte[] fixture(String name) throws Exception {
    try (var input =
        new GZIPInputStream(
            getClass().getResourceAsStream("/release-history/" + name + ".json.gz"))) {
      return input.readAllBytes();
    }
  }
}
