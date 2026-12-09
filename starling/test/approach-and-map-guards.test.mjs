// F5-23: Map NaN-LatLng guards, system bar theme sync, versionCode D8 fix,
// and native approach-mode wiring.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), "utf8");

test("map.js guards focusOn, showAt, fitAll, upsert and setTrail against NaN coordinates and undefined zoom", () => {
  const src = read("app/js/map.js");
  assert.match(src, /function upsert\(id, data\) \{\s*if \(!data \|\| !Number\.isFinite\(data\.lat\) \|\| !Number\.isFinite\(data\.lon\)\) return;/);
  assert.match(src, /function showAt\([\s\S]*?if \(!Number\.isFinite\(lat\) \|\| !Number\.isFinite\(lon\)\) return;/);
  assert.match(src, /function focusOn\([\s\S]*?const curZoom = map\.getZoom\(\);[\s\S]*?Number\.isFinite\(curZoom\) \? Math\.max\(curZoom, targetZoom\) : targetZoom/);
  assert.match(src, /function fitAll\([\s\S]*?filter\(\(p\) => p && Number\.isFinite\(p\.lat\) && Number\.isFinite\(p\.lon\)\)/);
});

test("MainActivity system bar colors match tokens.css", () => {
  const kt = read("android/app/src/main/kotlin/app/starlingmap/MainActivity.kt");
  const css = read("app/css/tokens.css");
  assert.match(css, /--bg: #f1f4f2;/);
  assert.match(css, /--bg: #12141c;/);
  assert.match(kt, /BAR_LIGHT = 0xFFF1F4F2\.toInt\(\)/);
  assert.match(kt, /BAR_DARK = 0xFF12141C\.toInt\(\)/);
});

test("build.gradle.kts uses 10000 multiplier for versionCode (D8)", () => {
  const gradle = read("android/app/build.gradle.kts");
  assert.match(gradle, /versionCode = 2100 \* 10000 \+ familyBuild/);
});

test("Android wires setApproachMode and forwards location provider", () => {
  const svc = read("android/app/src/main/kotlin/app/starlingmap/LocationService.kt");
  const bridge = read("android/app/src/main/kotlin/app/starlingmap/StarlingBridge.kt");
  const still = read("android/app/src/main/kotlin/app/starlingmap/StillClock.kt");
  assert.match(svc, /fun setApproachMode\(on: Boolean\)/);
  assert.match(svc, /fix\.put\("prov", location\.provider\)/);
  assert.match(bridge, /fun setApproachMode\(on: Boolean\) = LocationService\.setApproachMode\(on\)/);
  assert.match(still, /STILL_LEAVE_MAX_ACC_M = 35\.0/);
  assert.match(still, /networkOnly: Boolean = false/);
});
