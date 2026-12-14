package com.poe2craft.shared.item;

import com.fasterxml.jackson.databind.JsonNode;
import com.poe2craft.shared.item.text.ItemModels;
import com.poe2craft.shared.json.BundledJson;
import com.poe2craft.shared.ruleset.SealedResources;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 복사한 텍스트를 검증된 카탈로그에 연결하고 표시 배율을 원래 수치로 역산한다.
 *
 * <p>기존 계약: Catalog-backed current-item mapping; known display scaling is inverted to a usable
 * nearest roll.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code RANGE}: 범위 ({@code Pattern}).
 *   <li>{@code DESECRATION_MINIMUM}: 최소값 ({@code Pattern}).
 *   <li>{@code DESECRATION_POOL}: 후보풀 ({@code Pattern}).
 *   <li>{@code catalogs}: 공유하는 검증된 베이스 카탈로그 목록 ({@code List<ItemCatalog>}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code SolarTextMapper(catalog)}: 기본 정책을 보충해 공통 생성자로 위임한다. 입력: {@code catalog}(카탈로그).
 *   <li>{@code SolarTextMapper(catalogs)}: 전달받은 값으로 구성원을 초기화한다. 입력: {@code catalogs}(카탈로그목록).
 *   <li>{@code map(item)}: 맵 처리에서 {@code item.displayBase}, {@code item.displayName}을(를) 사용한다. 입력:
 *       {@code item}(아이템). 반환: {@code Result}.
 *   <li>{@code map(item, catalog)}: 맵 처리에서 {@code BaseRegistry.itemClass}, {@code catalog.base}을(를)
 *       사용한다. 입력: {@code item}(아이템), {@code catalog}(카탈로그). 반환: {@code Result}.
 *   <li>{@code desecrationDetails(text, line, issues)}: 훼손·세부정보 처리에서 {@code
 *       DESECRATION_MINIMUM.matcher}, {@code levelMatch.find}을(를) 사용한다. 입력: {@code text}(텍스트),
 *       {@code line}(행), {@code issues}(문제목록). 반환: {@code DesecrationDetails}.
 *   <li>{@code catalystType(label)}: 기폭제·타입의 입력에 따른 분기·결과를 처리한다. 입력: {@code label}(표시이름). 반환:
 *       {@code CatalystQuality.Type}.
 *   <li>{@code clipboardScale(definition, quality, metadata)}: clipboard·단위배율 처리에서 {@code
 *       quality.amount}, {@code quality.type}을(를) 사용한다. 입력: {@code definition}(정의), {@code
 *       quality}(품질), {@code metadata}(메타데이터). 반환: {@code BigDecimal}.
 *   <li>{@code match(definition, text, scale, finalValues)}: 일치 처리에서 {@code
 *       ModifierClipboardText.match}, {@code ModifierClipboardText.visibleText}을(를) 사용한다. 입력:
 *       {@code definition}(정의), {@code text}(텍스트), {@code scale}(단위배율), {@code
 *       finalValues}(최종·값목록). 반환: {@code ModifierInstance}.
 *   <li>{@code normalize(text)}: 정규화 처리에서 {@code text.trim}을(를) 사용한다. 입력: {@code text}(텍스트). 반환:
 *       {@code String}.
 * </ul>
 *
 * <p>중첩 타입:
 *
 * <ul>
 *   <li>{@code DesecrationDetails}: {@code SolarTextMapper}에서 사용하는 훼손·세부정보의 불변 값이다.
 *   <li>{@code Issue}: {@code SolarTextMapper}에서 사용하는 문제의 불변 값이다.
 *   <li>{@code Result}: {@code SolarTextMapper}에서 사용하는 결과의 불변 값이다.
 * </ul>
 */
public final class SolarTextMapper {
  private static final Pattern RANGE =
      Pattern.compile("\\((-?\\d+(?:\\.\\d+)?)\\s*[\u2014\u2013-]\\s*(-?\\d+(?:\\.\\d+)?)\\)");
  private static final Pattern DESECRATION_MINIMUM =
      Pattern.compile("\\(Minimum Modifier Level: ([^)]*)\\)");
  private static final Pattern DESECRATION_POOL = Pattern.compile("\\(Reveal Pool: ([^)]*)\\)");
  private final List<ItemCatalog> catalogs;

