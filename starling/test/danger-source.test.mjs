import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const KT = "android/app/src/main/kotlin/app/starlingmap";
const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), "utf8");

test("a possible crash or fall asks first and can be cancelled", () => {
  const src = read(`${KT}/Danger.kt`);
  assert.match(src, /COUNTDOWN_MS = 30_000L/);
  assert.match(src, /addAction\(0, ctx\.getString\(R\.string\.danger_ok\)/);
  assert.match(src, /fun ok\(ctx: Context\)[\s\S]*removeCallbacks/);
  const manifest = read("android/app/src/main/AndroidManifest.xml");
  assert.match(manifest, /android:name="\.DangerReceiver"\s+android:exported="false"/);
});

test("the sensor runs only while the phone shares its location", () => {
  const svc = read(`${KT}/LocationService.kt`);
  assert.match(svc, /Danger\.armSensor\(this\)/);
  assert.match(svc, /Danger\.stop\(this\)/);
  assert.match(svc, /Danger\.onSpeed\(this, location\.speed/);
});

test("an unanswered alarm is an ordinary SOS with a caption, no new kind on the wire", () => {
  const main = read("app/js/main.js");
  assert.match(main, /return \{ crash: "Możliwy wypadek", fall: "Możliwy upadek" \}/);
  assert.match(main, /fireSos\(\{ note \}\)/);
  assert.match(main, /if \(state\.sosActive && state\.dangerNote\) fields\.st = cleanText\(state\.dangerNote, 24\)/);
  assert.doesNotMatch(main, /sendMsg\("(crash|fall|danger)"/);
});

test("a location switch turned off is said once, without a position", () => {
  const main = read("app/js/main.js");
  assert.match(main, /return "Lokalizacja wyłączona";/);
  assert.match(main, /!wasOff && locationPaused === "location-off" && state\.sharing && !state\.demo\) \{\s*sendMsg\("loc", \{ share: false \}\)/);
  assert.match(main, /else if \(!share && type === "loc" && locationPaused === "location-off"\) fields\.st = locationOffNote\(\)/);
  // The parent hears it only on a change it saw, never for a caption already there at start.
  assert.match(main, /off && before === false && !muted && st !== "sos"/);
});
