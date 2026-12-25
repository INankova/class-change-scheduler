import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import type { RenderResult } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import type { ReactNode } from "react";
import { AccessProvider } from "../access/access";
import type { WhoIsAsking } from "../access/access";

export const ANNOUNCEMENT = "11111111-1111-1111-1111-111111111111";

export const AN_INSTRUCTOR: WhoIsAsking = {
  role: "instructor",
  id: "22222222-2222-2222-2222-222222222222",
};

export const A_STUDENT: WhoIsAsking = {
  role: "student",
  id: "33333333-3333-3333-3333-333333333333",
};

export function signedInAs(who: WhoIsAsking | null) {
  if (who === null) {
    globalThis.sessionStorage.clear();
  } else {
    globalThis.sessionStorage.setItem("class-change-scheduler.who", JSON.stringify(who));
  }
}

export function show(what: ReactNode, at = "/"): RenderResult {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity } },
  });
  return render(
    <QueryClientProvider client={client}>
      <AccessProvider>
        <MemoryRouter initialEntries={[at]}>{what}</MemoryRouter>
      </AccessProvider>
    </QueryClientProvider>,
  );
}
