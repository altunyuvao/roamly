// Orchestrator Agent
//
// Gorev    : Butun ajanlari yonetmek. Istegin turune gore hangi ajanlarin calisacagina karar verir, ajanlar
//            arasi veri akisini (yapilandirilmis JSON) tasir, hata/eksik veri durumunda ilgili ajani yeniden
//            calistirir ve sonucu tek bir yanita birlestirir.
// Araclar  : Diger ajanlar (places, budget, planner, validator, geocoder); zaman ve Gemini cagri butcesi.
// Girdi    : PlanRequest (mod: plan | day | propose, seyahat, ilgi alanlari, kullanici butceleri, kayitli plan).
// Cikti    : OrchestratorResult (metin + yapilandirilmis plan + uyarilar + ajan ozeti).
// Kararlar (hepsi iz kaydina "decision" olarak yazilir):
//   D1 Mod yonlendirme   : plan -> tum akis; day/propose(+gun) -> yalniz o gun; propose -> kaydetmez, onerir.
//   D2 Seyrek mekan      : Places < MIN_PLACES ise bir kez genis yaricapla Places'i yeniden calistirir.
//   D3 Planner hatasi    : bir kez yeniden dener; yine olmazsa duz metin yedegine duser (dogrulama yok).
//   D4 Geri bildirim dongusu: Validator + Budget hatalari Planner'a gider; en fazla MAX_REVISIONS tur.
//   D5 Hedefli duzeltme  : hatalar en fazla 2 guni ilgilendiriyorsa yalniz o gunler yeniden yazilir (az AI
//                          cagrisi); aksi halde tum plan.
//   D6 Daha kotu duzeltme: duzeltme hata sayisini azaltmiyorsa eski plan korunur.
//   D7 Butce/zaman       : sure ya da Gemini cagri siniri dolarsa dongu durur, kalan sorunlar uyari olur.
//   D8 Geocoder          : sehir merkezi yoksa harita adimi atlanir.

import type { Deps } from "./deps.ts";
import { GeminiError } from "./deps.ts";
import { budgetAgent, reviewBudget } from "./budget.ts";
import { geocoderAgent } from "./geocoder.ts";
import { MAX_LOOKUPS, generateDay, generatePlan, plainTextPlan } from "./planner.ts";
import type { PlannerInput } from "./planner.ts";
import { placesAgent, placesFromOsm } from "./places.ts";
import { validatorAgent } from "./validator.ts";
import type {
  BudgetLevel,
  BudgetPlan,
  Feedback,
  MapPlace,
  OrchestratorResult,
  PlanDay,
  PlanJson,
  PlanRequest,
  PlannedPlace,
  PlacesResult,
  SavedPlan,
  Validation,
} from "./types.ts";

export const MAX_DAYS = 14;
export const MAX_REVISIONS = 2;
export const MIN_PLACES = 6;
const RETRY_ONLY_BEFORE_MS = 70_000;

export class OrchestratorError extends Error {
  code: "not_found" | "bad_request" | "planner_failed";
  constructor(code: "not_found" | "bad_request" | "planner_failed", message: string) {
    super(message);
    this.code = code;
  }
}

export function daysBetween(start: string, end: string): number {
  const s = Date.parse(`${start}T00:00:00Z`);
  const e = Date.parse(`${end}T00:00:00Z`);
  if (Number.isNaN(s) || Number.isNaN(e) || e < s) return 1;
  return Math.floor((e - s) / 86_400_000) + 1;
}

export function renderText(plan: { overview: string[]; days: PlanDay[] }): string {
  const lines: string[] = [];
  if (plan.overview.length > 0) {
    lines.push("Genel Bakış");
    for (const o of plan.overview) lines.push(`• ${o}`);
  }
  for (const day of plan.days) {
    lines.push("", day.title ? `Gün ${day.day} — ${day.title}` : `Gün ${day.day}`);
    for (const n of day.notes) lines.push(`• ${n}`);
    const parts: [string, string[]][] = [
      ["Sabah", day.morning],
      ["Öğleden sonra", day.afternoon],
      ["Akşam", day.evening],
    ];
    for (const [label, items] of parts) {
      if (items.length === 0) continue;
      lines.push(label);
      for (const item of items) lines.push(`• ${item}`);
    }
  }
  return lines.join("\n").trim();
}

