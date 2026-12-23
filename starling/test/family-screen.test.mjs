import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { buildSnapshot, runCommand } from "../app/js/engine.js";

const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), "utf8");
const UI = "android/app/src/main/kotlin/app/starlingmap/ui";
const ID = "b".repeat(32);

test("the native panel gives the screen back to the web for every flow that needs it", () => {
  const main = read("app/js/main.js");
  const fn = main.slice(main.indexOf("function nativeHomeActive()"), main.indexOf("function applyNativeHome()"));
  for (const cond of ["!state.locked", "!state.demo", "!state.sosActive", 'activeTab === "map"', '$("#geo-warn").hidden', "alertCount === 0", "!ui.overlaysOpen()", "!homeMore"]) {
    assert.ok(fn.includes(cond), cond);
  }
  assert.match(read("app/css/app.css"), /body\.native-home #sheet,\s*body\.native-home #tabbar,\s*body\.native-home #focus-card \{\s*display: none;/);
});

test("the panel only sends engine commands, and names its text colour", () => {
  const dock = read(`${UI}/HomeDock.kt`);
  for (const c of ["sos.fire", "member.focus", "member.unfocus", "member.ask", "chat.open", "settings.open", "home.more"]) {
    assert.ok(dock.includes(`Engine.command("${c}"`), c);
  }
  // The panel is solid (nothing can blur the WebView under it) and names its text colour.
  assert.match(dock, /color = MaterialTheme\.colorScheme\.surface,\s*contentColor = MaterialTheme\.colorScheme\.onSurface/);
});

test("the snapshot carries the open person and the share trouble, and no more", async () => {
  const s = buildSnapshot({ focus: ID, ask: "ready", note: "x".repeat(300), members: [{ id: ID, name: "Ola" }], verifiedOf: () => true });
  assert.equal(s.focus, ID);
  assert.equal(s.ask, "ready");
  assert.equal(s.note.length, 160);
  assert.equal(s.members[0].verified, true);
  assert.equal(buildSnapshot({ ask: "nonsense" }).ask, null);
  assert.equal(buildSnapshot({ members: [{ id: ID }] }).members[0].verified, false);
  assert.deepEqual(await runCommand({ "member.ask": () => {} }, "member.ask", { id: "zz" }), { ok: false, error: "bad id" });
});

test("screenshots stay blocked until the person allows them, on every screen with family data", () => {
  const src = read("android/app/src/main/kotlin/app/starlingmap/Screens.kt");
  assert.match(src, /getBoolean\(PREF, false\)/);
  assert.match(src, /setFlags\(WindowManager\.LayoutParams\.FLAG_SECURE/);
  for (const f of ["MainActivity.kt", "ui/HistoryActivity.kt", "ui/SettingsActivity.kt"]) {
    assert.match(read(`android/app/src/main/kotlin/app/starlingmap/${f}`), /Screens\.apply\(this\)/, f);
  }
});
