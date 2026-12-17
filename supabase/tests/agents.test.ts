// Multi-agent testleri.  Calistirma:  node --test supabase/tests/
// Gercek ag, Supabase ya da Gemini anahtari kullanilmaz.

import assert from "node:assert/strict";
import { test } from "node:test";
import { createGemini, createTrace } from "../functions/_shared/agents/deps.ts";
import { findVerified, normalizeName } from "../functions/_shared/agents/names.ts";
import { budgetAgent, reviewBudget } from "../functions/_shared/agents/budget.ts";
import { buildOverpassQuery, placesAgent, placesQuery, sanitizeOsm, selectPlaces, wikiCategory } from "../functions/_shared/agents/places.ts";
import { validatorAgent } from "../functions/_shared/agents/validator.ts";
import { OrchestratorError, orchestrate } from "../functions/_shared/agents/orchestrator.ts";
import {
  assistantAgent,
  findDayOfPlace,
  parseAssistantJson,
  proposeChange,
  themeToInterest,
} from "../functions/_shared/agents/assistant.ts";
import type { PlanJson, SavedPlan, VerifiedPlace } from "../functions/_shared/agents/types.ts";
import {
  CENTER, CLEAN_PLAN, DEFAULT_OSM, GeminiError, TRIP, baseRequest, dayResponse, makeDeps, osm, planResponse,
} from "./helpers.ts";

const verifiedFromDefault = (): VerifiedPlace[] => selectPlaces(DEFAULT_OSM);

// ------------------------------------------------------------------ Birim: yardimcilar

test("normalizeName aksan ve buyuk/kucuk harfi esitler", () => {
  assert.equal(normalizeName("Musée d'Orsay"), "musee d orsay");
  assert.equal(normalizeName("İstanbul  Çarşı"), "istanbul carsi");
});

test("findVerified yerel adla ve kismi eslesmeyle dogrulanmis mekani bulur", () => {
  const v = verifiedFromDefault();
  assert.equal(findVerified({ name: "Eyfel", local_name: "Tour Eiffel", category: "x", day: 1 }, v)?.name, "Tour Eiffel");
  assert.equal(findVerified({ name: "Orsay Müzesi", local_name: "Orsay", category: "x", day: 1 }, v)?.name, "Musée d'Orsay");
  assert.equal(findVerified({ name: "Yok Böyle Yer", local_name: "Nowhere Palace", category: "x", day: 1 }, v), null);
});

test("Places: ilgi alanina gore Overpass sorgusu degisir, yaricap carpani uygulanir", () => {
  const plain = buildOverpassQuery(1, 2, []);
  const nature = buildOverpassQuery(1, 2, ["nature", "beach"]);
  assert.ok(!plain.includes("nature_reserve"));
  assert.ok(nature.includes("nature_reserve") && nature.includes("natural=beach"));
  assert.ok(buildOverpassQuery(1, 2, [], 2).includes("around:14000"));
});

test("Places: koordinati/adi olmayan ve tekrar eden ogeler elenir, ucret bilgisi okunur", () => {
  const places = selectPlaces([
    { lat: 1, lon: 2, tags: { name: "A", tourism: "museum", fee: "yes" } },
    { lat: 1, lon: 2, tags: { name: "a", tourism: "museum" } }, // tekrar
    { tags: { name: "Koordinatsiz", tourism: "attraction" } },
    { lat: 3, lon: 4, tags: { tourism: "attraction" } }, // adsiz
    { center: { lat: 5, lon: 6 }, tags: { name: "Alan", leisure: "park" } },
  ]);
  assert.deepEqual(places.map((p) => p.name).sort(), ["A", "Alan"]);
  assert.equal(places.find((p) => p.name === "A")?.fee, "yes");
});

// ------------------------------------------------------------------ Birim: Validator

function planWith(days: Partial<PlanJson["days"][number]>[], planned: PlanJson["planned"] = []): PlanJson {
  return {
    overview: [],
    days: days.map((d, i) => ({
      day: i + 1, title: "", morning: ["a"], afternoon: ["b"], evening: ["c"], notes: [], ...d,
    })),
    planned,
  };
}

test("Validator: eksik gun, bos bolum, fiyat, asiri yogunluk ve tekrar eden mekani yakalar", () => {
  const plan = planWith(
    [
      { evening: [] },
      { morning: ["a", "b", "c", "d"], afternoon: ["Müze 20 € giriş"] },
    ],
    [
      { name: "Louvre", local_name: "Musée du Louvre", category: "müze", day: 1 },
      { name: "Louvre", local_name: "Musée du Louvre", category: "müze", day: 2 },
    ],
  );
  const v = validatorAgent(plan, 3, verifiedFromDefault());
  const codes = v.issues.map((i) => i.code);
  for (const expected of ["day_count", "empty_part", "too_dense", "price_in_plan", "duplicate_place"]) {
    assert.ok(codes.includes(expected), `${expected} bekleniyordu, bulunan: ${codes}`);
  }
  assert.ok(v.issues.every((i) => i.from === "validator" && i.to === "planner" && i.severity === "error"));
  assert.equal(v.issues.find((i) => i.code === "empty_part")?.day, 1);
});

