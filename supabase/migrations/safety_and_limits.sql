-- Roamly: guvenlik ve sinirlar. HENUZ CALISTIRILMADI: Supabase SQL Editor'de kullanicinin onayiyla calistirilacak.
-- Icerik: (1) engelleme, (2) sikayet, (3) hesap silme, (4) yapay zeka gunluk kullanim siniri,
--         (5) profil fotografi deposu. Her tabloda RLS acik.

-- ============ 1) Engelleme ============
create table if not exists public.user_blocks (
  blocker_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  blocked_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);

alter table public.user_blocks enable row level security;

create policy "blocks_select_own" on public.user_blocks
  for select to authenticated using (blocker_id = auth.uid());
create policy "blocks_insert_own" on public.user_blocks
  for insert to authenticated with check (blocker_id = auth.uid());
create policy "blocks_delete_own" on public.user_blocks
  for delete to authenticated using (blocker_id = auth.uid());

grant select, insert, delete on public.user_blocks to authenticated;
grant all on public.user_blocks to service_role;

-- Iki kisiden biri digerini engellediyse mesajlasma ve yol arkadasi gorunumu kapanir.
create or replace function public.is_blocked_between(a uuid, b uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.user_blocks
    where (blocker_id = a and blocked_id = b) or (blocker_id = b and blocked_id = a)
  );
$$;
revoke all on function public.is_blocked_between(uuid, uuid) from public, anon;
grant execute on function public.is_blocked_between(uuid, uuid) to authenticated;

-- Mesaj gonderme kuralina engel kontrolu eklenir (mevcut politika yeniden olusturulur).
drop policy if exists "messages_insert_buddy" on public.messages;
create policy "messages_insert_buddy" on public.messages
  for insert to authenticated
  with check (
    sender_id = auth.uid()
    and public.can_chat_with(recipient_id)
    and not public.is_blocked_between(auth.uid(), recipient_id)
  );

-- Konusma listesinde engelli kisiler gorunmez.
create or replace function public.my_conversations()
returns table (
  partner_id uuid,
  partner_name text,
  last_body text,
  last_at timestamptz,
  last_from_me boolean,
  unread int
)
language sql
stable
security definer
set search_path = public
as $$
  with mine as (
    select
      case when sender_id = auth.uid() then recipient_id else sender_id end as partner_id,
      body, created_at, sender_id, recipient_id, read_at
    from public.messages
    where (sender_id = auth.uid() or recipient_id = auth.uid())
      and not public.is_blocked_between(sender_id, recipient_id)
  ), last_msg as (
    select distinct on (partner_id) partner_id, body, created_at, sender_id
    from mine order by partner_id, created_at desc
  )
  select
    l.partner_id,
    coalesce(nullif(trim(p.username), ''), nullif(split_part(trim(coalesce(p.full_name, '')), ' ', 1), ''), 'Gezgin'),
    l.body,
    l.created_at,
    l.sender_id = auth.uid(),
    (select count(*)::int from mine x where x.partner_id = l.partner_id and x.recipient_id = auth.uid() and x.read_at is null)
  from last_msg l
  left join public.profiles p on p.id = l.partner_id
  order by l.created_at desc;
$$;
revoke all on function public.my_conversations() from public, anon;
grant execute on function public.my_conversations() to authenticated;

-- ============ 2) Sikayet ============
create table if not exists public.user_reports (
  id uuid primary key default gen_random_uuid(),
  reporter_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  reported_id uuid not null references auth.users(id) on delete cascade,
  reason text not null check (reason in ('spam', 'taciz', 'sahte', 'uygunsuz', 'diger')),
  details text check (details is null or char_length(details) <= 500),
  created_at timestamptz not null default now(),
  check (reporter_id <> reported_id)
);

alter table public.user_reports enable row level security;

-- Kullanici yalnizca sikayet ekleyebilir; baskasinin sikayetini okuyamaz (yalnizca yonetici/service_role).
create policy "reports_insert_own" on public.user_reports
  for insert to authenticated with check (reporter_id = auth.uid());

grant insert on public.user_reports to authenticated;
grant all on public.user_reports to service_role;

-- ============ 3) Hesabi ve verileri silme ============
-- Tum tablolar auth.users'a "on delete cascade" ile bagli: kullanici silinince seyahatler, mesajlar, giderler,
-- ilgi alanlari, engeller ve sikayetler de silinir.
create or replace function public.delete_my_account()
returns void
language plpgsql
security definer
set search_path = public, auth
as $$
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;
  delete from auth.users where id = auth.uid();
end;
$$;
revoke all on function public.delete_my_account() from public, anon;
grant execute on function public.delete_my_account() to authenticated;

-- ============ 4) Yapay zeka gunluk kullanim siniri ============
create table if not exists public.ai_usage (
  user_id uuid not null references auth.users(id) on delete cascade,
  day date not null default (now() at time zone 'utc')::date,
  kind text not null check (kind in ('plan', 'assistant', 'events')),
  used int not null default 0,
  primary key (user_id, day, kind)
);

alter table public.ai_usage enable row level security;
-- Politika yok: kullanici tabloyu dogrudan okuyamaz/yazamaz; yalnizca asagidaki fonksiyon uzerinden sayilir.

-- Hakki dusurur; hak kaldiysa true, limit dolduysa false doner. Edge Function kullanicinin kendi oturumuyla cagirir.
create or replace function public.consume_ai_quota(p_kind text, p_limit int)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare
  new_used int;
begin
  if auth.uid() is null then
    return false;
  end if;
  insert into public.ai_usage (user_id, day, kind, used)
  values (auth.uid(), (now() at time zone 'utc')::date, p_kind, 1)
  on conflict (user_id, day, kind)
  do update set used = public.ai_usage.used + 1
  returning used into new_used;
  if new_used > p_limit then
    -- Limit asildi: sayaci geri al ki sayi sismesin.
    update public.ai_usage set used = p_limit
    where user_id = auth.uid() and day = (now() at time zone 'utc')::date and kind = p_kind;
    return false;
  end if;
  return true;
end;
$$;
revoke all on function public.consume_ai_quota(text, int) from public, anon;
grant execute on function public.consume_ai_quota(text, int) to authenticated;

-- ============ 5) Profil fotografi deposu ============
insert into storage.buckets (id, name, public)
values ('avatars', 'avatars', true)
on conflict (id) do nothing;

-- Dosya yolu: <kullanici id>/avatar.jpg ; herkes okuyabilir, yalnizca sahibi yazabilir.
create policy "avatars_read" on storage.objects
  for select using (bucket_id = 'avatars');
create policy "avatars_insert_own" on storage.objects
  for insert to authenticated
  with check (bucket_id = 'avatars' and (storage.foldername(name))[1] = auth.uid()::text);
create policy "avatars_update_own" on storage.objects
  for update to authenticated
  using (bucket_id = 'avatars' and (storage.foldername(name))[1] = auth.uid()::text);
create policy "avatars_delete_own" on storage.objects
  for delete to authenticated
  using (bucket_id = 'avatars' and (storage.foldername(name))[1] = auth.uid()::text);
