// Leaflet wrapper. Leaflet is loaded as a classic script; this module only
// ever touches globalThis.L. All marker DOM is built with createElement and
// textContent, never markup strings: member names are not trusted.

// The street map is drawn from OpenFreeMap's vector tiles (mapstyle.js). Where
// they cannot be drawn (no WebGL, the host does not answer) the picture tiles
// of OpenStreetMap stand in; their dark mode is a CSS filter on the tile pane
// only, so data colors (markers, trails, rings) stay untouched.
const TILE_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png";

const ATTRIB = '<a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors';

const RING_RADII = [250, 500, 1000, 2000];

// Where the map opens before this phone has a fix of its own: the whole of
// Poland, the country this family lives in. Not the world view, which shows
// nothing anyone can use; the first fix replaces it with the street view.
export const DEFAULT_VIEW = { lat: 52.07, lon: 19.48, zoom: 6 };
// Close enough to read street names around a person.
export const STREET_ZOOM = 16;
const MOVE_MS = 400;
const SPREAD_NEAR_PX = 48;
const SPREAD_STEP_PX = 76;
// Faces on a shared pin; with more people the last one is a number.
const GROUP_FACES = 4;
const easeOut = (t) => 1 - (1 - t) ** 3;

// Warm DNS/TCP/TLS to the tile host, but only once a street basemap is actually
// chosen. Off-grid and the demo pick no basemap and so still contact nothing.
const warmed = new Set();
function warmTileHost(host) {
  if (warmed.has(host)) return;
  warmed.add(host);
  for (const rel of ["preconnect", "dns-prefetch"]) {
    const link = document.createElement("link");
    link.rel = rel;
    link.href = host;
    document.head.appendChild(link);
  }
}

import { haversineMeters } from "./fmt.js";
import { mapStyle, VECTOR_ATTRIB, VECTOR_HOST } from "./mapstyle.js";

// The vector renderer is a megabyte, so it loads with the first street map and
// not with the page.
let vectorLib = null;
function loadVectorLib() {
  vectorLib ??= (async () => {
    for (const src of ["vendor/maplibre/maplibre-gl.js", "vendor/maplibre/leaflet-maplibre-gl.js"]) {
      await new Promise((resolve, reject) => {
        const el = document.createElement("script");
        el.src = src;
        el.onload = resolve;
        el.onerror = () => reject(new Error(src));
        document.head.appendChild(el);
      });
    }
    globalThis.maplibregl.setWorkerUrl(new URL("vendor/maplibre/maplibre-gl-worker.js", document.baseURI).href);
  })();
  vectorLib.catch(() => (vectorLib = null));
  return vectorLib;
}

const VECTOR_WAIT_MS = 9000;
const VECTOR_RETRY_MS = 10 * 60 * 1000;
const canDrawVector = () => typeof globalThis.WebGL2RenderingContext === "function";

// The first letter of a name, as a person would write it on a badge.
export function initialOf(name) {
  return Array.from(String(name || "").trim())[0]?.toLocaleUpperCase() || "";
}

// Activity-aware color for a trail segment based on estimated speed (km/h).
// Walking/still keeps the person's own hue; cycling/transit shifts to warm
// amber; driving shifts to clear blue so parents can read movement at a glance.
export function trailSegmentColor(kmh, baseHue = 0) {
  if (Number.isFinite(kmh) && kmh > 35) return "hsl(212 82% 54%)";
  if (Number.isFinite(kmh) && kmh >= 12) return "hsl(36 86% 48%)";
  return `hsl(${baseHue ?? 0} 70% 52%)`;
}

