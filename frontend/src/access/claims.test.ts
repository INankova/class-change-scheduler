import { describe, expect, it } from "vitest";
import { claimsIn } from "./claims";

function aTokenSaying(payload: unknown): string {
  const part = (o: unknown) => btoa(JSON.stringify(o))
    .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  return `${part({ alg: "RS256" })}.${part(payload)}.not-a-signature`;
}

describe("what a token says about its bearer", () => {
  it("reads the subject and the role out of it", () => {
    expect(claimsIn(aTokenSaying({ sub: "a-person", role: "instructor" })))
      .toEqual({ sub: "a-person", role: "instructor" });
  });

  it("refuses a token that says nothing about who it is for", () => {
    expect(() => claimsIn(aTokenSaying({ iss: "someone" })))
      .toThrow("this token says nothing about who it is for");
  });

  it("refuses something that is not a token at all", () => {
    expect(() => claimsIn("not-a-token")).toThrow();
  });
});
