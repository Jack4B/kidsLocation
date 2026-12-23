import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { routeRuns, stopSpots } from "../app/js/routeview.js";

const MIN = 60000;
const p = (min, lat, lon) => ({ ts: min * MIN, lat, lon });

test("a silence is a dashed run, not a road; speed splits the rest", () => {
  const runs = routeRuns([p(0, 52, 21), p(1, 52.0005, 21), p(2, 52.001, 21), p(30, 52.02, 21), p(31, 52.03, 21)]);
  assert.deepEqual(runs.map((r) => r.points.length), [3, 2, 2]);
  assert.equal(runs[1].color, null);
  assert.notEqual(runs[0].color, runs[2].color);
  assert.deepEqual(routeRuns([p(0, 52, 21)]), []);
});

test("a stop stands in the middle of its own points, oldest first", () => {
  const pts = [p(0, 52, 21), p(10, 52.0002, 21), p(60, 52.1, 21)];
  const spots = stopSpots(pts, [
    { kind: "stay", start: 60 * MIN, end: 70 * MIN, place: "Szkoła" },
    { kind: "move", start: 10 * MIN, end: 60 * MIN },
    { kind: "stay", start: 0, end: 10 * MIN, place: null },
    { kind: "stay", start: 200 * MIN, end: 300 * MIN, place: "Dom" },
  ]);
  assert.deepEqual(spots.map((s) => s.place), ["", "Szkoła"]);
  assert.ok(Math.abs(spots[0].lat - 52.0001) < 1e-9);
});

test("the route page can reach the map hosts and nothing else, and has no bridge", () => {
  const read = (f) => readFileSync(new URL(`../${f}`, import.meta.url), "utf8");
  assert.match(read("app/route.html"), /connect-src 'self' https:\/\/tiles\.openfreemap\.org;/);
  const kt = read("android/app/src/main/kotlin/app/starlingmap/ui/RouteMap.kt");
  assert.doesNotMatch(kt, /addJavascriptInterface/);
  assert.match(kt, /JSONObject\.quote\(data\)/);
});
