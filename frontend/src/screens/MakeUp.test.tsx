import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes, useLocation, useNavigate } from "react-router";
import MakeUp from "./MakeUp";
import { ANNOUNCEMENT, AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import { aSlot, anAnswerWith, answeringBoth } from "../test/aSlot";
import { urlOf } from "../test/fetching";

const FIRST = "aaaaaaaa-0000-0000-0000-000000000001";
const SECOND = "aaaaaaaa-0000-0000-0000-000000000002";
const ON_THE_THIRD = "Tue 3, 10:00–11:30 · N-101 · 2 days later";
const ON_THE_FIFTH = "Thu 5, 10:00–11:30 · N-101 · 2 days later";

function Address() {
  return <output data-testid="address">{useLocation().search}</output>;
}

function Back() {
  const navigate = useNavigate();
  return (
    <button type="button" onClick={() => { void navigate(-1); }}>
      Back
    </button>
  );
}

function at(search: string) {
  return show(
    <>
      <Address />
      <Back />
      <Routes>
        <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
      </Routes>
    </>,
    `/announcements/${ANNOUNCEMENT}/make-up${search}`,
  );
}

function answered() {
  return vi.spyOn(globalThis, "fetch").mockImplementation(answeringBoth(anAnswerWith(
    aSlot(FIRST, "2026-03-03"),
    aSlot(SECOND, "2026-03-05"),
  )));
}

function ranked(asked: ReturnType<typeof answered>): string[] {
  return asked.mock.calls.map(([to]) => urlOf(to))
    .filter((url) => url.includes("makeup-suggestions"));
}

async function chosen(): Promise<HTMLElement> {
  return waitFor(() => screen.getByRole("option", { selected: true }));
}

describe("the slot the instructor is looking at", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("goes into the address, so the address can be shared", async () => {
    answered();
    at("");

    await userEvent.click(await screen.findByText(ON_THE_FIFTH));

    expect(screen.getByTestId("address")).toHaveTextContent(`candidate=${SECOND}`);
    expect(await chosen()).toHaveTextContent("Thu 5, 10:00–11:30");
  });

  it("comes back out of the address when that address is opened again", async () => {
    answered();
    at(`?candidate=${SECOND}`);

    expect(await chosen()).toHaveTextContent("Thu 5, 10:00–11:30");
  });

  it("goes back to the previous slot, not to the previous screen", async () => {
    answered();
    at("");

    await userEvent.click(await screen.findByText(ON_THE_THIRD));
    expect(await chosen()).toHaveTextContent("Tue 3, 10:00–11:30");

    await userEvent.click(screen.getByText(ON_THE_FIFTH));
    expect(await chosen()).toHaveTextContent("Thu 5, 10:00–11:30");

    await userEvent.click(screen.getByRole("button", { name: "Back" }));

    await waitFor(() => {
      expect(screen.getByTestId("address")).toHaveTextContent(`candidate=${FIRST}`);
    });
    expect(await chosen()).toHaveTextContent("Tue 3, 10:00–11:30");
  });

  it("asks the server once per preset and keeps each answer apart", async () => {
    const asked = answered();
    at("");

    await screen.findByText(ON_THE_THIRD);
    await userEvent.click(screen.getByRole("button", { name: "best attendance" }));
    await waitFor(() => { expect(ranked(asked)).toHaveLength(2); });

    await userEvent.click(screen.getByRole("button", { name: "balanced" }));
    await waitFor(() => {
      expect(screen.getByRole("button", { name: "balanced" }))
        .toHaveAttribute("aria-pressed", "true");
    });

    expect(ranked(asked)).toEqual([
      `/api/announcements/${ANNOUNCEMENT}/makeup-suggestions?preset=BALANCED`,
      `/api/announcements/${ANNOUNCEMENT}/makeup-suggestions?preset=BEST_ATTENDANCE`,
    ]);
  });

  it("drops the chosen slot when the ranking changes under it", async () => {
    answered();
    at(`?candidate=${SECOND}`);

    await screen.findByText(ON_THE_FIFTH);
    await userEvent.click(screen.getByRole("button", { name: "soonest possible" }));

    await waitFor(() => {
      expect(screen.queryByRole("option", { selected: true })).toBeNull();
    });
  });
});
