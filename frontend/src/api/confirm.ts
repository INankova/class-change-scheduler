import { useMutation, useQueryClient } from "@tanstack/react-query";
import type { UseMutationResult } from "@tanstack/react-query";
import { request, send, ServerRefused, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import { whenTheSlotRuns } from "./suggestions";
import type {
  BlockingDetail, ConfirmedMakeup, Preset, StaleProposal, SuggestedSlot, WhoWillHear,
} from "./contract";

export const UNDO_SECONDS = 10;

export function aboutToSend(): ConfirmedMakeup {
  return {
    makeupSessionId: "",
    undoDeadline: new Date(Date.now() + UNDO_SECONDS * 1000).toISOString(),
  };
}

export type Settled =
  | { readonly kind: "confirmed"; readonly confirmed: ConfirmedMakeup }
  | { readonly kind: "stale"; readonly stale: StaleProposal };

export function whatConfirmingDoes(who: WhoWillHear): string {
  return who.students === 1
    ? "Confirm and tell 1 student"
    : `Confirm and tell ${String(who.students)} students`;
}

export function theNoticeTheyGet(slot: SuggestedSlot, who: WhoWillHear): string[] {
  const lines = [`Your class is being made up on ${whenTheSlotRuns(slot)}.`];
  if (who.yourMessage !== null && who.yourMessage.trim() !== "") {
    lines.push(who.yourMessage.trim());
  }
  return lines;
}

export function whyItWasTaken(inTheWay: BlockingDetail[]): string {
  const said = inTheWay.map((detail) => detail.names.length === 0
    ? detail.said
    : `${detail.said} (${detail.names.join(", ")})`);
  return said.length === 0 ? "the slot you chose no longer stands" : said.join("; ");
}

export function secondsLeft(deadline: string, now: number): number {
  const left = Math.ceil((Date.parse(deadline) - now) / 1000);
  return left < 0 ? 0 : left;
}

function staleIn(refused: ServerRefused): StaleProposal | null {
  if (refused.status !== 409) {
    return null;
  }
  let body: Partial<StaleProposal>;
  try {
    body = JSON.parse(refused.body) as Partial<StaleProposal>;
  } catch {
    return null;
  }
  return body.refreshed === undefined ? null : body as StaleProposal;
}

export function useConfirm(announcementId: string,
                           preset: Preset): UseMutationResult<Settled, Error, string> {
  const who = useWhoIsAsking();
  const cache = useQueryClient();
  return useMutation({
    mutationFn: async (candidateId: string): Promise<Settled> => {
      try {
        const confirmed = await request<ConfirmedMakeup>(who,
          `/api/announcements/${announcementId}/makeup-suggestions/${candidateId}`
            + `/confirm?preset=${preset}`,
          { method: "POST" });
        return { kind: "confirmed", confirmed };
      } catch (refused) {
        const stale = refused instanceof ServerRefused ? staleIn(refused) : null;
        if (stale === null) {
          throw refused as Error;
        }
        return { kind: "stale", stale };
      }
    },
    onSuccess: (settled) => {
      if (settled.kind === "stale") {
        cache.setQueryData(cacheKeys.suggestions(announcementId, preset),
          settled.stale.refreshed);
        return;
      }
      void cache.invalidateQueries({ queryKey: ["week"] });
    },
  });
}

export function useUndo(announcementId: string): UseMutationResult<void, Error, void> {
  const who = useWhoIsAsking();
  const cache = useQueryClient();
  return useMutation({
    mutationFn: () => send(who, `/api/announcements/${announcementId}/withdraw`,
      { method: "POST" }),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["announcement", announcementId] });
      void cache.invalidateQueries({ queryKey: ["week"] });
    },
  });
}
