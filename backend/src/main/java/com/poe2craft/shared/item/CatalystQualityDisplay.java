package com.poe2craft.shared.item;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 원래 수치·가중치를 바꾸지 않고 기폭제 효과를 표시용 수치에 반영한다.
 *
 * <p>기존 계약: Bounded display projection. Stored values, source ranges and weights are never scaled.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code VERSION}: 버전; 초기값 {@code "catalyst-quality-display-fixed-level-v3"} ({@code
 *       String}).
 *   <li>{@code INTEGER_STATS}: 수치목록 ({@code Set<String>}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code CatalystQualityDisplay()}: 외부 인스턴스 생성이 필요 없는 유틸리티 생성자다.
 *   <li>{@code describe(state, catalog)}: describe 처리에서 {@code Stream.concat}, {@code
 *       state.implicits}을(를) 사용한다. 입력: {@code state}(상태), {@code catalog}(카탈로그). 반환: {@code
 *       List<Projection>}. 사용하는 예외: {@code IllegalArgumentException}.
 *   <li>{@code projectStages(modifier, definition, state)}: Stages을(를) 투영한다. 입력: {@code
 *       modifier}(옵션), {@code definition}(정의), {@code state}(상태). 반환: {@code Projection}.
 *   <li>{@code project(m, d, state)}: 투영 처리에서 {@code state.catalystQuality}, {@code
 *       BasicJewel.supported}을(를) 사용한다. 입력: {@code m}(m), {@code d}(d), {@code state}(상태). 반환:
 *       {@code Projection}.
 *   <li>{@code projectJewel(m, d, state)}: 주얼을(를) 투영한다. 입력: {@code m}(m), {@code d}(d), {@code
 *       state}(상태). 반환: {@code Projection}.
 * </ul>
 *
 * <p>중첩 타입:
 *
 * <ul>
 *   <li>{@code Projection}: {@code CatalystQualityDisplay}에서 사용하는 투영의 불변 값이다.
 * </ul>
 */
public final class CatalystQualityDisplay {
  public static final String VERSION = "catalyst-quality-display-fixed-level-v3";
  // Reviewed whole-number display units only. Other source units and skill levels require verified
  // clipboard bindings;
  // a matching tag alone does not prove scalable integer display units.
  private static final Set<String> INTEGER_STATS =
      Set.of(
          "base_maximum_life",
          "base_maximum_mana",
          "base_maximum_energy_shield",
          "base_evasion_rating",
          "additional_strength",
          "additional_dexterity",
          "additional_intelligence",
          "additional_all_attributes",
          "base_fire_damage_resistance_%",
          "base_cold_damage_resistance_%",
          "base_lightning_damage_resistance_%",
          "base_chaos_damage_resistance_%",
          "base_resist_all_elements_%",
          "spell_damage_+%",
          "fire_damage_+%",
          "cold_damage_+%",
          "lightning_damage_+%",
          "chaos_damage_+%",
          "physical_damage_reduction_rating_+%",
          "maximum_energy_shield_+%",
          "evasion_rating_+%",
          "base_cast_speed_+%",
          "display_cast_speed_percent");

  private CatalystQualityDisplay() {}

  public static List<Projection> describe(ItemState state, ItemCatalog catalog) {
    if (!new ItemStateValidator(catalog).validate(state).isEmpty())
      throw new IllegalArgumentException("Unsupported state for quality display");
    return java.util.stream.Stream.concat(state.implicits().stream(), state.explicits().stream())
        .map(m -> projectStages(m, catalog.find(m.modifierId()).orElseThrow(), state))
        .toList();
  }

  private static Projection projectStages(
      ModifierInstance modifier, ModifierDefinition definition, ItemState state) {
    if (state.sanctification() == null) return project(modifier, definition, state);
    var values = new java.util.TreeMap<String, Long>();
    modifier
        .values()
        .keySet()
        .forEach(
            id ->
                values.put(
                    id,
                    QualitySanctification.value(
                            state,
                            modifier,
                            id,
                            definition.layer() == ModifierDefinition.Layer.IMPLICIT)
                        .longValueExact()));
    var projected =
        project(
            new ModifierInstance(
                modifier.modifierId(), values, modifier.fractured(), modifier.crafted()),
            definition,
            state);
    return new Projection(
        modifier.modifierId(), modifier.values(), projected.displayedValues(), projected.status());
  }

