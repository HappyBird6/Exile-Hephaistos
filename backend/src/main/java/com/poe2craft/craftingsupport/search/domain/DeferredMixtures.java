package com.poe2craft.craftingsupport.search.domain;

import com.poe2craft.shared.crafting.domain.BasicCurrencyState;
import com.poe2craft.shared.item.ItemState;
import com.poe2craft.shared.item.ModifierInstance;
import com.poe2craft.shared.probability.Fraction;
import java.math.BigInteger;
import java.util.*;

/**
 * 서로 배타적인 실행 분포 안에서 한 축의 정확한 혼합을 계산한다.
 *
 * <p>기존 계약: Exact one-axis mixtures inside a single mutually exclusive execution distribution.
 *
 * <p>필드·상수:
 *
 * <ul>
 *   <li>{@code VERSION}: 버전; 초기값 {@code "conditional-tier-orbit-mixture-expansion-v3"} ({@code
 *       String}).
 *   <li>{@code classes}: 동치류목록 ({@code BasicTransitionClasses}).
 *   <li>{@code decompositions}: decompositions ({@code Map<TierCell, Map<TierCell, Fraction>>}).
 *   <li>{@code originalCells}: 원본·셀목록 ({@code Set<TierCell>}).
 *   <li>{@code distributions}: distributions ({@code long}).
 *   <li>{@code mergedCells}: merged·셀목록 ({@code long}).
 *   <li>{@code mergedOrbitCells}: merged·교환가능계열·셀목록 ({@code long}).
 * </ul>
 *
 * <p>생성자·메서드:
 *
 * <ul>
 *   <li>{@code metrics()}: 측정값 값을 조회·구성한다. 반환: {@code Metrics}.
 *   <li>{@code DeferredMixtures(classes)}: 전달받은 값으로 구성원을 초기화한다. 입력: {@code classes}(동치류목록).
 *   <li>{@code compact(distribution)}: 압축여부 처리에서 {@code cursor.complete}, {@code cursor.step}을(를)
 *       사용한다. 입력: {@code distribution}(확률분포). 반환: {@code Map<DeferredItem, Fraction>}.
 *   <li>{@code start(distribution)}: 시작값의 입력에 따른 분기·결과를 처리한다. 입력: {@code distribution}(확률분포). 반환:
 *       {@code ExactMethodRunner.Compaction<DeferredItem>}.
 *   <li>{@code expand(distribution)}: 다음 상태 또는 분포 구간을 확장한다. 입력: {@code distribution}(확률분포). 반환:
 *       {@code Map<DeferredItem, Fraction>}.
 *   <li>{@code startExpansion(distribution)}: 시작값·확장 처리에서 {@code distribution.keySet}을(를) 사용한다. 입력:
 *       {@code distribution}(확률분포). 반환: {@code ExactMethodRunner.Compaction<DeferredItem>}. 사용하는
 *       예외: {@code IllegalArgumentException}.
 *   <li>{@code original(state)}: 원본 처리에서 {@code state.orbits}, {@code state.tiers}을(를) 사용한다. 입력:
 *       {@code state}(상태). 반환: {@code boolean}.
 *   <li>{@code expansionAxes(source)}: 확장·축목록 처리에서 {@code source.tiers}, {@code
 *       decompositions.get}을(를) 사용한다. 입력: {@code source}(출처). 반환: {@code
 *       List<List<ExpansionChoice>>}.
 *   <li>{@code withoutOrbit(source, profile)}: 교환가능계열을(를) 제외한 값을 구한다. 입력: {@code source}(출처),
 *       {@code profile}(특성). 반환: {@code DeferredItem}.
 *   <li>{@code withOrbit(rest, cell)}: 교환가능계열을(를) 반영한 값을 구한다. 입력: {@code rest}(rest), {@code
 *       cell}(셀). 반환: {@code DeferredItem}.
 *   <li>{@code replaceLaw(source, modifier, law)}: replace·분포 처리에서 {@code source.item}, {@code
 *       m.modifierId}을(를) 사용한다. 입력: {@code source}(출처), {@code modifier}(옵션), {@code law}(분포). 반환:
 *       {@code DeferredItem}.
 *   <li>{@code inOrbit(state, modifier)}: 입력·교환가능계열 처리에서 {@code state.orbits}, {@code
 *       orbit.representatives}을(를) 사용한다. 입력: {@code state}(상태), {@code modifier}(옵션). 반환: {@code
 *       boolean}.
 *   <li>{@code law(state, modifier)}: 분포 처리에서 {@code state.tiers}, {@code modifier.modifierId}을(를)
 *       사용한다. 입력: {@code state}(상태), {@code modifier}(옵션). 반환: {@code TierCell}.
 *   <li>{@code without(state, modifier)}: without 처리에서 {@code state.rolls}, {@code state.tiers}을(를)
 *       사용한다. 입력: {@code state}(상태), {@code modifier}(옵션). 반환: {@code DeferredItem}.
 *   <li>{@code replace(state, explicits)}: replace 처리에서 {@code state.item}, {@code
 *       i.snapshotId}을(를) 사용한다. 입력: {@code state}(상태), {@code explicits}(명시옵션목록). 반환: {@code
 *       BasicCurrencyState}.
 *   <li>{@code mix(slices, mass)}: mix 처리에서 {@code Comparator.comparing}, {@code slice.law}을(를)
 *       사용한다. 입력: {@code slices}(slices), {@code mass}(확률질량). 반환: {@code TierCell}.
 * </ul>
 *
 * <p>중첩 타입:
 *
 * <ul>
 *   <li>{@code Metrics}: {@code DeferredMixtures}에서 사용하는 측정값의 불변 값이다.
 *   <li>{@code Group}: {@code DeferredMixtures}에서 사용하는 그룹의 불변 값이다.
 *   <li>{@code Slice}: {@code DeferredMixtures}에서 사용하는 분할작업의 불변 값이다.
 *   <li>{@code Interval}: {@code DeferredMixtures}에서 사용하는 구간의 불변 값이다.
 *   <li>{@code Pipeline}: {@code DeferredMixtures} 내부의 Pipeline 처리를 맡는다.
 *   <li>{@code ExpansionChoice}: {@code DeferredMixtures}에서 사용하는 확장·선택의 불변 값이다.
 *   <li>{@code ExpansionCursor}: {@code DeferredMixtures} 내부의 확장·진행커서 처리를 맡는다.
 *   <li>{@code OrbitGroup}: {@code DeferredMixtures}에서 사용하는 교환가능계열·그룹의 불변 값이다.
 *   <li>{@code OrbitSlice}: {@code DeferredMixtures}에서 사용하는 교환가능계열·분할작업의 불변 값이다.
 *   <li>{@code OrbitCursor}: {@code DeferredMixtures} 내부의 교환가능계열·진행커서 처리를 맡는다.
 *   <li>{@code Cursor}: {@code DeferredMixtures} 내부의 진행커서 처리를 맡는다.
 * </ul>
 */
