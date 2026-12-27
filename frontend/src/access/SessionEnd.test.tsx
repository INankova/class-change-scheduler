import { afterEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { AccessProvider, developmentSession, useAccess } from "./access";
import { useWeek } from "../api/week";
import userEvent from "@testing-library/user-event";
import App from "../App";
import { AN_INSTRUCTOR, ANNOUNCEMENT, A_STUDENT, show, signedInAs } from "../test/render";
import { aReport, answering } from "../test/aDelivery";

const REMEMBERED = "class-change-scheduler.who";

function answers(body: unknown) {
  return vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(
    JSON.stringify(body),
    { status: 200, headers: { "Content-Type": "application/json" } }));
}

function SomebodyElseSignsIn() {
  const { who, signIn } = useAccess();
  useWeek(who?.id ?? "", "2026-03-02");
  return (
    <button
      type="button"
      onClick={() => {
        signIn(developmentSession("instructor", "44444444-4444-4444-4444-444444444444"));
      }}
    >
      Sign in as somebody else
    </button>
  );
}

describe("when a session stops being one", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("a 401 on any screen puts them back at sign-in", async () => {
    signedInAs(AN_INSTRUCTOR);
    vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response("", { status: 401 }));

    show(<App />, "/week");

    expect(await screen.findByRole("heading", { name: "Development sign-in" }))
      .toBeVisible();
    expect(globalThis.sessionStorage.getItem(REMEMBERED)).toBeNull();
  });

  it("and signing in again returns them to the screen they were on", async () => {
    signedInAs(AN_INSTRUCTOR);
    const server = vi.spyOn(globalThis, "fetch")
      .mockResolvedValueOnce(new Response("", { status: 401 }));

    show(<App />, `/announcements/${ANNOUNCEMENT}/delivery`);
    await screen.findByRole("heading", { name: "Development sign-in" });
    server.mockImplementation(answering(aReport()));

    await userEvent.type(screen.getByLabelText("Account id"), AN_INSTRUCTOR.id);
    await userEvent.click(screen.getByRole("button", { name: "Continue" }));

    expect(await screen.findByRole("heading", { name: "Who has heard" })).toBeVisible();
  });

  it("signing out empties what was fetched, not only the token", async () => {
    signedInAs(AN_INSTRUCTOR);
    answers({ from: "2026-03-02", days: [] });

    const { client } = show(<App />, "/week");
    expect(await screen.findByRole("heading", { name: "Your week" })).toBeVisible();
    await waitFor(() => {
      expect(client.getQueryCache().getAll().length).toBeGreaterThan(0);
    });

    await userEvent.click(screen.getByRole("button", { name: "Sign out" }));

    expect(await screen.findByRole("heading", { name: "Development sign-in" }))
      .toBeVisible();
    expect(globalThis.sessionStorage.getItem(REMEMBERED)).toBeNull();
    expect(client.getQueryCache().getAll()).toEqual([]);
  });

  it("nobody else's week is waiting in the cache for whoever signs in next",
    async () => {
      signedInAs(AN_INSTRUCTOR);
      answers({ from: "2026-03-02", days: [] });
      const { client } = show(<App />, "/week");
      await screen.findByRole("heading", { name: "Your week" });
      await waitFor(() => {
        expect(client.getQueryCache().getAll().length).toBeGreaterThan(0);
      });

      await userEvent.click(screen.getByRole("button", { name: "Sign out" }));
      await screen.findByRole("heading", { name: "Development sign-in" });
      await userEvent.type(screen.getByLabelText("Account id"),
        "44444444-4444-4444-4444-444444444444");
      await userEvent.click(screen.getByRole("button", { name: "Continue" }));

      await screen.findByRole("heading", { name: "Your week" });
      for (const query of client.getQueryCache().getAll()) {
        expect(JSON.stringify(query.queryKey)).not.toContain(AN_INSTRUCTOR.id);
      }
    });
});

describe("when the session behind the live stream is over", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("the stream does not hang waiting: they are back at sign-in", async () => {
    signedInAs(A_STUDENT);
    globalThis.EventSource = class {
      close() { /* never opened */ }
    } as unknown as typeof EventSource;
    vi.spyOn(globalThis, "fetch").mockImplementation((to) => {
      const path = typeof to === "string" ? to : to instanceof URL ? to.href : to.url;
      if (path.endsWith("/stream-ticket")) {
        return Promise.resolve(new Response("", { status: 401 }));
      }
      return Promise.resolve(new Response(
        JSON.stringify({ items: [], page: 0, size: 20, total: 0, unread: 0 }),
        { status: 200, headers: { "Content-Type": "application/json" } }));
    });

    show(<App />, "/inbox");

    expect(await screen.findByRole("heading", { name: "Development sign-in" }))
      .toBeVisible();
  });
});

describe("when one session is replaced by another without a sign-out", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("the new session starts with an empty cache, not the last person's answers",
    async () => {
      signedInAs(AN_INSTRUCTOR);
      const client = new QueryClient({
        defaultOptions: { queries: { retry: false, staleTime: Infinity } },
      });
      answers({ from: "2026-03-02", days: [] });

      render(
        <QueryClientProvider client={client}>
          <AccessProvider>
            <MemoryRouter><SomebodyElseSignsIn /></MemoryRouter>
          </AccessProvider>
        </QueryClientProvider>,
      );
      await waitFor(() => {
        expect(client.getQueryCache().getAll().length).toBeGreaterThan(0);
      });

      await userEvent.click(screen.getByRole("button", { name: "Sign in as somebody else" }));

      const keys = client.getQueryCache().getAll().map((query) =>
        JSON.stringify(query.queryKey));
      expect(keys.join(" ")).not.toContain(AN_INSTRUCTOR.id);
    });
});
