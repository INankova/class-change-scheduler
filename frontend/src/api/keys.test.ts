import { describe, expect, it } from "vitest";
import { cacheKeys } from "./keys";

const ONE = "11111111-1111-1111-1111-111111111111";
const ANOTHER = "99999999-9999-9999-9999-999999999999";

describe("what the cache is keyed by", () => {
  it("keeps two announcements apart", () => {
    expect(cacheKeys.suggestions(ONE, "BALANCED"))
      .not.toEqual(cacheKeys.suggestions(ANOTHER, "BALANCED"));
  });

  it("keeps two presets of one announcement apart", () => {
    expect(cacheKeys.suggestions(ONE, "BALANCED"))
      .not.toEqual(cacheKeys.suggestions(ONE, "BEST_ATTENDANCE"));
  });

  it("returns the same key for the same question", () => {
    expect(cacheKeys.suggestions(ONE, "BALANCED"))
      .toEqual(cacheKeys.suggestions(ONE, "BALANCED"));
  });

  it("keeps one instructor's week away from another's", () => {
    expect(cacheKeys.week(ONE, "2026-03-02")).not.toEqual(cacheKeys.week(ANOTHER, "2026-03-02"));
  });

  it("keeps one session's audience away from another's", () => {
    expect(cacheKeys.affected(ONE)).not.toEqual(cacheKeys.affected(ANOTHER));
  });

  it("keeps one session away from another", () => {
    expect(cacheKeys.session(ONE)).not.toEqual(cacheKeys.session(ANOTHER));
  });

  it("keeps the audience apart from the session it belongs to", () => {
    expect(cacheKeys.affected(ONE)).not.toEqual(cacheKeys.session(ONE));
  });

  it("keeps one instructor's pending make-ups away from another's", () => {
    expect(cacheKeys.awaitingMakeup(ONE)).not.toEqual(cacheKeys.awaitingMakeup(ANOTHER));
  });

  it("keeps one student's inbox away from another's", () => {
    expect(cacheKeys.inbox(ONE, 0)).not.toEqual(cacheKeys.inbox(ANOTHER, 0));
  });
});