  private static Projection project(ModifierInstance m, ModifierDefinition d, ItemState state) {
    CatalystQuality quality = state.catalystQuality();
    if (BasicJewel.supported(state.baseItemId())) return projectJewel(m, d, state);
    if (quality == null)
      return new Projection(m.modifierId(), m.values(), m.values(), "NO_TYPED_QUALITY");
    if (m.values().containsKey("local_maximum_quality_+") || d.tags().contains("unscalable"))
      return new Projection(m.modifierId(), m.values(), m.values(), "UNSCALABLE");
    if (!quality.type().matches(d.tags()))
      return new Projection(m.modifierId(), m.values(), m.values(), "NO_MATCH");
    boolean ironImplicit =
        d.id().equals("iron-ring:implicit:added-physical-damage-to-attacks")
            && m.values()
                .keySet()
                .equals(
                    Set.of(
                        "attack_minimum_added_physical_damage",
                        "attack_maximum_added_physical_damage"));
    boolean bound = ModifierClipboardText.hasVerifiedValues(d);
    boolean reviewed =
        bound
            || ironImplicit
            || ReviewedRings.reviewedImplicit(d)
            || ReviewedAmulets.reviewedImplicit(d)
            || (d.id().startsWith("sapphire:") && d.stats().size() == 1)
            || ((d.weight() > 0 || d.id().equals(SapphireJewel.CAST_SPEED_ID))
                && d.stats().size() == 1
                && INTEGER_STATS.contains(d.stats().getFirst().id()));
    if (!reviewed
        || (!bound
            && (d.stats().stream().anyMatch(s -> s.min() < 0)
                || m.values().values().stream().anyMatch(v -> v < 0))))
      return new Projection(m.modifierId(), m.values(), m.values(), "UNREVIEWED_NUMERIC_SEMANTICS");
    boolean fixedAmuletSpellLevel =
        switch (d.id()) {
          case "amulet:suffix:of-the-mage",
              "amulet:suffix:of-the-enchanter",
              "amulet:suffix:of-the-sorcerer" ->
              true;
          default -> false;
        };
    var scaled = new java.util.TreeMap<String, Long>();
    m.values()
        .forEach(
            (id, value) -> {
              var numerator =
                  BigInteger.valueOf(value).multiply(BigInteger.valueOf(100L + quality.amount()));
              var denominator = BigInteger.valueOf(100);
              scaled.put(
                  id,
                  fixedAmuletSpellLevel
                      ? numerator.divide(denominator).longValueExact()
                      : QualityRoundingPolicy.roundRatio(numerator, denominator));
            });
    return new Projection(m.modifierId(), m.values(), scaled, "SCALED_INTEGER");
  }

  private static Projection projectJewel(
      ModifierInstance m, ModifierDefinition d, ItemState state) {
    if (d.tags().contains("unscalable"))
      return new Projection(m.modifierId(), m.values(), m.values(), "UNSCALABLE");
    var q = state.catalystQuality();
    int quality = q != null && q.type().matches(d.tags()) ? q.amount() : 0;
    long effect = BasicJewel.effect(state, d.affixType());
    if (quality == 0 && effect == 0)
      return new Projection(
          m.modifierId(), m.values(), m.values(), q == null ? "NO_TYPED_QUALITY" : "NO_MATCH");
    var displayed = new java.util.TreeMap<String, Long>();
    m.values()
        .forEach(
            (id, value) ->
                displayed.put(
                    id,
                    QualityRoundingPolicy.roundRatio(
                        BigInteger.valueOf(value)
                            .multiply(BigInteger.valueOf(100L + quality))
                            .multiply(BigInteger.valueOf(100L + effect)),
                        BigInteger.valueOf(10000))));
    return new Projection(
        m.modifierId(),
        m.values(),
        displayed,
        effect == 0 ? "SCALED_INTEGER" : "JEWEL_EFFECT_AND_QUALITY_PROVISIONAL");
  }

  /**
   * {@code CatalystQualityDisplay}에서 사용하는 투영의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code modifierId}: 실제 부여된 옵션 정의 식별자 ({@code String}).
   *   <li>{@code originalValues}: 원본·값목록 ({@code Map<String, Long>}).
   *   <li>{@code displayedValues}: displayed·값목록 ({@code Map<String, Long>}).
   *   <li>{@code status}: 현재 처리 상태 ({@code String}).
   * </ul>
   *
   * <p>생성자·메서드:
   *
   * <ul>
   *   <li>{@code Projection(modifierId, originalValues, displayedValues, status)}: 전달받은 값으로 구성원을
   *       초기화한다. 입력: {@code modifierId}(옵션·식별자), {@code originalValues}(원본·값목록), {@code
   *       displayedValues}(displayed·값목록), {@code status}(상태).
   * </ul>
   */
  public record Projection(
      String modifierId,
      Map<String, Long> originalValues,
      Map<String, Long> displayedValues,
      String status) {
    public Projection {
      originalValues = Map.copyOf(originalValues);
      displayedValues = Map.copyOf(displayedValues);
    }
  }
}
