// Geocoder Agent
//
// Gorev    : Planlanan mekanlarin GERCEK koordinatlarini bulup haritaya hazirlamak.
// Araclar  : (1) Places Agent'in dogrulanmis OSM listesi (kesin eslesme), (2) Photon geocoder (sehir kutusu
//            icinde arama; Supabase sunucusundan her zaman erisilemez, bu yuzden kisa sureli ve devre kesicili).
// Girdi    : PlannedPlace listesi, sehir merkezi, dogrulanmis mekanlar.
// Cikti    : GeocodeResult { places (koordinatli), unplaced (koordinatsiz; uygulama telefonda tekrar dener) }.
// Karar    : Koordinat yalnizca bir kaynaktan gelirse yazilir; bulunamazsa ASLA uydurulmaz. Photon art arda
//            iki kez basarisiz olursa Orchestrator'in zaman butcesini korumak icin aramayi birakir.
//            Sehir merkezinden cok uzak sonuclar (yanlis eslesme) reddedilir.

import type { Deps } from "./deps.ts";
import { traced } from "./deps.ts";
import { findVerified } from "./names.ts";
import type { GeocodeResult, LatLon, MapPlace, PlannedPlace, VerifiedPlace } from "./types.ts";

const MAX_PLACE_DISTANCE_KM = 15;
const MAX_PHOTON_LOOKUPS = 6;
const PHOTON_TIMEOUT_MS = 2_500;

export function distanceKm(a: LatLon, b: LatLon): number {
  const rad = Math.PI / 180;
  const dLat = (b.lat - a.lat) * rad;
  const dLon = (b.lon - a.lon) * rad;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * rad) * Math.cos(b.lat * rad) * Math.sin(dLon / 2) ** 2;
  return 6371 * 2 * Math.asin(Math.sqrt(h));
}

async function photon(deps: Deps, query: string, center: LatLon): Promise<LatLon | null> {
  const d = 0.3;
  const bbox = `${center.lon - d},${center.lat - d},${center.lon + d},${center.lat + d}`;
  const url = `https://photon.komoot.io/api/?limit=1&lat=${center.lat}&lon=${center.lon}&bbox=${bbox}&q=${encodeURIComponent(query)}`;
  const res = await deps.fetch(url, { headers: { "User-Agent": "Roamly-App/1.0" }, signal: AbortSignal.timeout(PHOTON_TIMEOUT_MS) });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const data = await res.json() as { features?: { geometry?: { coordinates?: number[] } }[] };
  const c = data.features?.[0]?.geometry?.coordinates;
  return c && Number.isFinite(c[0]) && Number.isFinite(c[1]) ? { lat: c[1], lon: c[0] } : null;
}

export async function geocoderAgent(
  deps: Deps,
  input: { planned: PlannedPlace[]; center: LatLon; verified: VerifiedPlace[]; maxPlaces: number },
): Promise<GeocodeResult> {
  return await traced(
    deps,
    "geocoder",
    "resolve_places",
    async () => {
      const places: MapPlace[] = [];
      const unplaced: PlannedPlace[] = [];
      const seen = new Set<string>();
      let tried = 0;
      let found = 0;
      let consecutiveFailures = 0;

      for (const item of input.planned.slice(0, input.maxPlaces)) {
        const key = item.name.toLowerCase();
        if (seen.has(key)) continue;
        seen.add(key);

        // 1) Dogrulanmis OSM kaydi: koordinat dogrudan kaynaktan.
        const hit = findVerified(item, input.verified);
        if (hit) {
          places.push({ name: item.name, category: item.category, lat: hit.lat, lon: hit.lon, day: item.day });
          continue;
        }

        // 2) Photon aramasi (devre kesicili ve sinirli).
        if (tried < MAX_PHOTON_LOOKUPS && consecutiveFailures < 2) {
          tried++;
          try {
            const pos = await photon(deps, item.local_name || item.name, input.center);
            if (pos && distanceKm(pos, input.center) <= MAX_PLACE_DISTANCE_KM) {
              places.push({ name: item.name, category: item.category, lat: pos.lat, lon: pos.lon, day: item.day });
              found++;
              consecutiveFailures = 0;
              continue;
            }
            consecutiveFailures = 0; // Sunucu cevap verdi, yalnizca eslesme yok.
          } catch {
            consecutiveFailures++;
          }
        }

        // 3) Bulunamadi: uydurma koordinat yok; uygulama telefonda tekrar deneyecek.
        unplaced.push(item);
      }
      return { places, unplaced, lookups: { tried, found } };
    },
    (r) => `${r.places.length} konumlandi, ${r.unplaced.length} konumsuz`,
  );
}