  public SolarTextMapper(ItemCatalog catalog) {
    this(List.of(catalog));
  }

  public SolarTextMapper(List<ItemCatalog> catalogs) {
    this.catalogs = catalogs.stream().map(ManualRevealCatalog::enrich).toList();
  }

  public Result map(ItemModels.Item item) {
    return map(item, null);
  }

  public Result map(ItemModels.Item item, ItemState before) {
    String name = item.displayBase() == null ? item.displayName() : item.displayBase();
    var candidates = catalogs.stream().filter(c -> c.base().name().equals(name)).toList();
    if (candidates.size() > 1) {
      var skills =
          item.unparsedLines().stream().filter(l -> l.raw().startsWith("Grants Skill: ")).toList();
      if (!skills.isEmpty())
        candidates =
            candidates.stream()
                .filter(
                    c ->
                        skills.stream()
                            .allMatch(
                                l -> BaseRegistry.recognizesGrantedSkill(c.base().id(), l.raw())))
                .toList();
    }
    if (candidates.size() > 1) {
      var resolved =
          candidates.stream().map(c -> map(item, c, before)).filter(Result::mapped).toList();
      if (resolved.size() == 1) return resolved.getFirst();
    }
    if (candidates.size() != 1)
      return new Result(
          false, null, List.of(new Issue(0, "An exact, unambiguous registered base is required.")));
    return map(item, candidates.getFirst(), before);
  }

