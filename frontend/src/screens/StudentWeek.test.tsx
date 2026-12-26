import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import StudentWeek from "./StudentWeek";
import { A_STUDENT, show, signedInAs } from "../test/render";
import {
  MADE_UP_FOR, MONDAY, anHourOf, answeringEachWeek, cancelled,
} from "../test/aTimetable";
import { urlOf } from "../test/fetching";
import type { StudentHour } from "../api/contract";

function timetable() {
  return (
    <Routes>
      <Route path="/schedule" element={<StudentWeek />} />
      <Route path="/inbox" element={<p>Your classes</p>} />
    </Routes>
  );
}

function showing(...hours: StudentHour[]) {
  const fetching = vi.spyOn(globalThis, "fetch")
    .mockImplementation(answeringEachWeek(...hours));
  show(timetable(), `/schedule?from=${MONDAY}`);
  return fetching;
}

describe("the student's own timetable", () => {
  beforeEach(() => { signedInAs(A_STUDENT); });
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("asks the server for the week it is showing", async () => {
    const fetching = showing(anHourOf());

    expect(await screen.findByText("Databases", { exact: false })).toBeInTheDocument();
    expect(urlOf(fetching.mock.calls[0]?.[0] ?? "")).toBe(`/api/students/me/week?from=${MONDAY}`);
  });

  it("keeps a cancelled class in its place, struck through", async () => {
    showing(cancelled());

    const row = within(await screen.findByRole("region", { name: "Tuesday, 14 April" }));
    expect(row.getByText("DB101")).toHaveClass("line-through");
    expect(row.getByText("10:00–11:30")).toHaveClass("line-through");
    expect(row.getByText("Cancelled")).toBeInTheDocument();
    expect(row.getByText("Illness", { exact: false })).toBeInTheDocument();
  });

  it("says where a moved class went", async () => {
    showing(cancelled({
      said: "Moved",
      movedTo: {
        localDate: "2026-04-16", localStartTime: "14:00", localEndTime: "15:30",
        roomCode: "A-110",
      },
    }));

    expect(await screen.findByText("Now Thu 16, 14:00, A-110")).toBeInTheDocument();
  });

  it("links a make-up class to the hour it stands in for", async () => {
    showing(anHourOf({
      sessionId: "77777777-0000-0000-0000-000000000002",
      localDate: "2026-04-17",
      said: "Make-up class",
      madeUpFor: MADE_UP_FOR,
    }));

    const link = await screen.findByRole("link",
      { name: "Makes up for DB101 on Tue 14, 10:00" });
    expect(link).toHaveAttribute("href", "/schedule?from=2026-04-13");
  });

  it("marks an hour the student cannot be at with the class in the way", async () => {
    showing(anHourOf({ clashesWith: { courseCode: "MATH201", said: "Clashes with MATH201" } }));

    expect(await screen.findByText("Clashes with MATH201")).toBeInTheDocument();
  });

  it("offers the notice behind a change as the next step on the row", async () => {
    showing(cancelled());

    await userEvent.click(await screen.findByRole("link", { name: "Read the notice" }));

    expect(await screen.findByText("Your classes")).toBeInTheDocument();
  });

  it("leaves an untouched hour without a notice to read", async () => {
    showing(anHourOf());

    expect(await screen.findByText("Databases", { exact: false })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Read the notice" })).not.toBeInTheDocument();
  });

  it("always offers the inbox, whatever the week holds", async () => {
    showing();

    expect(await screen.findByRole("link", { name: "What changed" }))
      .toHaveAttribute("href", "/inbox");
  });

  it("says plainly when a week has no classes at all", async () => {
    showing();

    expect(await screen.findByText("No classes this week.")).toBeInTheDocument();
  });

  it("walks to the week before and the week after", async () => {
    const fetching = showing(anHourOf());
    await screen.findByText("Databases", { exact: false });

    await userEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(await screen.findByText("Monday, 20 April to Sunday, 26 April")).toBeInTheDocument();
    expect(urlOf(fetching.mock.calls.at(-1)?.[0] ?? ""))
      .toBe("/api/students/me/week?from=2026-04-20");

    await userEvent.click(screen.getByRole("button", { name: "Previous" }));
    expect(await screen.findByText("Monday, 13 April to Sunday, 19 April")).toBeInTheDocument();
  });
});
