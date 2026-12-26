import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes, useLocation } from "react-router";
import ReportChange from "./ReportChange";
import { AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import { anAudience, anHour, announcedAs } from "../test/anHour";
import { bodyOf, urlOf } from "../test/fetching";

const SESSION = "aaaaaaaa-0000-0000-0000-000000000010";
const WAITING = "aaaaaaaa-0000-0000-0000-000000000011";

type Sent = { url: string; body: unknown };

function Address() {
  return <span data-testid="address">{useLocation().pathname}</span>;
}

function server(audience = anAudience(58, "CS-2A", "CS-2B")) {
  const sent: Sent[] = [];
  vi.spyOn(globalThis, "fetch").mockImplementation((to, init) => {
    const url = urlOf(to);
    const answer = (what: unknown, status = 200) =>
      Promise.resolve(new Response(JSON.stringify(what), {
        status, headers: { "Content-Type": "application/json" },
      }));

    if (url === "/api/announcements") {
      sent.push({ url, body: JSON.parse(bodyOf(init)) as unknown });
      return answer({
        id: "dddddddd-0000-0000-0000-000000000001",
        type: "CANCELLATION",
        sessionId: SESSION,
        status: "AWAITING_MAKEUP",
        affectedStudentCount: 58,
      }, 201);
    }
    if (url.endsWith("/affected-students")) {
      return answer(audience);
    }
    if (url.endsWith("/awaiting-makeup")) {
      return answer([anHour("2026-04-07", "10:00", {
        status: "CANCELLED",
        change: announcedAs("EVERYONE", "All 3 have opened it", { awaitingMakeup: true }),
      })].map((waiting) => ({ ...waiting, id: WAITING })));
    }
    return answer({ ...anHour("2026-04-14", "10:00"), id: SESSION });
  });
  return sent;
}

function open() {
  return show(
    <>
      <Address />
      <Routes><Route path="/sessions/:sessionId/report" element={<ReportChange />} /></Routes>
    </>,
    `/sessions/${SESSION}/report`,
  );
}

async function theForm(): Promise<HTMLElement> {
  return screen.findByRole("radiogroup", { name: "What's happening?" });
}

describe("reporting a change on one screen", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("shows all four kinds at once, none hidden behind an opening", async () => {
    server();
    open();

    const kinds = within(await theForm()).getAllByRole("radio");

    expect(kinds.map((kind) => kind.textContent)).toEqual([
      "I'll be absent", "Cancel session", "Move it", "Add a make-up",
    ]);
    expect(screen.queryByRole("combobox", { name: "What's happening?" })).toBeNull();
  });

  it("counts who it reaches before anything is committed", async () => {
    server();
    open();

    expect(await screen.findByRole("status"))
      .toHaveTextContent("This affects 58 students across 2 groups: CS-2A, CS-2B.");
    expect(screen.getByRole("button", { name: "Continue" })).toBeEnabled();
  });

  it("says plainly that the reason is shown to students", async () => {
    server();
    open();
    await theForm();

    expect(screen.getByText("The reason is shown to your students.")).toBeVisible();
    expect(screen.getByLabelText("Reason (optional)"))
      .toHaveAccessibleDescription("The reason is shown to your students.");
  });

  it("offers the usual reasons as chips and still lets one be typed", async () => {
    const sent = server();
    open();
    await theForm();

    await userEvent.click(screen.getByRole("button", { name: "Travel", pressed: false }));
    expect(screen.getByLabelText("Reason (optional)")).toHaveValue("Travel");

    await userEvent.clear(screen.getByLabelText("Reason (optional)"));
    await userEvent.type(screen.getByLabelText("Reason (optional)"), "Strike");
    expect(screen.getByRole("button", { name: "Travel" })).toHaveAttribute("aria-pressed", "false");

    await userEvent.click(screen.getByRole("button", { name: "Continue" }));
    await waitFor(() => { expect(sent).toHaveLength(1); });
    expect(sent[0]?.body).toMatchObject({ reason: "Strike" });
  });

  it("asks for a time only when the class is being moved", async () => {
    server();
    open();
    await theForm();

    expect(screen.queryByLabelText("Move it to")).toBeNull();
    await userEvent.click(screen.getByRole("radio", { name: "Move it" }));
    expect(screen.getByLabelText("Move it to")).toBeVisible();

    await userEvent.click(screen.getByRole("radio", { name: "Cancel session" }));
    expect(screen.queryByLabelText("Move it to")).toBeNull();
  });

  it("asks for a stand-in only when the instructor will be away", async () => {
    server();
    open();
    await theForm();

    expect(screen.queryByLabelText("Covered by (optional)")).toBeNull();
    await userEvent.click(screen.getByRole("radio", { name: "I'll be absent" }));
    expect(screen.getByLabelText("Covered by (optional)")).toBeVisible();
  });

  it("will not send a move with nowhere to move to", async () => {
    server();
    open();
    await theForm();

    await userEvent.click(screen.getByRole("radio", { name: "Move it" }));
    expect(screen.getByRole("button", { name: "Continue" })).toBeDisabled();

    await userEvent.type(screen.getByLabelText("Move it to"), "2026-04-16T14:00");
    expect(screen.getByRole("button", { name: "Continue" })).toBeEnabled();
  });

  it("looks for make-up slots on a cancellation and an absence, but not on a move", async () => {
    server();
    open();
    await theForm();
    const asked = () => screen.getByRole("checkbox", { name: "Find make-up slots for me" });

    expect(asked()).toBeChecked();

    await userEvent.click(screen.getByRole("radio", { name: "I'll be absent" }));
    expect(asked()).toBeChecked();

    await userEvent.click(screen.getByRole("radio", { name: "Move it" }));
    expect(asked()).not.toBeChecked();

    await userEvent.click(screen.getByRole("radio", { name: "Cancel session" }));
    expect(asked()).toBeChecked();
  });

  it("keeps the instructor's own answer about slots when they change it", async () => {
    const sent = server();
    open();
    await theForm();

    await userEvent.click(screen.getByRole("checkbox", { name: "Find make-up slots for me" }));
    expect(screen.getByRole("checkbox", { name: "Find make-up slots for me" })).not.toBeChecked();

    await userEvent.click(screen.getByRole("button", { name: "Continue" }));
    await waitFor(() => { expect(sent).toHaveLength(1); });
    expect(sent[0]?.body).toMatchObject({ requestMakeup: false });
  });

  it("asks which cancelled class a make-up makes up for", async () => {
    const sent = server();
    open();
    await theForm();

    await userEvent.click(screen.getByRole("radio", { name: "Add a make-up" }));
    expect(screen.getByRole("button", { name: "Continue" })).toBeDisabled();

    await userEvent.selectOptions(await screen.findByLabelText("Makes up for"), WAITING);
    await userEvent.click(screen.getByRole("button", { name: "Continue" }));

    await waitFor(() => { expect(sent).toHaveLength(1); });
    expect(sent[0]?.body).toMatchObject({
      type: "MAKEUP_SCHEDULED", originSessionId: WAITING, requestMakeup: false,
    });
  });

  it("hands a cancellation that wants slots straight to the make-up screen", async () => {
    server();
    open();
    await theForm();

    await userEvent.click(screen.getByRole("button", { name: "Continue" }));

    await waitFor(() => {
      expect(screen.getByTestId("address"))
        .toHaveTextContent("/announcements/dddddddd-0000-0000-0000-000000000001/make-up");
    });
  });

  it("does not go back to the server for the count when the kind changes", async () => {
    const seen: string[] = [];
    vi.spyOn(globalThis, "fetch").mockImplementation((to) => {
      const url = urlOf(to);
      seen.push(url);
      const what = url.endsWith("/affected-students")
        ? anAudience(58, "CS-2A", "CS-2B")
        : url.endsWith("/awaiting-makeup")
          ? []
          : { ...anHour("2026-04-14", "10:00"), id: SESSION };
      return Promise.resolve(new Response(JSON.stringify(what), {
        status: 200, headers: { "Content-Type": "application/json" },
      }));
    });
    open();
    await screen.findByRole("status");

    const countedOnce = seen.filter((url) => url.endsWith("/affected-students"));
    await userEvent.click(screen.getByRole("radio", { name: "Move it" }));
    await userEvent.click(screen.getByRole("radio", { name: "I'll be absent" }));

    expect(await screen.findByRole("status"))
      .toHaveTextContent("This affects 58 students across 2 groups: CS-2A, CS-2B.");
    expect(seen.filter((url) => url.endsWith("/affected-students")))
      .toEqual(countedOnce);
    expect(countedOnce).toHaveLength(1);
  });

  it("says one student rather than 1 students", async () => {
    server(anAudience(1, "CS-2A"));
    open();

    expect(await screen.findByRole("status"))
      .toHaveTextContent("This affects 1 student in CS-2A.");
  });

  it("says how many notifications go out before the button is pressed", async () => {
    server(anAudience(58, "CS-2A", "CS-2B"));
    open();

    expect(await screen.findByRole("status"))
      .toHaveTextContent("Announcing it sends 59 notifications, counting your own copy.");
  });

  it("promises nothing when the class has nobody in it", async () => {
    server({ ...anAudience(0), groups: [], notifications: 1 });
    open();

    const said = await screen.findByRole("status");
    expect(said).toHaveTextContent("This affects nobody: the class has no students.");
    expect(said).not.toHaveTextContent("notifications");
  });
});
