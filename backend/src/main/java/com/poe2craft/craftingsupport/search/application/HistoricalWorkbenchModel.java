package com.poe2craft.craftingsupport.search.application;

import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchDefinitions;
import com.poe2craft.shared.crafting.domain.WorkbenchOmen;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import java.util.*;

/**
 * 과거 작업대 결과를 읽기 전용으로 해석한다. 실행 재개에는 사용하지 않는다.
 *
 * <p>기존 계약: Narrow compatibility for immutable observations, never execution or cursor restoration.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code MANUAL_CURRENCIES}: 화폐목록 ({@code Set<WorkbenchCurrency>}).
 *   <li>{@code MANUAL_SUFFIXES}: 접미목록 ({@code Set<String>}).
 *   <li>{@code CURRENT_MANUAL_SUFFIX}: 접미 ({@code String}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code requiresReadOnly(model)}: requires·읽기·제한 처리에서 {@code MANUAL_SUFFIXES.stream}, {@code
 *       suffix.equals}을(를) 사용한다. 입력: {@code model}(모형). 반환: {@code boolean}.
 *   <li>{@code predatesManualFeatures(model)}: predates·수동·Features 처리에서 {@code model.definitions},
 *       {@code MANUAL_CURRENCIES.contains}을(를) 사용한다. 입력: {@code model}(모형). 반환: {@code boolean}.
 *   <li>{@code matchesReadOnly(saved, current)}: 일치결과·읽기·제한 처리에서 {@code saved.equals}, {@code
 *       current.ruleVersion}을(를) 사용한다. 입력: {@code saved}(저장된), {@code current}(현재). 반환: {@code
 *       boolean}.
 * </ul>
 */
final class HistoricalWorkbenchModel {
  private static final Set<WorkbenchCurrency> MANUAL_CURRENCIES =
      Set.of(WorkbenchCurrency.ARMOURERS_SCRAP, WorkbenchCurrency.BLACKSMITHS_WHETSTONE);
  private static final Set<String> MANUAL_SUFFIXES =
      Set.of(
          "-sanctification-independent-stat-percent-v1-equipment-quality-deferred-v1",
          "-sanctification-independent-stat-percent-v1-user-selected-equipment-quality-plus-one-v1",
          "-sanctification-independent-stat-percent-v1-user-selected-equipment-quality-maximum-v2");
  private static final String CURRENT_MANUAL_SUFFIX =
      "-sanctification-independent-stat-percent-v1-user-selected-equipment-quality-maximum-v2";

  static boolean requiresReadOnly(WorkbenchSimulator.AutomaticIdentity model) {
    return predatesManualFeatures(model)
        || (model != null
            && MANUAL_SUFFIXES.stream()
                .filter(suffix -> !suffix.equals(CURRENT_MANUAL_SUFFIX))
                .anyMatch(suffix -> model.ruleVersion().endsWith(suffix)));
  }

  static boolean predatesManualFeatures(WorkbenchSimulator.AutomaticIdentity model) {
    return model != null
        && model.definitions() != null
        && model.definitions().currencies().stream()
            .noneMatch(c -> MANUAL_CURRENCIES.contains(c.id()))
        && model.definitions().omens().stream()
            .noneMatch(o -> o.key() == WorkbenchOmen.SANCTIFICATION);
  }

  /** 단일 아이템의 보관 그래프에는 그 아이템의 재료 대상만 적용된다. */
  static WorkbenchSimulator.AutomaticIdentity forBase(
      WorkbenchSimulator.AutomaticIdentity model, String baseId) {
    if (model == null || model.definitions() == null) return model;
    var definitions = model.definitions();
    var targets = definitions.baseTargets().get(baseId);
    return new WorkbenchSimulator.AutomaticIdentity(
        model.ruleVersion(),
        model.ledgerVersion(),
        new WorkbenchDefinitions.Document(
            definitions.schemaVersion(),
            definitions.ruleVersion(),
            definitions.currencies(),
            definitions.omens(),
            targets == null ? java.util.Map.of() : java.util.Map.of(baseId, targets)),
        model.fixedTargets(),
        model.replacementTargets(),
        model.qualityPolicy());
  }

  static boolean matchesReadOnly(
      WorkbenchSimulator.AutomaticIdentity saved, WorkbenchSimulator.AutomaticIdentity current) {
    return matchesReadOnly(saved, current, "");
  }

  static boolean matchesReadOnly(
      WorkbenchSimulator.AutomaticIdentity saved,
      WorkbenchSimulator.AutomaticIdentity current,
      String catalogDigest) {
    if (saved == null || current == null) return false;
    if (saved.equals(current) || ArchivedSearchCatalog.matchesModel(saved, catalogDigest))
      return true;
    // Only a known manual policy changed; the frozen automatic policy excludes both quality
    // currencies. Require every definition, override, ledger and numerical policy to match.
    if (current.ruleVersion().endsWith(CURRENT_MANUAL_SUFFIX)
        && MANUAL_SUFFIXES.stream()
            .filter(suffix -> !suffix.equals(CURRENT_MANUAL_SUFFIX))
            .anyMatch(
                suffix ->
                    saved.ruleVersion().endsWith(suffix)
                        && current
                            .ruleVersion()
                            .equals(
                                saved
                                        .ruleVersion()
                                        .substring(
                                            0, saved.ruleVersion().length() - suffix.length())
                                    + CURRENT_MANUAL_SUFFIX))) {
      return saved.equals(
          new WorkbenchSimulator.AutomaticIdentity(
              saved.ruleVersion(),
              current.ledgerVersion(),
              current.definitions(),
              current.fixedTargets(),
              current.replacementTargets(),
              current.qualityPolicy()));
    }
    if (!predatesManualFeatures(saved) || current.definitions() == null) return false;
    boolean knownSuffix =
        MANUAL_SUFFIXES.stream()
            .anyMatch(suffix -> current.ruleVersion().equals(saved.ruleVersion() + suffix));
    if (!knownSuffix) return false;
    var definitions = current.definitions();
    var currencies =
        definitions.currencies().stream().filter(c -> !MANUAL_CURRENCIES.contains(c.id())).toList();
    var omens =
        definitions.omens().stream().filter(o -> o.key() != WorkbenchOmen.SANCTIFICATION).toList();
    if (definitions.currencies().size() - currencies.size() != 2
        || definitions.omens().size() - omens.size() != 1) return false;
    var historicalDefinitions =
        new WorkbenchDefinitions.Document(
            definitions.schemaVersion(), definitions.ruleVersion(), currencies, omens);
    // Every old definition, ordering, override, ledger and numeric policy must still agree.
    return saved.equals(
        new WorkbenchSimulator.AutomaticIdentity(
            saved.ruleVersion(),
            current.ledgerVersion(),
            historicalDefinitions,
            current.fixedTargets(),
            current.replacementTargets(),
            current.qualityPolicy()));
  }
}
