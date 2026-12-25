import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import MakeUp from "./MakeUp";
import { ANNOUNCEMENT, AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import {
  anAnswerWith, answeringEverything, aSlot, confirmedAt, takenBy,
} from "../test/aSlot";
import { urlOf } from "../test/fetching";

const FIRST = "aaaaaaaa-0000-0000-0000-000000000001";
const SECOND = "aaaaaaaa-0000-0000-0000-000000000002";
const THIRD = "aaaaaaaa-0000-0000-0000-000000000003";
const ON_THE_THIRD = "Tue 3, 10:00–11:30 · N-101 · 2 days later";
const ON_THE_FIFTH = "Thu 5, 10:00–11:30 · N-101 · 2 days later";
const ON_THE_SEVENTH = "Sat 7, 10:00–11:30 · N-101 · 2 days later";

function theRanking() {
  return anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05"));
}

function aFreshRanking() {
  return anAnswerWith(aSlot(THIRD, "2026-03-07"));
}

function serverThat(answers: Parameters<typeof answeringEverything>[1] = {}) {
  return vi.spyOn(globalThis, "fetch")
    .mockImplementation(answeringEverything(theRanking(), answers));
}

function at(search: string) {
  return show(
    <Routes>
      <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
    </Routes>,
    `/announcements/${ANNOUNCEMENT}/make-up${search}`,
  );
}

function posted(asked: ReturnType<typeof serverThat>, part: string): string[] {
  return asked.mock.calls.map(([to]) => urlOf(to)).filter((url) => url.includes(part));
}

function theBar() {
  return screen.getByRole("region", { name: "What confirming does" });
}

describe("confirming a slot", () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    vi.setSystemTime(new Date("2026-03-01T10:00:00Z"));
    signedInAs(AN_INSTRUCTOR);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("offers nothing to confirm until a slot has been chosen", async () => {
    serverThat();
    at("");

    await screen.findByText(ON_THE_THIRD);

    expect(screen.queryByRole("region", { name: "What confirming does" })).toBeNull();
  });

  it("says on the button how many people it is about to write to", async () => {
    serverThat();
    at(`?candidate=${FIRST}`);

    await screen.findByText(ON_THE_THIRD);

    expect(await screen.findByRole("button", { name: "Confirm and tell 58 students" }))
      .toBeInTheDocument();
  });

  it("shows the notice before it goes, not after", async () => {
    serverThat();
    at(`?candidate=${FIRST}`);

    await screen.findByText(ON_THE_THIRD);

    expect(theBar()).toHaveTextContent("Your class is being made up on Tue 3, 10:00–11:30");
    expect(theBar()).toHaveTextContent("Sorry about the short notice.");
  });

  it("counts down and offers a way out once it has been sent", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    serverThat();
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));

    expect(await screen.findByRole("status")).toHaveTextContent("Telling the students in");
    expect(screen.getByRole("button", { name: "Undo" })).toBeInTheDocument();
  });

  it("takes the confirm bar away while the window is open, so it cannot be sent twice",
    async () => {
      const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
      serverThat();
      at(`?candidate=${FIRST}`);
      await screen.findByText(ON_THE_THIRD);

      await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
      await screen.findByRole("status");

      expect(screen.queryByRole("region", { name: "What confirming does" })).toBeNull();
    });

  it("asks the server to take it back when undo is pressed", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const asked = serverThat();
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await user.click(await screen.findByRole("button", { name: "Undo" }));

    await waitFor(() => {
      expect(posted(asked, "/withdraw")).toHaveLength(1);
    });
    expect(await screen.findByRole("status")).toHaveTextContent("Nobody was told");
  });

  it("shows the countdown the moment it is pressed, before the server has answered", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    vi.spyOn(globalThis, "fetch").mockImplementation((to) => {
      if (urlOf(to).includes("/confirm")) {
        return new Promise(() => undefined);
      }
      return answeringEverything(theRanking())(to);
    });
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));

    expect(await screen.findByRole("status")).toHaveTextContent("Telling the students in");
  });
});

