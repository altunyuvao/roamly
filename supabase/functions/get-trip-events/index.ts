// Roamly - get-trip-events
//
// Seyahatin sehrindeki ve tarihlerindeki konser/etkinlikleri Gemini + Google Search (grounding) ile bulur.
// Ticketmaster kisisel e-postayla anahtar vermedigi icin bu yol secildi; ek anahtar gerekmez
// (GEMINI_API_KEY zaten Supabase Secrets'ta).
//
// Bu veri dogrulanmis degildir: model internet aramasindan ozetler. Bu yuzden
//  - tarihi seyahat araligi disinda olan kayitlar atilir,
//  - baglanti yalnizca arama kaynaklarinin alan adiyla eslesirse tutulur (uydurma link yok),
//  - uygulama ekraninda "dogrulanmadi" uyarisi gosterilir.
//
// Istek : { trip_id }
// Yanit : { trip_id, events: [{ id, name, category, date, time, venue, city, url, price_min,
//           price_max, currency }], total, source }

import { withSupabase } from "npm:@supabase/server@1";

// Arama (grounding) kotasi modele gore ayri sayilir; biri dolarsa siradakini deneriz.
const GEMINI_MODELS = ["gemini-3.1-flash-lite", "gemini-2.5-flash", "gemini-3-flash"];
const geminiUrl = (model: string) =>
  `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`;
const MAX_RANGE_DAYS = 30;
const MAX_EVENTS = 20;

type RawEvent = Record<string, unknown>;

type GroundingChunk = { web?: { uri?: string; title?: string } };

function json(body: unknown, status = 200): Response {
  return Response.json(body, { status });
}

class GeminiError extends Error {
  status: number;
  constructor(status: number) {
    super(`Gemini HTTP ${status}`);
    this.status = status;
  }
}

function limitRange(start: string, end: string): [string, string] {
  const s = Date.parse(`${start}T00:00:00Z`);
  const e = Date.parse(`${end}T00:00:00Z`);
  if (Number.isNaN(s) || Number.isNaN(e) || e < s) return [start, start];
  const maxEnd = s + (MAX_RANGE_DAYS - 1) * 86_400_000;
  return e > maxEnd ? [start, new Date(maxEnd).toISOString().slice(0, 10)] : [start, end];
}

function buildPrompt(city: string, country: string, from: string, to: string): string {
  return `
Google aramasını kullanarak ${city}, ${country} şehrinde ${from} ile ${to} tarihleri arasında (bu günler dahil)
gerçekleşecek konser, festival, spor müsabakası ve sahne gösterilerini bul.

Kurallar:
- Yalnızca aramada gerçekten bulduğun, tarihi bu aralığa düşen etkinlikleri yaz. Emin olmadığını yazma.
- Hiçbir bilgiyi uydurma. Bulamadığın alanı null bırak.
- En fazla ${MAX_EVENTS} etkinlik; tarihe göre sıralı.
- Yanıt olarak YALNIZCA bir JSON dizisi ver, başka metin ve açıklama yazma.
- Her öğenin alanları:
  {"name": string, "category": string (ör. "Rock", "Klasik müzik", "Futbol"), "date": "YYYY-MM-DD",
   "time": "HH:mm" veya null, "venue": string veya null, "url": etkinliğin veya bilet satış sayfasının adresi veya null}
- Fiyat yazma.
`;
}

