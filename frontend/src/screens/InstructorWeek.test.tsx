import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes, useLocation } from "react-router";
import InstructorWeek from "./InstructorWeek";
import { AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import { MONDAY, aWeekOf, anHour, announcedAs } from "../test/anHour";
import type { WeekResponse, WeekSession } from "../api/contract";

function Address() {
  return <output data-testid="address">{useLocation().pathname}{useLocation().search}</output>;
}

function showing(week: WeekResponse, at = `/week?from=${MONDAY}`) {
  vi.spyOn(globalThis, "fetch").mockImplementation(() =>
    Promise.resolve(new Response(JSON.stringify(week), {
      status: 200, headers: { "Content-Type": "application/json" },
    })));
  return show(
    <>
      <Address />
      <Routes><Route path="/week" element={<InstructorWeek />} /></Routes>
    </>,
    at,
  );
}

async function hour(session: WeekSession): Promise<HTMLElement> {
  return screen.findByRole("button", {
    name: new RegExp(`^${session.courseCode}\\..*${session.localStartTime} to `),
  });
}

describe("the week an instructor opens on", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("puts each class where its hour and its day cross", async () => {
    const tuesday = anHour("2026-04-14", "10:00");
    const thursday = anHour("2026-04-16", "14:00");
    showing(aWeekOf(tuesday, thursday));

    const first = await hour(tuesday);
    const second = await hour(thursday);

    expect(first.parentElement).toHaveStyle({ gridRow: "13 / span 6" });
    expect(second.parentElement).toHaveStyle({ gridRow: "29 / span 6" });
  });

  it("says every class, hour and day out loud for a screen reader", async () => {
    showing(aWeekOf(anHour("2026-04-14", "10:00")));

    expect(await screen.findByRole("button", {
      name: "DB101. Tuesday, 14 April, 10:00 to 11:30. room N-101.",
    })).toBeVisible();
    expect(screen.getByText("Tuesday, 14 April")).toHaveClass("sr-only");
  });

  it("leaves a cancelled class struck through where it stood", async () => {
    const cancelled = anHour("2026-04-14", "10:00", {
      status: "CANCELLED",
      change: announcedAs("SOME", "1 of 3 have opened it"),
    });
    showing(aWeekOf(cancelled));

    const cell = await hour(cancelled);
    expect(cell).toHaveAttribute("aria-label", expect.stringContaining("cancelled"));
    expect(within(cell).getByText("DB101")).toHaveClass("line-through");
    expect(cell.parentElement).toHaveStyle({ gridRow: "13 / span 6" });
  });

  it("badges an announced class with how far the word has got", async () => {
    const announced = anHour("2026-04-14", "10:00", {
      status: "CANCELLED",
      change: announcedAs("TROUBLE", "1 of 3 could not be emailed"),
    });
    showing(aWeekOf(announced));

    const cell = await hour(announced);
    expect(within(cell).getByText("1 of 3 could not be emailed")).toBeVisible();
    expect(cell).toHaveAttribute("aria-label",
      expect.stringContaining("1 of 3 could not be emailed"));
  });

  it("opens a popover on the hour itself, offering to report a change", async () => {
    const tuesday = anHour("2026-04-14", "10:00");
    showing(aWeekOf(tuesday));

    const cell = await hour(tuesday);
    expect(cell).toHaveAttribute("aria-expanded", "false");
    await userEvent.click(cell);

    const popover = await screen.findByRole("dialog", { name: "DB101 on Tuesday, 14 April" });
    expect(cell).toHaveAttribute("aria-expanded", "true");
    expect(within(popover).getByRole("link", { name: "Report a change" }))
      .toHaveAttribute("href", `/sessions/${tuesday.id}/report`);

    await userEvent.keyboard("{Escape}");
    await waitFor(() => { expect(screen.queryByRole("dialog")).toBeNull(); });
  });

  it("offers the make-up screen on an hour that is still waiting for one", async () => {
    const waiting = anHour("2026-04-14", "10:00", {
      status: "CANCELLED",
      change: announcedAs("EVERYONE", "All 3 have opened it", { awaitingMakeup: true }),
    });
    showing(aWeekOf(waiting));

    await userEvent.click(await hour(waiting));
    const popover = await screen.findByRole("dialog");

    expect(within(popover).getByRole("link", { name: "Pick a make-up time" }))
      .toHaveAttribute("href", "/announcements/bbbbbbbb-0000-0000-0000-000000000001/make-up");
    expect(within(popover).queryByRole("link", { name: "Report a change" })).toBeNull();
  });

  it("opens who has heard from the badge on the hour", async () => {
    const told = anHour("2026-04-14", "10:00", {
      status: "CANCELLED",
      change: announcedAs("TROUBLE", "2 of 3 could not be emailed"),
    });
    showing(aWeekOf(told));

    await userEvent.click(await hour(told));
    const popover = await screen.findByRole("dialog");

    await userEvent.click(within(popover).getByRole("link",
      { name: "2 of 3 could not be emailed: see who has heard" }));

    expect(screen.getByTestId("address"))
      .toHaveTextContent("/announcements/bbbbbbbb-0000-0000-0000-000000000001/delivery");
  });

  it("keeps which week is on screen in the address", async () => {
    showing(aWeekOf(anHour("2026-04-14", "10:00")));
    await screen.findByText("Tuesday, 14 April");

    await userEvent.click(screen.getByRole("button", { name: "Next week" }));

    await waitFor(() => {
      expect(screen.getByTestId("address")).toHaveTextContent("from=2026-04-20");
    });
  });

  it("asks once per week and keeps the two answers apart", async () => {
    const asked = vi.spyOn(globalThis, "fetch").mockImplementation(() =>
      Promise.resolve(new Response(JSON.stringify(aWeekOf(anHour("2026-04-14", "10:00"))), {
        status: 200, headers: { "Content-Type": "application/json" },
      })));
    show(
      <Routes><Route path="/week" element={<InstructorWeek />} /></Routes>,
      `/week?from=${MONDAY}`,
    );
    await screen.findByText("Tuesday, 14 April");

    await userEvent.click(screen.getByRole("button", { name: "Next week" }));
    await waitFor(() => { expect(asked).toHaveBeenCalledTimes(2); });

    await userEvent.click(screen.getByRole("button", { name: "Previous week" }));
    await waitFor(() => {
      expect(screen.getByRole("button", { name: "Next week" })).toBeVisible();
    });
    expect(asked).toHaveBeenCalledTimes(2);
    expect(asked.mock.calls.map(([to]) => to)).toEqual([
      `/api/instructors/me/week?from=${MONDAY}`,
      "/api/instructors/me/week?from=2026-04-20",
    ]);
  });

  it("says plainly when a week holds nothing", async () => {
    showing(aWeekOf());

    expect(await screen.findByText("Nothing scheduled this week.")).toBeVisible();
  });
});
