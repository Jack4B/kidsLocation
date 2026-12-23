// "Not there on time" (late.js): deadlines, verdicts and once-only telling.
import test from "node:test";
import assert from "node:assert/strict";

import { validLate, openDeadline, lateVerdict, checkLate, dayKey, LATE_WAIT_MS } from "../app/js/late.js";
import { applyPlaceMsg, placeFields, sanitizePlaces } from "../app/js/places.js";

const MIN = 60_000;
const KID = "a".repeat(32);
const SCHOOL = { id: "aabbccdd", name: "Szkoła", lat: 52, lon: 21, radius: 100 };
const LATE = { at: "08:15", days: [1, 2, 3, 4, 5], who: [KID] };
const place = { ...SCHOOL, late: LATE };
// 2024-01-01 was a Monday.
const at = (d, h, m) => new Date(2024, 0, d, h, m).getTime();
const north = (m) => ({ lat: 52 + m / 111320, lon: 21 });
const rec = (m, ts, more = {}) => ({ id: KID, ...north(m), ts, posTs: ts, trail: [{ ...north(m), ts }], ...more });
const run = (r, now, p = place) => checkLate([p], () => r, now);

test("shape: bad times, days and people are refused", () => {
  assert.ok(validLate(LATE));
  assert.ok(validLate({ ...LATE, who: [], done: { day: "2024-01-01", ids: [KID] } }));
  for (const bad of [null, { ...LATE, at: "24:00" }, { ...LATE, at: "8:15" }, { ...LATE, days: [0] }, { ...LATE, days: "1" }, { ...LATE, who: ["<b>"] }, { ...LATE, done: {} }]) {
    assert.equal(validLate(bad), false, JSON.stringify(bad));
  }
  assert.equal(sanitizePlaces([place]).length, 1);
  assert.equal(sanitizePlaces([{ ...place, late: { at: "x" } }]).length, 0);
});

test("a deadline is open for an hour, on its days, also past midnight", () => {
  assert.equal(openDeadline(LATE, at(1, 8, 14)), null);
  assert.equal(openDeadline(LATE, at(1, 8, 15)), at(1, 8, 15));
  assert.equal(openDeadline(LATE, at(1, 9, 15)), at(1, 8, 15));
  assert.equal(openDeadline(LATE, at(1, 9, 16)), null, "old news");
  assert.equal(openDeadline(LATE, at(6, 8, 20)), null, "Saturday");
  const night = { ...LATE, at: "23:50", days: [7] };
  assert.equal(openDeadline(night, at(8, 0, 10)), at(7, 23, 50));
});

test("somewhere else with a fresh signal is late, told once", () => {
  const now = at(1, 8, 15) + 1000;
  const r = run(rec(1500, now - 2 * MIN), now);
  assert.deepEqual(r.events.map((e) => [e.id, e.verdict]), [[KID, "late"]]);
  assert.deepEqual(r.places[0].late.done, { day: "2024-01-01", ids: [KID] });
  const again = run(rec(1500, now), now + MIN, r.places[0]);
  assert.equal(again.changed, false);
  const tomorrow = at(2, 8, 16);
  assert.equal(run(rec(1500, tomorrow), tomorrow, r.places[0]).events.length, 1, "a new day counts again");
});

test("there, even with a phone that went quiet inside, is no alarm", () => {
  const now = at(1, 8, 16);
  assert.equal(lateVerdict(place, rec(20, at(1, 7, 40)), at(1, 8, 15), now), "there");
  const r = run(rec(20, now), now);
  assert.equal(r.events.length, 0);
  assert.equal(r.changed, true, "settled for the day");
  // Walked out later than the hour, before this phone woke up.
  const out = rec(900, at(1, 8, 50), { trail: [{ ...north(10), ts: at(1, 8, 12) }, { ...north(900), ts: at(1, 8, 50) }] });
  assert.equal(run(out, at(1, 8, 55)).events.length, 0);
  // Passed by long before the hour does not count.
  const gone = rec(900, at(1, 8, 14), { trail: [{ ...north(10), ts: at(1, 7, 0) }, { ...north(900), ts: at(1, 8, 14) }] });
  assert.equal(run(gone, now).events[0].verdict, "late");
});

test("no fresh signal waits, then says it does not know", () => {
  const dl = at(1, 8, 15);
  const old = rec(1500, at(1, 7, 30));
  assert.equal(run(old, dl + MIN).changed, false);
  assert.equal(run(old, dl + LATE_WAIT_MS).events[0].verdict, "unknown");
  assert.equal(lateVerdict(place, rec(20, dl, { mode: "coarse" }), dl, dl + LATE_WAIT_MS), "unknown", "a blurred spot proves nothing");
  assert.equal(checkLate([place], () => undefined, dl + 10 * MIN).changed, false, "someone who left the circle");
});

test("the expectation stays on this phone and survives a change from the circle", () => {
  const self = "s".repeat(32);
  const shared = { ...place, sh: { w: 5, by: self, c: self } };
  assert.ok(!("late" in placeFields(shared)));
  const { places } = applyPlaceMsg([shared], [], { from: "z".repeat(32), self, msg: { op: "set", id: SCHOOL.id, w: 9, name: "Szkoła 2", lat: 52, lon: 21, radius: 250 } });
  assert.equal(places[0].name, "Szkoła 2");
  assert.deepEqual(places[0].late, LATE);
});

test("dayKey is the local date", () => assert.equal(dayKey(at(9, 0, 5)), "2024-01-09"));
