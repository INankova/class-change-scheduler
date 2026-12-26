import { describe, expect, it } from "vitest";
import {
  byDay, dayHeading, todayWhereTheyAre, unreadBadge, whenItIsNow, whenItWas, whereItIsNow,
} from "./inbox";
import { aMove, aNotice } from "../test/aNotice";

describe("the student's inbox, day by day", () => {
  it("puts the newest day first and keeps the server's order inside a day", () => {
    const days = byDay([
      aNotice({ id: "a", arrivedOn: "2026-04-11" }),
      aNotice({ id: "b", arrivedOn: "2026-04-11" }),
      aNotice({ id: "c", arrivedOn: "2026-04-09" }),
      aNotice({ id: "d", arrivedOn: "2026-04-12" }),
    ]);

    expect(days.map((day) => day.date)).toEqual(["2026-04-12", "2026-04-11", "2026-04-09"]);
    expect(days[1]?.notices.map((notice) => notice.id)).toEqual(["a", "b"]);
  });

  it("carries the zone the day was named in", () => {
    const days = byDay([aNotice({ zoneId: "Europe/Sofia" })]);

    expect(days[0]?.zoneId).toBe("Europe/Sofia");
  });

  it("has nothing to group when nothing has changed", () => {
    expect(byDay([])).toEqual([]);
  });
});

describe("what a row says about the time", () => {
  it("names the hour as the student knows it", () => {
    expect(whenItWas(aNotice())).toBe("Tue 14, 10:00–11:30");
  });

  it("names the new hour only when there is one", () => {
    expect(whenItIsNow(aNotice())).toBeNull();
    expect(whenItIsNow(aMove())).toBe("Thu 16, 14:00–15:30");
  });

  it("names the new room only when it is a different one", () => {
    expect(whereItIsNow(aNotice())).toBeNull();
    expect(whereItIsNow(aMove())).toBe("A-110");
    expect(whereItIsNow(aMove({ roomCode: "A-110" }))).toBeNull();
  });
});

describe("the heading over a day", () => {
  it("says Today for the day the student is living in", () => {
    expect(dayHeading("2026-04-11", "2026-04-11")).toBe("Today");
  });

  it("spells out any other day", () => {
    expect(dayHeading("2026-04-11", "2026-04-12")).toBe("Saturday, 11 April");
  });

  it("reads today from the student's own zone, not the browser's", () => {
    const earlyInSofia = new Date("2026-04-11T22:30:00Z");

    expect(todayWhereTheyAre("Europe/Sofia", earlyInSofia)).toBe("2026-04-12");
    expect(todayWhereTheyAre("UTC", earlyInSofia)).toBe("2026-04-11");
  });
});

describe("the badge", () => {
  it("stays away when everything has been opened", () => {
    expect(unreadBadge(0)).toBeNull();
  });

  it("counts what is left unopened", () => {
    expect(unreadBadge(1)).toBe("1 unread");
    expect(unreadBadge(4)).toBe("4 unread");
  });
});
