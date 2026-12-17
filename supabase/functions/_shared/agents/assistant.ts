// Trip Assistant Agent  (Gemini kullanir)
//
// Gorev    : Kullanici mesajini anlamak; sohbet cevabi vermek ve istek plani degistirmeyi gerektiriyorsa bunu
//            yapilandirilmis bir "action"a cevirmek. Aksiyonu Orchestrator calistirir.
// Araclar  : Gemini (tek cagri: hem cevap hem aksiyon), Orchestrator (propose modu).
// Girdi    : sohbet gecmisi, seyahat baglami (plan, hava, butce), kayitli plan.
// Cikti    : { reply, action, proposal? }.  proposal = KAYDEDILMEMIS onerilen yeni plan.
// Karar    : Plan ASLA onaysiz degistirilmez: sunucu hicbir sey kaydetmez; uygulama onerinin yanina
//            "Uygula / Vazgec" koyar ve yalnizca kullanici onaylarsa kaydeder. Eksik bilgi (hangi gun?)
//            varsa aksiyon uretmez, soruyu cevapta sorar. Normal sohbette ek AI cagrisi yapilmaz.

import type { Deps } from "./deps.ts";
import { traced } from "./deps.ts";
import { OrchestratorError, orchestrate, renderText } from "./orchestrator.ts";
import { normalizeName } from "./names.ts";
import type { BudgetLevel, PlanRequest, SavedPlan, TripInfo, UserBudget } from "./types.ts";

export type ActionType = "none" | "reduce_budget" | "change_day" | "add_theme" | "replace_place" | "rain_alternative";

export type AssistantAction = {
  type: ActionType;
  day?: number;
  instruction?: string;
  place?: string;
  theme?: string;
};

export type ChatMsg = { role: "user" | "assistant"; text: string };

export type Proposal = {
  kind: ActionType;
  day: number | null;
  summary: string;
  plan: string;
  plan_json: Record<string, unknown>;
};

const ACTION_TYPES: ActionType[] = ["none", "reduce_budget", "change_day", "add_theme", "replace_place", "rain_alternative"];

export const ASSISTANT_SCHEMA = {
  type: "OBJECT",
  properties: {
    reply: { type: "STRING" },
    action: {
      type: "OBJECT",
      properties: {
        type: { type: "STRING", enum: ACTION_TYPES },
        day: { type: "INTEGER" },
        instruction: { type: "STRING" },
        place: { type: "STRING" },
        theme: { type: "STRING" },
      },
      required: ["type"],
    },
  },
  required: ["reply", "action"],
};

export const ACTION_RULES = `
Plan değiştirme isteği varsa "action" alanını doldur; sadece sohbet/soru ise action.type = "none" yap.
- "Bütçemi azalt", "daha ucuz olsun" -> reduce_budget (tüm plan).
- "Bugünkü / 3. günkü programı değiştir" -> change_day (day zorunlu; instruction'a isteği yaz).
- "Daha fazla doğa/tarih/yemek ekle" -> add_theme (theme: kısa konu, tüm plan).
- "Bu mekân yerine başka yer öner" -> replace_place (place: değiştirilecek mekân adı; biliniyorsa day).
- "Yağmurlu gün için alternatif" -> rain_alternative (day zorunlu).
Gün numarası belli değilse action.type = "none" yap ve reply içinde hangi günü istediğini sor.
ASLA planı değiştirdiğini söyleme: değişiklik bir ÖNERİ olarak hazırlanır ve kullanıcı onaylayınca uygulanır. reply içinde ne yapacağını kısaca anlat ve onaylayıp onaylamayacağını sor.`;

export function parseAssistantJson(text: string): { reply: string; action: AssistantAction } | null {
  try {
    const raw = JSON.parse(text.replace(/^```(?:json)?\s*/i, "").replace(/\s*```$/, "").trim());
    const reply = typeof raw?.reply === "string" ? raw.reply.trim() : "";
    if (!reply) return null;
    const a = raw.action ?? {};
    const type: ActionType = ACTION_TYPES.includes(a.type) ? a.type : "none";
    const action: AssistantAction = { type };
    if (Number.isInteger(a.day) && a.day >= 1) action.day = a.day;
    if (typeof a.instruction === "string" && a.instruction.trim()) action.instruction = a.instruction.trim().slice(0, 300);
    if (typeof a.place === "string" && a.place.trim()) action.place = a.place.trim().slice(0, 120);
    if (typeof a.theme === "string" && a.theme.trim()) action.theme = a.theme.trim().slice(0, 60);
    return { reply, action };
  } catch {
    return null;
  }
}

/** Sohbet + aksiyon: tek Gemini cagrisi. */
export async function assistantAgent(
  deps: Deps,
  input: { system: string; messages: ChatMsg[] },
): Promise<{ reply: string; action: AssistantAction } | null> {
  const contents = input.messages.map((m) => ({
    role: m.role === "assistant" ? "model" : "user",
    parts: [{ text: m.text }],
  }));
  return await traced(
    deps,
    "assistant",
    "reply_and_intent",
    async () => {
      const text = await deps.gemini.json("", ASSISTANT_SCHEMA, {
        system: input.system,
        contents,
        temperature: 0.7,
        maxTokens: 1400,
      });
      return parseAssistantJson(text);
    },
    (r) => (r ? `aksiyon=${r.action.type}` : "gecersiz yanit"),
  );
}

