import type { SuggestedSlot, SuggestionsResponse } from "../api/contract";

export function aSlot(candidateId: string, date: string, canAttend = 3): SuggestedSlot {
  return {
    candidateId,
    halves: [{
      date,
      startsAt: "10:00:00",
      endsAt: "11:30:00",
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
    limitingFactor: { blockers: [], slotsItWouldFree: 0 },
    nearMisses: [],
  };
}
