// Private 1-on-1 family chat (t: "dm", ADR-003): ECDH+HKDF+AES-GCM sealing,
// third-member confidentiality, 512 B wire budget, roster dispatch, controller
// thread isolation, archive round-trip, and chatview thread switcher.
import test from "node:test";
import assert from "node:assert/strict";

import { installDom } from "./dom-harness.mjs";

const harness = installDom({ interactive: true });
test.after(() => harness.stopTimers());

const { generateIdentity, newSeed, sealMessage, buildPost } = await import("../app/js/crypto.js");
const { PAD_LEN, PAD_RESERVE, b64uEncode } = await import("../app/js/wire.js");
const { epochAt } = await import("../app/js/ratchet.js");
const { openGeneration } = await import("../app/js/rekey.js");
const { createRoster } = await import("../app/js/net.js");
const {
  DM_SOFT_CHARS,
  DM_TEXT_BUDGET,
  dmMeasure,
  sealDm,
  openDm,
  readDmShape,
} = await import("../app/js/dm.js");
const {
  newChatKey,
  createChatController,
  sanitizeArchive,
} = await import("../app/js/chat.js");
const { mountChat } = await import("../app/js/chatview.js");

const te = new TextEncoder();
const jsonBytes = (v) => te.encode(JSON.stringify(v)).length;

test("sealDm and openDm round-trip between two members and stay opaque to a third", async () => {
  const alice = await generateIdentity();
  const bob = await generateIdentity();
  const charlie = await generateIdentity();

  const k = newChatKey();
  const text = "Wrócę o 17:30, kup proszę mleko!";
  const fields = await sealDm({
    ecdhPrivate: alice.ecdhPrivate,
    peerEpkBytes: bob.epk,
    from: alice.memberId,
    to: bob.memberId,
    k,
    q: 1,
    x: text,
  });

  assert.equal(fields.t, "dm");
  assert.equal(fields.to, bob.memberId);
  assert.equal(fields.k, k);
  assert.equal(fields.q, 1);
  assert.ok(readDmShape(fields));
  assert.ok(
    jsonBytes({ v: 2, ts: Number.MAX_SAFE_INTEGER, ...fields }) <= PAD_LEN - PAD_RESERVE,
    "DM envelope must fit inside the 512 B circle pad budget",
  );

  // Bob decrypts Alice's private message.
  const opened = await openDm({
    ecdhPrivate: bob.ecdhPrivate,
    senderEpkBytes: alice.epk,
    from: alice.memberId,
    selfId: bob.memberId,
    obj: fields,
  });
  assert.deepEqual(opened, { k, q: 1, x: text, to: bob.memberId });

  // Charlie (same circle, different ECDH key) cannot decrypt it either as himself
  // or by spoofing selfId = bob.memberId.
  assert.equal(
    await openDm({
      ecdhPrivate: charlie.ecdhPrivate,
      senderEpkBytes: alice.epk,
      from: alice.memberId,
      selfId: charlie.memberId,
      obj: fields,
    }),
    null,
  );
  assert.equal(
    await openDm({
      ecdhPrivate: charlie.ecdhPrivate,
      senderEpkBytes: alice.epk,
      from: alice.memberId,
      selfId: bob.memberId,
      obj: fields,
    }),
    null,
  );

  // Tampering with sequence number or ciphertext breaks authentication.
  assert.equal(
    await openDm({
      ecdhPrivate: bob.ecdhPrivate,
      senderEpkBytes: alice.epk,
      from: alice.memberId,
      selfId: bob.memberId,
      obj: { ...fields, q: 2 },
    }),
    null,
  );
  const flippedCt = (fields.ct[0] === "A" ? "B" : "A") + fields.ct.slice(1);
  assert.equal(
    await openDm({
      ecdhPrivate: bob.ecdhPrivate,
      senderEpkBytes: alice.epk,
      from: alice.memberId,
      selfId: bob.memberId,
      obj: { ...fields, ct: flippedCt },
    }),
    null,
  );
});

test("DM budget handles Polish UTF-8 characters honestly and never overflows 488 B", async () => {
  const alice = await generateIdentity();
  const bob = await generateIdentity();

  const maxPolish = "ą".repeat(Math.floor(DM_TEXT_BUDGET / 2));
  const mOk = dmMeasure(maxPolish);
  assert.equal(mOk.ok, true);

  const fields = await sealDm({
    ecdhPrivate: alice.ecdhPrivate,
    peerEpkBytes: bob.epk,
    from: alice.memberId,
    to: bob.memberId,
    k: newChatKey(),
    q: 99,
    x: maxPolish,
  });
  assert.ok(jsonBytes({ v: 2, ts: Number.MAX_SAFE_INTEGER, ...fields }) <= PAD_LEN - PAD_RESERVE);

  const opened = await openDm({
    ecdhPrivate: bob.ecdhPrivate,
    senderEpkBytes: alice.epk,
    from: alice.memberId,
    selfId: bob.memberId,
    obj: fields,
  });
  assert.equal(opened?.x, maxPolish);

  const tooManyChars = "a".repeat(DM_SOFT_CHARS + 1);
  assert.equal(dmMeasure(tooManyChars).reason, "chars");
  await assert.rejects(
    sealDm({
      ecdhPrivate: alice.ecdhPrivate,
      peerEpkBytes: bob.epk,
      from: alice.memberId,
      to: bob.memberId,
      k: newChatKey(),
      q: 1,
      x: tooManyChars,
    }),
    /dm: chars/,
  );

  const tooManyBytes = "ż".repeat(Math.floor(DM_TEXT_BUDGET / 2) + 1);
  assert.equal(dmMeasure(tooManyBytes).reason, "bytes");
});

