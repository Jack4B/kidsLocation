import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { buildSnapshot, runCommand, COMMANDS, SETTABLE, ENGINE_VERSION } from "../app/js/engine.js";

const ID = "a".repeat(32);

test("snapshot carries only what a screen shows", () => {
  const snap = buildSnapshot({
    now: 1000,
    sharing: 1,
    circleName: "Rodzina",
    me: { id: ID, name: "Ja", lat: 52.1, lon: 21.0, secret: "x" },
    members: [{ id: ID, name: "Ola", lat: 52, lon: 21, bat: 0.5, act: "w", trail: [{}], pk: "key", epk: "key" }],
    settings: { quietHours: true, relayUrl: "https://x", lang: "pl" },
    unread: 2,
    statusOf: () => "live",
    placeOf: () => "Dom",
    unreadOf: () => 1,
  });
  assert.equal(snap.v, ENGINE_VERSION);
  assert.equal(snap.sharing, true);
  assert.deepEqual(Object.keys(snap.settings), ["quietHours"]);
  const m = snap.members[0];
  assert.equal(m.place, "Dom");
  assert.equal(m.unread, 1);
  assert.equal(m.act, "w");
  assert.ok(!("trail" in m) && !("pk" in m) && !("epk" in m));
  assert.ok(!("secret" in snap.me));
  assert.ok(!JSON.stringify(snap).includes("https://"));
});

test("bad numbers and unknown activity become null", () => {
  const snap = buildSnapshot({ members: [{ id: ID, lat: NaN, act: "x", name: 5 }] });
  assert.equal(snap.members[0].lat, null);
  assert.equal(snap.members[0].act, null);
  assert.equal(snap.members[0].name, null);
  assert.equal(snap.me, null);
});

test("commands are refused unless known and well formed", async () => {
  const calls = [];
  const h = Object.fromEntries(COMMANDS.map((c) => [c, (a) => calls.push([c, a])]));
  assert.deepEqual(await runCommand(h, "wipe.all", {}), { ok: false, error: "unknown command" });
  assert.deepEqual(await runCommand(h, "member.focus", { id: "zz" }), { ok: false, error: "bad id" });
  assert.deepEqual(await runCommand(h, "settings.set", '{"key":"relay","value":"x"}'), { ok: false, error: "bad setting" });
  assert.deepEqual(await runCommand(h, "settings.set", { key: "theme", value: "pink" }), { ok: false, error: "bad setting" });
  assert.deepEqual(await runCommand(h, "settings.set", { key: "speedAlertKmh", value: 900 }), { ok: false, error: "bad setting" });
  assert.deepEqual(await runCommand(h, "sos.fire", "{not json"), { ok: false, error: "bad args" });
  assert.deepEqual(await runCommand(h, "settings.set", '{"key":"quietHours","value":true}'), { ok: true });
  assert.deepEqual(await runCommand(h, "member.focus", { id: ID }), { ok: true });
  assert.deepEqual(calls.map((c) => c[0]), ["settings.set", "member.focus"]);
});

test("a throwing handler reports failed, a missing one not available", async () => {
  assert.deepEqual(await runCommand({ "sos.fire": () => { throw new Error("x"); } }, "sos.fire"), { ok: false, error: "failed" });
  assert.deepEqual(await runCommand({}, "checkin"), { ok: false, error: "not available" });
});

test("every settable key exists in the app's default settings", () => {
  const main = readFileSync(new URL("../app/js/main.js", import.meta.url), "utf8");
  const block = main.slice(main.indexOf("  settings: {"), main.indexOf("  places: [],"));
  for (const key of Object.keys(SETTABLE)) assert.match(block, new RegExp(`\\b${key}:`), key);
});

test("main.js wires a handler for every command and pushes to the wrapper", () => {
  const main = readFileSync(new URL("../app/js/main.js", import.meta.url), "utf8");
  for (const c of COMMANDS) assert.ok(main.includes(`"${c}":`) || main.includes(`${c}:`), c);
  assert.match(main, /native\(\)\.onEngineState\(json\)/);
  assert.match(main, /globalThis\.__bliskoEngine = /);
});

test("settings.web passes only known groups of the web sheet", async () => {
  const seen = [];
  const h = { "settings.web": (a) => seen.push(a.focus) };
  await runCommand(h, "settings.web", { focus: "lock" });
  await runCommand(h, "settings.web", { focus: "<script>" });
  await runCommand(h, "settings.web", {});
  assert.deepEqual(seen, ["lock", null, undefined]);
});

test("Android opens native settings only past the child-mode PIN", () => {
  const main = readFileSync(new URL("../app/js/main.js", import.meta.url), "utf8");
  const body = main.slice(main.indexOf("async function openSettings("), main.indexOf("const bioOk = await bioAvailable();"));
  assert.ok(body.indexOf("askGuardPin") < body.indexOf("openNativeSettings"));
});

test("a profile change is cleaned, and one with no name or picture is refused", async () => {
  const seen = [];
  const h = { "profile.set": (a) => seen.push(a) };
  assert.deepEqual(await runCommand(h, "profile.set", { name: " ", emoji: "x" }), { ok: false, error: "bad profile" });
  assert.deepEqual(await runCommand(h, "profile.set", { name: "Kapitan", emoji: "" }), { ok: false, error: "bad profile" });
  assert.deepEqual(await runCommand(h, "profile.set", { name: "Kapitan ".repeat(9), emoji: "\u{1F98A}", st: "W pracy", x: 1 }), { ok: true });
  assert.equal([...seen[0].name].length <= 24, true);
  assert.deepEqual(Object.keys(seen[0]), ["name", "emoji", "st"]);
  await runCommand(h, "profile.set", { name: "K", emoji: "x", hue: 210 });
  await runCommand(h, "profile.set", { name: "K", emoji: "x", hue: "red" });
  assert.deepEqual(seen.slice(1).map((a) => a.hue), [210, undefined]);
  assert.deepEqual(buildSnapshot({ profile: { name: "Kapitan", emoji: "\u{1F98A}", hue: 36, secret: 1 } }).profile, { name: "Kapitan", emoji: "\u{1F98A}", st: "", hue: 36 });
});