public final class DeferredMixtures {
  public static final String VERSION = "conditional-tier-orbit-mixture-expansion-v3";
  private final BasicTransitionClasses classes;
  // Generated posterior laws retain their decomposition into the original finite cells.
  private final Map<TierCell, Map<TierCell, Fraction>> decompositions = new HashMap<>();
  private final Set<TierCell> originalCells = new HashSet<>();
  private long distributions, mergedCells, mergedOrbitCells;

  /**
   * {@code DeferredMixtures}에서 사용하는 측정값의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code distributions}: distributions ({@code long}).
   *   <li>{@code mergedCells}: merged·셀목록 ({@code long}).
   *   <li>{@code generatedLaws}: 생성된·분포목록 ({@code int}).
   *   <li>{@code mergedOrbitCells}: merged·교환가능계열·셀목록 ({@code long}).
   * </ul>
   */
  public record Metrics(
      long distributions, long mergedCells, int generatedLaws, long mergedOrbitCells) {}

  public Metrics metrics() {
    return new Metrics(distributions, mergedCells, decompositions.size(), mergedOrbitCells);
  }

  public DeferredMixtures(BasicTransitionClasses classes) {
    this.classes = Objects.requireNonNull(classes);
  }

  /**
   * {@code DeferredMixtures}에서 사용하는 그룹의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code rest}: rest ({@code DeferredItem}).
   *   <li>{@code role}: 역할 ({@code BasicTransitionClasses.Role}).
   * </ul>
   */
  private record Group(DeferredItem rest, BasicTransitionClasses.Role role) {}

