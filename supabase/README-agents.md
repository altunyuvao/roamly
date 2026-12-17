# Roamly Multi-Agent Mimarisi

Ajanlar `supabase/functions/_shared/agents/` altında ayrı TypeScript modülleridir. Edge Function giriş dosyaları
(`generate-trip-plan/index.ts`, `trip-assistant/index.ts`) yalnızca HTTP ve veritabanı okuma katmanıdır.

| Ajan | Dosya | Gemini | Araçlar |
|---|---|---|---|
| Orchestrator | `orchestrator.ts` | hayır (karar kuralları) | diğer ajanlar, zaman ve çağrı bütçesi |
| Places | `places.ts` | hayır | Open-Meteo, Overpass (OpenStreetMap) |
| Budget | `budget.ts` | hayır | kural motoru, OSM ücret etiketi |
| Planner | `planner.ts` | **evet** | Gemini (JSON şema) |
| Validator | `validator.ts` | hayır | kural motoru |
| Geocoder | `geocoder.ts` | hayır | OSM listesi, Photon |
| Trip Assistant | `assistant.ts` | **evet** | Gemini + Orchestrator |

Yardımcılar: `types.ts` (ajanlar arası JSON sözleşmeleri), `deps.ts` (Gemini istemcisi, güvenli iz kaydı),
`names.ts` (mekan adı eşleştirme), `runtime.ts` (Edge Function ortak kodu).

## İletişim
Ajanlar yapılandırılmış JSON ile haberleşir. Validator ve Budget, Planner'a `Feedback`
(`from`, `to`, `severity`, `code`, `message`, `day`, `suggestion`) gönderir. Orchestrator geri bildirimi Planner
istemine ekler; en fazla `MAX_REVISIONS = 2` düzeltme turu yapılır.

## Orchestrator kararları (iz kaydında `decision` olarak görünür)
D1 mod yönlendirme · D2 seyrek mekan → geniş yarıçapla Places'i yeniden çalıştır · D3 Planner başarısız → bir kez
tekrar, olmazsa düz metin yedeği · D4/D5 geri bildirim döngüsü, yalnızca sorunlu günleri hedefli düzeltme ·
D6 düzeltme daha kötüyse eski planı koru · D7 süre/Gemini çağrı sınırı · D8 şehir merkezi yoksa Geocoder atlanır.

## Trip Assistant
Tek Gemini çağrısı hem cevabı hem `action` alanını üretir. Plan değiştirme isteği Orchestrator'a (`propose` modu)
gider ve sonuç `proposal` olarak döner. **Sunucu hiçbir şey kaydetmez**; uygulama "Uygula / Vazgeç" gösterir ve
yalnızca kullanıcı onaylarsa kaydeder.

## Testler
```
node --test supabase/tests/agents.test.ts
```
Node 22.18+ gerekir (TypeScript'i doğrudan çalıştırır). Gerçek ağ, Supabase veya Gemini anahtarı kullanılmaz.

## Dağıtım (otomatik yapılmaz)
Supabase CLI ile (`_shared` klasörü fonksiyonla birlikte yüklenir):
```
supabase functions deploy generate-trip-plan
supabase functions deploy trip-assistant
```
Panelden tek dosya yüklemek için paket üretilir (çıktı `supabase/dist/`, git'e eklenmez):
```
npx esbuild supabase/functions/generate-trip-plan/index.ts --bundle --format=esm --platform=neutral --target=es2022 "--external:npm:*" --outfile=supabase/dist/generate-trip-plan.js
npx esbuild supabase/functions/trip-assistant/index.ts --bundle --format=esm --platform=neutral --target=es2022 "--external:npm:*" --outfile=supabase/dist/trip-assistant.js
```
Gemini anahtarı yalnızca Supabase Secrets'ta (`GEMINI_API_KEY`) tutulur; kodda veya loglarda yer almaz.
