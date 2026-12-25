import { afterEach, describe, expect, it, vi } from "vitest";
import { headersOf, request, ServerRefused } from "./access";
import { AN_INSTRUCTOR, A_STUDENT } from "../test/render";

describe("the one layer that knows who is asking", () => {
  afterEach(() => { vi.restoreAllMocks(); });

  it("names the instructor header for an instructor and the student one for a student", () => {
    expect(headersOf(AN_INSTRUCTOR)).toEqual({ "X-Instructor-Id": AN_INSTRUCTOR.id });
    expect(headersOf(A_STUDENT)).toEqual({ "X-Student-Id": A_STUDENT.id });
  });

  it("sends that header on every request without the caller naming it", async () => {
    const asked = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response("{}", { status: 200, headers: { "Content-Type": "application/json" } }));

    await request(AN_INSTRUCTOR, "/api/instructors/me/week?from=2026-03-02");

    const sent = new Headers((asked.mock.calls[0]?.[1] as RequestInit).headers);
    expect(sent.get("X-Instructor-Id")).toBe(AN_INSTRUCTOR.id);
    expect(sent.get("X-Student-Id")).toBeNull();
  });

  it("keeps the caller's own headers alongside the identity", async () => {
    const asked = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response("{}", { status: 200, headers: { "Content-Type": "application/json" } }));

    await request(A_STUDENT, "/api/notifications", {
      headers: { "Content-Type": "application/json" },
    });

    const sent = new Headers((asked.mock.calls[0]?.[1] as RequestInit).headers);
    expect(sent.get("Content-Type")).toBe("application/json");
    expect(sent.get("X-Student-Id")).toBe(A_STUDENT.id);
  });

  it("turns a refusal into an error that carries the status", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response("the slot you chose no longer stands", { status: 409 }));

    await expect(request(AN_INSTRUCTOR, "/api/announcements/x/makeup-suggestions"))
      .rejects.toBeInstanceOf(ServerRefused);
  });
});
