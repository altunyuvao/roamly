// Roamly multi-agent: ajanlar arasinda tasinan butun yapilandirilmis veri sozlesmeleri.
// Not: bu dosyalar hem Deno (Supabase Edge) hem Node (testler) ile calisir; yalnizca silinebilir (erasable)
// TypeScript sozdizimi kullanilir (enum / parametre ozelligi yok).

export type LatLon = { lat: number; lon: number };

export type TripInfo = {
  id: string;
  destination_city: string;
  destination_country: string;
  start_date: string;
  end_date: string;
  budget_preference: string;
  notes: string | null;
};

/** Kullanicinin bir kategori icin belirledigi butce ve o kategoride harcadigi tutar. */
export type UserBudget = { category: string; currency: string; amount: number; spent: number };

// ---- Places Agent ciktisi

export type FeeInfo = "yes" | "no" | "unknown";

/** OpenStreetMap'ten gelen, dogrulanmis mekan. Koordinat yalnizca kaynaktan gelir. */
export type VerifiedPlace = {
  name: string;
  category: string;
  lat: number;
  lon: number;
  fee: FeeInfo;
  /** Wikipedia/Wikidata gibi ek dogrulama isareti var mi. */
  wellKnown: boolean;
};

export type PlacesResult = {
  places: VerifiedPlace[];
  /** "openstreetmap": sunucu aradi; "client": telefon OSM'den alip gonderdi; "saved": kayitli plandan; "none": bulunamadi. */
  source: "openstreetmap" | "wikipedia" | "client" | "saved" | "cache" | "none";
  center: LatLon | null;
  /** Aramanin yaricapi (metre); Orchestrator seyrek sonucta genis arama ister. */
  radiusM: number;
  /** Hangi ilgi alanlari sorguya yansidi. */
  interestsUsed: string[];
  /** OpenStreetMap hicbir sunucudan cevap vermedi (Orchestrator bos yere genis aramayi tekrarlamaz). */
  overpassFailed?: boolean;
};

// ---- Planner ciktisi

export type PlannedPlace = { name: string; local_name: string; category: string; day: number | null };

export type PlanDay = {
  day: number;
  title: string;
  morning: string[];
  afternoon: string[];
  evening: string[];
  notes: string[];
};

export type PlanJson = { overview: string[]; days: PlanDay[]; planned: PlannedPlace[] };

// ---- Ajanlar arasi geri bildirim

export type AgentName = "orchestrator" | "places" | "budget" | "planner" | "validator" | "geocoder" | "assistant";

/** Bir ajanin digerine gonderdigi yapilandirilmis geri bildirim. */
export type Feedback = {
  from: AgentName;
  to: AgentName;
  severity: "error" | "warning";
  code: string;
  message: string;
  /** Sorun belirli bir gunle ilgiliyse gun numarasi. */
  day?: number;
  /** Planner'a somut bir cozum onerisi (ornegin alternatif mekanlar). */
  suggestion?: string;
};

// ---- Budget Agent

export type BudgetLevel = "low" | "medium" | "high";

export type BudgetPlan = {
  level: BudgetLevel;
  /** Planner istemine giren yonlendirmeler. */
  guidance: string[];
  /** Gunluk en fazla ucretli ana aktivite sayisi. */
  maxPaidPerDay: number;
  /** Kullanicinin kendi bütcesi asildigi icin seviye dusuruldu mu. */
  downgraded: boolean;
};

export type BudgetReview = {
  ok: boolean;
  perDay: { day: number; paid: number; free: number }[];
  feedback: Feedback[];
  /** Planner'a alternatif olarak onerilen ucretsiz/ucuz dogrulanmis mekanlar. */
  alternatives: VerifiedPlace[];
};

// ---- Validator

export type Validation = {
  issues: Feedback[];
  warnings: Feedback[];
  /** Dogrulanmis kaynaklarda bulunamayan mekan adlari. */
  unverified: string[];
};

// ---- Geocoder

export type MapPlace = { name: string; category: string; lat: number; lon: number; day?: number | null };

export type GeocodeResult = {
  places: MapPlace[];
  /** Koordinati bulunamayan mekanlar (uygulama telefonda tekrar dener). */
  unplaced: PlannedPlace[];
  /** Sunucu tarafinda Photon ile kac mekan arandi / bulundu. */
  lookups: { tried: number; found: number };
};

// ---- Orchestrator

export type Mode = "plan" | "day" | "propose";

export type PlanRequest = {
  mode: Mode;
  trip: TripInfo;
  interests: string[];
  userBudgets: UserBudget[];
  /** Tek gun / oneri modunda: hangi gun. */
  day?: number;
  instruction?: string;
  /** Kayitli plan (day / propose modlari). */
  saved?: SavedPlan | null;
  /** Oneri modunda gecici olarak degistirilen ayarlar. */
  overrides?: { budgetLevel?: BudgetLevel; extraInterests?: string[]; avoidPlace?: string };
  /** Telefonun OpenStreetMap'ten aldigi ham mekan ogeleri (sunucudan OSM'e erisim guvenilir degil). */
  osm?: { center: LatLon; elements: OsmElement[] };
  /** Sunucunun sehir onbellegindeki dogrulanmis mekanlar (varsa OSM/Vikipedi'ye hic sorulmaz). */
  cached?: { center: LatLon; places: VerifiedPlace[] };
};

/** OpenStreetMap ogesinin ihtiyac duyulan alanlari. */
export type OsmElement = {
  lat?: number;
  lon?: number;
  center?: { lat: number; lon: number };
  tags?: Record<string, string>;
};

export type SavedPlan = {
  overview?: string[];
  days?: PlanDay[];
  warnings?: string[];
  places?: MapPlace[];
  unplaced?: PlannedPlace[];
  center?: LatLon | null;
  /** Plan olusturulurken kullanilan dogrulanmis mekanlar; gun yenileme ve asistan bunlari tekrar kullanir. */
  reference_places?: VerifiedPlace[];
};

export type OrchestratorResult = {
  /** Kullaniciya gosterilecek duz metin. */
  text: string;
  /** Yapilandirilmis plan (harita, uyarilar dahil); JSON uretilemezse null. */
  planJson: Record<string, unknown> | null;
  warnings: string[];
  summary: Record<string, unknown>;
};