describe("when the slot has gone in the meantime", () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    vi.setSystemTime(new Date("2026-03-01T10:00:00Z"));
    signedInAs(AN_INSTRUCTOR);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  function lost() {
    return serverThat({
      confirm: {
        status: 409,
        body: takenBy(aFreshRanking(), "no room of the right size is free", "N-101"),
      },
    });
  }

  it("says what took it, by name", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    lost();
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));

    expect(await screen.findByRole("alert"))
      .toHaveTextContent("no room of the right size is free (N-101)");
  });

  it("puts the refreshed list in place of the stale one", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    lost();
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));

    expect(await screen.findByText(ON_THE_SEVENTH)).toBeInTheDocument();
  });

  it("asks the server for nothing more, because the answer carried the new list", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const asked = lost();
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);
    const before = posted(asked, "makeup-suggestions?preset").length;

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");

    expect(posted(asked, "makeup-suggestions?preset")).toHaveLength(before);
  });

  it("rolls the countdown back instead of leaving the screen claiming it was sent", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    lost();
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");

    expect(screen.queryByRole("status")).toBeNull();
    expect(screen.queryByRole("button", { name: "Undo" })).toBeNull();
  });

  it("greys the slot that went and will not let it be chosen again", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    vi.spyOn(globalThis, "fetch").mockImplementation(answeringEverything(
      anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05")),
      {
        confirm: {
          status: 409,
          body: takenBy(anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05")),
            "no room of the right size is free", "N-101"),
        },
      }));
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");

    const gone = screen.getByText(ON_THE_THIRD).closest("[role=option]");
    expect(gone).toHaveAttribute("aria-disabled", "true");
    expect(gone).toHaveTextContent("taken");
  });

  it("keeps the chosen slot in the address, so nothing the instructor built is lost",
    async () => {
      const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
      lost();
      at(`?candidate=${FIRST}&preset=BEST_ATTENDANCE`);
      await screen.findByText(ON_THE_THIRD);

      await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
      await screen.findByRole("alert");

      expect(screen.getByRole("button", { name: "best attendance" }))
        .toHaveAttribute("aria-pressed", "true");
    });

  it("sends the preset along, so the refreshed ranking is the one being looked at", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const asked = lost();
    at(`?candidate=${FIRST}&preset=SOONEST_POSSIBLE`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");

    expect(posted(asked, "/confirm")[0]).toContain("preset=SOONEST_POSSIBLE");
  });

  it("calls the candidate's own confirm address", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const asked = lost();
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");

    expect(posted(asked, "/confirm")[0]).toContain(
      `/api/announcements/${ANNOUNCEMENT}/makeup-suggestions/${FIRST}/confirm`);
  });

  it("stops offering the slot it just lost, so it cannot be confirmed twice", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    lost();
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");

    expect(screen.queryByRole("region", { name: "What confirming does" })).toBeNull();
  });

  it("will not take the gone slot as a choice when it is clicked again", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    vi.spyOn(globalThis, "fetch").mockImplementation(answeringEverything(
      anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05")),
      {
        confirm: {
          status: 409,
          body: takenBy(anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05")),
            "no room of the right size is free", "N-101"),
        },
      }));
    at("");
    await screen.findByText(ON_THE_THIRD);
    await user.click(screen.getByText(ON_THE_THIRD));
    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");

    await user.click(screen.getByText(ON_THE_THIRD));

    expect(screen.queryByRole("region", { name: "What confirming does" })).toBeNull();
  });

  it("will not take the gone slot by keyboard either", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const sameListBack = anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05"));
    vi.spyOn(globalThis, "fetch").mockImplementation(answeringEverything(sameListBack, {
      confirm: {
        status: 409,
        body: takenBy(sameListBack, "no room of the right size is free", "N-101"),
      },
    }));
    at("");
    await screen.findByText(ON_THE_THIRD);
    await user.click(screen.getByText(ON_THE_THIRD));
    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");
    await user.click(screen.getByText(ON_THE_FIFTH));
    await screen.findByRole("region", { name: "What confirming does" });

    const takenCard = screen.getByText(ON_THE_THIRD).closest<HTMLElement>("[role=option]");
    takenCard?.focus();
    await user.keyboard("{Enter}");

    expect(screen.getByRole("option", { selected: true })).toHaveTextContent("Thu 5");
  });

  it("drops the conflict banner once another slot is being confirmed", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    let refused = true;
    vi.spyOn(globalThis, "fetch").mockImplementation((to) => {
      if (urlOf(to).includes("/confirm") && refused) {
        refused = false;
        return answeringEverything(theRanking(), {
          confirm: {
            status: 409,
            body: takenBy(anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05")),
              "no room of the right size is free", "N-101"),
          },
        })(to);
      }
      return answeringEverything(anAnswerWith(aSlot(FIRST, "2026-03-03"),
        aSlot(SECOND, "2026-03-05")))(to);
    });
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);
    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");
    await user.click(screen.getByText("Thu 5, 10:00–11:30 · N-101 · 2 days later"));

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));

    expect(await screen.findByRole("status")).toHaveTextContent("Telling the students in");
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("still lets another slot be chosen, so the instructor is not stuck", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    vi.spyOn(globalThis, "fetch").mockImplementation(answeringEverything(
      anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05")),
      {
        confirm: {
          status: 409,
          body: takenBy(anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot(SECOND, "2026-03-05")),
            "no room of the right size is free", "N-101"),
        },
      }));
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);
    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("alert");

    await user.click(screen.getByText("Thu 5, 10:00–11:30 · N-101 · 2 days later"));

    expect(await screen.findByRole("button", { name: /^Confirm and tell/ })).toBeInTheDocument();
  });
});

