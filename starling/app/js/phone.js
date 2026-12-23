// Finding a phone and knowing why one went quiet (docs/PHONE.md). Two things
// travel in a member's own stream, sealed and signed like a chat message:
//   an order: ring that phone, or put a message on its lock screen, or undo it,
//             or give it a new parent PIN when it is in child mode
//   a state:  what may stop a phone from sharing, and which orders it obeyed
// Pure: no DOM, no network, no storage.

import { cleanText } from "./wire.js";

const MIN = 60 * 1000;
const HOUR = 60 * MIN;
// A ring that arrives later than this is no longer looked for.
export const RING_KEEP_MS = 30 * MIN;
// A ring nobody answered is said so on the sender's screen for a while.
const RING_MISSED_MS = HOUR;
// The phone rings for 3 minutes; "ringing" older than this lost its ending on the way.
const RING_SHOWN_MS = 4 * MIN;
// An order waits for a phone that is off: the relay forgets after a day, so it is sent again.
export const ORDER_RESEND_MS = 3 * HOUR;
export const ORDER_KEEP_MS = 14 * 24 * HOUR;
export const STATE_RESEND_MS = 6 * HOUR;
// A switch flipped back and forth is not worth a post each time.
export const STATE_GAP_MS = 5 * MIN;
// How long a kill by the phone's own cleaner is still the likely reason.
export const KILL_FRESH_MS = 3 * 24 * HOUR;
// A write time further ahead than this would block every later order.
const AHEAD_MS = 5 * MIN;
export const TEXT_MAX = 140;
const TEXT_BYTES = 280;
// A new PIN is wanted now; one that turns up days later would surprise everybody.
export const PIN_KEEP_MS = 24 * HOUR;

export const OPS = Object.freeze(["ring", "quiet", "lost", "found", "pin"]);
// Worst first: the first one is what the circle is told.
export const PROBLEMS = Object.freeze(["location-off", "restricted", "killed", "autostart", "saver", "coarse", "optimized"]);
export const VENDORS = Object.freeze(["xiaomi", "realme", "samsung", "huawei", "vivo", "other"]);

const ID_RE = /^[0-9a-f]{32}$/;
// The salt and hash of shareguard.js makeGuard, in base64.
const SALT_RE = /^[A-Za-z0-9+/]{22}==$/;
const HASH_RE = /^[A-Za-z0-9+/]{43}=$/;
const TEL_RE = /^\+?[0-9 ()-]{5,20}$/;

export function cleanTel(s) {
  const tel = typeof s === "string" ? s.trim() : "";
  return TEL_RE.test(tel) && tel.replace(/\D/g, "").length >= 5 ? tel : "";
}

const bytes = (s) => new TextEncoder().encode(JSON.stringify(s)).length;
export function cleanNote(s) {
  let out = cleanText(s, TEXT_MAX);
  while (out && bytes(out) > TEXT_BYTES) out = [...out].slice(0, -1).join("");
  return out;
}

// What an order is about; the newest order of each topic wins.
export const topicOf = (op) => (op === "ring" || op === "quiet" ? "ring" : op === "pin" ? "pin" : "lost");
// Where a phone notes the last order of a topic it obeyed, and how long one is worth sending.
const MARK = { ring: "rc", lost: "lc", pin: "pc" };
export const markOf = (op, s) => s?.[MARK[topicOf(op)]] || 0;
const keepMs = (op) => ({ ring: RING_KEEP_MS, lost: ORDER_KEEP_MS, pin: PIN_KEEP_MS })[topicOf(op)];

const writeTime = (w, now) => Number.isSafeInteger(w) && w > 0 && w <= now + AHEAD_MS;

export function orderFields({ op, to, w, tel, x, k, h }) {
  const out = { t: "phone", op, to, w };
  if (op === "lost") Object.assign(out, { tel: cleanTel(tel), x: cleanNote(x) });
  if (op === "pin") Object.assign(out, { k, h });
  return out;
}

export function stateFields(s) {
  return { t: "phone", op: "state", p: s.p, m: s.m, rc: s.rc, ri: s.ring ? 1 : 0, lc: s.lc, lo: s.lost ? 1 : 0, pc: s.pc || 0, g: s.guard ? 1 : 0 };
}

// One received message in a checked shape, or null.
export function readPhoneMsg(obj, now = Date.now()) {
  if (!obj || obj.t !== "phone") return null;
  if (obj.op === "state") {
    const mark = (v) => (writeTime(v, now) ? v : 0);
    return {
      op: "state",
      p: PROBLEMS.filter((p) => Array.isArray(obj.p) && obj.p.includes(p)),
      m: VENDORS.includes(obj.m) ? obj.m : "other",
      rc: mark(obj.rc),
      ring: obj.ri === 1,
      lc: mark(obj.lc),
      lost: obj.lo === 1,
      pc: mark(obj.pc),
      guard: obj.g === 1,
    };
  }
  if (!OPS.includes(obj.op) || typeof obj.to !== "string" || !ID_RE.test(obj.to) || !writeTime(obj.w, now)) return null;
  const msg = { op: obj.op, to: obj.to, w: obj.w };
  if (obj.op === "lost") {
    msg.tel = cleanTel(obj.tel);
    msg.x = cleanNote(obj.x);
    if (!msg.tel) return null;
  }
  if (obj.op === "pin") {
    if (!SALT_RE.test(obj.k) || !HASH_RE.test(obj.h)) return null;
    Object.assign(msg, { k: obj.k, h: obj.h });
  }
  return msg;
}