  private Result map(ItemModels.Item item, ItemCatalog catalog, ItemState before) {
    var issues = new ArrayList<Issue>();
    String expectedClass = BaseRegistry.itemClass(catalog.base().id());
    if (expectedClass == null
        || !(expectedClass.equals(item.itemClass())
            || (expectedClass.equals("Amulet") && item.itemClass().equals("Amulets"))
            || (expectedClass.equals("Amulets") && item.itemClass().equals("Amulet"))))
      issues.add(new Issue(0, "Item class does not match the registered base."));
    if (item.itemLevel() == null || item.itemLevel() < 1 || item.itemLevel() > 100)
      issues.add(new Issue(0, "Item level 1 to 100 is required."));
    if (!Set.of(ItemModels.Rarity.NORMAL, ItemModels.Rarity.MAGIC, ItemModels.Rarity.RARE)
        .contains(item.rarity())) issues.add(new Issue(0, "Unsupported rarity."));
    var skills = new ArrayList<ItemObservations.GrantedSkill>();
    for (var line : item.unparsedLines()) {
      var skill = BaseRegistry.observedGrantedSkill(catalog.base().id(), line.raw());
      if (skill != null) skills.add(skill);
    }
    if (skills.stream().map(ItemObservations.GrantedSkill::name).distinct().count()
        != skills.size())
      issues.add(new Issue(0, "Duplicate or conflicting granted-skill observations."));
    var augmentEffects = new ArrayList<String>();
    var attachedMetadata = new HashSet<Integer>();
    for (var modifier : item.modifiers())
      if (modifier.type() == ItemModels.ModifierType.RUNE && modifier.metadata() != null)
        attachedMetadata.add(modifier.metadata().number());
    for (var modifier : item.modifiers())
      if (modifier.metadata() != null
          && modifier.type() == ItemModels.ModifierType.IMPLICIT
          && modifier.metadata().raw().startsWith("{ Implicit Modifier"))
        attachedMetadata.add(modifier.metadata().number());
    for (var modifier : item.modifiers())
      if (modifier.metadata() != null
          && modifier.affix() != null
          && modifier.affixName() != null
          && modifier
              .metadata()
              .raw()
              .matches(
                  "^\\{ (?:(?:Fractured|Desecrated|Crafted) )*(?:Prefix|Suffix) Modifier \".*"))
        attachedMetadata.add(modifier.metadata().number());
    for (var line : item.unparsedLines())
      if (!attachedMetadata.contains(line.number())
          && !BaseRegistry.recognizesGrantedSkill(catalog.base().id(), line.raw()))
        issues.add(
            new Issue(line.number(), "Unparsed line retained; crafting mapping is blocked."));
    var desecrated = new ArrayList<ItemState.DesecratedSlot>();
    var conditions = new HashSet<ItemState.Condition>();
    for (var line : item.flags()) {
      if (line.raw().startsWith("Desecrated Prefix")
          || line.raw().startsWith("Desecrated Suffix")) {
        var details = desecrationDetails(line.raw(), line.number(), issues);
        desecrated.add(
            new ItemState.DesecratedSlot(
                "clipboard-" + line.number(),
                line.raw().startsWith("Desecrated Prefix")
                    ? ModifierDefinition.AffixType.PREFIX
                    : ModifierDefinition.AffixType.SUFFIX,
                null,
                details.minimumLevel(),
                details.pool()));
      } else if (line.raw().equals("Corrupted")) conditions.add(ItemState.Condition.CORRUPTED);
      else if (line.raw().equals("Sanctified")) conditions.add(ItemState.Condition.SANCTIFIED);
      else issues.add(new Issue(line.number(), "Special item conditions are not supported."));
    }
    Integer equipmentQuality = null;
    CatalystQuality catalystQuality = null;
    Integer sockets = null;
    Integer observedSockets = null;
    var seenProperties = new HashSet<String>();
    for (var property : item.properties()) {
      if (!seenProperties.add(property.key())) {
        issues.add(new Issue(property.source().number(), "Duplicate item property."));
        continue;
      }
      if (property.key().equals("Item Level")) continue;
      // These are clipboard observations, not raw modifier rolls or inputs to currency rules.
      // ItemModels retains their exact lines; the workbench film retains the original document.
      if (Set.of(
                  "Armour",
                  "Evasion Rating",
                  "Evasion",
                  "Energy Shield",
                  "Runic Ward",
                  "Spirit",
                  "Physical Damage",
                  "Elemental Damage",
                  "Chaos Damage",
                  "Fire Damage",
                  "Cold Damage",
                  "Lightning Damage",
                  "Critical Hit Chance",
                  "Attacks per Second",
                  "Chance to Block",
                  "Block Chance",
                  "Block chance",
                  "Reload Time",
                  "Weapon Range")
              .contains(property.key())
          && property
              .value()
              .matches(
                  "[0-9]+(?:\\.[0-9]+)?(?:-[0-9]+(?:\\.[0-9]+)?)?(?:, [0-9]+(?:-[0-9]+)?)*%?(?: \\(augmented\\))?"))
        continue;
      if (BaseRegistry.catalystQuality(catalog.base().id())
          && catalystType(property.key()) != null
          && property.value().matches("\\+?[0-9]{1,3}%(?: \\(augmented\\))?")) {
        int amount = Integer.parseInt(property.value().replaceFirst("^\\+", "").split("%", 2)[0]);
        if (catalystQuality != null || amount > ItemState.MAXIMUM_QUALITY)
          issues.add(
              new Issue(property.source().number(), "Conflicting or invalid catalyst quality."));
        else catalystQuality = new CatalystQuality(catalystType(property.key()), amount);
      } else if (!BaseRegistry.catalystQuality(catalog.base().id())
          && BaseRegistry.policy(catalog.base().id()).qualityLimit()
          && !BasicJewel.supportedCrafting(catalog.base().id())
          && property.key().equals("Quality")
          && property.value().matches("\\+?[0-9]{1,3}%(?: \\(augmented\\))?")) {
        equipmentQuality =
            Integer.parseInt(property.value().replaceFirst("^\\+", "").split("%", 2)[0]);
        if (equipmentQuality > ItemState.MAXIMUM_QUALITY)
          issues.add(new Issue(property.source().number(), "Invalid quality amount."));
      } else if (property.key().equals("Sockets") && property.value().trim().matches("S(?: S)*")) {
        observedSockets = property.value().trim().split(" ").length;
        // Observed count is retained; crafting capacity still comes from the reviewed base policy.
      } else if (property.key().equals("Rune") && !property.value().isBlank()) {
        augmentEffects.add(property.source().raw());
      } else
        issues.add(
            new Issue(
                property.source().number(),
                "This item property has no verified crafting-state representation."));
    }
    var implicits = new ArrayList<ModifierInstance>();
    var explicits = new ArrayList<ModifierInstance>();
    var groups = new LinkedHashMap<Integer, List<ItemModels.Modifier>>();
    for (var line : item.modifiers()) {
      if (line.type() == ItemModels.ModifierType.RUNE) {
        augmentEffects.add(
            (line.metadata() == null ? "" : line.metadata().raw() + "\n") + line.source().raw());
        continue;
      }
      int identity =
          line.metadata() == null
              ? (line.type() == ItemModels.ModifierType.IMPLICIT
                  ? -1 - line.source().section()
                  : line.source().number())
              : line.metadata().number();
      groups.computeIfAbsent(identity, ignored -> new ArrayList<>()).add(line);
    }
    boolean finalValues = conditions.contains(ItemState.Condition.SANCTIFIED);
    var ordered = new ArrayList<>(groups.values());
    ordered.sort(
        java.util.Comparator.comparingInt(
            g ->
                g.stream()
                        .anyMatch(
                            m ->
                                m.text()
                                    .toLowerCase(java.util.Locale.ROOT)
                                    .contains("modifier magnitudes"))
                    ? 0
                    : 1));
    for (var group : ordered) {
      var modifier = group.getFirst();
      if (modifier.metadata() != null
          && ((modifier.metadata().raw().startsWith("{ Fractured ")
                  && modifier.type() != ItemModels.ModifierType.FRACTURED)
              || (modifier.metadata().raw().startsWith("{ Desecrated ")
                  && modifier.type() != ItemModels.ModifierType.DESECRATED))) {
        issues.add(new Issue(modifier.source().number(), "Conflicting modifier layer markers."));
        continue;
      }
      if (group.stream().anyMatch(line -> line.type() != modifier.type())) {
        issues.add(
            new Issue(
                modifier.source().number(), "Conflicting modifier layers in one metadata group."));
        continue;
      }
      String text =
          group.stream()
              .map(ItemModels.Modifier::text)
              .map(this::normalize)
              .collect(java.util.stream.Collectors.joining("\n"));
      if (modifier.type() != ItemModels.ModifierType.IMPLICIT
          && modifier.type() != ItemModels.ModifierType.EXPLICIT
          && modifier.type() != ItemModels.ModifierType.FRACTURED
          && modifier.type() != ItemModels.ModifierType.DESECRATED
          && modifier.type() != ItemModels.ModifierType.CRAFTED) {
        issues.add(new Issue(modifier.source().number(), "Unsupported modifier layer."));
        continue;
      }
      var layer =
          modifier.type() == ItemModels.ModifierType.IMPLICIT
              ? ModifierDefinition.Layer.IMPLICIT
              : ModifierDefinition.Layer.EXPLICIT;
      var matches = new ArrayList<ModifierInstance>();
      for (var definition : catalog.modifiers().values()) {
        if ((definition.tags().contains("reveal_only")
                && modifier.type() != ItemModels.ModifierType.DESECRATED)
            || definition.layer() != layer
            || (modifier.affixName() != null && !modifier.affixName().equals(definition.name()))
            || (modifier.tier() != null && modifier.tier() != definition.tier())
            || (modifier.affix() != null
                && !modifier.affix().equals(definition.affixType().name()))) continue;
        var scale =
            clipboardScale(definition, catalystQuality, modifier.metadata())
                .multiply(
                    ModifierMagnitudes.clipboardFactor(
                        definition, explicits, modifier.metadata(), finalValues));
        var match =
            !finalValues
                    && ModifierMagnitudes.provider(definition)
                    && !ModifierMagnitudes.rawMetadata(modifier.metadata())
                ? ModifierMagnitudes.matchProvider(definition, text, explicits)
                : match(definition, text, scale, finalValues);
        if (match != null)
          matches.add(
              new ModifierInstance(
                  match.modifierId(),
                  match.values(),
                  modifier.type() == ItemModels.ModifierType.FRACTURED,
                  modifier.type() == ItemModels.ModifierType.CRAFTED
                      || (modifier.metadata() != null
                          && modifier.metadata().raw().contains("Crafted "))));
      }
      if (matches.size() > 1) {
        var current =
            matches.stream()
                .map(candidate -> catalog.find(candidate.modifierId()).orElseThrow())
                .filter(definition -> !definition.tags().contains("retired_1_0"))
                .toList();
        matches.removeIf(
            candidate -> {
              var definition = catalog.find(candidate.modifierId()).orElseThrow();
              return current.stream()
                  .anyMatch(
                      replacement ->
                          EquipmentCurrencyCatalog.directlyReplaces(
                                  replacement.id(), definition.id())
                              && replacement.text().equals(definition.text()));
            });
      }
      if (matches.size() > 1) {
        var first = catalog.find(matches.getFirst().modifierId()).orElseThrow();
        var firstTags = comparisonTags(catalog, first);
        boolean sameEffect =
            matches.stream()
                .skip(1)
                .allMatch(
                    candidate -> {
                      var other = catalog.find(candidate.modifierId()).orElseThrow();
                      return sameEffectShape(first, other)
                          && firstTags.equals(comparisonTags(catalog, other));
                    });
        if (sameEffect) {
          var quality = catalystQuality;
          matches.sort(
              java.util.Comparator.comparingInt(
                      (ModifierInstance candidate) -> {
                        var d = catalog.find(candidate.modifierId()).orElseThrow();
                        return ModifierClipboardText.match(
                                    d,
                                    text,
                                    clipboardScale(d, quality, modifier.metadata())
                                        .multiply(
                                            ModifierMagnitudes.clipboardFactor(
                                                d, explicits, modifier.metadata(), finalValues)),
                                    false,
                                    finalValues)
                                != null
                            ? 0
                            : 1;
                      })
                  .thenComparingInt(
                      candidate ->
                          catalog.find(candidate.modifierId()).orElseThrow().weight() > 0 ? 0 : 1)
                  .thenComparing(ModifierInstance::modifierId));
          var canonical = matches.getFirst();
          matches.clear();
          matches.add(canonical);
        }
      }
      if (matches.size() != 1)
        issues.add(
            new Issue(
                modifier.source().number(),
                matches.isEmpty()
                    ? (catalystQuality != null && catalystQuality.amount() > 0
                        ? "No exact catalog match; catalyst-affected values need original unscaled rolls, tier and verified rounding."
                        : "No exact catalog match and source-unit conversion was verified.")
                    : "Multiple catalog tiers match this value; provide verified affix/tier metadata."));
      else {
        var matched = matches.getFirst();
        var definition = catalog.find(matched.modifierId()).orElseThrow();
        (layer == ModifierDefinition.Layer.IMPLICIT ? implicits : explicits).add(matched);
        if (modifier.type() == ItemModels.ModifierType.DESECRATED) {
          var details =
              desecrationDetails(
                  modifier.metadata() == null ? "" : modifier.metadata().raw(),
                  modifier.source().number(),
                  issues);
          desecrated.add(
              new ItemState.DesecratedSlot(
                  "clipboard-" + modifier.source().number(),
                  definition.affixType(),
                  matched.modifierId(),
                  details.minimumLevel(),
                  details.pool() == null && definition.tags().contains("otherworldly")
                      ? "ALTERED"
                      : details.pool()));
        }
      }
    }
    if (implicits.isEmpty() && catalog.base().hasImplicit()) {
      var innate = catalog.find(catalog.base().implicitModifierId()).orElseThrow();
      if (ModifierClipboardText.visibleText(innate.text()).isBlank()
          && innate.stats().stream().allMatch(stat -> stat.min() == stat.max())) {
        var values = new LinkedHashMap<String, Long>();
        innate.stats().forEach(stat -> values.put(stat.id(), stat.min()));
        implicits.add(new ModifierInstance(innate.id(), values));
      }
    }
    if (conditions.contains(ItemState.Condition.CORRUPTED) && desecrated.isEmpty())
      issues.add(new Issue(0, "Special item conditions are not supported."));
    if (!issues.isEmpty()) return new Result(false, null, issues);
    double multiplier = 1;
    for (var modifier : implicits)
      multiplier += modifier.values().getOrDefault("local_socketed_items_effect_+%", 0L) / 100.0;
    for (var modifier : explicits)
      if (modifier.values().containsKey("local_socketed_items_effect_+%"))
        multiplier +=
            modifier.values().get("local_socketed_items_effect_+%")
                * (finalValues
                    ? 1
                    : ModifierMagnitudes.factor(
                            explicits, catalog.find(modifier.modifierId()).orElseThrow())
                        .doubleValue())
                / 100;
    // Clipboard totals can match multiple rune combinations and cannot identify empty slots.
    boolean reuseExistingAugments =
        before != null
            && !before.installedAugments().isEmpty()
            && before.baseItemId().equals(catalog.base().id())
            && before.snapshotId().equals(catalog.metadata().snapshotId())
            && java.util.Objects.equals(before.augmentSockets(), observedSockets)
            && SocketAugmentText.sameEffects(
                SocketAugmentText.effects(before, catalog), augmentEffects);
    var resolved =
        reuseExistingAugments
            ? new SocketAugmentText.Resolution(
                before.installedAugments(),
                before.observations() == null ? List.of() : before.observations().augmentEffects())
            : SocketAugmentText.resolve(
                catalog.base().id(), observedSockets, augmentEffects, multiplier);
    Double observedScale = null;
    if (!resolved.unidentified().isEmpty()) {
      // Reused observation text still represents its original strength.
      if (reuseExistingAugments) observedScale = before.observations().augmentEffectScale();
      else {
        double scale =
            SocketAugmentEffects.runeMultiplier(
                catalog.base().id(), resolved.installed(), multiplier);
        if (scale != 1) observedScale = scale;
      }
    }
    Integer maximumSockets = BaseRegistry.socketExecutionMaximum(catalog.base().id());
    if (observedSockets != null && maximumSockets != null && observedSockets <= maximumSockets)
      sockets = observedSockets;
    var unresolvedSocketCount = sockets == null ? observedSockets : null;
    var observations =
        unresolvedSocketCount == null && resolved.unidentified().isEmpty() && skills.isEmpty()
            ? null
            : new ItemObservations(
                unresolvedSocketCount, resolved.unidentified(), skills, observedScale);
    var state =
        new ItemState(
                catalog.metadata().snapshotId(),
                catalog.base().id(),
                item.itemLevel(),
                ItemState.Rarity.valueOf(item.rarity().name()),
                implicits,
                explicits,
                conditions,
                sockets,
                catalystQuality)
            .withDesecrated(desecrated)
            .withEquipmentQuality(equipmentQuality)
            .withObservations(observations)
            .withAugments(resolved.installed());
    for (var message : ItemTextStateValidation.validate(state, catalog))
      issues.add(new Issue(0, message));
    return new Result(issues.isEmpty(), issues.isEmpty() ? state : null, issues);
  }