test("Validator: dogrulanamayan mekani isaretler, uydurma yer 'unverified' olur", () => {
  const plan = planWith([{}], [
    { name: "Eyfel", local_name: "Tour Eiffel", category: "gezilecek yer", day: 1 },
    { name: "Hayali Saray", local_name: "Palais Imaginaire", category: "gezilecek yer", day: 1 },
  ]);
  const v = validatorAgent(plan, 1, verifiedFromDefault());
  assert.deepEqual(v.unverified, ["Hayali Saray"]);
  assert.ok(v.warnings.some((w) => w.code === "unverified_places"));
  assert.equal(v.issues.length, 0);
});

test("Validator: temiz plan hata uretmez; konser gecen plan uyari alir", () => {
  const clean = validatorAgent(planWith([{}]), 1, verifiedFromDefault());
  assert.equal(clean.issues.length, 0);
  const concert = validatorAgent(planWith([{ evening: ["Gece konser izle"] }]), 1, verifiedFromDefault());
  assert.ok(concert.warnings.some((w) => w.code === "event_unverified"));
});

// ------------------------------------------------------------------ Birim: Budget

test("Budget: kullanici butcesi asildiysa seviye dusurulur ve yonlendirme eklenir", () => {
  const b = budgetAgent("medium", [{ category: "activity", currency: "EUR", amount: 50, spent: 80 }], 2);
  assert.equal(b.level, "low");
  assert.equal(b.downgraded, true);
  assert.equal(b.maxPaidPerDay, 1);
  assert.ok(b.guidance.some((g) => g.includes("50 EUR")));
});

test("Budget: ucretli aktivite siniri asilirsa alternatifli geri bildirim uretir (fiyat uydurmaz)", () => {
  const budget = budgetAgent("low", [], 1);
  const plan = planWith([{}], [
    { name: "Louvre", local_name: "Musée du Louvre", category: "müze", day: 1 },
    { name: "Orsay", local_name: "Musée d'Orsay", category: "müze", day: 1 },
  ]);
  const review = reviewBudget(plan, verifiedFromDefault(), budget);
  assert.equal(review.ok, false);
  assert.equal(review.feedback[0].to, "planner");
  assert.equal(review.feedback[0].day, 1);
  assert.ok(review.feedback[0].suggestion?.includes("Jardin du Luxembourg") || review.feedback[0].suggestion?.includes("Tour Eiffel"));
  assert.ok(!/\d\s?(€|eur)/i.test(review.feedback[0].suggestion ?? ""), "alternatif onerisinde fiyat olmamali");
  assert.equal(reviewBudget(plan, verifiedFromDefault(), budgetAgent("high", [], 1)).ok, true);
});

// ------------------------------------------------------------------ Senaryo 1: normal plan

test("S1 normal seyahat plani: tum ajanlar calisir, Gemini 1 kez, geri bildirim turu yok", async () => {
  const { deps, gemini, trace } = makeDeps({}, [CLEAN_PLAN]);
  const result = await orchestrate(deps, baseRequest());
  assert.equal(gemini.calls, 1);
  const pj = result.planJson as Record<string, any>;
  assert.equal(pj.days.length, 2);
  assert.deepEqual(result.summary.validator, { issues: [], rounds: 0 });
  assert.ok(result.text.includes("Gün 1 — Klasikler"));
  // Dogrulanmis OSM eslesmelerinden koordinat gelir.
  assert.equal(pj.places.length, 3);
  assert.deepEqual(pj.center, CENTER);
  const agents = new Set(trace.events.map((e) => e.agent));
  for (const a of ["places", "planner", "geocoder"]) assert.ok(agents.has(a), `${a} calismadi`);
  assert.ok(trace.decisions[0].startsWith("D1"));
  // Planner istemi gercek mekan listesini ve ilgi alanlarini icerir.
  assert.ok(gemini.prompts[0].includes("Tour Eiffel") && gemini.prompts[0].includes("history, food"));
});

// ------------------------------------------------------------------ Senaryo 2: Budget alternatif ister

test("S2 Budget Agent alternatif ister: Planner'a oneriyle gonderilir ve hedefli gun duzeltmesi yapilir", async () => {
  const twoPaid = planResponse([{ title: "Müzeler" }, { title: "Açık hava" }], [
    { name: "Louvre", local_name: "Musée du Louvre", category: "müze", day: 1 },
    { name: "Orsay", local_name: "Musée d'Orsay", category: "müze", day: 1 },
    { name: "Luxembourg", local_name: "Jardin du Luxembourg", category: "park", day: 2 },
  ]);
  const fixedDay = dayResponse({ title: "Müze ve park" }, [
    { name: "Louvre", local_name: "Musée du Louvre", category: "müze", day: 1 },
    { name: "Buttes-Chaumont", local_name: "Parc des Buttes-Chaumont", category: "park", day: 1 },
  ]);
  const { deps, gemini, trace } = makeDeps({}, [twoPaid, fixedDay]);
  const result = await orchestrate(deps, baseRequest({ trip: { ...TRIP, budget_preference: "low" } }));

  assert.equal(gemini.calls, 2);
  assert.ok(gemini.prompts[1].includes("[budget, 1. gün]"), "Budget geri bildirimi Planner istemine girmeli");
  assert.ok(gemini.prompts[1].includes("Öneri:"));
  assert.ok(trace.events.some((e) => e.agent === "budget" && e.feedbackTo === "planner"));
  assert.ok(trace.decisions.some((d) => d.startsWith("D5") && d.includes("yalniz 1")));
  const pj = result.planJson as Record<string, any>;
  assert.equal(pj.days[0].title, "Müze ve park");
  assert.equal(pj.days[1].title, "Açık hava", "sorunsuz gun degismemeli");
  assert.deepEqual(result.summary.validator, { issues: [], rounds: 1 });
});

