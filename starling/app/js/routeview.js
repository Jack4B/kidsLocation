// The day's route on a real map, for the Android history screen. The wrapper
// calls __route.show() with one person's points and stops and __route.look()
// when a line of the day is tapped. Nothing here stores or sends anything:
// the only request is for the map picture itself.

import { createMapView, trailSegmentColor } from "./map.js";
import { haversineMeters } from "./fmt.js";

// A longer silence than this is not a road travelled in a straight line.
const GAP_MS = 10 * 60 * 1000;
const PAD = { paddingTopLeft: [44, 44], paddingBottomRight: [44, 60], maxZoom: 16 };

const ok = (p) => p && Number.isFinite(p.lat) && Number.isFinite(p.lon) && Number.isFinite(p.ts);

// Runs of one colour, by speed; a dashed run spans a silence.
export function routeRuns(points) {
  const runs = [];
  for (let i = 1; i < points.length; i++) {
    const a = points[i - 1];
    const b = points[i];
    const dt = b.ts - a.ts;
    const gap = dt > GAP_MS;
    const kmh = dt > 0 ? haversineMeters(a.lat, a.lon, b.lat, b.lon) / (dt / 3600000) / 1000 : 0;
    const color = gap ? null : trailSegmentColor(kmh, 165);
    const last = runs[runs.length - 1];
    if (last && last.color === color) last.points.push(b);
    else runs.push({ color, points: [a, b] });
  }
  return runs;
}

// Where each stop stood: the middle of the points recorded during it.
export function stopSpots(points, timeline) {
  const out = [];
  for (const e of timeline) {
    if (e?.kind !== "stay") continue;
    const at = points.filter((p) => p.ts >= e.start && p.ts <= e.end);
    if (!at.length) continue;
    const mid = (k) => at.reduce((n, p) => n + p[k], 0) / at.length;
    out.push({ start: e.start, place: typeof e.place === "string" ? e.place : "", lat: mid("lat"), lon: mid("lon") });
  }
  return out.sort((a, b) => a.start - b.start);
}

function start(host) {
  const L = globalThis.L;
  const view = createMapView(host);
  const layer = L.layerGroup().addTo(view.map);
  let points = [];
  let shownMap = null;

  const line = (pts, opts) => L.polyline(pts.map((p) => [p.lat, p.lon]), { interactive: false, lineCap: "round", lineJoin: "round", ...opts }).addTo(layer);

  function pin(spot, label, last) {
    const root = document.createElement("div");
    root.className = last ? "rt-pin rt-last" : "rt-pin";
    const dot = document.createElement("div");
    dot.className = "rt-dot";
    dot.textContent = label;
    root.append(dot);
    if (spot.place) {
      const name = document.createElement("div");
      name.className = "rt-name";
      name.textContent = spot.place;
      root.append(name);
    }
    L.marker([spot.lat, spot.lon], { icon: L.divIcon({ className: "rt-wrap", html: root, iconSize: [0, 0] }), keyboard: false, interactive: false }).addTo(layer);
  }

  function fit(pts, animate) {
    if (!pts.length) return;
    view.map.fitBounds(L.latLngBounds(pts.map((p) => [p.lat, p.lon])), { ...PAD, animate });
  }

  return {
    // data: { points, timeline, basemap: "light" | "dark" | "none", theme }
    show(data) {
      points = (Array.isArray(data?.points) ? data.points : []).filter(ok);
      document.documentElement.dataset.theme = data?.theme === "dark" ? "dark" : "light";
      const map = ["light", "dark"].includes(data?.basemap) ? data.basemap : "none";
      layer.clearLayers();
      view.invalidate();
      fit(points, false);
      if (map !== shownMap) view.setBasemap((shownMap = map));
      const runs = routeRuns(points);
      for (const r of runs) if (r.color) line(r.points, { color: "#ffffff", weight: 9, opacity: 0.9 });
      for (const r of runs) {
        if (r.color) line(r.points, { color: r.color, weight: 5 });
        else line(r.points, { color: "#7d8aa5", weight: 3, dashArray: "2 8" });
      }
      const stops = stopSpots(points, Array.isArray(data?.timeline) ? data.timeline : []);
      stops.forEach((s, i) => pin(s, String(i + 1), false));
      const end = points[points.length - 1];
      if (end && !stops.some((s) => haversineMeters(s.lat, s.lon, end.lat, end.lon) < 60)) pin({ ...end, place: "" }, "", true);
    },
    // One stop or trip of the day, by its times; the whole day without them.
    look(from, to) {
      const part = points.filter((p) => p.ts >= from && p.ts <= to);
      fit(part.length ? part : points, true);
    },
  };
}

const host = globalThis.document?.querySelector?.(".rt #map");
if (host) globalThis.__route = start(host);
