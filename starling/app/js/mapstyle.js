// The street map's own look, drawn from OpenFreeMap's vector tiles (the
// OpenMapTiles schema, data by OpenStreetMap). Only the colours and the order
// of layers live here; the tiles and the letter shapes come from one host.

export const VECTOR_HOST = "https://tiles.openfreemap.org";
export const VECTOR_ATTRIB =
  '<a href="https://openfreemap.org">OpenFreeMap</a> <a href="https://openmaptiles.org">© OpenMapTiles</a> <a href="https://www.openstreetmap.org/copyright">© OpenStreetMap</a>';

const LIGHT = {
  land: "#f5f5ef", built: "#efeee7", wood: "#c9e6c9", grass: "#d8f0d3", park: "#c6ebcb", sand: "#f6ecc9", school: "#f8ecd6", care: "#fbe3e3",
  water: "#9ad5f1", waterText: "#2f7fa8", house: "#e5e1d8", houseEdge: "#d8d3c8",
  casing: "#dcd8cc", minor: "#ffffff", major: "#ffeab3", moto: "#ffd07a", path: "#b9d3b6", rail: "#c6c4bd",
  text: "#46555f", street: "#6a7680", halo: "#ffffff", poi: "#0a8f72",
};
const DARK = {
  land: "#171d2c", built: "#1a2132", wood: "#17352f", grass: "#19372f", park: "#1a4036", sand: "#2a2b2e", school: "#26283a", care: "#33243a",
  water: "#123c60", waterText: "#7cc0ea", house: "#242d43", houseEdge: "#2d3853",
  casing: "#111725", minor: "#313c58", major: "#465680", moto: "#6076b0", path: "#2d5049", rail: "#3d4865",
  text: "#c3cee4", street: "#97a4c0", halo: "#141a28", poi: "#46dcb7",
};

const byZoom = (...stops) => ["interpolate", ["exponential", 1.5], ["zoom"], ...stops];
const cls = (...names) => ["match", ["get", "class"], names, true, false];
const NAME = ["coalesce", ["get", "name:pl"], ["get", "name"]];
const REGULAR = ["Noto Sans Regular"];
const BOLD = ["Noto Sans Bold"];