  /**
   * {@code DeferredMixtures}에서 사용하는 분할작업의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code source}: 출처 ({@code DeferredItem}).
   *   <li>{@code mass}: 확률질량 ({@code Fraction}).
   *   <li>{@code law}: 분포 ({@code TierCell}).
   * </ul>
   */
  private record Slice(DeferredItem source, Fraction mass, TierCell law) {}

  /**
   * {@code DeferredMixtures}에서 사용하는 구간의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code modifier}: 옵션 ({@code String}).
   *   <li>{@code stat}: 수치 ({@code String}).
   * </ul>
   */
  private record Interval(String modifier, String stat) {}

  public Map<DeferredItem, Fraction> compact(Map<DeferredItem, Fraction> distribution) {
    var cursor = start(distribution);
    while (!cursor.complete()) cursor.step(32);
    return cursor.result();
  }

  public ExactMethodRunner.Compaction<DeferredItem> start(
      Map<DeferredItem, Fraction> distribution) {
    return new Pipeline(distribution);
  }

  /**
   * {@code DeferredMixtures} 내부의 Pipeline 처리를 맡는다.
   *
   * <p>필드·상수:
   *
   * <ul>
   *   <li>{@code phase}: 단계 ({@code ExactMethodRunner.Compaction<DeferredItem>}).
   *   <li>{@code tiers}: 티어목록 ({@code boolean}).
   * </ul>
   *
   * <p>생성자·메서드:
   *
   * <ul>
   *   <li>{@code Pipeline(input)}: 전달받은 값으로 구성원을 초기화한다. 입력: {@code input}(입력).
   *   <li>{@code complete()}: 완료 값을 조회·구성한다. 반환: {@code boolean}.
   *   <li>{@code step(maxInputs)}: 계산 또는 실행을 한 단계 진행한다. 입력: {@code maxInputs}(최대값·입력목록). 사용하는 예외:
   *       {@code IllegalArgumentException}.
   *   <li>{@code result()}: 최종 또는 현재 계산 결과를 구성한다. 반환: {@code Map<DeferredItem, Fraction>}. 사용하는 예외:
   *       {@code IllegalStateException}.
   * </ul>
   */
  private final class Pipeline implements ExactMethodRunner.Compaction<DeferredItem> {
    ExactMethodRunner.Compaction<DeferredItem> phase;
    boolean tiers;

    Pipeline(Map<DeferredItem, Fraction> input) {
      distributions++;
      phase = new OrbitCursor(input);
    }

    public boolean complete() {
      return tiers && phase.complete();
    }

    public void step(int maxInputs) {
      if (maxInputs < 1) throw new IllegalArgumentException("Positive mixture slice required");
      if (!phase.complete()) phase.step(maxInputs);
      if (phase.complete() && !tiers) {
        phase = new Cursor(phase.result());
        tiers = true;
      }
    }

    public Map<DeferredItem, Fraction> result() {
      if (!complete()) throw new IllegalStateException("Partial mixture pipeline");
      return phase.result();
    }
  }

  /** Restore finite graph identities without discarding the conditional mixture weights. */
  public Map<DeferredItem, Fraction> expand(Map<DeferredItem, Fraction> distribution) {
    var cursor = startExpansion(distribution);
    while (!cursor.complete()) cursor.step(32);
    return cursor.result();
  }

  /** A slice emits at most maxInputs original-cell combinations, never a full Cartesian product. */
  public ExactMethodRunner.Compaction<DeferredItem> startExpansion(
      Map<DeferredItem, Fraction> distribution) {
    if (distribution.keySet().stream().allMatch(this::original)) {
      var result = Map.copyOf(distribution);
      return new ExactMethodRunner.Compaction<>() {
        public boolean complete() {
          return true;
        }

        public void step(int maxInputs) {
          if (maxInputs < 1)
            throw new IllegalArgumentException("Positive expansion slice required");
        }

        public Map<DeferredItem, Fraction> result() {
          return result;
        }
      };
    }
    return new ExpansionCursor(distribution);
  }

  private boolean original(DeferredItem state) {
    return state.orbits().values().stream().noneMatch(OrbitCell::mixed)
        && state.tiers().values().stream().noneMatch(decompositions::containsKey);
  }

  /**
   * {@code DeferredMixtures}에서 사용하는 확장·선택의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code mass}: 확률질량 ({@code Fraction}).
   *   <li>{@code transform}: transform ({@code java.util.function.UnaryOperator<DeferredItem>}).
   * </ul>
   */
  private record ExpansionChoice(
      Fraction mass, java.util.function.UnaryOperator<DeferredItem> transform) {}

