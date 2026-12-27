import { afterEach, describe, expect, it, vi } from "vitest";
import { developmentSession, headersOf, request, ServerRefused } from "./access";
import { AN_INSTRUCTOR, A_STUDENT } from "../test/render";

describe("the one layer that knows who is asking", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("carries a session as a bearer token and names no identity of its own", () => {
    const sent = headersOf(AN_INSTRUCTOR);

    expect(Object.keys(sent)).toEqual(["Authorization"]);
    expect(sent["Authorization"]).toMatch(/^Bearer /);
    expect(JSON.stringify(sent)).not.toContain(AN_INSTRUCTOR.id);
  });

  it("falls back to the header only for a development session", () => {
    expect(headersOf(developmentSession("instructor", "an-id")))
      .toEqual({ "X-Instructor-Id": "an-id" });
    expect(headersOf(developmentSession("student", "an-id")))
      .toEqual({ "X-Student-Id": "an-id" });
  });

  it("sends the token on every request without the caller naming it", async () => {
    const asked = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response("{}", { status: 200, headers: { "Content-Type": "application/json" } }));

    await request(AN_INSTRUCTOR, "/api/instructors/me/week?from=2026-03-02");

    const sent = new Headers((asked.mock.calls[0]?.[1] as RequestInit).headers);
    expect(sent.get("Authorization")).toBe(
      `Bearer ${AN_INSTRUCTOR.credential.kind === "token"
        ? AN_INSTRUCTOR.credential.token : ""}`);
    expect(sent.get("X-Instructor-Id")).toBeNull();
  });

  it("keeps the caller's own headers alongside the credential", async () => {
    const asked = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response("{}", { status: 200, headers: { "Content-Type": "application/json" } }));

    await request(A_STUDENT, "/api/notifications", {
      headers: { "Content-Type": "application/json" },
    });

    const sent = new Headers((asked.mock.calls[0]?.[1] as RequestInit).headers);
    expect(sent.get("Content-Type")).toBe("application/json");
    expect(sent.get("Authorization")).toMatch(/^Bearer /);
  });

  it("turns a refusal into an error that carries the status", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response("the slot you chose no longer stands", { status: 409 }));

    await expect(request(AN_INSTRUCTOR, "/api/announcements/x/makeup-suggestions"))
      .rejects.toBeInstanceOf(ServerRefused);
  });

  it("ends the session the moment the server says it does not know this caller", async () => {
    globalThis.sessionStorage.setItem("class-change-scheduler.who",
      JSON.stringify(AN_INSTRUCTOR));
    vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response("", { status: 401 }));

    await expect(request(AN_INSTRUCTOR, "/api/instructors/me/week"))
      .rejects.toBeInstanceOf(ServerRefused);

    expect(globalThis.sessionStorage.getItem("class-change-scheduler.who")).toBeNull();
  });

  it("leaves the session alone when the refusal is about the thing, not the caller",
    async () => {
      globalThis.sessionStorage.setItem("class-change-scheduler.who",
        JSON.stringify(AN_INSTRUCTOR));
      vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response("", { status: 403 }));

      await expect(request(AN_INSTRUCTOR, "/api/sessions/x")).rejects
        .toBeInstanceOf(ServerRefused);

      expect(globalThis.sessionStorage.getItem("class-change-scheduler.who")).not.toBeNull();
    });
});