test("createRoster dispatches t: dm to onDm without disturbing position or SOS records", async () => {
  const alice = await generateIdentity();
  const bob = await generateIdentity();
  const now = Date.now();
  const e = epochAt(now);
  const gen = await openGeneration({ seed: new Uint8Array(newSeed()), g: 0, e0: e });

  const pinned = new Map();
  const dms = [];
  const roster = createRoster({
    channelId: gen.channelId,
    ratchet: gen.ratchet,
    selfId: bob.memberId,
    pinned,
    onDm: (from, obj, ep, ts) => dms.push({ from, obj, ep, ts }),
  });

  const key = await gen.ratchet.keyFor(e, alice.memberId, now);
  const sosTs = now - 2000;
  const sosSealed = await sealMessage(key, gen.channelId, alice.memberId, e, sosTs, {
    v: 2,
    ts: sosTs,
    t: "sos",
    lat: 52.23,
    lon: 21.01,
  });
  const sosPost = await buildPost(alice, gen.channelId, e, sosSealed, sosTs);

  const dmFields = await sealDm({
    ecdhPrivate: alice.ecdhPrivate,
    peerEpkBytes: bob.epk,
    from: alice.memberId,
    to: bob.memberId,
    k: newChatKey(),
    q: 1,
    x: "Wszystko ok",
  });
  const dmTs = now - 1000;
  const dmSealed = await sealMessage(key, gen.channelId, alice.memberId, e, dmTs, {
    v: 2,
    ts: dmTs,
    ...dmFields,
  });
  const dmPost = await buildPost(alice, gen.channelId, e, dmSealed, dmTs);

  await roster.ingest(
    [
      {
        m: alice.memberId,
        alg: alice.alg,
        pk: b64uEncode(alice.pk),
        epk: b64uEncode(alice.epk),
        points: [
          { e: sosPost.e, ts: sosPost.ts, n: sosPost.n, c: sosPost.c, sig: sosPost.sig },
          { e: dmPost.e, ts: dmPost.ts, n: dmPost.n, c: dmPost.c, sig: dmPost.sig },
        ],
      },
    ],
    now,
  );

  assert.equal(dms.length, 1);
  assert.equal(dms[0].from, alice.memberId);
  assert.equal(dms[0].obj.t, "dm");
  assert.equal(roster.get(alice.memberId)?.type, "sos", "DM must not overwrite SOS state");
});

