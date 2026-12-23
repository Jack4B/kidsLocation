import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), "utf8");

test("the family list is a private screen that only sends engine commands", () => {
  const manifest = read("android/app/src/main/AndroidManifest.xml");
  assert.match(manifest, /android:name="\.ui\.FamilyActivity"\s+android:exported="false"/);
  const src = read("android/app/src/main/kotlin/app/starlingmap/ui/FamilyActivity.kt");
  assert.match(src, /Engine\.command\("member\.focus"/);
  assert.match(src, /Engine\.command\("chat\.open"/);
  assert.match(src, /Regex\("\^\[0-9a-f\]\{32\}\$"\)/);
  assert.doesNotMatch(src, /WebView|evaluateJavascript/);
});

test("the map button for it shows only in a wrapper that has the screen", () => {
  const main = read("app/js/main.js");
  assert.match(main, /\$\("#fab-family"\)\.hidden = state\.demo \|\| typeof native\(\)\?\.openFamily !== "function"/);
  assert.match(read("app/index.html"), /id="fab-family"[^>]*hidden>/);
});

test("the native home dock gives the screen back to the web for every flow that needs it", () => {
  const main = read("app/js/main.js");
  const fn = main.slice(main.indexOf("function nativeHomeActive()"), main.indexOf("function applyNativeHome()"));
  for (const cond of ["!state.locked", "!state.demo", "!state.sosActive", 'activeTab === "map"', "!focusedId", "alertCount === 0", "!ui.overlaysOpen()", "!homeMore"]) {
    assert.ok(fn.includes(cond), cond);
  }
  const engine = read("app/js/engine.js");
  assert.match(engine, /TABS = Object\.freeze\(\["map", "chat", "places", "circle"\]\)/);
  assert.match(engine, /name === "tab\.open" && !TABS\.includes\(a\.tab\)/);
  assert.match(read("app/css/app.css"), /body\.native-home #sheet,\s*body\.native-home #tabbar \{\s*display: none;/);
  const dock = read("android/app/src/main/kotlin/app/starlingmap/ui/HomeDock.kt");
  assert.match(dock, /getBoolean\(PREF, false\)/);
  assert.match(dock, /Engine\.command\("sos\.fire"\)/);
});
