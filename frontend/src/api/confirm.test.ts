import { describe, expect, it, vi } from "vitest";
import {
  aboutToSend, secondsLeft, theNoticeTheyGet, whatConfirmingDoes, whyItWasTaken,
} from "./confirm";
import { aSlot } from "../test/aSlot";
import { whenTheSlotRuns } from "./suggestions";
import type { BlockingDetail, WhoWillHear } from "./contract";

function hearing(students: number, yourMessage: string | null = null): WhoWillHear {
  return { students, yourMessage };
}

function inTheWay(said: string, ...names: string[]): BlockingDetail {
  return { kind: "ROOM", said, names, what: [] };
}

describe("what the confirm button promises", () => {
  it("names the number of people it is about to write to", () => {
    expect(whatConfirmingDoes(hearing(58))).toBe("Confirm and tell 58 students");
  });

  it("does not say 1 students", () => {
    expect(whatConfirmingDoes(hearing(1))).toBe("Confirm and tell 1 student");
  });

  it("still says what it does when the class is empty", () => {
    expect(whatConfirmingDoes(hearing(0))).toBe("Confirm and tell 0 students");
  });
});

describe("the notice shown before it is sent", () => {
  it("opens with when and where the class will be", () => {
    const lines = theNoticeTheyGet(whenTheSlotRuns(aSlot("c1", "2026-03-03")), hearing(58));

    expect(lines[0]).toContain("Tue 3, 10:00–11:30 · N-101");
  });

  it("carries the instructor's own words after the facts", () => {
    const lines = theNoticeTheyGet(whenTheSlotRuns(aSlot("c1", "2026-03-03")), hearing(58, "Sorry about this."));

    expect(lines).toHaveLength(2);
    expect(lines[1]).toBe("Sorry about this.");
  });

  it("leaves out a message that is only whitespace", () => {
    const lines = theNoticeTheyGet(whenTheSlotRuns(aSlot("c1", "2026-03-03")), hearing(58, "   "));

    expect(lines).toHaveLength(1);
  });

  it("leaves out a message that was never written", () => {
    expect(theNoticeTheyGet(whenTheSlotRuns(aSlot("c1", "2026-03-03")), hearing(58))).toHaveLength(1);
  });
});

describe("why the slot went", () => {
  it("names what is in the way when the server named it", () => {
    expect(whyItWasTaken([inTheWay("no room of the right size is free", "N-101")]))
      .toBe("no room of the right size is free (N-101)");
  });

  it("says the plain reason when there is nothing to name", () => {
    expect(whyItWasTaken([inTheWay("you are teaching something else")]))
      .toBe("you are teaching something else");
  });

  it("joins several obstacles rather than showing only the first", () => {
    expect(whyItWasTaken([inTheWay("the groups are in another class", "CS-2A"),
      inTheWay("no room of the right size is free")]))
      .toBe("the groups are in another class (CS-2A); no room of the right size is free");
  });

  it("falls back to a sentence when the server sent nothing at all", () => {
    expect(whyItWasTaken([])).toBe("the slot you chose no longer stands");
  });
});

describe("the window we assume before the server answers", () => {
  it("is the ten seconds the server grants, so the first tick is not a lie", () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date("2026-03-01T10:00:00Z"));

    expect(aboutToSend().undoDeadline).toBe("2026-03-01T10:00:10.000Z");

    vi.useRealTimers();
  });

  it("carries no session id, because there is not one yet", () => {
    expect(aboutToSend().makeupSessionId).toBe("");
  });
});

describe("the countdown", () => {
  const deadline = "2026-03-01T10:00:10Z";

  it("counts the seconds the server still allows", () => {
    expect(secondsLeft(deadline, Date.parse("2026-03-01T10:00:00Z"))).toBe(10);
  });

  it("rounds a part-second up, so 9.4 s left still reads 10", () => {
    expect(secondsLeft(deadline, Date.parse("2026-03-01T10:00:00.600Z"))).toBe(10);
  });

  it("never goes below zero once the window has closed", () => {
    expect(secondsLeft(deadline, Date.parse("2026-03-01T10:05:00Z"))).toBe(0);
  });

  it("reads the deadline the server sent, not ten seconds from now", () => {
    expect(secondsLeft("2026-03-01T10:00:04Z", Date.parse("2026-03-01T10:00:00Z"))).toBe(4);
  });
});