// ------------------------------------------------------------------ Senaryo 3+4: Validator hata bulur, Planner duzeltir

test("S3+S4 Validator hata bulur -> Planner geri bildirimle duzeltir (tam plan turu)", async () => {
  const bad = planResponse([{ evening: [] }, { afternoon: ["Müze 20 € giriş"] }], [
    { name: "Eyfel", local_name: "Tour Eiffel", category: "gezilecek yer", day: 1 },
  ]);
  const { deps, gemini, trace } = makeDeps({}, [bad, CLEAN_PLAN]);
  const result = await orchestrate(deps, baseRequest());
  assert.equal(gemini.calls, 2);
  assert.ok(gemini.prompts[1].includes("geri bildirimler") && gemini.prompts[1].includes("[validator"));
  assert.ok(trace.events.some((e) => e.agent === "validator" && e.feedbackTo === "planner" && e.result?.includes("empty_part")));
  assert.deepEqual(result.summary.validator, { issues: [], rounds: 1 });
  assert.ok(!JSON.stringify(result.planJson).includes("20 €"), "duzeltilmis planda fiyat kalmamali");
});

test("S3 sonsuz dongu yok: Planner duzeltemezse en fazla 2 tur denenir, kalan sorunlar uyari olur", async () => {
  const bad = planResponse([{ evening: [] }, {}], [{ name: "Eyfel", local_name: "Tour Eiffel", category: "gezilecek yer", day: 1 }]);
  const { deps, gemini } = makeDeps({}, [bad]); // hep ayni kotu plan
  const result = await orchestrate(deps, baseRequest());
  assert.ok(gemini.calls <= 3, `en fazla 1 + 2 duzeltme bekleniyordu, ${gemini.calls} cagri yapildi`);
  assert.ok(result.warnings.some((w) => w.startsWith("Düzeltilemeyen sorun")));
});

test("S3 tur siniri: ayni hata surerse tam 1 + 2 Gemini cagrisi yapilir, ucuncu duzeltme denenmez", async () => {
  // Hep 1 gunluk plan geliyor, 2 gun gerekiyor (genel hata: gun sayisi) -> her tur ayni sayida hata.
  const oneDay = planResponse([{}], [{ name: "Eyfel", local_name: "Tour Eiffel", category: "gezilecek yer", day: 1 }]);
  const { deps, gemini, trace } = makeDeps({}, [oneDay]);
  const result = await orchestrate(deps, baseRequest());
  assert.equal(gemini.calls, 3);
  assert.deepEqual((result.summary.validator as any).rounds, 2);
  assert.equal(trace.events.filter((e) => e.agent === "validator" && e.feedbackTo === "planner").length, 2);
  assert.ok(result.warnings.some((w) => w.includes("2 gün gerekiyor")));
});

test("Daha kotu duzeltme reddedilir: onceki plan korunur", async () => {
  const slightlyBad = planResponse([{ evening: [] }, {}], []);
  const worse = planResponse([{ evening: [] }, { morning: [] }], []);
  const { deps, trace } = makeDeps({}, [slightlyBad, worse, worse]);
  const result = await orchestrate(deps, baseRequest());
  assert.ok(trace.decisions.some((d) => d.startsWith("D6")));
  assert.equal((result.planJson as any).days[1].morning.length, 1, "kotu aday uygulanmamali");
});

// ------------------------------------------------------------------ Senaryo 5: koordinat bulunamadi

test("S5 gercek koordinat bulunamazsa uydurulmaz: konumsuz mekanlar 'unplaced' olur", async () => {
  const plan = planResponse([{}, {}], [
    { name: "Eyfel", local_name: "Tour Eiffel", category: "gezilecek yer", day: 1 },
    { name: "Gizli Bahçe", local_name: "Jardin Secret", category: "park", day: 1 },
    { name: "Hayali Müze", local_name: "Musée Fictif", category: "müze", day: 2 },
  ]);
  const { deps, fetchLog } = makeDeps({ photon: "fail" }, [plan]);
  const result = await orchestrate(deps, baseRequest());
  const pj = result.planJson as Record<string, any>;
  assert.deepEqual(pj.places.map((p: any) => p.name), ["Eyfel"]);
  assert.deepEqual(pj.unplaced.map((p: any) => p.name).sort(), ["Gizli Bahçe", "Hayali Müze"]);
  // Hicbir koordinat OSM kaydi disindan gelmemeli.
  const osmCoords = DEFAULT_OSM.map((e) => `${e.lat},${e.lon}`);
  for (const p of pj.places) assert.ok(osmCoords.includes(`${p.lat},${p.lon}`));
  // Devre kesici: Photon art arda iki hata sonrasi birakilir.
  assert.ok(fetchLog.filter((u) => u.includes("photon")).length <= 2);
});