// ---------------------------------------------------------------- Ortak adimlar

type Gathered = { places: PlacesResult; budget: BudgetPlan; interests: string[] };

/** D2: Mekan kaynagini secer (telefon > kayitli plan > sunucu aramasi); sunucu aramasi seyrekse genis yaricapla tekrarlar. */
async function gather(deps: Deps, req: PlanRequest, dayCount: number, startedAt: number): Promise<Gathered> {
  const interests = [...new Set([...req.interests, ...(req.overrides?.extraInterests ?? [])])];
  const level: BudgetLevel | undefined = req.overrides?.budgetLevel;
  const budget = budgetAgent(req.trip.budget_preference, req.userBudgets, dayCount, level);
  // Mekan kaynagi: 1) telefonun OSM'den aldigi liste, 2) kayitli planin dogrulanmis listesi, 3) sunucunun kendi aramasi.
  const fromPhone = req.osm ? await placesFromOsm(deps, { center: req.osm.center, elements: req.osm.elements, interests }) : null;
  const savedRef = req.saved?.reference_places;
  let places: PlacesResult;
  if (req.cached && req.cached.places.length > 0) {
    deps.trace.decide(`D2: Sehir onbelleginden ${req.cached.places.length} mekan alindi; OSM/Vikipedi'ye sorulmadi.`);
    places = { places: req.cached.places, source: "cache", center: req.cached.center, radiusM: 7000, interestsUsed: interests };
  } else if (fromPhone && fromPhone.places.length > 0) {
    deps.trace.decide(`D2: Mekanlar telefondan geldi (${fromPhone.places.length}); sunucu aramasi atlandi.`);
    places = fromPhone;
  } else if (Array.isArray(savedRef) && savedRef.length > 0 && req.saved?.center) {
    deps.trace.decide(`D2: Kayitli planin ${savedRef.length} dogrulanmis mekani yeniden kullanildi.`);
    places = { places: savedRef, source: "saved", center: req.saved.center, radiusM: 7000, interestsUsed: interests };
  } else {
    places = await placesAgent(deps, { city: req.trip.destination_city, country: req.trip.destination_country, interests });
    if (!places.center && fromPhone) places = { ...places, center: fromPhone.center };
  }
  const serverSearched = places.source === "openstreetmap" || places.source === "none";
  if (serverSearched && !places.overpassFailed && places.center && places.places.length < MIN_PLACES && deps.now() - startedAt < RETRY_ONLY_BEFORE_MS) {
    deps.trace.decide(`D2: ${places.places.length} mekan (< ${MIN_PLACES}); Places Agent genis yaricapla yeniden calistirildi.`);
    const wide = await placesAgent(deps, {
      city: req.trip.destination_city,
      country: req.trip.destination_country,
      interests,
      radiusScale: 2,
    });
    if (wide.places.length > places.places.length) places = wide;
  }
  if (budget.downgraded) deps.trace.decide("Budget: kullanici butcesi asildigi icin butce seviyesi dusuruldu.");
  return { places, budget, interests };
}

function plannerInput(req: PlanRequest, g: Gathered, dayCount: number, truncated: boolean): PlannerInput {
  const notes = [req.trip.notes, req.mode === "propose" && req.instruction ? `Kullanıcı isteği: ${req.instruction}` : null]
    .filter(Boolean)
    .join(" | ");
  return {
    trip: { ...req.trip, notes: notes || null },
    interests: g.interests,
    places: g.places,
    budget: g.budget,
    dayCount,
    truncated,
  };
}

function errorsOf(...lists: Feedback[][]): Feedback[] {
  return lists.flat().filter((f) => f.severity === "error");
}

function note(deps: Deps, from: string, to: string, errors: Feedback[]): void {
  if (errors.length === 0) return;
  deps.trace.record({
    agent: from,
    task: "feedback",
    status: "retry",
    ms: 0,
    result: errors.map((e) => e.code).join(", "),
    feedbackTo: to,
  });
}

function deadlinePassed(deps: Deps, startedAt: number): boolean {
  return deps.now() - startedAt >= RETRY_ONLY_BEFORE_MS;
}

