// Roamly - trip-assistant
//
// Seyahat asistani sohbeti. Istek: { messages: [{ role: "user" | "assistant", text }], trip_id? }
// trip_id verilmezse kullanicinin yaklasan (yoksa en son) seyahati secilir. Asistan seyahat bilgisini ve
// kayitli plani bilir; hava durumu Open-Meteo'dan gelir. Yanit: { reply, trip_id | null }
//
// Asistan fiyat, acilis saati veya etkinlik uydurmaz; kesin bilmedigi seyi soyler.
//
// Multi-agent entegrasyonu: kullanici plani degistirmek isterse (butceyi azalt, bu gunu degistir, daha fazla
// doga ekle, su mekan yerine baska yer, yagmur alternatifi) Assistant Agent bunu bir "action"a cevirir ve
// Orchestrator ilgili ajanlari calistirir. Sonuc { proposal } olarak doner ve HICBIR SEY KAYDEDILMEZ;
// uygulama kullanici onaylarsa kaydeder. Yanit: { reply, trip_id | null, proposal? }

import { withSupabase } from "npm:@supabase/server@1";
import { ACTION_RULES, assistantAgent, proposeChange } from "../_shared/agents/assistant.ts";
import { GeminiError } from "../_shared/agents/deps.ts";
import { QUOTA_MESSAGE, withinQuota } from "../_shared/agents/quota.ts";
import { createDeps, loadUserBudgets } from "../_shared/agents/runtime.ts";
import type { SavedPlan, TripInfo } from "../_shared/agents/types.ts";

const MAX_MESSAGES = 16;
const MAX_TEXT = 1500;

function json(body: unknown, status = 200): Response {
  return Response.json(body, { status });
}

type Msg = { role: "user" | "assistant"; text: string };

type Trip = {
  id: string;
  destination_city: string;
  destination_country: string;
  start_date: string;
  end_date: string;
  budget_preference: string;
  notes: string | null;
};

type PlanDay = { day: number; title?: string; morning?: string[]; afternoon?: string[]; evening?: string[] };

function cleanMessages(value: unknown): Msg[] {
  if (!Array.isArray(value)) return [];
  const out: Msg[] = [];
  for (const m of value as Record<string, unknown>[]) {
    const role = m?.role === "assistant" ? "assistant" : m?.role === "user" ? "user" : null;
    const text = typeof m?.text === "string" ? m.text.trim().slice(0, MAX_TEXT) : "";
    if (role && text) out.push({ role, text });
  }
  return out.slice(-MAX_MESSAGES);
}

async function weatherSummary(city: string, start: string, end: string): Promise<string> {
  try {
    const g = await fetch(
      `https://geocoding-api.open-meteo.com/v1/search?count=1&language=tr&format=json&name=${encodeURIComponent(city)}`,
      { signal: AbortSignal.timeout(6000) },
    ).then((r) => r.json());
    const hit = g?.results?.[0];
    if (!hit) return "";
    const today = new Date().toISOString().slice(0, 10);
    const maxForecast = new Date(Date.now() + 15 * 86_400_000).toISOString().slice(0, 10);
    if (end < today || start > maxForecast) return "";
    const s = start < today ? today : start;
    const e = end > maxForecast ? maxForecast : end;
    const w = await fetch(
      `https://api.open-meteo.com/v1/forecast?latitude=${hit.latitude}&longitude=${hit.longitude}` +
        `&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&start_date=${s}&end_date=${e}`,
      { signal: AbortSignal.timeout(6000) },
    ).then((r) => r.json());
    const d = w?.daily;
    if (!d?.time) return "";
    return d.time
      .map((t: string, i: number) =>
        `${t}: ${Math.round(d.temperature_2m_min[i])}–${Math.round(d.temperature_2m_max[i])}°C, yağış ihtimali %${d.precipitation_probability_max[i]}`
      )
      .join("\n");
  } catch {
    return "";
  }
}

function planSummary(days: PlanDay[]): string {
  return days
    .map((d) =>
      `Gün ${d.day}${d.title ? ` (${d.title})` : ""}: sabah: ${(d.morning ?? []).join("; ")} | öğleden sonra: ${
        (d.afternoon ?? []).join("; ")
      } | akşam: ${(d.evening ?? []).join("; ")}`
    )
    .join("\n");
}

// Kullanici basina gunluk asistan mesaji hakki.
const ASSISTANT_DAILY_LIMIT = 60;