test("Geocoder: Photon cevap verirse konum kabul edilir; sehirden uzak sonuc reddedilir", async () => {
  const plan = planResponse([{}, {}], [{ name: "Gizli Bahçe", local_name: "Jardin Secret", category: "park", day: 1 }]);
  const near = makeDeps({ photon: { lat: CENTER.lat + 0.01, lon: CENTER.lon + 0.01 } }, [plan]);
  const r1 = await orchestrate(near.deps, baseRequest());
  assert.equal((r1.planJson as any).places.length, 1);
  const far = makeDeps({ photon: { lat: 40.7, lon: -74.0 } }, [plan]); // New York
  const r2 = await orchestrate(far.deps, baseRequest());
  assert.equal((r2.planJson as any).places.length, 0);
  assert.equal((r2.planJson as any).unplaced.length, 1);
});

// ------------------------------------------------------------------ Senaryo 6: Gemini hatalari

test("S6 Gemini kota hatasi (429) tekrar denenmeden yukari iletilir", async () => {
  const { deps, gemini } = makeDeps({}, [new GeminiError(429)]);
  await assert.rejects(orchestrate(deps, baseRequest()), (e: any) => e instanceof GeminiError && e.status === 429);
  assert.equal(gemini.calls, 1);
});

test("S6 Gemini sunucu hatasi (500): once yeniden dener, duz metin yedegi de basarisizsa hata verir", async () => {
  const { deps, gemini, trace } = makeDeps({}, [new GeminiError(500)]);
  await assert.rejects(orchestrate(deps, baseRequest()), (e: any) => e instanceof GeminiError && e.status === 500);
  assert.equal(gemini.calls, 3, "plan + yeniden deneme + yedek");
  assert.ok(trace.decisions.some((d) => d.startsWith("D3")));
});

test("S6 Gecersiz JSON gelirse bir kez yeniden denenir ve duzgun plan kullanilir", async () => {
  const { deps, gemini, trace } = makeDeps({}, ["bu json degil", CLEAN_PLAN]);
  const result = await orchestrate(deps, baseRequest());
  assert.equal(gemini.calls, 2);
  assert.equal((result.planJson as any).days.length, 2);
  assert.ok(trace.decisions.some((d) => d.includes("yeniden denendi")));
});

test("S6 Plan hic uretilemezse duz metin yedegi donulur (planJson null)", async () => {
  const { deps } = makeDeps({}, ["json degil", "json degil", JSON.stringify({ plan: "Gün 1\nSabah: gezi" })]);
  const result = await orchestrate(deps, baseRequest());
  assert.equal(result.planJson, null);
  assert.ok(result.text.startsWith("Gün 1"));
});

test("Gemini cagri sinirimiz asilirsa istek reddedilir (gereksiz cagri yok)", async () => {
  const gem = createGemini("KEY", async () => Response.json({ candidates: [{ content: { parts: [{ text: "{}" }] } }] }), 2);
  await gem.json("a", {});
  await gem.json("b", {});
  await assert.rejects(gem.json("c", {}), (e: any) => e instanceof GeminiError && e.status === 599);
  assert.equal(gem.calls, 2);
});

// ------------------------------------------------------------------ Orchestrator kararlari

test("D2 Places sonucu seyrekse genis yaricapla yeniden calistirilir", async () => {
  const sparse = osm([{ name: "Tour Eiffel", tags: { tourism: "attraction" } }]);
  const { deps, fetchState, fetchLog, trace } = makeDeps({ osmFirst: sparse }, [CLEAN_PLAN]);
  await orchestrate(deps, baseRequest());
  assert.equal(fetchState.overpassCalls, 2);
  assert.ok(fetchLog.some((u) => u.startsWith("QUERY:") && u.includes("around:14000")));
  assert.ok(trace.decisions.some((d) => d.startsWith("D2")));
});

test("Places hic sonuc vermese de plan uretilir; mekanlar 'dogrulanamadi' uyarisi alir", async () => {
  const { deps } = makeDeps({ osm: [], osmFirst: [] }, [CLEAN_PLAN]);
  const result = await orchestrate(deps, baseRequest());
  assert.ok((result.planJson as any).days.length === 2);
  assert.ok(result.warnings.some((w) => w.includes("doğrulanamadı")));
  assert.ok((result.planJson as any).unverified.length > 0);
});

test("Seyahat 14 gunden uzunsa yalniz ilk 14 gun planlanir ve uyari eklenir", async () => {
  const days = Array.from({ length: 14 }, (_, i) => ({ title: `G${i + 1}` }));
  const { deps, gemini } = makeDeps({}, [planResponse(days, [])]);
  const result = await orchestrate(deps, baseRequest({ trip: { ...TRIP, end_date: "2027-04-20" } }));
  assert.ok(gemini.prompts[0].includes("Plan edilecek gün sayısı: 14"));
  assert.ok(result.warnings.some((w) => w.includes("ilk 14 gün")));
});

