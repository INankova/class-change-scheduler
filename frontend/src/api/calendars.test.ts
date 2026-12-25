import { describe, expect, it } from "vitest";
import { closedOn, envelopeOf, hoursDownTheSide, minutesInto, placeOf, weekAround }
  from "./calendars";
import type { Span } from "./contract";

const DAY: Span[] = [
  { date: "2026-03-02", startsAt: "08:00", endsAt: "13:00" },
  { date: "2026-03-02", startsAt: "14:00", endsAt: "20:00" },
];

describe("placing a span in the grid", () => {
  it("reads a time as minutes into the day", () => {
    expect(minutesInto("08:00")).toBe(480);
    expect(minutesInto("13:45")).toBe(825);
  });

  it("takes the envelope from the widest teaching day", () => {
    expect(envelopeOf(DAY)).toEqual({ opensAt: 480, closesAt: 1200 });
  });

  it("falls back to a plain day when there is no teaching at all", () => {
    expect(envelopeOf([])).toEqual({ opensAt: 480, closesAt: 1200 });
  });

  it("places a span as a share of the envelope", () => {
    expect(placeOf({ date: "2026-03-02", startsAt: "09:00", endsAt: "10:30" }, envelopeOf(DAY)))
      .toEqual({ top: `${String((60 / 720) * 100)}%`, height: `${String((90 / 720) * 100)}%` });
  });

  it("names the hour marks inside the envelope and no others", () => {
    expect(hoursDownTheSide(envelopeOf(DAY))).toEqual([
      "08:00", "09:00", "10:00", "11:00", "12:00", "13:00", "14:00", "15:00", "16:00", "17:00",
      "18:00", "19:00", "20:00",
    ]);
  });
});

describe("the time that is not teaching time", () => {
  it("is the gap between the runs of the day", () => {
    expect(closedOn(DAY, "2026-03-02", envelopeOf(DAY)))
      .toEqual([{ date: "2026-03-02", startsAt: "13:00", endsAt: "14:00" }]);
  });

  it("is the whole envelope on a day with no teaching", () => {
    expect(closedOn(DAY, "2026-03-07", envelopeOf(DAY)))
      .toEqual([{ date: "2026-03-07", startsAt: "08:00", endsAt: "20:00" }]);
  });

  it("does not invent a gap when one run swallows another", () => {
    const nested: Span[] = [
      { date: "2026-03-04", startsAt: "08:00", endsAt: "18:00" },
      { date: "2026-03-04", startsAt: "10:00", endsAt: "11:00" },
    ];
    expect(closedOn(nested, "2026-03-04", envelopeOf(DAY)))
      .toEqual([{ date: "2026-03-04", startsAt: "18:00", endsAt: "20:00" }]);
  });

  it("covers the tail of a day that closes early", () => {
    const early: Span[] = [{ date: "2026-03-03", startsAt: "08:00", endsAt: "12:00" }];
    expect(closedOn([...DAY, ...early], "2026-03-03", envelopeOf(DAY)))
      .toEqual([{ date: "2026-03-03", startsAt: "12:00", endsAt: "20:00" }]);
  });
});

describe("the week a slot falls in", () => {
  it("runs Monday to Sunday whichever day is asked about", () => {
    expect(weekAround("2026-03-05")).toEqual({ from: "2026-03-02", to: "2026-03-08" });
    expect(weekAround("2026-03-02")).toEqual({ from: "2026-03-02", to: "2026-03-08" });
    expect(weekAround("2026-03-08")).toEqual({ from: "2026-03-02", to: "2026-03-08" });
  });

  it("is nothing at all when there is no slot to be around", () => {
    expect(weekAround("")).toEqual({ from: "", to: "" });
  });
});
