package com.poe2craft.bootstrap;

import static org.assertj.core.api.Assertions.*;

import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalog;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalogIndex;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter;
import com.poe2craft.craftingsupport.goal.domain.GoalFilter.*;
import com.poe2craft.craftingsupport.goal.infrastructure.BundledGoalCatalogs;
import com.poe2craft.craftingsupport.goal.infrastructure.GoalDefinitionsLoader;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.item.ReviewedAmulets;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.*;

/**
 * 목걸이·목표·검증의 출처 검토된 베이스 목록과 지원 여부를 제공한다.
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code everyRegisteredAmuletEvaluatesEveryCatalogStat()}: 이름에 명시한 시나리오의 실제 결과·보존 상태를 기대값과
 *       비교한다. 반환: {@code Stream<DynamicTest>}.
 *   <li>{@code goal(catalog, stat, range)}: 목표 처리에서 {@code catalog.catalogVersion}, {@code
 *       catalog.context}을(를) 사용한다. 입력: {@code catalog}(카탈로그), {@code stat}(수치), {@code range}(범위).
 *       반환: {@code GoalFilter}.
 * </ul>
 */
class ReviewedAmuletGoalTest {
  @TestFactory
  Stream<DynamicTest> everyRegisteredAmuletEvaluatesEveryCatalogStat() {
    var cfg = new CatalogConfiguration();
    var base = cfg.itemCatalog(cfg.workbenchDefinitions());
    var wb = cfg.workbenchService(base, cfg.workbenchSimulator(base, cfg.craftingEngine(base)));
    var definitions = GoalDefinitionsLoader.load();
    var directStats = definitions.directStats();
    var service =
        new GoalFilterService(new GoalCatalogIndex(BundledGoalCatalogs.load(wb), definitions));
    return Stream.concat(Stream.of("solar"), ReviewedAmulets.BASES.keySet().stream().sorted())
        .map(
            key ->
                DynamicTest.dynamicTest(
                    key,
                    () -> {
                      var initial = wb.initial(key, 82);
                      var root = initial.state();
                      var catalog =
                          service.catalog(new Context(root.snapshotId(), root.baseItemId(), 82));
                      assertThat(catalog.stats()).isNotEmpty();
                      var essenceStats =
                          Set.of(
                              "global_armour_evasion_energy_shield_+%",
                              "strength_+%", "dexterity_+%", "intelligence_+%");
                      var low =
                          service.catalog(new Context(root.snapshotId(), root.baseItemId(), 1));
                      for (var raw : essenceStats) {
                        var selected =
                            catalog.stats().stream()
                                .filter(
                                    s ->
                                        s.kind() == GoalCatalog.Kind.EXPLICIT
                                            && s.sourceStatIds().equals(List.of(raw)))
                                .findFirst()
                                .orElseThrow();
                        assertThat(selected.eligible())
                            .as(key + ": selectable essence " + raw)
                            .isTrue();
                        assertThat(selected.unit()).isEqualTo("percent");
                        assertThat(
                                low.stats().stream()
                                    .filter(s -> s.statId().equals(selected.statId()))
                                    .findFirst()
                                    .orElseThrow()
                                    .eligible())
                            .isFalse();
                      }
                      for (var stat : catalog.stats()) {
                        if (stat.kind() == GoalCatalog.Kind.PSEUDO) {
                          assertThat(stat.support().evaluation()).isEqualTo(Capability.SUPPORTED);
                          continue;
                        }
                        var source = stat.sourceStatIds().getFirst();
                        var raw =
                            com.poe2craft.shared.item.ModifierDefinition.isSidedSource(source)
                                ? source.substring(source.indexOf('/') + 1)
                                : source;
                        var definitionEntry = directStats.get(raw);
                        // 검토되지 않은 단위는 명시·고정 옵션 모두 원문을 유지하며 수치를 유추하지 않는다.
                        if (definitionEntry == null) {
                          assertThat(stat.unit()).as(stat.statId()).isEqualTo("source");
                          assertThat(stat.support().reasonCode())
                              .isEqualTo("UNIT_OR_EFFECT_NOT_REVIEWED");
                          assertThat(stat.support().evaluation()).isEqualTo(Capability.UNSUPPORTED);
                          assertThat(stat.support().probability())
                              .isEqualTo(Capability.UNSUPPORTED);
                          continue;
                        }
                        assertThat(stat.support().evaluation())
                            .as(key + ":" + stat.statId())
                            .isEqualTo(Capability.SUPPORTED);
                        if (Boolean.TRUE.equals(definitionEntry.evaluationOnly()))
                          assertThat(stat.support().probability())
                              .isEqualTo(Capability.UNSUPPORTED);
                        var definition =
                            initial.modifiers().values().stream()
                                .filter(
                                    d ->
                                        d.layer().name().equals(stat.kind().name())
                                            && d.stats().stream()
                                                .anyMatch(s -> d.supplies(s, source)))
                                .findFirst()
                                .orElseThrow();
                        for (boolean maximum : List.of(false, true)) {
                          var values = new TreeMap<String, Long>();
                          definition
                              .stats()
                              .forEach(s -> values.put(s.id(), maximum ? s.max() : s.min()));
                          var modifier = new ModifierInstance(definition.id(), values);
                          var item =
                              new ItemState(
                                  root.snapshotId(),
                                  root.baseItemId(),
                                  82,
                                  ItemState.Rarity.RARE,
                                  stat.kind() == GoalCatalog.Kind.IMPLICIT
                                      ? List.of(modifier)
                                      : root.implicits(),
                                  stat.kind() == GoalCatalog.Kind.EXPLICIT
                                      ? List.of(modifier)
                                      : List.of(),
                                  Set.of());
                          var value =
                              BigDecimal.valueOf(values.get(raw))
                                  .divide(
                                      BigDecimal.valueOf(
                                          stat.sourceDivisor() == null ? 1 : stat.sourceDivisor()),
                                      java.math.MathContext.DECIMAL128);
                          assertThat(
                                  service
                                      .evaluate(
                                          item,
                                          goal(
                                              catalog,
                                              stat,
                                              new Range(
                                                  value.subtract(BigDecimal.ONE),
                                                  value.add(BigDecimal.ONE))))
                                      .status())
                              .as(key + ":" + raw)
                              .isEqualTo(Status.MATCH);
                          assertThat(
                                  service
                                      .evaluate(
                                          item,
                                          goal(
                                              catalog,
                                              stat,
                                              new Range(value.add(BigDecimal.ONE), null)))
                                      .status())
                              .as(key + ":" + raw + " boundary")
                              .isEqualTo(Status.NO_MATCH);
                          if (stat.kind() == GoalCatalog.Kind.EXPLICIT) {
                            var empty =
                                new ItemState(
                                    root.snapshotId(),
                                    root.baseItemId(),
                                    82,
                                    ItemState.Rarity.RARE,
                                    root.implicits(),
                                    List.of(),
                                    Set.of());
                            assertThat(
                                    service
                                        .evaluate(
                                            empty,
                                            goal(catalog, stat, new Range(BigDecimal.ZERO, null)))
                                        .status())
                                .as(raw + " absent is not a matching zero")
                                .isEqualTo(Status.NO_MATCH);
                          }
                        }
                      }
                    }));
  }

  private GoalFilter goal(GoalCatalog catalog, GoalCatalog.Stat stat, Range range) {
    return new GoalFilter(
        1,
        catalog.catalogVersion(),
        new General(
            catalog.context().baseItemId(), new Range(null, null), List.of(ItemState.Rarity.RARE)),
        List.of(
            new Group(
                "g",
                Type.AND,
                false,
                null,
                List.of(new Entry("e", stat.statId(), stat.unit(), range, null, false)))));
  }
}
