-- Roamly: yol arkadaslari arasinda mesajlasma. Supabase SQL Editor'de calistirildi.
-- Yalnizca birbirini "yol arkadasi" olarak gorebilen (ayni sehir, cakisan tarih, ikisi de acik) iki kisi yazisabilir.

create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  sender_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  recipient_id uuid not null references auth.users(id) on delete cascade,
  body text not null check (char_length(btrim(body)) between 1 and 1000),
  created_at timestamptz not null default now(),
  read_at timestamptz,
  check (sender_id <> recipient_id)
);

create index if not exists messages_pair_idx on public.messages (sender_id, recipient_id, created_at desc);
create index if not exists messages_recipient_idx on public.messages (recipient_id, created_at desc);

-- Cagiran kisi ile "other" birbirinin yol arkadasi mi?
create or replace function public.can_chat_with(other uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1
    from public.trips m
    join public.trips o
      on o.user_id = other
     and o.looking_for_buddy
     and lower(trim(o.destination_city)) = lower(trim(m.destination_city))
     and lower(trim(o.destination_country)) = lower(trim(m.destination_country))
     and o.start_date <= m.end_date
     and o.end_date >= m.start_date
    where m.user_id = auth.uid() and m.looking_for_buddy
  );
$$;

alter table public.messages enable row level security;

create policy "messages_select_own" on public.messages
  for select to authenticated
  using (sender_id = auth.uid() or recipient_id = auth.uid());

create policy "messages_insert_buddy" on public.messages
  for insert to authenticated
  with check (sender_id = auth.uid() and public.can_chat_with(recipient_id));

-- Alici yalnizca kendi gelen mesajlarini "okundu" yapabilir.
create policy "messages_update_recipient" on public.messages
  for update to authenticated
  using (recipient_id = auth.uid()) with check (recipient_id = auth.uid());

revoke all on function public.can_chat_with(uuid) from public, anon;
grant execute on function public.can_chat_with(uuid) to authenticated;
grant select, insert, update on public.messages to authenticated;
grant all on public.messages to service_role;

-- Konusma listesi: her kisiyle son mesaj + okunmamis sayisi.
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
    where sender_id = auth.uid() or recipient_id = auth.uid()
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
