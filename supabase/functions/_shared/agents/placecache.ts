// Sehir basina mekan onbellegi (public.place_cache). Yalnizca service_role ile okunur/yazilir.
// Tablo yoksa ya da hata olursa hicbir sey bozulmaz: onbellek yokmus gibi davranilir.
import type { LatLon, VerifiedPlace } from "./types.ts";

export const CACHE_MIN_PLACES = 8;
export const CACHE_MAX_AGE_MS = 30 * 24 * 3600 * 1000;

export function cacheKey(city: string, country: string): string {
  const n = (s: string) => s.normalize("NFC").trim().toLowerCase().replace(/\s+/g, " ");
  return `${n(city)}|${n(country)}`;
}

// deno-lint-ignore no-explicit-any
export async function loadPlaceCache(admin: any, city: string, country: string, now = Date.now()): Promise<{ center: LatLon; places: VerifiedPlace[] } | null> {
  try {
    const { data, error } = await admin.from("place_cache").select("center, places, fetched_at").eq("city_key", cacheKey(city, country)).maybeSingle();
    if (error || !data) return null;
    const age = now - new Date(data.fetched_at).getTime();
    const places = data.places as VerifiedPlace[];
    if (!Array.isArray(places) || places.length < CACHE_MIN_PLACES || !(age >= 0 && age < CACHE_MAX_AGE_MS)) return null;
    const c = data.center as LatLon;
    if (typeof c?.lat !== "number" || typeof c?.lon !== "number") return null;
    return { center: c, places };
  } catch {
    return null;
  }
}

// deno-lint-ignore no-explicit-any
export async function savePlaceCache(admin: any, city: string, country: string, center: LatLon | null, places: VerifiedPlace[], source: string): Promise<void> {
  try {
    if (!center || places.length < CACHE_MIN_PLACES) return;
    if (source !== "openstreetmap" && source !== "wikipedia" && source !== "client") return;
    await admin.from("place_cache").upsert({
      city_key: cacheKey(city, country),
      center,
      places: places.slice(0, 120),
      source,
      fetched_at: new Date().toISOString(),
    });
  } catch {
    // onbellek yazilamazsa plan yine de basarili olur
  }
}