  private List<List<ExpansionChoice>> expansionAxes(DeferredItem source) {
    var axes = new ArrayList<List<ExpansionChoice>>();
    for (var tier : source.tiers().entrySet()) {
      var basis = decompositions.get(tier.getValue());
      if (basis != null)
        axes.add(
            basis.entrySet().stream()
                .map(
                    atom ->
                        new ExpansionChoice(
                            atom.getValue(),
                            state -> replaceLaw(state, tier.getKey(), atom.getKey())))
                .toList());
    }
    for (var orbit : source.orbits().entrySet()) {
      if (orbit.getValue().mixed())
        axes.add(
            orbit.getValue().basis().entrySet().stream()
                .map(
                    atom ->
                        new ExpansionChoice(
                            atom.getValue(),
                            state -> withOrbit(withoutOrbit(state, orbit.getKey()), atom.getKey())))
                .toList());
    }
    return axes;
  }

  /**
   * {@code DeferredMixtures} 내부의 확장·진행커서 처리를 맡는다.
   *
   * <p>필드·상수:
   *
   * <ul>
   *   <li>{@code inputs}: 입력목록 ({@code Iterator<Map.Entry<DeferredItem, Fraction>>}).
   *   <li>{@code expanded}: 확장된 ({@code Map<DeferredItem, Fraction>}).
   *   <li>{@code current}: 현재 ({@code Map.Entry<DeferredItem, Fraction>}).
   *   <li>{@code axes}: 축목록 ({@code List<List<ExpansionChoice>>}).
   *   <li>{@code positions}: 위치목록 ({@code int[]}).
   *   <li>{@code complete}: 완료 ({@code boolean}).
   * </ul>
   *
   * <p>생성자·메서드:
   *
   * <ul>
   *   <li>{@code ExpansionCursor(distribution)}: 전달받은 값으로 구성원을 초기화한다. 입력: {@code
   *       distribution}(확률분포).
   *   <li>{@code complete()}: {@code complete} 값을 조회한다. 반환: {@code boolean}.
   *   <li>{@code result()}: 최종 또는 현재 계산 결과를 구성한다. 반환: {@code Map<DeferredItem, Fraction>}. 사용하는 예외:
   *       {@code IllegalStateException}.
   *   <li>{@code step(maxInputs)}: 계산 또는 실행을 한 단계 진행한다. 입력: {@code maxInputs}(최대값·입력목록). 사용하는 예외:
   *       {@code IllegalArgumentException}.
   * </ul>
   */
  private final class ExpansionCursor implements ExactMethodRunner.Compaction<DeferredItem> {
    final Iterator<Map.Entry<DeferredItem, Fraction>> inputs;
    final Map<DeferredItem, Fraction> expanded = new LinkedHashMap<>();
    Map.Entry<DeferredItem, Fraction> current;
    List<List<ExpansionChoice>> axes;
    int[] positions;
    boolean complete;

    ExpansionCursor(Map<DeferredItem, Fraction> distribution) {
      inputs = Map.copyOf(distribution).entrySet().iterator();
      complete = !inputs.hasNext();
    }

    public boolean complete() {
      return complete;
    }

    public Map<DeferredItem, Fraction> result() {
      if (!complete) throw new IllegalStateException("Partial original-cell expansion");
      return Map.copyOf(expanded);
    }

    public void step(int maxInputs) {
      if (maxInputs < 1) throw new IllegalArgumentException("Positive expansion slice required");
      for (int n = 0; n < maxInputs && !complete; n++) {
        if (current == null) {
          current = inputs.next();
          axes = expansionAxes(current.getKey());
          positions = new int[axes.size()];
        }
        var state = current.getKey();
        var mass = current.getValue();
        for (int axis = 0; axis < axes.size(); axis++) {
          var choice = axes.get(axis).get(positions[axis]);
          state = choice.transform().apply(state);
          mass = mass.multiply(choice.mass());
        }
        expanded.merge(state, mass, Fraction::add);
        boolean more = false;
        for (int axis = positions.length - 1; axis >= 0; axis--) {
          if (++positions[axis] < axes.get(axis).size()) {
            more = true;
            break;
          }
          positions[axis] = 0;
        }
        if (!more) current = null;
        complete = current == null && !inputs.hasNext();
      }
    }
  }

