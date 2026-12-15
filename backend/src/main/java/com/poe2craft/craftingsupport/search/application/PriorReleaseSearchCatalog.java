package com.poe2craft.craftingsupport.search.application;

import com.poe2craft.craftingsupport.goal.application.GoalFilterService;
import com.poe2craft.craftingsupport.goal.domain.GoalCatalogIndex;
import com.poe2craft.craftingsupport.goal.domain.GoalDefinitions;
import com.poe2craft.shared.crafting.domain.BasicCurrencyState;
import com.poe2craft.shared.crafting.domain.QualityCapChangePolicy;
import com.poe2craft.shared.crafting.domain.WorkbenchCurrency;
import com.poe2craft.shared.crafting.domain.WorkbenchDefinitions;
import com.poe2craft.shared.crafting.domain.WorkbenchSimulator;
import com.poe2craft.shared.item.ItemCatalog;
import com.poe2craft.shared.item.ModifierDefinition;
import com.poe2craft.shared.json.BundledJson;
import com.poe2craft.shared.ruleset.SealedResources;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** 이전 배포 시점의 카탈로그와 모델을 저장 결과 읽기에만 사용한다. */
public final class PriorReleaseSearchCatalog {
  private static final String V10_4964 =
      "reviewed-equipment-1.0-v3-f1d4dbc88e3a85bc84377ec0860512630a1d586c2c254a3033a0098b7cc0d318";

  /** 유산 룬 효과 갱신 전의 자동 제작 결과에 사용한 정의와 모델을 읽는다. */
  private static final class Release4964Archive {
    static final Archive VALUE =
        load(
            V10_4964,
            "4964437e",
            "b5a49e902ecce260caea2d980249e0424f723bb6f9d1a79d19c97f6b369db15d");
  }

  private static final String V10_960a =
      "reviewed-equipment-1.0-v3-c320c8dec03e61e3db02e525a6be3413ce6692fbc543b79fbb0580d8456a0e14";

  /** 유산 룬 귀속 변경 전의 자동 제작 결과에 사용한 정의와 모델을 읽는다. */
  private static final class Release960aArchive {
    static final Archive VALUE =
        load(
            V10_960a,
            "960ad67f",
            "1750e96aab7bdda0dd144aec4a51c99e8ad1e4ff78a20ffe66c523e7900cdb62");
  }

  private static final String V10_98ed =
      "reviewed-equipment-1.0-v3-95041964ecce6682582f735a4f6ae9d548d76e6c8d4ea4c508904a4659614cf5";

  /** 유산 룬 효과 변경 전의 자동 제작 결과에 사용한 정의와 모델을 읽는다. */
  private static final class Release98edArchive {
    static final Archive VALUE =
        load(
            V10_98ed,
            "98edb8c9",
            "7640b69bc39eadca417db28bb918f1dfbd64dcd374f4cfb17d54b672cf32a619");
  }

  private static final String V10_1283 =
      "reviewed-equipment-1.0-v3-81751b33ec062ef8951ca7b8538bdafffe89ff44e43c0a430f950365697b9a3b";

  /** 드러내기 풀 확장 전의 자동 제작 결과에 사용한 정의와 모델을 읽는다. */
  private static final class Release1283Archive {
    static final Archive VALUE =
        load(
            V10_1283,
            "12839c87",
            "9cbe633fce5e6cfbdf5867205e0caae68a7393ac2b7cb1fd18722e2dfda164e3");
  }

  private static final String V10_2B35 =
      "reviewed-equipment-1.0-v3-26252d5f677c8677961e356f2845bd84b380f4fb3723e091785daf89ae7ad63c";

  /** 신규 베이스 등록 직전의 자동 제작 결과를 원래 카탈로그로 읽는다. */
  private static final class Release2b35Archive {
    static final Archive VALUE =
        load(
            V10_2B35,
            "2b35a77d",
            "f16d2d1ec676bb5a420ffc3b0ea94fc6d2d825e011e7a9ee06f70d22ce25cb1c");
  }

  // 일반 옵션 풀을 개방하기 전에 사용한 1.0 규칙 식별자.
  private static final String V10_E119 =
      "reviewed-equipment-1.0-v3-20ce2ffe843b17996f104fcb2f1c5c6bc3e6e6e58c0a7e4ae37a14bc8651335c";

  /** 일반 옵션 풀 반영 전의 자료를 과거 자동 제작 결과 조회에 사용한다. */
  private static final class ReleaseE119Archive {
    static final Archive VALUE =
        load(
            V10_E119,
            "e119cd4a",
            "8bb94822f447b59d27231f4e1b9753a167a603781b85b9eb42204a3af056ef40");
  }

  // Hotfix 8 베이스 데이터 반영 직전의 배포 규칙 식별자.
  private static final String V10_DC610C26 =
      "reviewed-equipment-1.0-v3-b4aea88d34f66bea1428294c160df1f5e908f3637b84fe0e06fb646ab93118cd";

