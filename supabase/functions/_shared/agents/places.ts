// Places Agent
//
// Gorev    : Sehirdeki gezilecek yerleri GERCEK kaynaktan (OpenStreetMap / Overpass) arastirmak.
// Araclar  : Open-Meteo geocoding (sehir merkezi), Overpass API (mekan listesi).
// Girdi    : sehir, ulke, kullanicinin ilgi alanlari, arama yaricapi carpani.
// Cikti    : PlacesResult (adi, konumu, ucret bilgisi olan dogrulanmis mekanlar).
// Karar    : Ilgi alanlarina gore sorgu kurar; sonuc seyrekse Orchestrator genis yaricapla tekrar cagirir.
//            Uydurma mekan uretmez: Gemini kullanmaz, koordinat yalnizca OSM kaydindan gelir.

import type { Deps } from "./deps.ts";
import { traced } from "./deps.ts";
import type { FeeInfo, LatLon, OsmElement, PlacesResult, VerifiedPlace } from "./types.ts";

const USER_AGENT = "Roamly-App/1.0";

const OVERPASS_ENDPOINTS = [
  "https://overpass-api.de/api/interpreter",
  "https://overpass.kumi.systems/api/interpreter",
];

/** Ilgi alani -> ek Overpass kosullari ({a} yaricap, {lat},{lon} konumla doldurulur). */
const INTEREST_CLAUSES: Record<string, string[]> = {
  history: [
    'nwr[historic~"^(monument|castle|ruins|memorial|archaeological_site|fort|city_gate)$"][name]',
    'nwr[tourism=museum][name]',
  ],
  nature: ['nwr[leisure~"^(park|garden|nature_reserve)$"][name]', 'nwr[natural=peak][name]'],
  beach: ['nwr[natural=beach][name]'],
  art: ['nwr[tourism~"^(gallery|museum)$"][name]', 'nwr[amenity=arts_centre][name]'],
  food: ['nwr[amenity~"^(restaurant|cafe)$"][name]', 'nwr[amenity=marketplace][name]'],
  nightlife: ['nwr[amenity~"^(bar|pub|nightclub)$"][name]'],
  photography: ['nwr[tourism=viewpoint][name]'],
  adventure: ['nwr[tourism=viewpoint][name]', 'nwr[natural=peak][name]'],
  // Konser/festival icin gercek etkinlik verisi yok; yalnizca sahne mekanlari (etkinlik degil).
  concerts: ['nwr[amenity~"^(theatre|concert_hall)$"][name]'],
  festivals: ['nwr[amenity~"^(theatre|marketplace)$"][name]'],
};

/** Sorgu: her zaman temel mekanlar + ilgi alanlarina ozel kosullar. radiusScale seyrek sonucta buyur. */
export function buildOverpassQuery(lat: number, lon: number, interests: string[], radiusScale = 1): string {
  const r = (m: number) => Math.round(m * radiusScale);
  const around = (m: number) => `(around:${r(m)},${lat},${lon})`;
  const clauses = new Set<string>([
    `nwr[tourism~"^(attraction|museum|gallery|viewpoint)$"][name]${around(7000)}`,
    `nwr[leisure=park][name]${around(6000)}`,
    `nwr[amenity~"^(restaurant|cafe)$"][name]${around(3000)}`,
  ]);
  for (const interest of interests) {
    for (const clause of INTEREST_CLAUSES[interest] ?? []) clauses.add(`${clause}${around(7000)}`);
  }
  return `[out:json][timeout:10];\n(\n${[...clauses].map((c) => `  ${c};`).join("\n")}\n);\nout tags center 250;`;
}

export function categoryOf(tags: Record<string, string>): string | null {
  if (tags.tourism === "museum" || tags.tourism === "gallery" || tags.amenity === "arts_centre") return "müze";
  if (tags.historic) return "tarihi yer";
  if (tags.natural === "beach") return "plaj";
  if (tags.tourism === "viewpoint" || tags.natural === "peak") return "manzara";
  if (tags.tourism === "attraction") return "gezilecek yer";
  if (tags.leisure === "park" || tags.leisure === "garden" || tags.leisure === "nature_reserve") return "park";
  if (tags.amenity === "restaurant" || tags.amenity === "cafe" || tags.amenity === "marketplace") return "yemek";
  if (tags.amenity === "bar" || tags.amenity === "pub" || tags.amenity === "nightclub") return "gece hayatı";
  if (tags.amenity === "theatre" || tags.amenity === "concert_hall") return "sahne";
  return null;
}

