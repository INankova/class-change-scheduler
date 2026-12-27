const IN_FLIGHT = "class-change-scheduler.sign-in-in-flight";

function issuer(): string {
  return import.meta.env.VITE_OIDC_ISSUER ?? "";
}

function clientId(): string {
  return import.meta.env.VITE_OIDC_CLIENT_ID ?? "";
}

export type InFlight = { readonly verifier: string; readonly state: string;
                         readonly wanted: string };

export function anIssuerIsConfigured(): boolean {
  return issuer() !== "" && clientId() !== "";
}

export function redirectUri(): string {
  return new URL("/callback", globalThis.location.origin).toString();
}

function randomly(): string {
  const bytes = new Uint8Array(32);
  globalThis.crypto.getRandomValues(bytes);
  return base64Url(bytes.buffer);
}

export function base64Url(bytes: ArrayBuffer): string {
  const binary = String.fromCharCode(...new Uint8Array(bytes));
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export async function challengeFor(verifier: string): Promise<string> {
  const digest = await globalThis.crypto.subtle.digest("SHA-256",
    new TextEncoder().encode(verifier));
  return base64Url(digest);
}

export async function whereToSignIn(wanted: string): Promise<string> {
  const inFlight: InFlight = { verifier: randomly(), state: randomly(), wanted };
  globalThis.sessionStorage.setItem(IN_FLIGHT, JSON.stringify(inFlight));
  const asking = new URL(`${issuer()}/protocol/openid-connect/auth`);
  asking.searchParams.set("response_type", "code");
  asking.searchParams.set("client_id", clientId());
  asking.searchParams.set("redirect_uri", redirectUri());
  asking.searchParams.set("scope", "openid profile");
  asking.searchParams.set("state", inFlight.state);
  asking.searchParams.set("code_challenge", await challengeFor(inFlight.verifier));
  asking.searchParams.set("code_challenge_method", "S256");
  return asking.toString();
}

export function whatWasInFlight(): InFlight | null {
  const kept = globalThis.sessionStorage.getItem(IN_FLIGHT);
  return kept === null ? null : (JSON.parse(kept) as InFlight);
}

export function theSignInIsOver(): void {
  globalThis.sessionStorage.removeItem(IN_FLIGHT);
}

export class SignInFailed extends Error {
  constructor(readonly why: string) {
    super(why);
    this.name = "SignInFailed";
  }
}

export async function tokenFor(code: string, state: string): Promise<string> {
  const inFlight = whatWasInFlight();
  if (inFlight === null) {
    throw new SignInFailed("this sign-in did not start here");
  }
  if (inFlight.state !== state) {
    throw new SignInFailed("this answer belongs to a different sign-in");
  }
  const answer = await fetch(`${issuer()}/protocol/openid-connect/token`, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "authorization_code",
      code,
      client_id: clientId(),
      redirect_uri: redirectUri(),
      code_verifier: inFlight.verifier,
    }),
  });
  if (!answer.ok) {
    throw new SignInFailed("the university's sign-in would not give us a token");
  }
  const given = (await answer.json()) as { access_token?: string };
  if (given.access_token === undefined) {
    throw new SignInFailed("the answer carried no token");
  }
  return given.access_token;
}
