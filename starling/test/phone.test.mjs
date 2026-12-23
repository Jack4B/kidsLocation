import { test } from "node:test";
import assert from "node:assert/strict";
import { checkPin, makeGuard, sanitizeGuard } from "../app/js/shareguard.js";
import { PAD_LEN, PAD_RESERVE } from "../app/js/wire.js";
import {
  addOrder, applyOrder, cleanNote, cleanTel, dropReplaced, dueOrders, emptyOwn, orderFields, ownProblems, phoneView,
  readPhoneMsg, sanitizeOrders, sanitizeOwn, settleOrders, stateFields, ORDER_KEEP_MS, ORDER_RESEND_MS, PIN_KEEP_MS, PROBLEMS, RING_KEEP_MS,
} from "../app/js/phone.js";

const ME = "a".repeat(32);
const KID = "b".repeat(32);
const NOW = 1_800_000_000_000;

test("a phone number is digits, with a country code at most", () => {
  assert.equal(cleanTel(" +48 600 100 200 "), "+48 600 100 200");
  for (const bad of ["", "abc", "12", "600<b>100", "tel:600100200", "(((((-----", null]) assert.equal(cleanTel(bad), "");
});

test("the longest order and state fit the padded post", () => {
  for (const x of ["ż".repeat(400), "\"".repeat(400), "\u{1F4F1}".repeat(400), "\u20ac".repeat(400)]) {
    const f = { v: 2, ts: NOW, ...orderFields({ op: "lost", to: KID, w: NOW, tel: "+48 600 100 200 (12)", x }) };
    assert.ok(new TextEncoder().encode(JSON.stringify(f)).length <= PAD_LEN - PAD_RESERVE, x[0]);
  }
  const s = { v: 2, ts: NOW, ...stateFields({ p: [...PROBLEMS], m: "samsung", rc: NOW, ring: true, lc: NOW, lost: true, pc: NOW, guard: true }) };
  assert.ok(JSON.stringify(s).length <= PAD_LEN - PAD_RESERVE);
});

test("messages survive the trip and broken ones are refused", () => {
  const o = orderFields({ op: "lost", to: KID, w: NOW, tel: "600100200", x: "Zadzwoń, proszę" });
  assert.deepEqual(readPhoneMsg(o, NOW), { op: "lost", to: KID, w: NOW, tel: "600100200", x: "Zadzwoń, proszę" });
  assert.equal(readPhoneMsg({ ...o, tel: "x" }, NOW), null);
  assert.equal(readPhoneMsg({ ...o, to: "zz" }, NOW), null);
  assert.equal(readPhoneMsg({ ...o, op: "wipe" }, NOW), null);
  assert.equal(readPhoneMsg({ ...o, w: NOW + 3_600_000 }, NOW), null, "a write from the future would block every later one");
  const s = readPhoneMsg({ t: "phone", op: "state", p: ["saver", "nope", "restricted"], m: "nokia", rc: "x", ri: 1, lc: NOW, lo: 0 }, NOW);
  assert.deepEqual(s, { op: "state", p: ["restricted", "saver"], m: "other", rc: 0, ring: true, lc: NOW, lost: false, pc: 0, guard: false });
});

test("a phone obeys each order once, the newest wins, an old ring stays silent", () => {
  const own = emptyOwn(KID);
  const a = applyOrder(own, { op: "ring", to: KID, w: NOW }, NOW + 1000);
  assert.equal(a.act, "ring");
  assert.equal(applyOrder(a.own, { op: "ring", to: KID, w: NOW }, NOW + 2000), null, "the same order again");
  assert.equal(applyOrder(a.own, { op: "quiet", to: KID, w: NOW - 1 }, NOW), null, "an older one");
  const late = applyOrder(own, { op: "ring", to: KID, w: NOW }, NOW + RING_KEEP_MS);
  assert.equal(late.act, "quiet");
  assert.equal(late.own.ring, false);
  const l = applyOrder(a.own, { op: "lost", to: KID, w: NOW }, NOW + 5 * 24 * 3_600_000);
  assert.equal(l.act, "lost");
  assert.equal(l.own.lost, true);
  assert.equal(applyOrder(l.own, { op: "found", to: KID, w: NOW + 1 }, NOW).own.lost, false);
});

test("a waiting order is sent again until the phone says it obeyed", () => {
  let q = addOrder([], { op: "lost", to: KID, c: ME, tel: "600100200", x: "" }, NOW);
  assert.equal(dueOrders(q, ME, NOW).length, 1);
  q = q.map((o) => ({ ...o, at: NOW }));
  assert.equal(dueOrders(q, ME, NOW + ORDER_RESEND_MS - 1).length, 0);
  assert.equal(dueOrders(q, ME, NOW + ORDER_RESEND_MS).length, 1);
  assert.equal(settleOrders(q, { self: ME, stateOf: () => ({ rc: 0, lc: NOW - 1 }), now: NOW }).length, 1);
  assert.equal(settleOrders(q, { self: ME, stateOf: () => ({ rc: 0, lc: NOW }), now: NOW }).length, 0);
  assert.equal(settleOrders(q, { self: ME, stateOf: () => null, now: NOW + ORDER_KEEP_MS }).length, 0);
  assert.equal(dropReplaced(q, ME, { op: "found", to: KID, w: NOW + 1 }).length, 0, "another member called it off");
  assert.equal(dropReplaced(q, ME, { op: "quiet", to: KID, w: NOW + 1 }).length, 1, "that was about the ring");
  assert.deepEqual(sanitizeOrders(JSON.parse(JSON.stringify(q)), NOW), q);
});