  /** dc610c26 서버에서 추출한 카탈로그와 제작 모델을 첫 조회 시 검증한다. */
  private static final class ReleaseDc610c26Archive {
    static final Archive VALUE =
        load(
            V10_DC610C26,
            "dc610c26",
            "fbf3bdedf882fb73b096ae08b2d5b78bf4881dea2904e6ebc5de489d97b1768c");
  }

  // bd7f5fad와 3b59b9a5는 생명의 가지의 유산 변경 이전의 공통 규칙을 사용한다.
  private static final String V10_BD7F =
      "reviewed-equipment-1.0-v3-339dee8a08ef3a793ea43a80757229221f8db642e3cb476893260df351bb4e0a";

  private static final String V10_2412 =
      "reviewed-equipment-1.0-v2-f1a29f4d0f5ec5f36bdfbc580b732ab93b91e3d7e9168bd801e162a31bba5aec";

  private static final class Release2412Archive {
    static final Archive VALUE =
        load(V10_2412, "2412", "52fc305c11558692962b7cfd9109c5ce41e71c2db8b7265947b3bfc3cc93e276");
  }

  private static final String V055 =
      "reviewed-equipment-0.5.5-v21-ee26977899f4158a9a39f61c21e037bdaca15f5202b08b227c964e2a0281abe6";
  private static final String V10_EC73 =
      "reviewed-equipment-1.0-v1-56d9a8aed609909474ec07ce26bf87c94518f320565e0d0d8c99e6e8d4f9d802";
  // 9a9ca574와 5277c40c가 같은 카탈로그와 규칙 식별자를 사용한다.
  private static final String V10_9A9C =
      "reviewed-equipment-1.0-v2-d5ad0dd9295431c31ecdc174d026e74cdd7d8adfdb03ab124a0fb6c336788068";
  private static final String V10_23DE =
      "reviewed-equipment-1.0-v2-8b0f4e857f53a28bbe4535d200caa610de83ba71f492aa3b14ff06a3b0d24fac";

  private PriorReleaseSearchCatalog() {}

  /** 최초 조회 시 해당 배포본의 자료만 읽고 무결성을 검사한다. */
  private static final class V055Archive {
    static final Archive VALUE =
        load(V055, "798d", "f7ac6d5a8e2fb1f05e72f85d2421a0ee97bf2c4379ba372a479262dcdea6f8be");
  }

  private static final class ReleaseEc73Archive {
    static final Archive VALUE =
        load(V10_EC73, "ec73", "756d0e6b3c89c67c030ff8b6bb8b4a1f00988f4b622152631e92a01ad4b83798");
  }

  private static final class Release9a9cArchive {
    static final Archive VALUE =
        load(V10_9A9C, "9a9c", "6b95db1bc60a481df66a2b4e7e28bb45c192a8a7931640009b64bd9d7b546a14");
  }

  private static final class Release23deArchive {
    static final Archive VALUE =
        load(V10_23DE, "23de", "43f74faf2da2c960c3df66c2f20553525b1273cc4ba1dd0673fd8dbf404f55cf");
  }

  /** 구버전 요청이 들어올 때만 bd7f5fad에서 보관한 규칙과 카탈로그를 읽는다. */
  private static final class ReleaseBd7fArchive {
    static final Archive VALUE =
        load(V10_BD7F, "bd7f", "0094909f3b73d48122d040529c6b6232e400dae7164f0f1b938f1be1e6836277");
  }

  /** 저장 요청의 규칙 식별자가 실제로 보관한 배포본 중 하나인지 확인한다. */
  public static boolean supports(MethodSearchProtocol.Create request) {
    if (request == null || request.start() == null || request.start().provenance() == null)
      return false;
    var identity = request.start().provenance().rulesetIdentity();
    return V055.equals(identity)
        || V10_EC73.equals(identity)
        || V10_9A9C.equals(identity)
        || V10_23DE.equals(identity)
        || V10_2412.equals(identity)
        || V10_BD7F.equals(identity)
        || V10_DC610C26.equals(identity)
        || V10_E119.equals(identity)
        || V10_2B35.equals(identity)
        || V10_1283.equals(identity)
        || V10_98ed.equals(identity)
        || V10_960a.equals(identity)
        || V10_4964.equals(identity);
  }

