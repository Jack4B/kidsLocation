// Modern UI/UX additions (F2-12): quiet hours (SOS always exempt), GPS accuracy
// ring on map, speed-colored trail segments, signal quality chip, and native
// Android geo: navigation links.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

import { installDom } from "./dom-harness.mjs";

const harness = installDom({ interactive: true });
test.after(() => harness.stopTimers());

const { isQuietHours } = await import("../app/js/fmt.js");
const { createMapView, trailSegmentColor } = await import("../app/js/map.js");
const { renderFocusCard } = await import("../app/js/ui.js");

test("isQuietHours handles overnight 22:00-07:00 window accurately", () => {
  const at = (h, m = 0) => new Date(2026, 9, 14, h, m, 0).getTime();
  assert.equal(isQuietHours(at(21, 59)), false);
  assert.equal(isQuietHours(at(22, 0)), true);
  assert.equal(isQuietHours(at(23, 30)), true);
  assert.equal(isQuietHours(at(0, 0)), true);
  assert.equal(isQuietHours(at(6, 59)), true);
  assert.equal(isQuietHours(at(7, 0)), false);
  assert.equal(isQuietHours(at(14, 0)), false);
  assert.equal(isQuietHours(at(23, 0), 22, 22), false);
});

test("trailSegmentColor distinguishes walking, cycling/transit, and driving speeds", () => {
  const walk = trailSegmentColor(4, 160);
  const bike = trailSegmentColor(18, 160);
  const drive = trailSegmentColor(60, 160);
  assert.equal(walk, "hsl(160 70% 52%)");
  assert.notEqual(bike, walk);
  assert.notEqual(drive, bike);
  assert.notEqual(drive, walk);
});

test("map accuracy ring draws for moderate/weak GPS fixes and clears cleanly", () => {
  const circles = [];
  const polylines = [];
  globalThis.L = {
    map: () => ({
      setView() {},
      on() {},
      project: () => ({ x: 0, y: 0 }),
      unproject: () => ({ lat: 52.23, lng: 21.01 }),
      getZoom: () => 16,
      distance: () => 0,
      invalidateSize() {},
    }),
    control: { attribution: () => ({ addTo() {} }) },
    circle: (ll, opts) => {
      const c = { ll, opts, removed: false, addTo() { circles.push(this); return this; }, remove() { this.removed = true; } };
      return c;
    },
    polyline: (pts, opts) => {
      const p = { pts, opts, removed: false, addTo() { polylines.push(this); return this; }, remove() { this.removed = true; } };
      return p;
    },
    divIcon: (o) => o,
    marker: () => ({ on() {}, addTo() {}, setLatLng() {}, setZIndexOffset() {}, remove() {} }),
  };

  const view = createMapView(document.createElement("div"));

  // Very sharp GPS (<= 15 m) needs no distracting circle.
  view.setAccuracyRing(52.23, 21.01, 10);
  assert.equal(circles.length, 0);

  // 45 m accuracy draws a translucent accuracy ring.
  view.setAccuracyRing(52.23, 21.01, 45);
  assert.equal(circles.length, 1);
  assert.equal(circles[0].opts.radius, 45);
  assert.equal(circles[0].opts.className, "accuracy-ring");

  // Clearing removes the ring.
  view.clearAccuracyRing();
  assert.equal(circles[0].removed, true);

  // Speed-colored trail splits walking and driving segments.
  const t0 = 1_700_000_000_000;
  view.setTrail(
    "m1",
    [
      { lat: 52.23, lon: 21.01, ts: t0 },
      { lat: 52.2301, lon: 21.01, ts: t0 + 10_000 }, // ~4 km/h walking
      { lat: 52.232, lon: 21.01, ts: t0 + 20_000 }, // ~76 km/h driving
    ],
    140,
  );
  assert.ok(polylines.length >= 2);
  assert.notEqual(polylines[0].opts.color, polylines[polylines.length - 1].opts.color);
});

test("renderFocusCard shows GPS vs approximate accuracy chips and uses geo: URI on Android", () => {
  const origCreate = document.createElement;
  const findByClass = (node, cls) => {
    for (const c of node?.children || []) {
      const names = String(c?.className || "").split(/\s+/);
      if (names.includes(cls) || c?.classList?.contains(cls)) return c;
      const hit = findByClass(c, cls);
      if (hit) return hit;
    }
    return null;
  };
  const attachQs = (el) => {
    el.querySelector = (sel) => {
      const m = /^\.([A-Za-z0-9_-]+)$/.exec(sel);
      return m ? findByClass(el, m[1]) : null;
    };
    return el;
  };
  document.createElement = (tag) => attachQs(origCreate(tag));
  try {
    const root = document.createElement("section");
    const textOf = (n) => (n?.children?.length ? n.children.map(textOf).join("") : n?.textContent || "");

    const baseCtx = {
      now: Date.now(),
      mePos: null,
      statusOf: () => "live",
      trailOn: false,
      onTrailToggle: () => {},
      onClose: () => {},
      ask: null,
      trailAllowed: false,
      timeline: [],
      onWrite: () => {},
      verified: true,
      keysChanged: false,
    };

    renderFocusCard(root, { id: "a".repeat(32), name: "Zosia", lat: 52.23, lon: 21.01, acc: 12, ts: Date.now() }, { ...baseCtx, isAndroid: true });
    const accChip = root.querySelector(".fc-acc");
    assert.equal(textOf(accChip), "GPS, 12 m");
    assert.equal(accChip.classList.contains("fc-chip-good"), true);
    assert.equal(accChip.classList.contains("fc-chip-warn"), false);
    const dir = root.querySelector(".fc-directions");
    assert.match(dir.href, /^geo:52\.23000,21\.01000\?q=52\.23000,21\.01000\(Zosia\)$/);

    renderFocusCard(root, { id: "a".repeat(32), name: "Zosia", lat: 52.23, lon: 21.01, acc: 140, ts: Date.now() }, { ...baseCtx, isAndroid: false });
    assert.equal(textOf(accChip), "Approximate, 140 m");
    assert.equal(accChip.classList.contains("fc-chip-warn"), true);
    assert.equal(accChip.classList.contains("fc-chip-good"), false);
    assert.match(dir.href, /^https:\/\/www\.openstreetmap\.org\/\?mlat=52\.23000&mlon=21\.01000/);
  } finally {
    document.createElement = origCreate;
  }
});

test("quiet hours in main.js never block emergency SOS notifications", () => {
  const main = readFileSync(new URL("../app/js/main.js", import.meta.url), "utf8");
  const fn = main.slice(main.indexOf("function notifyEvent"), main.indexOf("function cancelEventNotification"));
  assert.match(fn, /const urgent = kind === "sos";/);
  assert.match(fn, /if \(!urgent && state\.settings\.quietHours === true && isQuietHours\(\)\) return;/);
});
