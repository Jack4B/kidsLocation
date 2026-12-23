// "Did not get there on time": a place can say who should be in it by what
// hour on which days. Worked out on this phone from positions it already
// has; the expectation never travels, not even with a shared place.
//
// place.late = { at: "08:15", days: [1..7], who: [memberId], done: { day, ids } }
// Days run Monday (1) to Sunday (7). done keeps a restart from telling the
// same thing twice.

import { haversineMeters } from "./fmt.js";
import { EXIT_FACTOR, EXIT_PAD_M } from "./places.js";

const MIN = 60 * 1000;
// Being there this shortly before the hour counts as there.
export const LATE_LEAD_MS = 10 * MIN;
// With no fresh signal at the hour, wait this long before saying so.
export const LATE_WAIT_MS = 5 * MIN;
// A phone that wakes up later than this stays quiet: the news is old.
export const LATE_KEEP_MS = 60 * MIN;
export const LATE_DEFAULT = Object.freeze({ at: "08:15", days: Object.freeze([1, 2, 3, 4, 5]) });

const AT_RE = /^([01]\d|2[0-3]):[0-5]\d$/;
const DAY_RE = /^\d{4}-\d{2}-\d{2}$/;
const ID_RE = /^[A-Za-z0-9_-]{1,64}$/;
const ids = (a) => Array.isArray(a) && a.length <= 32 && a.every((x) => typeof x === "string" && ID_RE.test(x));

export const validTime = (at) => typeof at === "string" && AT_RE.test(at);

export function validLate(l) {
  return (
    typeof l === "object" &&
    l !== null &&
    validTime(l.at) &&
    Array.isArray(l.days) &&
    l.days.length <= 7 &&
    l.days.every((d) => Number.isInteger(d) && d >= 1 && d <= 7) &&
    ids(l.who) &&
    (l.done === undefined || (typeof l.done === "object" && l.done !== null && DAY_RE.test(l.done.day) && ids(l.done.ids)))
  );
}

export function dayKey(ts) {
  const d = new Date(ts);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

function deadlineOn(late, ts) {
  const d = new Date(ts);
  if (!late.days.includes(d.getDay() || 7)) return null;
  const [h, m] = late.at.split(":").map(Number);
  return new Date(d.getFullYear(), d.getMonth(), d.getDate(), h, m).getTime();
}

// The deadline that is being judged right now, or null. Yesterday's counts
// too: 23:50 is still news ten minutes past midnight.
export function openDeadline(late, now) {
  for (const day of [now, now - 24 * 60 * MIN]) {
    const at = deadlineOn(late, day);
    if (at !== null && now >= at && now - at <= LATE_KEEP_MS) return at;
  }
  return null;
}

// The same generous edge that decides someone has left: a jumpy fix at the
// school gate must not raise an alarm.
const within = (place, p) =>
  Number.isFinite(p?.lat) &&
  Number.isFinite(p?.lon) &&
  haversineMeters(p.lat, p.lon, place.lat, place.lon) <= place.radius * EXIT_FACTOR + EXIT_PAD_M;

// "there", "late", "unknown" (nothing to go by), or null for not yet.
export function lateVerdict(place, rec, deadline, now) {
  const since = deadline - LATE_LEAD_MS;
  const posTs = rec?.posTs ?? rec?.ts ?? 0;
  if (rec?.mode !== "coarse") {
    if (within(place, rec)) return "there";
    if ((rec?.trail || []).some((p) => p && p.ts >= since && within(place, p))) return "there";
    if (Number.isFinite(rec?.lat) && posTs >= since) return "late";
  }
  return now - deadline >= LATE_WAIT_MS ? "unknown" : null;
}

// Everything to say now: [{ place, id, verdict, deadline }], and the places
// with what was settled written down. Pure; members is a Map or a lookup.
export function checkLate(places, recOf, now) {
  const events = [];
  let changed = false;
  const next = places.map((place) => {
    const late = place.late;
    if (!late?.who?.length) return place;
    const deadline = openDeadline(late, now);
    if (deadline === null) return place;
    const day = dayKey(deadline);
    const done = late.done?.day === day ? [...late.done.ids] : [];
    const before = done.length;
    for (const id of late.who) {
      if (done.includes(id)) continue;
      const rec = recOf(id);
      if (!rec) continue;
      const verdict = lateVerdict(place, rec, deadline, now);
      if (!verdict) continue;
      done.push(id);
      if (verdict !== "there") events.push({ place, id, verdict, deadline });
    }
    if (done.length === before) return place;
    changed = true;
    return { ...place, late: { ...late, done: { day, ids: done } } };
  });
  return { events, places: changed ? next : places, changed };
}
