import { describe, expect, it } from "vitest";
import {
  SLOTS_A_DAY, hoursDown, isStruckThrough, mondayOf, shortDate, slotOf, slotsLong, spokenDate,
  spokenSession, weekAfter,
} from "./week";
import { anHour, announcedAs } from "../test/anHour";

describe("where an hour lands on the grid", () => {
  it("counts quarter hours from when the day opens", () => {
    expect(slotOf("07:00")).toBe(0);
    expect(slotOf("07:15")).toBe(1);
    expect(slotOf("10:00")).toBe(12);
    expect(slotOf("21:45")).toBe(SLOTS_A_DAY - 1);
  });

  it("is as long as the class, in quarter hours", () => {
    expect(slotsLong(anHour("2026-04-14", "10:00"))).toBe(6);
    expect(slotsLong(anHour("2026-04-14", "10:00", { localEndTime: "10:45" }))).toBe(3);
  });

  it("never collapses an hour the clock says has no length", () => {
    expect(slotsLong(anHour("2026-04-14", "10:00", { localEndTime: "10:00" }))).toBe(1);
  });

  it("has a row for every hour the day is open", () => {
    expect(hoursDown()).toHaveLength(SLOTS_A_DAY / 4);
    expect(hoursDown()[0]).toBe("07:00");
    expect(hoursDown().at(-1)).toBe("21:00");
  });
});

describe("which week is on screen", () => {
  it("starts on the Monday of the day given, whichever day that is", () => {
    expect(mondayOf(new Date(2026, 3, 15))).toBe("2026-04-13");
    expect(mondayOf(new Date(2026, 3, 13))).toBe("2026-04-13");
    expect(mondayOf(new Date(2026, 3, 19))).toBe("2026-04-13");
  });

  it("steps a whole week at a time, in both directions", () => {
    expect(weekAfter("2026-04-13", 1)).toBe("2026-04-20");
    expect(weekAfter("2026-04-13", -1)).toBe("2026-04-06");
  });

  it("steps across the spring clock change without losing a day", () => {
    expect(weekAfter("2026-03-23", 1)).toBe("2026-03-30");
  });
});

describe("what a screen reader is told", () => {
  it("names the day, the hours and the room", () => {
    expect(spokenSession(anHour("2026-04-14", "10:00")))
      .toBe("DB101. Tuesday, 14 April, 10:00 to 11:30. room N-101.");
  });

  it("says there is no room rather than saying nothing", () => {
    expect(spokenSession(anHour("2026-04-14", "10:00", { roomCode: null })))
      .toContain("no room yet");
  });

  it("says a cancelled class is cancelled, and how far the word has got", () => {
    expect(spokenSession(anHour("2026-04-14", "10:00", {
      status: "CANCELLED",
      change: announcedAs("EVERYONE", "All 3 have opened it"),
    }))).toBe("DB101. Tuesday, 14 April, 10:00 to 11:30. room N-101. cancelled."
      + " All 3 have opened it.");
  });

  it("spells the date the same way wherever the browser is from", () => {
    expect(spokenDate("2026-04-13")).toBe("Monday, 13 April");
    expect(spokenDate("2026-12-01")).toBe("Tuesday, 1 December");
    expect(shortDate("2026-12-01")).toBe("Tue 1");
  });
});

describe("which classes are struck through", () => {
  it("strikes the ones that are not happening as timetabled", () => {
    expect(isStruckThrough(anHour("2026-04-14", "10:00", { status: "CANCELLED" }))).toBe(true);
    expect(isStruckThrough(anHour("2026-04-14", "10:00", { status: "RESCHEDULED" }))).toBe(true);
  });

  it("strikes a class whose change still stands, whatever the row says", () => {
    expect(isStruckThrough(anHour("2026-04-14", "10:00", {
      change: announcedAs("SOME", "1 of 3 have opened it"),
    }))).toBe(true);
    expect(isStruckThrough(anHour("2026-04-14", "10:00", {
      change: announcedAs("SOME", "1 of 3 have opened it", { type: "RESCHEDULE", said: "Moved" }),
    }))).toBe(true);
  });

  it("leaves the ones that are", () => {
    expect(isStruckThrough(anHour("2026-04-14", "10:00"))).toBe(false);
    expect(isStruckThrough(anHour("2026-04-14", "10:00", { status: "MAKEUP" }))).toBe(false);
    expect(isStruckThrough(anHour("2026-04-14", "10:00", { status: "COMPLETED" }))).toBe(false);
    expect(isStruckThrough(anHour("2026-04-14", "10:00", {
      change: announcedAs("SOME", "1 of 3 have opened it",
        { type: "ABSENCE", said: "You will be away" }),
    }))).toBe(false);
  });
});
