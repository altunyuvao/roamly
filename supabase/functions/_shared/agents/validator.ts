// Validator Agent
//
// Gorev    : Plani denetlemek: tarih uyumu, eksik gunler, bos bolumler, asiri yogunluk / zaman cakismasi,
//            tekrar eden mekanlar, uydurma fiyat ve dogrulanamayan bilgiler.
// Araclar  : Kural motoru (Gemini kullanmaz; hizli ve her seferinde ayni sonucu verir).
// Girdi    : PlanJson, beklenen gun sayisi (seyahat tarihlerinden), Places Agent'in dogrulanmis mekanlari.
// Cikti    : Validation { issues (Planner'a gidecek hatalar), warnings (kullaniciya uyarilar), unverified }.
// Karar    : Hatalari yapilandirilmis Feedback olarak Planner'a gonderir; uyarilar plani engellemez.
//            Duzeltilen plan icin ayni fonksiyon tekrar cagrilarak yeniden denetlenir.

import { findVerified, normalizeName } from "./names.ts";
import type { Feedback, PlanJson, Validation, VerifiedPlace } from "./types.ts";

const PRICE_PATTERN = /(\d\s?(€|\$|₺|£)|(€|\$|₺|£)\s?\d|\d+\s?(eur|euro|usd|dolar|tl|lira)\b)/i;
const EVENT_PATTERN = /\b(konser|festival|maç|gösteri)\b/i;
const MAX_ITEMS_PER_PART = 3;
const MAX_ITEMS_PER_DAY = 8;
const REPEAT_ALLOWED = new Set(["yemek", "gece hayatı"]);

function issue(code: string, message: string, day?: number): Feedback {
  return { from: "validator", to: "planner", severity: "error", code, message, day };
}

function warn(code: string, message: string, day?: number): Feedback {
  return { from: "validator", to: "planner", severity: "warning", code, message, day };
}

export function validatorAgent(plan: PlanJson, expectedDays: number, verified: VerifiedPlace[]): Validation {
  const issues: Feedback[] = [];
  const warnings: Feedback[] = [];

  if (plan.days.length !== expectedDays) {
    issues.push(issue("day_count", `Seyahat tarihlerine göre ${expectedDays} gün gerekiyor ama ${plan.days.length} gün üretildi.`));
  }

  let priced = false;
  let eventMention = false;
  for (const day of plan.days) {
    const parts: [string, string[]][] = [
      ["sabah", day.morning],
      ["öğleden sonra", day.afternoon],
      ["akşam", day.evening],
    ];
    let total = 0;
    for (const [label, items] of parts) {
      if (items.length === 0) issues.push(issue("empty_part", `${day.day}. gün ${label} bölümü boş.`, day.day));
      if (items.length > MAX_ITEMS_PER_PART) {
        issues.push(
          issue("too_dense", `${day.day}. gün ${label} bölümünde ${items.length} madde var; zaman yetmez, en fazla ${MAX_ITEMS_PER_PART} olsun.`, day.day),
        );
      }
      total += items.length;
      for (const item of items) {
        if (PRICE_PATTERN.test(item)) priced = true;
        if (EVENT_PATTERN.test(item)) eventMention = true;
      }
    }
    if (total > MAX_ITEMS_PER_DAY) {
      issues.push(issue("day_overloaded", `${day.day}. gün çok yoğun (${total} madde); programı sadeleştir.`, day.day));
    }
  }
  if (priced) issues.push(issue("price_in_plan", "Planda kesin fiyat var; doğrulanmamış fiyat yazma."));
  if (eventMention) {
    warnings.push(warn("event_unverified", "Planda konser/festival geçiyor; etkinlik verisi doğrulanamıyor, gitmeden önce kontrol et."));
  }

  // Ayni mekan birden fazla gunde (ya da ayni gun iki kez) planlanmis mi?
  const firstSeen = new Map<string, number>();
  for (const p of plan.planned) {
    if (REPEAT_ALLOWED.has(p.category) || p.day === null) continue;
    const key = normalizeName(p.local_name || p.name);
    if (!key) continue;
    const seenDay = firstSeen.get(key);
    if (seenDay === undefined) firstSeen.set(key, p.day);
    else issues.push(issue("duplicate_place", `"${p.name}" hem ${seenDay}. günde hem ${p.day}. günde var; tekrar etme.`, p.day));
  }

  // Planin gun numaralari gecerli mi?
  for (const p of plan.planned) {
    if (p.day !== null && (p.day < 1 || p.day > plan.days.length)) {
      warnings.push(warn("place_day_out_of_range", `"${p.name}" planda olmayan bir güne (${p.day}) bağlanmış.`));
    }
  }

  // Gercek kaynakla dogrulanamayan mekanlar.
  const unverified: string[] = [];
  if (verified.length === 0) {
    if (plan.planned.length > 0) {
      warnings.push(warn("no_reference_list", "Harita verisi alınamadığı için öneriler doğrulanamadı; gitmeden önce kontrol et."));
      for (const p of plan.planned) unverified.push(p.name);
    }
  } else {
    for (const p of plan.planned) if (!findVerified(p, verified)) unverified.push(p.name);
    if (unverified.length > 0) {
      warnings.push(warn("unverified_places", `${unverified.length} öneri harita verisinde doğrulanamadı; gitmeden önce kontrol et.`));
    }
  }

  return { issues, warnings, unverified };
}
