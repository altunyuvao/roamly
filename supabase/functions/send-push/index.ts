// Yeni mesaj eklenince veritabani webhook'u bu fonksiyonu cagirir; alicinin telefonlarina bildirim gonderir.
// Gizli degerler yalnizca Supabase Secrets'ta: FCM_SERVICE_ACCOUNT (Firebase servis hesabi JSON), PUSH_WEBHOOK_SECRET.
// "Verify JWT" bu fonksiyonda kapali olmali: webhook kullanici oturumu tasimaz, kimlik x-webhook-secret ile dogrulanir.
import { createClient } from "npm:@supabase/supabase-js@2";
import { displayName, getAccessToken, parseServiceAccount, safeEqual, sendToToken } from "../_shared/push.ts";

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "Geçersiz istek." }, 405);

  const secret = Deno.env.get("PUSH_WEBHOOK_SECRET") ?? "";
  if (!secret || !safeEqual(req.headers.get("x-webhook-secret") ?? "", secret)) return json({ error: "Yetkisiz." }, 401);

  const sa = parseServiceAccount(Deno.env.get("FCM_SERVICE_ACCOUNT"));
  if (!sa) return json({ error: "Bildirim servisi yapılandırılmamış." }, 503);

  let payload;
  try {
    payload = await req.json();
  } catch {
    return json({ error: "Geçersiz veri." }, 400);
  }
  const rec = payload?.record;
  if (payload?.type !== "INSERT" || payload?.table !== "messages" || !rec?.recipient_id || !rec?.sender_id) {
    return json({ skipped: true });
  }

  const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
    auth: { persistSession: false },
  });

  const { data: tokens } = await admin.from("device_tokens").select("token").eq("user_id", rec.recipient_id);
  if (!tokens || tokens.length === 0) return json({ sent: 0 });

  const { data: profile } = await admin.from("profiles").select("username, full_name").eq("id", rec.sender_id).maybeSingle();
  const msg = { partnerId: String(rec.sender_id), partnerName: displayName(profile), body: String(rec.body ?? "") };

  try {
    const accessToken = await getAccessToken(sa, fetch);
    if (!accessToken) return json({ error: "Bildirim servisine bağlanılamadı." }, 502);
    let sent = 0;
    const dead: string[] = [];
    for (const { token } of tokens as { token: string }[]) {
      const r = await sendToToken(sa, accessToken, token, msg, fetch);
      if (r === true) sent++;
      else if (r === "dead") dead.push(token);
    }
    if (dead.length > 0) await admin.from("device_tokens").delete().in("token", dead);
    return json({ sent, removed: dead.length });
  } catch {
    return json({ error: "Bildirim gönderilemedi." }, 502);
  }
});
