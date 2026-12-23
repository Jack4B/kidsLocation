// "Home in about 12 min": worked out on this phone from the positions it
// already has. No map service is asked, so it is a guess from how fast the
// straight-line distance shrinks; that speed already carries the bends of the road.

import { haversineMeters } from "./fmt.js";

const MIN = 60 * 1000;
export const ETA_WINDOW_MS = 8 * MIN;
export const ETA_MIN_SPAN_MS = 2 * MIN;
export const ETA_FRESH_MS = 3 * MIN;
export const ETA_MAX_MIN = 120;
// Slower than a stroll is not on the way.
const MIN_CLOSING_MPS = 0.6;
// Part of the way travelled that has to bring them closer.
const MIN_HEADING = 0.55;

// trail: [{lat, lon, ts}], places: [{name, lat, lon, radius}]. Returns { place, min } or null.
export function arrival(trail, places, now = Date.now()) {
  const pts = (trail || []).filter((p) => p && Number.isFinite(p.ts) && now - p.ts <= ETA_WINDOW_MS && p.ts <= now + MIN);
  if (pts.length < 3) return null;
  const first = pts[0];
  const last = pts[pts.length - 1];
  const span = last.ts - first.ts;
  if (span < ETA_MIN_SPAN_MS || now - last.ts > ETA_FRESH_MS) return null;
  let walked = 0;
  for (let i = 1; i < pts.length; i++) walked += haversineMeters(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon);
  if (!walked) return null;
  let best = null;
  for (const pl of places || []) {
    const from = haversineMeters(first.lat, first.lon, pl.lat, pl.lon);
    const left = haversineMeters(last.lat, last.lon, pl.lat, pl.lon) - pl.radius;
    if (left <= 0) continue;
    const closer = from - pl.radius - left;
    const heading = closer / walked;
    const mps = closer / (span / 1000);
    if (mps < MIN_CLOSING_MPS || heading < MIN_HEADING) continue;
    const min = Math.max(1, Math.round((left / mps - (now - last.ts) / 1000) / 60));
    if (min > ETA_MAX_MIN) continue;
    // Two places on one road: the nearer one is where they get to first.
    if (!best || min < best.min) best = { place: pl.name, min };
  }
  return best;
}
