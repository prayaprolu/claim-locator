import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { App } from "./App";
import type { LocateResponse } from "./api";
import { validateAddress } from "./validation";

const base: LocateResponse = {
  requestId: "r1",
  dataVersion: "v",
  address: {
    input: "x",
    status: "CONFIRMED",
    matched: "1 Queen Street, Auckland Central, Auckland",
    confidence: 1,
  },
  candidates: [],
  location: { lat: -36.8441, lon: 174.7676 },
  zone: {
    status: "MATCHED",
    id: "CEN",
    name: "Central Auckland",
    reason: "SINGLE_ZONE",
    tiedZoneIds: [],
  },
  repairers: [
    { id: "R005", name: "Queen St Motor Body", distanceKm: 0.62, phone: "+64 9 000 0105" },
  ],
};

function mockFetch(status: number, body: unknown) {
  const fn = vi
    .fn()
    .mockResolvedValue(
      new Response(JSON.stringify(body), { status, headers: { "X-Request-Id": "req-9" } }),
    );
  vi.stubGlobal("fetch", fn);
  return fn;
}

async function searchFor(text: string) {
  render(<App apiBaseUrl="https://api.example" />);
  const input = screen.getByLabelText("Incident street address");
  await userEvent.type(input, text);
  await userEvent.keyboard("{Enter}"); // keyboard only
}

afterEach(() => vi.unstubAllGlobals());

describe("validation", () => {
  it("requires a street number and safe characters", () => {
    expect(validateAddress("")).toMatch(/Enter the street address/);
    expect(validateAddress("Queen Street")).toMatch(/street number/);
    expect(validateAddress("1 <script>")).toMatch(/only/);
    expect(validateAddress("1 Tī Rākau Drive")).toBeNull();
  });
});

describe("App", () => {
  it("shows a field error without calling the API", async () => {
    const fetch = mockFetch(200, base);
    await searchFor("Queen Street");
    expect(screen.getByText(/Include the street number/)).toBeInTheDocument();
    expect(screen.getByLabelText("Incident street address")).toHaveAttribute(
      "aria-invalid",
      "true",
    );
    expect(fetch).not.toHaveBeenCalled();
  });

  it("shows the matched zone and repairers", async () => {
    mockFetch(200, base);
    await searchFor("1 Queen Street, Auckland");
    expect(await screen.findByText("Central Auckland (CEN)")).toBeInTheDocument();
    expect(screen.getByText("Queen St Motor Body")).toBeInTheDocument();
    expect(screen.getByText("0.6 km away")).toBeInTheDocument();
  });

  it("asks the customer to choose when the address is ambiguous, then searches the choice", async () => {
    const fetch = mockFetch(200, {
      ...base,
      address: { input: "1 Queen St", status: "AMBIGUOUS", matched: null, confidence: 0.5 },
      candidates: [{ address: "1 Queen Street, Waiuku", confidence: 0.5 }],
      location: null,
      zone: null,
      repairers: [],
    });
    await searchFor("1 Queen St");
    await userEvent.click(await screen.findByRole("button", { name: "1 Queen Street, Waiuku" }));
    expect(JSON.parse(fetch.mock.calls[1][1].body)).toEqual({ address: "1 Queen Street, Waiuku" });
  });

  it("shows not found", async () => {
    mockFetch(200, {
      ...base,
      address: { input: "x", status: "NOT_FOUND", matched: null, confidence: null },
      location: null,
      zone: null,
      repairers: [],
    });
    await searchFor("999 Nowhere Road");
    expect(await screen.findByText(/couldn.t find that address/)).toBeInTheDocument();
  });

  it.each([
    ["OUTSIDE", /Outside our repair network/],
    ["MANUAL_REFERRAL", /specialist will arrange/],
  ])("shows the %s state", async (status, text) => {
    mockFetch(200, {
      ...base,
      zone: { ...base.zone, status, id: null, name: null },
      repairers: [],
    });
    await searchFor("1 Lambton Quay, Wellington");
    expect(await screen.findByText(text)).toBeInTheDocument();
  });

  it("shows service unavailable with a reference", async () => {
    mockFetch(503, { error: { code: "SERVICE_UNAVAILABLE" } });
    await searchFor("1 Queen Street");
    expect(await screen.findByText("Service unavailable")).toBeInTheDocument();
    expect(screen.getByText("Reference: req-9")).toBeInTheDocument();
  });

  it("shows rate limiting", async () => {
    mockFetch(429, {});
    await searchFor("1 Queen Street");
    expect(await screen.findByText("Too many searches")).toBeInTheDocument();
  });

  it("renders data as text, never as HTML", async () => {
    mockFetch(200, {
      ...base,
      repairers: [{ id: "X", name: "<img src=x onerror=alert(1)>", distanceKm: 1, phone: null }],
    });
    await searchFor("1 Queen Street");
    expect(await screen.findByText("<img src=x onerror=alert(1)>")).toBeInTheDocument();
    expect(document.querySelector("img")).toBeNull();
  });
});