// ------------------------------------------------------------------ Tek gun modu

const SAVED: SavedPlan = {
  overview: ["Not"],
  days: [
    { day: 1, title: "Klasikler", morning: ["Eyfel Kulesi"], afternoon: ["Luxembourg Bahçesi"], evening: ["Akşam yemeği"], notes: [] },
    { day: 2, title: "Müzeler", morning: ["Louvre"], afternoon: ["Orsay"], evening: ["Akşam yemeği"], notes: [] },
  ],
  places: [{ name: "Eyfel Kulesi", category: "gezilecek yer", lat: 1, lon: 2, day: 1 }],
  unplaced: [{ name: "Louvre", local_name: "Musée du Louvre", category: "müze", day: 2 }],
  warnings: [],
  center: CENTER,
};

test("Tek gun modu: yalniz istenen gun degisir, diger gunler ve haritasi korunur", async () => {
  const newDay = dayResponse({ title: "Sakin gün" }, [{ name: "Pont Neuf", local_name: "Pont Neuf", category: "gezilecek yer", day: 2 }]);
  const { deps } = makeDeps({}, [newDay]);
  const result = await orchestrate(deps, baseRequest({ mode: "day", day: 2, instruction: "Daha sakin olsun", saved: SAVED }));
  const pj = result.planJson as Record<string, any>;
  assert.equal(pj.days[0].title, "Klasikler");
  assert.equal(pj.days[1].title, "Sakin gün");
  assert.ok(pj.places.some((p: any) => p.name === "Eyfel Kulesi" && p.day === 1));
  assert.ok(pj.places.some((p: any) => p.name === "Pont Neuf" && p.day === 2));
  assert.ok(!pj.unplaced.some((p: any) => p.name === "Louvre"), "eski gunun mekani temizlenmeli");
});

test("Tek gun modu: plan yoksa ya da gun gecersizse OrchestratorError", async () => {
  const { deps } = makeDeps({}, [CLEAN_PLAN]);
  await assert.rejects(orchestrate(deps, baseRequest({ mode: "day", day: 2, saved: null })), (e: any) => e instanceof OrchestratorError && e.code === "not_found");
  await assert.rejects(orchestrate(deps, baseRequest({ mode: "day", day: 99, saved: SAVED })), (e: any) => e.code === "bad_request");
});

// ------------------------------------------------------------------ Senaryo 7: Trip Assistant

const ctx = () => ({ trip: TRIP, interests: ["history"], userBudgets: [], saved: SAVED });

test("Assistant: yanit + aksiyon tek Gemini cagrisinda cozulur; gecersiz aksiyon 'none' olur", () => {
  const ok = parseAssistantJson(JSON.stringify({ reply: "Tamam", action: { type: "change_day", day: 2, instruction: "sakin" } }));
  assert.deepEqual(ok?.action, { type: "change_day", day: 2, instruction: "sakin" });
  assert.equal(parseAssistantJson(JSON.stringify({ reply: "Merhaba", action: { type: "hack_db" } }))?.action.type, "none");
  assert.equal(parseAssistantJson("json degil"), null);
});

test("S7 'Bugunku programi degistir': Orchestrator gun onerisi hazirlar, kayitli plan degismez", async () => {
  const before = structuredClone(SAVED);
  const chat = JSON.stringify({ reply: "2. günü baştan kurayım mı?", action: { type: "change_day", day: 2, instruction: "Daha sakin" } });
  const newDay = dayResponse({ title: "Sakin gün" }, [{ name: "Pont Neuf", local_name: "Pont Neuf", category: "gezilecek yer", day: 2 }]);
  const { deps, gemini } = makeDeps({}, [chat, newDay]);
  const a = await assistantAgent(deps, { system: "sistem", messages: [{ role: "user", text: "2. günü değiştir" }] });
  assert.equal(a?.action.type, "change_day");
  const proposal = await proposeChange(deps, a!.action, ctx());
  assert.equal(gemini.calls, 2, "1 sohbet + 1 gun uretimi");
  assert.ok(proposal);
  assert.equal(proposal!.day, 2);
  assert.equal((proposal!.plan_json as any).days[1].title, "Sakin gün");
  assert.deepEqual(SAVED, before, "kayitli plan onaysiz degismemeli");
  assert.ok(proposal!.summary.includes("2. gün"));
});

test("S7 'Butcemi azalt': tum plan dusuk butce seviyesiyle yeniden onerilir", async () => {
  const { deps, gemini } = makeDeps({}, [CLEAN_PLAN]);
  const proposal = await proposeChange(deps, { type: "reduce_budget" }, ctx());
  assert.ok(proposal);
  assert.ok(gemini.prompts[0].includes("Bütçe tercihi: low"));
  assert.ok(gemini.prompts[0].includes("Kullanıcı isteği"));
  assert.equal(proposal!.day, null);
});

test("S7 'Daha fazla doga ekle': ilgi alani Places'e yansir", async () => {
  const { deps, fetchLog } = makeDeps({}, [CLEAN_PLAN]);
  await proposeChange(deps, { type: "add_theme", theme: "doğa" }, ctx());
  assert.equal(themeToInterest("doğa gezileri"), "nature");
  assert.ok(fetchLog.some((u) => u.startsWith("QUERY:") && u.includes("nature_reserve")));
});