  /** 두 옵션의 계열, 슬롯, 계층과 스탯 구성이 동일한지 확인한다. */
  private static boolean sameEffectShape(ModifierDefinition first, ModifierDefinition other) {
    return first.familyIds().equals(other.familyIds())
        && first.affixType() == other.affixType()
        && first.layer() == other.layer()
        && first.stats().stream()
            .map(ModifierDefinition.StatRange::id)
            .sorted()
            .toList()
            .equals(other.stats().stream().map(ModifierDefinition.StatRange::id).sorted().toList());
  }

  /** 구버전 수치와 배율은 유지하고, 효과 비교에는 검증된 현행 대응 옵션의 태그를 쓴다. */
  private static Set<String> comparisonTags(ItemCatalog catalog, ModifierDefinition definition) {
    if (!definition.tags().contains("retired_1_0")) return definition.tags();
    var replacement =
        OrdinaryReplacements.BY_PREVIOUS_ID
            .path(definition.id())
            .valueStream()
            .map(JsonNode::textValue)
            .flatMap(id -> catalog.find(id).stream())
            .filter(current -> current.weight() > 0 && sameEffectShape(definition, current))
            .findFirst()
            .orElse(null);
    if (replacement != null) return replacement.tags();
    var tags = new HashSet<>(definition.tags());
    tags.remove("retired_1_0");
    return tags;
  }