// Hesapta gercekten var olan "flash" modellerini Google'dan sor (adlari tahmin etmeyelim).
let discovered: string[] | null = null;
async function discoverModels(apiKey: string): Promise<string[]> {
  if (discovered) return discovered;
  try {
    const res = await fetch("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200", {
      headers: { "x-goog-api-key": apiKey },
      signal: AbortSignal.timeout(8_000),
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const data = await res.json() as {
      models?: { name?: string; supportedGenerationMethods?: string[] }[];
    };
    const names = (data.models ?? [])
      .filter((m) => m.supportedGenerationMethods?.includes("generateContent"))
      .map((m) => (m.name ?? "").replace(/^models\//, ""))
      .filter((n) => /^gemini-[\d.]+-flash/.test(n) && !/(image|tts|live|audio|embedding|robotics|computer)/.test(n))
      .sort()
      .reverse(); // Yeni surumler once.
    console.log("Discovered Gemini models:", names.join(", "));
    discovered = names;
  } catch (error) {
    console.error("Model discovery failed:", error instanceof Error ? error.message : error);
    discovered = [];
  }
  return discovered;
}

// Kota (429) veya model bulunamadi/desteklenmiyor (404/400) durumunda siradaki modele gec.
async function callGemini(apiKey: string, prompt: string): Promise<{ text: string; chunks: GroundingChunk[] }> {
  let lastError: GeminiError | null = null;
  const found = await discoverModels(apiKey);
  const candidates = [...new Set([GEMINI_MODELS[0], ...found, ...GEMINI_MODELS.slice(1)])].slice(0, 6);
  for (const model of candidates) {
    try {
      return await callGeminiModel(apiKey, prompt, model);
    } catch (error) {
      if (error instanceof GeminiError && [429, 404, 400].includes(error.status)) {
        lastError = error;
        continue;
      }
      throw error;
    }
  }
  throw lastError ?? new GeminiError(502);
}

async function callGeminiModel(
  apiKey: string,
  prompt: string,
  model: string,
): Promise<{ text: string; chunks: GroundingChunk[] }> {
  const res = await fetch(geminiUrl(model), {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-goog-api-key": apiKey },
    body: JSON.stringify({
      contents: [{ parts: [{ text: prompt }] }],
      tools: [{ google_search: {} }],
      generationConfig: { temperature: 0.2, maxOutputTokens: 4000 },
    }),
    signal: AbortSignal.timeout(60_000),
  });
  if (!res.ok) {
    console.error("Gemini HTTP status:", res.status, "model:", model);
    throw new GeminiError(res.status);
  }
  const result = await res.json();
  const candidate = result.candidates?.[0];
  const text = (candidate?.content?.parts ?? [])
    .map((p: { text?: string }) => p.text ?? "")
    .join("\n")
    .trim();
  const chunks: GroundingChunk[] = candidate?.groundingMetadata?.groundingChunks ?? [];
  return { text, chunks };
}

function parseEvents(text: string): RawEvent[] {
  const cleaned = text.replace(/```(?:json)?/gi, "").trim();
  const start = cleaned.indexOf("[");
  const end = cleaned.lastIndexOf("]");
  if (start < 0 || end <= start) return [];
  try {
    const data = JSON.parse(cleaned.slice(start, end + 1));
    return Array.isArray(data) ? data : [];
  } catch {
    return [];
  }
}

const str = (v: unknown): string | null => (typeof v === "string" && v.trim() ? v.trim() : null);

function hostOf(url: string): string | null {
  try {
    return new URL(url).hostname.replace(/^www\./, "").toLowerCase();
  } catch {
    return null;
  }
}

// Grounding kaynaklarinin basliklari alan adidir (ör. "songkick.com"). Baglanti bunlarla eslesmeli.
function allowedHosts(chunks: GroundingChunk[]): string[] {
  return chunks
    .map((c) => (c.web?.title ?? "").replace(/^www\./, "").toLowerCase().trim())
    .filter((t) => t.includes("."));
}

function trustedUrl(raw: unknown, hosts: string[]): string | null {
  const url = str(raw);
  if (!url || !/^https?:\/\//i.test(url)) return null;
  const host = hostOf(url);
  if (!host) return null;
  return hosts.some((h) => host === h || host.endsWith(`.${h}`)) ? url : null;
}

function cleanEvents(raw: RawEvent[], chunks: GroundingChunk[], from: string, to: string, city: string) {
  const hosts = allowedHosts(chunks);
  const seen = new Set<string>();
  const events = [];
  for (const e of raw) {
    const name = str(e.name);
    const date = str(e.date);
    if (!name || !date || !/^\d{4}-\d{2}-\d{2}$/.test(date)) continue;
    if (date < from || date > to) continue; // Aralik disi: uydurma ya da yanlis.
    const time = str(e.time);
    const venue = str(e.venue);
    const key = `${name.toLowerCase()}|${date}|${(venue ?? "").toLowerCase()}`;
    if (seen.has(key)) continue;
    seen.add(key);
    events.push({
      id: `${date}-${events.length}`,
      name,
      category: str(e.category) ?? "",
      date,
      time: time && /^\d{2}:\d{2}$/.test(time) ? time : null,
      venue,
      city,
      url: trustedUrl(e.url, hosts),
      price_min: null,
      price_max: null,
      currency: null,
    });
  }
  events.sort((a, b) => a.date.localeCompare(b.date) || (a.time ?? "").localeCompare(b.time ?? ""));
  return events.slice(0, MAX_EVENTS);
}

export default {
  fetch: withSupabase({ auth: "user" }, async (req, ctx) => {
    if (req.method !== "POST") return json({ error: "Geçersiz istek." }, 405);

    const apiKey = Deno.env.get("GEMINI_API_KEY");
    if (!apiKey) return json({ error: "Etkinlik servisi yapılandırılmamış." }, 503);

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

    // Kullanici yalnizca kendi seyahatine erisebilir (RLS).
    const { data: trip, error: tripError } = await ctx.supabase
      .from("trips")
      .select("id, destination_city, destination_country, start_date, end_date")
      .eq("id", tripId)
      .single();
    if (tripError || !trip) return json({ error: "Seyahat bulunamadı." }, 404);

    try {
      const [from, to] = limitRange(trip.start_date, trip.end_date);
      const { text, chunks } = await callGemini(
        apiKey,
        buildPrompt(trip.destination_city, trip.destination_country, from, to),
      );
      const events = cleanEvents(parseEvents(text), chunks, from, to, trip.destination_city);
      return json({ trip_id: trip.id, events, total: events.length, source: "gemini-search" });
    } catch (error) {
      if (error instanceof GeminiError) {
        return json(
          {
            error: error.status === 429
              ? "Etkinlik servisi kotası doldu."
              : "Etkinlik servisine ulaşılamadı.",
          },
          error.status === 429 ? 429 : 502,
        );
      }
      console.error("Events error:", error instanceof Error ? error.message : error);
      return json({ error: "Etkinlikler alınamadı. Tekrar deneyin." }, 502);
    }
  }),
};
