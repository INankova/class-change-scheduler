export type Claims = { readonly sub: string; readonly role: string };

export function claimsIn(token: string): Claims {
  const payload = token.split(".")[1];
  if (payload === undefined) {
    throw new Error("this is not a token with claims in it");
  }
  const json = atob(payload.replace(/-/g, "+").replace(/_/g, "/"));
  const read = JSON.parse(json) as { sub?: unknown; role?: unknown };
  if (typeof read.sub !== "string" || typeof read.role !== "string") {
    throw new Error("this token says nothing about who it is for");
  }
  return { sub: read.sub, role: read.role };
}