  /** 저장된 옵션을 현행 옵션과 비교할 때만 봉인된 대응 목록을 읽는다. */
  private static final class OrdinaryReplacements {
    /** 구버전 옵션 ID별 현행 후보 목록이다. */
    private static final JsonNode BY_PREVIOUS_ID = load();

    /** 가져오기에서 사용하는 대응 목록을 읽고, 번들이 손상되거나 누락되면 예외를 던진다. */
    private static JsonNode load() {
      try (var input = SealedResources.open("/catalog/ordinary-modifier-replacements.json")) {
        return BundledJson.mapper().readTree(input);
      } catch (IOException e) {
        throw new IllegalStateException("Cannot read ordinary modifier replacements", e);
      }
    }
  }

  /**
   * {@code SolarTextMapper}에서 사용하는 훼손·세부정보의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code minimumLevel}: 최소값·레벨 ({@code Integer}).
   *   <li>{@code pool}: 후보풀 ({@code String}).
   * </ul>
   */
  private record DesecrationDetails(Integer minimumLevel, String pool) {}

  private static DesecrationDetails desecrationDetails(String text, int line, List<Issue> issues) {
    Integer minimum = null;
    String pool = null;
    var levelMatch = DESECRATION_MINIMUM.matcher(text);
    if (levelMatch.find()) {
      if (!levelMatch.group(1).equals("40") || levelMatch.find())
        issues.add(new Issue(line, "Unsupported or duplicate desecration level constraint."));
      else minimum = 40;
    } else if (text.contains("Minimum Modifier Level:"))
      issues.add(new Issue(line, "Invalid desecration level constraint."));
    var poolMatch = DESECRATION_POOL.matcher(text);
    if (poolMatch.find()) {
      var value = poolMatch.group(1);
      if (!Set.of("ALTERED", "AMANAMU", "KURGAL", "ULAMAN").contains(value) || poolMatch.find())
        issues.add(new Issue(line, "Unsupported or duplicate desecration reveal pool."));
      else pool = value;
    } else if (text.contains("Reveal Pool:"))
      issues.add(new Issue(line, "Invalid desecration reveal pool."));
    return new DesecrationDetails(minimum, pool);
  }

