// Decides which position fix becomes "where I am". Pure: no DOM, no network.
// GPS and network fixes interleave, and a vague one must not drag the pin off
// a sharp one.

import { haversineMeters } from "./fmt.js";

export const UNKNOWN_ACC_M = 1000;
export const HOLD_MS = 20000;
export const STILL_SHARP_ACC_M = 25;
// How many readings of a phone lying still the average remembers.
export const STILL_MEAN_MAX = 20;

const accOf = (fix) => (Number.isFinite(fix.acc) ? Math.max(1, fix.acc) : UNKNOWN_ACC_M);

export function createFixGate({ holdMs = HOLD_MS } = {}) {
  let held = null;
  // How much the averaged spot of a still phone already weighs, in 1/m2.
  let weight = 0;
  let counts = { adopted: 0, confirmed: 0, held: 0 };

  const adopt = (fix, now) => {
    held = { fix, at: now };
    weight = 0;
    counts.adopted++;
    return { fix, adopted: true };
  };

  return {
    take(fix, now, { still = false } = {}) {
      if (!held) return adopt(fix, now);
      const a = accOf(fix);
      const h = accOf(held.fix);
      const d = haversineMeters(held.fix.lat, held.fix.lon, fix.lat, fix.lon);
      // Indoors while still, a cell tower handoff can report 40-80 m accuracy
      // and sit within 1.5x of an earlier indoor fix while jumping hundreds of
      // meters. Keep the anchor unless a genuinely sharp GPS fix disagrees.
      if (still && a > STILL_SHARP_ACC_M && d > Math.max(h, a)) {
        counts.confirmed++;
        return { fix: { ...held.fix, ts: Math.max(held.fix.ts ?? 0, fix.ts ?? now) }, adopted: false };
      }
      // Lying still, fixes scatter around the true spot, and taking each new one
      // makes the pin wander. They are averaged instead, the sharper ones counting
      // for more. A clearly sharper one starts over; the claimed accuracy never
      // gets better than the best reading, because indoor errors are not independent.
      if (still && d <= Math.max(h, a) && a >= h * 0.6) {
        const w = 1 / (a * a);
        const had = Math.min(weight || 1 / (h * h), STILL_MEAN_MAX / (h * h));
        const k = w / (had + w);
        weight = had + w;
        counts.confirmed++;
        const mean = {
          ...held.fix,
          lat: held.fix.lat + (fix.lat - held.fix.lat) * k,
          lon: held.fix.lon + (fix.lon - held.fix.lon) * k,
          acc: Math.min(h, a),
          ts: Math.max(held.fix.ts ?? 0, fix.ts ?? now),
        };
        held = { fix: mean, at: held.at };
        return { fix: mean, adopted: false };
      }
      // A pure network fix should not yank a sharp GPS pin off its spot inside
      // the hold window even if its reported accuracy sits near 1.5x.
      const netVsGps = fix.prov === "network" && (held.fix.prov === "gps" || h <= STILL_SHARP_ACC_M) && a > STILL_SHARP_ACC_M;
      if (!netVsGps && a <= Math.max(h * 1.5, h + 10)) return adopt(fix, now);
      if (d <= a || still) {
        counts.confirmed++;
        return { fix: { ...held.fix, ts: Math.max(held.fix.ts ?? 0, fix.ts ?? now) }, adopted: false };
      }
      if (now - held.at < holdMs) {
        counts.held++;
        return { fix: held.fix, adopted: false };
      }
      return adopt(fix, now);
    },
    reset() {
      held = null;
      weight = 0;
      counts = { adopted: 0, confirmed: 0, held: 0 };
    },
    stats() {
      return { ...counts };
    },
  };
}
