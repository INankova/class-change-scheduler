import { describe, expect, it } from "vitest";
import { weekSpoken, whatItMakesUpFor, whenItRuns, whereItMovedTo } from "./schedule";
import { MADE_UP_FOR, anHourOf, cancelled } from "../test/aTimetable";

describe("what a row of the timetable says", () => {
  it("names the hour the class runs", () => {
    expect(whenItRuns(anHourOf())).toBe("10:00–11:30");
  });

  it("says where a moved class went, room and all", () => {
    expect(whereItMovedTo(anHourOf())).toBeNull();
    expect(whereItMovedTo(cancelled({
      movedTo: {
        localDate: "2026-04-16", localStartTime: "14:00", localEndTime: "15:30",
        roomCode: "A-110",
      },
    }))).toBe("Now Thu 16, 14:00, A-110");
  });

  it("leaves the room out when the class stays where it was", () => {
    expect(whereItMovedTo(cancelled({
      movedTo: {
        localDate: "2026-04-16", localStartTime: "14:00", localEndTime: "15:30",
        roomCode: "N-101",
      },
    }))).toBe("Now Thu 16, 14:00");
  });

  it("names the class a make-up stands in for", () => {
    expect(whatItMakesUpFor(anHourOf())).toBeNull();
    expect(whatItMakesUpFor(anHourOf({ madeUpFor: MADE_UP_FOR })))
      .toBe("Makes up for DB101 on Tue 14, 10:00");
  });

  it("spells out the week it is showing", () => {
    expect(weekSpoken("2026-04-13", "2026-04-19"))
      .toBe("Monday, 13 April to Sunday, 19 April");
  });
});
