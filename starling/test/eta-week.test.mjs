import { test } from "node:test";
import assert from "node:assert/strict";
import { arrival } from "../app/js/eta.js";
import { isHome, weekKeys, weekSummary } from "../app/js/week.js";
import { dayStart } from "../app/js/history.js";

const NOW = 1_800_000_000_000;
const HOME = { name: "Dom", lat: 52, lon: 21, radius: 100 };
const MIN = 60_000;
// About 111 m per 0.001 degree of latitude.
const drive = (fromKm, kmPerMin, n = 6) =>
  Array.from({ length: n }, (_, i) => ({ lat: 52 + (fromKm - kmPerMin * i) / 111.2, lon: 21, ts: NOW - (n - 1 - i) * MIN }));

test("heading home at a steady speed gives the minutes left", () => {
  const e = arrival(drive(15, 0.5), [HOME], NOW);
  assert.equal(e.place, "Dom");
  assert.ok(Math.abs(e.min - 25) <= 1, String(e.min));
});

test("no guess when moving away, standing, silent or on too few points", () => {
  assert.equal(arrival(drive(15, -0.5), [HOME], NOW), null);
  assert.equal(arrival(drive(15, 0), [HOME], NOW), null);
  assert.equal(arrival(drive(15, 0.5), [HOME], NOW + 5 * MIN), null);
  assert.equal(arrival(drive(15, 0.5, 2), [HOME], NOW), null);
  assert.equal(arrival(drive(400, 0.5), [HOME], NOW), null, "hours away says nothing useful");
  assert.equal(arrival([], [HOME], NOW), null);
});

test("passing by sideways is not on the way", () => {
  const pts = Array.from({ length: 6 }, (_, i) => ({ lat: 52.1, lon: 21.05 - i * 0.02, ts: NOW - (5 - i) * MIN }));
  assert.equal(arrival(pts, [HOME], NOW), null);
});

test("of two places on the road the nearer one is named", () => {
  const school = { name: "Szkoła", lat: 52 + 6 / 111.2, lon: 21, radius: 100 };
  assert.equal(arrival(drive(15, 0.5), [HOME, school], NOW).place, "Szkoła");
});

test("seven calendar days, newest first", () => {
  const keys = weekKeys(new Date(2026, 2, 31, 0, 30).getTime());
  assert.equal(keys.length, 7);
  assert.equal(new Set(keys).size, 7);
  assert.deepEqual([keys[0], keys[6]], ["2026-03-31", "2026-03-25"]);
});

test("a week adds up places, time away and the top speed", () => {
  const day = "2026-12-21";
  const t0 = dayStart(day) + 7 * 60 * MIN;
  const school = { name: "Szkoła", lat: 52.05, lon: 21, radius: 100 };
  const at = (min, lat) => [t0 + min * MIN, lat, 21];
  const bucket = {
    kid: [at(0, 52), at(30, 52), at(35, 52.02), at(40, 52.035), at(45, 52.05), at(105, 52.05), at(110, 52.03), at(115, 52.015), at(120, 52), at(180, 52)],
  };
  const w = weekSummary([{ day, bucket }], [HOME, school], t0 + 300 * MIN).kid;
  assert.equal(w.days, 1);
  assert.deepEqual(w.places, [{ name: "Szkoła", visits: 1, ms: 60 * MIN }]);
  assert.equal(w.awayMs, 90 * MIN);
  assert.ok(w.meters > 10_000 && w.meters < 12_000);
  assert.ok(w.maxKmh >= 18 && w.maxKmh <= 27, String(w.maxKmh));
  assert.equal(weekSummary([{ day, bucket }], [school], t0 + 300 * MIN).kid.awayMs, null, "no home, no time away");
});

test("home is a place named so", () => {
  assert.ok(isHome("Dom") && isHome("dom babci") && !isHome("Domek w lesie") && !isHome("Szkoła"));
});