  private static CatalystQuality.Type catalystType(String label) {
    return switch (label) {
      case "Quality (Life Modifiers)" -> CatalystQuality.Type.FLESH;
      case "Quality (Mana Modifiers)" -> CatalystQuality.Type.NEURAL;
      case "Quality (Defence Modifiers)", "Quality (Defences Modifiers)" ->
          CatalystQuality.Type.CARAPACE;
      case "Quality (Physical Modifiers)" -> CatalystQuality.Type.UUL_NETOL;
      case "Quality (Fire Modifiers)" -> CatalystQuality.Type.XOPH;
      case "Quality (Cold Modifiers)" -> CatalystQuality.Type.TUL;
      case "Quality (Lightning Modifiers)" -> CatalystQuality.Type.ESH;
      case "Quality (Chaos Modifiers)" -> CatalystQuality.Type.CHAYULA;
      case "Quality (Attack Modifiers)" -> CatalystQuality.Type.REAVER;
      case "Quality (Caster Modifiers)" -> CatalystQuality.Type.SIBILANT;
      case "Quality (Speed Modifiers)" -> CatalystQuality.Type.SKITTERING;
      case "Quality (Attribute Modifiers)" -> CatalystQuality.Type.ADAPTIVE;
      case "Quality (Minion Modifiers)" -> CatalystQuality.Type.NECROTIC;
      default -> null;
    };
  }

