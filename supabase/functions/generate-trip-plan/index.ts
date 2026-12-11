// Roamly - generate-trip-plan (Multi-Agent)
//
// Akis:  Orchestrator -> [Places Agent + Budget Agent] -> Planner Agent -> Validator Agent
//                     -> Geocoder Agent (planin mekanlarini haritada bulur)
//        (Validator sorun bulursa Planner'a bir kez geri bildirim gonderir)
//
// - Places Agent  : Open-Meteo ile sehri bulur; Overpass (OpenStreetMap) ile mekan listesi cekmeyi dener.
//                   Overpass halka acik sunucularda sik sik kapali oldugu icin liste yalnizca ipucudur.
// - Budget Agent  : Kural tabanli; fiyat uydurmaz, butce seviyesine gore yonlendirme uretir.
// - Planner Agent : Gemini'den JSON sema ile gun gun plan ve kullandigi mekanlarin listesini ister.
// - Validator     : Gun sayisi, bos bolumler ve uydurma fiyat gibi sorunlari kontrol eder.
// - Geocoder Agent: Planlanan her mekani Photon'da arar; bulunanlar koordinatiyla haritaya gider,
//                   bulunamayanlar "dogrulanamadi" olarak sayilir (uydurma koordinat yok).
//
// Tek gun modu: istekte "day" (ve istege bagli "instruction") varsa yalnizca o gun yeniden yazilir.
//
// Planin veritabanina kaydi uygulama (Kotlin) tarafinda yapilir; bu fonksiyon yalnizca uretir.
// Yanit: { trip_id, plan (duz metin), plan_json (yapilandirilmis) | null, warnings, agents }

import { withSupabase } from "npm:@supabase/server@1";

const GEMINI_MODEL = "gemini-3.1-flash-lite";
const GEMINI_URL =
  `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent`;
const USER_AGENT = "Roamly-App/1.0";
const MAX_DAYS = 7;
// Supabase istek suresi siniri icinde kalmak icin zaman butceleri (ms).
const RETRY_ONLY_BEFORE_MS = 70_000;
const GEOCODE_DEADLINE_MS = 115_000;
const MAX_LOOKUPS = 16;
// Bulunan mekan sehir merkezinden bu kadar uzaksa yanlis eslesme sayilir.
const MAX_PLACE_DISTANCE_KM = 15;

// ---------------------------------------------------------------- Tipler

type Trip = {
  id: string;
  destination_city: string;
  destination_country: string;
  start_date: string;
  end_date: string;
  budget_preference: string;
  notes: string | null;
};

type LatLon = { lat: number; lon: number };

type Place = { name: string; category: string; lat: number; lon: number; day?: number | null };

type PlacesResult = {
  /** Overpass'ten gelen mekanlar (ipucu); bos olabilir. */
  places: Place[];
  source: "openstreetmap" | "none";
  /** Sehrin merkezi (harita icin); sehir bulunamazsa null. */
  center: LatLon | null;
};

type BudgetLevel = "low" | "medium" | "high";
type BudgetResult = { level: BudgetLevel; guidance: string[] };

type PlannedPlace = { name: string; local_name: string; category: string; day: number | null };

type PlanDay = {
  day: number;
  title: string;
  morning: string[];
  afternoon: string[];
  evening: string[];
  notes: string[];
};

type PlanJson = { overview: string[]; days: PlanDay[]; planned: PlannedPlace[] };

type Validation = { issues: string[]; warnings: string[] };

class GeminiError extends Error {
  constructor(public status: number) {
    super(`Gemini ${status}`);
  }
}

// ---------------------------------------------------------------- Yardimcilar

function json(body: unknown, status = 200): Response {
  return Response.json(body, { status });
}

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

function daysBetween(start: string, end: string): number {
  const s = Date.parse(`${start}T00:00:00Z`);
  const e = Date.parse(`${end}T00:00:00Z`);
  if (Number.isNaN(s) || Number.isNaN(e) || e < s) return 1;
  return Math.floor((e - s) / 86_400_000) + 1;
}

function distanceKm(a: LatLon, b: LatLon): number {
  const rad = Math.PI / 180;
  const dLat = (b.lat - a.lat) * rad;
  const dLon = (b.lon - a.lon) * rad;
  const h = Math.sin(dLat / 2) ** 2 +
    Math.cos(a.lat * rad) * Math.cos(b.lat * rad) * Math.sin(dLon / 2) ** 2;
  return 6371 * 2 * Math.asin(Math.sqrt(h));
}

async function fetchJson(url: string, init: RequestInit, timeoutMs: number): Promise<unknown> {
  const res = await fetch(url, { ...init, signal: AbortSignal.timeout(timeoutMs) });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return await res.json();
}

