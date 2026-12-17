// Planner Agent  (Gemini kullanir)
//
// Gorev    : Kisisellestirilmis gun gun plani (sabah / ogleden sonra / aksam) uretmek ve diger ajanlardan
//            gelen yapilandirilmis geri bildirimlere gore duzeltmek.
// Araclar  : Gemini (JSON sema ile).
// Girdi    : sehir/tarih, ilgi alanlari, Places Agent'in dogrulanmis mekanlari, Budget Agent'in yonlendirmesi,
//            ve (varsa) Validator/Budget'tan gelen Feedback listesi.
// Cikti    : PlanJson (gunler + planda adi gecen mekanlar) ya da null.
// Karar    : Geri bildirimdeki "suggestion" alanlarini uygular; yalnizca sorunlu gunleri yeniden yazabilir.
//            Kota hatasi (429) disindaki Gemini hatalarinda null doner; Orchestrator ne yapacagina karar verir.

import type { Deps } from "./deps.ts";
import { GeminiError, traced } from "./deps.ts";
import type {
  BudgetPlan,
  Feedback,
  PlanDay,
  PlanJson,
  PlannedPlace,
  PlacesResult,
  TripInfo,
} from "./types.ts";

export const MAX_LOOKUPS = 16;
export const CATEGORIES = [
  "gezilecek yer",
  "müze",
  "park",
  "yemek",
  "tarihi yer",
  "plaj",
  "manzara",
  "gece hayatı",
  "sahne",
];

const PLACES_SCHEMA = {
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
};

export const PLAN_SCHEMA = {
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
    places: PLACES_SCHEMA,
  },
  required: ["overview", "days", "places"],
};

export const DAY_SCHEMA = {
  type: "OBJECT",
  properties: {
    title: { type: "STRING" },
    morning: { type: "ARRAY", items: { type: "STRING" } },
    afternoon: { type: "ARRAY", items: { type: "STRING" } },
    evening: { type: "ARRAY", items: { type: "STRING" } },
    notes: { type: "ARRAY", items: { type: "STRING" } },
    places: PLACES_SCHEMA,
  },
  required: ["title", "morning", "afternoon", "evening", "places"],
};

export type PlannerInput = {
  trip: TripInfo;
  interests: string[];
  places: PlacesResult;
  budget: BudgetPlan;
  dayCount: number;
  truncated: boolean;
};

function placeLines(places: PlacesResult): string {
  return places.places.length > 0
    ? places.places.map((p) => `- ${p.name} (${p.category})`).join("\n")
    : "(Mekan listesi alınamadı.)";
}

function feedbackBlock(feedback: Feedback[]): string {
  if (feedback.length === 0) return "";
  const lines = feedback.map((f) =>
    `- [${f.from}${f.day ? `, ${f.day}. gün` : ""}] ${f.message}${f.suggestion ? ` Öneri: ${f.suggestion}` : ""}`
  );
  return `\nDiğer ajanlardan gelen geri bildirimler (planı bunlara göre düzelt):\n${lines.join("\n")}\n`;
}

