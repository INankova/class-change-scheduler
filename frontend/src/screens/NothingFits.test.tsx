import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import MakeUp from "./MakeUp";
import { ANNOUNCEMENT, AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import {
  aNearMiss, afterTheWholeLadder, anAnswerWith, anHourWeighed, answeringAPick, aSlot, nothingFits,
} from "../test/aSlot";
import { urlOf } from "../test/fetching";

const THE_LIMIT = "One thing is in the way: no room of the right size is free."
  + " Relaxing it would free 12 slots.";

function emptyHanded() {
  return nothingFits(THE_LIMIT,
    aNearMiss("2026-03-05", "14:00", "the groups are in another class", "CS-2A", "CS-2B"),
    aNearMiss("2026-03-06", "09:00", "no room of the right size is free", "N-101"));
}

function answered(answer = emptyHanded()) {
  return vi.spyOn(globalThis, "fetch").mockImplementation(answeringAPick(answer, {
    weighed: anHourWeighed({
      date: "2026-03-05",
      startTime: "14:00",
      endTime: "15:30",
      said: "You can still take this hour, but the groups are in another class"
        + " — 1 of 3 students can attend.",
    }),
  }));
}

function at() {
  return show(
    <Routes>
      <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
    </Routes>,
    `/announcements/${ANNOUNCEMENT}/make-up`,
  );
}

function asked(calls: ReturnType<typeof answered>, part: string): string[] {
  return calls.mock.calls.map(([to]) => urlOf(to)).filter((url) => url.includes(part));
}

function thePanel(): Promise<HTMLElement> {
  return screen.findByRole("region", { name: "Why nothing fits" });
}

describe("when nothing fits at all", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    signedInAs(null);
  });

  it("says what is in the way and what giving on it would free, without being asked",
    async () => {
      answered();
      at();

      expect(within(await thePanel()).getByRole("status")).toHaveTextContent(THE_LIMIT);
    });

  it("lists what the search already tried in words, not in enum names", async () => {
    answered();
    at();

    expect(within(await thePanel()).getByText("To get this far the search looked further"
      + " ahead than usual, and split the class into two halves.")).toBeVisible();
    expect(screen.queryByText(/LONGER_WINDOW|TWO_HALF_SESSIONS/)).toBeNull();
  });

  it("says when there is nothing left for the search to loosen", async () => {
    answered(afterTheWholeLadder(emptyHanded()));
    at();

    expect(within(await thePanel()).getByText(/nothing left for it to loosen/)).toBeVisible();
  });

  it("does not claim the ladder is spent while rungs are left", async () => {
    answered();
    at();

    await thePanel();

    expect(screen.queryByText(/nothing left for it to loosen/)).toBeNull();
  });

  it("offers every near miss as a way into the manual pick", async () => {
    answered();
    at();

    const panel = await thePanel();

    expect(within(panel).getByRole("button", {
      name: "Thu 5, 14:00 — the groups are in another class (CS-2A, CS-2B)",
    })).toBeVisible();
    expect(within(panel).getByRole("button", {
      name: "Fri 6, 09:00 — no room of the right size is free (N-101)",
    })).toBeVisible();
  });

  it("opens the hour the near miss names, already weighed", async () => {
    const calls = answered();
    at();
    await thePanel();

    await userEvent.click(screen.getByRole("button", {
      name: "Thu 5, 14:00 — the groups are in another class (CS-2A, CS-2B)",
    }));

    await waitFor(() => {
      expect(asked(calls, "/feasibility")).toHaveLength(1);
    });
    expect(asked(calls, "/feasibility")[0])
      .toContain("date=2026-03-05&startTime=14%3A00");
    expect(within(await screen.findByRole("region", { name: "The hour you picked" }))
      .getByRole("status")).toHaveTextContent("the groups are in another class");
  });

  it("draws the week that hour belongs to", async () => {
    const calls = answered();
    at();
    await thePanel();

    await userEvent.click(screen.getByRole("button", {
      name: "Thu 5, 14:00 — the groups are in another class (CS-2A, CS-2B)",
    }));

    await waitFor(() => {
      expect(asked(calls, "/calendars")).toHaveLength(1);
    });
    expect(asked(calls, "/calendars")[0]).toContain("from=2026-03-02");
  });

  it("ends with a way to pick an hour of one's own", async () => {
    answered();
    at();

    await userEvent.click(within(await thePanel())
      .getByRole("button", { name: "Pick an hour yourself" }));

    expect(await screen.findByText(/Click an hour in the week above/)).toBeVisible();
  });

  it("keeps the old panel out of the way when there is a ranking to show", async () => {
    vi.spyOn(globalThis, "fetch").mockImplementation(
      answeringAPick(anAnswerWith(aSlot("c1", "2026-03-03"))));
    at();
    await screen.findAllByRole("option");

    expect(screen.queryByRole("region", { name: "Why nothing fits" })).toBeNull();
    expect(screen.getByRole("button", { name: "None of these work?" })).toBeVisible();
  });

  it("asks nothing more of the instructor than one click to get moving", async () => {
    answered();
    at();

    const panel = await thePanel();

    expect(screen.queryByRole("button", { name: "None of these work?" })).toBeNull();
    expect(within(panel).getAllByRole("button").length).toBeGreaterThan(2);
  });
});
