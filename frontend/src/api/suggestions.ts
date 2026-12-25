import type { Half, Preset, SuggestedSlot, SuggestionsResponse } from "./contract";

export async function suggestionsFor(announcementId: string, instructorId: string,
                                     preset: Preset): Promise<SuggestionsResponse> {
  const answer = await fetch(
    `/api/announcements/${announcementId}/makeup-suggestions?preset=${preset}`,
    { headers: { "X-Instructor-Id": instructorId } },
  );
  if (!answer.ok) {
    throw new Error(`the server answered ${String(answer.status)}`);
  }
  return (await answer.json()) as SuggestionsResponse;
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
