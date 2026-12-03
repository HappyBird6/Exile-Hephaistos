package com.poe2craft.craftingsupport.testroutes.application;

import com.poe2craft.shared.item.*;
import java.util.*;

/** 목표 밖의 일반 티어들이 모든 후속 추첨·제거·목표 평가에서 동등할 때, 경로 분포의 키에서만 묶는다. 실제 예시에는 원래 아이템을 유지한다. */
final class RecipeStateGroups {
  /** 같은 쪽·배타 계열·태그·수치 구성의 옵션은 같은 후보를 막는다. Divine 사용 자격과 절사의 징조의 제거 순위를 구분한다. */
  private record Equivalent(
      ModifierDefinition.AffixType side,
      Set<String> families,
      Set<String> tags,
      String stat,
      boolean rerollable,
      int removalLevel) {}

  /** 각 동등 클래스의 실제 대표 옵션을 상태 비교에만 사용한다. */
  private final Map<String, ModifierInstance> representatives = new HashMap<>();

  /** 중간 엑잘 이후에는 아직 절사가 열릴 수 있어 실제 제거 레벨까지 동일해야 한다. */
  private final Map<String, ModifierInstance> fillRepresentatives = new HashMap<>();

  private final Map<String, ModifierInstance> fillDummies =
      Collections.unmodifiableMap(fillRepresentatives);

  /** 예약한 뼈가 이미 적용되고 공개 티어가 한 종류로 결정된 뒤, 목표 수치에 관여하지 않는 더미의 비교용 대표다. */
  private final Map<String, ModifierInstance> terminalDummies = new HashMap<>();

  /** A recovery policy observes whether this particular modifier survived a replacement. */
  void distinguish(String id) {
    representatives
        .entrySet()
        .removeIf(e -> e.getKey().equals(id) || e.getValue().modifierId().equals(id));
    fillRepresentatives
        .entrySet()
        .removeIf(e -> e.getKey().equals(id) || e.getValue().modifierId().equals(id));
    terminalDummies
        .entrySet()
        .removeIf(e -> e.getKey().equals(id) || e.getValue().modifierId().equals(id));
  }

  /** 제왕 추첨에 공유하는 읽기 전용 분류다. 카탈로그 초기화가 끝나면 모든 조회가 이 뷰를 재사용한다. */
  private final Map<String, ModifierInstance> finishingDummies =
      Collections.unmodifiableMap(terminalDummies);

  /** 수치·품질·제작 한도에 관여하는 옵션은 그대로 둔다. 임시 품질 상한을 절사할 때는 L 목표에도 제거 레벨 차이를 보존한다. */
  RecipeStateGroups(
      ItemCatalog catalog,
      RouteCards.Card card,
      Set<String> targets,
      boolean presenceOnly,
      Set<String> numericStats,
      boolean qualityWhittling) {
    if ((!presenceOnly && numericStats == null)
        || BasicJewel.supportedCrafting(catalog.base().id())) return;
    boolean hasWhittling =
        card.options().stream()
            .flatMap(o -> o.tiers().values().stream())
            .flatMap(List::stream)
            .anyMatch(
                s ->
                    (s.label().equals("B") || s.label().equals("A"))
                        && (qualityWhittling || s.frequency() != RouteCards.Frequency.L));
    var goalFamilies = new HashSet<String>();
    var goalStats = new HashSet<String>();
    for (String id : targets) {
      var target = catalog.find(id).orElseThrow();
      goalFamilies.addAll(target.familyIds());
      for (var stat : target.stats()) goalStats.add(target.goalSource(stat));
    }
    record Terminal(ModifierDefinition.AffixType side, boolean rerollable) {}
    var terminal = new HashMap<Terminal, ModifierInstance>();
    var first = new HashMap<Equivalent, ModifierInstance>();
    var fillClasses = new HashMap<Equivalent, ModifierInstance>();
    for (var d : catalog.modifiers().values()) {
      if (d.layer() != ModifierDefinition.Layer.EXPLICIT
          || d.weight() <= 0
          || d.stats().size() != 1
          || d.familyIds().isEmpty()
          || targets.contains(d.id())
          || ModifierMagnitudes.provider(d)) continue;
      var stat = d.stats().getFirst();
      if (!presenceOnly && numericStats.contains(stat.id())) continue;
      var mod = new ModifierInstance(d.id(), Map.of(stat.id(), stat.min()));
      if (AugmentCraftingRules.crafted(mod, catalog)
          || !QualitySanctification.targets(mod, catalog).contains(stat.id())) continue;
      if (Collections.disjoint(goalFamilies, d.familyIds())
          && !goalStats.contains(d.goalSource(stat))
          && (presenceOnly || !numericStats.contains(d.goalSource(stat)))) {
        var finish = new Terminal(d.affixType(), stat.max() > stat.min());
        terminalDummies.put(d.id(), terminal.computeIfAbsent(finish, ignored -> mod));
      }
      if (!goalStats.contains(d.goalSource(stat))
          && (presenceOnly || !numericStats.contains(d.goalSource(stat)))) {
        var fillKey =
            new Equivalent(
                d.affixType(),
                d.familyIds(),
                d.tags(),
                stat.id(),
                stat.max() > stat.min(),
                d.requiredItemLevel());
        fillRepresentatives.put(d.id(), fillClasses.computeIfAbsent(fillKey, ignored -> mod));
      }
      var key =
          new Equivalent(
              d.affixType(),
              d.familyIds(),
              d.tags(),
              stat.id(),
              stat.max() > stat.min(),
              hasWhittling ? d.requiredItemLevel() : 0);
      representatives.put(d.id(), first.computeIfAbsent(key, k -> mod));
    }
  }

