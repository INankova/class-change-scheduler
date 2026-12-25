import type {
  SuggestedSlot, SuggestionsResponse, WhatBlockedIt, WhoCannotAttend,
} from "../api/contract";

export function aSlot(candidateId: string, date: string, canAttend = 3): SuggestedSlot {
  return {
    candidateId,
    halves: [{
      date,
      startsAt: "10:00",
      endsAt: "11:30",
      roomId: "44444444-4444-4444-4444-444444444444",
      roomCode: "N-101",
    }],
    tier: "RECOMMENDED",
    relativeToOriginal: "2 days later",
    attendance: { canAttend, total: 3 },
    reasons: ["Everyone can attend", "The room they usually have"],
    whoCannotAttend: [],
    total: 0.91,
    breakdown: { ATTENDANCE: 1 },
    policyVersion: 1,
    preset: "BALANCED",
    relaxations: [],
  };
}

export function anAnswerWith(...shown: SuggestedSlot[]): SuggestionsResponse {
  return {
    shown,
    all: shown.map(({ whoCannotAttend: _ignored, ...row }) => row),
    relaxationsApplied: [],
    limitingFactor: null,
    nearMisses: [],
  };
}

export function keptAway(...students: [string, string][]): WhoCannotAttend[] {
  return students.map(([name, clash], n) => ({
    studentId: `eeeeeeee-0000-0000-0000-00000000000${String(n)}`,
    name,
    clashesWith: [clash],
  }));
}

export function nothingFits(said: string, ...near: WhatBlockedIt[]): SuggestionsResponse {
  return {
    shown: [],
    all: [],
    relaxationsApplied: [
      { kind: "LONGER_WINDOW", said: "looked further ahead than usual" },
      { kind: "TWO_HALF_SESSIONS", said: "split the class into two halves" },
    ],
    limitingFactor: { blockers: ["ROOM"], said, slotsItWouldFree: 12 },
    nearMisses: near,
  };
}

export function aNearMiss(date: string, startsAt: string, said: string,
                          ...names: string[]): WhatBlockedIt {
  return {
    date,
    startsAt,
    blockedBy: [{ kind: "GROUPS", said, names, what: ["ffffffff-0000-0000-0000-000000000001"] }],
  };
}
