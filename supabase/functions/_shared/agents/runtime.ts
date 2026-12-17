// Edge Function giris dosyalarinin ortak calisma zamani yardimcilari.

import { createGemini, createTrace } from "./deps.ts";
import type { Deps } from "./deps.ts";
import type { UserBudget } from "./types.ts";

export function createDeps(apiKey: string, maxGeminiCalls = 6): Deps {
  return {
    fetch: (url, init) => fetch(url, init),
    gemini: createGemini(apiKey, (url, init) => fetch(url, init), maxGeminiCalls),
    now: () => Date.now(),
    sleep: (ms) => new Promise((resolve) => setTimeout(resolve, ms)),
    trace: createTrace(),
  };
}

// deno-lint-ignore no-explicit-any
export async function loadUserBudgets(supabase: any, tripId: string): Promise<UserBudget[]> {
  try {
    const { data: budgets } = await supabase.from("trip_budgets").select("category, currency, amount").eq("trip_id", tripId);
    const { data: expenses } = await supabase.from("trip_expenses").select("category, currency, amount").eq("trip_id", tripId);
    const spent = (category: string, currency: string) =>
      ((expenses ?? []) as { category: string; currency: string; amount: number }[])
        .filter((e) => e.category === category && e.currency === currency)
        .reduce((sum, e) => sum + Number(e.amount), 0);
    return ((budgets ?? []) as { category: string; currency: string; amount: number }[]).map((b) => ({
      category: b.category,
      currency: b.currency,
      amount: Number(b.amount),
      spent: spent(b.category, b.currency),
    }));
  } catch {
    return [];
  }
}
