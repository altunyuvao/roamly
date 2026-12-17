// Budget Agent
//
// Gorev    : Seyahat butcesini analiz etmek, planlanan aktiviteleri butceye gore degerlendirmek ve gerekirse
//            Planner'a ALTERNATIF onermek. Fiyat uydurmaz: yalnizca OSM "fee" etiketine ve mekan turune bakar.
// Araclar  : Kural motoru (Gemini kullanmaz; gereksiz AI cagrisi yok), Places Agent'in dogrulanmis listesi.
// Girdi    : butce tercihi (low/medium/high), kullanicinin kategori butceleri ve harcamalari, plan, mekanlar.
// Cikti    : BudgetPlan (planlamadan once yonlendirme) ve BudgetReview (plandan sonra degerlendirme).
// Karar    : Kullanici bir kategoride butceyi zaten astiysa seviyeyi dusurur; bir gunde ucretli aktivite
//            siniri asilirsa Planner'a ucretsiz alternatiflerle birlikte yapilandirilmis geri bildirim gonderir.

import { findVerified } from "./names.ts";
import type {
  BudgetLevel,
  BudgetPlan,
  BudgetReview,
  Feedback,
  PlanJson,
  UserBudget,
  VerifiedPlace,
} from "./types.ts";

const MAX_PAID: Record<BudgetLevel, number> = { low: 1, medium: 2, high: 3 };

const BASE_GUIDANCE: Record<BudgetLevel, string[]> = {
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

const LABELS: Record<string, string> = {
  food: "yemek-içmek",
  transport: "şehir içi ulaşım",
  stay: "konaklama",
  activity: "aktiviteler ve giriş ücretleri",
  shopping: "alışveriş",
  other: "diğer harcamalar",
};

function levelOf(preference: string): BudgetLevel {
  const v = (preference ?? "").toLowerCase();
  return v === "low" ? "low" : v === "high" ? "high" : "medium";
}

const ORDER: BudgetLevel[] = ["low", "medium", "high"];

/** Planlamadan once: butce seviyesi ve Planner'a gidecek yonlendirmeler. */
export function budgetAgent(
  preference: string,
  userBudgets: UserBudget[],
  dayCount: number,
  overrideLevel?: BudgetLevel,
): BudgetPlan {
  let level = overrideLevel ?? levelOf(preference);
  let downgraded = false;
  const extra: string[] = [];

  for (const b of userBudgets) {
    const label = LABELS[b.category] ?? b.category;
    const perDay = Math.round(b.amount / Math.max(dayCount, 1));
    extra.push(
      `Kullanıcının ${dayCount} günlük gezi için ${label} bütçesi toplam ${b.amount} ${b.currency} ` +
        `(günlük yaklaşık ${perDay} ${b.currency}). Önerdiğin yerleri bu bütçeye sığacak fiyat seviyesinden seç. ` +
        `Plan maddelerine rakam veya para birimi yazma.`,
    );
    // Eglence/yemek butcesi zaten asildiysa ucretli aktiviteleri azalt.
    if ((b.category === "activity" || b.category === "food") && b.spent > b.amount && level !== "low") {
      level = ORDER[Math.max(0, ORDER.indexOf(level) - 1)];
      downgraded = true;
      extra.push(`${label} bütçesi zaten aşıldı; daha ucuz ve ücretsiz seçeneklere ağırlık ver.`);
    }
  }
  return { level, guidance: [...BASE_GUIDANCE[level], ...extra], maxPaidPerDay: MAX_PAID[level], downgraded };
}

function isPaid(category: string, verified: VerifiedPlace | null): boolean {
  if (verified?.fee === "yes") return true;
  if (verified?.fee === "no") return false;
  // Bilinmiyorsa tur uzerinden: muze ve sahne genelde ucretli, acik hava mekanlari ucretsiz.
  return category === "müze" || category === "sahne";
}

/** Plandan sonra: gunluk ucretli aktivite sayisini sayar, asimda alternatif ister. */
export function reviewBudget(plan: PlanJson, verified: VerifiedPlace[], budget: BudgetPlan): BudgetReview {
  const perDay: BudgetReview["perDay"] = [];
  const feedback: Feedback[] = [];
  const used = new Set(plan.planned.map((p) => p.name.toLowerCase()));

  const freeAlternatives = verified.filter((v) =>
    v.fee !== "yes" && ["park", "manzara", "tarihi yer", "gezilecek yer", "plaj"].includes(v.category) &&
    !used.has(v.name.toLowerCase())
  );
  const alternatives = freeAlternatives.slice(0, 5);

  for (const day of plan.days) {
    const items = plan.planned.filter((p) => p.day === day.day && p.category !== "yemek" && p.category !== "gece hayatı");
    let paid = 0;
    for (const item of items) {
      if (isPaid(item.category, findVerified(item, verified))) paid++;
    }
    perDay.push({ day: day.day, paid, free: items.length - paid });
    if (paid > budget.maxPaidPerDay) {
      const names = alternatives.slice(0, 3).map((a) => a.name);
      feedback.push({
        from: "budget",
        to: "planner",
        severity: "error",
        code: "budget_too_many_paid",
        day: day.day,
        message: `${day.day}. günde ${paid} ücretli aktivite var; bütçe seviyesi (${budget.level}) için en fazla ${budget.maxPaidPerDay}.`,
        suggestion: names.length > 0
          ? `Ücretli aktivitelerden birini şu ücretsiz/uygun alternatiflerle değiştir: ${names.join(", ")}.`
          : "Ücretli aktivitelerden birini ücretsiz bir açık hava aktivitesiyle değiştir.",
      });
    }
  }
  return { ok: feedback.length === 0, perDay, feedback, alternatives };
}