test("S7 'Su mekan yerine baska yer': mekani iceren gun bulunur ve mekan kullanilmaz denir", async () => {
  assert.equal(findDayOfPlace(SAVED, "Orsay"), 2);
  const newDay = dayResponse({ title: "Yeni" }, [{ name: "Pont Neuf", local_name: "Pont Neuf", category: "gezilecek yer", day: 2 }]);
  const { deps, gemini } = makeDeps({}, [newDay]);
  const proposal = await proposeChange(deps, { type: "replace_place", place: "Orsay" }, ctx());
  assert.equal(proposal?.day, 2);
  assert.ok(gemini.prompts[0].includes('"Orsay" yerine başka bir yer'));
  assert.ok(gemini.prompts[0].includes('"Orsay" mekanını bu günde kullanma'));
});

test("S7 'Yagmurlu gun alternatifi': kapali mekan agirlikli gun istenir", async () => {
  const newDay = dayResponse({ title: "Yağmur planı" }, [{ name: "Orsay", local_name: "Musée d'Orsay", category: "müze", day: 1 }]);
  const { deps, gemini } = makeDeps({}, [newDay]);
  const proposal = await proposeChange(deps, { type: "rain_alternative", day: 1 }, ctx());
  assert.ok(proposal);
  assert.ok(gemini.prompts[0].includes("kapalı mekân"));
});

test("S7 gun belli degilse ya da plan yoksa oneri uretilmez (Gemini'ye bos yere gidilmez)", async () => {
  const { deps, gemini } = makeDeps({}, [CLEAN_PLAN]);
  assert.equal(await proposeChange(deps, { type: "change_day" }, ctx()), null);
  assert.equal(await proposeChange(deps, { type: "reduce_budget" }, { ...ctx(), saved: null }), null);
  assert.equal(await proposeChange(deps, { type: "none" }, ctx()), null);
  assert.equal(gemini.calls, 0);
});

// ------------------------------------------------------------------ Guvenli loglama

test("Iz kaydi API anahtarini, tokeni veya kullanici bilgisini icermez", async () => {
  const lines: string[] = [];
  const trace = createTrace((l) => lines.push(l));
  const gem = createGemini("SECRET_KEY_123", async () => new Response("SECRET_KEY_123 leaked body", { status: 500 }));
  const f = makeDeps({}, [CLEAN_PLAN]);
  const deps = { ...f.deps, trace, gemini: gem };
  await assert.rejects(orchestrate(deps, baseRequest({ trip: { ...TRIP, notes: "gizli-not" } })));
  const all = lines.join("\n") + JSON.stringify(trace.events);
  assert.ok(!all.includes("SECRET_KEY_123"));
  assert.ok(!all.includes("gizli-not"));
  assert.ok(lines.length > 0 && lines.every((l) => JSON.parse(l).t));
});

// ------------------------------------------------------------------ Telefon kaynakli mekanlar

test("Telefondan gelen OSM verisi kullanilir: sunucu Overpass'e hic gitmez, plan referans mekanlari saklar", async () => {
  // Sunucunun kendi aramasi bos donerdi; ama telefon gercek listeyi gonderdi.
  const { deps, fetchState, gemini, trace } = makeDeps({ osm: [], osmFirst: [] }, [CLEAN_PLAN]);
  const result = await orchestrate(deps, baseRequest({ osm: { center: CENTER, elements: DEFAULT_OSM } }));
  assert.equal(fetchState.overpassCalls, 0);
  assert.equal(gemini.calls, 1);
  const pj = result.planJson as Record<string, any>;
  assert.equal(pj.places.length, 3, "dogrulanmis mekanlarin koordinati kullanilmali");
  assert.deepEqual(pj.unverified, []);
  assert.ok(pj.reference_places.length >= 9);
  assert.ok(trace.events.some((e) => e.agent === "places" && e.task === "client_supplied"));
  assert.ok(gemini.prompts[0].includes("Tour Eiffel"));
});

test("Telefon listesi bossa sunucu kendi aramasina doner", async () => {
  const { deps, fetchState } = makeDeps({}, [CLEAN_PLAN]);
  await orchestrate(deps, baseRequest({ osm: { center: CENTER, elements: [] } }));
  assert.equal(fetchState.overpassCalls, 1);
});

test("Tek gun modu: kayitli planin dogrulanmis mekanlari yeniden kullanilir, OSM'e gidilmez", async () => {
  const saved: SavedPlan = {
    overview: ["x"],
    days: [
      { day: 1, title: "Bir", morning: ["a"], afternoon: ["b"], evening: ["c"], notes: [] },
      { day: 2, title: "Iki", morning: ["a"], afternoon: ["b"], evening: ["c"], notes: [] },
    ],
    places: [],
    unplaced: [],
    center: CENTER,
    reference_places: verifiedFromDefault(),
  };
  const newDay = dayResponse({ title: "Sakin gün" }, [{ name: "Pont Neuf", local_name: "Pont Neuf", category: "gezilecek yer", day: 2 }]);
  const { deps, fetchState } = makeDeps({ osm: [], osmFirst: [] }, [newDay]);
  const result = await orchestrate(deps, baseRequest({ mode: "day", day: 2, saved }));
  assert.equal(fetchState.overpassCalls, 0);
  const pj = result.planJson as Record<string, any>;
  assert.ok(pj.places.some((p: any) => p.name === "Pont Neuf"), "gercek koordinat kayitli listeden gelmeli");
  assert.ok(pj.reference_places.length >= 9, "referans liste korunmali");
});

