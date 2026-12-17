// Mekan adlarini karsilastirmak icin ortak yardimcilar (Validator, Budget ve Geocoder kullanir).

import type { PlannedPlace, VerifiedPlace } from "./types.ts";

/** Kucuk harf, aksan/noktalama ve fazla bosluk temizlenmis karsilastirma anahtari. */
export function normalizeName(name: string): string {
  return name
    .toLocaleLowerCase("tr")
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .replace(/ı/g, "i")
    .replace(/[^a-z0-9 ]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

/** Planlanan mekani dogrulanmis listede arar: once tam, sonra birbirini iceren (en az 5 harf) eslesme. */
export function findVerified(planned: PlannedPlace, verified: VerifiedPlace[]): VerifiedPlace | null {
  const keys = [planned.local_name, planned.name].map(normalizeName).filter((k) => k.length >= 3);
  for (const key of keys) {
    const exact = verified.find((v) => normalizeName(v.name) === key);
    if (exact) return exact;
  }
  for (const key of keys) {
    if (key.length < 5) continue;
    const loose = verified.find((v) => {
      const n = normalizeName(v.name);
      return n.length >= 5 && (n.includes(key) || key.includes(n));
    });
    if (loose) return loose;
  }
  return null;
}