  Map<String, ModifierInstance> fillDummies() {
    return fillDummies;
  }

  /** 마지막 수치 조정 또는 첫 카오스 전 소모에만 쓰는 제왕의 비목표 후보 분류다. 실물 예시는 해당 추첨 풀에서 선택한다. */
  Map<String, ModifierInstance> finishingDummies() {
    return finishingDummies;
  }

  /** 마지막 공개·수치 변경의 비교 키에서만 더미를 바꾼다. 합칠 수 있는 더미가 없으면 null이다. */
  ItemState terminalKey(ItemState item) {
    List<ModifierInstance> mods = null;
    for (int i = 0; i < item.explicits().size(); i++) {
      var current = item.explicits().get(i);
      if (current.crafted() || current.fractured()) continue;
      var substitute = terminalDummies.get(current.modifierId());
      if (substitute == null) continue;
      if (mods == null) mods = new ArrayList<>(item.explicits());
      mods.set(i, substitute);
    }
    return mods == null ? null : withAffixes(item, item.rarity(), mods);
  }

  /** 장착·품질·훼손 상태와 시작 분열을 보존하는 동등성 키를 만든다. 교체·보호 판단과 출력은 이 키로 실행하지 않는다. */
  ItemState key(ItemState item) {
    if (representatives.isEmpty() || !item.desecrated().isEmpty()) return item;
    List<ModifierInstance> normalized = null;
    for (int i = 0; i < item.explicits().size(); i++) {
      var current = item.explicits().get(i);
      if (current.fractured() || current.crafted()) continue;
      var substitute = representatives.get(current.modifierId());
      if (substitute == null || substitute.equals(current)) continue;
      if (normalized == null) normalized = new ArrayList<>(item.explicits());
      normalized.set(i, substitute);
    }
    if (normalized == null) return item;
    return withAffixes(item, item.rarity(), normalized);
  }

  /** 비교에 사용하는 희귀도와 명시 속성만 교체한다. 저장 및 응답에 넣는 실제 제작 상태는 원본을 사용한다. */
  static ItemState withAffixes(
      ItemState item, ItemState.Rarity rarity, List<ModifierInstance> explicits) {
    return new ItemState(
        item.snapshotId(),
        item.baseItemId(),
        item.itemLevel(),
        rarity,
        item.implicits(),
        explicits,
        item.conditions(),
        item.augmentSockets(),
        item.catalystQuality(),
        item.desecrated(),
        item.equipmentQuality(),
        item.observations(),
        item.sanctification(),
        item.installedAugments(),
        item.qualityInfused());
  }
}