test("sanitizeOsm: gecersiz veriyi reddeder, bilinmeyen alanlari ve fazla ogeleri atar", () => {
  assert.equal(sanitizeOsm(null), null);
  assert.equal(sanitizeOsm({ center: { lat: 999, lon: 0 }, elements: [] }), null);
  assert.equal(sanitizeOsm({ center: { lat: 1, lon: 1 }, elements: "x" }), null);
  const clean = sanitizeOsm({
    center: { lat: 48.8, lon: 2.3 },
    elements: [
      { lat: 1, lon: 2, tags: { name: "A", tourism: "museum", secret: "x", website: 5 } },
      { center: { lat: 3, lon: 4 }, tags: { name: "B".repeat(500) } },
      { tags: { name: "konumsuz" } },
      null,
    ],
  })!;
  assert.equal(clean.elements.length, 2);
  assert.deepEqual(clean.elements[0].tags, { name: "A", tourism: "museum" });
  assert.equal(clean.elements[1].tags!.name.length, 120);
});

test("placesQuery: sehir merkezini ve normal/genis sorguyu dondurur (Gemini kullanmaz)", async () => {
  const { deps, gemini } = makeDeps({}, []);
  const q = await placesQuery(deps, { city: "Paris", country: "France", interests: ["history"] });
  assert.deepEqual(q!.center, CENTER);
  assert.ok(q!.query.includes("around:7000") && q!.wide_query.includes("around:14000"));
  assert.equal(gemini.calls, 0);
});

// ------------------------------------------------------------------ Vikipedi yedegi

const WIKI_PAGES = [
  { pageid: 1, title: "Colosseum", description: "Ancient Roman amphitheatre in Rome", coordinates: [{ lat: CENTER.lat + 0.01, lon: CENTER.lon + 0.01 }], pageviews: { a: 900, b: 100 } },
  { pageid: 2, title: "Trevi Fountain", description: "Fountain in Rome, Italy", coordinates: [{ lat: CENTER.lat + 0.02, lon: CENTER.lon }], pageviews: { a: 500 } },
  { pageid: 3, title: "Galleria Borghese", description: "Art gallery in Rome, Italy", coordinates: [{ lat: CENTER.lat, lon: CENTER.lon + 0.02 }], pageviews: { a: 300 } },
  { pageid: 4, title: "Embassy of the United States, Rome", description: "Diplomatic mission of the United States", coordinates: [{ lat: CENTER.lat, lon: CENTER.lon }], pageviews: { a: 9999 } },
  { pageid: 5, title: "Ecstasy of Saint Teresa", description: "Sculpture by Gian Lorenzo Bernini", coordinates: [{ lat: CENTER.lat, lon: CENTER.lon }], pageviews: { a: 9999 } },
  { pageid: 6, title: "Roma Termini railway station", description: "Railway station in Rome, Italy", coordinates: [{ lat: CENTER.lat, lon: CENTER.lon }] },
  { pageid: 7, title: "Villa Borghese (Rome)", description: "Public park in Rome, Italy", coordinates: [{ lat: CENTER.lat - 0.01, lon: CENTER.lon }], pageviews: { a: 200 } },
  { pageid: 8, title: "Konumsuz Yer", description: "Church in Rome", pageviews: { a: 1 } },
];

test("wikiCategory: gezilecek yerleri ayirir, buyukelcilik/istasyon/heykel gibi gurultuyu eler", () => {
  assert.equal(wikiCategory("Ancient Roman amphitheatre in Rome"), "tarihi yer");
  assert.equal(wikiCategory("Art gallery in Rome, Italy"), "müze");
  assert.equal(wikiCategory("Fountain in Rome, Italy"), "gezilecek yer");
  assert.equal(wikiCategory("Public park in Rome, Italy"), "park");
  assert.equal(wikiCategory("Diplomatic mission of the United States"), null);
  assert.equal(wikiCategory("Sculpture by Gian Lorenzo Bernini"), null);
  assert.equal(wikiCategory("Railway station in Rome, Italy"), null);
  assert.equal(wikiCategory(""), null);
});

test("OpenStreetMap tamamen cevap vermezse Vikipedi yedegi gercek mekanlari getirir; genis arama tekrarlanmaz", async () => {
  const { deps, fetchState, trace } = makeDeps({ overpassDown: true, wiki: WIKI_PAGES }, [CLEAN_PLAN]);
  const result = await orchestrate(deps, baseRequest());
  // Her Overpass sunucusu bir kez denenir; "genis arama" bos yere tekrarlanmaz.
  assert.equal(fetchState.overpassCalls, 2);
  assert.ok(!trace.decisions.some((d) => d.startsWith("D2: 0")));
  const pj = result.planJson as Record<string, any>;
  const names = pj.reference_places.map((p: any) => p.name);
  assert.deepEqual(names.sort(), ["Colosseum", "Galleria Borghese", "Trevi Fountain", "Villa Borghese"].sort());
  assert.ok(pj.reference_places.every((p: any) => typeof p.lat === "number" && typeof p.lon === "number"));
});

