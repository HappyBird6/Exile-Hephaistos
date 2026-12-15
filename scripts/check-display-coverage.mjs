import { catalogRelease, releaseBaseDisplay, replaceRuneNumber } from './catalog-release.mjs'
import { versionRoot } from './catalog-version.mjs'
import { localeCodes } from "./public-contracts.mjs";
// Completeness is based on active catalog identities, not matching UI key counts.
import fs from "./evidence-files.cjs";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { fileURLToPath } from "node:url";
process.chdir(
  process.env.HEPHAISTOS_TRANSLATION_ROOT ??
    fileURLToPath(new URL("..", import.meta.url)),
);
const templateBytes = fs.readFileSync(
  "frontend/src/shared/i18n/modifierTemplates.json",
);
const runtimeHash = fs.readFileSync(
  "backend/src/main/resources/chaosrepeat/modifierTemplates.sha256",
  "utf8",
).trim();
assert.match(runtimeHash, /^[a-f0-9]{64}$/, "Invalid backend display template SHA-256 pin");
assert.equal(
  createHash("sha256").update(templateBytes).digest("hex"),
  runtimeHash,
  "Display templates and backend startup SHA-256 pin differ",
);
const locales = localeCodes;
const addedLocales = ["ru", "th"];
const baseDisplay = JSON.parse(
  fs.readFileSync("frontend/src/shared/i18n/baseDisplay.json", "utf8"),
);
const baseImages = JSON.parse(
  fs.readFileSync("frontend/src/features/crafting/base-picker/baseImageSources.json", "utf8"),
);
function currentBaseEvidence(baseId) {
  const path = baseImages[baseId]?.source;
  assert(
    path?.startsWith("docs/legacy/raw-data/catalog/") &&
      path.endsWith("/base-source.json"),
    `Missing localized source capture: ${baseId}`,
  );
  return JSON.parse(fs.readFileSync(path, "utf8")).localized;
}
const release = catalogRelease(versionRoot)
const socketTemplates = JSON.parse(fs.readFileSync('frontend/src/features/crafting/augmentEffectTemplates.json', 'utf8'))
const changes = release ? new Map(JSON.parse(fs.readFileSync(
  'backend/src/main/resources/catalog/release-availability.json', 'utf8',
)).baseChanges.map(row => [row.metadataId, row])) : new Map()
const requirement = (text, change) => change?.requiredLevel !== undefined
  ? text.replace(/\d+/, String(change.requiredLevel)) : text
const augmentDisplay = JSON.parse(
  fs.readFileSync("frontend/src/shared/i18n/augmentDisplay.json", "utf8"),
);
const addedSources = JSON.parse(
  fs.readFileSync(
    "docs/legacy/evidence/0.5.5/i18n/sources/additional-locales.json",
    "utf8",
  ),
);
const registry = JSON.parse(
  fs.readFileSync(
    "backend/src/main/resources/crafting/registry-v2.json",
    "utf8",
  ),
);
const terms = JSON.parse(
  fs.readFileSync("frontend/src/shared/i18n/gameTerms.json", "utf8"),
);
const mods = JSON.parse(
  fs.readFileSync("frontend/src/shared/i18n/modifierTemplates.json", "utf8"),
);
assert.deepEqual(
  JSON.parse(
    fs.readFileSync(
      "backend/src/main/resources/catalog/augment-crafting.json",
      "utf8",
    ),
  ),
  JSON.parse(
    fs.readFileSync(
      "frontend/src/features/crafting/augmentCrafting.json",
      "utf8",
    ),
  ),
);
assert.deepEqual(
  JSON.parse(
    fs.readFileSync(
      "backend/src/main/resources/catalog/augment-effect-templates.json",
      "utf8",
    ),
  ),
  JSON.parse(
    fs.readFileSync(
      "frontend/src/features/crafting/augmentEffectTemplates.json",
      "utf8",
    ),
  ),
);
const results = { locales: {}, catalogDefinitions: 0, compoundBindings: 0 };
const defs = {};
for (const dir of fs.readdirSync("backend/src/main/resources/catalog")) {
  const root = "backend/src/main/resources/catalog/" + dir;
  if (!fs.statSync(root).isDirectory()) continue;
  for (const f of fs
    .readdirSync(root)
    .filter((f) => f === "catalog.json" || f.endsWith(".catalog.json"))) {
    const c = JSON.parse(fs.readFileSync(root + "/" + f, "utf8"));
    if (c.base)
      for (const l of locales)
        assert(
          Object.values(terms[l]).some((t) => t.itemKey === c.base.id),
          `${l}:base:${c.base.id}`,
        );
    for (const d of c.modifiers ?? []) defs[d.id] = d;
  }
}
for (const d of JSON.parse(
  fs.readFileSync(
    "backend/src/main/resources/catalog/augment-crafting.json",
    "utf8",
  ),
).modifiers)
  defs[d.id] = d;
