import { test } from "node:test";
import assert from "node:assert/strict";
import {
  createPlaceTracker,
  placeContaining,
  nearAnyPlace,
  sanitizePlaces,
  validPlace,
  newPlaceId,
  EXIT_FACTOR,
  EXIT_PAD_M,
  MIN_FLIP_MS,
  POINT_MAX_AGE_MS,
  MAX_PLACES,
  MAX_ACC_M,
  ACC_CONFIDENCE_CAP_M,
  LEAVE_MAX_ACC_M,
  LEAVE_CONFIRM_ACC_M,
  LEAVE_CONFIRM_MS,
  APPROACH_PAD_M,
  APPROACH_COOLDOWN_MS,
  MAX_SPEED_MS,
  fenceSnap,
  announces,
} from "../app/js/places.js";

// About 1 degree of latitude = 111,320 m; walk north by meters from a base.
const BASE = { lat: 40.0, lon: -75.0 };
const north = (m) => ({ lat: BASE.lat + m / 111320, lon: BASE.lon });

const HOME = { id: "aaaaaaaa", name: "Home", lat: BASE.lat, lon: BASE.lon, radius: 250 };
const SCHOOL = { id: "bbbbbbbb", name: "School", lat: north(2000).lat, lon: BASE.lon, radius: 250 };
const exitAt = (p) => p.radius * EXIT_FACTOR + EXIT_PAD_M;

test("validPlace accepts a good record and rejects junk", () => {
  assert.ok(validPlace(HOME));
  assert.ok(!validPlace(null));
  assert.ok(!validPlace({ ...HOME, radius: 123 }));
  assert.ok(!validPlace({ ...HOME, name: "" }));
  assert.ok(!validPlace({ ...HOME, name: "x".repeat(25) }));
  assert.ok(!validPlace({ ...HOME, lat: 91 }));
  assert.ok(!validPlace({ ...HOME, id: "nothex!!" }));
});

test("sanitizePlaces filters and caps", () => {
  const many = Array.from({ length: 20 }, (_, i) => ({
    ...HOME,
    id: i.toString(16).padStart(8, "0"),
  }));
  assert.equal(sanitizePlaces(many).length, MAX_PLACES);
  assert.deepEqual(sanitizePlaces("nope"), []);
  assert.deepEqual(sanitizePlaces([HOME, { bad: true }]), [HOME]);
});

test("newPlaceId is 8 hex chars", () => {
  assert.match(newPlaceId(), /^[0-9a-f]{8}$/);
});

test("placeContaining picks the nearest overlapping place", () => {
  const a = { ...HOME, id: "aaaaaaaa", radius: 500 };
  const b = { ...HOME, id: "bbbbbbbb", radius: 500, lat: north(300).lat };
  const hit = placeContaining([a, b], north(280).lat, BASE.lon);
  assert.equal(hit.id, "bbbbbbbb");
});

test("first sight inside a place adopts it silently", () => {
  const t = createPlaceTracker([HOME]);
  const ev = t.update("m1", BASE.lat, BASE.lon, { now: 1000 });
  assert.deepEqual(ev, []);
  assert.equal(t.placeFor("m1").name, "Home");
});

test("walking in fires arrive, walking out fires leave past hysteresis", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  assert.deepEqual(t.update("m1", north(5000).lat, BASE.lon, { now }), []);

  now += MIN_FLIP_MS + 1000;
  const inEv = t.update("m1", north(100).lat, BASE.lon, { now });
  assert.equal(inEv.length, 1);
  assert.equal(inEv[0].type, "arrive");
  assert.equal(inEv[0].placeName, "Home");

  // Just past the enter radius but inside the exit boundary: still home.
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", north(300).lat, BASE.lon, { now }), []);
  assert.equal(t.placeFor("m1").name, "Home");

  // Past radius * EXIT_FACTOR + EXIT_PAD: left.
  now += MIN_FLIP_MS + 1000;
  const outEv = t.update("m1", north(exitAt(HOME) + 20).lat, BASE.lon, { now });
  assert.equal(outEv.length, 1);
  assert.equal(outEv[0].type, "leave");
  assert.equal(t.placeFor("m1"), null);
});

