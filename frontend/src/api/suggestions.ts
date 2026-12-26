import { useQuery } from "@tanstack/react-query";
import type { UseQueryResult } from "@tanstack/react-query";
import { request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import { shortDate, spokenDate } from "./week";
import type {
  Half, Preset, RankedSlot, RelaxationKind, SuggestedSlot, SuggestionsResponse, WhatBlockedIt,
} from "./contract";

export function useSuggestions(announcementId: string,
                               preset: Preset): UseQueryResult<SuggestionsResponse> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.suggestions(announcementId, preset),
    queryFn: () => request<SuggestionsResponse>(who,
      `/api/announcements/${announcementId}/makeup-suggestions?preset=${preset}`),
    placeholderData: (kept) => kept,
  });
}

export function whenItRuns(half: Half): string {
  return `${shortDate(half.date)}, ${half.startsAt}–${half.endsAt} · ${half.roomCode}`;
}

export function whenTheSlotRuns(slot: RankedSlot | SuggestedSlot): string {
  return `${slot.halves.map(whenItRuns).join(" + ")} · ${slot.relativeToOriginal}`;
}

export function spokenHalf(half: Half): string {
  return `${spokenDate(half.date)}, ${half.startsAt} to ${half.endsAt}, room ${half.roomCode}`;
}

export function spokenSlot(slot: RankedSlot | SuggestedSlot): string {
  return `${slot.halves.map(spokenHalf).join(", and then ")}. ${slot.relativeToOriginal}.`;
}

export function howManyCanCome(slot: RankedSlot | SuggestedSlot): string {
  const { canAttend, total } = slot.attendance;
  return canAttend === total
    ? `all ${String(total)} can attend`
    : `${String(canAttend)} of ${String(total)} can attend`;
}

export function asAFraction(slot: RankedSlot | SuggestedSlot): string {
  return `${String(slot.attendance.canAttend)}/${String(slot.attendance.total)}`;
}

export function howFullTheBarIs(slot: RankedSlot | SuggestedSlot): number {
  const { canAttend, total } = slot.attendance;
  return total === 0 ? 0 : Math.round((canAttend / total) * 100);
}

export function whoIsKeptAway(slot: SuggestedSlot): string[] {
  return slot.whoCannotAttend.map((student) =>
    `${student.name} · ${student.clashesWith.join(", ")}`);
}

export function whyThisSlot(slot: RankedSlot | SuggestedSlot): string[] {
  return slot.reasons;
}

export function theWholeBreakdown(slot: RankedSlot | SuggestedSlot): [string, number][] {
  return Object.entries(slot.breakdown)
    .sort(([left, mine], [right, theirs]) => theirs - mine || left.localeCompare(right))
    .map(([criterion, weighted]) => [criterion.toLowerCase().replaceAll("_", " "), weighted]);
}

export function whatBlockedIt(miss: WhatBlockedIt): string {
  const inTheWay = miss.blockedBy.map((detail) => detail.names.length === 0
    ? detail.said
    : `${detail.said} (${detail.names.join(", ")})`);
  return `${shortDate(miss.date)}, ${miss.startsAt} — ${inTheWay.join("; ")}`;
}

export const RUNGS = [
  "LONGER_WINDOW",
  "LATER_TEACHING_HOURS",
  "LOWER_ATTENDANCE_FLOOR",
  "CAPACITY_FOR_THOSE_WHO_CAN_COME",
  "ONLY_REQUIRED_FEATURES",
  "TWO_HALF_SESSIONS",
] as const satisfies readonly RelaxationKind[];

export const everyRungIsListed: [Exclude<RelaxationKind, (typeof RUNGS)[number]>] extends [never]
  ? true : never = true;

export function whatWasTried(answer: SuggestionsResponse): string[] {
  return answer.relaxationsApplied.map((relaxed) => relaxed.said);
}

export function nothingLeftToLoosen(answer: SuggestionsResponse): boolean {
  const applied = new Set(answer.relaxationsApplied.map((relaxed) => relaxed.kind));
  return RUNGS.every((rung) => applied.has(rung));
}

export function theRestOfTheRanking(answer: SuggestionsResponse): RankedSlot[] {
  const alreadyShown = new Set(answer.shown.map((slot) => slot.candidateId));
  return answer.all.filter((row) => !alreadyShown.has(row.candidateId));
}