for (const [baseKey, base] of Object.entries(
  JSON.parse(
    fs.readFileSync(
      "backend/src/main/resources/catalog/top-bases.json",
      "utf8",
    ),
  ),
)) {
  const change = changes.get(base.id)
  const currentEvidence = baseImages[base.id]?.source?.endsWith("/base-source.json")
    ? currentBaseEvidence(base.id)
    : null;
  for (const l of locales) {
    assert.equal(
      terms[l][base.slug]?.itemKey,
      base.id,
      `${l}:top-base:${base.id}`,
    );
    if (currentEvidence) {
      const source = currentEvidence[l];
      assert.equal(source.fields.Type, base.id, `${l}:source base identity:${base.id}`);
      const display = releaseBaseDisplay({ sourceProperties: { [l]: source.properties } }, change, currentEvidence.en.properties)
      assert.deepEqual(base.sourceProperties[l], display.sourceProperties[l], `${l}:source properties:${base.id}`);
      assert.equal(base.requirements[l], requirement(source.requirements, change), `${l}:source requirements:${base.id}`);
      if (source.requirements === "") {
        assert.equal(base.requiredLevel, 0, `${l}:source has no character requirement:${base.id}`);
        for (const attribute of ["strength", "dexterity", "intelligence"])
          assert.equal(base[attribute] ?? 0, 0, `${l}:source has no ${attribute} requirement:${base.id}`);
      }
    } else if (addedLocales.includes(l)) {
      const legacySource = addedSources.baseSources[baseKey]?.[l];
      const current = legacySource ? null : currentBaseEvidence(base.id)[l];
      const source = legacySource ?? {
        baseId: current.fields.Type,
        requirements: current.requirements,
      };
      const display = baseDisplay[baseKey]?.[l] ?? {
        requirements: base.requirements[l],
      };
      if (current) {
        const source = currentBaseEvidence(base.id)
        const adjusted = releaseBaseDisplay({ sourceProperties: { [l]: current.properties } }, change, source.en.properties)
        assert.deepEqual(base.sourceProperties[l], adjusted.sourceProperties[l],
          `${l}:source properties:${base.id}`);
      }
      assert.equal(
        source.baseId,
        base.id,
        `${l}:source base identity:${base.id}`,
      );
      assert.equal(
        display.requirements,
        requirement(source.requirements, change),
        `${l}:source requirements:${base.id}`,
      );
      assert.equal(
        Boolean(display.requirements),
        Boolean(base.requirements.en),
        `${l}:requirement presence:${base.id}`,
      );
    } else if (
      [
        "Metadata/Items/Amulets/FourAmulet1",
        "Metadata/Items/Amulets/FourAmulet2",
        "Metadata/Items/Belts/FourBelt2",
      ].includes(base.id)
    ) {
      assert.equal(
        base.requiredLevel,
        0,
        `${l}:source has no character requirement:${base.id}`,
      );
      assert.equal(
        base.requirements[l],
        "",
        `${l}:no invented requirement:${base.id}`,
      );
      const sourceLocale = {
        en: "us",
        ko: "kr",
        "zh-CN": "cn",
        "zh-TW": "tw",
        ja: "jp",
        es: "sp",
      }[l];
      const captured = JSON.parse(
        fs.readFileSync(
          `evidence:${base.id === "Metadata/Items/Belts/FourBelt2" ? "belts-source" : "amulets-source"}/${base.slug}.${sourceLocale}.json`,
          "utf8",
        ),
      );
      const source =
        base.id === "Metadata/Items/Belts/FourBelt2"
          ? captured.variants[0]
          : captured;
      assert.equal(source.fields.Type, base.id);
      assert.equal(
        source.requirements,
        base.requirements[l],
        `${l}:exact source absence:${base.id}`,
      );
    } else if (base.id === "Metadata/Items/Quivers/FourQuiver1") {
      assert.equal(base.family, "quivers");
      assert.equal(
        base.requiredLevel,
        0,
        `${l}:no character requirement:${base.id}`,
      );
      assert.equal(
        base.requirements[l],
        "",
        `${l}:no invented requirement:${base.id}`,
      );
      const sourceLocale = {
        en: "us",
        ko: "kr",
        "zh-CN": "cn",
        "zh-TW": "tw",
        ja: "jp",
        es: "sp",
      }[l];
      const captured = JSON.parse(
        fs.readFileSync(
          `evidence:quivers-source/${base.slug}.${sourceLocale}.json`,
          "utf8",
        ),
      ).variants[0];
      assert.equal(captured.fields.Type, base.id);
      assert.equal(
        captured.requirements,
        "",
        `${l}:exact source absence:${base.id}`,
      );
    } else if (
      base.requiredLevel === 0 &&
      base.sourceUrl &&
      fs.existsSync(
        `evidence:base-audit/${base.sourceUrl.split("/").at(-1)}.${{ en: "us", ko: "kr", "zh-CN": "cn", "zh-TW": "tw", ja: "jp", es: "sp" }[l]}.json`,
      )
    ) {
      const source = JSON.parse(
        fs.readFileSync(
          `evidence:base-audit/${base.sourceUrl.split("/").at(-1)}.${{ en: "us", ko: "kr", "zh-CN": "cn", "zh-TW": "tw", ja: "jp", es: "sp" }[l]}.json`,
          "utf8",
        ),
      ).variants.find((v) => v.fields.Type === base.id);
      assert(source, `${l}:exact source base identity:${base.id}`);
      assert.equal(
        source.requirements,
        "",
        `${l}:source has no character requirement:${base.id}`,
      );
      assert.equal(
        base.requirements[l],
        "",
        `${l}:no invented requirement:${base.id}`,
      );
    } else
      assert(base.requirements[l], `${l}:top-base-requirements:${base.id}`);
  }
}
const equipmentCurrencyPath =
  "backend/src/main/resources/catalog/equipment-currencies.json";
