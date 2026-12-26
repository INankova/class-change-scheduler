import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Route, Routes } from "react-router";
import axe from "axe-core";
import type { ElementContext, Result, RunOptions } from "axe-core";
import SignIn from "../access/SignIn";
import Delivery from "../screens/Delivery";
import InstructorWeek from "../screens/InstructorWeek";
import MakeUp from "../screens/MakeUp";
import ReportChange from "../screens/ReportChange";
import StudentInbox from "../screens/StudentInbox";
import StudentWeek from "../screens/StudentWeek";
import { ANNOUNCEMENT, AN_INSTRUCTOR, A_STUDENT, show, signedInAs } from "../test/render";
import { aReport, answering as answeringDelivery } from "../test/aDelivery";
import { CANCELLED, aNotice, anInbox, answering as answeringInbox } from "../test/aNotice";
import { MONDAY, aWeekOf, anAudience, anHour, announcedAs } from "../test/anHour";
import { AN_HOUR, answeringEachWeek } from "../test/aTimetable";
import { aSlot, anAnswerWith, answeringEverything, keptAway, nothingFits } from "../test/aSlot";
import { urlOf } from "../test/fetching";

const SESSION = "aaaaaaaa-0000-0000-0000-000000000010";

const NEEDS_A_LAID_OUT_PAGE = ["color-contrast"];

const options: RunOptions = {
  runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "best-practice"] },
  rules: Object.fromEntries(NEEDS_A_LAID_OUT_PAGE.map((rule) => [rule, { enabled: false }])),
};

async function noViolations(): Promise<Result[]> {
  const run = await axe.run(document.body as ElementContext, options);
  return run.violations;
}

function said(violations: Result[]): string[] {
  return violations.map((violation) =>
    `${violation.id}: ${String(violation.nodes.length)} place(s) — `
    + violation.nodes.map((node) => node.target.join(" ")).join(", "));
}

async function isClean() {
  expect(said(await noViolations())).toEqual([]);
}

function answeringWith(what: unknown, status = 200) {
  return vi.spyOn(globalThis, "fetch").mockImplementation(() =>
    Promise.resolve(new Response(JSON.stringify(what), {
      status, headers: { "Content-Type": "application/json" },
    })));
}

function theReportForm() {
  vi.spyOn(globalThis, "fetch").mockImplementation((to) => {
    const url = urlOf(to);
    const answer = (what: unknown) =>
      Promise.resolve(new Response(JSON.stringify(what), {
        status: 200, headers: { "Content-Type": "application/json" },
      }));
    if (url.endsWith("/affected-students")) {
      return answer(anAudience(58, "CS-2A", "CS-2B"));
    }
    if (url.endsWith("/awaiting-makeup")) {
      return answer([]);
    }
    return answer({ ...anHour("2026-04-14", "10:00"), id: SESSION });
  });
  return show(
    <Routes><Route path="/sessions/:sessionId/report" element={<ReportChange />} /></Routes>,
    `/sessions/${SESSION}/report`,
  );
}

function theMakeUpScreen(answer = anAnswerWith(
  aSlot("aaaaaaaa-0000-0000-0000-000000000001", "2026-03-03"),
  aSlot("aaaaaaaa-0000-0000-0000-000000000002", "2026-03-05"),
)) {
  vi.spyOn(globalThis, "fetch").mockImplementation(answeringEverything(answer));
  return show(
    <Routes>
      <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
    </Routes>,
    `/announcements/${ANNOUNCEMENT}/make-up`,
  );
}