test("boundary jitter inside the cooldown cannot flap", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  assert.equal(t.update("m1", north(200).lat, BASE.lon, { now }).length, 1);

  // Seconds later GPS spits a point well outside: suppressed by cooldown.
  now += 5000;
  assert.deepEqual(t.update("m1", north(exitAt(HOME) + 50).lat, BASE.lon, { now }), []);
  assert.equal(t.placeFor("m1").name, "Home");

  // After the cooldown the same point counts.
  now += MIN_FLIP_MS;
  assert.equal(t.update("m1", north(exitAt(HOME) + 50).lat, BASE.lon, { now }).length, 1);
});

test("leaving one place straight into another fires both events", () => {
  const near = { ...SCHOOL, lat: north(HOME.radius * EXIT_FACTOR + EXIT_PAD_M + 120).lat };
  const t = createPlaceTracker([HOME, near]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  const evs = t.update("m1", near.lat, near.lon, { now });
  assert.deepEqual(
    evs.map((e) => e.type),
    ["leave", "arrive"],
  );
  assert.equal(t.placeFor("m1").name, "School");
});

test("coarse and stale points say nothing", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { mode: "coarse", now }), []);
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { ts: now - POINT_MAX_AGE_MS - 1, now }), []);
  assert.equal(t.placeFor("m1"), null);
});

test("deleting a place forgets it without firing leave", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now });
  assert.equal(t.placeFor("m1").name, "Home");
  t.setPlaces([]);
  assert.equal(t.placeFor("m1"), null);
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", north(5000).lat, BASE.lon, { now }), []);
});

test("no places means no work and no events", () => {
  const t = createPlaceTracker([]);
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { now: 1000 }), []);
  assert.equal(t.placeFor("m1"), null);
});

test("sinceFor reports when the member arrived", () => {
  const t = createPlaceTracker([HOME]);
  let now = 5000;
  t.update("m1", north(5000).lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  t.update("m1", BASE.lat, BASE.lon, { now });
  assert.equal(t.sinceFor("m1"), now);
  assert.equal(t.sinceFor("nobody"), null);
});

test("arrivedAtFor: first sight inside is not an arrival anyone saw", () => {
  const t = createPlaceTracker([HOME]);
  t.update("m1", BASE.lat, BASE.lon, { ts: 900, now: 1000 });
  assert.equal(t.placeFor("m1").name, "Home");
  assert.equal(t.arrivedAtFor("m1"), null);
  assert.equal(t.arrivedAtFor("nobody"), null);
});

test("arrivedAtFor: a seen arrival carries the inside fix's own time, and leaving clears it", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { ts: now - 50, now });
  assert.equal(t.arrivedAtFor("m1"), null);
  now += MIN_FLIP_MS + 1000;
  const fixTs = now - 4000;
  t.update("m1", north(100).lat, BASE.lon, { ts: fixTs, now });
  assert.equal(t.arrivedAtFor("m1"), fixTs, "the fix's time, not the time this phone heard about it");

  // Staying put does not move the arrival.
  now += MIN_FLIP_MS + 1000;
  t.update("m1", BASE.lat, BASE.lon, { ts: now, now });
  assert.equal(t.arrivedAtFor("m1"), fixTs);

  now += MIN_FLIP_MS + 1000;
  t.update("m1", north(exitAt(HOME) + 20).lat, BASE.lon, { ts: now, now });
  assert.equal(t.placeFor("m1"), null);
  assert.equal(t.arrivedAtFor("m1"), null);
});

test("arrivedAtFor: a sender clock running ahead cannot date an arrival in the future", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  t.update("m1", BASE.lat, BASE.lon, { ts: now + 9 * 60_000, now });
  assert.equal(t.arrivedAtFor("m1"), now);
});

test("arrivedAtFor: walking from one place into the next dates the second arrival", () => {
  const near = { ...SCHOOL, lat: north(HOME.radius * EXIT_FACTOR + EXIT_PAD_M + 120).lat };
  const t = createPlaceTracker([HOME, near]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  t.update("m1", near.lat, near.lon, { ts: now - 10, now });
  assert.equal(t.placeFor("m1").name, "School");
  assert.equal(t.arrivedAtFor("m1"), now - 10);
});

test("arrivedAtFor: deleting the place forgets the arrival", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  t.update("m1", BASE.lat, BASE.lon, { ts: now, now });
  assert.equal(t.arrivedAtFor("m1"), now);
  t.setPlaces([]);
  assert.equal(t.arrivedAtFor("m1"), null);
  t.setPlaces([HOME]);
  assert.equal(t.arrivedAtFor("m1"), null, "a place that comes back does not bring the old arrival with it");
});

