// F5-24: Multi-OEM killer detection and settings intents (Xiaomi, Realme/OPPO/OnePlus,
// Samsung, Huawei/Honor, Vivo), readiness wizard, QR-first join and self-hosted update check.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { killLines } from "../app/js/sharehealth.js";

const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), "utf8");

test("SystemKill.kt classifies Xiaomi, Realme/OPPO/OnePlus, Samsung, Huawei/Honor and Vivo", () => {
  const src = read("android/app/src/main/kotlin/app/starlingmap/SystemKill.kt");
  for (const name of ["realme", "oppo", "oneplus", "samsung", "huawei", "honor", "vivo", "iqoo"]) {
    assert.ok(src.includes(`"${name}"`), `vendor list includes ${name}`);
  }
  assert.match(src, /fun oemCleaner\(reason: Int, description: String\?\): String\?/);
  assert.match(src, /com\.oplus\.battery/);
  assert.match(src, /com\.coloros\.safecenter/);
  assert.match(src, /com\.samsung\.android\.lool/);
  assert.match(src, /com\.huawei\.systemmanager/);
  assert.match(src, /com\.vivo\.permissionmanager/);
});

test("StarlingBridge exposes deviceVendor and versionCode", () => {
  const src = read("android/app/src/main/kotlin/app/starlingmap/StarlingBridge.kt");
  assert.match(src, /fun deviceVendor\(\): String = SystemKill\.vendor\(\)/);
  assert.match(src, /fun versionCode\(\): Long/);
});

test("sharehealth killLines reports non-Xiaomi OEM cleaners and freezes cleanly", () => {
  const at = Date.UTC(2026, 11, 9, 10, 0);
  const lines = killLines({
    systemKill: { why: "OemCleaner", vendor: "realme", at, gapMs: 12 * 60_000 },
  });
  assert.equal(lines[0], "Killed by system (realme): OemCleaner, 2026-12-09 10:00Z, gap 12 min");
  const freeze = killLines({
    systemKill: { why: "SystemFreeze", vendor: "samsung", at, gapMs: 30 * 60_000 },
  });
  assert.equal(freeze[0], "Killed by system (samsung): SystemFreeze, 2026-12-09 10:00Z, gap 30 min");
  const bogus = killLines({
    systemKill: { why: "OemCleaner", vendor: "<script>", at, gapMs: 0 },
  });
  assert.equal(bogus[0], "Killed by system (other): OemCleaner, 2026-12-09 10:00Z, gap 0 min");
});

test("self-hosted update check only fetches from the configured family relay origin", () => {
  const src = read("app/js/main.js");
  const fn = src.slice(src.indexOf("async function checkSelfHostedUpdate()"), src.indexOf("function openReadiness()"));
  assert.match(fn, /fetch\(`\$\{origin\}\/app-version\.json`/);
  assert.match(fn, /!apkUrl\.startsWith\(`\$\{origin\}\/`\)/, "rejects download links off the relay origin");
});

test("promptPasteInvite promotes Scan a code above manual link pasting", () => {
  const src = read("app/js/main.js");
  const fn = src.slice(src.indexOf("async function promptPasteInvite()"), src.indexOf("async function promptPasteInvite()") + 2000);
  const scanAt = fn.indexOf('dataset.testid = "paste-scan"');
  const inputAt = fn.indexOf('placeholder = "https://.../#j=..."');
  assert.ok(scanAt > 0 && inputAt > scanAt, "QR scan button appears before the manual paste field");
});