describe("a refusal that is not a lost race", () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    vi.setSystemTime(new Date("2026-03-01T10:00:00Z"));
    signedInAs(AN_INSTRUCTOR);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("rolls the countdown back when the server refuses outright", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    serverThat({ confirm: { status: 404, body: { message: "gone" } } });
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));

    await waitFor(() => {
      expect(screen.queryByRole("status")).toBeNull();
    });
  });

  it("does not read a 409 that carries no refreshed list as a lost race", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    serverThat({ confirm: { status: 409, body: { message: "something else entirely" } } });
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));

    await waitFor(() => {
      expect(screen.queryByRole("status")).toBeNull();
    });
    expect(screen.getByText(ON_THE_THIRD).closest("[role=option]"))
      .not.toHaveAttribute("aria-disabled", "true");
  });
});

describe("the toast and the clock", () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    vi.setSystemTime(new Date("2026-03-01T10:00:00Z"));
    signedInAs(AN_INSTRUCTOR);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("says it is sent once the window closes, and offers no second confirmation", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    serverThat({ confirm: { status: 200, body: confirmedAt("2026-03-01T10:00:02Z") } });
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);

    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("status");

    act(() => { vi.advanceTimersByTime(3000); });

    await waitFor(() => {
      expect(screen.getByRole("status"))
        .toHaveTextContent("Sent. The students have been told.");
    });
    expect(screen.queryByRole("region", { name: "What confirming does" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Undo" })).toBeNull();
  });

  it("asks for the announcement again once the notices have actually gone", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const asked = serverThat({
      confirm: { status: 200, body: confirmedAt("2026-03-01T10:00:02Z") },
    });
    at(`?candidate=${FIRST}`);
    await screen.findByText(ON_THE_THIRD);
    await user.click(screen.getByRole("button", { name: /^Confirm and tell/ }));
    await screen.findByRole("status");
    const before = posted(asked, "/calendars").length;

    act(() => { vi.advanceTimersByTime(3000); });

    await waitFor(() => {
      expect(posted(asked, "/calendars").length).toBeGreaterThan(before);
    });
  });
});
