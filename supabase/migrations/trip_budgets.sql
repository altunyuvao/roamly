-- Roamly: kategori basina seyahat butcesi (ornegin yemek icin 50 EUR). Supabase SQL Editor'de calistirildi.
create table if not exists public.trip_budgets (
  trip_id uuid not null references public.trips(id) on delete cascade,
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  category text not null check (category in ('food', 'transport', 'stay', 'activity', 'shopping', 'other')),
  currency text not null check (currency in ('TRY', 'EUR', 'USD', 'GBP')),
  amount numeric(12, 2) not null check (amount > 0),
  updated_at timestamptz not null default now(),
  primary key (trip_id, category)
);

alter table public.trip_budgets enable row level security;

create policy "budgets_select_own" on public.trip_budgets
  for select to authenticated using (user_id = auth.uid());

create policy "budgets_insert_own" on public.trip_budgets
  for insert to authenticated
  with check (
    user_id = auth.uid()
    and exists (select 1 from public.trips t where t.id = trip_id and t.user_id = auth.uid())
  );

create policy "budgets_update_own" on public.trip_budgets
  for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy "budgets_delete_own" on public.trip_budgets
  for delete to authenticated using (user_id = auth.uid());

-- Yeni tablolara otomatik izin verilmiyor.
grant select, insert, update, delete on public.trip_budgets to authenticated;
grant all on public.trip_budgets to service_role;