  /** 원본 출처, 베이스·스냅샷, 목표 판본을 확인한 뒤 당시의 표시 자료를 반환한다. */
  public static Display open(MethodSearchProtocol.Create request) {
    var provenance = request.start().provenance();
    var archive =
        switch (provenance.rulesetIdentity()) {
          case V055 -> V055Archive.VALUE;
          case V10_EC73 -> ReleaseEc73Archive.VALUE;
          case V10_9A9C -> Release9a9cArchive.VALUE;
          case V10_23DE -> Release23deArchive.VALUE;
          case V10_2412 -> Release2412Archive.VALUE;
          case V10_BD7F -> ReleaseBd7fArchive.VALUE;
          case V10_DC610C26 -> ReleaseDc610c26Archive.VALUE;
          case V10_E119 -> ReleaseE119Archive.VALUE;
          case V10_2B35 -> Release2b35Archive.VALUE;
          case V10_4964 -> Release4964Archive.VALUE;
          case V10_960a -> Release960aArchive.VALUE;
          case V10_98ed -> Release98edArchive.VALUE;
          case V10_1283 -> Release1283Archive.VALUE;
          default -> throw new IllegalArgumentException("Unarchived ruleset");
        };
    var item = request.start().item();
    var entry = archive.source().execution().get(item.baseItemId());
    if (entry == null
        || !entry.provenance().equals(provenance)
        || !entry.catalog().metadata().snapshotId().equals(item.snapshotId())
        || !archive.source().goalVersion().equals(request.goal().catalogVersion()))
      throw new IllegalArgumentException("Archived catalog identity differs");
    var source = archive.source();
    return new Display(
        entry.catalog().expand(source.modifiers()),
        source.models().get(entry.model()).expand(source.workbenchDefinitions()),
        archive.goals());
  }

  /** 과거 목표 인덱스만 다르고 실행 정보가 완전히 같은 0.5.5 베이스를 읽는다. */
  public static Display shared055Execution(BasicCurrencyState start, GoalFilterService goals) {
    var source = V055Archive.VALUE.source();
    var item = start.item();
    var entry = source.execution().get(item.baseItemId());
    var p = start.provenance();
    var expected =
        new BasicCurrencyState.Provenance(
            V055,
            p.catalogDigest(),
            p.modelVersion(),
            p.ruleVersion(),
            p.ledgerVersion(),
            p.weightPolicy(),
            p.sourceUrl(),
            p.retrievedAt(),
            p.rawSha256(),
            p.detailsSha256());
    if (entry == null
        || !entry.provenance().equals(expected)
        || !entry.catalog().metadata().snapshotId().equals(item.snapshotId()))
      throw new IllegalArgumentException("Archived execution identity differs");
    return new Display(
        entry.catalog().expand(source.modifiers()),
        source.models().get(entry.model()).expand(source.workbenchDefinitions()),
        goals.forHistoricalDisplay());
  }

  /** 배포본의 봉인과 목표 카탈로그 서명을 확인한다. */
  private static Archive load(String ruleset, String revision, String digest) {
    try (var input =
        new GZIPInputStream(
            SealedResources.openArchive(
                "search-history/catalog-release-" + revision + ".json.gz", digest))) {
      var source = BundledJson.mapper().readValue(input, Document.class);
      var goals =
          new GoalCatalogIndex(
              source.goalBases().stream().map(base -> base.expand(source.modifiers())).toList(),
              source.definitions(),
              ruleset);
      if (!ruleset.equals(source.ruleset()) || !goals.version().equals(source.goalVersion()))
        throw new IllegalArgumentException("Archived goal catalog signature differs");
      return new Archive(source, new GoalFilterService(goals).forHistoricalDisplay());
    } catch (IOException error) {
      throw new IllegalStateException("Cannot read prior release catalog", error);
    }
  }

  /** 저장 경로를 표시할 당시 옵션, 모델 식별자와 목표 필터다. */
  public record Display(
      ItemCatalog catalog, WorkbenchSimulator.AutomaticIdentity model, GoalFilterService goals) {}

  private record Archive(Document source, GoalFilterService goals) {}

  private record Document(
      String ruleset,
      String goalVersion,
      GoalDefinitions definitions,
      List<Base> goalBases,
      List<ModifierDefinition> modifiers,
      Map<String, Entry> execution,
      List<Model> models,
      WorkbenchDefinitions.Document workbenchDefinitions) {}

  private record Entry(Base catalog, int model, BasicCurrencyState.Provenance provenance) {}

  private record Base(
      ItemCatalog.Metadata metadata,
      ItemCatalog.BaseItem base,
      int[] modifierIndices,
      List<String> compatibleSnapshotIds) {
    /** 공통 옵션을 원래 순서대로 펼쳐 저장 당시의 카탈로그를 재현한다. */
    ItemCatalog expand(List<ModifierDefinition> modifiers) {
      return new ItemCatalog(
          metadata,
          base,
          Arrays.stream(modifierIndices).mapToObj(modifiers::get).toList(),
          compatibleSnapshotIds);
    }
  }

  private record Model(
      String ruleVersion,
      String ledgerVersion,
      Map<WorkbenchCurrency, List<String>> fixedTargets,
      Map<WorkbenchCurrency, List<String>> replacementTargets,
      QualityCapChangePolicy qualityPolicy) {
    /** 공통 화폐 정의를 합쳐 저장 모델을 비교할 원본 식별자를 재현한다. */
    WorkbenchSimulator.AutomaticIdentity expand(WorkbenchDefinitions.Document definitions) {
      return new WorkbenchSimulator.AutomaticIdentity(
          ruleVersion, ledgerVersion, definitions, fixedTargets, replacementTargets, qualityPolicy);
    }
  }
}
