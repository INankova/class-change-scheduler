import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import MakeUp from "./MakeUp";
import { ANNOUNCEMENT, AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import {
  ANOTHER_ROOM, THE_ROOM, TOOK_IT_BY_HAND, aFreeRoom, aSlot, aTakenRoom, anAnswerWith,
  anHourOutOfReach, anHourWeighed, answeringAPick, confirmedAt, keptAway, nothingFits,
} from "../test/aSlot";
import { bodyOf, urlOf } from "../test/fetching";
import { SETTLE_MS } from "../api/feasibility";

const FIRST = "aaaaaaaa-0000-0000-0000-000000000001";
const THE_HOUR = "Wed 4, 14:00";

function twoSlots() {
  return anAnswerWith(aSlot(FIRST, "2026-03-03"), aSlot("second", "2026-03-05"));
}

function answered(answers: Parameters<typeof answeringAPick>[1] = {}) {
  return vi.spyOn(globalThis, "fetch")
    .mockImplementation(answeringAPick(twoSlots(), answers));
}

function byTheHour(url: string) {
  if (url.includes("startTime=09%3A00")) {
    return anHourWeighed({
      startTime: "09:00",
      endTime: "10:30",
      said: "You can still take this hour, but the groups are in another class"
        + " — 1 of 3 students can attend.",
      inTheWay: [{
        kind: "GROUPS", said: "the groups are in another class", names: ["CS-2B"],
        what: ["ffffffff-0000-0000-0000-000000000001"],
      }],
      attendance: { canAttend: 1, total: 3 },
      rooms: [aFreeRoom(), aTakenRoom(ANOTHER_ROOM, "N-102")],
    });
  }
  return anHourWeighed({ rooms: [aFreeRoom(), aFreeRoom(ANOTHER_ROOM, "N-102")] });
}

function at(search = "") {
  return show(
    <Routes>
      <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
    </Routes>,
    `/announcements/${ANNOUNCEMENT}/make-up${search}`,
  );
}

function asked(calls: ReturnType<typeof answered>, part: string): string[] {
  return calls.mock.calls.map(([to]) => urlOf(to)).filter((url) => url.includes(part));
}

function sentTo(calls: ReturnType<typeof answered>, part: string): string[] {
  return calls.mock.calls
    .filter(([to]) => urlOf(to).includes(part))
    .map(([, init]) => bodyOf(init));
}

async function pickingByHand(): Promise<void> {
  await screen.findByRole("region", { name: "The week around these slots" });
  await userEvent.click(screen.getByRole("button", { name: "Pick an hour yourself" }));
}

async function theHour(name = THE_HOUR): Promise<void> {
  await userEvent.click(await screen.findByRole("button", { name }));
}

function thePanel(): Promise<HTMLElement> {
  return screen.findByRole("region", { name: "The hour you picked" });
}

describe("picking the hour yourself", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    signedInAs(null);
  });

  it("offers the manual pick from the start, not only once nothing fits", async () => {
    answered();
    at();

    expect(await screen.findByRole("button", { name: "Pick an hour yourself" })).toBeVisible();
    expect(screen.getByRole("listbox", { name: "Suggested slots" })).toBeVisible();
  });

  it("offers it when the algorithm found nothing at all", async () => {
    vi.spyOn(globalThis, "fetch").mockImplementation(
      answeringAPick(nothingFits("every room is taken")));
    at();

    await userEvent.click(await screen.findByRole("button",
      { name: "Pick an hour yourself" }));

    expect(await screen.findByText(/Click an hour in the week above/)).toBeVisible();
    expect(await screen.findByRole("region", { name: "The week around these slots" }))
      .toBeVisible();
  });

  it("asks the server what stands in the way of the hour that was clicked", async () => {
    const calls = answered();
    at();
    await pickingByHand();

    await theHour();

    await waitFor(() => {
      expect(asked(calls, "/feasibility")).toHaveLength(1);
    });
    expect(asked(calls, "/feasibility")[0])
      .toContain(`/api/announcements/${ANNOUNCEMENT}/feasibility?date=2026-03-04`
        + "&startTime=14%3A00");
  });

  it("asks about the hour that was settled on, not every one walked over", async () => {
    const calls = answered();
    at();
    await pickingByHand();

    await theHour("Wed 4, 09:00");
    await theHour("Wed 4, 09:30");
    await theHour();

    await waitFor(() => {
      expect(asked(calls, "/feasibility")).toHaveLength(1);
    });
    expect(asked(calls, "/feasibility")[0]).toContain("startTime=14%3A00");
  });

  it("says in one sentence what the hour would cost", async () => {
    answered();
    at();
    await pickingByHand();

    await theHour();

    expect(within(await thePanel()).getByRole("status"))
      .toHaveTextContent("Nothing is in the way and everyone can attend.");
  });

  it("draws the hour on the grid as the suggested slots are drawn", async () => {
    answered();
    at();
    await pickingByHand();

    await theHour();

    expect(await screen.findByLabelText("this slot 14:00–15:30 in N-101")).toBeVisible();
  });

  it("names the group in the way and the students it keeps out, and allows it anyway",
    async () => {
      answered({
        weighed: anHourWeighed({
          said: "You can still take this hour, but the groups are in another class"
            + " — 1 of 3 students can attend.",
          inTheWay: [{
            kind: "GROUPS", said: "the groups are in another class", names: ["CS-2B"],
            what: ["ffffffff-0000-0000-0000-000000000001"],
          }],
          attendance: { canAttend: 1, total: 3 },
          whoCannotAttend: keptAway(["Ada Blackwell", "Operating Systems"],
            ["Grace Hamilton", "Operating Systems"]),
        }),
      });
      at();
      await pickingByHand();

      await theHour();

      const panel = await thePanel();
      expect(within(panel).getByText("the groups are in another class: CS-2B")).toBeVisible();
      expect(within(panel).getByText("Ada Blackwell")).toBeVisible();
      expect(within(panel).getByText("Grace Hamilton")).toBeVisible();
      expect(within(panel).getByRole("button", { name: "Confirm and tell 58 students" }))
        .toBeEnabled();
    });

  it("shows the notice the students will get, in the words they will read", async () => {
    answered();
    at();
    await pickingByHand();

    await theHour();

    expect(within(await thePanel()).getByText(
      "Your class is being made up on Wed 4, 14:00–15:30 · N-101.")).toBeVisible();
  });

  it("will not take an hour no room is free for", async () => {
    answered({
      weighed: anHourWeighed({
        canBeTaken: false,
        said: "No room is free then.",
        inTheWay: [{ kind: "ROOM", said: "no room is free", names: ["N-101"], what: [] }],
        rooms: [aTakenRoom()],
      }),
    });
    at();
    await pickingByHand();

    await theHour();

    const panel = await thePanel();
    expect(within(panel).getByRole("status")).toHaveTextContent("No room is free then.");
    expect(within(panel).queryByRole("button", { name: /^Confirm and tell/ })).toBeNull();
  });

  it("offers a taken room but will not let it be chosen", async () => {
    answered({
      weighed: anHourWeighed({
        rooms: [aTakenRoom(THE_ROOM, "N-101"), aFreeRoom(ANOTHER_ROOM, "N-102")],
      }),
    });
    at();
    await pickingByHand();

    await theHour();

    const panel = await thePanel();
    expect(within(panel).getByRole("radio", { name: "N-101 · taken then" })).toBeDisabled();
    expect(within(panel).getByRole("radio", { name: "N-102 · 40 seats" })).toBeChecked();
  });

  it("takes the hour as a proposal of its own and confirms that proposal", async () => {
    const calls = answered({
      confirm: {
        status: 200,
        body: confirmedAt(new Date(Date.now() + 10_000).toISOString()),
      },
    });
    at();
    await pickingByHand();
    await theHour();

    await userEvent.click(await screen.findByRole("button",
      { name: "Confirm and tell 58 students" }));

    await waitFor(() => {
      expect(sentTo(calls, "/manual")).toHaveLength(1);
    });
    expect(JSON.parse(sentTo(calls, "/manual")[0] ?? "{}")).toEqual({
      date: "2026-03-04", startTime: "14:00", roomId: THE_ROOM,
    });
    await waitFor(() => {
      expect(asked(calls, `/${TOOK_IT_BY_HAND}/confirm`)).toHaveLength(1);
    });
    expect(await screen.findByRole("button", { name: "Undo" })).toBeVisible();
  });

  it("says in words when the room went while the instructor was deciding", async () => {
    answered({
      manual: {
        status: 409,
        body: { message: `room ${THE_ROOM} cannot be booked for that hour` },
      },
    });
    at();
    await pickingByHand();
    await theHour();

    await userEvent.click(await screen.findByRole("button",
      { name: "Confirm and tell 58 students" }));

    expect(await screen.findByText(`room ${THE_ROOM} cannot be booked for that hour`))
      .toBeVisible();
    expect(screen.queryByRole("button", { name: "Undo" })).toBeNull();
  });

  it("keeps the hour it was given when the grid is redrawn", async () => {
    answered();
    at();
    await pickingByHand();
    await theHour();
    await thePanel();

    await userEvent.click(screen.getByRole("checkbox", { name: "CS-2A (30)" }));
    await new Promise((settles) => { setTimeout(settles, SETTLE_MS * 2); });

    expect(within(await thePanel()).getByRole("status"))
      .toHaveTextContent("Nothing is in the way and everyone can attend.");
    expect(screen.getByLabelText("this slot 14:00–15:30 in N-101")).toBeVisible();
  });

  it("walks to the weeks the suggestions never reached", async () => {
    const calls = answered();
    at();
    await pickingByHand();

    await userEvent.click(screen.getByRole("button", { name: "Next week" }));

    await waitFor(() => {
      expect(asked(calls, "from=2026-03-09")).toHaveLength(1);
    });
    expect(await screen.findByRole("button", { name: "Wed 11, 14:00" })).toBeVisible();
  });

  it("says plainly when an hour is out of the window, and takes nothing", async () => {
    const calls = answered({ weighed: anHourOutOfReach(
      "make-up classes are booked between 2026-03-03 and 2026-04-02") });
    at();
    await pickingByHand();

    await theHour();

    const panel = await thePanel();
    expect(within(panel).getByRole("status"))
      .toHaveTextContent("make-up classes are booked between 2026-03-03 and 2026-04-02");
    expect(within(panel).queryByRole("radio")).toBeNull();
    expect(sentTo(calls, "/manual")).toHaveLength(0);
  });

  it("does not answer about one hour with what was weighed for another", async () => {
    const calls = answered({ weighed: byTheHour });
    at();
    await pickingByHand();
    await theHour();
    expect(within(await thePanel()).getByRole("status"))
      .toHaveTextContent("Nothing is in the way and everyone can attend.");

    await theHour("Wed 4, 09:00");

    await waitFor(() => {
      expect(within(screen.getByRole("region", { name: "The hour you picked" }))
        .getByRole("status")).toHaveTextContent("the groups are in another class");
    });
    expect(await screen.findByRole("heading", { name: "Wed 4, 09:00–10:30" })).toBeVisible();
    expect(asked(calls, "/feasibility")).toHaveLength(2);
  });

  it("drops a room that was chosen earlier once it is taken at the new hour", async () => {
    answered({ weighed: byTheHour });
    at();
    await pickingByHand();
    await theHour();
    await userEvent.click(await screen.findByRole("radio", { name: "N-102 · 40 seats" }));

    await theHour("Wed 4, 09:00");

    await waitFor(() => {
      expect(screen.getByRole("radio", { name: "N-101 · 40 seats" })).toBeChecked();
    });
    expect(screen.getByRole("radio", { name: "N-102 · taken then" })).toBeDisabled();
  });

  it("will not take an hour it has no room to take it in", async () => {
    answered({ weighed: anHourWeighed({ rooms: [] }) });
    at();
    await pickingByHand();

    await theHour();

    const panel = await thePanel();
    expect(within(panel).queryByRole("button", { name: /^Confirm and tell/ })).toBeNull();
    expect(within(panel).getByRole("alert")).toHaveTextContent("You cannot take this hour.");
  });

  it("leads back to the suggestions when nothing by hand works either", async () => {
    answered();
    at();
    await pickingByHand();

    await userEvent.click(screen.getByRole("button", { name: "Back to the suggestions" }));

    expect(await screen.findByRole("listbox", { name: "Suggested slots" })).toBeVisible();
  });
});
