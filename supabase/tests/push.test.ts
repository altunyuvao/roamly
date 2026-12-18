// Bildirim mantigi testleri: node --test supabase/tests/push.test.ts
import assert from "node:assert/strict";
import { generateKeyPairSync } from "node:crypto";
import test from "node:test";
import { buildFcmMessage, displayName, getAccessToken, parseServiceAccount, previewBody, safeEqual, sendToToken } from "../functions/_shared/push.ts";

function fakeSa() {
  const { privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const pem = privateKey.export({ type: "pkcs8", format: "pem" }) as string;
  return { project_id: "roamly-test", client_email: "svc@roamly-test.iam.gserviceaccount.com", private_key: pem };
}

test("parseServiceAccount: gecerli JSON'u alir, bozuk/eksik olani reddeder", () => {
  assert.ok(parseServiceAccount(JSON.stringify(fakeSa())));
  assert.equal(parseServiceAccount("bozuk"), null);
  assert.equal(parseServiceAccount(undefined), null);
  assert.equal(parseServiceAccount(JSON.stringify({ project_id: "x" })), null);
});

test("getAccessToken: imzali JWT ile token ister ve donen erisim jetonunu verir", async () => {
  const sa = fakeSa();
  let sent: URLSearchParams | null = null;
  const fetchFn = async (_u: string, init?: RequestInit) => {
    sent = init!.body as URLSearchParams;
    return new Response(JSON.stringify({ access_token: "ya29.test" }), { status: 200 });
  };
  const tok = await getAccessToken(sa, fetchFn, 1_700_000_000_000);
  assert.equal(tok, "ya29.test");
  const parts = sent!.get("assertion")!.split(".");
  assert.equal(parts.length, 3);
  const claim = JSON.parse(Buffer.from(parts[1], "base64url").toString());
  assert.equal(claim.iss, sa.client_email);
  assert.equal(claim.scope, "https://www.googleapis.com/auth/firebase.messaging");
  assert.equal(claim.exp - claim.iat, 3600);
  assert.equal(await getAccessToken(sa, async () => new Response("x", { status: 401 })), null);
});

test("previewBody: bosluklari toplar ve uzun metni keser", () => {
  assert.equal(previewBody("  merhaba \n  dunya "), "merhaba dunya");
  const long = previewBody("a".repeat(300));
  assert.equal(long.length, 120);
  assert.ok(long.endsWith("…"));
});

test("displayName: kullanici adi > adin ilk kelimesi > Gezgin", () => {
  assert.equal(displayName({ username: "ada.travels", full_name: "Ada Y" }), "ada.travels");
  assert.equal(displayName({ username: " ", full_name: "Ada Yilmaz" }), "Ada");
  assert.equal(displayName(null), "Gezgin");
});

test("buildFcmMessage: yalniz veri mesaji, yuksek oncelik, onizleme kisaltilir", () => {
  const m = buildFcmMessage("tok", { partnerId: "u1", partnerName: "Ada", body: "x".repeat(500) });
  assert.equal(m.message.token, "tok");
  assert.equal(m.message.android.priority, "HIGH");
  assert.equal(m.message.data.partner_id, "u1");
  assert.ok(m.message.data.body.length <= 120);
  assert.ok(!("notification" in m.message), "bildirimi uygulama olusturur");
});

test("sendToToken: basari, gecersiz jeton (silinmeli) ve gecici hata ayrilir", async () => {
  const sa = fakeSa();
  const msg = { partnerId: "u1", partnerName: "Ada", body: "selam" };
  const mk = (status: number, text = "") => async () => new Response(text, { status });
  assert.equal(await sendToToken(sa, "at", "t", msg, mk(200)), true);
  assert.equal(await sendToToken(sa, "at", "t", msg, mk(404, '{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}')), "dead");
  assert.equal(await sendToToken(sa, "at", "t", msg, mk(500)), false);
  assert.equal(await sendToToken(sa, "at", "t", msg, mk(429)), false);
});

test("safeEqual: yalniz birebir ayni metin gecer", () => {
  assert.ok(safeEqual("abc", "abc"));
  assert.ok(!safeEqual("abc", "abd"));
  assert.ok(!safeEqual("abc", "abcd"));
});