export function buildPlanPrompt(input: PlannerInput, feedback: Feedback[]): string {
  const { trip, interests, places, budget, dayCount, truncated } = input;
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
${placeLines(places)}

Kurallar:
- Tamamen Türkçe yaz.
- Tam olarak ${dayCount} gün üret; "day" alanı 1'den başlayıp artsın.
- Her gün için morning, afternoon ve evening listelerinin her birine en az bir madde yaz. Her bölümde en fazla 3 madde olsun.
- Mekan adı verirken yukarıdaki listeyi tercih et. Listede olmayan, gerçekten var olan ve iyi bilinen bir yer ekleyebilirsin; emin olmadığın yeri ekleme.
- Aynı mekanı farklı günlerde tekrar etme.
- Fiyat, açılış saati veya bilet ücreti yazma; rakamla para birimi kullanma.
- Konser ve festivalleri doğrulanmış etkinlik gibi gösterme; gerçek zamanlı veriye erişimin yok.
- Günleri coğrafi olarak mantıklı grupla (aynı gün birbirine yakın yerler).
- overview alanına 2-3 kısa genel not yaz.
- places alanına planda adını verdiğin belirli mekanları yaz (en fazla ${MAX_LOOKUPS}):
  - name: planda yazdığın Türkçe ad.
  - local_name: o yerin haritalarda geçen yerel adı (ör. İtalya'da "Fontana di Trevi").
  - category: şunlardan biri: ${CATEGORIES.join(", ")}.
  - day: o mekânın planlandığı gün numarası.
${feedbackBlock(feedback)}`;
}

export function buildDayPrompt(
  input: PlannerInput,
  dayNo: number,
  otherDays: { day: number; title: string; items: string[] }[],
  oldDay: PlanDay | null,
  instruction: string,
  feedback: Feedback[],
): string {
  const { trip, interests, places, budget } = input;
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

${oldDay ? `Bu günün eski hali (farklı bir gün kur):\n${[...oldDay.morning, ...oldDay.afternoon, ...oldDay.evening].map((i) => `- ${i}`).join("\n")}\n` : ""}
Kullanıcının isteği: ${instruction || "Bu günü beğenmedim, farklı yerlerle yeniden planla."}

Gerçek (OpenStreetMap) mekan listesi:
${placeLines(places)}

Kurallar:
- Tamamen Türkçe yaz.
- morning, afternoon ve evening listelerinin her birine en az bir kısa, uygulanabilir madde yaz (en fazla 3).
- Mekan adı verirken yukarıdaki listeyi tercih et; listede olmayan ama gerçekten var olan, iyi bilinen yerler de olabilir. Emin olmadığın yeri ekleme.
- Fiyat, açılış saati veya bilet ücreti yazma; rakamla para birimi kullanma.
- Gün içinde birbirine yakın yerleri grupla.
- title alanına günün kısa temasını yaz.
- places alanına bu günün planında adını verdiğin belirli mekanları yaz (en fazla 6): name (Türkçe ad), local_name (haritadaki yerel ad), category (${CATEGORIES.join(", ")}), day (${dayNo}).
${feedbackBlock(feedback)}`;
}

// ---------------------------------------------------------------- Ayristirma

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

export function parsePlanJson(text: string): PlanJson | null {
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

export function parseDayJson(text: string, dayNo: number): { day: PlanDay; planned: PlannedPlace[] } | null {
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
    return { day, planned: asPlannedPlaces(raw.places).map((p) => ({ ...p, day: dayNo })) };
  } catch {
    return null;
  }
}

// ---------------------------------------------------------------- Gorevler

/** Kota (429) disindaki hatalarda null doner. */
export async function generatePlan(deps: Deps, input: PlannerInput, feedback: Feedback[]): Promise<PlanJson | null> {
  try {
    return await traced(
      deps,
      "planner",
      feedback.length > 0 ? "revise_plan" : "generate_plan",
      async () => {
        const text = await deps.gemini.json(buildPlanPrompt(input, feedback), PLAN_SCHEMA, {
          temperature: 0.5,
          maxTokens: 6000,
        });
        return parsePlanJson(text);
      },
      (p) => (p ? `${p.days.length} gün, ${p.planned.length} mekan` : "gecersiz yanit"),
    );
  } catch (error) {
    if (error instanceof GeminiError && error.status === 429) throw error;
    return null;
  }
}

/** Tek gunu yeniden yazar (kullanici istegi ya da Validator/Budget geri bildirimi). */
export async function generateDay(
  deps: Deps,
  input: PlannerInput,
  dayNo: number,
  otherDays: { day: number; title: string; items: string[] }[],
  oldDay: PlanDay | null,
  instruction: string,
  feedback: Feedback[],
): Promise<{ day: PlanDay; planned: PlannedPlace[] } | null> {
  try {
    return await traced(
      deps,
      "planner",
      feedback.length > 0 ? "revise_day" : "generate_day",
      async () => {
        const text = await deps.gemini.json(
          buildDayPrompt(input, dayNo, otherDays, oldDay, instruction, feedback),
          DAY_SCHEMA,
          { temperature: 0.7, maxTokens: 3000 },
        );
        return parseDayJson(text, dayNo);
      },
      (d) => (d ? `${dayNo}. gün yazildi` : "gecersiz yanit"),
    );
  } catch (error) {
    if (error instanceof GeminiError && error.status === 429) throw error;
    return null;
  }
}

/** Yedek: JSON uretilemezse duz metin plan (dogrulama yapilamaz). */
export async function plainTextPlan(deps: Deps, trip: TripInfo, interests: string[]): Promise<string> {
  const prompt = `Sen Roamly uygulamasının Türkçe seyahat asistanısın.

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
- Kesin olmayan fiyat, açılış saati veya etkinlik tarihi uydurma.
- Konser ve festivalleri doğrulanmış etkinlik gibi gösterme.`;
  return await traced(deps, "planner", "plain_text_fallback", async () => {
    const text = await deps.gemini.json(prompt, { type: "OBJECT", properties: { plan: { type: "STRING" } }, required: ["plan"] }, {
      temperature: 0.5,
      maxTokens: 4000,
    });
    try {
      const parsed = JSON.parse(stripFences(text));
      if (typeof parsed.plan === "string" && parsed.plan.trim()) return parsed.plan.trim() as string;
    } catch {
      // Duz metin geldiyse oldugu gibi kullan.
    }
    return text;
  });
}
