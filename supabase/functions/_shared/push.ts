// Yeni mesaj bildirimi (Firebase Cloud Messaging, HTTP v1). Saf mantik burada; ag ve anahtar disaridan verilir ki test edilebilsin.
// Mesaj metni ve jetonlar asla loglanmaz.

export type ServiceAccount = { project_id: string; client_email: string; private_key: string; token_uri?: string };
export type Fetch = (input: string, init?: RequestInit) => Promise<Response>;

export function parseServiceAccount(raw: string | undefined | null): ServiceAccount | null {
  try {
    const sa = JSON.parse(raw ?? "");
    if (typeof sa?.project_id === "string" && typeof sa?.client_email === "string" && typeof sa?.private_key === "string") return sa;
  } catch { /* gecersiz */ }
  return null;
}

const b64url = (data: ArrayBuffer | Uint8Array | string): string => {
  const bytes = typeof data === "string" ? new TextEncoder().encode(data) : new Uint8Array(data);
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

function pemToDer(pem: string): ArrayBuffer {
  const body = pem.replace(/-----[A-Z ]+-----/g, "").replace(/\s+/g, "");
  const bin = atob(body);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out.buffer;
}

/** Servis hesabi anahtariyla imzali JWT ile Google'dan kisa omurlu erisim jetonu alir. */
export async function getAccessToken(sa: ServiceAccount, fetchFn: Fetch, nowMs = Date.now()): Promise<string | null> {
  const iat = Math.floor(nowMs / 1000);
  const tokenUri = sa.token_uri ?? "https://oauth2.googleapis.com/token";
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = b64url(JSON.stringify({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: tokenUri,
    iat,
    exp: iat + 3600,
  }));
  const key = await crypto.subtle.importKey("pkcs8", pemToDer(sa.private_key), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(`${header}.${claim}`));
  const res = await fetchFn(tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: `${header}.${claim}.${b64url(sig)}` }),
  });
  if (!res.ok) return null;
  const json = await res.json();
  return typeof json?.access_token === "string" ? json.access_token : null;
}

export function previewBody(body: string, max = 120): string {
  const flat = String(body ?? "").replace(/\s+/g, " ").trim();
  return flat.length > max ? flat.slice(0, max - 1) + "…" : flat;
}

/** Gonderenin gorunen adi: kullanici adi, yoksa adin ilk kelimesi, yoksa "Gezgin" (my_conversations ile ayni kural). */
export function displayName(p: { username?: string | null; full_name?: string | null } | null | undefined): string {
  const u = p?.username?.trim();
  if (u) return u;
  const first = (p?.full_name ?? "").trim().split(/\s+/)[0];
  return first || "Gezgin";
}

/** Yalniz veri iceren mesaj: bildirimi uygulama kendisi olusturur (tiklayinca dogru sohbet acilsin). */
export function buildFcmMessage(token: string, msg: { partnerId: string; partnerName: string; body: string }) {
  return {
    message: {
      token,
      data: { partner_id: msg.partnerId, partner_name: msg.partnerName, body: previewBody(msg.body) },
      android: { priority: "HIGH" },
    },
  };
}

/** Tek bir jetona gonderir. true = gonderildi, "dead" = jeton artik gecersiz (silinmeli), false = gecici hata. */
export async function sendToToken(
  sa: ServiceAccount,
  accessToken: string,
  token: string,
  msg: { partnerId: string; partnerName: string; body: string },
  fetchFn: Fetch,
): Promise<true | "dead" | false> {
  const res = await fetchFn(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify(buildFcmMessage(token, msg)),
  });
  if (res.ok) return true;
  if (res.status === 404 || res.status === 400) {
    const text = await res.text().catch(() => "");
    if (/UNREGISTERED|NOT_FOUND|INVALID_ARGUMENT/.test(text)) return "dead";
  }
  return false;
}

/** Sabit sureli karsilastirma (webhook gizli anahtari icin). */
export function safeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}
