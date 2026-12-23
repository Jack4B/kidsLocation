// Travel history kept on this phone (R2-3): up to 30 days of the points this
// phone received for each member of the circle, and its own. Pure: buckets,
// thinning and pruning only; main.js stores each day bucket under the same
// at-rest rule as the chat archive. Nothing here is ever sent: the relay
// keeps only the protocol's short window and the ratchet forgets old keys,
// so a phone can only remember what it saw.

import { haversineMeters } from "./fmt.js";

export const HISTORY_DAY_CHOICES = Object.freeze([1, 7, 30]);
export const HISTORY_DEFAULT_DAYS = 30;
// A point is kept when it is this far from the last kept one...
export const KEEP_MOVE_M = 25;
// ...or this long after it, so a long stay still shows when it ended.
export const KEEP_EVERY_MS = 5 * 60 * 1000;
// Hard cap per member per day, far above a busy day after thinning.
export const DAY_CAP = 3000;

const pad = (n) => String(n).padStart(2, "0");

// Local calendar day, like "2026-12-23": what a person means by "yesterday".
export function dayKey(ts) {
  const d = new Date(ts);
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function dayStart(key) {
  const [y, m, d] = key.split("-").map(Number);
  return new Date(y, m - 1, d).getTime();
}

export const isDayKey = (s) => typeof s === "string" && /^\d{4}-\d{2}-\d{2}$/.test(s);

const okPoint = (p) =>
  p && Number.isFinite(p.lat) && Number.isFinite(p.lon) && Number.isFinite(p.ts) &&
  Math.abs(p.lat) <= 90 && Math.abs(p.lon) <= 180;

// bucket: { [memberId]: [[ts, lat, lon], ...] } sorted by ts. Returns true
// when the point was kept. Compact arrays keep a sealed day small.
export function addPoint(bucket, memberId, p) {
  if (!okPoint(p) || typeof memberId !== "string" || !memberId) return false;
  const list = bucket[memberId] || (bucket[memberId] = []);
  const last = list[list.length - 1];
  if (last) {
    if (p.ts <= last[0]) return false;
    const moved = haversineMeters(last[1], last[2], p.lat, p.lon);
    if (moved < KEEP_MOVE_M && p.ts - last[0] < KEEP_EVERY_MS) return false;
  }
  if (list.length >= DAY_CAP) return false;
  list.push([p.ts, Math.round(p.lat * 1e6) / 1e6, Math.round(p.lon * 1e6) / 1e6]);
  return true;
}

export function pointsOf(bucket, memberId) {
  return (bucket?.[memberId] || []).map(([ts, lat, lon]) => ({ ts, lat, lon }));
}

// Day keys older than `days` calendar days before now go.
export function expiredDays(keys, now, days) {
  const keep = Math.max(1, days | 0);
  const cutoff = dayStart(dayKey(now)) - (keep - 1) * 24 * 60 * 60 * 1000;
  return keys.filter((k) => isDayKey(k) && dayStart(k) < cutoff);
}

// A light reading of a bucket for a day list: points and metres per member.
export function daySummary(bucket) {
  const out = {};
  for (const [id, list] of Object.entries(bucket || {})) {
    let meters = 0;
    for (let i = 1; i < list.length; i++) meters += haversineMeters(list[i - 1][1], list[i - 1][2], list[i][1], list[i][2]);
    out[id] = { points: list.length, meters: Math.round(meters) };
  }
  return out;
}

// Stored day plus what this session added to it: every member's points by
// time, one per timestamp, capped like a live day.
export function mergeBuckets(stored, added) {
  const out = {};
  for (const id of new Set([...Object.keys(stored || {}), ...Object.keys(added || {})])) {
    const seen = new Map();
    for (const p of [...(stored?.[id] || []), ...(added?.[id] || [])]) {
      if (Array.isArray(p) && p.length === 3 && p.every(Number.isFinite)) seen.set(p[0], p);
    }
    out[id] = [...seen.values()].sort((a, b) => a[0] - b[0]).slice(-DAY_CAP);
  }
  return out;
}
