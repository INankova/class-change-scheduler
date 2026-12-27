import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import StudentInbox from "./StudentInbox";
import { A_STUDENT, show, signedInAs } from "../test/render";
import { ALREADY_BUSY, aMove, aNotice, anInbox, A_TICKET, answering } from "../test/aNotice";
import { urlOf } from "../test/fetching";
import type { InboxCard } from "../api/contract";

class FakeStream {
  static last: FakeStream | null = null;

  onopen: (() => void) | null = null;
  onmessage: (() => void) | null = null;
  onerror: (() => void) | null = null;
  closed = false;

  constructor(readonly url: string) {
    FakeStream.last = this;
  }

  close() {
    this.closed = true;
  }
}

function showing(notices: InboxCard[]) {
  const fetching = vi.spyOn(globalThis, "fetch")
    .mockImplementation(answering(anInbox(notices)));
  show(<StudentInbox />, "/inbox");
  return fetching;
}

function asked(fetching: ReturnType<typeof showing>, ending: string): boolean {
  return fetching.mock.calls.some((call) => urlOf(call[0]).endsWith(ending));
}

describe("the student's inbox", () => {
  beforeEach(() => {
    signedInAs(A_STUDENT);
    FakeStream.last = null;
    vi.stubGlobal("EventSource", FakeStream);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("offers the timetable as the next step", async () => {
    showing([aNotice()]);

    expect(await screen.findByRole("link", { name: "Your week" }))
      .toHaveAttribute("href", "/schedule");
  });

  it("groups the notices by the day they arrived, newest day first", async () => {
    showing([
      aNotice({ id: "a", arrivedOn: "2026-04-11" }),
      aMove({ id: "b", arrivedOn: "2026-04-09" }),
    ]);

    expect(await screen.findByRole("region", { name: "Saturday, 11 April" }))
      .toBeInTheDocument();
    const headings = screen.getAllByRole("heading", { level: 2 });
    expect(headings.map((heading) => heading.textContent))
      .toEqual(["Saturday, 11 April", "Thursday, 9 April"]);
  });

  it("counts what is still unopened", async () => {
    showing([aNotice(), aMove({ readAt: "2026-04-11T09:00:00Z" })]);

    expect(await screen.findByText("1 unread")).toBeInTheDocument();
  });

  it("shows the hour that was struck through beside the one it moved to", async () => {
    showing([aMove()]);

    const was = await screen.findByText("Tue 14, 10:00–11:30");
    expect(was).toHaveClass("line-through");
    expect(screen.getByText("→ Thu 16, 14:00–15:30")).toBeInTheDocument();
  });

  it("says on the row when the new hour runs into another of their classes", async () => {
    showing([aMove({ clashesWith: ALREADY_BUSY })]);

    expect(await screen.findByText("You already have MATH201 then")).toBeInTheDocument();
  });

  it("marks a notice read when it is opened and never while listing", async () => {
    const fetching = showing([aNotice()]);

    const row = await screen.findByRole("button", { expanded: false });
    expect(asked(fetching, "/read")).toBe(false);

    await userEvent.click(row);

    await waitFor(() => { expect(asked(fetching, "/read")).toBe(true); });
    expect(screen.getByText("Illness", { exact: false })).toBeInTheDocument();
  });

  it("sends the student's confirmation when they say they know", async () => {
    const fetching = showing([aNotice()]);

    await userEvent.click(await screen.findByRole("button", { expanded: false }));
    await userEvent.click(await screen.findByRole("button", { name: "Got it" }));

    await waitFor(() => { expect(asked(fetching, "/acknowledge")).toBe(true); });
  });

  it("fetches the same calendar file the email carried", async () => {
    const held = vi.fn(() => "blob:ics");
    URL.createObjectURL = held;
    URL.revokeObjectURL = vi.fn();
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
    const fetching = showing([aNotice()]);

    await userEvent.click(await screen.findByRole("button", { expanded: false }));
    await userEvent.click(await screen.findByRole("button", { name: "Add to calendar" }));

    await waitFor(() => {
      expect(asked(fetching, `/api/notifications/${aNotice().id}/calendar`)).toBe(true);
    });
    expect(held).toHaveBeenCalledOnce();
  });

  it("asks the server again when a notice arrives on the live stream", async () => {
    const fetching = showing([aNotice()]);
    await screen.findByText("DB101");
    const sofar = fetching.mock.calls.length;

    await act(async () => {
      FakeStream.last?.onmessage?.();
      await Promise.resolve();
    });

    await waitFor(() => { expect(fetching.mock.calls.length).toBeGreaterThan(sofar); });
    expect(FakeStream.last?.url).toBe(
      `/api/notifications/stream?ticket=${encodeURIComponent(A_TICKET)}`);
    expect(FakeStream.last?.url).not.toContain(A_STUDENT.id);
  });

  it("asks again as soon as the stream is up, for anything that slipped in meanwhile", async () => {
    const fetching = showing([aNotice()]);
    await screen.findByText("DB101");
    const sofar = fetching.mock.calls.length;

    await act(async () => {
      FakeStream.last?.onopen?.();
      await Promise.resolve();
    });

    await waitFor(() => { expect(fetching.mock.calls.length).toBeGreaterThan(sofar); });
  });

  it("falls back to asking once a minute when the live stream breaks", async () => {
    showing([aNotice()]);
    await screen.findByText("DB101");
    expect(screen.queryByText("Live updates are off", { exact: false })).not.toBeInTheDocument();

    await act(async () => {
      FakeStream.last?.onerror?.();
      await Promise.resolve();
    });

    expect(screen.getByText("Live updates are off", { exact: false })).toBeInTheDocument();
    expect(FakeStream.last?.closed).toBe(true);
  });

  it("asks once a minute where the browser has no live stream at all", async () => {
    vi.stubGlobal("EventSource", undefined);
    showing([aNotice()]);

    expect(await screen.findByText("Live updates are off", { exact: false }))
      .toBeInTheDocument();
  });

  it("says so plainly when nothing has changed", async () => {
    showing([]);

    expect(await screen.findByText("No changes to your classes. You will hear here first."))
      .toBeInTheDocument();
  });
});
