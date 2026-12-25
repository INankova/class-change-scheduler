import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import MakeUp from "./MakeUp";
import { ANNOUNCEMENT, AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import { aNearMiss, aSlot, anAnswerWith, keptAway, nothingFits } from "../test/aSlot";
import { urlOf } from "../test/fetching";
import type { SuggestionsResponse } from "../api/contract";

const FIRST = "aaaaaaaa-0000-0000-0000-000000000001";
const SECOND = "aaaaaaaa-0000-0000-0000-000000000002";

function answering(answer: SuggestionsResponse) {
  return vi.spyOn(globalThis, "fetch").mockImplementation(() =>
    Promise.resolve(new Response(JSON.stringify(answer), {
      status: 200, headers: { "Content-Type": "application/json" },
    })));
}

function at(search = "") {
  return show(
    <Routes>
      <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
    </Routes>,
    `/announcements/${ANNOUNCEMENT}/make-up${search}`,
  );
}

function fiveWithAClash() {
  const crowded = aSlot(SECOND, "2026-03-05", 1);
  crowded.whoCannotAttend = keptAway(["Novak, J.", "EL-STAT"], ["Horvat, M.", "EL-STAT"]);
  crowded.attendance = { canAttend: 1, total: 3 };
  crowded.reasons = ["Soon after the class it replaces", "A lighter day for you"];
  crowded.breakdown = { ATTENDANCE: 0.33, RECENCY: 0.9, TRAVEL: 0.5 };
  return anAnswerWith(aSlot(FIRST, "2026-03-03"), crowded);
}

describe("the five options", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("reads as a plain time with a relative anchor", async () => {
    answering(fiveWithAClash());
    at();

    const options = await screen.findAllByRole("option");

    expect(options[0]).toHaveTextContent("Tue 3, 10:00–11:30 · N-101 · 2 days later");
  });

  it("shows attendance as a bar and as a fraction, never as colour alone", async () => {
    answering(fiveWithAClash());
    at();

    const options = await screen.findAllByRole("option");

    expect(within(options[1] as HTMLElement).getByText("1/3")).toBeVisible();
    expect(within(options[1] as HTMLElement).getByText("1 of 3 can attend"))
      .toHaveClass("sr-only");
    expect(options[1]?.querySelector("span[style]")).toHaveStyle({ width: "33%" });
  });

  it("gives two reasons on the card and the whole breakdown one click away", async () => {
    answering(fiveWithAClash());
    at(`?candidate=${SECOND}`);

    const chosen = await waitFor(() => screen.getByRole("option", { selected: true }));
    expect(chosen).toHaveTextContent("Soon after the class it replaces · A lighter day for you");
    expect(within(chosen).queryByText("recency")).toBeNull();

    await userEvent.click(screen.getByText("Why this ranking"));

    const breakdown = screen.getByRole("table");
    expect(within(breakdown).getAllByRole("row").map((row) => row.textContent))
      .toEqual(["recency0.90", "travel0.50", "attendance0.33"]);
  });

  it("keeps who cannot attend on the screen, with names and the clashing class", async () => {
    answering(fiveWithAClash());
    at(`?candidate=${SECOND}`);

    const panel = await screen.findByRole("complementary", { name: "Who cannot attend" });

    await waitFor(() => {
      expect(within(panel).getByText("Novak, J.")).toBeVisible();
    });
    expect(within(panel).getAllByRole("listitem").map((row) => row.textContent))
      .toEqual(["Novak, J.EL-STAT", "Horvat, M.EL-STAT"]);
  });

  it("says plainly when the chosen slot keeps nobody away", async () => {
    answering(fiveWithAClash());
    at(`?candidate=${FIRST}`);

    const panel = await screen.findByRole("complementary", { name: "Who cannot attend" });
    await waitFor(() => {
      expect(within(panel).getByText("Everyone can attend this one.")).toBeVisible();
    });
  });

  it("walks the list with the keyboard and lets Enter choose", async () => {
    answering(fiveWithAClash());
    at();

    const options = await screen.findAllByRole("option");
    expect(options[0]).toHaveAttribute("tabindex", "0");
    expect(options[1]).toHaveAttribute("tabindex", "-1");

    (options[0] as HTMLElement).focus();
    await userEvent.keyboard("{ArrowDown}");
    expect(options[1]).toHaveFocus();

    await userEvent.keyboard("{Enter}");
    await waitFor(() => {
      expect(screen.getByRole("option", { selected: true })).toBe(options[1]);
    });
  });

  it("does not run off either end of the list", async () => {
    answering(fiveWithAClash());
    at();

    const options = await screen.findAllByRole("option");
    (options[0] as HTMLElement).focus();

    await userEvent.keyboard("{ArrowUp}");
    expect(options[0]).toHaveFocus();

    await userEvent.keyboard("{End}");
    expect(options[1]).toHaveFocus();
    await userEvent.keyboard("{ArrowDown}");
    expect(options[1]).toHaveFocus();

    await userEvent.keyboard("{Home}");
    expect(options[0]).toHaveFocus();
  });

  it("keeps the old list on screen, and the same nodes, while the new ranking arrives", async () => {
    const held: { answer: (() => void) | null } = { answer: null };
    const first = fiveWithAClash();
    vi.spyOn(globalThis, "fetch").mockImplementation((to) => {
      const sending = new Response(JSON.stringify(first), {
        status: 200, headers: { "Content-Type": "application/json" },
      });
      if (!urlOf(to).includes("BEST_ATTENDANCE")) {
        return Promise.resolve(sending);
      }
      return new Promise((settle) => { held.answer = () => { settle(sending); }; });
    });
    at();
    const before = await screen.findAllByRole("option");

    await userEvent.click(screen.getByRole("button", { name: "best attendance" }));

    const during = screen.getAllByRole("option");
    expect(during).toHaveLength(2);
    expect(during[0]).toBe(before[0]);
    expect(screen.getByRole("listbox", { name: "Suggested slots" }))
      .toHaveAttribute("aria-busy", "true");

    held.answer?.();
    await waitFor(() => {
      expect(screen.getByRole("listbox", { name: "Suggested slots" }))
        .toHaveAttribute("aria-busy", "false");
    });
    expect(screen.getAllByRole("option")[0]).toBe(before[0]);
  });
});

