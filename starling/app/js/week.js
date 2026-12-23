// The last seven days in numbers, per person, from the travel history kept on
// this phone. Pure: reads day buckets, stores and sends nothing.

import { buildTimeline } from "./timeline.js";
import { dayKey, dayStart, daySummary, pointsOf } from "./history.js";

const DAY_MS = 24 * 60 * 60 * 1000;
export const WEEK_DAYS = 7;

export function weekKeys(now = Date.now()) {
  const d = new Date(now);
  // By the calendar, not by 24 hours: a clock change must not skip a day.
  return Array.from({ length: WEEK_DAYS }, (_, i) => dayKey(new Date(d.getFullYear(), d.getMonth(), d.getDate() - i, 12).getTime()));
}

export const isHome = (name) => /^(dom|home)\b/i.test((name || "").trim());

// buckets: [{ day, bucket }]. Returns { [memberId]: { days, meters, awayMs, maxKmh, places } }
// where awayMs is null when no place is called home, and places is
// [{ name, visits, ms }], most time first, home left out.
export function weekSummary(buckets, places = [], now = Date.now()) {
  const out = {};
  const hasHome = places.some((p) => isHome(p.name));
  for (const { day, bucket } of buckets) {
    const sums = daySummary(bucket);
    const end = Math.min(now, dayStart(day) + DAY_MS - 1);
    for (const id of Object.keys(bucket || {})) {
      const pts = pointsOf(bucket, id);
      if (!pts.length) continue;
      const m = (out[id] ||= { days: 0, meters: 0, awayMs: hasHome ? 0 : null, maxKmh: null, places: new Map() });
      m.days += 1;
      m.meters += sums[id]?.meters || 0;
      let before = null;
      for (const e of buildTimeline(pts, { now: end, windowMs: DAY_MS, places, max: 1000 }).reverse()) {
        const ms = e.end - e.start;
        const home = e.kind === "stay" && isHome(e.place);
        if (hasHome && !home) m.awayMs += ms;
        if (e.kind === "move" && e.maxKmh !== null && (m.maxKmh === null || e.maxKmh > m.maxKmh)) m.maxKmh = e.maxKmh;
        if (e.kind === "stay" && e.place && !home) {
          const p = m.places.get(e.place) || { name: e.place, visits: 0, ms: 0 };
          if (before !== e.place) p.visits += 1;
          p.ms += ms;
          m.places.set(e.place, p);
        }
        if (e.kind === "stay") before = e.place;
      }
    }
  }
  for (const m of Object.values(out)) m.places = [...m.places.values()].sort((a, b) => b.ms - a.ms);
  return out;
}