export function createMapView(container, { onMarkerTap, groupLabel } = {}) {
  const L = globalThis.L;
  const reduced = matchMedia("(prefers-reduced-motion: reduce)");

  const map = L.map(container, {
    zoomControl: false,
    attributionControl: false,
    minZoom: 3,
    maxZoom: 19,
    worldCopyJump: true,
  });
  const attribution = L.control.attribution({ position: "bottomleft", prefix: false });
  attribution.addTo(map);
  map.setView([DEFAULT_VIEW.lat, DEFAULT_VIEW.lon], DEFAULT_VIEW.zoom);

  let tiles = null;
  let rings = [];
  let ringCenter = null;
  let basemap = "dark";
  let drawNo = 0;
  let vectorOffUntil = 0;

  const markers = new Map(); // id -> {marker, parts, cur, from, to, t0}
  const trails = new Map(); // id -> [polylines]
  let accuracyLayer = null; // translucent GPS accuracy ring for the focused person
  let placeTags = []; // name tags, hidden while a person stands over them
  let placeLayers = []; // circles + labels for the device's own saved places
  let ticking = false;

  function drawRings() {
    for (const r of rings) r.remove();
    rings = [];
    if (basemap !== "none" || !ringCenter) return;
    for (const radius of RING_RADII) {
      rings.push(
        L.circle(ringCenter, {
          radius,
          className: "offgrid-ring",
          fill: false,
          weight: 1,
          interactive: false,
        }).addTo(map),
      );
    }
  }

  function drawPictures(kind) {
    warmTileHost("https://tile.openstreetmap.org");
    container.classList.toggle("tiles-dark", kind === "dark");
    tiles = L.tileLayer(TILE_URL, {
      maxZoom: 19,
      attribution: ATTRIB,
      // The app itself is no-referrer everywhere. OSM's tile policy requires
      // a Referer, so tile images alone send the bare origin, nothing more.
      referrerPolicy: "origin",
    }).addTo(map);
  }

  // Every draw has its number: a slow one that finishes after the person chose
  // another map must not put itself on top of it.
  async function drawVector(kind) {
    const mine = drawNo;
    const fallBack = () => {
      if (mine !== drawNo) return;
      drawNo += 1;
      vectorOffUntil = Date.now() + VECTOR_RETRY_MS;
      tiles?.remove();
      drawPictures(kind);
    };
    warmTileHost(VECTOR_HOST);
    try {
      await loadVectorLib();
      if (mine !== drawNo) return;
      const layer = L.maplibreGL({ style: mapStyle(kind === "dark"), attributionControl: { customAttribution: VECTOR_ATTRIB }, fadeDuration: 0 });
      tiles = layer.addTo(map);
      const gl = layer.getMaplibreMap();
      const wait = setTimeout(fallBack, VECTOR_WAIT_MS);
      gl.on("sourcedata", (e) => {
        if (e.tile) clearTimeout(wait);
      });
      gl.on("remove", () => clearTimeout(wait));
      // Reported by the wait above when nothing arrives at all; one missing tile is not worth a word.
      gl.on("error", () => {});
    } catch {
      fallBack();
    }
  }

  function setBasemap(kind) {
    basemap = kind;
    drawNo += 1;
    if (tiles) {
      tiles.remove();
      tiles = null;
    }
    container.classList.toggle("offgrid", kind === "none");
    container.classList.remove("tiles-dark");
    container.classList.toggle("land-dark", kind === "dark");
    if (kind === "dark" || kind === "light") {
      if (canDrawVector() && Date.now() >= vectorOffUntil) drawVector(kind);
      else drawPictures(kind);
    }
    drawRings();
  }

  function setRingCenter(lat, lon) {
    if (ringCenter && map.distance(ringCenter, [lat, lon]) < 25) return;
    ringCenter = [lat, lon];
    drawRings();
  }

  // A person is an initial on their color with their name and the age of
  // the last signal under it; you are the accent dot. Never a bare dot.
  function buildMarkerEl() {
    const root = document.createElement("div");
    root.className = "mk";
    const halo = document.createElement("div");
    halo.className = "mk-halo";
    const ava = document.createElement("div");
    ava.className = "mk-ava";
    const emoji = document.createElement("span");
    emoji.className = "mk-letter";
    ava.appendChild(emoji);
    const name = document.createElement("div");
    name.className = "mk-name";
    root.append(halo, ava, name);
    return { root, emoji, name };
  }

  // People at one spot share one pin: their faces, the place and how many they
  // are. A tap opens it and they stand side by side, a tap on the map or on the
  // label closes it. Only the drawing changes; zooming in parts people who are
  // really apart. Someone sending an SOS always keeps a pin of their own.
  const groups = new Map(); // ids joined -> {marker, root, faces, name, look}
  let openIds = new Set();

  function spread() {
    if (typeof map.latLngToLayerPoint !== "function") return;
    const list = [];
    for (const [id, m] of markers) {
      const p = map.latLngToLayerPoint(m.to || m.cur);
      if (p && Number.isFinite(p.x) && Number.isFinite(p.y)) list.push({ id, m, p });
    }
    // A place's name behind someone's pin is only a dark scrap; it waits until there is room.
    for (const { at, tag } of placeTags) {
      const p = map.latLngToLayerPoint(at);
      tag.hidden = list.some((it) => Math.abs(it.p.x - p.x) < 70 && Math.abs(it.p.y - p.y) < 52);
    }
    const found = [];
    for (const it of list) {
      const near = it.m.data.status === "sos" ? null : found.find((g) => !g.alone && Math.hypot(g[0].p.x - it.p.x, g[0].p.y - it.p.y) < SPREAD_NEAR_PX);
      if (near) near.push(it);
      else found.push(Object.assign([it], { alone: it.m.data.status === "sos" }));
    }
    const kept = new Set();
    for (const g of found) {
      const many = g.length > 1;
      const open = many && g.some((it) => openIds.has(it.id));
      g.forEach(({ m }, i) => {
        m.parts.root.style.setProperty("--dx", open ? `${(i - (g.length - 1) / 2) * SPREAD_STEP_PX}px` : "0px");
        m.parts.root.classList.toggle("mk-in", many && !open);
        m.parts.root.classList.toggle("mk-out", open);
      });
      if (many) kept.add(drawGroup(g, open));
    }
    for (const [key, gr] of groups) {
      if (kept.has(key)) continue;
      gr.marker.remove();
      groups.delete(key);
    }
  }

  function drawGroup(g, open) {
    const ids = g.map((it) => it.id);
    const key = ids.join(" ");
    const mean = (k) => g.reduce((sum, { m }) => sum + (m.to || m.cur)[k], 0) / g.length;
    const at = [mean(0), mean(1)];
    let gr = groups.get(key);
    if (!gr) {
      const root = document.createElement("div");
      root.className = "mk-group";
      const faces = document.createElement("div");
      faces.className = "mk-faces";
      const name = document.createElement("div");
      name.className = "mk-name";
      root.append(faces, name);
      const icon = L.divIcon({ className: "mk-wrap", html: root, iconSize: [0, 0] });
      gr = { marker: L.marker(at, { icon, keyboard: false }), root, faces, name, look: "" };
      gr.marker.on("click", () => {
        openIds = ids.some((id) => openIds.has(id)) ? new Set() : new Set(ids);
        spread();
      });
      gr.marker.addTo(map);
      groups.set(key, gr);
    }
    gr.marker.setLatLng(at);
    gr.root.classList.toggle("mk-group-open", open);
    const places = new Set(g.map((it) => it.m.data.place || ""));
    const label = groupLabel?.(g.length, places.size === 1 ? [...places][0] : "") || String(g.length);
    const shown = g.length > GROUP_FACES ? g.slice(0, GROUP_FACES - 1) : g;
    const faceOf = ({ data }) => data.emoji || initialOf(data.name) || "";
    const isQuiet = ({ data }) => data.status === "stale" || data.status === "stopped";
    // Redrawn only when it looks different, so a tap never lands on a face being replaced.
    const look = JSON.stringify([label, g.length, shown.map(({ m }) => [faceOf(m), m.data.hue, isQuiet(m)])]);
    if (look !== gr.look) {
      gr.look = look;
      gr.name.textContent = label;
      gr.faces.replaceChildren(
        ...shown.map(({ m }) => {
          const f = document.createElement("span");
          f.className = isQuiet(m) ? "mk-face mk-face-quiet" : "mk-face";
          f.style.setProperty("--m-hue", String(m.data.hue ?? 0));
          f.textContent = faceOf(m);
          return f;
        }),
      );
      if (shown.length < g.length) {
        const more = document.createElement("span");
        more.className = "mk-face mk-face-more";
        more.textContent = `+${g.length - shown.length}`;
        gr.faces.append(more);
      }
    }
    return key;
  }

  function closeGroup() {
    if (!openIds.size) return;
    openIds = new Set();
    spread();
  }
  map.on("zoomend", spread);

  function tick(now) {
    let active = false;
    for (const m of markers.values()) {
      if (!m.to) continue;
      const t = Math.min(1, (now - m.t0) / MOVE_MS);
      const k = easeOut(t);
      const lat = m.from[0] + (m.to[0] - m.from[0]) * k;
      const lon = m.from[1] + (m.to[1] - m.from[1]) * k;
      m.cur = [lat, lon];
      m.marker.setLatLng(m.cur);
      if (t >= 1) m.to = null;
      else active = true;
    }
    if (active) requestAnimationFrame(tick);
    else ticking = false;
  }

  function moveMarker(m, lat, lon) {
    const dest = [lat, lon];
    if (reduced.matches || !m.cur || map.distance(m.cur, dest) < 0.5) {
      m.cur = dest;
      m.to = null;
      m.marker.setLatLng(dest);
      return;
    }
    m.from = m.cur;
    m.to = dest;
    m.t0 = performance.now();
    if (!ticking) {
      ticking = true;
      requestAnimationFrame(tick);
    }
  }

  // One-shot animation class on a marker root, removed when its own
  // animation ends so it can replay next time. Keyed by animation name
  // because the halo and SOS loops never end and must not clear it.
  function flashClass(m, cls, animName) {
    const root = m.parts.root;
    if (typeof root.classList?.add !== "function") return;
    root.classList.remove(cls);
    root.classList.add(cls);
    // animationcancel too: a reduced-motion flip mid-flight cancels the
    // animation without ever ending it, and the class must not outlive
    // either exit.
    const done = (e) => {
      if (e?.animationName && e.animationName !== animName) return;
      root.classList.remove(cls);
      root.removeEventListener?.("animationend", done);
      root.removeEventListener?.("animationcancel", done);
    };
    root.addEventListener?.("animationend", done);
    root.addEventListener?.("animationcancel", done);
  }

  // data: {lat, lon, name, caption, emoji, hue, status, self, sharing, ts, now}
  function upsert(id, data) {
    if (!data || !Number.isFinite(data.lat) || !Number.isFinite(data.lon)) return;
    let m = markers.get(id);
    let born = false;
    if (!m) {
      const parts = buildMarkerEl();
      const icon = L.divIcon({ className: "mk-wrap", html: parts.root, iconSize: [0, 0] });
      const marker = L.marker([data.lat, data.lon], { icon, keyboard: false });
      marker.on("click", () => onMarkerTap?.(id));
      marker.addTo(map);
      m = { data, marker, parts, cur: [data.lat, data.lon], to: null, lastTs: 0 };
      markers.set(id, m);
      born = true;
    }
    m.data = data;
    const { root, emoji, name } = m.parts;
    emoji.textContent = data.emoji || initialOf(data.name) || "";
    name.textContent = data.caption || data.name || "";
    root.style.setProperty("--m-hue", String(data.hue ?? 0));
    root.classList.toggle("mk-self", !!data.self);
    root.classList.toggle("mk-sharing", !!data.self && !!data.sharing);
    root.classList.toggle("mk-sos", data.status === "sos");
    root.classList.toggle("mk-stale", data.status === "stale" || data.status === "stopped");
    // Information age you can see: 0 fresh, 1 at the stale line. The
    // discrete mk-stale class stays the truth the tests hold; this only
    // shades the road between.
    if (Number.isFinite(data.ts) && Number.isFinite(data.now)) {
      const age = Math.min(1, Math.max(0, (data.now - data.ts) / (data.staleMs || 3 * 60 * 1000)));
      root.style.setProperty("--age", age.toFixed(2));
    }
    if (!reduced.matches) {
      if (born) flashClass(m, "mk-drop", "mk-drop-in");
      else if (Number.isFinite(data.ts) && data.ts > m.lastTs && m.lastTs > 0) {
        flashClass(m, "mk-ping", "mk-ping-ring");
      }
    }
    if (Number.isFinite(data.ts)) m.lastTs = Math.max(m.lastTs, data.ts);
    m.marker.setZIndexOffset(data.status === "sos" ? 900 : data.self ? 500 : 0);
    moveMarker(m, data.lat, data.lon);
    spread();
    if (data.self) setRingCenter(data.lat, data.lon);
  }

  // The felt reward for a deliberate act (a check-in): the marker blooms
  // once. A no-op under reduced motion.
  function pulse(id) {
    const m = markers.get(id);
    if (m && !reduced.matches) flashClass(m, "mk-bloom", "mk-bloom-pop");
  }

  function removeMarker(id) {
    const m = markers.get(id);
    if (!m) return;
    m.marker.remove();
    markers.delete(id);
    spread();
    clearTrail(id);
  }

  function clearTrail(id) {
    for (const line of trails.get(id) || []) line.remove();
    trails.delete(id);
  }

  function clearAccuracyRing() {
    if (accuracyLayer) {
      accuracyLayer.remove();
      accuracyLayer = null;
    }
  }

  function setAccuracyRing(lat, lon, accMeters) {
    clearAccuracyRing();
    if (!Number.isFinite(lat) || !Number.isFinite(lon)) return;
    if (!Number.isFinite(accMeters) || accMeters <= 15 || accMeters > 2000) return;
    accuracyLayer = L.circle([lat, lon], {
      radius: accMeters,
      className: "accuracy-ring",
      weight: 1.5,
      interactive: false,
    }).addTo(map);
  }

  // Fading trail with subtle speed-based segment coloring so parents can tell
  // walking from cycling or driving while keeping older points fainter.
  function setTrail(id, points, hue) {
    clearTrail(id);
    const clean = (points || []).filter((p) => p && Number.isFinite(p.lat) && Number.isFinite(p.lon));
    if (clean.length < 2) return;
    const baseHue = hue ?? 0;
    const lines = [];
    const total = clean.length - 1;
    let run = [clean[0]];
    let runColor = null;
    let runOp = 0.5;

    const flush = () => {
      if (run.length < 2) return;
      lines.push(
        L.polyline(
          run.map((p) => [p.lat, p.lon]),
          { color: runColor, weight: 3.5, opacity: runOp, interactive: false, lineJoin: "round", lineCap: "round" },
        ).addTo(map),
      );
    };

    for (let i = 1; i < clean.length; i++) {
      const a = clean[i - 1];
      const b = clean[i];
      let kmh = 0;
      if (Number.isFinite(a.ts) && Number.isFinite(b.ts) && b.ts > a.ts) {
        const dtS = (b.ts - a.ts) / 1000;
        if (dtS >= 1 && dtS <= 1800) {
          kmh = (haversineMeters(a.lat, a.lon, b.lat, b.lon) / dtS) * 3.6;
        }
      }
      const color = trailSegmentColor(kmh, baseHue);
      const frac = i / total;
      const op = frac < 0.34 ? 0.22 : frac < 0.67 ? 0.44 : 0.78;
      if (runColor !== null && (color !== runColor || op !== runOp)) {
        flush();
        run = [a, b];
        runColor = color;
        runOp = op;
      } else {
        runColor = color;
        runOp = op;
        run.push(b);
      }
    }
    flush();
    trails.set(id, lines);
  }

  // One-shot pick mode: the next map tap, or the map center on request,
  // answers with its coordinates. Used when saving a place.
  let pickCb = null;
  function finishPick(latlng) {
    if (!pickCb) return false;
    const cb = pickCb;
    pickCb = null;
    container.classList.remove("picking");
    // A tap on a neighboring world copy is past 180; validPlace would drop it at the next load.
    const ll = typeof latlng.wrap === "function" ? latlng.wrap() : latlng;
    cb({ lat: ll.lat, lon: ll.lng });
    return true;
  }
  map.on("click", (ev) => {
    closeGroup();
    finishPick(ev.latlng);
  });
  function startPick(cb) {
    pickCb = cb;
    container.classList.add("picking");
  }
  function cancelPick() {
    pickCb = null;
    container.classList.remove("picking");
  }
  const pickCenter = () => finishPick(map.getCenter());

  // The device's own saved places, drawn as soft rings with a name tag. These
  // exist only in local storage; drawing them is the only thing done with them.
  function setPlaces(places) {
    for (const layer of placeLayers) layer.remove();
    placeLayers = [];
    placeTags = [];
    for (const p of places || []) {
      placeLayers.push(
        L.circle([p.lat, p.lon], {
          radius: p.radius,
          className: "place-ring",
          weight: 1.5,
          interactive: false,
        }).addTo(map),
      );
      const tag = document.createElement("div");
      tag.className = "place-tag";
      const pin = document.createElement("span");
      pin.className = "place-tag-pin";
      pin.setAttribute("aria-hidden", "true");
      const label = document.createElement("span");
      label.textContent = p.name;
      tag.append(pin, label);
      placeTags.push({ at: [p.lat + p.radius / 111320, p.lon], tag });
      // The tag rides the ring's north edge, not its center, so it never sits
      // on top of whoever is standing at the place. 1 degree of latitude is
      // ~111320 m everywhere.
      placeLayers.push(
        L.marker([p.lat + p.radius / 111320, p.lon], {
          icon: L.divIcon({ className: "place-tag-wrap", html: tag, iconSize: [0, 0] }),
          keyboard: false,
          interactive: false,
        }).addTo(map),
      );
    }
    spread();
  }

  // Jump, without flying, so the point sits in the open map above the sheet.
  // The opening view and the first fix use this; a flight there would be
  // motion nobody asked for.
  function showAt(lat, lon, zoom = STREET_ZOOM, yOffset = 110) {
    if (!Number.isFinite(lat) || !Number.isFinite(lon)) return;
    const z = Number.isFinite(zoom) ? zoom : STREET_ZOOM;
    const p = map.project([lat, lon], z);
    p.y += Number.isFinite(yOffset) ? yOffset : 0;
    const c = map.unproject(p, z);
    if (!Number.isFinite(c.lat) || !Number.isFinite(c.lng)) return;
    map.setView(c, z, { animate: false });
  }

  // Fly so the target sits above the bottom sheet, not centered under it.
  function focusOn(lat, lon, zoom = 16, yOffset = 110) {
    if (!Number.isFinite(lat) || !Number.isFinite(lon)) return;
    const curZoom = map.getZoom();
    const targetZoom = Number.isFinite(zoom) ? zoom : STREET_ZOOM;
    const z = Number.isFinite(curZoom) ? Math.max(curZoom, targetZoom) : targetZoom;
    const p = map.project([lat, lon], z);
    p.y += Number.isFinite(yOffset) ? yOffset : 0;
    const c = map.unproject(p, z);
    if (!Number.isFinite(c.lat) || !Number.isFinite(c.lng)) return;
    map.flyTo(c, z, { duration: reduced.matches ? 0 : 0.7 });
  }

  // The padding keeps every framed marker out from under the floating
  // controls: the circle switcher on top, the button column on the right,
  // and the sheet with the SOS button at the bottom.
  function fitAll(positions, { animate = false, maxZoom = STREET_ZOOM, bottom = 300 } = {}) {
    const valid = (positions || []).filter((p) => p && Number.isFinite(p.lat) && Number.isFinite(p.lon));
    if (!valid.length) return;
    const bounds = L.latLngBounds(valid.map((p) => [p.lat, p.lon]));
    map.fitBounds(bounds, {
      // Keep every badge and its caption clear of the floating controls:
      // the circle pill and banners at the top, the round buttons on the
      // right, and the sheet with the SOS button at the bottom.
      // The top one also holds a whole pin, which stands above its position.
      paddingTopLeft: [56, 190],
      paddingBottomRight: [100, bottom],
      maxZoom,
      animate: animate && !reduced.matches,
    });
  }

  return {
    map,
    setBasemap,
    upsert,
    pulse,
    removeMarker,
    markerIds: () => [...markers.keys()],
    clearAll: () => {
      for (const id of [...markers.keys()]) removeMarker(id);
      for (const id of [...trails.keys()]) clearTrail(id);
      clearAccuracyRing();
      for (const r of rings) r.remove();
      rings = [];
      ringCenter = null;
      setPlaces([]);
    },
    setPlaces,
    setAccuracyRing,
    clearAccuracyRing,
    startPick,
    cancelPick,
    pickCenter,
    setTrail,
    clearTrail,
    focusOn,
    showAt,
    fitAll,
    invalidate: () => map.invalidateSize(),
  };
}