export default {
  fetch: withSupabase({ auth: "user" }, async (req, ctx) => {
    if (req.method !== "POST") return json({ error: "Geçersiz istek." }, 405);
    const apiKey = Deno.env.get("GEMINI_API_KEY");
    if (!apiKey) return json({ error: "Yapay zekâ servisi yapılandırılmamış." }, 503);

    let body;
    try {
      body = await req.json();
    } catch {
      return json({ error: "Geçersiz veri." }, 400);
    }

    if (!(await withinQuota(ctx.supabase, "assistant", ASSISTANT_DAILY_LIMIT))) return json({ error: QUOTA_MESSAGE }, 429);

    const messages = cleanMessages(body?.messages);
    if (messages.length === 0 || messages[messages.length - 1].role !== "user") {
      return json({ error: "Mesaj boş." }, 400);
    }

    // Seyahati sec: verilen id, yoksa yaklasan, yoksa en son.
    let trip: Trip | null = null;
    const tripId = body?.trip_id;
    const cols = "id, destination_city, destination_country, start_date, end_date, budget_preference, notes";
    if (typeof tripId === "string" && /^[0-9a-f-]{36}$/i.test(tripId)) {
      const { data } = await ctx.supabase.from("trips").select(cols).eq("id", tripId).maybeSingle();
      trip = data as Trip | null;
    } else {
      const today = new Date().toISOString().slice(0, 10);
      const { data: upcoming } = await ctx.supabase.from("trips").select(cols).gte("end_date", today)
        .order("start_date", { ascending: true }).limit(1);
      trip = (upcoming?.[0] as Trip | undefined) ?? null;
      if (!trip) {
        const { data: latest } = await ctx.supabase.from("trips").select(cols)
          .order("start_date", { ascending: false }).limit(1);
        trip = (latest?.[0] as Trip | undefined) ?? null;
      }
    }

    let saved: SavedPlan | null = null;
    let context = "Kullanıcının henüz kayıtlı bir seyahati yok; genel seyahat soruları yanıtla.";
    if (trip) {
      const { data: planRow } = await ctx.supabase.from("trip_plans").select("plan_json").eq("trip_id", trip.id)
        .maybeSingle();
      saved = (planRow?.plan_json ?? null) as SavedPlan | null;
      const days = (planRow?.plan_json?.days ?? []) as PlanDay[];
      const { data: bRows } = await ctx.supabase.from("trip_budgets").select("category, currency, amount").eq("trip_id", trip.id);
      const { data: eRows } = await ctx.supabase.from("trip_expenses").select("category, currency, amount").eq("trip_id", trip.id);
      const budgetText = ((bRows ?? []) as { category: string; currency: string; amount: number }[]).map((b) => {
        const spent = ((eRows ?? []) as { category: string; currency: string; amount: number }[])
          .filter((e) => e.category === b.category && e.currency === b.currency)
          .reduce((sum, e) => sum + Number(e.amount), 0);
        return `${b.category}: bütçe ${b.amount} ${b.currency}, şimdiye kadar harcanan ${spent} ${b.currency}`;
      }).join("\n");
      const weather = await weatherSummary(trip.destination_city, trip.start_date, trip.end_date);
      context = `Kullanıcının seyahati:
Şehir: ${trip.destination_city}, ${trip.destination_country}
Tarih: ${trip.start_date} – ${trip.end_date}
Bütçe tercihi: ${trip.budget_preference}
Notlar: ${trip.notes ?? "Yok"}

Kayıtlı gezi planı:
${days.length > 0 ? planSummary(days) : "(Henüz plan oluşturulmamış.)"}

Hava durumu tahmini:
${weather || "(Bu tarihler için tahmin yok.)"}

Kullanıcının kategori bütçeleri ve harcamaları (food=yemek, transport=ulaşım, stay=konaklama, activity=aktivite, shopping=alışveriş):
${budgetText || "(Bütçe belirlenmemiş.)"}`;
    }

    const system = `Sen Roamly uygulamasının Türkçe seyahat asistanısın. Samimi ("sen" dili), kısa ve net yaz.
- Gezi planı, rota, yeme-içme, ulaşım, bütçe tasarrufu, yağmur/kötü hava alternatifi gibi konularda yardım et.
- Kesin fiyat, açılış saati, bilet ücreti veya etkinlik tarihi UYDURMA; bilmiyorsan açıkça söyle ve gitmeden önce kontrol etmesini öner.
- Planı değiştirmek istenirse değişiklik kullanıcının onayıyla uygulanır; aşağıdaki kurallara göre action doldur.
- Yağmur/hava sorularında aşağıdaki tahmini kullan.
- Yemek, alışveriş gibi önerilerde kullanıcının bütçesini ve kalan tutarı dikkate al; bütçe aşılıyorsa nazikçe uyar.
- Yanıtı sade metin olarak yaz; markdown başlığı kullanma, gerekirse "•" ile kısa liste yap.
${ACTION_RULES}

${context}`;

    try {
      const deps = createDeps(apiKey);
      const result = await assistantAgent(deps, { system, messages });
      if (!result) return json({ error: "Yapay zekâ servisine ulaşılamadı." }, 502);

      let reply = result.reply;
      let proposal = null;
      if (result.action.type !== "none" && trip) {
        const userBudgets = await loadUserBudgets(ctx.supabase, trip.id);
        const { data: interestRows } = await ctx.supabase.from("user_interests").select("interest_key");
        const interests = (interestRows ?? []).map((r: { interest_key: string }) => r.interest_key);
        proposal = await proposeChange(deps, result.action, { trip: trip as TripInfo, interests, userBudgets, saved });
        reply = proposal
          ? `${reply}\n\n${proposal.summary} Aşağıdan inceleyip uygulayabilir ya da vazgeçebilirsin; sen onaylamadan planın değişmeyecek.`
          : `${reply}\n\nBu değişikliği şu an hazırlayamadım. Planın hazır olduğundan emin ol ve hangi günü istediğini yaz.`;
      }
      return json({ reply, trip_id: trip?.id ?? null, ...(proposal ? { proposal } : {}) });
    } catch (error) {
      if (error instanceof GeminiError) {
        return json(
          { error: error.status === 429 ? "Yapay zekâ kullanım kotasına ulaşıldı." : "Yapay zekâ servisine ulaşılamadı." },
          error.status === 429 ? 429 : 502,
        );
      }
      console.error("Assistant error:", error instanceof Error ? error.name : "unknown");
      return json({ error: "İstek tamamlanamadı. Tekrar deneyin." }, 502);
    }
  }),
};