const equipmentCurrencies = JSON.parse(
  fs.readFileSync(equipmentCurrencyPath, "utf8"),
);
assert.deepEqual(
  equipmentCurrencies,
  JSON.parse(
    fs.readFileSync(
      "frontend/src/features/crafting/equipmentCurrencies.json",
      "utf8",
    ),
  ),
  "Equipment currency registry mirror differs",
);
for (const definition of equipmentCurrencies.definitions)
  defs[definition.id] = definition;
results.catalogDefinitions = Object.keys(defs).length;
const reveal = JSON.parse(
  fs.readFileSync(
    "backend/src/main/resources/catalog/manual-reveal.json",
    "utf8",
  ),
);
for (const definition of reveal.definitions) defs[definition.id] = definition;
results.manualRevealDefinitions = reveal.definitions.length;
for (const definition of reveal.held.definitions) defs[definition.id] = definition;
results.heldDefinitions = reveal.held.definitions.length;
for (const [id, d] of Object.entries(defs)) {
  const b = mods.definitions[id];
  assert(b, `Missing active catalog binding: ${id}`);
  assert.equal(b.englishText, d.text, `Stale display source: ${id}`);
  assert.deepEqual(b.stats, d.stats ?? [], `Changed stat identity: ${id}`);
  for (const l of locales) {
    const t = mods.templates[l][b.template];
    assert(t?.template, `Missing active modifier locale: ${l}:${id}`);
    const placeholders = [...t.template.matchAll(/\{v(\d+)\}/g)].map(
      (m) => +m[1],
    );
    assert(
      placeholders.every((i) => i < b.values.length),
      `Unbound display value: ${l}:${id}`,
    );
    assert.deepEqual(
      [...new Set(placeholders)].sort(),
      [
        ...new Set(
          [
            ...mods.templates.en[b.template].template.matchAll(/\{v(\d+)\}/g),
          ].map((m) => +m[1]),
        ),
      ].sort(),
      `Changed placeholders: ${l}:${id}`,
    );
  }
  if (
    b.valueStats &&
    d.stats.length > 1 &&
    d.stats.some((s) => s.min !== s.max)
  )
    results.compoundBindings++;
}
for (const l of locales) {
  for (const [id, term] of Object.entries(terms[l]))
    assert(
      !(term.lines ?? []).some((line) => /^&nbsp;?$/.test(line)),
      `${l}:HTML whitespace artifact:${id}`,
    );
  const active = registry.entries.filter((e) => e.serviceScope !== "DEFERRED");
  const missing = active.filter((e) => !terms[l][e.id]?.name);
  // Deferred identities are explicit documented exceptions; newly active entries fail.
  assert.equal(
    missing.length,
    0,
    `${l}:missing active names:${missing.map((e) => e.id)}`,
  );
  const exceptions = registry.entries.filter(
    (e) => e.serviceScope === "DEFERRED" && !terms[l][e.id]?.name,
  );
  const liquid = registry.entries.filter(
    (e) => e.category === "LIQUID_EMOTION" && e.id !== "Liquid_Verisium",
  );
  assert.equal(liquid.length, 26);
  for (const e of liquid)
    assert(terms[l][e.id]?.lines.length, `${l}:Liquid tooltip:${e.id}`);
  results.locales[l] = {
    names: registry.entries.filter((e) => terms[l][e.id]?.name).length,
    total: registry.entries.length,
    exceptions: exceptions.map((e) => e.id),
    liquidNamesAndDescriptions: liquid.length,
  };
}