// Photon icin nazik davran: istekler arasinda kisa bekleme.
let lastGeoAt = 0;
async function geoGet(url: string): Promise<unknown> {
  const wait = 300 - (Date.now() - lastGeoAt);
  if (wait > 0) await sleep(wait);
  lastGeoAt = Date.now();
  return await fetchJson(url, { headers: { "User-Agent": USER_AGENT } }, 6_000);
}

// ---------------------------------------------------------------- Places Agent

// Nominatim bulut sunucularina 403 verdigi icin Open-Meteo (sehir) ve Photon (mekan) kullaniliyor.
async function geocodeCity(city: string, country: string): Promise<LatLon | null> {
  const url = `https://geocoding-api.open-meteo.com/v1/search?count=5&language=tr&format=json&name=${
    encodeURIComponent(city)
  }`;
  const data = await fetchJson(url, { headers: { "User-Agent": USER_AGENT } }, 6_000) as {
    results?: { latitude: number; longitude: number; country?: string }[];
  };
  const results = data.results ?? [];
  const wanted = country.trim().toLowerCase();
  const hit = results.find((r) => (r.country ?? "").toLowerCase() === wanted) ?? results[0];
  return hit && Number.isFinite(hit.latitude) && Number.isFinite(hit.longitude)
    ? { lat: hit.latitude, lon: hit.longitude }
    : null;
}

const OVERPASS_ENDPOINTS = [
  "https://overpass-api.de/api/interpreter",
  "https://overpass.kumi.systems/api/interpreter",
];

type OsmElement = {
  lat?: number;
  lon?: number;
  center?: { lat: number; lon: number };
  tags?: Record<string, string>;
};

