import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { buildSnapshot, runCommand } from "../app/js/engine.js";

const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), "utf8");
const UI = "android/app/src/main/kotlin/app/starlingmap/ui";
const ID = "b".repeat(32);

test("the old sheet never shows on the app's map, alerts and an own SOS included", () => {
  const main = read("app/js/main.js");
  const fn = main.slice(main.indexOf("function nativeHomeHere()"), main.indexOf("function applyNativeHome()"));
  for (const cond of ["!state.locked", "!state.demo", 'activeTab === "map"', 'state.screen === "map"']) assert.ok(fn.includes(cond), cond);
  for (const gone of ["sosActive", "geo-warn", "alert", "overlaysOpen"]) assert.ok(!fn.includes(gone), gone);
  const apply = main.slice(main.indexOf("function applyNativeHome()"), main.indexOf("let engineTimer"));
  assert.match(apply, /toggle\("native-home", here\)/);
  assert.match(apply, /const on = here && !ui\.overlaysOpen\(\)/);
  assert.match(read("app/css/app.css"), /body\.native-home #sheet,\s*body\.native-home #tabbar,\s*body\.native-home #focus-card \{\s*display: none;/);
  const dock = read(`${UI}/HomeDock.kt`);
  assert.ok(!dock.includes("home.more"));
  assert.ok(dock.includes("Jestem bezpieczny, odwołaj SOS"));
});

test("an alert crosses as words, and its buttons as numbers", async () => {
  const alerts = [{ id: "geo-denied", kind: "warn", title: "T", text: "x".repeat(900), actions: ["A", "B", "C", "D"], onClick: () => {} }];
  const s = buildSnapshot({ alerts, shareUntil: 5, sosHelp: true });
  assert.deepEqual(Object.keys(s.alerts[0]), ["id", "kind", "title", "text", "actions"]);
  assert.equal(s.alerts[0].text.length, 500);
  assert.equal(s.alerts[0].actions.length, 3);
  assert.deepEqual([s.shareUntil, s.sosHelp], [5, true]);
  assert.deepEqual(buildSnapshot({}).alerts, []);
  const got = [];
  const h = { "alert.act": (a) => got.push(a.action), "share.window": (a) => got.push(a.ms) };
  assert.equal((await runCommand(h, "alert.act", { id: "x", action: -1 })).ok, false);
  assert.equal((await runCommand(h, "alert.act", { action: 0 })).ok, false);
  assert.equal((await runCommand(h, "share.window", { ms: 5 })).ok, false);
  await runCommand(h, "alert.act", { id: "x", action: 1 });
  await runCommand(h, "share.window", { ms: 3600000 });
  assert.deepEqual(got, [1, 3600000]);
});

test("a timed share needs the parent PIN in child mode", () => {
  assert.match(read("app/js/main.js"), /"share\.window": async \(\{ ms \}\) => \{[^]*?if \(ms && !\(await askGuardPin/);
});

test("the panel only sends engine commands, and names its text colour", () => {
  const dock = read(`${UI}/HomeDock.kt`);
  for (const c of ["sos.fire", "member.focus", "member.unfocus", "member.ask", "chat.open", "settings.open", "alert.act", "share.window", "timer.open", "sos.cancel", "sos.help"]) {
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