function summaryOf(deps: Deps, g: Gathered, extra: Record<string, unknown>): Record<string, unknown> {
  return {
    places: { source: g.places.source, hints: g.places.places.length, radius_m: g.places.radiusM },
    budget: { level: g.budget.level, downgraded: g.budget.downgraded },
    gemini_calls: deps.gemini.calls,
    decisions: deps.trace.decisions,
    trace: deps.trace.events,
    ...extra,
  };
}

// ---------------------------------------------------------------- Tam plan

async function runFullPlan(deps: Deps, req: PlanRequest, startedAt: number): Promise<OrchestratorResult> {
  const totalDays = daysBetween(req.trip.start_date, req.trip.end_date);
  const dayCount = Math.min(totalDays, MAX_DAYS);
  const truncated = totalDays > MAX_DAYS;
  const g = await gather(deps, req, dayCount, startedAt);
  const input = plannerInput(req, g, dayCount, truncated);
  const verified = g.places.places;

  // D3: Planner basarisizsa bir kez daha dene, olmazsa duz metin yedegi.
  let plan = await generatePlan(deps, input, []);
  if (!plan && !deadlinePassed(deps, startedAt)) {
    deps.trace.decide("D3: Planner gecerli plan donmedi; bir kez yeniden denendi.");
    plan = await generatePlan(deps, input, []);
  }
  if (!plan || plan.days.length === 0) {
    deps.trace.decide("D3: Plan uretilemedi; duz metin yedegine gecildi (dogrulama yapilmadi).");
    const text = await plainTextPlan(deps, input.trip, g.interests);
    return { text, planJson: null, warnings: [], summary: summaryOf(deps, g, { fallback: "plain_text" }) };
  }

  // D4-D7: Validator + Budget -> Planner geri bildirim dongusu.
  const evaluate = (p: PlanJson) => {
    const validation = validatorAgent(p, dayCount, verified);
    const review = reviewBudget(p, verified, g.budget);
    return { validation, review, errors: errorsOf(validation.issues, review.feedback) };
  };
  let current = evaluate(plan);
  let rounds = 0;
  while (current.errors.length > 0 && rounds < MAX_REVISIONS) {
    note(deps, "validator", "planner", errorsOf(current.validation.issues));
    note(deps, "budget", "planner", current.review.feedback);
    if (deadlinePassed(deps, startedAt)) {
      deps.trace.decide("D7: Sure doldu; duzeltme turlari durduruldu.");
      break;
    }
    rounds++;
    const targetDays = [...new Set(current.errors.map((e) => e.day).filter((d): d is number => d !== undefined))];
    const hasGlobal = current.errors.some((e) => e.day === undefined);
    let candidate: PlanJson | null = null;
    try {
      if (!hasGlobal && targetDays.length > 0 && targetDays.length <= 2) {
        deps.trace.decide(`D5: Tur ${rounds}: yalniz ${targetDays.join(", ")}. gun yeniden yazilacak.`);
        candidate = { ...plan, days: [...plan.days], planned: [...plan.planned] };
        for (const d of targetDays) {
          const feedback = current.errors.filter((e) => e.day === d);
          const other = plan.days.filter((x) => x.day !== d).map((x) => ({
            day: x.day,
            title: x.title,
            items: [...x.morning, ...x.afternoon, ...x.evening],
          }));
          const old = plan.days.find((x) => x.day === d) ?? null;
          const fixed = await generateDay(deps, input, d, other, old, "Geri bildirime göre bu günü düzelt.", feedback);
          if (!fixed) continue;
          candidate.days = candidate.days.map((x) => (x.day === d ? fixed.day : x));
          candidate.planned = [...candidate.planned.filter((p) => p.day !== d), ...fixed.planned];
        }
      } else {
        deps.trace.decide(`D5: Tur ${rounds}: tum plan geri bildirimle yeniden uretilecek.`);
        candidate = await generatePlan(deps, input, current.errors);
      }
    } catch (error) {
      if (error instanceof GeminiError && error.status === 429) throw error;
      deps.trace.decide("D7: Gemini cagri siniri/hatasi; mevcut plan korundu.");
      break;
    }
    if (!candidate) break;
    const next = evaluate(candidate);
    if (next.errors.length <= current.errors.length) {
      plan = candidate;
      current = next;
    } else {
      deps.trace.decide(`D6: Duzeltme daha kotu (${next.errors.length} > ${current.errors.length} hata); onceki plan korundu.`);
      break;
    }
  }

  // D8: Geocoder
  let mapPlaces: MapPlace[] = [];
  let unplaced: PlannedPlace[] = [];
  let lookups = { tried: 0, found: 0 };
  if (g.places.center) {
    const geo = await geocoderAgent(deps, { planned: plan.planned, center: g.places.center, verified, maxPlaces: MAX_LOOKUPS });
    mapPlaces = geo.places;
    unplaced = geo.unplaced;
    lookups = geo.lookups;
  } else {
    deps.trace.decide("D8: Sehir merkezi bulunamadi; Geocoder atlandi.");
    unplaced = plan.planned;
  }

  const warnings = collectWarnings(current.validation, current.errors, !g.places.center, truncated, totalDays);
  const { planned: _p, ...planOut } = plan;
  return {
    text: renderText(plan),
    planJson: {
      ...planOut,
      warnings,
      places: mapPlaces,
      unplaced,
      center: g.places.center,
      unverified: current.validation.unverified,
      reference_places: verified,
    },
    warnings,
    summary: summaryOf(deps, g, {
      validator: { issues: current.errors.map((e) => e.message), rounds },
      geocoder: { resolved: mapPlaces.length, missing: unplaced.length, lookups },
    }),
  };
}

