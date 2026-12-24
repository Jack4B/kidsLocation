// The engine surface for a native interface (Compose on Android). The web
// app keeps all logic, keys and the protocol; a native screen only reads a
// plain snapshot of what to show and sends back named commands. Pure: no DOM,
// no network, no storage, so the shape is table-testable.
//
// Only fields a screen needs leave this module. Never keys, secrets, the
// relay address, invite links or chat text: a snapshot crosses into Kotlin
// and must be safe to hold there.

import { cleanTel } from "./phone.js";
import { cleanText } from "./wire.js";
import { validPin } from "./shareguard.js";

export const ENGINE_VERSION = 1;

// Commands a native screen may send. Anything else is refused by name.
export const COMMANDS = Object.freeze([
  "share.toggle",
  "sos.fire",
  "sos.cancel",
  "checkin",
  "member.focus",
  "chat.open",
  "settings.set",
  "settings.open",
  "settings.web",
  "history.clear",
  "tab.open",
  "alert.act",
  "share.window",
  "timer.open",
  "sos.help",
  "member.unfocus",
  "member.ask",
  "map.style",
  "phone.ring",
  "phone.quiet",
  "phone.lost",
  "phone.found",
  "profile.set",
  "phone.pin",
]);

// Tabs a native screen may open (R2-5b).
export const TABS = Object.freeze(["map", "chat", "places", "circle"]);

// Groups of the web settings sheet a native screen may open directly.
export const WEB_FOCUS = Object.freeze(["lock", "keys", "rekey", "advanced", "share", "data", "danger", "about"]);

// How long a share may run before it stops by itself; 0 means it does not.
export const SHARE_WINDOWS = Object.freeze([0, 3600000, 7200000, 14400000]);

// Settings a native screen may change through "settings.set", with the
// values each accepts. Everything else stays behind the web settings sheet.
export const SETTABLE = Object.freeze({
  placeAlerts: "boolean",
  batAlerts: "boolean",
  quietHours: "boolean",
  detailAlerts: "boolean",
  detailOnLock: "boolean",
  chatPreview: "boolean",
  chatOnLock: "boolean",
  showActivity: "boolean",
  stillSave: "boolean",
  trail: "boolean",
  speedAlertKmh: "speed",
  theme: ["auto", "light", "dark"],
  precision: ["precise", "coarse"],
  cadence: [15, 60, 300],
  steady: "boolean",
  units: ["auto", "metric", "imperial"],
  historyDays: [1, 7, 30],
});

const num = (v) => (Number.isFinite(v) ? v : null);
const str = (v, max) => (typeof v === "string" ? v.slice(0, max) : null);

function member(r, ctx) {
  return {
    id: str(r.id, 32),
    name: str(r.name, 24),
    emoji: str(r.emoji, 8),
    hue: num(r.hue),
    lat: num(r.lat),
    lon: num(r.lon),
    acc: num(r.acc),
    bat: num(r.bat),
    ts: num(r.ts),
    posTs: num(r.posTs),
    status: ctx.statusOf(r),
    act: ["s", "w", "c", "d"].includes(r.act) ? r.act : null,
    st: str(r.st, 24),
    due: num(r.due),
    place: ctx.placeOf(r.id),
    unread: ctx.unreadOf(r.id),
    verified: ctx.verifiedOf(r.id),
    phone: ctx.phoneOf(r),
    eta: ctx.etaOf(r),
  };
}