describe("when none of these work", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("is a button on the screen, not somewhere you arrive by failing", async () => {
    answering(fiveWithAClash());
    at();
    await screen.findAllByRole("option");

    expect(screen.getByRole("button", { name: "None of these work?" }))
      .toHaveAttribute("aria-expanded", "false");
  });

  it("says what the search had to give up, and offers the rest of the ranking", async () => {
    const answer = fiveWithAClash();
    answer.relaxationsApplied = [
      { kind: "LONGER_WINDOW", said: "looked further ahead than usual" },
    ];
    answer.all = [...answer.all, {
      ...answer.all[0], candidateId: "aaaaaaaa-0000-0000-0000-000000000009",
    } as (typeof answer.all)[number]];
    answering(answer);
    at();
    await screen.findAllByRole("option");

    await userEvent.click(screen.getByRole("button", { name: "None of these work?" }));

    const panel = screen.getByRole("region", { name: "What else there is" });
    expect(within(panel).getByText(
      "To get this far the search looked further ahead than usual.")).toBeVisible();
    expect(within(panel).getByText("The rest of the ranking")).toBeVisible();
    expect(within(panel).getAllByRole("listitem")).toHaveLength(1);
  });

  it("names what is in the way when nothing fits at all", async () => {
    answering(nothingFits("One thing is in the way: no room of the right size is free."
      + " Relaxing it would free 12 slots.",
    aNearMiss("2026-03-05", "14:00", "the groups are in another class", "CS-2A", "CS-2B")));
    at();

    expect(await screen.findByText("Nothing fits yet.")).toBeVisible();
    await userEvent.click(screen.getByRole("button", { name: "None of these work?" }));

    const panel = screen.getByRole("region", { name: "What else there is" });
    expect(within(panel).getByText("One thing is in the way:"
      + " no room of the right size is free. Relaxing it would free 12 slots.")).toBeVisible();
    expect(within(panel).getByText(
      "Thu 5, 14:00 — the groups are in another class (CS-2A, CS-2B)")).toBeVisible();
    expect(within(panel).getByText("To get this far the search looked further ahead than usual,"
      + " and split the class into two halves.")).toBeVisible();
  });
});
