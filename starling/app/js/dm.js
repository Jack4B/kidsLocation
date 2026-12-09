// Private 1-on-1 family messages (t: "dm"), sealed end-to-end between two
// circle members using their already-pinned P-256 ECDH keys.
//
// Spec: docs/adr/ADR-003-czat-prywatny.md.
// Lives outside frozen crypto.js and wire.js; rides inside the standard
// 512-byte circle envelope so the relay cannot tell a DM from a circle chat
// or a position post.

import { PAD_LEN, PAD_RESERVE, ECDH_PK_LEN, b64uDecode, b64uEncode, cleanText } from "./wire.js";

const subtle = globalThis.crypto.subtle;
const te = new TextEncoder();
const td = new TextDecoder();

const jsonBytes = (v) => te.encode(JSON.stringify(v)).length;

export const DM_SOFT_CHARS = 220;
export const DM_BUDGET = PAD_LEN - PAD_RESERVE;
const WORST_ENVELOPE = {
  v: 2,
  ts: Number.MAX_SAFE_INTEGER,
  t: "dm",
  to: "0".repeat(32),
  k: "A".repeat(11),
  q: Number.MAX_SAFE_INTEGER,
  ct: "",
};
const CT_B64_MAX = DM_BUDGET - jsonBytes(WORST_ENVELOPE);
// Base64url expands 3 bytes to 4 chars; AES-GCM adds a 16-byte tag.
export const DM_TEXT_BUDGET = Math.floor((CT_B64_MAX * 3) / 4) - 16;

const KEY_RE = /^[A-Za-z0-9_-]{11}$/;
const ID_RE = /^[0-9a-f]{32}$/;
const B64U_RE = /^[A-Za-z0-9_-]+$/;

export function normalizeDm(raw) {
  if (typeof raw !== "string") return "";
  return cleanText(raw.replace(/[\r\n\t\u2028\u2029]+/g, " "), 4096).trim();
}

export const dmCharCount = (s) => Array.from(s).length;
export const dmTextBytes = (s) => te.encode(String(s)).length;

export function dmMeasure(raw) {
  const text = normalizeDm(raw);
  const chars = dmCharCount(text);
  const bytes = dmTextBytes(text);
  const bytesLeft = DM_TEXT_BUDGET - bytes;
  const limit = Math.min(DM_SOFT_CHARS, chars + bytesLeft);
  let reason = null;
  if (!chars) reason = "empty";
  else if (chars > DM_SOFT_CHARS) reason = "chars";
  else if (bytesLeft < 0) reason = "bytes";
  return { text, chars, bytes, bytesLeft, limit, ok: reason === null, reason };
}

async function hkdfBytes(secret, info, lenBytes) {
  const key = await subtle.importKey("raw", secret, "HKDF", false, ["deriveBits"]);
  const bits = await subtle.deriveBits(
    { name: "HKDF", hash: "SHA-256", salt: new Uint8Array(32), info: te.encode(info) },
    key,
    lenBytes * 8,
  );
  return new Uint8Array(bits);
}

async function deriveDmMaterial(ecdhPrivate, peerEpkBytes, from, to, k, q) {
  if (!(peerEpkBytes instanceof Uint8Array) || peerEpkBytes.length !== ECDH_PK_LEN) {
    throw new Error("dm: bad peer key");
  }
  const peerPub = await subtle.importKey("raw", peerEpkBytes, { name: "ECDH", namedCurve: "P-256" }, false, []);
  const shared = new Uint8Array(await subtle.deriveBits({ name: "ECDH", public: peerPub }, ecdhPrivate, 256));
  const ctx = `${from}|${to}|${k}|${q}`;
  try {
    const rawKey = await hkdfBytes(shared, `starling/v2/dm/key|${ctx}`, 32);
    const iv = await hkdfBytes(shared, `starling/v2/dm/iv|${ctx}`, 12);
    const key = await subtle.importKey("raw", rawKey, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
    rawKey.fill(0);
    const aad = te.encode(`starling/v2/dm|${ctx}`);
    return { key, iv, aad };
  } finally {
    shared.fill(0);
  }
}

export async function sealDm({ ecdhPrivate, peerEpkBytes, from, to, k, q, x }) {
  if (!ID_RE.test(from) || !ID_RE.test(to) || from === to) throw new Error("dm: bad member id");
  if (!KEY_RE.test(k)) throw new Error("dm: bad id");
  if (!Number.isSafeInteger(q) || q < 1) throw new Error("dm: bad sequence number");
  const m = dmMeasure(x);
  if (!m.ok) throw new Error(`dm: ${m.reason}`);
  const { key, iv, aad } = await deriveDmMaterial(ecdhPrivate, peerEpkBytes, from, to, k, q);
  const ct = new Uint8Array(await subtle.encrypt({ name: "AES-GCM", iv, additionalData: aad }, key, te.encode(m.text)));
  const fields = { t: "dm", to, k, q, ct: b64uEncode(ct) };
  if (jsonBytes({ v: 2, ts: Number.MAX_SAFE_INTEGER, ...fields }) > DM_BUDGET) {
    throw new Error("dm: envelope over budget");
  }
  return fields;
}

export function readDmShape(obj) {
  if (!obj || obj.t !== "dm") return null;
  if (typeof obj.to !== "string" || !ID_RE.test(obj.to)) return null;
  if (typeof obj.k !== "string" || !KEY_RE.test(obj.k)) return null;
  if (!Number.isSafeInteger(obj.q) || obj.q < 1) return null;
  if (typeof obj.ct !== "string" || obj.ct.length < 22 || obj.ct.length > CT_B64_MAX || !B64U_RE.test(obj.ct)) return null;
  return { to: obj.to, k: obj.k, q: obj.q, ct: obj.ct };
}

export async function openDm({ ecdhPrivate, senderEpkBytes, from, selfId, obj }) {
  if (!ID_RE.test(from) || !ID_RE.test(selfId) || from === selfId) return null;
  const shape = readDmShape(obj);
  if (!shape || shape.to !== selfId) return null;
  try {
    const ct = b64uDecode(shape.ct);
    const { key, iv, aad } = await deriveDmMaterial(ecdhPrivate, senderEpkBytes, from, selfId, shape.k, shape.q);
    const pt = await subtle.decrypt({ name: "AES-GCM", iv, additionalData: aad }, key, ct);
    const x = normalizeDm(td.decode(pt).slice(0, 1024));
    if (!x) return null;
    return { k: shape.k, q: shape.q, x, to: shape.to };
  } catch {
    return null;
  }
}
