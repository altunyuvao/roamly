// Ajanlarin dis dunyaya erisimi tek yerden gecer; testlerde bu bagimliliklarin yerine sahtesi konur.

export type FetchLike = (url: string, init?: RequestInit) => Promise<Response>;

export class GeminiError extends Error {
  status: number;
  constructor(status: number) {
    super(`Gemini ${status}`);
    this.status = status;
  }
}

/** Gemini istemcisi. Anahtar yalnizca burada bulunur ve asla loglanmaz. */
export type GeminiClient = {
  /** Yapilandirilmis JSON istegi; ham metni dondurur. */
  json(prompt: string, schema: Record<string, unknown>, opts?: { temperature?: number; maxTokens?: number; system?: string; contents?: unknown[] }): Promise<string>;
  /** Cagri sayaci (gereksiz istekleri sinirlamak icin). */
  readonly calls: number;
};

/** Kendi cagri sinirimiz asildiginda kullanilan sahte durum kodu (429 kota hatasiyla karismasin). */
export const CALL_LIMIT_STATUS = 599;

const GEMINI_MODEL = "gemini-3.1-flash-lite";
const GEMINI_URL = `https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_MODEL}:generateContent`;

export function createGemini(apiKey: string, fetchFn: FetchLike = fetch, maxCalls = 6): GeminiClient {
  let calls = 0;
  return {
    get calls() {
      return calls;
    },
    async json(prompt, schema, opts = {}) {
      if (calls >= maxCalls) throw new GeminiError(CALL_LIMIT_STATUS); // kendi cagri sinirimiz
      calls++;
      const body: Record<string, unknown> = {
        contents: opts.contents ?? [{ parts: [{ text: prompt }] }],
        generationConfig: {
          temperature: opts.temperature ?? 0.5,
          maxOutputTokens: opts.maxTokens ?? 6000,
          responseMimeType: "application/json",
          responseSchema: schema,
        },
      };
      if (opts.system) body.systemInstruction = { parts: [{ text: opts.system }] };
      const res = await fetchFn(GEMINI_URL, {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-goog-api-key": apiKey },
        body: JSON.stringify(body),
        signal: AbortSignal.timeout(40_000),
      });
      if (!res.ok) throw new GeminiError(res.status); // yalnizca durum kodu; govde/anahtar loglanmaz
      const result = await res.json();
      const text = result.candidates?.[0]?.content?.parts
        ?.map((part: { text?: string }) => part.text ?? "")
        .join("\n")
        .trim();
      if (!text) throw new GeminiError(502);
      return text;
    },
  };
}

export type Deps = {
  fetch: FetchLike;
  gemini: GeminiClient;
  now: () => number;
  sleep: (ms: number) => Promise<void>;
  trace: Trace;
};

// ---- Guvenli iz kaydi

export type TraceEvent = {
  agent: string;
  task: string;
  status: "ok" | "skipped" | "failed" | "retry";
  ms: number;
  /** Kisa, hassas olmayan ozet (anahtar, token, kullanici bilgisi yok). */
  result?: string;
  /** Geri bildirim bir ajana gonderildiyse hangisine. */
  feedbackTo?: string;
};

export type Trace = {
  events: TraceEvent[];
  decisions: string[];
  record(e: TraceEvent): void;
  decide(text: string): void;
};

export function createTrace(log: (line: string) => void = (l) => console.log(l)): Trace {
  const events: TraceEvent[] = [];
  const decisions: string[] = [];
  return {
    events,
    decisions,
    record(e) {
      events.push(e);
      log(JSON.stringify({ t: "agent", ...e }));
    },
    decide(text) {
      decisions.push(text);
      log(JSON.stringify({ t: "decision", text }));
    },
  };
}

/** Bir ajan gorevini calistirir, suresini ve sonucunu iz kaydina yazar. */
export async function traced<T>(
  deps: Pick<Deps, "trace" | "now">,
  agent: string,
  task: string,
  fn: () => Promise<T> | T,
  summarize: (value: T) => string = () => "",
): Promise<T> {
  const start = deps.now();
  try {
    const value = await fn();
    deps.trace.record({ agent, task, status: "ok", ms: deps.now() - start, result: summarize(value) });
    return value;
  } catch (error) {
    // Yalnizca hata turu/durumu yazilir; mesajda gizli veri olmasin diye govde eklenmez.
    const status = error instanceof GeminiError ? `gemini ${error.status}` : "error";
    deps.trace.record({ agent, task, status: "failed", ms: deps.now() - start, result: status });
    throw error;
  }
}
