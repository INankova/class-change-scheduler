import { useQuery } from "@tanstack/react-query";
import type { UseQueryResult } from "@tanstack/react-query";
import { request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import { shortDate } from "./week";
import type {
  Half, Preset, RankedSlot, SuggestedSlot, SuggestionsResponse, WhatBlockedIt,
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

export function theRestOfTheRanking(answer: SuggestionsResponse): RankedSlot[] {
  const alreadyShown = new Set(answer.shown.map((slot) => slot.candidateId));
  return answer.all.filter((row) => !alreadyShown.has(row.candidateId));
}