async function overpass(lat: number, lon: number): Promise<OsmElement[]> {
  const query = `[out:json][timeout:10];
(
  nwr[tourism~"^(attraction|museum|gallery|viewpoint)$"][name](around:7000,${lat},${lon});
  nwr[leisure=park][name](around:6000,${lat},${lon});
  nwr[amenity~"^(restaurant|cafe)$"][name](around:3000,${lat},${lon});
);
out tags center 200;`;
  for (const endpoint of OVERPASS_ENDPOINTS) {
    try {
      const data = await fetchJson(endpoint, {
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

function categoryOf(tags: Record<string, string>): string | null {
  if (tags.tourism === "museum" || tags.tourism === "gallery") return "müze";
  if (tags.tourism === "attraction" || tags.tourism === "viewpoint") return "gezilecek yer";
  if (tags.leisure === "park") return "park";
  if (tags.amenity === "restaurant" || tags.amenity === "cafe") return "yemek";
  return null;
}

async function placesAgent(city: string, country: string): Promise<PlacesResult> {
  let center: LatLon | null = null;
  try {
    center = await geocodeCity(city, country);
    if (!center) return { places: [], source: "none", center: null };
    const elements = await overpass(center.lat, center.lon);

    const limits: Record<string, number> = { "gezilecek yer": 14, "müze": 8, "park": 5, "yemek": 8 };
    const buckets: Record<string, { name: string; lat: number; lon: number; score: number }[]> = {};
    const seen = new Set<string>();
    for (const el of elements) {
      const tags = el.tags ?? {};
      const name = tags["name:tr"] ?? tags.name;
      const category = categoryOf(tags);
      // Dugumlerin koordinati lat/lon, alan ve iliskilerin koordinati center icindedir.
      const lat = el.lat ?? el.center?.lat;
      const lon = el.lon ?? el.center?.lon;
      if (!name || !category || typeof lat !== "number" || typeof lon !== "number") continue;
      if (seen.has(name.toLowerCase())) continue;
      seen.add(name.toLowerCase());
      // Wikipedia/Wikidata baglantisi olan mekanlar genellikle daha taninmis olur.
      const score = (tags.wikidata ? 2 : 0) + (tags.wikipedia ? 2 : 0) + (tags.website ? 1 : 0);
      (buckets[category] ??= []).push({ name, lat, lon, score });
    }
    const places: Place[] = [];
    for (const [category, list] of Object.entries(buckets)) {
      list.sort((a, b) => b.score - a.score);
      for (const item of list.slice(0, limits[category] ?? 5)) {
        places.push({ name: item.name, category, lat: item.lat, lon: item.lon });
      }
    }
    return { places, source: places.length > 0 ? "openstreetmap" : "none", center };
  } catch (error) {
    console.error("Places agent error:", error instanceof Error ? error.message : error);
    return { places: [], source: "none", center };
  }
}

// ---------------------------------------------------------------- Budget Agent

function budgetAgent(preference: string): BudgetResult {
  const value = (preference ?? "").toLowerCase();
  const level: BudgetLevel = value === "low" ? "low" : value === "high" ? "high" : "medium";
  const guidance: Record<BudgetLevel, string[]> = {
    low: [
      "Ücretsiz veya düşük maliyetli aktivitelere (parklar, yürüyüş rotaları, açık hava, ücretsiz müzeler) öncelik ver.",
      "Günde en fazla bir ücretli ana aktivite öner.",
      "Yemek için yerel ve uygun fiyatlı seçenekleri öner.",
    ],
    medium: [
      "Ücretli ve ücretsiz aktiviteleri dengele; günde en fazla iki ücretli aktivite öner.",
      "Yemek için yerel ve orta fiyatlı seçenekleri tercih et.",
    ],
    high: [
      "Özel deneyimlere, rehberli turlara ve kaliteli restoranlara yer verebilirsin.",
      "Yine de her günü yoğun tutma; dinlenme payı bırak.",
    ],
  };
  return { level, guidance: guidance[level] };
}

// ---------------------------------------------------------------- Planner Agent

const CATEGORIES = ["gezilecek yer", "müze", "park", "yemek"];

const PLAN_SCHEMA = {
  type: "OBJECT",
  properties: {
    overview: { type: "ARRAY", items: { type: "STRING" } },
    days: {
      type: "ARRAY",
      items: {
        type: "OBJECT",
        properties: {
          day: { type: "INTEGER" },
          title: { type: "STRING" },
          morning: { type: "ARRAY", items: { type: "STRING" } },
          afternoon: { type: "ARRAY", items: { type: "STRING" } },
          evening: { type: "ARRAY", items: { type: "STRING" } },
          notes: { type: "ARRAY", items: { type: "STRING" } },
        },
        required: ["day", "title", "morning", "afternoon", "evening"],
      },
    },
    places: {
      type: "ARRAY",
      items: {
        type: "OBJECT",
        properties: {
          name: { type: "STRING" },
          local_name: { type: "STRING" },
          category: { type: "STRING" },
          day: { type: "INTEGER" },
        },
        required: ["name", "local_name", "category", "day"],
      },
    },
  },
  required: ["overview", "days", "places"],
};

async function callGemini(
  apiKey: string,
  prompt: string,
  generationConfig: Record<string, unknown>,
): Promise<string> {
  const res = await fetch(GEMINI_URL, {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-goog-api-key": apiKey },
    body: JSON.stringify({ contents: [{ parts: [{ text: prompt }] }], generationConfig }),
    signal: AbortSignal.timeout(40_000),
  });
  if (!res.ok) {
    console.error("Gemini HTTP status:", res.status);
    throw new GeminiError(res.status);
  }
  const result = await res.json();
  const text = result.candidates?.[0]?.content?.parts
    ?.map((part: { text?: string }) => part.text ?? "")
    .join("\n")
    .trim();
  if (!text) throw new GeminiError(502);
  return text;
}

function buildPrompt(
  trip: Trip,
  interests: string[],
  places: PlacesResult,
  budget: BudgetResult,
  dayCount: number,
  truncated: boolean,
  feedback: string[],
): string {
  const placeLines = places.places.length > 0
    ? places.places.map((p) => `- ${p.name} (${p.category})`).join("\n")
    : "(Mekan listesi alınamadı.)";
  return `
Sen Roamly uygulamasının Türkçe seyahat planlama ajanısın. Yalnızca verilen şemaya uygun JSON üret.

Seyahat bilgileri:
Şehir: ${trip.destination_city}
Ülke: ${trip.destination_country}
Başlangıç: ${trip.start_date}
Bitiş: ${trip.end_date}
Plan edilecek gün sayısı: ${dayCount}${truncated ? " (seyahat daha uzun; yalnızca ilk günler planlanıyor)" : ""}
Bütçe tercihi: ${budget.level}
İlgi alanları: ${interests.length > 0 ? interests.join(", ") : "belirtilmemiş"}
Ek notlar: ${trip.notes ?? "Yok"}

Bütçe yönlendirmesi:
${budget.guidance.map((g) => `- ${g}`).join("\n")}

Gerçek (OpenStreetMap) mekan listesi:
${placeLines}

Kurallar:
- Tamamen Türkçe yaz.
- Tam olarak ${dayCount} gün üret; "day" alanı 1'den başlayıp artsın.
- Her gün için morning, afternoon ve evening listelerinin her birine en az bir madde yaz. Maddeler kısa ve uygulanabilir olsun.
- Mekan adı verirken yukarıdaki listeyi tercih et. Listede olmayan, gerçekten var olan ve iyi bilinen bir yer ekleyebilirsin; emin olmadığın yeri ekleme.
- Fiyat, açılış saati veya bilet ücreti yazma; rakamla para birimi kullanma.
- Konser ve festivalleri doğrulanmış etkinlik gibi gösterme; gerçek zamanlı veriye erişimin yok.
- Günleri coğrafi olarak mantıklı grupla (aynı gün birbirine yakın yerler).
- overview alanına 2-3 kısa genel not yaz.
- places alanına planda adını verdiğin belirli mekanları yaz (en fazla ${MAX_LOOKUPS}; semt, meydan, müze, anıt, park, restoran olabilir):
  - name: planda yazdığın Türkçe ad.
  - local_name: o yerin haritalarda geçen yerel adı (ör. İtalya'da "Fontana di Trevi", Fransa'da "Tour Eiffel").
  - category: şunlardan biri: ${CATEGORIES.join(", ")}.
  - day: o mekânın planlandığı gün numarası.
${feedback.length > 0 ? `\nÖnceki denemede şu sorunlar bulundu, düzelt:\n${feedback.map((f) => `- ${f}`).join("\n")}\n` : ""}`;
}

function stripFences(text: string): string {
  return text.replace(/^```(?:json)?\s*/i, "").replace(/\s*```$/, "").trim();
}

function asStringArray(value: unknown): string[] {
  return Array.isArray(value)
    ? value.filter((v): v is string => typeof v === "string").map((v) => v.trim()).filter(Boolean)
    : [];
}

function asPlannedPlaces(value: unknown): PlannedPlace[] {
  if (!Array.isArray(value)) return [];
  const result: PlannedPlace[] = [];
  for (const item of value as Record<string, unknown>[]) {
    const name = typeof item?.name === "string" ? item.name.trim() : "";
    if (!name) continue;
    const local = typeof item.local_name === "string" ? item.local_name.trim() : "";
    const category = typeof item.category === "string" && CATEGORIES.includes(item.category.trim().toLowerCase())
      ? item.category.trim().toLowerCase()
      : "gezilecek yer";
    const day = typeof item.day === "number" && Number.isInteger(item.day) && item.day >= 1 ? item.day : null;
    result.push({ name, local_name: local, category, day });
  }
  return result;
}

function parsePlanJson(text: string): PlanJson | null {
  try {
    const raw = JSON.parse(stripFences(text));
    if (!raw || !Array.isArray(raw.days)) return null;
    const days: PlanDay[] = raw.days.map((d: Record<string, unknown>, index: number) => ({
      day: index + 1, // Numaralandirmayi biz duzeltiriz.
      title: typeof d.title === "string" ? d.title.trim() : "",
      morning: asStringArray(d.morning),
      afternoon: asStringArray(d.afternoon),
      evening: asStringArray(d.evening),
      notes: asStringArray(d.notes),
    }));
    return { overview: asStringArray(raw.overview), days, planned: asPlannedPlaces(raw.places) };
  } catch {
    return null;
  }
}

// Kota (429) disindaki hatalarda null doner; Orchestrator duz metin yoluna duser.
async function plannerAgent(
  apiKey: string,
  prompt: string,
): Promise<PlanJson | null> {
  try {
    const text = await callGemini(apiKey, prompt, {
      temperature: 0.5,
      maxOutputTokens: 6000,
      responseMimeType: "application/json",
      responseSchema: PLAN_SCHEMA,
    });
    return parsePlanJson(text);
  } catch (error) {
    if (error instanceof GeminiError && error.status === 429) throw error;
    console.error("Planner agent error:", error instanceof Error ? error.message : error);
    return null;
  }
}

// Yedek: JSON uretilemezse eski davranis (duz metin).
async function plainTextPlan(apiKey: string, trip: Trip, interests: string[]): Promise<string> {
  const prompt = `
Sen Roamly uygulamasının Türkçe seyahat asistanısın.

Şu bilgilere göre kişiselleştirilmiş bir gezi planı hazırla:

Şehir: ${trip.destination_city}
Ülke: ${trip.destination_country}
Başlangıç: ${trip.start_date}
Bitiş: ${trip.end_date}
Bütçe: ${trip.budget_preference}
İlgi alanları: ${interests.join(", ")}
Ek notlar: ${trip.notes ?? "Yok"}

Kurallar:
- Tamamen Türkçe cevap ver.
- Her günü "Gün N" başlığıyla yaz; gün içinde Sabah, Öğle ve Akşam başlıkları kullan.
- İlgi alanlarını ve bütçeyi dikkate al.
- Gerçek zamanlı veri erişimin olmadığını dikkate al.
- Kesin olmayan fiyat, açılış saati veya etkinlik tarihi uydurma.
- Konser ve festivalleri doğrulanmış etkinlik gibi gösterme.
`;
  return await callGemini(apiKey, prompt, { temperature: 0.5, maxOutputTokens: 4000 });
}

// ---------------------------------------------------------------- Validator Agent

const PRICE_PATTERN = /(\d\s?(€|\$|₺|£)|(€|\$|₺|£)\s?\d|\d+\s?(eur|euro|usd|dolar|tl|lira)\b)/i;

function validatorAgent(plan: PlanJson, expectedDays: number): Validation {
  const issues: string[] = [];
  const warnings: string[] = [];

  if (plan.days.length !== expectedDays) {
    issues.push(`${expectedDays} gün istendi ama ${plan.days.length} gün üretildi.`);
  }
  let unverified = 0;
  let priced = false;
  for (const day of plan.days) {
    const parts: [string, string[]][] = [
      ["sabah", day.morning],
      ["öğleden sonra", day.afternoon],
      ["akşam", day.evening],
    ];
    for (const [label, items] of parts) {
      if (items.length === 0) issues.push(`${day.day}. gün ${label} bölümü boş.`);
      for (const item of items) {
        if (item.includes("(doğrulanmadı)")) unverified++;
        if (PRICE_PATTERN.test(item)) priced = true;
      }
    }
  }
  if (priced) issues.push("Planda kesin fiyat var; fiyat yazma.");
  if (unverified > 0) {
    warnings.push(
      `${unverified} öneri harita verisinde doğrulanamadı; gitmeden önce kontrol et.`,
    );
  }
  return { issues, warnings };
}

// ---------------------------------------------------------------- Geocoder Agent

async function geocodePlace(query: string, _city: string, center: LatLon): Promise<LatLon | null> {
  const d = 0.3; // Sehir merkezi etrafinda yaklasik 33 km'lik kutu.
  const bbox = `${center.lon - d},${center.lat - d},${center.lon + d},${center.lat + d}`;
  const url = `https://photon.komoot.io/api/?limit=1&lat=${center.lat}&lon=${center.lon}&bbox=${bbox}&q=${
    encodeURIComponent(query)
  }`;
  const data = await geoGet(url) as { features?: { geometry?: { coordinates?: number[] } }[] };
  const c = data.features?.[0]?.geometry?.coordinates;
  return c && Number.isFinite(c[0]) && Number.isFinite(c[1]) ? { lat: c[1], lon: c[0] } : null;
}

async function geocoderAgent(
  _city: string,
  _center: LatLon,
  planned: PlannedPlace[],
  known: Place[],
  _startedAt: number,
): Promise<{ places: Place[]; missing: number; unplaced: PlannedPlace[] }> {
  // Konum aramasi (Photon) bulut sunucusundan guvenilir calismadigi icin burada yalnizca Overpass listesinde
  // zaten bulunanlar eslenir; kalanlar "unplaced" olarak plana yazilir ve uygulama telefonda arar.
  const byName = new Map(known.map((p) => [p.name.toLowerCase(), p]));
  const places: Place[] = [];
  const unplaced: PlannedPlace[] = [];
  const seen = new Set<string>();

  for (const item of planned.slice(0, MAX_LOOKUPS)) {
    const key = item.name.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    const hit = byName.get(item.local_name.toLowerCase()) ?? byName.get(key);
    if (hit) {
      places.push({ name: item.name, category: item.category, lat: hit.lat, lon: hit.lon, day: item.day });
    } else {
      unplaced.push(item);
    }
  }
  return { places, missing: 0, unplaced };
}

// ---------------------------------------------------------------- Metin ciktisi

function renderText(plan: PlanJson): string {
  const lines: string[] = [];
  if (plan.overview.length > 0) {
    lines.push("Genel Bakış");
    for (const o of plan.overview) lines.push(`• ${o}`);
  }
  for (const day of plan.days) {
    lines.push("", day.title ? `Gün ${day.day} — ${day.title}` : `Gün ${day.day}`);
    for (const n of day.notes) lines.push(`• ${n}`);
    const parts: [string, string[]][] = [
      ["Sabah", day.morning],
      ["Öğleden sonra", day.afternoon],
      ["Akşam", day.evening],
    ];
    for (const [label, items] of parts) {
      if (items.length === 0) continue;
      lines.push(label);
      for (const item of items) lines.push(`• ${item}`);
    }
  }
  return lines.join("\n").trim();
}

// ---------------------------------------------------------------- Kullanici butcesi

const BUDGET_LABELS: Record<string, string> = {
  food: "yemek-içmek",
  transport: "şehir içi ulaşım",
  stay: "konaklama",
  activity: "aktiviteler ve giriş ücretleri",
  shopping: "alışveriş",
  other: "diğer harcamalar",
};

// Kullanicinin kategori butcelerini plan istemine eklenecek yonlendirmelere cevirir.
// deno-lint-ignore no-explicit-any
async function userBudgetGuidance(supabase: any, tripId: string, days: number): Promise<string[]> {
  try {
    const { data } = await supabase.from("trip_budgets").select("category, currency, amount").eq("trip_id", tripId);
    const rows = (data ?? []) as { category: string; currency: string; amount: number }[];
    return rows.map((r) => {
      const perDay = Math.round(Number(r.amount) / Math.max(days, 1));
      return `Kullanıcının ${days} günlük gezi için ${BUDGET_LABELS[r.category] ?? r.category} bütçesi toplam ${r.amount} ${r.currency} (günlük yaklaşık ${perDay} ${r.currency}). Önerdiğin yerleri bu bütçeye sığacak fiyat seviyesinden seç: bütçe düşükse yerel, uygun fiyatlı veya ücretsiz seçenekler; yüksekse daha özel yerler. Plan maddelerine rakam veya para birimi yazma.`;
    });
  } catch {
    return [];
  }
}

// ---------------------------------------------------------------- Tek gun yeniden olusturma

const DAY_SCHEMA = {
  type: "OBJECT",
  properties: {
    title: { type: "STRING" },
    morning: { type: "ARRAY", items: { type: "STRING" } },
    afternoon: { type: "ARRAY", items: { type: "STRING" } },
    evening: { type: "ARRAY", items: { type: "STRING" } },
    notes: { type: "ARRAY", items: { type: "STRING" } },
    places: PLAN_SCHEMA.properties.places,
  },
  required: ["title", "morning", "afternoon", "evening", "places"],
};

function buildDayPrompt(
  trip: Trip,
  interests: string[],
  places: PlacesResult,
  budget: BudgetResult,
  dayNo: number,
  otherDays: { day: number; title: string; items: string[] }[],
  oldDay: PlanDay | null,
  instruction: string,
  feedback: string[],
): string {
  const placeLines = places.places.length > 0
    ? places.places.map((p) => `- ${p.name} (${p.category})`).join("\n")
    : "(Mekan listesi alınamadı.)";
  const others = otherDays.map((d) => `- Gün ${d.day}${d.title ? ` (${d.title})` : ""}: ${d.items.join("; ")}`).join("\n");
  return `
Sen Roamly uygulamasının Türkçe seyahat planlama ajanısın. Yalnızca verilen şemaya uygun JSON üret.
Görev: Mevcut planın YALNIZCA ${dayNo}. gününü yeniden yaz. Diğer günler değişmeyecek.

Seyahat: ${trip.destination_city}, ${trip.destination_country} (${trip.start_date} – ${trip.end_date})
Bütçe tercihi: ${budget.level}
İlgi alanları: ${interests.length > 0 ? interests.join(", ") : "belirtilmemiş"}
Ek notlar: ${trip.notes ?? "Yok"}

Bütçe yönlendirmesi:
${budget.guidance.map((g) => `- ${g}`).join("\n")}

Planın diğer günleri (bunlardaki yerleri tekrar etme):
${others || "(yok)"}

${oldDay ? `Bu günün eski hali (kullanıcı beğenmedi; farklı bir gün kur):\n${[...oldDay.morning, ...oldDay.afternoon, ...oldDay.evening].map((i) => `- ${i}`).join("\n")}\n` : ""}
Kullanıcının isteği: ${instruction || "Bu günü beğenmedim, farklı yerlerle yeniden planla."}

Gerçek (OpenStreetMap) mekan listesi:
${placeLines}

Kurallar:
- Tamamen Türkçe yaz.
- morning, afternoon ve evening listelerinin her birine en az bir kısa, uygulanabilir madde yaz.
- Mekan adı verirken yukarıdaki listeyi tercih et; listede olmayan ama gerçekten var olan, iyi bilinen yerler de olabilir. Emin olmadığın yeri ekleme.
- Fiyat, açılış saati veya bilet ücreti yazma; rakamla para birimi kullanma.
- Gün içinde birbirine yakın yerleri grupla.
- title alanına günün kısa temasını yaz.
- places alanına bu günün planında adını verdiğin belirli mekanları yaz (en fazla 6): name (Türkçe ad), local_name (haritadaki yerel ad), category (${CATEGORIES.join(", ")}), day (${dayNo}).
${feedback.length > 0 ? `\nÖnceki denemede şu sorunlar bulundu, düzelt:\n${feedback.map((f) => `- ${f}`).join("\n")}\n` : ""}`;
}

function parseDayJson(text: string, dayNo: number): { day: PlanDay; planned: PlannedPlace[] } | null {
  try {
    const raw = JSON.parse(stripFences(text));
    if (!raw || typeof raw !== "object") return null;
    const day: PlanDay = {
      day: dayNo,
      title: typeof raw.title === "string" ? raw.title.trim() : "",
      morning: asStringArray(raw.morning),
      afternoon: asStringArray(raw.afternoon),
      evening: asStringArray(raw.evening),
      notes: asStringArray(raw.notes),
    };
    const planned = asPlannedPlaces(raw.places).map((p) => ({ ...p, day: dayNo }));
    return { day, planned };
  } catch {
    return null;
  }
}

// ---------------------------------------------------------------- Orchestrator

export default {
  fetch: withSupabase({ auth: "user" }, async (req, ctx) => {
    const startedAt = Date.now();

    if (req.method !== "POST") return json({ error: "Geçersiz istek." }, 405);

    const apiKey = Deno.env.get("GEMINI_API_KEY");
    if (!apiKey) return json({ error: "Yapay zekâ servisi yapılandırılmamış." }, 503);

    let body;
    try {
      body = await req.json();
    } catch {
      return json({ error: "Geçersiz veri." }, 400);
    }

    const tripId = body?.trip_id;
    if (
      typeof tripId !== "string" ||
      !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(tripId)
    ) {
      return json({ error: "Geçersiz seyahat kimliği." }, 400);
    }

    // Kullanıcı yalnızca kendi seyahatine erişebilir (RLS).
    const { data: trip, error: tripError } = await ctx.supabase
      .from("trips")
      .select("id, destination_city, destination_country, start_date, end_date, budget_preference, notes")
      .eq("id", tripId)
      .single();
    if (tripError || !trip) return json({ error: "Seyahat bulunamadı." }, 404);

    const { data: interestRows, error: interestError } = await ctx.supabase
      .from("user_interests")
      .select("interest_key");
    if (interestError) console.error("Interests error:", interestError.message);
    const interests: string[] = (interestRows ?? []).map((r: { interest_key: string }) => r.interest_key);

    // Tek gun modu: { trip_id, day, instruction? } kayitli plandaki yalnizca o gunu yeniden yazar.
    const dayNo = body?.day;
    if (dayNo !== undefined && dayNo !== null) {
      if (!Number.isInteger(dayNo) || dayNo < 1 || dayNo > MAX_DAYS) {
        return json({ error: "Geçersiz gün." }, 400);
      }
      const instruction = typeof body?.instruction === "string" ? body.instruction.trim().slice(0, 400) : "";
      const { data: saved } = await ctx.supabase
        .from("trip_plans")
        .select("plan_json")
        .eq("trip_id", tripId)
        .maybeSingle();
      const old = saved?.plan_json as
        | { overview?: string[]; days?: PlanDay[]; warnings?: string[]; places?: Place[]; unplaced?: (PlannedPlace)[]; center?: LatLon | null }
        | null
        | undefined;
      if (!old || !Array.isArray(old.days) || !old.days.some((d) => d.day === dayNo)) {
        return json({ error: "Seyahat bulunamadı." }, 404);
      }
      try {
        const [places, budget] = await Promise.all([
          placesAgent(trip.destination_city, trip.destination_country),
          Promise.resolve(budgetAgent(trip.budget_preference)),
        ]);
        budget.guidance.push(
          ...(await userBudgetGuidance(ctx.supabase, tripId, Math.min(daysBetween(trip.start_date, trip.end_date), MAX_DAYS))),
        );
        const oldDay = old.days.find((d) => d.day === dayNo) ?? null;
        const otherDays = old.days
          .filter((d) => d.day !== dayNo)
          .map((d) => ({
            day: d.day,
            title: d.title ?? "",
            items: [...(d.morning ?? []), ...(d.afternoon ?? []), ...(d.evening ?? [])],
          }));

        let result: { day: PlanDay; planned: PlannedPlace[] } | null = null;
        let feedback: string[] = [];
        for (let attempt = 0; attempt < 2 && !result; attempt++) {
          try {
            const text = await callGemini(
              apiKey,
              buildDayPrompt(trip, interests, places, budget, dayNo, otherDays, oldDay, instruction, feedback),
              { temperature: 0.7, maxOutputTokens: 3000, responseMimeType: "application/json", responseSchema: DAY_SCHEMA },
            );
            const parsed = parseDayJson(text, dayNo);
            const issues = parsed
              ? validatorAgent({ overview: [], days: [parsed.day], planned: [] }, 1).issues
              : ["Yanıt geçerli JSON değil."];
            if (parsed && issues.length === 0) result = parsed;
            else feedback = issues;
          } catch (error) {
            if (error instanceof GeminiError && error.status === 429) throw error;
            console.error("Day planner error:", error instanceof Error ? error.message : error);
          }
        }
        if (!result) return json({ error: "Yapay zekâ servisine ulaşılamadı." }, 502);

        // Yeni mekanlari haritada bul; o gunun eski mekanlari yerine gecer.
        const center = old.center ?? places.center;
        let newPlaces: Place[] = [];
        let newUnplaced: PlannedPlace[] = [];
        let missing = 0;
        if (center) {
          const geo = await geocoderAgent(trip.destination_city, center, result.planned, places.places, startedAt);
          newPlaces = geo.places;
          newUnplaced = geo.unplaced;
          missing = geo.missing;
        }
        const keptPlaces = (old.places ?? []).filter((p) => p.day !== dayNo);
        const days = old.days.map((d) => (d.day === dayNo ? result!.day : d));
        const warnings = (old.warnings ?? []).filter((w) => !w.includes("haritada bulunamadı"));
        const planJson = {
          overview: old.overview ?? [],
          days,
          warnings,
          places: [...keptPlaces, ...newPlaces],
          unplaced: [...(old.unplaced ?? []).filter((p) => p.day !== dayNo), ...newUnplaced],
          center,
        };
        return json({
          trip_id: trip.id,
          plan: renderText({ overview: planJson.overview, days, planned: [] }),
          plan_json: planJson,
          warnings,
          agents: { day: dayNo, geocoder: { resolved: newPlaces.length, missing } },
        });
      } catch (error) {
        if (error instanceof GeminiError) {
          return json(
            { error: error.status === 429 ? "Yapay zekâ kullanım kotasına ulaşıldı." : "Yapay zekâ servisine ulaşılamadı." },
            error.status === 429 ? 429 : 502,
          );
        }
        console.error("Unexpected day error:", error instanceof Error ? error.message : error);
        return json({ error: "İstek tamamlanamadı. Tekrar deneyin." }, 502);
      }
    }

    const totalDays = daysBetween(trip.start_date, trip.end_date);
    const dayCount = Math.min(totalDays, MAX_DAYS);
    const truncated = totalDays > MAX_DAYS;

    try {
      // Places ve Budget ajanlari birbirinden bagimsiz; birlikte calisir.
      const [places, budget] = await Promise.all([
        placesAgent(trip.destination_city, trip.destination_country),
        Promise.resolve(budgetAgent(trip.budget_preference)),
      ]);

      budget.guidance.push(...(await userBudgetGuidance(ctx.supabase, tripId, dayCount)));

      let plan = await plannerAgent(
        apiKey,
        buildPrompt(trip, interests, places, budget, dayCount, truncated, []),
      );

      let validation: Validation | null = null;
      if (plan) {
        validation = validatorAgent(plan, dayCount);
        // Validator sorun bulduysa Planner'a bir kez geri bildirim gonder.
        if (validation.issues.length > 0 && Date.now() - startedAt < RETRY_ONLY_BEFORE_MS) {
          const retry = await plannerAgent(
            apiKey,
            buildPrompt(trip, interests, places, budget, dayCount, truncated, validation.issues),
          );
          if (retry) {
            const retryValidation = validatorAgent(retry, dayCount);
            if (retryValidation.issues.length <= validation.issues.length) {
              plan = retry;
              validation = retryValidation;
            }
          }
        }
      }

      if (plan && plan.days.length > 0) {
        // Planlanan mekanlari haritada bul (koordinat yalnizca gercek bir eslesmeden gelir).
        let mapPlaces: Place[] = [];
        let unplaced: PlannedPlace[] = [];
        let missing = 0;
        if (places.center) {
          const geo = await geocoderAgent(
            trip.destination_city,
            places.center,
            plan.planned,
            places.places,
            startedAt,
          );
          mapPlaces = geo.places;
          unplaced = geo.unplaced;
          missing = geo.missing;
        }

        const warnings = [...(validation?.warnings ?? [])];
        if (!places.center) warnings.push("Şehir haritada bulunamadı; harita gösterilemiyor.");
        if (truncated) warnings.push(`Seyahat ${totalDays} gün; yalnızca ilk ${MAX_DAYS} gün planlandı.`);

        const agents = {
          places: { source: places.source, hints: places.places.length },
          budget: { level: budget.level },
          validator: { issues: validation?.issues ?? [] },
          geocoder: { resolved: mapPlaces.length, missing },
        };
        const { planned: _planned, ...planOut } = plan;
        return json({
          trip_id: trip.id,
          plan: renderText(plan),
          // Harita ekrani places ve center alanlarini kayitli plandan okur.
          plan_json: { ...planOut, warnings, places: mapPlaces, unplaced, center: places.center },
          warnings,
          agents,
        });
      }

      // JSON uretilemedi: eski duz metin yoluna dus.
      const text = await plainTextPlan(apiKey, trip, interests);
      return json({ trip_id: trip.id, plan: text, plan_json: null, warnings: [], agents: {} });
    } catch (error) {
      if (error instanceof GeminiError) {
        return json(
          {
            error: error.status === 429
              ? "Yapay zekâ kullanım kotasına ulaşıldı."
              : "Yapay zekâ servisine ulaşılamadı.",
          },
          error.status === 429 ? 429 : 502,
        );
      }
      console.error("Unexpected error:", error instanceof Error ? error.message : error);
      return json({ error: "İstek tamamlanamadı. Tekrar deneyin." }, 502);
    }
  }),
};
