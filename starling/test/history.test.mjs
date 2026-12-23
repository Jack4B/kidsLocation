import { test } from "node:test";
import assert from "node:assert/strict";
import { addPoint, pointsOf, dayKey, dayStart, expiredDays, daySummary, KEEP_EVERY_MS, DAY_CAP } from "../app/js/history.js";

const ID = "b".repeat(32);
const T0 = new Date(2026, 11, 23, 8, 0, 0).getTime();

test("points that barely moved are thinned, a long stay still ticks", () => {
  const b = {};
  assert.ok(addPoint(b, ID, { ts: T0, lat: 52, lon: 21 }));
  assert.ok(!addPoint(b, ID, { ts: T0 + 15000, lat: 52.00001, lon: 21 }));
  assert.ok(addPoint(b, ID, { ts: T0 + 30000, lat: 52.001, lon: 21 }));
  assert.ok(addPoint(b, ID, { ts: T0 + 30000 + KEEP_EVERY_MS, lat: 52.001, lon: 21 }));
  assert.equal(pointsOf(b, ID).length, 3);
});

test("old, bad and repeated points are refused", () => {
  const b = {};
  addPoint(b, ID, { ts: T0, lat: 52, lon: 21 });
  assert.ok(!addPoint(b, ID, { ts: T0, lat: 53, lon: 21 }));
  assert.ok(!addPoint(b, ID, { ts: T0 - 1, lat: 53, lon: 21 }));
  assert.ok(!addPoint(b, ID, { ts: T0 + 1e6, lat: NaN, lon: 21 }));
  assert.ok(!addPoint(b, ID, { ts: T0 + 1e6, lat: 95, lon: 21 }));
  assert.ok(!addPoint(b, "", { ts: T0 + 1e6, lat: 52, lon: 21 }));
});

test("a day is capped", () => {
  const b = { [ID]: Array.from({ length: DAY_CAP }, (_, i) => [i, 0, 0]) };
  assert.ok(!addPoint(b, ID, { ts: DAY_CAP + 1e9, lat: 10, lon: 10 }));
});

test("day keys follow the local calendar and expire after N days", () => {
  assert.equal(dayKey(T0), "2026-12-23");
  assert.equal(dayStart("2026-12-23"), new Date(2026, 11, 23).getTime());
  const keys = ["2026-11-23", "2026-11-24", "2026-12-22", "2026-12-23", "junk"];
  assert.deepEqual(expiredDays(keys, T0, 30), ["2026-11-23"]);
  assert.deepEqual(expiredDays(keys, T0, 1), ["2026-11-23", "2026-11-24", "2026-12-22"]);
});

test("summary counts metres per member", () => {
  const b = {};
  addPoint(b, ID, { ts: T0, lat: 52, lon: 21 });
  addPoint(b, ID, { ts: T0 + 60000, lat: 52.01, lon: 21 });
  const s = daySummary(b)[ID];
  assert.equal(s.points, 2);
  assert.ok(s.meters > 1100 && s.meters < 1120, String(s.meters));
});

test("merge keeps one point per time, in order", async () => {
  const { mergeBuckets } = await import("../app/js/history.js");
  const m = mergeBuckets({ [ID]: [[1, 0, 0], [3, 0, 0]] }, { [ID]: [[2, 0, 0], [3, 1, 1]], x: [[5, 1, 1], ["bad", 0, 0]] });
  assert.deepEqual(m[ID], [[1, 0, 0], [2, 0, 0], [3, 1, 1]]);
  assert.deepEqual(m.x, [[5, 1, 1]]);
});

test("main.js keeps history under the chat's at-rest rule and drops it on lock", async () => {
  const { readFileSync } = await import("node:fs");
  const main = readFileSync(new URL("../app/js/main.js", import.meta.url), "utf8");
  const write = main.slice(main.indexOf("async function histWrite("), main.indexOf("async function histDropCircle("));
  assert.match(write, /form\.sealed/);
  assert.match(write, /sealUnderVault\(form\.vaultKey/);
  const lock = main.slice(main.indexOf("function lockNow() {"), main.indexOf("// Before the pollers"));
  assert.match(lock, /resetHistory\(\)/);
  const tick = main.slice(main.indexOf("function historyTick() {"), main.indexOf("async function saveHistory()"));
  assert.match(tick, /state\.locked \|\| state\.demo/);
  assert.ok(!/fetch\(|sender\.|sendMsg\(/.test(main.slice(main.indexOf("// ------------------------------------------------------------ travel history"), main.indexOf("// ------------------------------------------------------------ engine surface"))));
});
