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
import { normalizeName } from "./names.ts";
import type { FeeInfo, LatLon, OsmElement, PlacesResult, VerifiedPlace } from "./types.ts";

const USER_AGENT = "Roamly-App/1.0";

const OVERPASS_ENDPOINTS = [
  "https://overpass-api.de/api/interpreter",
  "https://overpass.kumi.systems/api/interpreter",
];
const OVERPASS_TIMEOUT_MS = 7_000;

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

/** Elemen listesi; hicbir sunucu cevap vermezse null (bos liste "cevap verdi ama sonuc yok" demektir). */
async function overpass(deps: Deps, query: string): Promise<OsmElement[] | null> {
  for (const endpoint of OVERPASS_ENDPOINTS) {
    try {
      const data = await fetchJson(deps, endpoint, {
        method: "POST",
        headers: { "User-Agent": USER_AGENT, "Content-Type": "application/x-www-form-urlencoded" },
        body: `data=${encodeURIComponent(query)}`,
      }, OVERPASS_TIMEOUT_MS) as { elements?: OsmElement[] };
      if (Array.isArray(data.elements)) return data.elements;
    } catch {
      // Sonraki sunucuyu dene.
    }
  }
  return null;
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
        // OpenStreetMap ve Vikipedi ayni anda sorulur (OSM dolu/yavassa beklemeden yedek hazir olsun).
        const [elements, wikiAll] = await Promise.all([
          overpass(deps, buildOverpassQuery(center.lat, center.lon, interestsUsed, radiusScale)),
          wikipediaPlaces(deps, center, radiusScale, input.city),
        ]);
        const osmPlaces = selectPlaces(elements ?? []);
        // OpenStreetMap yeterli mekan verirse o kullanilir; yetersizse (genel sunuculari sik dolar) Vikipedi ile tamamlanir.
        const wiki = osmPlaces.length < ENOUGH_PLACES ? wikiAll : [];
        const seen = new Set(osmPlaces.map((p) => normalizeName(p.name)));
        const places = [...osmPlaces, ...wiki.filter((p) => !seen.has(normalizeName(p.name)))];
        return {
          places,
          source: osmPlaces.length > 0 ? "openstreetmap" : wiki.length > 0 ? "wikipedia" : "none",
          center,
          radiusM: Math.round(7000 * radiusScale),
          interestsUsed,
          overpassFailed: elements === null,
        } as PlacesResult;
      },
      (r) => `${r.places.length} mekan (${r.source}${r.overpassFailed ? ", OSM cevap vermedi" : ""}), merkez ${r.center ? "var" : "yok"}`,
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

// ---------------------------------------------------------------- Vikipedi yedegi

const ENOUGH_PLACES = 8;

/** Gezilecek yer olmayan maddeleri (buyukelcilik, istasyon, heykel, otel...) eler. */
const WIKI_NOISE =
  /\b(embassy|consulate|metro|railway|station|hotel|bank|court|ministry|university|school|college|hospital|brand|company|sculpture|painting|statue|album|film|battle|siege|department|district|neighbourhood|street|road|avenue|stadium|airport|prison|barracks|headquarters|seminary|institute|parliament|politician|footballer|attack|bombing|propaganda|religious order|order of|diplomatic|diocese|archdiocese|assassination|attempted|bell|society|organi[sz]ation|government|sovereign|massacre|uprising|treaty|incident|disaster|accident|bombing)\b/;

export function wikiCategory(description: string, title = ""): string | null {
  // Bircok maddenin kisa aciklamasi yoktur (ornegin camiler); o zaman basliga bakilir.
  const d = `${description} ${title}`.toLowerCase().trim();
  if (!d || WIKI_NOISE.test(d)) return null;
  if (/museum|gallery/.test(d)) return "müze";
  if (/\b(park|gardens?|botanical)\b/.test(d)) return "park";
  if (/\bbeach\b/.test(d)) return "plaj";
  if (/viewpoint|lookout|observation|\bhill\b|mountain|\bpeak\b/.test(d)) return "manzara";
  if (/church|basilica|cathedral|mosque|synagogue|temple|monastery|abbey|palace|castle|fortress|\bfort\b|ruins|ancient|amphitheat|monument|memorial|\barch\b|tomb|aqueduct|\bgate\b|column|obelisk|\bwall\b|mausoleum|catacomb|forum|\bvilla\b|medieval|historic|baths?\b/.test(d)) {
    return "tarihi yer";
  }
  if (/fountain|square|piazza|plaza|bridge|tower|market|landmark|theat|opera house|attraction|tourist/.test(d)) return "gezilecek yer";
  return null;
}