  private static DeferredItem withoutOrbit(DeferredItem source, String profile) {
    var removed = source.orbits().get(profile).representatives();
    var orbits = new HashMap<>(source.orbits());
    orbits.remove(profile);
    return new DeferredItem(
        replace(
            source.representative(),
            source.item().explicits().stream().filter(m -> !removed.contains(m)).toList()),
        source.rolls(),
        source.tiers(),
        orbits);
  }

  private static DeferredItem withOrbit(DeferredItem rest, OrbitCell cell) {
    var explicits = new ArrayList<>(rest.item().explicits());
    explicits.addAll(cell.representatives());
    var orbits = new HashMap<>(rest.orbits());
    orbits.put(cell.profile().id(), cell);
    return new DeferredItem(
        replace(rest.representative(), explicits), rest.rolls(), rest.tiers(), orbits);
  }

  /**
   * {@code DeferredMixtures}에서 사용하는 교환가능계열·그룹의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code rest}: rest ({@code DeferredItem}).
   *   <li>{@code profile}: 특성 ({@code OrbitCell.Profile}).
   *   <li>{@code occupied}: occupied ({@code int}).
   * </ul>
   */
  private record OrbitGroup(DeferredItem rest, OrbitCell.Profile profile, int occupied) {}

  /**
   * {@code DeferredMixtures}에서 사용하는 교환가능계열·분할작업의 불변 값이다.
   *
   * <p>필드·상수·record 구성요소:
   *
   * <ul>
   *   <li>{@code state}: 현재 아이템 또는 계산 상태 ({@code DeferredItem}).
   *   <li>{@code law}: 분포 ({@code OrbitCell}).
   *   <li>{@code mass}: 확률질량 ({@code Fraction}).
   * </ul>
   */
  private record OrbitSlice(DeferredItem state, OrbitCell law, Fraction mass) {}

  /**
   * {@code DeferredMixtures} 내부의 교환가능계열·진행커서 처리를 맡는다.
   *
   * <p>필드·상수:
   *
   * <ul>
   *   <li>{@code result}: 결과 ({@code LinkedHashMap<DeferredItem, Fraction>}).
   *   <li>{@code profiles}: 특성목록 ({@code TreeSet<String>}).
   *   <li>{@code scan}: 순회 ({@code Iterator<Map.Entry<DeferredItem, Fraction>>}).
   *   <li>{@code axes}: 축목록 ({@code Iterator<String>}).
   *   <li>{@code profile}: 특성 ({@code String}).
   *   <li>{@code groups}: 그룹목록 ({@code Map<OrbitGroup, List<OrbitSlice>>}).
   *   <li>{@code merging}: merging ({@code Iterator<Map.Entry<OrbitGroup, List<OrbitSlice>>>}).
   *   <li>{@code complete}: 완료 ({@code boolean}).
   * </ul>
   *
   * <p>생성자·메서드:
   *
   * <ul>
   *   <li>{@code OrbitCursor(input)}: 전달받은 값으로 구성원을 초기화한다. 입력: {@code input}(입력).
   *   <li>{@code complete()}: {@code complete} 값을 조회한다. 반환: {@code boolean}.
   *   <li>{@code result()}: 최종 또는 현재 계산 결과를 구성한다. 반환: {@code Map<DeferredItem, Fraction>}. 사용하는 예외:
   *       {@code IllegalStateException}.
   *   <li>{@code step(maxInputs)}: 계산 또는 실행을 한 단계 진행한다. 입력: {@code maxInputs}(최대값·입력목록). 사용하는 예외:
   *       {@code IllegalArgumentException}.
   *   <li>{@code advance()}: 허용된 계산량만큼 작업을 진행한다.
   * </ul>
   */
  private final class OrbitCursor implements ExactMethodRunner.Compaction<DeferredItem> {
    final LinkedHashMap<DeferredItem, Fraction> result;
    final TreeSet<String> profiles = new TreeSet<>();
    Iterator<Map.Entry<DeferredItem, Fraction>> scan;
    Iterator<String> axes;
    String profile;
    Map<OrbitGroup, List<OrbitSlice>> groups;
    Iterator<Map.Entry<OrbitGroup, List<OrbitSlice>>> merging;
    boolean complete;

