// geoPermissionState: a best-effort read that must never throw and must be
// honest about engines (Safari) that do not support the Permissions API for
// geolocation at all.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { geoPermissionState, startWatch } from "../app/js/geo.js";

function withNavigator(nav, fn) {
  const had = "navigator" in globalThis;
  const prev = globalThis.navigator;
  Object.defineProperty(globalThis, "navigator", { value: nav, configurable: true, writable: true });
  try {
    return fn();
  } finally {
    if (had) Object.defineProperty(globalThis, "navigator", { value: prev, configurable: true, writable: true });
    else delete globalThis.navigator;
  }
}

test("geoPermissionState: unknown when the Permissions API is missing (Safari)", async () => {
  await withNavigator({}, async () => {
    assert.equal(await geoPermissionState(), "unknown");
  });
});

test("geoPermissionState: passes through a real answer", async () => {
  await withNavigator(
    { permissions: { query: async () => ({ state: "granted" }) } },
    async () => {
      assert.equal(await geoPermissionState(), "granted");
    }
  );
});

test("geoPermissionState: a query() rejection still resolves, not throws", async () => {
  await withNavigator(
    {
      permissions: {
        query: async () => {
          throw new Error("nope");
        },
      },
    },
    async () => {
      assert.equal(await geoPermissionState(), "unknown");
    }
  );
});

// 2.3 to 2.7.1 lost "listen" here, so a call or a message waited for the page's own timers.
test("every signal the Android service sends reaches the page, and the answer comes after it", () => {
  const svc = readFileSync(new URL("../android/app/src/main/kotlin/app/starlingmap/LocationService.kt", import.meta.url), "utf8");
  const sent = [...new Set([...svc.matchAll(/put\("(\w+)", true\)/g)].map((m) => m[1]))].filter((k) => k !== "stopped");
  assert.ok(sent.includes("listen") && sent.includes("tick") && sent.includes("checkin"), sent.join());
  globalThis.StarlingNative = { platform: () => "android", startLocation() {}, stopLocation() {} };
  try {
    for (const kind of sent) {
      const got = [];
      const stop = startWatch(() => got.push("fix"), () => got.push("error"), { onSignal: (s) => got.push(s), afterEach: () => got.push("answered") });
      globalThis.__starlingFix(JSON.stringify({ [kind]: true }));
      assert.deepEqual(got, [{ [kind]: true }, "answered"]);
      stop();
    }
  } finally {
    delete globalThis.StarlingNative;
  }
});