function feeOf(tags: Record<string, string>): FeeInfo {
  if (tags.fee === "yes" || tags.charge) return "yes";
  if (tags.fee === "no") return "no";
  return "unknown";
}

async function fetchJson(deps: Deps, url: string, init: RequestInit, timeoutMs: number): Promise<unknown> {
  const res = await deps.fetch(url, { ...init, signal: AbortSignal.timeout(timeoutMs) });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return await res.json();
}

export async function geocodeCity(deps: Deps, city: string, country: string): Promise<LatLon | null> {
  const url = `https://geocoding-api.open-meteo.com/v1/search?count=5&language=tr&format=json&name=${
    encodeURIComponent(city)
  }`;
  const data = await fetchJson(deps, url, { headers: { "User-Agent": USER_AGENT } }, 6_000) as {
    results?: { latitude: number; longitude: number; country?: string }[];
  };
  const results = data.results ?? [];
  const wanted = country.trim().toLowerCase();
  const hit = results.find((r) => (r.country ?? "").toLowerCase() === wanted) ?? results[0];
  return hit && Number.isFinite(hit.latitude) && Number.isFinite(hit.longitude)
    ? { lat: hit.latitude, lon: hit.longitude }
    : null;
}

async function overpass(deps: Deps, query: string): Promise<OsmElement[]> {
  for (const endpoint of OVERPASS_ENDPOINTS) {
    try {
      const data = await fetchJson(deps, endpoint, {
        method: "POST",
        headers: { "User-Agent": USER_AGENT, "Content-Type": "application/x-www-form-urlencoded" },
        body: `data=${encodeURIComponent(query)}`,
      }, 11_000) as { elements?: OsmElement[] };
      if (Array.isArray(data.elements)) return data.elements;
    } catch {
      // Sonraki sunucuyu dene.
    }
  }
  return [];
}

const LIMITS: Record<string, number> = {
  "gezilecek yer": 14,
  "müze": 8,
  "park": 5,
  "yemek": 8,
  "tarihi yer": 8,
  "plaj": 4,
  "manzara": 5,
  "gece hayatı": 5,
  "sahne": 4,
};

/** Ham OSM ogelerini sinirli, tekrarsiz, sirali dogrulanmis mekan listesine cevirir (saf fonksiyon). */
export function selectPlaces(elements: OsmElement[]): VerifiedPlace[] {
  const buckets: Record<string, (VerifiedPlace & { score: number })[]> = {};
  const seen = new Set<string>();
  for (const el of elements) {
    const tags = el.tags ?? {};
    const name = tags["name:tr"] ?? tags.name;
    const category = categoryOf(tags);
    const lat = el.lat ?? el.center?.lat;
    const lon = el.lon ?? el.center?.lon;
    if (!name || !category || typeof lat !== "number" || typeof lon !== "number") continue;
    if (seen.has(name.toLowerCase())) continue;
    seen.add(name.toLowerCase());
    const wellKnown = Boolean(tags.wikidata || tags.wikipedia);
    const score = (tags.wikidata ? 2 : 0) + (tags.wikipedia ? 2 : 0) + (tags.website ? 1 : 0);
    (buckets[category] ??= []).push({ name, category, lat, lon, fee: feeOf(tags), wellKnown, score });
  }
  const out: VerifiedPlace[] = [];
  for (const [category, list] of Object.entries(buckets)) {
    list.sort((a, b) => b.score - a.score);
    for (const { score: _s, ...place } of list.slice(0, LIMITS[category] ?? 5)) out.push(place);
  }
  return out;
}

/**
 * Places Agent gorevi. Hata durumunda bos sonuc doner (Planner yine de calisabilir); hata Orchestrator'a
 * "source: none" olarak bildirilir.
 */