    OrbitCursor(Map<DeferredItem, Fraction> input) {
      result = new LinkedHashMap<>(input);
      scan = result.entrySet().iterator();
      complete = input.size() < 2;
    }

    public boolean complete() {
      return complete;
    }

    public Map<DeferredItem, Fraction> result() {
      if (!complete) throw new IllegalStateException("Partial orbit mixture");
      return Collections.unmodifiableMap(result);
    }

    public void step(int maxInputs) {
      if (maxInputs < 1) throw new IllegalArgumentException("Positive orbit slice required");
      for (int n = 0; n < maxInputs && !complete; n++) advance();
    }

    void advance() {
      if (axes == null) {
        if (scan.hasNext()) {
          profiles.addAll(scan.next().getKey().orbits().keySet());
          return;
        }
        axes = profiles.iterator();
      }
      if (profile == null) {
        if (!axes.hasNext()) {
          complete = true;
          return;
        }
        profile = axes.next();
        groups = new LinkedHashMap<>();
        scan = result.entrySet().iterator();
        merging = null;
      }
      if (scan.hasNext()) {
        var entry = scan.next();
        var law = entry.getKey().orbits().get(profile);
        if (law != null && !entry.getValue().equals(Fraction.ZERO)) {
          var group =
              new OrbitGroup(withoutOrbit(entry.getKey(), profile), law.profile(), law.occupancy());
          groups
              .computeIfAbsent(group, ignored -> new ArrayList<>())
              .add(new OrbitSlice(entry.getKey(), law, entry.getValue()));
        }
        return;
      }
      if (merging == null) merging = groups.entrySet().iterator();
      if (merging.hasNext()) {
        var entry = merging.next();
        var slices = entry.getValue();
        if (slices.size() < 2) return;
        var mass = slices.stream().map(OrbitSlice::mass).reduce(Fraction.ZERO, Fraction::add);
        var law = new LinkedHashMap<OrbitCell, Fraction>();
        slices.forEach(s -> law.merge(s.law(), s.mass().divide(mass), Fraction::add));
        var mixed = withOrbit(entry.getKey().rest(), OrbitCell.mix(law));
        slices.forEach(s -> result.remove(s.state()));
        result.merge(mixed, mass, Fraction::add);
        mergedCells += slices.size() - 1;
        mergedOrbitCells += slices.size() - 1;
        return;
      }
      profile = null;
    }
  }

  private static DeferredItem replaceLaw(DeferredItem source, String modifier, TierCell law) {
    var fractured =
        source.item().explicits().stream()
            .filter(m -> m.modifierId().equals(modifier))
            .findFirst()
            .orElseThrow()
            .fractured();
    var rest = without(source, modifier);
    var representative = law.representative(fractured);
    var explicits = new ArrayList<>(rest.item().explicits());
    explicits.add(representative);
    var rolls = new HashMap<>(rest.rolls());
    var tiers = new HashMap<>(rest.tiers());
    if (law.variants().size() == 1) {
      var v = law.variants().getFirst();
      if (v.min() < v.max())
        rolls.put(v.modifierId(), new DeferredItem.Band(v.stat(), v.min(), v.max()));
    } else tiers.put(representative.modifierId(), law);
    return new DeferredItem(replace(rest.representative(), explicits), rolls, tiers, rest.orbits());
  }