test("chat controller isolates circle and DM threads, tracks per-thread unread, retries DMs, and round-trips archive", async () => {
  const SELF = "1".repeat(32);
  const ALICE = "a".repeat(32);
  const BOB = "b".repeat(32);
  let t = 1_700_000_000_000;
  const sentGroup = [];
  const sentDm = [];
  let failNextDm = false;

  const ctrl = createChatController({
    now: () => (t += 1000),
    backoff: [1],
    maxTries: 1,
    send: async (fields) => {
      sentGroup.push(fields);
      return t;
    },
    sendDm: async (job) => {
      if (failNextDm) {
        failNextDm = false;
        throw new Error("offline");
      }
      sentDm.push(job);
      return t;
    },
  });
  ctrl.adopt(null, new Set([SELF]));
  ctrl.setCircle(SELF);

  // Incoming circle message + Alice DM + Bob DM.
  ctrl.receive(ALICE, { t: "chat", k: newChatKey(), q: 1, x: "Hej wszystkim" }, 1, t);
  ctrl.receiveDm(ALICE, { k: newChatKey(), q: 1, x: "Prywatnie od Ali" }, 1, t + 10);
  ctrl.receiveDm(BOB, { k: newChatKey(), q: 1, x: "Prywatnie od Boba" }, 1, t + 20);

  assert.equal(ctrl.items().length, 1);
  assert.equal(ctrl.items(ALICE).length, 1);
  assert.equal(ctrl.items(BOB).length, 1);
  assert.equal(ctrl.unread(), 3, "total unread spans circle and all DMs");
  assert.equal(ctrl.unread(null), 1);
  assert.equal(ctrl.unread(ALICE), 1);
  assert.equal(ctrl.unread(BOB), 1);

  // Marking Alice read leaves circle and Bob unread.
  ctrl.markRead(ALICE);
  assert.equal(ctrl.unread(ALICE), 0);
  assert.equal(ctrl.unread(null), 1);
  assert.equal(ctrl.unread(BOB), 1);
  assert.equal(ctrl.unread(), 2);

  // Posting a DM that fails first, then retrying keeps the peer and sends via sendDm.
  failNextDm = true;
  const res = ctrl.post("Tajna wiadomość", ALICE);
  assert.equal(res.ok, true);
  assert.equal(res.item.peer, ALICE);
  await new Promise((r) => setTimeout(r, 20));
  assert.equal(ctrl.items(ALICE).find((i) => i.id === res.item.id)?.st, "failed");

  assert.equal(ctrl.retry(res.item.id), true);
  await new Promise((r) => setTimeout(r, 20));
  assert.equal(sentDm.length, 1);
  assert.equal(sentDm[0].peer, ALICE);
  assert.equal(sentDm[0].k, res.item.k);
  assert.equal(sentGroup.length, 0);
  assert.equal(ctrl.items(ALICE).find((i) => i.id === res.item.id)?.st, "sent");

  // Archive sanitization preserves DM threads and drops corrupted peer ids.
  const raw = JSON.parse(JSON.stringify(ctrl.archive()));
  raw.circles[SELF].items.push({
    kind: "msg",
    id: "bad1",
    from: ALICE,
    peer: "not-a-hex-id",
    k: newChatKey(),
    q: 9,
    e: 1,
    ts: t,
    at: t,
    x: "should drop",
    mine: false,
  });
  const back = sanitizeArchive(raw, new Set([SELF]));
  const dmItems = back.circles[SELF].items.filter((it) => it.peer === ALICE);
  assert.equal(dmItems.length, 2);
  assert.equal(back.circles[SELF].items.some((it) => it.id === "bad1"), false);
  assert.equal(back.circles[SELF].dmQ[ALICE], 1);
  assert.ok(back.circles[SELF].reads[ALICE] > 0);
});

test("chatview renders thread switcher, updates header and DM counter ceiling, and routes post to active peer", () => {
  const A = "a".repeat(32);
  const B = "b".repeat(32);
  let active = null;
  const posted = [];
  const host = document.createElement("section");

  const find = (n, id) => (n?.dataset?.testid === id ? n : (n?.children || []).reduce((hit, c) => hit || find(c, id), null));
  const findAll = (n, id, out = []) => {
    if (n?.dataset?.testid === id) out.push(n);
    for (const c of n?.children || []) findAll(c, id, out);
    return out;
  };

  const view = mountChat(host, {
    items: () => [],
    activePeer: () => active,
    onSelectPeer: (p) => {
      active = p;
    },
    unreadOf: (p) => (p === A ? 2 : 0),
    nameOf: (id) => (id === A ? "Zosia" : id === B ? "Tomek" : "?"),
    people: () => [
      { id: A, name: "Zosia", hue: 300 },
      { id: B, name: "Tomek", hue: 200 },
    ],
    circleName: () => "Rodzina",
    post: (text, peer) => {
      posted.push({ text, peer });
      return { ok: true, item: { x: text } };
    },
    retry: () => {},
    markRead: () => {},
    available: () => ({ ok: true }),
    now: () => Date.UTC(2026, 9, 14, 12),
  });

  assert.equal(find(host, "chat-threads").hidden, false);
  // The screen starts on the list; the family conversation is its first row.
  assert.equal(view.listing(), true);
  assert.equal(find(host, "chat-thread-badge").textContent, "2");
  find(host, "chat-thread-all").dispatchEvent({ type: "click" });
  assert.equal(view.listing(), false);
  assert.equal(find(host, "chat-title").textContent, "Whole family");
  assert.equal(find(host, "chat-count").textContent, "0 / 280");
  assert.equal(view.showList(), true, "Back returns to the list");
  assert.equal(view.showList(), false);
  assert.equal(find(host, "chat-thread-badge").textContent, "2");

  // Switch to Zosia's private thread.
  const peers = findAll(host, "chat-thread-peer");
  assert.equal(peers.length, 2);
  peers[0].dispatchEvent({ type: "click" });
  assert.equal(active, A);
  assert.equal(find(host, "chat-title").textContent, "Zosia");
  assert.equal(find(host, "chat-count").textContent, `0 / ${DM_SOFT_CHARS}`);

  // Send a message in Zosia's private thread.
  view.input.value = "Gdzie jesteś?";
  view.input.dispatchEvent({ type: "input" });
  find(host, "chat-send").parentNode.dispatchEvent({ type: "submit", preventDefault() {} });
  assert.deepEqual(posted, [{ text: "Gdzie jesteś?", peer: A }]);
});