export async function placesAgent(
  deps: Deps,
  input: { city: string; country: string; interests: string[]; radiusScale?: number },
): Promise<PlacesResult> {
  const radiusScale = input.radiusScale ?? 1;
  const interestsUsed = input.interests.filter((i) => i in INTEREST_CLAUSES);
  const empty = (center: LatLon | null): PlacesResult => ({
    places: [],
    source: "none",
    center,
    radiusM: Math.round(7000 * radiusScale),
    interestsUsed,
  });
  let center: LatLon | null = null;
  try {
    return await traced(
      deps,
      "places",
      radiusScale > 1 ? "search_wide" : "search",
      async () => {
        center = await geocodeCity(deps, input.city, input.country);
        if (!center) return empty(null);
        const elements = await overpass(deps, buildOverpassQuery(center.lat, center.lon, interestsUsed, radiusScale));
        const places = selectPlaces(elements);
        return {
          places,
          source: places.length > 0 ? "openstreetmap" : "none",
          center,
          radiusM: Math.round(7000 * radiusScale),
          interestsUsed,
        } as PlacesResult;
      },
      (r) => `${r.places.length} mekan, merkez ${r.center ? "var" : "yok"}`,
    );
  } catch {
    return empty(center);
  }
}

const OSM_TAG_KEYS = [
  "name", "name:tr", "tourism", "historic", "natural", "leisure", "amenity", "fee", "charge", "wikidata", "wikipedia", "website",
];
const MAX_OSM_ELEMENTS = 600;

const isNum = (v: unknown): v is number => typeof v === "number" && Number.isFinite(v);

/** Telefondan gelen ham veriyi temizler: yalnizca bilinen alanlar, sinirli sayi ve uzunluk. Gecersizse null. */
export function sanitizeOsm(raw: unknown): { center: LatLon; elements: OsmElement[] } | null {
  const r = raw as { center?: { lat?: unknown; lon?: unknown }; elements?: unknown } | null;
  if (!r || !isNum(r.center?.lat) || !isNum(r.center?.lon) || !Array.isArray(r.elements)) return null;
  const center = { lat: r.center.lat, lon: r.center.lon };
  if (Math.abs(center.lat) > 90 || Math.abs(center.lon) > 180) return null;
  const elements: OsmElement[] = [];
  for (const e of r.elements.slice(0, MAX_OSM_ELEMENTS) as Record<string, unknown>[]) {
    if (!e || typeof e !== "object") continue;
    const c = e.center as { lat?: unknown; lon?: unknown } | undefined;
    const out: OsmElement = {};
    if (isNum(e.lat) && isNum(e.lon)) {
      out.lat = e.lat;
      out.lon = e.lon;
    } else if (c && isNum(c.lat) && isNum(c.lon)) {
      out.center = { lat: c.lat, lon: c.lon };
    } else continue;
    const tags: Record<string, string> = {};
    const src = (e.tags ?? {}) as Record<string, unknown>;
    for (const k of OSM_TAG_KEYS) if (typeof src[k] === "string") tags[k] = (src[k] as string).slice(0, 120);
    out.tags = tags;
    elements.push(out);
  }
  return { center, elements };
}

/**
 * Places Agent (telefon kaynakli): telefonun OpenStreetMap'ten aldigi ham ogeleri ayni kurallarla
 * (kategori, siralama, sinir) dogrulanmis mekan listesine cevirir. Koordinatlar yine yalnizca OSM kaydindan gelir.
 */
export async function placesFromOsm(
  deps: Deps,
  input: { center: LatLon; elements: OsmElement[]; interests: string[] },
): Promise<PlacesResult> {
  return await traced(
    deps,
    "places",
    "client_supplied",
    () => {
      const places = selectPlaces(input.elements);
      return Promise.resolve({
        places,
        source: places.length > 0 ? "client" : "none",
        center: input.center,
        radiusM: 7000,
        interestsUsed: input.interests.filter((i) => i in INTEREST_CLAUSES),
      } as PlacesResult);
    },
    (r) => `${r.places.length} mekan (telefondan), merkez var`,
  );
}

/** Telefonun OSM'e gonderecegi sorgular: sehir merkezi + normal ve genis arama. */
export async function placesQuery(
  deps: Deps,
  input: { city: string; country: string; interests: string[] },
): Promise<{ center: LatLon; query: string; wide_query: string } | null> {
  const center = await geocodeCity(deps, input.city, input.country);
  if (!center) return null;
  return {
    center,
    query: buildOverpassQuery(center.lat, center.lon, input.interests, 1),
    wide_query: buildOverpassQuery(center.lat, center.lon, input.interests, 2),
  };
}