// inputs: { now, sharing, sosActive, locked, demo, circleName, me, members,
// settings, unread, statusOf(rec), placeOf(id), unreadOf(id) }
export function buildSnapshot(inputs) {
  const ctx = {
    statusOf: inputs.statusOf || (() => "live"),
    placeOf: (id) => str(inputs.placeOf?.(id), 24),
    unreadOf: (id) => Math.max(0, Number(inputs.unreadOf?.(id)) || 0),
    verifiedOf: (id) => inputs.verifiedOf?.(id) === true,
    // How findable their phone is, and what may keep it quiet (phone.js phoneView).
    phoneOf: (r) => {
      const p = inputs.phoneOf?.(r);
      if (!p) return null;
      return { can: p.can === true, why: str(p.why, 16), vendor: str(p.vendor, 16), ring: str(p.ring, 8), lost: str(p.lost, 8), pin: str(p.pin, 8) };
    },
    etaOf: (r) => {
      const e = inputs.etaOf?.(r);
      return e ? { place: str(e.place, 24), min: num(e.min) } : null;
    },
  };
  const settings = {};
  for (const key of Object.keys(SETTABLE)) {
    if (inputs.settings && key in inputs.settings) settings[key] = inputs.settings[key];
  }
  const me = inputs.me
    ? { id: str(inputs.me.id, 32), name: str(inputs.me.name, 24), lat: num(inputs.me.lat), lon: num(inputs.me.lon), acc: num(inputs.me.acc) }
    : null;
  return {
    v: ENGINE_VERSION,
    now: num(inputs.now),
    sharing: !!inputs.sharing,
    sos: !!inputs.sosActive,
    locked: !!inputs.locked,
    demo: !!inputs.demo,
    circleName: str(inputs.circleName, 24) || "",
    me,
    // What the circle sees of this phone's owner, for the profile screen.
    profile: inputs.profile
      ? { name: str(inputs.profile.name, 24) || "", emoji: str(inputs.profile.emoji, 8) || "", st: str(inputs.profile.st, 24) || "", hue: num(inputs.profile.hue) }
      : null,
    members: (inputs.members || []).map((r) => member(r, ctx)),
    unread: Math.max(0, Number(inputs.unread) || 0),
    // The person whose panel is open, whether they can be asked to check in,
    // and why the circle may not see this phone ("" when all is well).
    focus: str(inputs.focus, 32),
    ask: ["ready", "asked", "busy"].includes(inputs.ask) ? inputs.ask : null,
    note: str(inputs.note, 160) || "",
    // The cards that ask for attention; the buttons travel as words, never as code.
    alerts: (inputs.alerts || []).slice(0, 5).map((x) => ({
      id: str(x.id, 80),
      kind: ["sos", "warn", "info"].includes(x.kind) ? x.kind : "warn",
      title: str(x.title, 120) || "",
      text: str(x.text, 500) || "",
      actions: (x.actions || []).slice(0, 3).map((a) => str(a, 60) || ""),
    })),
    shareUntil: num(inputs.shareUntil),
    sosHelp: !!inputs.sosHelp,
    settings,
  };
}

function settingOk(key, value) {
  const rule = SETTABLE[key];
  if (!rule) return false;
  if (rule === "boolean") return typeof value === "boolean";
  if (rule === "speed") return Number.isInteger(value) && value >= 0 && value <= 250;
  return rule.includes(value);
}

// Checks a command from native code and hands it to its handler. Returns
// { ok: true } or { ok: false, error }. args arrives as JSON text from the
// bridge, or as an object from tests.
export async function runCommand(handlers, name, args) {
  if (!COMMANDS.includes(name)) return { ok: false, error: "unknown command" };
  let a = args;
  if (typeof a === "string") {
    try {
      a = a ? JSON.parse(a) : {};
    } catch {
      return { ok: false, error: "bad args" };
    }
  }
  if (a === null || typeof a !== "object" || Array.isArray(a)) a = {};
  if (name === "member.focus" || name === "member.ask" || name === "chat.open") {
    if (a.id != null && !/^[0-9a-f]{32}$/.test(String(a.id))) return { ok: false, error: "bad id" };
  }
  if (name.startsWith("phone.")) {
    if (!/^[0-9a-f]{32}$/.test(String(a.id))) return { ok: false, error: "bad id" };
    if (name === "phone.lost" && !cleanTel(a.tel)) return { ok: false, error: "bad phone" };
    if (name === "phone.pin" && !validPin(a.pin)) return { ok: false, error: "bad pin" };
  }
  if (name === "profile.set") {
    a = { name: cleanText(a.name, 24).trim(), emoji: cleanText(a.emoji, 8).trim(), st: cleanText(a.st, 24).trim(), ...(Number.isInteger(a.hue) && a.hue >= 0 && a.hue < 360 ? { hue: a.hue } : {}) };
    if (!a.name || !a.emoji) return { ok: false, error: "bad profile" };
  }
  if (name === "alert.act" && (typeof a.id !== "string" || !Number.isInteger(a.action) || a.action < 0)) return { ok: false, error: "bad alert" };
  if (name === "share.window" && !SHARE_WINDOWS.includes(a.ms)) return { ok: false, error: "bad window" };
  if (name === "tab.open" && !TABS.includes(a.tab)) return { ok: false, error: "bad tab" };
  if (name === "settings.set" && !settingOk(a.key, a.value)) return { ok: false, error: "bad setting" };
  if (name === "settings.web" && a.focus != null && !WEB_FOCUS.includes(a.focus)) a = { ...a, focus: null };
  const fn = handlers[name];
  if (typeof fn !== "function") return { ok: false, error: "not available" };
  try {
    await fn(a);
    return { ok: true };
  } catch {
    return { ok: false, error: "failed" };
  }
}
