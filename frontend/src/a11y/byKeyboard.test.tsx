import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import Delivery from "../screens/Delivery";
import InstructorWeek from "../screens/InstructorWeek";
import MakeUp from "../screens/MakeUp";
import StudentInbox from "../screens/StudentInbox";
import StudentWeek from "../screens/StudentWeek";
import { ANNOUNCEMENT, AN_INSTRUCTOR, A_STUDENT, show, signedInAs } from "../test/render";
import { MONDAY, aWeekOf, anHour } from "../test/anHour";
import { aSlot, anAnswerWith, answeringEverything } from "../test/aSlot";

function answeringWith(what: unknown, status = 200) {
  return vi.spyOn(globalThis, "fetch").mockImplementation(() =>
    Promise.resolve(new Response(JSON.stringify(what), {
      status, headers: { "Content-Type": "application/json" },
    })));
}

function theWeek(week = aWeekOf(anHour("2026-04-14", "10:00"))) {
  answeringWith(week);
  return show(<Routes><Route path="/week" element={<InstructorWeek />} /></Routes>,
    `/week?from=${MONDAY}`);
}

function refusing(screenToShow: React.ReactNode, at: string) {
  answeringWith({ message: "no" }, 500);
  return show(screenToShow, at);
}

describe("what only a person at a keyboard would notice", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  describe("the instructor's week", () => {
    beforeEach(() => { signedInAs(AN_INSTRUCTOR); });

    it("gives the hour its focus back when its details are closed", async () => {
      theWeek();
      const hour = await screen.findByRole("button", { name: /^DB101\./ });

      await userEvent.click(hour);
      expect(await screen.findByRole("dialog")).toBeInTheDocument();

      await userEvent.keyboard("{Escape}");

      expect(screen.queryByRole("dialog")).toBeNull();
      expect(hour).toHaveFocus();
    });

    it("gives the hour its focus back when the details are closed by clicking it again",
      async () => {
        theWeek();
        const hour = await screen.findByRole("button", { name: /^DB101\./ });

        await userEvent.click(hour);
        await userEvent.click(hour);

        expect(screen.queryByRole("dialog")).toBeNull();
        expect(hour).toHaveFocus();
      });

    it("names the details by the day as it is spoken, not as it is stored", async () => {
      theWeek();

      await userEvent.click(await screen.findByRole("button", { name: /^DB101\./ }));

      expect(await screen.findByRole("dialog",
        { name: "DB101 on Tuesday, 14 April" })).toBeInTheDocument();
    });

    it("says what to do when the week cannot be read", async () => {
      refusing(<Routes><Route path="/week" element={<InstructorWeek />} /></Routes>,
        `/week?from=${MONDAY}`);

      const trouble = await screen.findByRole("alert");

      expect(within(trouble).getByRole("button", { name: "Try again" })).toBeEnabled();
    });
  });

  describe("the make-up screen", () => {
    beforeEach(() => { signedInAs(AN_INSTRUCTOR); });

    it("spells the hour out on each card, short as it looks", async () => {
      vi.spyOn(globalThis, "fetch").mockImplementation(answeringEverything(
        anAnswerWith(aSlot("aaaaaaaa-0000-0000-0000-000000000001", "2026-03-03"))));
      show(<Routes>
        <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
      </Routes>, `/announcements/${ANNOUNCEMENT}/make-up`);

      const card = (await screen.findAllByRole("option"))[0] as HTMLElement;

      expect(within(card).getByText("Tue 3, 10:00–11:30 · N-101 · 2 days later"))
        .toHaveAttribute("aria-hidden", "true");
      expect(within(card).getByText(
        "Tuesday, 3 March, 10:00 to 11:30, room N-101. 2 days later.")).toBeInTheDocument();
    });

    it("reads the rest of the ranking as words, not as a fraction", async () => {
      vi.spyOn(globalThis, "fetch").mockImplementation(answeringEverything({
        ...anAnswerWith(aSlot("aaaaaaaa-0000-0000-0000-000000000001", "2026-03-03")),
        all: [aSlot("aaaaaaaa-0000-0000-0000-000000000009", "2026-03-11", 2)],
      }));
      show(<Routes>
        <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
      </Routes>, `/announcements/${ANNOUNCEMENT}/make-up`);
      await screen.findAllByRole("option");

      await userEvent.click(screen.getByRole("button", { name: "None of these work?" }));
      const rest = within(await screen.findByRole("region", { name: "What else there is" }));

      expect(rest.getByText(/^Wednesday, 11 March, 10:00 to 11:30/))
        .toHaveTextContent("2 of 3 can attend");
    });

    it("says what to do when the suggestions cannot be asked for", async () => {
      refusing(<Routes>
        <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
      </Routes>, `/announcements/${ANNOUNCEMENT}/make-up`);

      const trouble = await screen.findByRole("alert");

      expect(within(trouble).getByRole("button", { name: "Try again" })).toBeEnabled();
    });
  });

  describe("the screens a student sees", () => {
    beforeEach(() => { signedInAs(A_STUDENT); });

    it("says what to do when the timetable cannot be read", async () => {
      refusing(<Routes><Route path="/schedule" element={<StudentWeek />} /></Routes>,
        `/schedule?from=${MONDAY}`);

      const trouble = await screen.findByRole("alert");

      expect(within(trouble).getByRole("button", { name: "Try again" })).toBeEnabled();
    });

    it("says what to do when the inbox cannot be read", async () => {
      refusing(<Routes><Route path="/inbox" element={<StudentInbox />} /></Routes>, "/inbox");

      const trouble = await screen.findByRole("alert");

      expect(within(trouble).getByRole("button", { name: "Try again" })).toBeEnabled();
    });
  });

describe("a screen with nothing on it", () => {
    it("still offers the instructor somewhere to go", async () => {
      signedInAs(AN_INSTRUCTOR);
      theWeek(aWeekOf());
      await screen.findByText("Nothing scheduled this week.");

      expect(screen.getByRole("button", { name: "Next week" })).toBeEnabled();
      expect(screen.getByRole("button", { name: "This week" })).toBeEnabled();
    });

    it("still offers the student somewhere to go", async () => {
      signedInAs(A_STUDENT);
      answeringWith({
        items: [], page: 0, size: 20, total: 0, unread: 0,
      });
      show(<Routes><Route path="/inbox" element={<StudentInbox />} /></Routes>, "/inbox");
      await screen.findByText("No changes to your classes. You will hear here first.");

      expect(screen.getByRole("link", { name: "Your week" })).toBeInTheDocument();
    });
  });

  describe("the delivery panel", () => {
    beforeEach(() => { signedInAs(AN_INSTRUCTOR); });

    it("says what to do when the notices cannot be read", async () => {
      refusing(<Routes>
        <Route path="/announcements/:announcementId/delivery" element={<Delivery />} />
      </Routes>, `/announcements/${ANNOUNCEMENT}/delivery`);

      const trouble = await screen.findByRole("alert");

      expect(within(trouble).getByRole("button", { name: "Try again" })).toBeEnabled();
    });
  });
});