export const emptyOwn = (c = null) => ({ c, rc: 0, ring: false, lc: 0, lost: false, pc: 0 });

export function sanitizeOwn(o) {
  if (!o || typeof o !== "object" || !ID_RE.test(o.c || "")) return emptyOwn();
  const n = (v) => (Number.isSafeInteger(v) && v > 0 ? v : 0);
  return { c: o.c, rc: n(o.rc), ring: false, lc: n(o.lc), lost: o.lost === true, pc: n(o.pc) };
}

// An order for this phone. Returns { own, act } where act is what the phone
// must now do, or null when the order is old or already obeyed.
export function applyOrder(own, msg, now = Date.now()) {
  const ring = topicOf(msg.op) === "ring";
  if (msg.w <= markOf(msg.op, own)) return null;
  if (msg.op === "pin") return { own: { ...own, pc: msg.w }, act: now - msg.w < PIN_KEEP_MS ? "pin" : "none" };
  if (ring) {
    const on = msg.op === "ring" && now - msg.w < RING_KEEP_MS;
    return { own: { ...own, rc: msg.w, ring: on }, act: on ? "ring" : "quiet" };
  }
  return { own: { ...own, lc: msg.w, lost: msg.op === "lost" }, act: msg.op };
}

export function sanitizeOrders(list, now = Date.now()) {
  if (!Array.isArray(list)) return [];
  return list
    .filter((o) => o && OPS.includes(o.op) && ID_RE.test(o.to || "") && ID_RE.test(o.c || "") && writeTime(o.w, now) && now - o.w < ORDER_KEEP_MS)
    .slice(-32)
    .map((o) => ({ ...orderFields(o), c: o.c, at: Number.isFinite(o.at) ? o.at : 0 }));
}

// A new order replaces the one it changes. w is always above the last one.
export function addOrder(orders, order, now = Date.now()) {
  const same = (o) => o.c === order.c && o.to === order.to && topicOf(o.op) === topicOf(order.op);
  const last = Math.max(0, ...orders.filter(same).map((o) => o.w), order.after || 0);
  const next = { ...orderFields({ ...order, w: Math.max(now, last + 1) }), c: order.c, at: 0 };
  return [...orders.filter((o) => !same(o)), next];
}

// Orders that no longer need sending: obeyed, replaced by someone else's, or too old.
// An obeyed one is kept as `done`, so the screen can still say what became of it.
export function settleOrders(orders, { self, stateOf, now = Date.now() }) {
  return orders.filter((o) => {
    if (o.c !== self) return now - o.w < ORDER_KEEP_MS;
    if (now - o.w >= keepMs(o.op) + (o.op === "ring" ? RING_MISSED_MS : 0)) return false;
    const s = stateOf(o.to);
    return !s || markOf(o.op, s) < o.w;
  });
}

export const dropReplaced = (orders, self, msg) =>
  orders.filter((o) => !(o.c === self && o.to === msg.to && topicOf(o.op) === topicOf(msg.op) && msg.w > o.w));

export const dueOrders = (orders, self, now = Date.now()) =>
  orders.filter((o) => o.c === self && ((o.at === 0 && (topicOf(o.op) !== "ring" || now - o.w < RING_KEEP_MS)) || (topicOf(o.op) !== "ring" && now - o.at >= ORDER_RESEND_MS)));

// What a phone says is wrong with it, from its own health and the last kill.
export function ownProblems(shareProblems, kill, now = Date.now()) {
  const killed = kill && Number.isFinite(kill.at) && now - kill.at < KILL_FRESH_MS;
  return PROBLEMS.filter((p) => (p === "killed" ? killed : shareProblems.includes(p)));
}

// What a screen shows about one person's phone.
//   why:  the likely reason it is quiet or may go quiet, or null
//   ring: null, "sending" (not on the relay yet), "sent", "on" (ringing), "missed"
//   lost: null, "sending", "sent", "on" (on its lock screen), "ending"
//   pin:  null (not in child mode), "ready", "sending", "sent"
export function phoneView({ status, bat, state, orders, self, id, now = Date.now() }) {
  const quiet = status === "stale";
  const pending = (topic) => orders.find((o) => o.c === self && o.to === id && topicOf(o.op) === topic);
  const ring = pending("ring");
  const lost = pending("lost");
  const pin = pending("pin");
  const sent = (o) => (o.at === 0 ? "sending" : "sent");
  const ringing = state?.ring && now - state.ts < RING_SHOWN_MS;
  const called = (o) => (o.op !== "ring" ? null : now - o.w >= RING_KEEP_MS ? "missed" : sent(o));
  let why = null;
  if (quiet && Number.isFinite(bat) && bat <= 0.05) why = "battery";
  else if (state?.p.length) why = state.p[0];
  else if (quiet) why = "silent";
  return {
    can: !!state,
    why,
    vendor: state?.m || "other",
    ring: ring ? called(ring) : ringing ? "on" : null,
    lost: lost ? (lost.op === "lost" ? sent(lost) : "ending") : state?.lost ? "on" : null,
    pin: pin ? sent(pin) : state?.guard ? "ready" : null,
  };
}
