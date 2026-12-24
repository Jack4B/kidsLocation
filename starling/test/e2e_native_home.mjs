// End to end: the page under the native home panel (R2-7). Phone A runs with a
// stand-in for the Android bridge; phone B is a plain browser sharing its spot.
// Checks what the panel reads (the snapshot) and what its commands do.
//   node test/e2e_native_home.mjs [screenshot-dir]
// Port 8947. Everything started here is stopped before exit.
import { spawn } from "node:child_process";
import { createRequire } from "node:module";
import { mkdirSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { setTimeout as sleep } from "node:timers/promises";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const PORT = 8947;
const BASE = `http://127.0.0.1:${PORT}`;
const SHOTS = path.resolve(process.argv[2] || path.join(ROOT, "test", "screenshots"));
mkdirSync(SHOTS, { recursive: true });

function loadPlaywright() {
  const require = createRequire(import.meta.url);
  for (const where of ["playwright", "/opt/node22/lib/node_modules/playwright", "/usr/lib/node_modules/playwright"]) {
    try {
      return require(where);
    } catch {
      // try the next place
    }
  }
  throw new Error("playwright not found");
}
const { chromium } = loadPlaywright();

const fails = [];
function check(name, cond, detail = "") {
  if (cond) console.log(`  ok   ${name}`);
  else {
    console.log(`  FAIL ${name} ${detail}`);
    fails.push(name);
  }
}

async function waitFor(fn, desc, { timeout = 30000, nudge } = {}) {
  const t0 = Date.now();
  let last;
  while (Date.now() - t0 < timeout) {
    last = await fn();
    if (last) return last;
    if (nudge) await nudge();
    await sleep(300);
  }
  throw new Error(`timeout waiting for ${desc}; last: ${JSON.stringify(last)}`);
}

const server = spawn(process.execPath, [path.join(ROOT, "test", "serve_local.mjs"), String(PORT)], {
  cwd: ROOT,
  env: { ...process.env, STARLING_TEST: "1", RATE_POST_MIN: "100000", RATE_GET_MIN: "100000" },
  stdio: "ignore",
});

let browser;
let a;
try {
  await waitFor(async () => {
    try {
      return (await fetch(`${BASE}/api/v2/health`)).ok;
    } catch {
      return false;
    }
  }, "relay health");
  console.log(`server up on ${BASE}`);

  browser = await chromium.launch();
  const phone = async (name, native = false) => {
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, colorScheme: "dark", permissions: ["geolocation"], geolocation: { latitude: 52.0, longitude: 21.0 } });
    const page = await ctx.newPage();
    // A wrapped app has no relay of its own: give it one, answered by the local server.
    await ctx.route("https://relay.example.org/**", async (route) => {
      const r = await route.fetch({ url: route.request().url().replace("https://relay.example.org", BASE) });
      await route.fulfill({ response: r, headers: { ...r.headers(), "access-control-allow-origin": "*", "access-control-allow-headers": "*" } });
    });
    if (native) {
      await page.addInitScript(() => {
        globalThis.__home = [];
        globalThis.__find = [];
        globalThis.__snap = null;
        globalThis.StarlingNative = {
          nativeHome: () => true,
          setHome: (on) => globalThis.__home.push(on),
          returnToSettings: () => (globalThis.__returned = (globalThis.__returned || 0) + 1),
          onEngineState: (json) => (globalThis.__snap = JSON.parse(json)),
          phoneRing: (who) => globalThis.__find.push(["ring", who]),
          phoneQuiet: () => globalThis.__find.push(["quiet"]),
          phoneLost: (json) => globalThis.__find.push(["lost", json && JSON.parse(json)]),
          phoneLostShown: () => false,
          systemKill: () => JSON.stringify({ why: "SwipeUpClean", at: Date.now() - 60000, notice: false }),
          deviceVendor: () => "xiaomi",
          courierArm: (json) => (globalThis.__arm = JSON.parse(json)),
          courierStop: () => (globalThis.__arm = null),
          quickResult: (sent) => globalThis.__find.push(["quick", sent]),
        };
      });
    }
    const errors = [];
    page.on("pageerror", (e) => errors.push(`pageerror: ${e.message}`));
    page.on("console", (m) => {
      if (m.type() === "error" && !/Failed to load resource/.test(m.text())) errors.push(`console: ${m.text()}`);
    });
    const state = () => page.evaluate(() => window.__starlingState?.() ?? null);
    const nudge = () => page.evaluate(() => window.dispatchEvent(new Event("online")));
    const click = (testid) => page.evaluate((id) => document.querySelector(`[data-testid="${id}"]`).click(), testid);
    return { name, ctx, page, errors, state, nudge, click };
  };

  a = await phone("A", true);
  const b = await phone("B");
  globalThis.phones = [a, b];

  // ---- A creates the circle
  await a.page.goto(`${BASE}/`);
  await waitFor(async () => (await a.state())?.screen === "onboarding", "A onboarding");
  await a.page.fill('[data-testid="start-relay-input"]', "https://relay.example.org");
  await a.click("start-relay-save");
  await waitFor(() => a.page.evaluate(() => !document.querySelector(".ov-wrap")), "relay saved");
  await a.click("onboarding-create");
  await a.page.fill(`[data-testid="identity-name"]`, "Marta", { timeout: 8000 });
  await a.click("identity-save");
  const invite = await waitFor(
    () => a.page.evaluate(() => {
      const el = document.querySelector('[data-testid="invite-link"]');
      return el && el.textContent.includes("#j=") ? el.textContent : null;
    }),
    "A invite link",
  );
  await a.page.keyboard.press("Escape");
  await waitFor(() => a.page.evaluate(() => !document.querySelector(".ov-wrap")), "A sheet closed");
  console.log("A created the circle");

  // ---- B asks to join, A checks the number and accepts
  await b.page.goto(`${BASE}/${invite.slice(invite.indexOf("#"))}`);
  await waitFor(() => b.page.evaluate(() => !!document.querySelector('[data-testid="join-sheet"]')), "B join sheet");
  await b.page.fill('[data-testid="identity-name"]', "Kuba");
  await b.click("join-confirm");
  const bSafety = await waitFor(
    () => b.page.evaluate(() => {
      const e = document.querySelector('[data-testid="join-waiting-safety"]');
      return e && /\d{5}/.test(e.textContent) ? e.textContent.trim() : null;
    }),
    "B safety number",
  );
  await waitFor(async () => ((await a.state())?.joinRequests || 0) > 0, "A sees the request", { timeout: 60000, nudge: a.nudge });
  await a.click("alert-review");
  await waitFor(() => a.page.evaluate(() => !!document.querySelector('[data-testid="join-review"]')), "A review");
  const aSafety = await a.page.evaluate(() => document.querySelector('[data-testid="join-safety"]').textContent.trim());
  check("safety numbers match", aSafety === bSafety, `${aSafety} vs ${bSafety}`);
  await a.click("join-accept");
  await waitFor(async () => (await a.state())?.pinned === 1, "A pinned B", { timeout: 40000 });
  await waitFor(async () => (await b.state())?.pinned === 1, "B admitted", { timeout: 60000, nudge: b.nudge });
  await waitFor(async () => (await a.state())?.channel === (await b.state())?.channel, "same channel", { timeout: 30000, nudge: a.nudge });
  for (const p of [a, b]) {
    await p.page.keyboard.press("Escape").catch(() => {});
    await waitFor(() => p.page.evaluate(() => !document.querySelector(".ov-wrap")), `${p.name} no sheet`);
  }
  console.log("B joined; both on one channel");


  const home = () => a.page.evaluate(() => globalThis.__home.at(-1) === true && document.body.classList.contains("native-home"));
  const snap = () => a.page.evaluate(() => globalThis.__snap);
  const command = (name, args = {}) => a.page.evaluate(([n, x]) => globalThis.__bliskoEngine.command(n, JSON.stringify(x)), [name, args]);
  const shown = (sel) => a.page.evaluate((q) => getComputedStyle(document.querySelector(q)).display !== "none", sel);

  await waitFor(home, "the native panel is on");
  check("the web sheet and tab bar are gone", !(await shown("#sheet")) && !(await shown("#tabbar")));

  // A tap during the last step of joining is ignored by design, so wait for it to settle.
  await sleep(2500);
  await b.click("share-toggle");
  await waitFor(async () => (await b.state())?.sharing === true, "B shares").catch(async (e) => {
    await b.page.screenshot({ path: path.join(SHOTS, "native-b.png") });
    throw e;
  });
  const kuba = await waitFor(async () => (await snap())?.members?.find((m) => m.name === "Kuba" && m.status === "live"), "A sees Kuba", { timeout: 40000, nudge: a.nudge });
  check("the snapshot says the number was checked or not", typeof kuba.verified === "boolean");

  // ---- the Kotlin engine gets what it needs to post for a silent page (K2), and loses it on every stop
  const arm = () => a.page.evaluate(() => globalThis.__arm ?? null);
  check("nothing is handed over before a share", (await arm()) === null);
  await a.page.evaluate(() => void window.__starlingInternals.onShareToggle());
  const hand = await waitFor(arm, "the handover", { timeout: 40000 });
  check("the handover has one key, this circle and no position", hand.ch === (await a.state()).channel && hand.ck.length === 43 && hand.base.t === "loc" && hand.base.name === "Marta" && !("lat" in hand.base) && hand.relay === "https://relay.example.org", JSON.stringify({ ...hand, ck: 0 }));
  await a.page.evaluate(() => void window.__starlingInternals.setSharing(false));
  await waitFor(async () => (await a.state()).sharing === false, "A stopped");
  await sleep(1500);
  check("a stopped share takes it back", (await arm()) === null);

  // ---- both at one spot: one pin that says how many, opened by a tap (R8)
  await a.page.evaluate(() => { const s = window.__starlingInternals; s.state.me = { lat: 52.0, lon: 21.0, acc: 10, ts: Date.now() }; s.render(); });
  await a.page.evaluate(() => window.__starlingInternals.addPlace("Dom", 52.0002, 21.0));
  const pin = () => a.page.evaluate(() => {
    const all = [...document.querySelectorAll(".mk-group")];
    const seen = [...document.querySelectorAll(".mk")].filter((m) => getComputedStyle(m).visibility !== "hidden");
    return { groups: all.length, label: all[0]?.querySelector(".mk-name").textContent, faces: all[0]?.querySelectorAll(".mk-face").length, open: !!all[0]?.classList.contains("mk-group-open"), seen: seen.length };
  });
  let lastPin = null;
  const one = await waitFor(async () => { const p = await pin(); lastPin = p; return p.label === "Dom, 2 osoby" && p; }, "one pin for two people", { timeout: 40000, nudge: a.nudge }).catch((e) => { throw new Error(`${e.message} ${JSON.stringify(lastPin)}`); });
  check("the shared pin has both faces and hides the single ones", one.groups === 1 && one.faces === 2 && !one.open && one.seen === 0, JSON.stringify(one));
  await sleep(500);
  await a.page.screenshot({ path: path.join(SHOTS, "native-group.png") });
  await a.page.click(".mk-group .mk-faces");
  const two = await waitFor(async () => { const p = await pin(); return p.open && p; }, "the pin opens");
  check("opened, both stand beside each other", two.seen === 2, JSON.stringify(two));
  await sleep(500);
  await a.page.screenshot({ path: path.join(SHOTS, "native-group-open.png") });
  await a.page.mouse.click(60, 420);
  await waitFor(async () => !(await pin()).open, "a tap on the map closes it");

  await command("member.focus", { id: kuba.id });
  await waitFor(async () => (await snap()).focus === kuba.id, "the person is open");
  check("the panel stays, the web card does not show", (await home()) && !(await shown("#focus-card")));
  check("the person can be asked", (await snap()).ask === "ready", String((await snap()).ask));
  await a.page.screenshot({ path: path.join(SHOTS, "native-map.png") });
  await command("member.unfocus");
  await waitFor(async () => (await home()) && (await snap()).focus === null, "back to the list");

  await command("member.ask", { id: kuba.id });
  await sleep(1500);
  await command("member.focus", { id: kuba.id });
  await waitFor(async () => (await snap()).ask !== "ready" && (await snap()).ask !== null, "asked");
  await command("member.unfocus");

  await command("map.style");
  await waitFor(() => a.page.evaluate(() => !!document.querySelector(".ov-wrap")), "the map style sheet");
  check("a dialog takes the screen from the panel", !(await home()));
  check("and the old sheet does not come back under it", !(await shown("#sheet")) && !(await shown("#tabbar")));
  await a.page.keyboard.press("Escape");
  await waitFor(home, "the panel after the dialog");

  // ---- everything the old sheet had, without the old sheet (R7)
  await command("timer.open");
  await waitFor(() => a.page.evaluate(() => !!document.querySelector(".ov-wrap")), "the check-in timer");
  await a.page.keyboard.press("Escape");
  await waitFor(home, "the panel after the timer");
  await a.page.evaluate(() => { const s = window.__starlingInternals; s.state.geoDenied = true; s.render(); });
  const alert = await waitFor(async () => (await snap()).alerts?.find((x) => x.id === "geo-denied"), "an alert in the panel");
  check("an alert comes in words", alert.kind === "warn" && alert.title.length > 5 && alert.text.length > 20, JSON.stringify(alert));
  check("and the panel stays", (await home()) && !(await shown("#sheet")));
  await a.page.evaluate(() => { const s = window.__starlingInternals; s.state.geoDenied = false; s.render(); });
  await waitFor(async () => (await snap()).alerts.every((x) => x.id !== "geo-denied"), "the alert is gone");
  await command("tab.open", { tab: "chat" });
  await waitFor(async () => (await a.state()) && !(await a.page.evaluate(() => document.querySelector('[data-testid="chat-screen"]').hidden)), "chat");
  await a.page.evaluate(() => globalThis.__starlingBack());
  await command("tab.open", { tab: "places" });
  await sleep(500);
  check("the web bar has Settings, not Circle", (await shown('[data-testid="tab-settings"]')) && !(await shown('[data-testid="tab-circle"]')));
  await a.page.screenshot({ path: path.join(SHOTS, "native-places.png") });
  await a.click("tab-map");
  await waitFor(home, "Map brings the panel back");
  await command("tab.open", { tab: "circle" });
  await waitFor(async () => !(await home()), "the circle page");
  await sleep(500);
  await a.page.screenshot({ path: path.join(SHOTS, "native-circle.png") });
  await a.click("tab-map");
  await waitFor(home, "Map again");

  // ---- one settings group at a time, and back to the native settings (R3)
  for (const [focus, title] of [["share", "Udostępnianie"], ["keys", null], ["advanced", null], ["data", null], ["danger", null], ["about", null]]) {
    await command("settings.web", { focus });
    const seen = await waitFor(() => a.page.evaluate(() => {
      const p = document.querySelector('[data-testid="settings-sheet"]');
      return p && { groups: p.querySelectorAll(".set-group").length, title: p.querySelector(".ov-title").textContent, text: p.querySelector(".ov-body").textContent.length };
    }), `settings ${focus}`);
    check(`settings ${focus} is one group (${seen.title})`, seen.groups === 1 && seen.text > 20 && (!title || seen.title === title), JSON.stringify(seen));
    await sleep(350);
    await a.page.screenshot({ path: path.join(SHOTS, `native-set-${focus}.png`) });
    const before = await a.page.evaluate(() => globalThis.__returned || 0);
    await a.page.keyboard.press("Escape");
    await waitFor(() => a.page.evaluate((n) => (globalThis.__returned || 0) === n + 1, before), `back from ${focus}`);
  }

  // ---- "not there on time": set in the place editor, told once (R3)
  await a.page.evaluate(() => { window.__starlingInternals.state.places = []; window.__starlingInternals.addPlace("Szkoła", 52.3, 21.3); });
  await command("tab.open", { tab: "places" });
  await waitFor(() => a.page.evaluate(() => [...document.querySelectorAll(".place-sum")].some((x) => x.textContent.includes("Szkoła"))), "the place row");
  await a.page.evaluate(() => [...document.querySelectorAll(".place-sum")].find((x) => x.textContent.includes("Szkoła")).click());
  await a.page.evaluate(() => document.querySelector('[data-testid="place-late"] .switch').click());
  await waitFor(() => a.page.evaluate(() => !!document.querySelector('[data-testid="place-late-time"]')), "the late editor");
  const late = () => a.page.evaluate(() => window.__starlingInternals.state.places.find((p) => p.name === "Szkoła").late);
  check("the only other person is chosen at once", (await late()).who[0] === kuba.id);
  await a.page.evaluate(() => document.querySelector('[data-testid="place-late"]').scrollIntoView());
  await sleep(400);
  await a.page.screenshot({ path: path.join(SHOTS, "native-late.png") });
  // Both days off in one go: neither tap may lose the other.
  await a.page.evaluate(() => document.querySelectorAll('[data-testid="place-late-days"] .seg-cell:not(.sel)').forEach((c) => c.click()));
  await waitFor(async () => (await late()).days.length === 7, "every day chosen");
  await a.page.evaluate(() => {
    const d = new Date(Date.now() - 60000);
    const el = document.querySelector('[data-testid="place-late-time"]');
    el.value = `${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
    el.dispatchEvent(new Event("change"));
  });
  const told = await waitFor(() => a.page.evaluate(() => [...document.querySelectorAll(".toast")].map((x) => x.textContent).find((x) => x.includes("Kuba nie jest w miejscu: Szkoła")) || null), "the late alert", { timeout: 45000, nudge: a.nudge });
  console.log(`  told: ${told}`);
  check("it is settled for the day", (await late()).done?.ids?.[0] === kuba.id);
  await a.click("tab-map");
  await waitFor(home, "Map after places");

  // ---- find a phone (R4): Kuba calls Marta's, then marks it lost
  const marta = await b.page.evaluate(() => JSON.parse(globalThis.__bliskoEngine.snapshot()).members[0]?.id || null);
  const onB = (name, args = {}) => b.page.evaluate(([n, x]) => globalThis.__bliskoEngine.command(n, JSON.stringify(x)), [name, { id: marta, ...args }]);
  const seenByB = () => b.page.evaluate(() => JSON.parse(globalThis.__bliskoEngine.snapshot()).members[0]?.phone);
  const told2 = () => a.page.evaluate(() => globalThis.__find);
  check("Kuba sees Marta", /^[0-9a-f]{32}$/.test(marta || ""), String(marta));
  const both = { timeout: 40000, nudge: async () => (await a.nudge(), await b.nudge()) };
  await onB("phone.ring");
  await waitFor(async () => (await told2()).some(([k, who]) => k === "ring" && who === "Kuba"), "Marta's phone rings", both);
  await waitFor(async () => (await seenByB())?.ring === "on", "Kuba is told it rings", both);
  check("why it may go quiet comes along", (await seenByB()).why === "killed" && (await seenByB()).vendor === "xiaomi", JSON.stringify(await seenByB()));
  await a.page.evaluate(() => globalThis.__bliskoPhone("quiet"));
  await waitFor(async () => (await seenByB())?.ring === null, "Kuba is told it was silenced", both);
  check("a message without a number is refused", JSON.parse(await onB("phone.lost", { tel: "" })).ok === false);
  await onB("phone.lost", { tel: "600 100 200", x: "Proszę o kontakt" });
  await waitFor(async () => (await told2()).some(([k, m]) => k === "lost" && m?.tel === "600 100 200" && m.x === "Proszę o kontakt"), "the message is on Marta's phone", both);
  await waitFor(async () => (await seenByB())?.lost === "on", "Kuba is told it shows", both);
  await onB("phone.found");
  await waitFor(async () => (await told2()).at(-1)[0] === "lost" && (await told2()).at(-1)[1] === "", "the message is gone", both);
  await waitFor(async () => (await seenByB())?.lost === null, "Kuba is told it is gone", both);
  check("it rang once", (await told2()).filter(([k]) => k === "ring").length === 1);
  await onB("phone.ring");
  await waitFor(async () => (await told2()).filter(([k]) => k === "ring").length === 2, "a second call rings again", both);
  await onB("phone.quiet");
  await waitFor(async () => (await seenByB())?.ring === null, "and is called off", both);

  // ---- the wrapper wakes the page only to listen
  await onB("phone.ring");
  await a.page.evaluate(() => globalThis.__bliskoListen());
  check("one listen is enough to hear a call", (await told2()).filter(([k]) => k === "ring").length === 3, JSON.stringify(await told2()));
  await onB("phone.quiet");

  // ---- a forgotten parent PIN (R6): Kuba gives Marta's phone, in child mode, a new one
  check("no PIN to set outside child mode", (await seenByB()).pin === null, JSON.stringify(await seenByB()));
  const guard = (pin, on) => a.page.evaluate(([p, o]) => window.__starlingInternals.setShareGuard(p, o), [pin, on]);
  await guard("2468", true);
  await waitFor(async () => (await seenByB())?.pin === "ready", "Kuba sees child mode", both);
  check("a short PIN is refused", JSON.parse(await onB("phone.pin", { pin: "12" })).ok === false);
  await onB("phone.pin", { pin: "1357" });
  check("the new PIN is on its way", ["sending", "sent"].includes((await seenByB()).pin));
  await waitFor(async () => (await seenByB())?.pin === "ready", "Marta's phone took it", both);
  check("the old PIN no longer works", (await guard("2468", false)) === false);
  check("the new one does", (await guard("1357", false)) === true);
  await waitFor(async () => (await seenByB())?.pin === null, "child mode is off for Kuba too", both);

  // ---- the profile, from the native screen to the other phone
  check("a profile without a name is refused", JSON.parse(await command("profile.set", { name: " ", emoji: "\u{1F98A}" })).ok === false);
  // B shares, so its next position carries the new look.
  await b.page.evaluate((x) => globalThis.__bliskoEngine.command("profile.set", x), JSON.stringify({ name: "Kuba K", emoji: "\u{1F98A}", st: "W pracy", hue: 210 }));
  const kubaSeen = () => a.page.evaluate((id) => JSON.parse(globalThis.__bliskoEngine.snapshot()).members.find((m) => m.id === id), kuba.id);
  await waitFor(async () => (await kubaSeen())?.name === "Kuba K", "Marta sees the new name", both);
  const k = await kubaSeen();
  check("with the picture, colour and status", k.emoji === "\u{1F98A}" && k.hue === 210 && k.st === "W pracy", JSON.stringify(k));

  // ---- a quick reply under a question lands in the private chat
  await a.page.evaluate((id) => globalThis.__bliskoQuick("omw", `ask-${id}`), kuba.id);
  check("the quick reply went out", (await told2()).at(-1)[1] === true);
  await waitFor(() => b.page.evaluate(() => JSON.parse(globalThis.__bliskoEngine.snapshot()).unread > 0), "Kuba got it", both);
  await a.page.evaluate(() => globalThis.__bliskoQuick("omw", "chat"));
  check("with nobody to answer nothing is sent", (await told2()).at(-1)[1] === false);

  // ---- the week, from this phone's own history
  const week = await a.page.evaluate(() => new Promise((done) => {
    globalThis.StarlingNative.onEngineReply = (_t, json) => done(JSON.parse(json));
    globalThis.__bliskoEngine.query("w", "history.week", "{}");
  }));
  check("the week answers", week.ok === true && typeof week.members === "object", JSON.stringify(week).slice(0, 200));

  for (const p of [a, b]) check(`${p.name}: no page errors`, p.errors.length === 0, p.errors.join(" | "));
} catch (e) {
  console.log(`  FAIL ${e.message}`);
  await a?.page.screenshot({ path: path.join(SHOTS, "native-fail.png") });
  // what the page itself complained about
  for (const p of globalThis.phones || []) console.log(p.errors.join("\n"));
  fails.push(e.message);
} finally {
  await browser?.close();
  server.kill();
}
console.log(fails.length ? `${fails.length} failed` : "all passed");
process.exit(fails.length ? 1 : 0);