function collectWarnings(v: Validation, leftover: Feedback[], noCenter: boolean, truncated: boolean, totalDays: number): string[] {
  const out = v.warnings.map((w) => w.message);
  for (const e of leftover) out.push(`Düzeltilemeyen sorun: ${e.message}`);
  if (noCenter) out.push("Şehir haritada bulunamadı; harita gösterilemiyor.");
  if (truncated) out.push(`Seyahat ${totalDays} gün; yalnızca ilk ${MAX_DAYS} gün planlandı.`);
  return [...new Set(out)];
}

// ---------------------------------------------------------------- Tek gun

function savedAsPlanned(saved: SavedPlan, exceptDay: number): PlannedPlace[] {
  const fromMap = (saved.places ?? []).filter((p) => p.day !== exceptDay).map((p) => ({
    name: p.name,
    local_name: p.name,
    category: p.category,
    day: p.day ?? null,
  }));
  const fromUnplaced = (saved.unplaced ?? []).filter((p) => p.day !== exceptDay);
  return [...fromMap, ...fromUnplaced];
}

async function runDay(deps: Deps, req: PlanRequest, startedAt: number): Promise<OrchestratorResult> {
  const dayNo = req.day!;
  const saved = req.saved;
  if (!saved || !Array.isArray(saved.days) || !saved.days.some((d) => d.day === dayNo)) {
    throw new OrchestratorError("not_found", "Gün bulunamadı.");
  }
  const totalDays = daysBetween(req.trip.start_date, req.trip.end_date);
  const dayCount = Math.min(totalDays, MAX_DAYS);
  const g = await gather(deps, req, dayCount, startedAt);
  const verified = g.places.places;
  const input = plannerInput({ ...req, mode: "day" }, g, dayCount, totalDays > MAX_DAYS);

  const avoid = req.overrides?.avoidPlace ? ` "${req.overrides.avoidPlace}" mekanını bu günde kullanma.` : "";
  const instruction = `${req.instruction ?? ""}${avoid}`.trim();
  const oldDay = saved.days.find((d) => d.day === dayNo) ?? null;
  const others = saved.days.filter((d) => d.day !== dayNo).map((d) => ({
    day: d.day,
    title: d.title ?? "",
    items: [...(d.morning ?? []), ...(d.afternoon ?? []), ...(d.evening ?? [])],
  }));
  const otherPlanned = savedAsPlanned(saved, dayNo);

  // Yeni gunu butun plan icinde denetler; yalnizca bu gunu ilgilendiren geri bildirimleri dondurur.
  const evaluate = (candidate: { day: PlanDay; planned: PlannedPlace[] }) => {
    const days = saved.days!.map((d) => (d.day === dayNo ? candidate.day : d));
    const full: PlanJson = { overview: saved.overview ?? [], days, planned: [...otherPlanned, ...candidate.planned] };
    const validation = validatorAgent(full, days.length, verified);
    const review = reviewBudget(full, verified, g.budget);
    const mine = (f: Feedback) => f.day === dayNo;
    const errors = errorsOf(validation.issues.filter(mine), review.feedback.filter(mine));
    return { validation, errors };
  };

  let result = await generateDay(deps, input, dayNo, others, oldDay, instruction, []);
  if (!result && !deadlinePassed(deps, startedAt)) {
    deps.trace.decide("D3: Planner gecerli gun donmedi; bir kez yeniden denendi.");
    result = await generateDay(deps, input, dayNo, others, oldDay, instruction, []);
  }
  if (!result) throw new OrchestratorError("planner_failed", "Gün üretilemedi.");

  let current = evaluate(result);
  let rounds = 0;
  while (current.errors.length > 0 && rounds < MAX_REVISIONS && !deadlinePassed(deps, startedAt)) {
    note(deps, "validator", "planner", current.errors);
    rounds++;
    deps.trace.decide(`D4: Tur ${rounds}: ${dayNo}. gun geri bildirimle yeniden yazilacak.`);
    let fixed: { day: PlanDay; planned: PlannedPlace[] } | null = null;
    try {
      fixed = await generateDay(deps, input, dayNo, others, result.day, instruction, current.errors);
    } catch (error) {
      if (error instanceof GeminiError && error.status === 429) throw error;
      break;
    }
    if (!fixed) break;
    const next = evaluate(fixed);
    if (next.errors.length <= current.errors.length) {
      result = fixed;
      current = next;
    } else {
      deps.trace.decide("D6: Duzeltme daha kotu; onceki gun korundu.");
      break;
    }
  }

  const center = saved.center ?? g.places.center;
  let newPlaces: MapPlace[] = [];
  let newUnplaced: PlannedPlace[] = [];
  if (center) {
    const geo = await geocoderAgent(deps, { planned: result.planned, center, verified, maxPlaces: 6 });
    newPlaces = geo.places;
    newUnplaced = geo.unplaced;
  } else {
    deps.trace.decide("D8: Sehir merkezi yok; Geocoder atlandi.");
    newUnplaced = result.planned;
  }

  const days = saved.days.map((d) => (d.day === dayNo ? result!.day : d));
  const warnings = [
    ...(saved.warnings ?? []).filter((w) => !w.includes("haritada bulunamadı")),
    ...current.errors.map((e) => `Düzeltilemeyen sorun: ${e.message}`),
  ];
  const planJson = {
    overview: saved.overview ?? [],
    days,
    warnings: [...new Set(warnings)],
    places: [...(saved.places ?? []).filter((p) => p.day !== dayNo), ...newPlaces],
    unplaced: [...(saved.unplaced ?? []).filter((p) => p.day !== dayNo), ...newUnplaced],
    center,
    unverified: current.validation.unverified,
    reference_places: verified.length > 0 ? verified : (saved.reference_places ?? []),
  };
  return {
    text: renderText({ overview: planJson.overview, days }),
    planJson,
    warnings: planJson.warnings,
    summary: summaryOf(deps, g, {
      day: dayNo,
      validator: { issues: current.errors.map((e) => e.message), rounds },
      geocoder: { resolved: newPlaces.length, missing: newUnplaced.length },
    }),
  };
}

// ---------------------------------------------------------------- Giris noktasi

/** D1: Istegi ilgili akisa yonlendirir. Gemini 429 hatasi disariya (kota) olarak firlatilir. */
export async function orchestrate(deps: Deps, req: PlanRequest): Promise<OrchestratorResult> {
  const startedAt = deps.now();
  const hasDay = req.day !== undefined && req.day !== null;
  if (hasDay && (!Number.isInteger(req.day) || req.day! < 1 || req.day! > MAX_DAYS)) {
    throw new OrchestratorError("bad_request", "Geçersiz gün.");
  }
  deps.trace.decide(`D1: mod=${req.mode}${hasDay ? ` gun=${req.day}` : ""} -> ${hasDay ? "tek gun" : "tam plan"} akisi.`);
  return hasDay ? await runDay(deps, req, startedAt) : await runFullPlan(deps, req, startedAt);
}