for (const entry of JSON.parse(
  fs.readFileSync("frontend/src/features/crafting/augments.json", "utf8"),
)) {
  for (const locale of addedLocales) {
    const display = augmentDisplay[entry.id]?.[locale];
    assert(display?.name, `${locale}:augment name:${entry.id}`);
    assert(
      !display.properties.some((text) =>
        /^(Requires|Limited to|Stack Size):/.test(text),
      ),
      `${locale}:untranslated augment property:${entry.id}`,
    );
    assert.deepEqual(
      Object.keys(display.effects).sort(),
      Object.keys(entry.effects).sort(),
      `${locale}:augment equipment coverage:${entry.id}`,
    );
    for (const [equipment, text] of Object.entries(display.effects)) {
      assert(text, `${locale}:augment effect:${entry.id}:${equipment}`);
      const replacement = release?.runeEffectText?.[entry.id]?.[equipment];
      if (replacement) {
        assert.equal(entry.effects[equipment].en, replacement.en);
        assert.equal(text, replacement[locale], `${locale}:current augment effect:${entry.id}:${equipment}`);
        continue;
      }
      const group = socketTemplates[entry.id]?.ordinary.find(row => row.classes.includes(equipment))
      const review = release?.socketReview[entry.id]
      if (review?.localizedGroups) {
        const anchors = group.classes.filter(key => review.localizedGroups[key])
        assert.equal(anchors.length, 1, entry.id)
        const source = review.localizedGroups[anchors[0]].ordinary
        for (const lang of ["en", locale]) {
          assert.match(review.localeHashes[lang], /^[a-f0-9]{64}$/)
          const expected = source[lang].map(({ template, values }) =>
            template.replace(/\{v(\d+)\}/g, (_, i) => values[i])).join("\n")
          assert.equal(lang === "en" ? entry.effects[equipment].en : text, expected,
            `${lang}:current augment effect:${entry.id}:${equipment}`)
        }
        const numbers = lines => lines.flatMap(line => line.values).sort()
        assert.deepEqual(numbers(source[locale]), numbers(source.en), entry.id)
        continue
      }
      const pair = review?.changes?.[group?.classes[0]]
      const patch = pair ? { classes: group.classes, previous: pair[0], current: pair[1] }
        : release?.runeNumbers[entry.id]
      const revert = (line) => patch?.classes.includes(equipment)
        ? replaceRuneNumber(line, { previous: patch.current, current: patch.previous }) : line
      const source = addedSources.augmentEffects.find(
        (source) =>
          source.locale === locale &&
          source.englishText === revert(entry.effects[equipment].en) &&
          source.localizedText === revert(text),
      );
      assert(
        source,
        `${locale}:source-correlated augment effect:${entry.id}:${equipment}`,
      );
      assert.deepEqual(
        source.numericSpans,
        source.englishNumericSpans,
        `${locale}:augment numeric spans:${entry.id}:${equipment}`,
      );
    }
  }
}

console.log(JSON.stringify(results, null, 2));