  private static BigDecimal clipboardScale(
      ModifierDefinition definition, CatalystQuality quality, ItemModels.TextLine metadata) {
    if (quality == null
        || quality.amount() == 0
        || !quality.type().matches(definition.tags())
        || definition.tags().contains("unscalable")
        || definition.stats().stream().anyMatch(stat -> stat.id().equals("local_maximum_quality_+"))
        || (metadata != null
            && Pattern.compile("(?:—|-)\\s+" + quality.amount() + "% Increased\\s*}")
                .matcher(metadata.raw())
                .find())) return BigDecimal.ONE;
    return BigDecimal.valueOf(100 + quality.amount(), 2);
  }

  private ModifierInstance match(
      ModifierDefinition definition, String text, BigDecimal scale, boolean finalValues) {
    var converted = ModifierClipboardText.match(definition, text, scale, true, finalValues);
    if (converted != null) return converted;
    String source = normalize(ModifierClipboardText.visibleText(definition.text())),
        valueText = normalize(text);
    var values = new LinkedHashMap<String, Long>();
    for (var stat : definition.stats())
      if (stat.min() == stat.max()) values.put(stat.id(), stat.min());
    var range = RANGE.matcher(source);
    var bindings = new ArrayList<ModifierDefinition.StatRange>();
    var used = new HashSet<String>();
    var regex = new StringBuilder("^");
    int end = 0;
    while (range.find()) {
      var low = new BigDecimal(range.group(1));
      var high = new BigDecimal(range.group(2));
      var candidates =
          definition.stats().stream()
              .filter(
                  stat ->
                      low.compareTo(BigDecimal.valueOf(stat.min())) == 0
                          && high.compareTo(BigDecimal.valueOf(stat.max())) == 0)
              .toList();
      // Never associate sorted stat IDs with textual positions or infer unit conversions.
      if (candidates.size() != 1 || !used.add(candidates.getFirst().id())) return null;
      var stat = candidates.getFirst();
      bindings.add(stat);
      regex
          .append(Pattern.quote(source.substring(end, range.start())))
          .append("(-?\\d+(?:\\.\\d+)?)")
          .append("(?:\\(")
          .append(Pattern.quote(range.group(1)))
          .append("\\s*[\\u2014\\u2013-]\\s*")
          .append(Pattern.quote(range.group(2)))
          .append("\\))?");
      end = range.end();
    }
    if (scale.compareTo(BigDecimal.ONE) != 0 && bindings.isEmpty()) return null;
    regex.append(Pattern.quote(source.substring(end))).append("$");
    var actual = Pattern.compile(regex.toString()).matcher(valueText);
    if (!actual.matches()) return null;
    try {
      for (int i = 0; i < bindings.size(); i++) {
        var stat = bindings.get(i);
        Long raw =
            ModifierClipboardText.sourceRoll(
                new BigDecimal(actual.group(i + 1)),
                BigDecimal.ONE,
                scale,
                finalValues ? Long.MIN_VALUE : stat.min(),
                finalValues ? Long.MAX_VALUE : stat.max(),
                true,
                finalValues);
        if (raw == null) return null;
        values.put(stat.id(), raw);
      }
      if (values.size() != definition.stats().size()) return null;
      return new ModifierInstance(definition.id(), values);
    } catch (ArithmeticException ex) {
      return null;
    }
  }

  private String normalize(String text) {
    return text.trim().replaceAll("\\s+", " ");
  }

  /**
   * {@code SolarTextMapper}에서 사용하는 문제의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code lineNumber}: 행·숫자 ({@code int}).
   *   <li>{@code message}: 메시지 ({@code String}).
   * </ul>
   */
  public record Issue(int lineNumber, String message) {}

  /**
   * {@code SolarTextMapper}에서 사용하는 결과의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code mapped}: mapped ({@code boolean}).
   *   <li>{@code state}: 현재 아이템 또는 계산 상태 ({@code ItemState}).
   *   <li>{@code issues}: 문제목록 ({@code List<Issue>}).
   * </ul>
   *
   * <p>생성자·메서드:
   *
   * <ul>
   *   <li>{@code Result(mapped, state, issues)}: 전달받은 값으로 구성원을 초기화한다. 입력: {@code mapped}(mapped),
   *       {@code state}(상태), {@code issues}(문제목록).
   * </ul>
   */
  public record Result(boolean mapped, ItemState state, List<Issue> issues) {
    public Result {
      issues = List.copyOf(issues);
    }
  }
}