test("a coarse fix hides the place until a precise one, and a return is not an arrival", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  t.update("m1", BASE.lat, BASE.lon, { ts: now, now });
  assert.equal(t.placeFor("m1").name, "Home");
  assert.equal(t.arrivedAtFor("m1"), now);

  now += 60_000;
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { mode: "coarse", now }), []);
  assert.equal(t.placeFor("m1"), null, "a grid point a kilometer wide cannot say which place");
  assert.equal(t.arrivedAtFor("m1"), null);
  assert.equal(t.sinceFor("m1"), null);

  now += 60_000;
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { ts: now, now }), [], "precise again at Home fires nothing");
  assert.equal(t.placeFor("m1").name, "Home");
  assert.equal(t.arrivedAtFor("m1"), null, "nobody saw when she got back");
});

test("an arrival found on the first precise fix after coarse is not dated", () => {
  const t = createPlaceTracker([HOME, SCHOOL]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  t.update("m1", north(1000).lat, BASE.lon, { mode: "coarse", now });
  now += 10 * 60_000;
  const evs = t.update("m1", SCHOOL.lat, SCHOOL.lon, { ts: now, now });
  assert.deepEqual(
    evs.map((e) => `${e.type} ${e.placeName}`),
    ["leave Home", "arrive School"],
  );
  assert.equal(t.placeFor("m1").name, "School");
  assert.equal(t.arrivedAtFor("m1"), null);

  // The next arrival this phone does watch is dated again.
  now += 30 * 60_000;
  t.update("m1", north(5000).lat, BASE.lon, { ts: now, now });
  assert.equal(t.placeFor("m1"), null);
  now += 30 * 60_000;
  t.update("m1", BASE.lat, BASE.lon, { ts: now, now });
  assert.equal(t.placeFor("m1").name, "Home");
  assert.equal(t.arrivedAtFor("m1"), now);
});

test("forget drops a member's state", () => {
  const t = createPlaceTracker([HOME]);
  t.update("m1", BASE.lat, BASE.lon, { now: 1000 });
  t.forget("m1");
  // Re-seen inside: adopted silently again, not announced.
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { now: 2000 }), []);
});

test("a fence flag is a valid optional place field, junk is not", () => {
  assert.ok(validPlace({ ...HOME, fence: true }));
  assert.ok(validPlace({ ...HOME, fence: false }));
  assert.ok(!validPlace({ ...HOME, fence: "yes" }));
});

test("fenceSnap: inside a fenced place snaps to its center, outside does not", () => {
  const fenced = { ...HOME, fence: true };
  const hit = fenceSnap([fenced, SCHOOL], north(100).lat, BASE.lon);
  assert.equal(hit.id, HOME.id);
  assert.equal(hit.lat, HOME.lat);
  assert.equal(fenceSnap([fenced, SCHOOL], north(5000).lat, BASE.lon), null);
});

test("fenceSnap: an unfenced place never snaps, and truthy junk is not a fence", () => {
  assert.equal(fenceSnap([HOME], BASE.lat, BASE.lon), null);
  assert.equal(fenceSnap([{ ...HOME, fence: 1 }], BASE.lat, BASE.lon), null);
});

test("fenceSnap: an SOS never snaps, even dead center in a fenced place", () => {
  const fenced = { ...HOME, fence: true };
  assert.equal(fenceSnap([fenced], BASE.lat, BASE.lon, { sos: true }), null);
});

test("a hopeless accuracy radius says nothing about a place", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { now });
  now += MIN_FLIP_MS + 1000;
  // Dead center of Home, but the fix could be anywhere in a 200 m circle.
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { now, acc: MAX_ACC_M + 50 }), []);
  assert.equal(t.placeFor("m1"), null);
});

test("an uncertain fix at the rim neither enters nor leaves", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { now });

  // 230 m out with 40 m of slop: touching the 250 m circle is not being in it.
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", north(230).lat, BASE.lon, { now, acc: 40 }), []);
  assert.equal(t.placeFor("m1"), null);

  // The same walk with a sharp fix enters.
  now += MIN_FLIP_MS + 1000;
  assert.equal(t.update("m1", north(230).lat, BASE.lon, { now, acc: 10 }).length, 1);

  // Just past the exit line with 40 m of slop: not clearly out, still home.
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", north(exitAt(HOME) + 20).lat, BASE.lon, { now, acc: 40 }), []);
  assert.equal(t.placeFor("m1").name, "Home");

  // A vague 100 m cell-tower fix cannot declare someone left Home.
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", north(exitAt(HOME) + ACC_CONFIDENCE_CAP_M + 30).lat, BASE.lon, { now, acc: 100 }), []);
  assert.equal(t.placeFor("m1").name, "Home");

  // Clearly past the exit boundary with a sharp GPS fix: left.
  now += MIN_FLIP_MS + 1000;
  assert.equal(t.update("m1", north(exitAt(HOME) + 50).lat, BASE.lon, { now, acc: 15 }).length, 1);
});

