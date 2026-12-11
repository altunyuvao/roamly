-- Roamly: harcama takibi. Supabase panelindeki SQL Editor'de calistirildi.
create table if not exists public.trip_expenses (
  id uuid primary key default gen_random_uuid(),
  trip_id uuid not null references public.trips(id) on delete cascade,
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  amount numeric(12, 2) not null check (amount > 0),
  currency text not null check (currency in ('TRY', 'EUR', 'USD', 'GBP')),
  category text not null check (category in ('food', 'transport', 'stay', 'activity', 'shopping', 'other')),
  note text check (note is null or char_length(note) <= 200),
  spent_on date not null default current_date,
  created_at timestamptz not null default now()
);

create index if not exists trip_expenses_trip_id_idx on public.trip_expenses (trip_id);

alter table public.trip_expenses enable row level security;

create policy "expenses_select_own" on public.trip_expenses
  for select to authenticated using (user_id = auth.uid());

-- Yalnizca kendi seyahatine harcama ekleyebilir.
create policy "expenses_insert_own" on public.trip_expenses
  for insert to authenticated
  with check (
    user_id = auth.uid()
    and exists (select 1 from public.trips t where t.id = trip_id and t.user_id = auth.uid())
  );

create policy "expenses_delete_own" on public.trip_expenses
  for delete to authenticated using (user_id = auth.uid());

-- Uygulama kullanicisinin tabloya erisebilmesi icin (yeni tablolara otomatik verilmiyor).
grant select, insert, delete on public.trip_expenses to authenticated;
grant all on public.trip_expenses to service_role;
