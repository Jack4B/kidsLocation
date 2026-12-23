import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const KT = "android/app/src/main/kotlin/app/starlingmap";
const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), "utf8");

test("the updater checks hash and signer before the system installer", () => {
  const src = read(`${KT}/Updater.kt`);
  const dl = src.slice(src.indexOf("fun download("), src.indexOf("fun sameSigner("));
  assert.match(dl, /MessageDigest\.getInstance\("SHA-256"\)/);
  assert.match(dl, /got == offer\.sha256/);
  assert.match(dl, /sameSigner\(ctx, out\)/);
  assert.match(src, /theirs\.packageName != ctx\.packageName/);
  assert.match(src, /USER_ACTION_REQUIRED/);
  assert.match(src, /startsWith\("https:\/\/"\)/);
});

test("the updater only takes a plain file name, never a full URL", () => {
  const src = read(`${KT}/Updater.kt`);
  assert.match(src, /\^kidslocation-\[0-9\.\]\+-\[0-9\]\+\\\\\.apk\$/);
  assert.ok(!/optString\("apkUrl"/.test(src));
});

test("CI writes apk and sha256 into app-version.json", () => {
  const wf = readFileSync(new URL("../../.github/workflows/aplikacja.yml", import.meta.url), "utf8");
  assert.match(wf, /sha256sum "\$OUT"/);
  assert.match(wf, /"apk":"%s","sha256":"%s"/);
  assert.match(wf, /REQUEST_INSTALL_PACKAGES/);
});

test("the receiver is not exported", () => {
  const m = read("android/app/src/main/AndroidManifest.xml");
  assert.match(m, /android:name="\.UpdateReceiver"\s+android:exported="false"/);
});