export function mapStyle(dark) {
  const c = dark ? DARK : LIGHT;
  const fill = (id, source, color, filter, extra = {}) => ({
    id, type: "fill", source: "map", "source-layer": source, ...(filter ? { filter } : {}), paint: { "fill-color": color }, ...extra,
  });
  const line = (id, source, color, width, filter, extra = {}) => ({
    id, type: "line", source: "map", "source-layer": source, ...(filter ? { filter } : {}),
    layout: { "line-cap": "round", "line-join": "round" },
    paint: { "line-color": color, "line-width": width, ...extra.paint },
    ...(extra.minzoom ? { minzoom: extra.minzoom } : {}),
  });
  const label = (id, source, { filter, layout, color = c.text, minzoom, maxzoom }) => ({
    id, type: "symbol", source: "map", "source-layer": source, ...(filter ? { filter } : {}),
    ...(minzoom ? { minzoom } : {}), ...(maxzoom ? { maxzoom } : {}),
    layout: { "text-field": NAME, "text-font": REGULAR, "text-size": 12, "text-max-width": 8, ...layout },
    paint: { "text-color": color, "text-halo-color": c.halo, "text-halo-width": 1.5 },
  });

  const MINOR = cls("minor", "service", "track");
  const MAJOR = cls("primary", "secondary", "tertiary", "trunk");
  const MOTO = cls("motorway");
  const minorW = byZoom(12, 0.4, 14, 2.5, 16, 8, 18, 22);
  const majorW = byZoom(8, 0.6, 12, 2.5, 14, 6, 16, 14, 18, 32);
  const motoW = byZoom(5, 0.6, 10, 2.2, 14, 8, 16, 18, 18, 38);
  const wider = (stops, by) => stops.map((v, i) => (i > 3 && i % 2 === 0 ? v + by : v));

  return {
    version: 8,
    sources: { map: { type: "vector", url: `${VECTOR_HOST}/planet`, attribution: VECTOR_ATTRIB } },
    glyphs: `${VECTOR_HOST}/fonts/{fontstack}/{range}.pbf`,
    layers: [
      { id: "land", type: "background", paint: { "background-color": c.land } },
      fill("built", "landuse", c.built, cls("residential", "commercial", "industrial", "retail")),
      fill("school", "landuse", c.school, cls("school", "university", "college", "kindergarten")),
      fill("care", "landuse", c.care, cls("hospital")),
      fill("grass", "landcover", c.grass, cls("grass", "farmland", "wetland")),
      fill("sand", "landcover", c.sand, cls("sand")),
      fill("wood", "landcover", c.wood, cls("wood")),
      fill("green", "landuse", c.grass, cls("cemetery", "pitch", "playground", "stadium", "track")),
      fill("park", "park", c.park, null, { minzoom: 11, paint: { "fill-color": c.park, "fill-opacity": 0.55 } }),
      line("stream", "waterway", c.water, byZoom(10, 0.6, 14, 2, 18, 8)),
      fill("water", "water", c.water, ["!=", ["get", "brunnel"], "tunnel"]),
      line("rail", "transportation", c.rail, byZoom(11, 0.6, 15, 2, 18, 4), cls("rail", "transit")),
      line("path", "transportation", c.path, byZoom(14, 0.8, 16, 1.8, 18, 4), cls("path"), {
        minzoom: 14.5, paint: { "line-dasharray": [1.5, 1.6] },
      }),
      line("minor-edge", "transportation", c.casing, wider(minorW, 1.5), MINOR, { minzoom: 13 }),
      line("major-edge", "transportation", c.casing, wider(majorW, 2), MAJOR, { minzoom: 11 }),
      line("moto-edge", "transportation", c.casing, wider(motoW, 2), MOTO),
      line("minor", "transportation", c.minor, minorW, MINOR, { minzoom: 12 }),
      line("major", "transportation", c.major, majorW, MAJOR),
      line("moto", "transportation", c.moto, motoW, MOTO),
      fill("house", "building", c.house, null, {
        minzoom: 13.5,
        paint: { "fill-color": c.house, "fill-outline-color": c.houseEdge, "fill-opacity": ["interpolate", ["linear"], ["zoom"], 13.5, 0, 14.5, 1] },
      }),
      line("border", "boundary", c.rail, byZoom(3, 0.6, 10, 2), ["<=", ["get", "admin_level"], 4], { paint: { "line-dasharray": [3, 2] } }),
      label("house-number", "housenumber", {
        minzoom: 17.5, color: c.street, layout: { "text-field": ["get", "housenumber"], "text-size": 11 },
      }),
      label("street", "transportation_name", {
        minzoom: 13, color: c.street,
        layout: { "symbol-placement": "line", "text-size": byZoom(13, 10, 16, 13, 18, 16), "text-letter-spacing": 0.02 },
      }),
      {
        id: "poi-dot", type: "circle", source: "map", "source-layer": "poi", minzoom: 15.5,
        filter: cls("school", "hospital", "pharmacy", "railway", "park", "library", "stadium"),
        paint: { "circle-radius": 4, "circle-color": c.poi, "circle-stroke-color": c.halo, "circle-stroke-width": 2 },
      },
      label("poi", "poi", {
        minzoom: 15.5, filter: cls("school", "hospital", "pharmacy", "railway", "park", "library", "stadium"),
        layout: { "text-size": 12, "text-anchor": "top", "text-offset": [0, 0.7], "text-optional": true },
      }),
      label("water-name", "water_name", { color: c.waterText, layout: { "text-font": ["Noto Sans Italic"] } }),
      label("district", "place", {
        minzoom: 11, maxzoom: 17, filter: cls("suburb", "quarter", "neighbourhood", "hamlet"),
        layout: { "text-size": 12, "text-letter-spacing": 0.08, "text-transform": "uppercase" }, color: c.street,
      }),
      label("village", "place", { minzoom: 9, maxzoom: 16, filter: cls("village", "town"), layout: { "text-font": BOLD, "text-size": byZoom(9, 12, 14, 17) } }),
      label("city", "place", { maxzoom: 14, filter: cls("city"), layout: { "text-font": BOLD, "text-size": byZoom(5, 12, 12, 22) } }),
      label("country", "place", { maxzoom: 6, filter: cls("country"), layout: { "text-font": BOLD, "text-size": 14 } }),
    ],
  };
}
