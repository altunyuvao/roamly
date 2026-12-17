// Roamly - generate-trip-plan (Multi-Agent)
//
// Bu dosya yalnizca HTTP katmanidir: istegi dogrular, kullanicinin verisini RLS ile okur ve
// Orchestrator'a verir. Ajanlar ../_shared/agents/ altinda ayri modullerdir:
//   orchestrator.ts  yonetici (karar mekanizmasi, geri bildirim dongusu)
//   places.ts        OpenStreetMap'ten gercek mekanlar
//   budget.ts        butce analizi ve alternatif onerisi
//   planner.ts       Gemini ile plan uretimi / duzeltme
//   validator.ts     plan denetimi ve yapilandirilmis geri bildirim
//   geocoder.ts      gercek koordinatlar (uydurma yok)
//
// Planin veritabanina kaydi uygulama (Kotlin) tarafinda yapilir; bu fonksiyon yalnizca uretir.
// Yanit: { trip_id, plan (duz metin), plan_json (yapilandirilmis) | null, warnings, agents }
// Tek gun modu: istekte "day" (ve istege bagli "instruction") varsa yalnizca o gun yeniden yazilir.

import { withSupabase } from "npm:@supabase/server@1";
import { GeminiError } from "../_shared/agents/deps.ts";
import { OrchestratorError, orchestrate } from "../_shared/agents/orchestrator.ts";
import { placesQuery, sanitizeOsm } from "../_shared/agents/places.ts";
import { loadPlaceCache, savePlaceCache } from "../_shared/agents/placecache.ts";
import { QUOTA_MESSAGE, withinQuota } from "../_shared/agents/quota.ts";
import { createDeps, loadUserBudgets } from "../_shared/agents/runtime.ts";
import type { SavedPlan, TripInfo, VerifiedPlace } from "../_shared/agents/types.ts";

function json(body: unknown, status = 200): Response {
  return Response.json(body, { status });
}

function errorResponse(error: unknown): Response {
  if (error instanceof GeminiError) {
    return json(
      { error: error.status === 429 ? "Yapay zekâ kullanım kotasına ulaşıldı." : "Yapay zekâ servisine ulaşılamadı." },
      error.status === 429 ? 429 : 502,
    );
  }
  if (error instanceof OrchestratorError) {
    if (error.code === "not_found") return json({ error: "Seyahat bulunamadı." }, 404);
    if (error.code === "bad_request") return json({ error: "Geçersiz gün." }, 400);
    return json({ error: "Yapay zekâ servisine ulaşılamadı." }, 502);
  }
  console.error("Unexpected error:", error instanceof Error ? error.name : "unknown");
  return json({ error: "İstek tamamlanamadı. Tekrar deneyin." }, 502);
}

// Kullanici basina gunluk plan/gun yenileme hakki.
const PLAN_DAILY_LIMIT = 12;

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

    const tripId = body?.trip_id;
    if (typeof tripId !== "string" || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(tripId)) {
      return json({ error: "Geçersiz seyahat kimliği." }, 400);
    }

    // Kullanıcı yalnızca kendi seyahatine erişebilir (RLS).
    const { data: trip, error: tripError } = await ctx.supabase
      .from("trips")
      .select("id, destination_city, destination_country, start_date, end_date, budget_preference, notes")
      .eq("id", tripId)
      .single();
    if (tripError || !trip) return json({ error: "Seyahat bulunamadı." }, 404);

    const { data: interestRows, error: interestError } = await ctx.supabase.from("user_interests").select("interest_key");
    if (interestError) console.error("Interests error:", interestError.message);
    const interests: string[] = (interestRows ?? []).map((r: { interest_key: string }) => r.interest_key);
    const userBudgets = await loadUserBudgets(ctx.supabase, tripId);

    // Telefon once sorguyu ister, OpenStreetMap'e kendisi sorar ve ham sonucu plan isteginde geri gonderir
    // (sunucudan OSM'e erisim guvenilir degil). Gemini kullanilmaz.
    if (body?.action === "places_query") {
      // Sehir onbellekte varsa telefon OSM'e sormaz.
      if (await loadPlaceCache(ctx.supabaseAdmin, trip.destination_city, trip.destination_country)) {
        return json({ cached: true });
      }
      try {
        const q = await placesQuery(createDeps(apiKey, 0), {
          city: trip.destination_city,
          country: trip.destination_country,
          interests,
        });
        return json(q ?? { error: "Şehir bulunamadı." }, q ? 200 : 404);
      } catch {
        return json({ error: "Şehir bulunamadı." }, 404);
      }
    }

    if (!(await withinQuota(ctx.supabase, "plan", PLAN_DAILY_LIMIT))) return json({ error: QUOTA_MESSAGE }, 429);

    const dayNo = body?.day;
    const isDay = dayNo !== undefined && dayNo !== null;
    let saved: SavedPlan | null = null;
    if (isDay) {
      const { data } = await ctx.supabase.from("trip_plans").select("plan_json").eq("trip_id", tripId).maybeSingle();
      saved = (data?.plan_json ?? null) as SavedPlan | null;
    }

    try {
      const deps = createDeps(apiKey);
      const cached = isDay ? null : await loadPlaceCache(ctx.supabaseAdmin, trip.destination_city, trip.destination_country);
      const result = await orchestrate(deps, {
        mode: isDay ? "day" : "plan",
        trip: trip as TripInfo,
        interests,
        userBudgets,
        day: isDay ? dayNo : undefined,
        instruction: typeof body?.instruction === "string" ? body.instruction.trim().slice(0, 400) : undefined,
        saved,
        osm: sanitizeOsm(body?.osm) ?? undefined,
        cached: cached ?? undefined,
      });
      if (!isDay && !cached && result.planJson) {
        const src = (result.summary?.places as { source?: string } | undefined)?.source ?? "";
        const pj = result.planJson as { center?: { lat: number; lon: number } | null; reference_places?: VerifiedPlace[] };
        await savePlaceCache(ctx.supabaseAdmin, trip.destination_city, trip.destination_country, pj.center ?? null, pj.reference_places ?? [], src);
      }
      return json({
        trip_id: trip.id,
        plan: result.text,
        plan_json: result.planJson,
        warnings: result.warnings,
        agents: result.summary,
      });
    } catch (error) {
      return errorResponse(error);
    }
  }),
};