test("a new order replaces the last and is always newer than it", () => {
  let q = addOrder([], { op: "ring", to: KID, c: ME }, NOW);
  q = addOrder(q, { op: "quiet", to: KID, c: ME, after: NOW + 50 }, NOW);
  assert.equal(q.length, 1);
  assert.equal(q[0].op, "quiet");
  assert.equal(q[0].w, NOW + 51);
});

test("stored state is checked and never comes back ringing", () => {
  assert.deepEqual(sanitizeOwn({ c: KID, rc: 5, ring: true, lc: -1, lost: true }), { c: KID, rc: 5, ring: false, lc: 0, lost: true, pc: 0 });
  assert.deepEqual(sanitizeOwn("x"), emptyOwn());
});

test("reasons: the worst first, a kill only while fresh", () => {
  assert.deepEqual(ownProblems(["saver", "restricted"], { at: NOW - 1000 }, NOW), ["restricted", "killed", "saver"]);
  assert.deepEqual(ownProblems([], { at: NOW - 4 * 24 * 3_600_000 }, NOW), []);
  assert.deepEqual(ownProblems([], null, NOW), []);
});

test("what a screen says about a phone", () => {
  const base = { now: NOW, bat: 0.5, state: null, orders: [], self: ME, id: KID };
  assert.deepEqual(phoneView({ ...base, status: "live" }), { can: false, why: null, vendor: "other", ring: null, lost: null, pin: null });
  assert.equal(phoneView({ ...base, status: "stale" }).why, "silent");
  assert.equal(phoneView({ ...base, status: "stale", bat: 0.03 }).why, "battery");
  const state = { p: ["killed"], m: "xiaomi", rc: NOW, ring: true, lc: NOW, lost: true, ts: NOW };
  assert.deepEqual(phoneView({ ...base, status: "stale", state }), { can: true, why: "killed", vendor: "xiaomi", ring: "on", lost: "on", pin: null });
  assert.equal(phoneView({ ...base, status: "live", state, now: NOW + 5 * 60_000 }).ring, null, "a ring whose end got lost is over");
  const ring = addOrder([], { op: "ring", to: KID, c: ME }, NOW);
  const late = NOW + RING_KEEP_MS;
  const see = (orders, now) => phoneView({ ...base, status: "live", state: { ...state, ring: false, rc: 0 }, orders, now }).ring;
  assert.equal(see(ring, NOW), "sending");
  assert.equal(see([{ ...ring[0], at: NOW }], NOW), "sent");
  assert.equal(see([{ ...ring[0], at: NOW }], late), "missed");
  assert.equal(dueOrders(ring, ME, late).length, 0, "too late to be sent");
  assert.equal(settleOrders(ring, { self: ME, stateOf: () => null, now: late }).length, 1, "still said to be missed");
  assert.equal(settleOrders(ring, { self: ME, stateOf: () => null, now: late + 3_600_000 }).length, 0);
  const orders = addOrder([], { op: "found", to: KID, c: ME, after: NOW }, NOW);
  assert.equal(phoneView({ ...base, status: "live", state, orders }).lost, "ending");
});

test("a new parent PIN: carried as a hash, obeyed once, never an old one", async () => {
  const g = await makeGuard("4821");
  const order = addOrder([], { op: "pin", to: KID, c: ME, k: g.salt, h: g.hash }, NOW);
  const wire = { v: 2, ts: NOW, ...orderFields(order[0]) };
  assert.ok(JSON.stringify(wire).length <= PAD_LEN - PAD_RESERVE);
  assert.ok(!JSON.stringify(wire).includes("4821"));
  const msg = readPhoneMsg(wire, NOW);
  const r = applyOrder(emptyOwn(KID), msg, NOW);
  assert.equal(r.act, "pin");
  assert.equal((await checkPin(sanitizeGuard({ v: 1, salt: msg.k, hash: msg.h }), "4821", NOW)).ok, true);
  assert.equal(applyOrder(r.own, msg, NOW), null);
  assert.equal(applyOrder(emptyOwn(KID), msg, NOW + PIN_KEEP_MS).act, "none");
  assert.equal(readPhoneMsg({ ...wire, h: "x" }, NOW), null);
  const state = { p: [], m: "other", rc: 0, ring: false, lc: 0, lost: false, pc: 0, guard: true, ts: NOW };
  const see = (orders) => phoneView({ status: "live", bat: 1, now: NOW, state, orders, self: ME, id: KID }).pin;
  assert.equal(see([]), "ready");
  assert.equal(see(order), "sending");
  assert.equal(settleOrders(order, { self: ME, stateOf: () => ({ ...state, pc: NOW }), now: NOW }).length, 0);
});
