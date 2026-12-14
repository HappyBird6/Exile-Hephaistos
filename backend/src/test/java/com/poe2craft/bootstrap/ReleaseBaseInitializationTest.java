package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

/** 현행 베이스와 저장 기록용 베이스 모두 실제 작업대 초기 상태의 ID, 레벨, 옵션 연결을 검증한다. */
class ReleaseBaseInitializationTest {
  @Test
  void everyRegisteredBaseInitializesWithItsOwnMetadataAndModifiers() throws Exception {
    var config = new CatalogConfiguration();
    var catalog = config.itemCatalog(config.workbenchDefinitions());
    var service =
        config.workbenchService(
            catalog, config.workbenchSimulator(catalog, config.craftingEngine(catalog)));
    var mapper = new ObjectMapper();
    var tops = mapper.readTree(getClass().getResourceAsStream("/catalog/top-bases.json"));
    var legacy =
        mapper
            .readTree(getClass().getResourceAsStream("/catalog/base-policies.json"))
            .required("legacy");
    var ids = new HashSet<String>();
    for (var source : java.util.List.of(tops, legacy)) {
      for (var entry : source.properties()) {
        var key = entry.getKey();
        var id = entry.getValue().required("id").asText();
        assertThat(ids.add(id)).as(key).isTrue();
        var initial = service.initial(key, 82);
        assertThat(initial.state().baseItemId()).as(key).isEqualTo(id);
        assertThat(initial.baseRules().id()).as(key).isEqualTo(id);
        assertThat(initial.state().itemLevel()).as(key).isEqualTo(82);
        assertThat(initial.modifiers().keySet()).as(key).containsAll(initial.state().modifierIds());
      }
    }
    assertThat(ids).hasSize(805);
  }
}