  /**
   * {@code DeferredMixtures} 내부의 진행커서 처리를 맡는다.
   *
   * <p>필드·상수:
   *
   * <ul>
   *   <li>{@code result}: 결과 ({@code LinkedHashMap<DeferredItem, Fraction>}).
   *   <li>{@code families}: 옵션계열목록 ({@code TreeSet<String>}).
   *   <li>{@code scan}: 순회 ({@code Iterator<Map.Entry<DeferredItem, Fraction>>}).
   *   <li>{@code axes}: 축목록 ({@code Iterator<String>}).
   *   <li>{@code family}: 옵션계열 ({@code String}).
   *   <li>{@code groups}: 그룹목록 ({@code LinkedHashMap<Group, List<Slice>>}).
   *   <li>{@code merging}: merging ({@code Iterator<Map.Entry<Group, List<Slice>>>}).
   *   <li>{@code complete}: 완료 ({@code boolean}).
   * </ul>
   *
   * <p>생성자·메서드:
   *
   * <ul>
   *   <li>{@code Cursor(distribution)}: 전달받은 값으로 구성원을 초기화한다. 입력: {@code distribution}(확률분포).
   *   <li>{@code complete()}: {@code complete} 값을 조회한다. 반환: {@code boolean}.
   *   <li>{@code result()}: 최종 또는 현재 계산 결과를 구성한다. 반환: {@code Map<DeferredItem, Fraction>}. 사용하는 예외:
   *       {@code IllegalStateException}.
   *   <li>{@code step(maxInputs)}: 계산 또는 실행을 한 단계 진행한다. 입력: {@code maxInputs}(최대값·입력목록). 사용하는 예외:
   *       {@code IllegalArgumentException}.
   *   <li>{@code advance()}: 허용된 계산량만큼 작업을 진행한다.
   * </ul>
   */
  private final class Cursor implements ExactMethodRunner.Compaction<DeferredItem> {
    final LinkedHashMap<DeferredItem, Fraction> result;
    final TreeSet<String> families = new TreeSet<>();
    Iterator<Map.Entry<DeferredItem, Fraction>> scan;
    Iterator<String> axes;
    String family;
    LinkedHashMap<Group, List<Slice>> groups;
    Iterator<Map.Entry<Group, List<Slice>>> merging;
    boolean complete;

    Cursor(Map<DeferredItem, Fraction> distribution) {
      result = new LinkedHashMap<>(distribution);
      scan = result.entrySet().iterator();
      complete = distribution.size() < 2;
    }

    public boolean complete() {
      return complete;
    }

    public Map<DeferredItem, Fraction> result() {
      if (!complete) throw new IllegalStateException("Partial conditional mixture");
      return Collections.unmodifiableMap(result);
    }

    public void step(int maxInputs) {
      if (maxInputs < 1) throw new IllegalArgumentException("Positive mixture slice required");
      for (int n = 0; n < maxInputs && !complete; n++) advance();
    }

    void advance() {
      if (axes == null) {
        if (scan.hasNext()) {
          var state = scan.next().getKey();
          for (var modifier : state.item().explicits())
            if (!inOrbit(state, modifier) && modifier.values().size() == 1)
              families.add(classes.retainedRole(modifier).family());
          return;
        }
        axes = families.iterator();
      }
      if (family == null) {
        if (!axes.hasNext()) {
          complete = true;
          return;
        }
        family = axes.next();
        groups = new LinkedHashMap<>();
        scan = result.entrySet().iterator();
        merging = null;
      }
      if (scan.hasNext()) {
        var entry = scan.next();
        if (entry.getValue().equals(Fraction.ZERO)) return;
        var state = entry.getKey();
        for (var modifier : state.item().explicits()) {
          if (inOrbit(state, modifier) || modifier.values().size() != 1) continue;
          var role = classes.retainedRole(modifier);
          if (!role.family().equals(family)) continue;
          var law = law(state, modifier);
          // Validate both ends; compiled goal regions contain no internal observation cuts.
          if (law.variants().stream()
              .anyMatch(
                  v ->
                      !classes.retainedRole(v.item(v.min(), modifier.fractured())).equals(role)
                          || !classes
                              .retainedRole(v.item(v.max(), modifier.fractured()))
                              .equals(role))) continue;
          var key = new Group(without(state, modifier.modifierId()), role);
          groups
              .computeIfAbsent(key, ignored -> new ArrayList<>())
              .add(new Slice(state, entry.getValue(), law));
        }
        return;
      }
      if (merging == null) merging = groups.entrySet().iterator();
      if (merging.hasNext()) {
        var entry = merging.next();
        var slices = entry.getValue();
        if (slices.size() < 2) return;
        mergedCells += slices.size() - 1;
        var mass = slices.stream().map(Slice::mass).reduce(Fraction.ZERO, Fraction::add);
        var law = mix(slices, mass);
        if (!decompositions.containsKey(law) && !originalCells.contains(law)) {
          var basis = new LinkedHashMap<TierCell, Fraction>();
          for (var slice : slices) {
            if (!decompositions.containsKey(slice.law())) originalCells.add(slice.law());
            decompositions
                .getOrDefault(slice.law(), Map.of(slice.law(), Fraction.ONE))
                .forEach(
                    (atom, weight) ->
                        basis.merge(
                            atom, slice.mass().divide(mass).multiply(weight), Fraction::add));
          }
          if (!originalCells.contains(law)) decompositions.put(law, Map.copyOf(basis));
        }
        var group = entry.getKey();
        var representative = law.representative(group.role().fractured());
        var explicits = new ArrayList<>(group.rest().item().explicits());
        explicits.add(representative);
        var tiers = new HashMap<>(group.rest().tiers());
        tiers.put(representative.modifierId(), law);
        var mixed =
            new DeferredItem(
                replace(group.rest().representative(), explicits),
                group.rest().rolls(),
                tiers,
                group.rest().orbits());
        slices.forEach(slice -> result.remove(slice.source()));
        result.merge(mixed, mass, Fraction::add);
        return;
      }
      family = null;
    }
  }

