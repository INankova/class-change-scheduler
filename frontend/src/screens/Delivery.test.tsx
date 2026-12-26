import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import Delivery from "./Delivery";
import { ANNOUNCEMENT, AN_INSTRUCTOR, show, signedInAs } from "../test/render";
import {
  DANA, IVAN, MIRA, aReport, answering, answeringAndRefusingToRemind, couldNotBeEmailed,
} from "../test/aDelivery";
import type { DeliveryReport } from "../api/contract";

function panel() {
  return (
    <Routes>
      <Route path="/announcements/:announcementId/delivery" element={<Delivery />} />
    </Routes>
  );
}

function showing(report: DeliveryReport) {
  const fetching = vi.spyOn(globalThis, "fetch").mockImplementation(answering(report));
  show(panel(), `/announcements/${ANNOUNCEMENT}/delivery`);
  return fetching;
}

function counted(label: string): string {
  return screen.getByText(label).closest("div")?.textContent ?? "";
}

describe("the panel that says who has heard", () => {
  beforeEach(() => { signedInAs(AN_INSTRUCTOR); });
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  it("asks the server for that announcement's notices", async () => {
    const fetching = showing(aReport());

    expect(await screen.findByText("None of the 3 have opened it yet")).toBeInTheDocument();
    expect(fetching.mock.calls[0]?.[0]).toBe(`/api/announcements/${ANNOUNCEMENT}/delivery`);
  });

  it("shows the opened, the confirmed and the failures as numbers", async () => {
    showing(aReport({
      read: 1, acknowledged: 1, unread: [IVAN, DANA],
      failed: [couldNotBeEmailed(MIRA, "550 no such user")],
    }));

    expect(await screen.findByText("Opened")).toBeInTheDocument();
    expect(counted("Opened")).toBe("Opened1");
    expect(counted("Confirmed")).toBe("Confirmed1");
    expect(counted("Not emailed")).toBe("Not emailed1");
  });

  it("names the students who have not opened it, once the instructor asks", async () => {
    showing(aReport({ read: 1, unread: [IVAN, DANA] }));

    const asking = await screen.findByRole("button",
      { name: "2 students have not opened it yet" });
    expect(asking).toHaveAttribute("aria-expanded", "false");
    expect(screen.queryByText("Ivan Kolev")).not.toBeInTheDocument();

    await userEvent.click(asking);

    expect(asking).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByText("Ivan Kolev")).toBeInTheDocument();
    expect(screen.getByText("Dana Ilieva")).toBeInTheDocument();
  });

  it("says why each email could not be delivered", async () => {
    showing(aReport({
      heard: "TROUBLE", said: "1 student could not be emailed", read: 2, unread: [MIRA],
      failed: [couldNotBeEmailed(MIRA, "550 no such user")],
    }));

    const trouble = await screen.findByRole("region", { name: "Could not be emailed" });
    expect(within(trouble).getByText("Mira Petrova")).toBeInTheDocument();
    expect(within(trouble).getByText("550 no such user")).toBeInTheDocument();
  });

  it("leads with what needs the instructor and leaves the share underneath", async () => {
    showing(aReport({
      heard: "TROUBLE", said: "1 student could not be emailed", read: 2, unread: [MIRA],
      failed: [couldNotBeEmailed(MIRA, "550 no such user")],
    }));

    const headline = await screen.findByText("1 student could not be emailed");
    const share = screen.getByText("2 of 3 opened it · 66% of the class");
    expect(headline.compareDocumentPosition(share)).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
  });

  it("offers the reminder with the number it would reach", async () => {
    showing(aReport());

    expect(await screen.findByRole("button",
      { name: "Remind the 3 who have not opened it" })).toBeEnabled();
    expect(screen.getByText("No reminder has gone out yet."
      + " The automatic one goes a day before the class.")).toBeInTheDocument();
  });

  it("sends the reminder and says it is on its way", async () => {
    const fetching = showing(aReport());

    await userEvent.click(await screen.findByRole("button",
      { name: "Remind the 3 who have not opened it" }));

    expect(await screen.findByRole("status")).toHaveTextContent("The reminder is on its way");
    const posted = fetching.mock.calls.find((call) => call[1]?.method === "POST");
    expect(posted?.[0]).toBe(`/api/announcements/${ANNOUNCEMENT}/reminders`);
  });

  it("says in the server's own words when it is too soon to remind again", async () => {
    vi.spyOn(globalThis, "fetch").mockImplementation(answeringAndRefusingToRemind(aReport(),
      "That reminder went out recently. You can send another in 11 hours."));
    show(panel(), `/announcements/${ANNOUNCEMENT}/delivery`);

    await userEvent.click(await screen.findByRole("button",
      { name: "Remind the 3 who have not opened it" }));

    expect(await screen.findByRole("alert"))
      .toHaveTextContent("You can send another in 11 hours");
  });

  it("holds the reminder back while the limit stands, and says when it lifts", async () => {
    showing(aReport({
      lastRemindedAt: "2026-04-10T10:00:00Z", canRemind: false,
      reminders: "Last reminder 2 hours ago."
        + " That reminder went out recently. You can send another in 10 hours.",
    }));

    expect(await screen.findByRole("button",
      { name: "Remind the 3 who have not opened it" })).toBeDisabled();
    expect(screen.getByText("Last reminder 2 hours ago."
      + " That reminder went out recently. You can send another in 10 hours."))
      .toBeInTheDocument();
  });

  it("has nobody left to remind once everyone has opened it", async () => {
    showing(aReport({
      heard: "EVERYONE", said: "All 3 have opened it", read: 3, unread: [], canRemind: false,
      reminders: "Everyone has opened it, so there is nobody to remind.",
    }));

    expect(await screen.findByRole("button", { name: "Nobody left to remind" })).toBeDisabled();
  });

  it("has nothing to chase once everyone has opened it", async () => {
    showing(aReport({ heard: "EVERYONE", said: "All 3 have opened it", read: 3, unread: [] }));

    expect(await screen.findByText("All 3 have opened it")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /have not opened it yet/ }))
      .not.toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "Could not be emailed" }))
      .not.toBeInTheDocument();
  });

  it("says when the notices could not be read at all", async () => {
    vi.spyOn(globalThis, "fetch").mockImplementation(() =>
      Promise.resolve(new Response("nope", { status: 500 })));
    show(panel(), `/announcements/${ANNOUNCEMENT}/delivery`);

    expect(await screen.findByRole("alert"))
      .toHaveTextContent("The notices could not be read");
  });
});
