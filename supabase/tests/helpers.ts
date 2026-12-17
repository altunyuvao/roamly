// Test yardimcilari: sahte ag ve sahte Gemini. Gercek ag / API anahtari kullanilmaz.

import { createTrace, GeminiError } from "../functions/_shared/agents/deps.ts";
import type { Deps, GeminiClient } from "../functions/_shared/agents/deps.ts";
import type { PlanRequest, TripInfo } from "../functions/_shared/agents/types.ts";

export const CENTER = { lat: 48.8566, lon: 2.3522 };

export type OsmSpec = { name: string; tags: Record<string, string>; dLat?: number };

/** OSM eleman listesi uretir; her mekan sehir merkezine yakin farkli bir koordinatta. */
export function osm(specs: OsmSpec[]) {
  return specs.map((s, i) => ({
    lat: CENTER.lat + (s.dLat ?? 0.002 * (i + 1)),
    lon: CENTER.lon + 0.002 * (i + 1),
    tags: { name: s.name, ...s.tags },
  }));
}

export const DEFAULT_OSM = osm([
  { name: "Tour Eiffel", tags: { tourism: "attraction", wikidata: "Q243" } },
  { name: "Musée du Louvre", tags: { tourism: "museum", fee: "yes", wikidata: "Q19675" } },
  { name: "Musée d'Orsay", tags: { tourism: "museum", fee: "yes", wikidata: "Q23402" } },
  { name: "Jardin du Luxembourg", tags: { leisure: "park", wikidata: "Q1" } },
  { name: "Parc des Buttes-Chaumont", tags: { leisure: "park", wikidata: "Q2" } },
  { name: "Sacré-Cœur", tags: { tourism: "attraction", wikidata: "Q3" } },
  { name: "Pont Neuf", tags: { tourism: "attraction", wikidata: "Q4" } },
  { name: "Le Petit Cler", tags: { amenity: "restaurant" } },
  { name: "Café de Flore", tags: { amenity: "cafe" } },
]);

export type FetchOpts = {
  osm?: unknown[];
  /** Ilk Overpass cagrisi icin ayri liste (seyrek sonuc senaryosu). */
  osmFirst?: unknown[];
  photon?: "fail" | "empty" | { lat: number; lon: number };
  /** Vikipedi konum aramasi sayfalari; verilmezse bos sonuc. */
  wiki?: unknown[];
  /** true: tum Overpass sunuculari hata verir (genel sunucular dolu). */
  overpassDown?: boolean;
};

export function fakeFetch(opts: FetchOpts = {}) {
  const log: string[] = [];
  const state = { overpassCalls: 0 };
  const fn = async (url: string, init?: RequestInit): Promise<Response> => {
    log.push(url);
    if (url.includes("geocoding-api.open-meteo")) {
      return Response.json({ results: [{ latitude: CENTER.lat, longitude: CENTER.lon, country: "France" }] });
    }
    if (url.includes("wikipedia.org")) {
      log.push(url);
      return Response.json({ query: { pages: opts.wiki ?? [] } });
    }
    if (url.includes("overpass")) {
      state.overpassCalls++;
      if (opts.overpassDown) return new Response("busy", { status: 502 });
      const elements = state.overpassCalls === 1 && opts.osmFirst ? opts.osmFirst : (opts.osm ?? DEFAULT_OSM);
      // Sorguyu da kaydet (yaricap / ilgi alani testleri icin).
      log.push(`QUERY:${decodeURIComponent(String(init?.body ?? ""))}`);
      return Response.json({ elements });
    }
    if (url.includes("photon")) {
      if (opts.photon === "fail" || opts.photon === undefined) return new Response("x", { status: 503 });
      if (opts.photon === "empty") return Response.json({ features: [] });
      return Response.json({ features: [{ geometry: { coordinates: [opts.photon.lon, opts.photon.lat] } }] });
    }
    return new Response("unexpected", { status: 500 });
  };
  return { fn, log, state };
}

export type GeminiStep = string | Error | ((prompt: string, schema: Record<string, unknown>) => string);

/** Sirayla onceden belirlenmis cevaplar veren sahte Gemini. */
export function fakeGemini(steps: GeminiStep[]): GeminiClient & { prompts: string[]; schemas: Record<string, unknown>[] } {
  let calls = 0;
  const prompts: string[] = [];
  const schemas: Record<string, unknown>[] = [];
  return {
    prompts,
    schemas,
    get calls() {
      return calls;
    },
    async json(prompt, schema, opts) {
      const step = steps[Math.min(calls, steps.length - 1)];
      calls++;
      prompts.push(`${opts?.system ?? ""}\n${prompt}`);
      schemas.push(schema);
      if (step instanceof Error) throw step;
      return typeof step === "function" ? step(prompt, schema) : step;
    },
  };
}

export function makeDeps(fetchOpts: FetchOpts, steps: GeminiStep[]) {
  const f = fakeFetch(fetchOpts);
  const gemini = fakeGemini(steps);
  const trace = createTrace(() => {});
  const deps: Deps = { fetch: f.fn, gemini, now: () => Date.now(), sleep: async () => {}, trace };
  return { deps, gemini, trace, fetchLog: f.log, fetchState: f.state };
}

export const TRIP: TripInfo = {
  id: "11111111-1111-4111-8111-111111111111",
  destination_city: "Paris",
  destination_country: "France",
  start_date: "2027-03-01",
  end_date: "2027-03-02",
  budget_preference: "medium",
  notes: null,
};

export function baseRequest(overrides: Partial<PlanRequest> = {}): PlanRequest {
  return { mode: "plan", trip: TRIP, interests: ["history", "food"], userBudgets: [], ...overrides };
}

export type DaySpec = { title?: string; morning?: string[]; afternoon?: string[]; evening?: string[] };
export type PlaceSpec = { name: string; local_name?: string; category: string; day: number };

export function planResponse(days: DaySpec[], places: PlaceSpec[]): string {
  return JSON.stringify({
    overview: ["Not 1", "Not 2"],
    days: days.map((d, i) => ({
      day: i + 1,
      title: d.title ?? `Gün ${i + 1}`,
      morning: d.morning ?? ["Sabah gezisi"],
      afternoon: d.afternoon ?? ["Öğleden sonra gezisi"],
      evening: d.evening ?? ["Akşam yemeği"],
      notes: [],
    })),
    places: places.map((p) => ({ name: p.name, local_name: p.local_name ?? p.name, category: p.category, day: p.day })),
  });
}

export function dayResponse(d: DaySpec, places: PlaceSpec[]): string {
  return JSON.stringify({
    title: d.title ?? "Yeni gün",
    morning: d.morning ?? ["Sabah"],
    afternoon: d.afternoon ?? ["Öğleden sonra"],
    evening: d.evening ?? ["Akşam"],
    notes: [],
    places: places.map((p) => ({ name: p.name, local_name: p.local_name ?? p.name, category: p.category, day: p.day })),
  });
}

export const CLEAN_PLAN = planResponse(
  [{ title: "Klasikler" }, { title: "Müzeler" }],
  [
    { name: "Eyfel Kulesi", local_name: "Tour Eiffel", category: "gezilecek yer", day: 1 },
    { name: "Luxembourg Bahçesi", local_name: "Jardin du Luxembourg", category: "park", day: 1 },
    { name: "Louvre", local_name: "Musée du Louvre", category: "müze", day: 2 },
  ],
);

export { GeminiError };
