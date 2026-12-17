// Kullanici basina gunluk yapay zeka siniri. Sayac veritabaninda (consume_ai_quota) tutulur.
// Fonksiyon henuz kurulu degilse ya da cagri basarisiz olursa kullanici engellenmez (hata acik birakir).
export const QUOTA_MESSAGE = "Bugünkü yapay zekâ hakkın doldu. Yarın tekrar dene.";

// deno-lint-ignore no-explicit-any
export async function withinQuota(supabase: any, kind: "plan" | "assistant", limit: number): Promise<boolean> {
  try {
    const { data, error } = await supabase.rpc("consume_ai_quota", { p_kind: kind, p_limit: limit });
    if (error) return true;
    return data !== false;
  } catch {
    return true;
  }
}
