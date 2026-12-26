import { describe, expect, it } from "vitest";
import { howFarItGot, stillWaiting } from "./delivery";
import { DANA, IVAN, MIRA, aReport } from "../test/aDelivery";

describe("what the panel says about the notices", () => {
  it("counts the students who have not opened it, not the ones who have", () => {
    expect(stillWaiting(aReport())).toBe("3 students have not opened it yet");
    expect(stillWaiting(aReport({ unread: [MIRA] }))).toBe("1 student has not opened it yet");
  });

  it("keeps the share read as a share, with the two numbers behind it", () => {
    expect(howFarItGot(aReport({ read: 2, unread: [DANA] })))
      .toBe("2 of 3 opened it · 66% of the class");
    expect(howFarItGot(aReport({ read: 3, unread: [] })))
      .toBe("3 of 3 opened it · 100% of the class");
  });

  it("never reads as the whole class while one student has not opened it", () => {
    expect(howFarItGot(aReport({ notified: 200, read: 199, unread: [MIRA] })))
      .toBe("199 of 200 opened it · 99% of the class");
  });

  it("says there was nobody to tell rather than dividing by nothing", () => {
    expect(howFarItGot(aReport({ notified: 0, unread: [] })))
      .toBe("There was nobody to tell.");
  });

  it("counts the unread from the names it can list", () => {
    expect(stillWaiting(aReport({ notified: 3, read: 1, unread: [IVAN, DANA] })))
      .toBe("2 students have not opened it yet");
  });
});
