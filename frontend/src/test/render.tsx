import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import type { RenderResult } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import type { ReactNode } from "react";
import { AccessProvider, sessionFrom } from "../access/access";
import type { WhoIsAsking } from "../access/access";

export const ANNOUNCEMENT = "11111111-1111-1111-1111-111111111111";

function aTokenFor(role: string, sub: string): string {
  const part = (o: unknown) => btoa(JSON.stringify(o))
    .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  return `${part({ alg: "RS256" })}.${part({ sub, role })}.not-a-signature`;
}

export const AN_INSTRUCTOR: WhoIsAsking = sessionFrom(
  aTokenFor("instructor", "22222222-2222-2222-2222-222222222222"));

export const A_STUDENT: WhoIsAsking = sessionFrom(
  aTokenFor("student", "33333333-3333-3333-3333-333333333333"));

export function signedInAs(who: WhoIsAsking | null) {
  if (who === null) {
    globalThis.sessionStorage.clear();
  } else {
    globalThis.sessionStorage.setItem("class-change-scheduler.who", JSON.stringify(who));
  }
}

export function show(what: ReactNode, at = "/"): RenderResult & { client: QueryClient } {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity } },
  });
  return { client, ...render(
    <QueryClientProvider client={client}>
      <AccessProvider>
        <MemoryRouter initialEntries={[at]}>{what}</MemoryRouter>
      </AccessProvider>
    </QueryClientProvider>,
  ) };
}
