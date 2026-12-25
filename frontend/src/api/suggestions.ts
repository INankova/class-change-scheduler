import { useQuery } from "@tanstack/react-query";
import type { UseQueryResult } from "@tanstack/react-query";
import { request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import type { Half, Preset, SuggestedSlot, SuggestionsResponse } from "./contract";

export function useSuggestions(announcementId: string,
                               preset: Preset): UseQueryResult<SuggestionsResponse> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.suggestions(announcementId, preset),
    queryFn: () => request<SuggestionsResponse>(who,
      `/api/announcements/${announcementId}/makeup-suggestions?preset=${preset}`),
  });
}

export function whenItRuns(half: Half): string {
  return `${half.date} ${half.startsAt}–${half.endsAt} · ${half.roomCode}`;
}

export function howManyCanCome(slot: SuggestedSlot): string {
  const { canAttend, total } = slot.attendance;
  return canAttend === total
    ? `all ${String(total)} can attend`
    : `${String(canAttend)} of ${String(total)} can attend`;
}

export function whoIsKeptAway(slot: SuggestedSlot): string[] {
  return slot.whoCannotAttend.map((student) =>
    `${student.name} · ${student.clashesWith.join(", ")}`);
}

export function whyThisSlot(slot: SuggestedSlot): string[] {
  return [slot.relativeToOriginal, ...slot.reasons];
}

