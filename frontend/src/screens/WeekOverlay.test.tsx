import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import MakeUp from "./MakeUp";
import { ANNOUNCEMENT, AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import {
  aCalendarWeek, aSlot, anAnswerWith, answeringBoth, answeringEachWeek,
} from "../test/aSlot";
import { urlOf } from "../test/fetching";

const FIRST = "aaaaaaaa-0000-0000-0000-000000000001";
const SECOND = "aaaaaaaa-0000-0000-0000-000000000002";
const ON_THE_THIRD = "Tue 3, 10:00–11:30 · N-101 · 2 days later";
const ON_THE_FIFTH = "Thu 5, 10:00–11:30 · N-101 · 2 days later";

function twoSlots() {
  return anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05"));
}

function answered() {
  return vi.spyOn(globalThis, "fetch").mockImplementation(answeringBoth(twoSlots()));
}

function at(search = "") {
  return show(
    <Routes>
      <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
    </Routes>,
    `/announcements/${ANNOUNCEMENT}/make-up${search}`,
  );
}

function theGrid(): HTMLElement {
  return screen.getByRole("region", { name: "The week around these slots" });
}

async function drawn(): Promise<HTMLElement> {
  return screen.findByRole("region", { name: "The week around these slots" });
}

async function ghost(): Promise<HTMLElement> {
  return waitFor(() => within(theGrid()).getByLabelText(/^this slot/));
}

describe("the overlay", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("puts the pointed-at slot in the week, in its place", async () => {
    answered();
    at();
    await screen.findByText(ON_THE_FIFTH);

    await userEvent.hover(screen.getByText(ON_THE_FIFTH));

    const drawn = await ghost();
    expect(drawn).toHaveAttribute("aria-label", "this slot 10:00–11:30 in N-101");
    expect(drawn).toHaveStyle({ top: `${String(((600 - 480) / 720) * 100)}%` });
    expect(drawn.closest("[aria-label='Thursday, 5 March']")).not.toBeNull();
  });

  it("follows the chosen card when nothing is pointed at", async () => {
    answered();
    at(`?candidate=${FIRST}`);

    expect(await ghost()).toHaveAttribute("aria-label", "this slot 10:00–11:30 in N-101");
    await userEvent.unhover(screen.getByText(ON_THE_THIRD));
    expect(await ghost()).toBeVisible();
  });

  it("is led by the keyboard too, not only by the mouse", async () => {
    answered();
    at();
    const options = await screen.findAllByRole("option");
    await drawn();
    expect(within(theGrid()).queryByLabelText(/^this slot/)).toBeNull();

    (options[0] as HTMLElement).focus();
    await waitFor(() => {
      expect(within(theGrid()).getByLabelText(/^this slot/)).toBeVisible();
    });

    await userEvent.keyboard("{ArrowDown}{Enter}");
    await waitFor(() => {
      expect(screen.getByRole("option", { selected: true })).toBe(options[1]);
    });
    expect(await ghost()).toBeVisible();
  });

  it("carries the groups' calendars, not only the instructor's", async () => {
    answered();
    at();

    const calendars = await screen.findByRole("group", { name: "Calendars shown" });

    expect(within(calendars).getByRole("checkbox", { name: "Your classes" })).toBeChecked();
    expect(within(calendars).getByRole("checkbox", { name: "CS-2A (30)" })).toBeChecked();
  });

  it("takes a calendar off the grid when its box is unticked", async () => {
    answered();
    at();
    await screen.findByRole("checkbox", { name: "CS-2A (30)" });
    expect(within(theGrid()).getByLabelText("CS-2A busy 09:00–10:30")).toBeVisible();

    await userEvent.click(screen.getByRole("checkbox", { name: "CS-2A (30)" }));

    await waitFor(() => {
      expect(within(theGrid()).queryByLabelText("CS-2A busy 09:00–10:30")).toBeNull();
    });
    expect(within(theGrid()).getByLabelText("Your classes busy 13:00–14:30")).toBeVisible();
  });

  it("tells busy, closed and this slot apart in words, not only in colour", async () => {
    answered();
    at(`?candidate=${FIRST}`);
    await drawn();
    await ghost();

    expect(within(theGrid()).getByLabelText("Your classes busy 13:00–14:30")).toBeVisible();
    expect(within(theGrid()).getAllByLabelText(/^outside teaching hours/).length)
      .toBeGreaterThan(0);
    expect(within(theGrid()).getByLabelText(/^this slot/)).toHaveTextContent("this slot");
  });

  it("spells the time zone out where the times are read", async () => {
    answered();
    at();

    expect(within(await drawn()).getByText("All times are Europe/Sofia (EET)")).toBeVisible();
  });

  it("asks for the week around the slot, and asks for it once", async () => {
    const asked = answered();
    at();
    await screen.findByText(ON_THE_FIFTH);

    await waitFor(() => { expect(weeksAsked(asked)).toHaveLength(1); });
    await userEvent.hover(screen.getByText(ON_THE_FIFTH));
    await userEvent.hover(screen.getByText(ON_THE_THIRD));

    expect(weeksAsked(asked)).toEqual([
      `/api/announcements/${ANNOUNCEMENT}/calendars?from=2026-03-02&to=2026-03-08`,
    ]);
  });

  it("stands aside until the week arrives, rather than drawing an empty grid", async () => {
    vi.spyOn(globalThis, "fetch").mockImplementation((to) => {
      const sending = answeringBoth(twoSlots(), aCalendarWeek())(to);
      return urlOf(to).includes("/calendars")
        ? new Promise((settle) => { setTimeout(() => { void sending.then(settle); }, 20); })
        : sending;
    });
    at();

    await screen.findByText(ON_THE_FIFTH);
    expect(screen.queryByRole("region", { name: "The week around these slots" })).toBeNull();
    await waitFor(() => { expect(theGrid()).toBeVisible(); });
  });

  it("fetches the week the slot is actually in, not the one it started on", async () => {
    const asked = vi.spyOn(globalThis, "fetch")
      .mockImplementation(answeringEachWeek(anAnswerWith(
        aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-12"))));
    at();
    await screen.findByText("Thu 12, 10:00–11:30 · N-101 · 2 days later");
    await drawn();

    await userEvent.hover(screen.getByText("Thu 12, 10:00–11:30 · N-101 · 2 days later"));

    await waitFor(() => {
      expect(within(theGrid()).getByLabelText("Thursday, 12 March")).toBeVisible();
    });
    expect(within(theGrid()).queryByLabelText("Thursday, 5 March")).toBeNull();
    expect(weeksAsked(asked)).toEqual([
      `/api/announcements/${ANNOUNCEMENT}/calendars?from=2026-03-02&to=2026-03-08`,
      `/api/announcements/${ANNOUNCEMENT}/calendars?from=2026-03-09&to=2026-03-15`,
    ]);
  });
});

function weeksAsked(asked: ReturnType<typeof answered>): string[] {
  return asked.mock.calls.map(([to]) => urlOf(to))
    .filter((url) => url.includes("/calendars"));
}
