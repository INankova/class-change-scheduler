import { afterEach, describe, expect, it, vi } from "vitest";
import {
  anIssuerIsConfigured, challengeFor, SignInFailed, theSignInIsOver, tokenFor,
  whatWasInFlight, whereToSignIn,
} from "./oidc";

const ISSUER = "https://sign-in.example.edu/realms/university";

function anIssuerIsThere() {
  vi.stubEnv("VITE_OIDC_ISSUER", ISSUER);
  vi.stubEnv("VITE_OIDC_CLIENT_ID", "class-change-scheduler");
}

describe("asking the university who someone is", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("knows whether this build has an issuer to ask at all", () => {
    expect(anIssuerIsConfigured()).toBe(false);

    anIssuerIsThere();

    expect(anIssuerIsConfigured()).toBe(true);
  });

  it("derives the challenge the way the specification's own example does", async () => {
    const verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";

    expect(await challengeFor(verifier))
      .toBe("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
  });

  it("sends the challenge and keeps the verifier here, never the other way round",
    async () => {
      anIssuerIsThere();

      const there = new URL(await whereToSignIn("/announcements/7/delivery"));
      const kept = whatWasInFlight();

      expect(there.origin + there.pathname)
        .toBe(`${ISSUER}/protocol/openid-connect/auth`);
      expect(there.searchParams.get("code_challenge_method")).toBe("S256");
      expect(there.searchParams.get("response_type")).toBe("code");
      expect(there.searchParams.get("state")).toBe(kept?.state);
      expect(there.searchParams.get("code_challenge"))
        .toBe(await challengeFor(kept?.verifier ?? ""));
      expect(there.toString()).not.toContain(kept?.verifier ?? "no verifier was kept");
    });

  it("remembers where they were trying to go", async () => {
    anIssuerIsThere();

    await whereToSignIn("/announcements/7/delivery");

    expect(whatWasInFlight()?.wanted).toBe("/announcements/7/delivery");
  });

  it("refuses an answer that belongs to a different sign-in", async () => {
    anIssuerIsThere();
    await whereToSignIn("/week");

    await expect(tokenFor("a-code", "a-state-nobody-here-asked-for"))
      .rejects.toThrow(SignInFailed);
  });

  it("refuses an answer when no sign-in started here", async () => {
    anIssuerIsThere();
    theSignInIsOver();

    await expect(tokenFor("a-code", "a-state")).rejects.toThrow(SignInFailed);
  });

  it("trades the code for a token and proves it is the one who asked", async () => {
    anIssuerIsThere();
    await whereToSignIn("/week");
    const state = whatWasInFlight()?.state ?? "";
    const verifier = whatWasInFlight()?.verifier ?? "";
    const asked = vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(
      JSON.stringify({ access_token: "a.b.c" }),
      { status: 200, headers: { "Content-Type": "application/json" } }));

    expect(await tokenFor("a-code", state)).toBe("a.b.c");

    const sent = new URLSearchParams(
      (asked.mock.calls[0]?.[1] as RequestInit).body as string);
    expect(sent.get("grant_type")).toBe("authorization_code");
    expect(sent.get("code")).toBe("a-code");
    expect(sent.get("code_verifier")).toBe(verifier);
  });

  it("says so plainly when the issuer will not give a token", async () => {
    anIssuerIsThere();
    await whereToSignIn("/week");
    const state = whatWasInFlight()?.state ?? "";
    vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response("no", { status: 400 }));

    await expect(tokenFor("a-code", state)).rejects.toThrow(SignInFailed);
  });
});