test("Vikipedi yedegi: OSM yeterli mekan verdiyse kullanilmaz; az verdiyse eksigi tamamlar", async () => {
  const many = osm(Array.from({ length: 10 }, (_, i) => ({ name: `Yer ${i}`, tags: { tourism: "attraction" } })));
  const enough = makeDeps({ osm: many, wiki: WIKI_PAGES }, []);
  const full = await placesAgent(enough.deps, { city: "Paris", country: "France", interests: [] });
  assert.ok(full.places.length >= 8 && !full.places.some((p) => p.name === "Colosseum"));
  const few = makeDeps({ osm: osm([{ name: "Tour Eiffel", tags: { tourism: "attraction" } }]), wiki: WIKI_PAGES }, []);
  const r = await placesAgent(few.deps, { city: "Paris", country: "France", interests: [] });
  assert.equal(r.source, "openstreetmap");
  assert.ok(r.places.some((p) => p.name === "Tour Eiffel") && r.places.some((p) => p.name === "Colosseum"));
});

// ------------------------------------------------------------------ Sehir onbellegi

import { cacheKey, loadPlaceCache, savePlaceCache } from "../functions/_shared/agents/placecache.ts";

function fakeAdmin(row: Record<string, unknown> | null) {
  const upserts: unknown[] = [];
  const admin = {
    from: () => ({
      select: () => ({ eq: () => ({ maybeSingle: async () => ({ data: row, error: null }) }) }),
      upsert: async (v: unknown) => { upserts.push(v); return { error: null }; },
    }),
  };
  return { admin, upserts };
}

const CACHED_PLACES = Array.from({ length: 10 }, (_, i) => ({
  name: `Onbellek Yeri ${i}`, category: "tarihi yer", lat: CENTER.lat + i / 1000, lon: CENTER.lon, fee: { kind: "unknown" }, wellKnown: false,
})) as any[];

test("cacheKey: buyuk/kucuk harf ve bosluk fark etmez", () => {
  assert.equal(cacheKey(" Roma ", "ITALY"), cacheKey("roma", "italy"));
  assert.equal(cacheKey("  Paris ", " FRANCE"), "paris|france");
});

test("Onbellek: taze ve yeterli kayit kullanilir, eski ya da az kayit kullanilmaz", async () => {
  const now = Date.now();
  const fresh = fakeAdmin({ center: CENTER, places: CACHED_PLACES, fetched_at: new Date(now - 3600_000).toISOString() });
  assert.equal((await loadPlaceCache(fresh.admin, "Roma", "Italy", now))?.places.length, 10);
  const old = fakeAdmin({ center: CENTER, places: CACHED_PLACES, fetched_at: new Date(now - 40 * 24 * 3600_000).toISOString() });
  assert.equal(await loadPlaceCache(old.admin, "Roma", "Italy", now), null);
  const few = fakeAdmin({ center: CENTER, places: CACHED_PLACES.slice(0, 3), fetched_at: new Date(now).toISOString() });
  assert.equal(await loadPlaceCache(few.admin, "Roma", "Italy", now), null);
  assert.equal(await loadPlaceCache(fakeAdmin(null).admin, "Roma", "Italy", now), null);
});

test("Onbellek: yalniz yeterli ve gecerli kaynakli sonuc yazilir; hata plani bozmaz", async () => {
  const a = fakeAdmin(null);
  await savePlaceCache(a.admin, "Roma", "Italy", CENTER, CACHED_PLACES, "wikipedia");
  assert.equal(a.upserts.length, 1);
  await savePlaceCache(a.admin, "Roma", "Italy", CENTER, CACHED_PLACES.slice(0, 3), "wikipedia");
  await savePlaceCache(a.admin, "Roma", "Italy", CENTER, CACHED_PLACES, "saved");
  await savePlaceCache(a.admin, "Roma", "Italy", null, CACHED_PLACES, "openstreetmap");
  assert.equal(a.upserts.length, 1);
  await savePlaceCache({ from: () => { throw new Error("tablo yok"); } }, "Roma", "Italy", CENTER, CACHED_PLACES, "openstreetmap");
});

test("Onbellekten gelen mekanlarla plan yapilir: OSM/Vikipedi'ye hic sorulmaz", async () => {
  const { deps, fetchLog, trace } = makeDeps({}, [planResponse([{ title: "G1" }], [])]);
  const result = await orchestrate(deps, baseRequest({ cached: { center: CENTER, places: CACHED_PLACES } }));
  assert.ok(!fetchLog.some((u: string) => u.includes("overpass") || u.includes("wikipedia.org")));
  assert.equal((result.summary.places as any).source, "cache");
  assert.ok(trace.decisions.some((d: string) => d.includes("onbelleginden")));
});
