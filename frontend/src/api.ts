// API client and types for the Claim Location service.
// Author: Sai Pranava Rayaprolu

export type AddressStatus = "CONFIRMED" | "AMBIGUOUS" | "LOW_CONFIDENCE" | "NOT_FOUND";
export type ZoneStatus = "MATCHED" | "OUTSIDE" | "MANUAL_REFERRAL";

export interface LocateResponse {
  requestId: string;
  dataVersion: string;
  address: {
    input: string;
    status: AddressStatus;
    matched: string | null;
    confidence: number | null;
  };
  candidates: { address: string; confidence: number }[];
  location: { lat: number; lon: number } | null;
  zone: {
    status: ZoneStatus;
    id: string | null;
    name: string | null;
    reason: string;
    tiedZoneIds: string[];
  } | null;
  repairers: { id: string; name: string; distanceKm: number; phone: string | null }[];
}

export type Outcome =
  | { kind: "result"; data: LocateResponse }
  | { kind: "invalid"; messages: string[] }
  | { kind: "rateLimited" }
  | { kind: "unavailable"; requestId?: string };

const TIMEOUT_MS = 10_000;

export async function loadApiBaseUrl(): Promise<string> {
  const res = await fetch("/config.json", { cache: "no-store" });
  if (!res.ok) throw new Error("config.json missing");
  const config = (await res.json()) as { apiBaseUrl?: unknown };
  if (typeof config.apiBaseUrl !== "string" || !/^https?:\/\//.test(config.apiBaseUrl)) {
    throw new Error("apiBaseUrl invalid");
  }
  return config.apiBaseUrl.replace(/\/+$/, "");
}

export async function locate(baseUrl: string, address: string): Promise<Outcome> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  try {
    const res = await fetch(`${baseUrl}/v1/locate`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ address }),
      signal: controller.signal,
    });
    if (res.status === 200) return { kind: "result", data: (await res.json()) as LocateResponse };
    if (res.status === 400) {
      const body = (await res.json()) as { error?: { details?: string[]; message?: string } };
      return {
        kind: "invalid",
        messages: body.error?.details ?? [body.error?.message ?? "Invalid address."],
      };
    }
    if (res.status === 429) return { kind: "rateLimited" };
    return { kind: "unavailable", requestId: res.headers.get("X-Request-Id") ?? undefined };
  } catch {
    return { kind: "unavailable" };
  } finally {
    clearTimeout(timer);
  }
}