/** "Santa Maria della Vittoria, Rome" / "Pont Neuf (Paris)" -> sade ad (sondaki sehir eki atilir). */
function wikiName(title: string, _city: string): string {
  return title
    .replace(/\s*\([^)]*\)\s*$/, "")
    .replace(/,\s*[\p{L}.' -]{2,30}$/u, "")
    .trim();
}

type WikiPage = {
  pageid: number;
  title: string;
  description?: string;
  coordinates?: { lat: number; lon: number }[];
  pageviews?: Record<string, number | null>;
};

/**
 * Yedek mekan kaynagi: Vikipedi'nin konumlu maddeleri. Koordinatlar maddenin kendi kaydindan gelir (uydurma yok);
 * siralama son 30 gunun goruntulenme sayisina gore. Merkez ve etrafindaki 3 noktadan aranir (Vikipedi'ye nazik davranmak icin az sayida istek) (tek arama yalnizca
 * en yakin maddeleri getirir).
 */
export async function wikipediaPlaces(deps: Deps, center: LatLon, radiusScale = 1, city = ""): Promise<VerifiedPlace[]> {
  const stepKm = 4 * radiusScale;
  const dLat = stepKm / 111;
  const dLon = stepKm / (111 * Math.max(0.2, Math.cos((center.lat * Math.PI) / 180)));
  const points: LatLon[] = [center];
  for (let i = 0; i < 3; i++) {
    const a = (i * 2 * Math.PI) / 3;
    points.push({ lat: center.lat + dLat * Math.sin(a), lon: center.lon + dLon * Math.cos(a) });
  }
  const radius = Math.min(10_000, Math.round(4_000 * radiusScale));
  const results = await Promise.allSettled(points.map(async (p) => {
    const url = "https://en.wikipedia.org/w/api.php?action=query&generator=geosearch&format=json&formatversion=2" +
      `&ggscoord=${p.lat}%7C${p.lon}&ggsradius=${radius}&ggslimit=250&prop=description%7Ccoordinates%7Cpageviews` +
      "&colimit=250&pvipdays=30";
    const data = await fetchJson(deps, url, { headers: { "User-Agent": USER_AGENT } }, 6_000) as {
      query?: { pages?: WikiPage[] };
    };
    return data.query?.pages ?? [];
  }));
  const pages = new Map<number, WikiPage>();
  for (const r of results) if (r.status === "fulfilled") for (const pg of r.value) pages.set(pg.pageid, pg);

  const buckets: Record<string, (VerifiedPlace & { views: number })[]> = {};
  for (const pg of pages.values()) {
    const category = wikiCategory(pg.description ?? "", pg.title);
    const c = pg.coordinates?.[0];
    if (!category || !c || !Number.isFinite(c.lat) || !Number.isFinite(c.lon)) continue;
    const views = Object.values(pg.pageviews ?? {}).reduce<number>((a, v) => a + (v ?? 0), 0);
    (buckets[category] ??= []).push({
      name: wikiName(pg.title, city),
      category,
      lat: c.lat,
      lon: c.lon,
      fee: "unknown",
      wellKnown: true,
      views,
    });
  }
  const out: VerifiedPlace[] = [];
  for (const [category, list] of Object.entries(buckets)) {
    list.sort((a, b) => b.views - a.views);
    for (const { views: _v, ...place } of list.slice(0, LIMITS[category] ?? 5)) out.push(place);
  }
  return out;
}