describe("every screen, checked by axe", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    globalThis.sessionStorage.clear();
  });

  describe("the instructor's screens", () => {
    beforeEach(() => { signedInAs(AN_INSTRUCTOR); });

    it("the week, with a class that has been announced", async () => {
      answeringWith(aWeekOf(anHour("2026-04-14", "10:00", {
        status: "CANCELLED",
        change: announcedAs("SOME", "2 of 3 have not opened it yet"),
      })));
      show(<Routes><Route path="/week" element={<InstructorWeek />} /></Routes>,
        `/week?from=${MONDAY}`);
      await screen.findByRole("button", { name: /^DB101\./ });

      await isClean();
    });

    it("the week, with the hour's details open", async () => {
      answeringWith(aWeekOf(anHour("2026-04-14", "10:00")));
      show(<Routes><Route path="/week" element={<InstructorWeek />} /></Routes>,
        `/week?from=${MONDAY}`);
      await userEvent.click(await screen.findByRole("button", { name: /^DB101\./ }));
      await screen.findByRole("dialog");

      await isClean();
    });

    it("the week, with nothing in it", async () => {
      answeringWith(aWeekOf());
      show(<Routes><Route path="/week" element={<InstructorWeek />} /></Routes>,
        `/week?from=${MONDAY}`);
      await screen.findByText("Nothing scheduled this week.");

      await isClean();
    });

    it("the week, when the server will not answer", async () => {
      answeringWith({ message: "no" }, 500);
      show(<Routes><Route path="/week" element={<InstructorWeek />} /></Routes>,
        `/week?from=${MONDAY}`);
      await screen.findByRole("alert");

      await isClean();
    });

    it("the form that reports a change", async () => {
      theReportForm();
      await screen.findByText(/58 students/);

      await isClean();
    });

    it("the form, moved to a reschedule", async () => {
      theReportForm();
      await userEvent.click(await screen.findByRole("radio", { name: "Move it" }));

      await isClean();
    });

    it("the make-up suggestions", async () => {
      theMakeUpScreen();
      await screen.findAllByRole("option");

      await isClean();
    });

    it("the make-up suggestions, with a slot chosen and its breakdown open", async () => {
      theMakeUpScreen(anAnswerWith({
        ...aSlot("aaaaaaaa-0000-0000-0000-000000000001", "2026-03-03", 2),
        whoCannotAttend: keptAway(["Mira Petrova", "ALG201"]),
      }));
      await userEvent.click((await screen.findAllByRole("option"))[0] as HTMLElement);
      await userEvent.click(screen.getByText("Why this ranking"));

      await isClean();
    });

    it("the make-up screen, when nothing fits", async () => {
      theMakeUpScreen(nothingFits("every room is taken at the hours that would work"));
      await screen.findByRole("status");

      await isClean();
    });

    it("the make-up screen, picking an hour by hand", async () => {
      theMakeUpScreen();
      await screen.findAllByRole("option");
      await userEvent.click(screen.getByRole("button", { name: "Pick an hour yourself" }));
      await screen.findByRole("group", { name: "Which week" });

      await isClean();
    });

    it("the panel that says who has heard", async () => {
      vi.spyOn(globalThis, "fetch").mockImplementation(answeringDelivery(aReport()));
      show(<Routes>
        <Route path="/announcements/:announcementId/delivery" element={<Delivery />} />
      </Routes>, `/announcements/${ANNOUNCEMENT}/delivery`);
      await screen.findByText("None of the 3 have opened it yet");
      await userEvent.click(screen.getByRole("button", { name: /have not opened it yet/ }));

      await isClean();
    });
  });

  describe("the student's screens", () => {
    beforeEach(() => { signedInAs(A_STUDENT); });

    it("the inbox, with an unread change", async () => {
      vi.spyOn(globalThis, "fetch").mockImplementation(answeringInbox(anInbox([CANCELLED])));
      show(<Routes><Route path="/inbox" element={<StudentInbox />} /></Routes>, "/inbox");
      await screen.findByText("This class is cancelled");

      await isClean();
    });

    it("the inbox, with nothing in it", async () => {
      vi.spyOn(globalThis, "fetch").mockImplementation(answeringInbox(anInbox([])));
      show(<Routes><Route path="/inbox" element={<StudentInbox />} /></Routes>, "/inbox");
      await screen.findByText("No changes to your classes. You will hear here first.");

      await isClean();
    });

    it("the inbox, with a change that has been read", async () => {
      vi.spyOn(globalThis, "fetch").mockImplementation(answeringInbox(anInbox([
        aNotice({ readAt: "2026-04-11T09:00:00Z" }),
      ])));
      show(<Routes><Route path="/inbox" element={<StudentInbox />} /></Routes>, "/inbox");
      await screen.findByText("This class is cancelled");

      await isClean();
    });

    it("the timetable", async () => {
      vi.spyOn(globalThis, "fetch").mockImplementation(answeringEachWeek(AN_HOUR));
      show(<Routes><Route path="/schedule" element={<StudentWeek />} /></Routes>,
        `/schedule?from=${MONDAY}`);
      await screen.findByText("DB101");

      await isClean();
    });
  });

  describe("the way in", () => {
    it("the sign-in screen", async () => {
      signedInAs(null);
      show(<Routes><Route path="/sign-in" element={<SignIn />} /></Routes>, "/sign-in");
      await waitFor(() => { expect(screen.getByRole("button")).toBeInTheDocument(); });

      await isClean();
    });
  });
});