  private static boolean inOrbit(DeferredItem state, ModifierInstance modifier) {
    return state.orbits().values().stream()
        .anyMatch(orbit -> orbit.representatives().contains(modifier));
  }

  private static TierCell law(DeferredItem state, ModifierInstance modifier) {
    var existing = state.tiers().get(modifier.modifierId());
    if (existing != null) return existing;
    var band = state.rolls().get(modifier.modifierId());
    var value = modifier.values().entrySet().iterator().next();
    return new TierCell(
        List.of(
            new TierCell.Variant(
                modifier.modifierId(),
                value.getKey(),
                band == null ? value.getValue() : band.min(),
                band == null ? value.getValue() : band.max(),
                Fraction.ONE)));
  }

  private static DeferredItem without(DeferredItem state, String modifier) {
    var rolls = new HashMap<>(state.rolls());
    var tiers = new HashMap<>(state.tiers());
    rolls.remove(modifier);
    tiers.remove(modifier);
    return new DeferredItem(
        replace(
            state.representative(),
            state.item().explicits().stream()
                .filter(m -> !m.modifierId().equals(modifier))
                .toList()),
        rolls,
        tiers,
        state.orbits());
  }

  private static BasicCurrencyState replace(
      BasicCurrencyState state, List<ModifierInstance> explicits) {
    var i = state.item();
    return new BasicCurrencyState(
        new ItemState(
                i.snapshotId(),
                i.baseItemId(),
                i.itemLevel(),
                i.rarity(),
                i.implicits(),
                explicits,
                i.conditions(),
                i.augmentSockets(),
                i.catalystQuality())
            .withAugments(i.installedAugments())
            .withEquipmentQuality(i.equipmentQuality())
            .withQualityInfused(i.qualityInfused()),
        state.provenance());
  }

  private static TierCell mix(List<Slice> slices, Fraction mass) {
    var events =
        new TreeMap<Interval, TreeSet<BigInteger>>(
            Comparator.comparing(Interval::modifier).thenComparing(Interval::stat));
    for (var slice : slices)
      for (var variant : slice.law().variants()) {
        var points =
            events.computeIfAbsent(
                new Interval(variant.modifierId(), variant.stat()), ignored -> new TreeSet<>());
        points.add(BigInteger.valueOf(variant.min()));
        points.add(BigInteger.valueOf(variant.max()).add(BigInteger.ONE));
      }
    var variants = new ArrayList<TierCell.Variant>();
    for (var event : events.entrySet()) {
      var boundaries = new ArrayList<>(event.getValue());
      for (int n = 0; n + 1 < boundaries.size(); n++) {
        var first = boundaries.get(n);
        var end = boundaries.get(n + 1);
        var density = Fraction.ZERO;
        for (var slice : slices)
          for (var v : slice.law().variants())
            if (v.modifierId().equals(event.getKey().modifier())
                && v.stat().equals(event.getKey().stat())
                && BigInteger.valueOf(v.min()).compareTo(first) <= 0
                && BigInteger.valueOf(v.max()).compareTo(first) >= 0)
              density =
                  density.add(
                      slice
                          .mass()
                          .multiply(v.probability())
                          .divide(mass)
                          .divide(new Fraction(v.size(), BigInteger.ONE)));
        if (!density.equals(Fraction.ZERO))
          variants.add(
              new TierCell.Variant(
                  event.getKey().modifier(),
                  event.getKey().stat(),
                  first.longValueExact(),
                  end.subtract(BigInteger.ONE).longValueExact(),
                  density.multiply(new Fraction(end.subtract(first), BigInteger.ONE))));
      }
    }
    return new TierCell(variants);
  }
}
