// Roamly - get-trip-events
//
// Seyahatin sehrindeki ve tarihlerindeki konser/etkinlikleri Ticketmaster Discovery API'den getirir.
// Anahtar yalnizca Supabase Secrets'ta (TICKETMASTER_API_KEY) durur; uygulamaya hic gonderilmez.
// Gercek zamanli veri: uydurma etkinlik uretilmez; sonuc yoksa bos liste doner.
//
// Istek : { trip_id }
// Yanit : { trip_id, events: [{ id, name, category, date, time, venue, city, url, image, price_min,
//           price_max, currency, lat, lon }], total, source }

import { withSupabase } from "npm:@supabase/server@1";

const USER_AGENT = "Roamly-App/1.0";
const MAX_RANGE_DAYS = 30;
const RADIUS_KM = 40;
const PAGE_SIZE = 50;

type LatLon = { lat: number; lon: number };

type TmEvent = {
  id?: string;
  name?: string;
  url?: string;
  images?: { url: string; width?: number; ratio?: string }[];
  dates?: { start?: { localDate?: string; localTime?: string } };
  priceRanges?: { min?: number; max?: number; currency?: string }[];
  classifications?: { segment?: { name?: string }; genre?: { name?: string } }[];
  _embedded?: {
    venues?: {
      name?: string;
      city?: { name?: string };
      location?: { latitude?: string; longitude?: string };
    }[];
  };
};

function json(body: unknown, status = 200): Response {
  return Response.json(body, { status });
}

async function fetchJson(url: string, timeoutMs: number): Promise<unknown> {
  const res = await fetch(url, {
    headers: { "User-Agent": USER_AGENT },
    signal: AbortSignal.timeout(timeoutMs),
  });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return await res.json();
}

async function geocodeCity(city: string, country: string): Promise<LatLon | null> {
  const url = `https://geocoding-api.open-meteo.com/v1/search?count=5&language=tr&format=json&name=${
    encodeURIComponent(city)
  }`;
  const data = await fetchJson(url, 6_000) as {
    results?: { latitude: number; longitude: number; country?: string }[];
  };
  const results = data.results ?? [];
  const wanted = country.trim().toLowerCase();
  const hit = results.find((r) => (r.country ?? "").toLowerCase() === wanted) ?? results[0];
  return hit && Number.isFinite(hit.latitude) && Number.isFinite(hit.longitude)
    ? { lat: hit.latitude, lon: hit.longitude }
    : null;
}

// Ticketmaster UTC ISO ister: 2026-12-11T00:00:00Z (milisaniyesiz).
function startOfDay(date: string): string {
  return `${date}T00:00:00Z`;
}
function endOfDay(date: string): string {
  return `${date}T23:59:59Z`;
}

function limitRange(start: string, end: string): [string, string] {
  const s = Date.parse(`${start}T00:00:00Z`);
  const e = Date.parse(`${end}T00:00:00Z`);
  if (Number.isNaN(s) || Number.isNaN(e) || e < s) return [start, start];
  const maxEnd = s + (MAX_RANGE_DAYS - 1) * 86_400_000;
  return e > maxEnd ? [start, new Date(maxEnd).toISOString().slice(0, 10)] : [start, end];
}

function bestImage(images: TmEvent["images"]): string | null {
  const list = (images ?? []).filter((i) => i.url);
  if (list.length === 0) return null;
  // Liste kartina yetecek, cok buyuk olmayan 16:9 gorseli sec.
  const wide = list.filter((i) => i.ratio === "16_9").sort((a, b) => (a.width ?? 0) - (b.width ?? 0));
  const pick = wide.find((i) => (i.width ?? 0) >= 400) ?? wide[0] ?? list[0];
  return pick.url;
}

function mapEvent(e: TmEvent) {
  const venue = e._embedded?.venues?.[0];
  const price = e.priceRanges?.[0];
  const cls = e.classifications?.[0];
  const lat = Number(venue?.location?.latitude);
  const lon = Number(venue?.location?.longitude);
  return {
    id: e.id ?? "",
    name: (e.name ?? "").trim(),
    category: cls?.genre?.name && cls.genre.name !== "Undefined"
      ? cls.genre.name
      : (cls?.segment?.name ?? ""),
    date: e.dates?.start?.localDate ?? "",
    time: e.dates?.start?.localTime?.slice(0, 5) ?? null,
    venue: venue?.name ?? null,
    city: venue?.city?.name ?? null,
    url: e.url ?? null,
    image: bestImage(e.images),
    price_min: typeof price?.min === "number" ? price.min : null,
    price_max: typeof price?.max === "number" ? price.max : null,
    currency: price?.currency ?? null,
    lat: Number.isFinite(lat) ? lat : null,
    lon: Number.isFinite(lon) ? lon : null,
  };
}

export default {
  fetch: withSupabase({ auth: "user" }, async (req, ctx) => {
    if (req.method !== "POST") return json({ error: "Geçersiz istek." }, 405);

    const apiKey = Deno.env.get("TICKETMASTER_API_KEY");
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
      const center = await geocodeCity(trip.destination_city, trip.destination_country);
      if (!center) return json({ trip_id: trip.id, events: [], total: 0, source: "ticketmaster" });

      const [from, to] = limitRange(trip.start_date, trip.end_date);
      const params = new URLSearchParams({
        apikey: apiKey,
        latlong: `${center.lat},${center.lon}`,
        radius: String(RADIUS_KM),
        unit: "km",
        startDateTime: startOfDay(from),
        endDateTime: endOfDay(to),
        sort: "date,asc",
        size: String(PAGE_SIZE),
        locale: "*",
      });
      const res = await fetch(`https://app.ticketmaster.com/discovery/v2/events.json?${params}`, {
        headers: { "User-Agent": USER_AGENT },
        signal: AbortSignal.timeout(12_000),
      });
      if (res.status === 401 || res.status === 403) {
        console.error("Ticketmaster rejected the API key:", res.status);
        return json({ error: "Etkinlik servisi yapılandırılmamış." }, 503);
      }
      if (res.status === 429) return json({ error: "Etkinlik servisi kotası doldu." }, 429);
      if (!res.ok) {
        console.error("Ticketmaster HTTP status:", res.status);
        return json({ error: "Etkinlik servisine ulaşılamadı." }, 502);
      }
      const data = await res.json() as { _embedded?: { events?: TmEvent[] }; page?: { totalElements?: number } };
      const seen = new Set<string>();
      const events = (data._embedded?.events ?? [])
        .map(mapEvent)
        // Ayni etkinligin tekrarlarini ve eksik kayitlari ele.
        .filter((e) => e.name && e.date && !seen.has(`${e.name}|${e.date}|${e.venue}`) && seen.add(`${e.name}|${e.date}|${e.venue}`));

      return json({
        trip_id: trip.id,
        events,
        total: data.page?.totalElements ?? events.length,
        source: "ticketmaster",
      });
    } catch (error) {
      console.error("Events error:", error instanceof Error ? error.message : error);
      return json({ error: "Etkinlikler alınamadı. Tekrar deneyin." }, 502);
    }
  }),
};