test("accuracy confidence is capped so big slop cannot wall off a place forever", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(5000).lat, BASE.lon, { now });
  // 100 m of slop capped to ACC_CONFIDENCE_CAP_M: dead center still enters.
  now += MIN_FLIP_MS + 1000;
  assert.equal(t.update("m1", BASE.lat, BASE.lon, { now, acc: 100 }).length, 1);
});

test("a single cell-tower handoff outside Home/School does not trigger leave, two confirmed fixes do", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now, acc: 15 });
  assert.equal(t.placeFor("m1").name, "Home");

  // Single 55 m accuracy tower jump 600 m away: held pending confirmation.
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", north(600).lat, BASE.lon, { now, acc: 55 }), []);
  assert.equal(t.placeFor("m1").name, "Home");

  // Next fix returns home: false alarm canceled cleanly.
  now += 20_000;
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { now, acc: 20 }), []);
  assert.equal(t.placeFor("m1").name, "Home");

  // Now actually walking away with moderate accuracy (55 m): first fix waits, second after LEAVE_CONFIRM_MS leaves.
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", north(600).lat, BASE.lon, { now, acc: 55 }), []);
  now += LEAVE_CONFIRM_MS;
  const evs = t.update("m1", north(640).lat, BASE.lon, { now, acc: 55 });
  assert.equal(evs.length, 1);
  assert.equal(evs[0].type, "leave");
  assert.equal(t.placeFor("m1"), null);
});

test("a fix vaguer than LEAVE_MAX_ACC_M never triggers leave even twice", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now, acc: 15 });
  now += MIN_FLIP_MS + 1000;
  assert.deepEqual(t.update("m1", north(800).lat, BASE.lon, { now, acc: LEAVE_MAX_ACC_M + 20 }), []);
  now += LEAVE_CONFIRM_MS + 5000;
  assert.deepEqual(t.update("m1", north(850).lat, BASE.lon, { now, acc: LEAVE_MAX_ACC_M + 20 }), []);
  assert.equal(t.placeFor("m1").name, "Home");
});

test("50 m radius is valid and nearAnyPlace detects the approach ring", () => {
  const tight = { id: "cccccccc", name: "Home", lat: BASE.lat, lon: BASE.lon, radius: 50 };
  assert.ok(validPlace(tight));
  assert.equal(nearAnyPlace([tight], north(50 + APPROACH_PAD_M - 10).lat, BASE.lon)?.id, tight.id);
  assert.equal(nearAnyPlace([tight], north(50 + APPROACH_PAD_M + 50).lat, BASE.lon), null);
});

test("approach event fires once when moving closer to a place and respects cooldown", () => {
  const t = createPlaceTracker([HOME]);
  let now = 1000;
  t.update("m1", north(900).lat, BASE.lon, { now, acc: 12, approach: true });
  now += 30_000;
  // Moving closer by 300 m into the approach ring (600 m from center, outside 250 m radius).
  const evs = t.update("m1", north(600).lat, BASE.lon, { now, acc: 12, approach: true });
  assert.equal(evs.length, 1);
  assert.equal(evs[0].type, "approach");
  assert.equal(evs[0].placeName, "Home");
  // Moving even closer right away does not spam another approach alert.
  now += 20_000;
  assert.deepEqual(t.update("m1", north(450).lat, BASE.lon, { now, acc: 12, approach: true }), []);
  // After cooldown, approaching again can fire.
  now += APPROACH_COOLDOWN_MS + 1000;
  t.update("m1", north(700).lat, BASE.lon, { now, acc: 12, approach: true });
  now += 20_000;
  const again = t.update("m1", north(500).lat, BASE.lon, { now, acc: 12, approach: true });
  assert.equal(again.length, 1);
  assert.equal(again[0].type, "approach");
});

