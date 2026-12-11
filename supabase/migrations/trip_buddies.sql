-- Roamly: yol arkadasi eslestirme. Supabase panelindeki SQL Editor'de calistirildi.
-- Kullanici seyahatinde "yol arkadasi ariyorum" derse hem gorunur hem baskalarini gorebilir.
alter table public.trips add column if not exists looking_for_buddy boolean not null default false;

create or replace function public.find_trip_buddies(p_trip_id uuid)
returns table (
  buddy_user_id uuid,
  display_name text,
  travel_style text,
  city text,
  bio text,
  trip_start date,
  trip_end date,
  overlap_days int,
  shared_interests text[]
)
language sql
stable
security definer
set search_path = public
as $$
  select * from (
    select
      o.user_id as buddy_user_id,
      coalesce(
        nullif(trim(p.username), ''),
        nullif(split_part(trim(coalesce(p.full_name, '')), ' ', 1), ''),
        'Gezgin'
      ) as display_name,
      p.travel_style,
      p.city,
      p.bio,
      o.start_date as trip_start,
      o.end_date as trip_end,
      (least(o.end_date, m.end_date) - greatest(o.start_date, m.start_date) + 1)::int as overlap_days,
      coalesce((
        select array_agg(ui.interest_key order by ui.interest_key)
        from public.user_interests ui
        where ui.user_id = o.user_id
          and ui.interest_key in (select mi.interest_key from public.user_interests mi where mi.user_id = m.user_id)
      ), '{}') as shared_interests
    from public.trips m
    join public.trips o
      on o.user_id <> m.user_id
     and o.looking_for_buddy
     and lower(trim(o.destination_city)) = lower(trim(m.destination_city))
     and lower(trim(o.destination_country)) = lower(trim(m.destination_country))
     and o.start_date <= m.end_date
     and o.end_date >= m.start_date
    left join public.profiles p on p.id = o.user_id
    where m.id = p_trip_id
      and m.user_id = auth.uid()
      and m.looking_for_buddy
  ) found
  order by overlap_days desc, cardinality(shared_interests) desc
  limit 30;
$$;

revoke all on function public.find_trip_buddies(uuid) from public, anon;
grant execute on function public.find_trip_buddies(uuid) to authenticated;