const THEMES: [RegExp, string][] = [
  [/doğa|dogа|park|yürüyüş|orman|manzara/i, "nature"],
  [/tarih|müze|antik|kale|anıt/i, "history"],
  [/yemek|restoran|lezzet|mutfak/i, "food"],
  [/sanat|galeri/i, "art"],
  [/plaj|deniz|sahil/i, "beach"],
  [/gece|bar|eğlence/i, "nightlife"],
  [/fotoğraf/i, "photography"],
  [/macera|adrenalin/i, "adventure"],
];

export function themeToInterest(theme: string): string | null {
  for (const [re, key] of THEMES) if (re.test(theme)) return key;
  return null;
}

/** Degistirilecek mekani iceren gunu kayitli planda bulur. */
export function findDayOfPlace(saved: SavedPlan, place: string): number | null {
  const key = normalizeName(place);
  if (!key) return null;
  for (const d of saved.days ?? []) {
    const text = normalizeName([...(d.morning ?? []), ...(d.afternoon ?? []), ...(d.evening ?? [])].join(" "));
    if (text.includes(key)) return d.day;
  }
  return null;
}

/** Aksiyonu Orchestrator istegine cevirir; gerekli bilgi eksikse null (Assistant zaten soruyu sormustur). */
export function actionToRequest(
  action: AssistantAction,
  ctx: { trip: TripInfo; interests: string[]; userBudgets: UserBudget[]; saved: SavedPlan | null },
): PlanRequest | null {
  const base = { mode: "propose" as const, trip: ctx.trip, interests: ctx.interests, userBudgets: ctx.userBudgets, saved: ctx.saved };
  const hasPlan = Array.isArray(ctx.saved?.days) && ctx.saved!.days!.length > 0;
  if (!hasPlan) return null;
  const dayOk = (d?: number) => d !== undefined && ctx.saved!.days!.some((x) => x.day === d);

  switch (action.type) {
    case "reduce_budget":
      return {
        ...base,
        instruction: action.instruction ?? "Bütçeyi azalt; ücretsiz ve uygun fiyatlı seçeneklere ağırlık ver.",
        overrides: { budgetLevel: "low" as BudgetLevel },
      };
    case "add_theme": {
      const interest = themeToInterest(action.theme ?? action.instruction ?? "");
      return {
        ...base,
        instruction: action.instruction ?? `Planda daha fazla ${action.theme ?? "yeni konu"} ağırlıklı aktivite olsun.`,
        overrides: { extraInterests: interest ? [interest] : [] },
      };
    }
    case "change_day":
      return dayOk(action.day) ? { ...base, day: action.day, instruction: action.instruction ?? "Bu günü değiştir." } : null;
    case "rain_alternative":
      return dayOk(action.day)
        ? { ...base, day: action.day, instruction: "Yağmurlu hava için kapalı mekân ağırlıklı alternatif gün (müze, galeri, kafe, kapalı çarşı)." }
        : null;
    case "replace_place": {
      const day = dayOk(action.day) ? action.day! : action.place ? findDayOfPlace(ctx.saved!, action.place) : null;
      if (!day) return null;
      return { ...base, day, instruction: `"${action.place ?? "Bu mekân"}" yerine başka bir yer öner.`, overrides: { avoidPlace: action.place } };
    }
    default:
      return null;
  }
}

function summaryFor(action: AssistantAction, day: number | null): string {
  switch (action.type) {
    case "reduce_budget": return "Tüm plan daha düşük bütçeye göre yeniden hazırlandı.";
    case "add_theme": return `Plan "${action.theme ?? "istediğin konu"}" ağırlığıyla yeniden hazırlandı.`;
    case "rain_alternative": return `${day}. gün için yağmurlu hava alternatifi hazırlandı.`;
    case "replace_place": return `${day}. günde "${action.place ?? "mekân"}" yerine yeni öneriler hazırlandı.`;
    default: return `${day}. gün yeniden düzenlendi.`;
  }
}

/** Orchestrator uzerinden onerilen yeni plani hazirlar. HICBIR SEY KAYDEDILMEZ. */
export async function proposeChange(
  deps: Deps,
  action: AssistantAction,
  ctx: { trip: TripInfo; interests: string[]; userBudgets: UserBudget[]; saved: SavedPlan | null },
): Promise<Proposal | null> {
  const req = actionToRequest(action, ctx);
  if (!req) return null;
  try {
    const result = await orchestrate(deps, req);
    if (!result.planJson) return null;
    return {
      kind: action.type,
      day: req.day ?? null,
      summary: summaryFor(action, req.day ?? null),
      plan: result.text,
      plan_json: result.planJson,
    };
  } catch (error) {
    if (error instanceof OrchestratorError) return null;
    throw error;
  }
}

export { renderText };
