-- Roamly: sehir basina mekan onbellegi. HENUZ CALISTIRILMADI: Supabase SQL Editor'de kullanicinin onayiyla calistirilacak.
-- Amac: OpenStreetMap/Vikipedi'den bir kez alinan gercek mekanlar saklanir; ayni sehir icin sonraki planlar
-- bu servislere sorulmadan hizlica ve OSM kapaliyken bile yapilir.
-- Guvenlik: RLS acik ve HIC politika yok -> uygulama kullanicilari tabloyu okuyamaz/yazamaz.
-- Yalnizca Edge Function'in service_role anahtari (RLS'i asar) okur ve yazar; boylece kimse sahte mekan ekleyemez.

create table if not exists public.place_cache (
  city_key text primary key,              -- "sehir|ulke", kucuk harf
  center jsonb not null,                  -- {"lat":..,"lon":..}
  places jsonb not null,                  -- dogrulanmis mekan listesi
  source text not null check (source in ('openstreetmap', 'wikipedia', 'client')),
  fetched_at timestamptz not null default now(),
  check (jsonb_typeof(places) = 'array')
);

alter table public.place_cache enable row level security;

revoke all on public.place_cache from anon, authenticated;
grant all on public.place_cache to service_role;