test("a teleport is a glitch until a second fix agrees", () => {
  const t = createPlaceTracker([HOME, SCHOOL]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now });
  assert.equal(t.placeFor("m1").name, "Home");

  // 2 km in 2 seconds: impossible. No leave, no arrive.
  now += 2000;
  assert.deepEqual(t.update("m1", SCHOOL.lat, SCHOOL.lon, { now }), []);
  assert.equal(t.placeFor("m1").name, "Home");

  // The next fix is back on the old track: glitch discarded, still home.
  now += 2000;
  assert.deepEqual(t.update("m1", BASE.lat, BASE.lon, { now }), []);
  assert.equal(t.placeFor("m1").name, "Home");
});

test("a confirmed relocation fires the transitions for real", () => {
  const t = createPlaceTracker([HOME, SCHOOL]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now });

  // Impossible jump to School: held as a glitch.
  now += 2000;
  assert.deepEqual(t.update("m1", SCHOOL.lat, SCHOOL.lon, { now }), []);

  // A second fix agrees with the jump: the move was real, and the cooldown
  // has passed, so leave-and-arrive fire from the confirmed point.
  now += MIN_FLIP_MS + 1000;
  const evs = t.update("m1", SCHOOL.lat, SCHOOL.lon, { now });
  assert.deepEqual(
    evs.map((e) => e.type),
    ["leave", "arrive"],
  );
  assert.equal(t.placeFor("m1").name, "School");
});

test("plausible speed never trips the glitch gate", () => {
  const t = createPlaceTracker([HOME, SCHOOL]);
  let now = 1000;
  t.update("m1", BASE.lat, BASE.lon, { now });
  // 2 km at just under the cap: a fast train, not a glitch.
  const dt = Math.ceil(2000 / (MAX_SPEED_MS - 5)) * 1000;
  now += Math.max(dt, MIN_FLIP_MS + 1000);
  const evs = t.update("m1", SCHOOL.lat, SCHOOL.lon, { now });
  assert.deepEqual(
    evs.map((e) => e.type),
    ["leave", "arrive"],
  );
});

test("a place with no alerts field announces both ways", () => {
  assert.equal(HOME.alerts, undefined);
  assert.ok(validPlace(HOME), "a place saved before the choice existed still loads");
  assert.ok(announces(HOME, "arrive"));
  assert.ok(announces(HOME, "leave"));
  assert.ok(announces({ ...HOME, alerts: "arrive" }, "arrive"));
  assert.ok(!announces({ ...HOME, alerts: "arrive" }, "leave"));
  assert.ok(!announces({ ...HOME, alerts: "leave" }, "arrive"));
  assert.ok(!announces({ ...HOME, alerts: "off" }, "arrive"));
  assert.ok(!announces({ ...HOME, alerts: "off" }, "leave"));
});

test("validPlace refuses an unknown alerts value", () => {
  for (const alerts of ["both", "arrive", "leave", "off"]) assert.ok(validPlace({ ...HOME, alerts }), alerts);
  for (const alerts of ["sometimes", "", null, true, 1, ["arrive"]]) {
    assert.ok(!validPlace({ ...HOME, alerts }), `alerts ${JSON.stringify(alerts)}`);
  }
  assert.deepEqual(sanitizePlaces([{ ...HOME, alerts: "nope" }, SCHOOL]), [SCHOOL]);
});

test("people at rest within the error of their fix are drawn at the middle of the place", async () => {
  const { gatherPoint } = await import("../app/js/places.js");
  const home = { lat: 40.7, lon: -73.9, radius: 250 };
  const at = (m, over = {}) => ({ lat: 40.7 + m / 111194.9, lon: -73.9, acc: 20, act: "s", ...over });
  assert.deepEqual(gatherPoint(home, at(35)), { lat: 40.7, lon: -73.9 });
  assert.deepEqual(gatherPoint(home, at(90, { acc: 50 })), { lat: 40.7, lon: -73.9 });
  assert.equal(gatherPoint(home, at(90)), null);
  assert.equal(gatherPoint(home, at(150, { acc: 140 })), null, "the cap holds");
  assert.deepEqual(gatherPoint(home, at(55), true), { lat: 40.7, lon: -73.9 }, "no hopping at the edge");
  for (const act of ["w", "c", "d"]) assert.equal(gatherPoint(home, at(10, { act })), null);
  assert.equal(gatherPoint(home, at(10, { spd: 3 })), null);
  assert.equal(gatherPoint(home, at(10, { mode: "coarse" })), null);
  assert.equal(gatherPoint(null, at(10)), null);
});
