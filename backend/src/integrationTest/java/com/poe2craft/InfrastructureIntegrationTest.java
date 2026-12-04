package com.poe2craft;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.poe2craft.craftingsupport.recommendation.application.AdditionPoolCache;
import com.poe2craft.craftingsupport.recommendation.application.AdditionPoolStore;
import com.poe2craft.shared.crafting.domain.StateBucket;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.SolarAmulet;
import java.io.IOException;
import java.util.ArrayList;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Infrastructure·통합 동작을 고정 입력·기대 결과로 검증한다. 각 테스트가 공유하는 준비 값과 시나리오는 아래와 같다.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code POSTGRES}: POSTGRES ({@code PostgreSQLContainer<?>}).
 *   <li>{@code REDIS}: Redis ({@code GenericContainer<?>}).
 *   <li>{@code flyway}: flyway ({@code Flyway}).
 *   <li>{@code dsl}: dsl ({@code DSLContext}).
 *   <li>{@code redis}: Redis ({@code StringRedisTemplate}).
 *   <li>{@code mvc}: MVC검증기 ({@code MockMvc}).
 *   <li>{@code entityManager}: entity·Manager ({@code jakarta.persistence.EntityManager}).
 *   <li>{@code transaction}: 트랜잭션 ({@code
 *       org.springframework.transaction.support.TransactionTemplate}).
 *   <li>{@code supportPools}: 지원범위·후보풀목록 ({@code AdditionPoolStore}).
 *   <li>{@code itemCatalog}: 아이템·카탈로그 ({@code ItemCatalog}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code properties(registry)}: 속성 처리에서 {@code registry.add}, {@code REDIS.getMappedPort}을(를)
 *       사용한다. 입력: {@code registry}(등록목록).
 *   <li>{@code supportPoolSurvivesAColdCacheAndKeepsVersionNamespacesSeparate()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code jpaFlushIsVisibleToJooqAndRollbackIsShared()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code emptyDatabaseMigratesAndRestartDoesNotReapplyMigration()}: 이름에 명시한 시나리오의 실제 결과·보존
 *       상태를 기대값과 비교한다.
 *   <li>{@code redisRoundTripUsesIsolatedContainer()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과 비교한다.
 *   <li>{@code probesReflectAvailableInfrastructureWithoutExposingDetails()}: 이름에 명시한 시나리오의 실제
 *       결과·보존 상태를 기대값과 비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code removedSessionSharingEndpointsAreUnavailable()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 사용하는 예외: {@code Exception}.
 *   <li>{@code removedAdminEndpointsDoNotCreateSessionsOrExposeData()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를
 *       기대값과 비교한다. 사용하는 예외: {@code Exception}.
 * </ul>
 */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class InfrastructureIntegrationTest {
  @Container
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.6-alpine");

  @Container
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.5-alpine").withExposedPorts(6379);

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.flyway.locations", () -> "classpath:db/migration,classpath:db/testmigration");
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("spring.data.redis.host", REDIS::getHost);
    registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
  }

  @Autowired Flyway flyway;
  @Autowired DSLContext dsl;
  @Autowired StringRedisTemplate redis;
  @Autowired MockMvc mvc;
  @Autowired jakarta.persistence.EntityManager entityManager;
  @Autowired org.springframework.transaction.support.TransactionTemplate transaction;

  @Autowired AdditionPoolStore supportPools;

  @Autowired ItemCatalog itemCatalog;

  @Test
  void supportPoolSurvivesAColdCacheAndKeepsVersionNamespacesSeparate() {
    var root = StateBucket.from(SolarAmulet.initial(itemCatalog));
    var first =
        new AdditionPoolCache(
            itemCatalog, supportPools, "integration-rule", "integration-ledger", 2);
    var expected = first.get(root, WorkbenchCurrency.PERFECT_TRANSMUTATION, java.util.Set.of());
    var fresh =
        new AdditionPoolCache(
            itemCatalog, supportPools, "integration-rule", "integration-ledger", 2);
    assertThat(fresh.get(root, WorkbenchCurrency.PERFECT_TRANSMUTATION, java.util.Set.of()))
        .isEqualTo(expected);
    assertThat(fresh.stats().persistedHits()).isEqualTo(1);
    var changed =
        new AdditionPoolCache(
            itemCatalog, supportPools, "integration-next-rule", "integration-ledger", 2);
    changed.get(root, WorkbenchCurrency.PERFECT_TRANSMUTATION, java.util.Set.of());
    assertThat(changed.stats().persistedHits()).isZero();
    assertThat(changed.stats().computedPools()).isEqualTo(1);
    assertThat(
            dsl.fetchOne("select count(distinct namespace) from crafting.support_addition_pool")
                .get(0, Long.class))
        .isGreaterThanOrEqualTo(2);
  }

  @Test
  void jpaFlushIsVisibleToJooqAndRollbackIsShared() {
    transaction.executeWithoutResult(
        status -> {
          entityManager.persist(new SyntheticProbe(1L, "synthetic"));
          entityManager.flush();
          assertThat(
                  dsl.fetchOne("select label from synthetic_probe where id = 1")
                      .get(0, String.class))
              .isEqualTo("synthetic");
          status.setRollbackOnly();
        });
    assertThat(dsl.fetchOne("select count(*) from synthetic_probe").get(0, Long.class)).isZero();
  }

  @Test
  void emptyDatabaseMigratesAndRestartDoesNotReapplyMigration() throws IOException {
    var resources = new PathMatchingResourcePatternResolver();
    var expected = new ArrayList<String>();
    for (var directory : java.util.List.of("migration", "testmigration")) {
      var scripts = resources.getResources("classpath*:db/" + directory + "/V*.sql");
      assertThat(scripts).as(directory).isNotEmpty();
      for (var script : scripts) expected.add(script.getFilename());
    }
    assertThat(flyway.info().applied())
        .extracting(MigrationInfo::getScript)
        .containsExactlyInAnyOrderElementsOf(expected);
    flyway.validate();
    assertThat(flyway.migrate().migrationsExecuted).isZero();
    assertThat(
            dsl.fetchCount(
                dsl.selectFrom("information_schema.schemata").where("schema_name = 'season'")))
        .isEqualTo(1);
    assertThat(dsl.fetchOne("select 1").get(0, Integer.class)).isEqualTo(1);
  }

  @Test
  void redisRoundTripUsesIsolatedContainer() {
    redis.opsForValue().set("bootstrap:probe", "ready");
    assertThat(redis.opsForValue().get("bootstrap:probe")).isEqualTo("ready");
  }

  @Test
  void probesReflectAvailableInfrastructureWithoutExposingDetails() throws Exception {
    mvc.perform(get("/actuator/health/liveness"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"))
        .andExpect(jsonPath("$.components").doesNotExist());
    mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    mvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
    mvc.perform(post("/api/v1/presets")).andExpect(status().isNotFound());
  }

  /** 기본 설정에서는 브라우저에 기존 세션이 있어도 사용자 계정과 게시판을 공개하지 않는다. */
  @Test
  void publicAccountAndBoardRequestsAreUnavailable() throws Exception {
    var session = new org.springframework.mock.web.MockHttpSession();
    session.setAttribute("account.csrf", "previous-token");
    for (var path :
        java.util.List.of(
            "/api/account/me",
            "/api/account/library",
            "/api/community/context",
            "/api/community/posts")) {
      mvc.perform(get(path).session(session)).andExpect(status().isNotFound());
    }
    for (var path :
        java.util.List.of(
            "/api/account/login",
            "/api/account/library/read-batch",
            "/api/community/posts",
            "/api/v1/crafting/support/goal-filters/test-routes")) {
      mvc.perform(
              post(path)
                  .session(session)
                  .header("X-CSRF-Token", "previous-token")
                  .header(
                      com.poe2craft.shared.ruleset.api.RulesetBoundary.HEADER,
                      com.poe2craft.shared.ruleset.api.RulesetBoundary.identity())
                  .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().isNotFound());
    }
  }

  @Test
  void removedSessionSharingEndpointsAreUnavailable() throws Exception {
    mvc.perform(post("/api/v1/session-snapshots").contentType("application/json").content("{}"))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/session-snapshots/" + "a".repeat(48)))
        .andExpect(status().isNotFound());
  }

  @Test
  void removedAdminEndpointsDoNotCreateSessionsOrExposeData() throws Exception {
    for (String path :
        new String[] {
          "/api/v1/admin/session", "/api/v1/admin/crawl-runs", "/api/v1/admin/crawl-settings"
        }) {
      var result = mvc.perform(get(path)).andExpect(status().isNotFound()).andReturn();
      assertThat(result.getRequest().getSession(false)).isNull();
    }
    for (String path :
        new String[] {"/api/v1/admin/login", "/api/v1/admin/logout", "/api/v1/admin/crawl-runs"}) {
      mvc.perform(post(path)).andExpect(status().isNotFound());
    }
  }
}
