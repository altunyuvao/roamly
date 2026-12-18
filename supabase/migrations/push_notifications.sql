-- Roamly: yeni mesaj bildirimleri. HENUZ CALISTIRILMADI: Supabase SQL Editor'de kullanicinin onayiyla calistirilacak.
-- Icerik: (1) cihaz jetonlari tablosu ve iki fonksiyon, (2) messages tablosuna "yeni mesaj" tetikleyicisi.
-- Guvenlik: device_tokens'ta RLS acik ve politika yok -> kullanici tabloyu dogrudan okuyamaz/yazamaz;
-- yalnizca asagidaki iki fonksiyon (kendi jetonunu kaydet/sil) ve sunucudaki service_role erisir.

create table if not exists public.device_tokens (
  token text primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  platform text not null default 'android',
  updated_at timestamptz not null default now()
);
create index if not exists device_tokens_user_idx on public.device_tokens (user_id);

alter table public.device_tokens enable row level security;
revoke all on public.device_tokens from anon, authenticated;
grant all on public.device_tokens to service_role;

-- Telefon kendi jetonunu kaydeder. Ayni telefonda hesap degisirse jeton yeni kullaniciya gecer.
create or replace function public.register_device_token(p_token text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;
  if p_token is null or char_length(p_token) not between 20 and 400 then
    raise exception 'invalid token';
  end if;
  insert into public.device_tokens (token, user_id, updated_at)
  values (p_token, auth.uid(), now())
  on conflict (token) do update set user_id = auth.uid(), updated_at = now();
end;
$$;
revoke all on function public.register_device_token(text) from public, anon;
grant execute on function public.register_device_token(text) to authenticated;

-- Cikis yaparken telefon kendi jetonunu siler (baskasinin jetonunu silemez).
create or replace function public.unregister_device_token(p_token text)
returns void
language sql
security definer
set search_path = public
as $$
  delete from public.device_tokens where token = p_token and user_id = auth.uid();
$$;
revoke all on function public.unregister_device_token(text) from public, anon;
grant execute on function public.unregister_device_token(text) to authenticated;

-- ============ Yeni mesaj tetikleyicisi ============
-- messages'a satir eklenince send-push fonksiyonu cagrilir (Supabase'in resmi pg_net eklentisiyle, arka planda).
-- Gizli anahtar BURAYA YAZILMAZ (dosya GitHub'da): calistirirken yer tutucu gercek degerle degistirilir;
-- ayni deger Supabase Secrets'ta PUSH_WEBHOOK_SECRET olarak durur. Deger yalniz veritabani fonksiyonunun icinde kalir.
create extension if not exists pg_net with schema extensions;

create or replace function public.notify_new_message()
returns trigger
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  perform net.http_post(
    url := 'https://upyfocsgjtncvkwrekar.supabase.co/functions/v1/send-push',
    headers := jsonb_build_object('Content-Type', 'application/json', 'x-webhook-secret', '__WEBHOOK_SECRET__'),
    body := jsonb_build_object(
      'type', 'INSERT',
      'table', 'messages',
      'record', jsonb_build_object('sender_id', new.sender_id, 'recipient_id', new.recipient_id, 'body', new.body)
    ),
    timeout_milliseconds := 5000
  );
  return new;
exception when others then
  -- Bildirim gonderilemese bile mesaj kaydedilir.
  return new;
end;
$$;
revoke all on function public.notify_new_message() from public, anon, authenticated;

drop trigger if exists messages_push_notify on public.messages;
create trigger messages_push_notify
  after insert on public.messages
  for each row
  execute function public.notify_new_message();
