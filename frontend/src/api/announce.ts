import { useMutation, useQueryClient } from "@tanstack/react-query";
import type { UseMutationResult } from "@tanstack/react-query";
import { ServerRefused, request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import type { AnnounceChange, AnnouncementMade, ChangeType } from "./contract";

export const KINDS = [
  { type: "ABSENCE", said: "I'll be absent" },
  { type: "CANCELLATION", said: "Cancel session" },
  { type: "RESCHEDULE", said: "Move it" },
  { type: "MAKEUP_SCHEDULED", said: "Add a make-up" },
] as const satisfies readonly { type: ChangeType; said: string }[];

export const everyKindIsOffered: [Exclude<ChangeType, (typeof KINDS)[number]["type"]>] extends
  [never] ? true : never = true;

export const REASONS = ["Illness", "Travel", "Institutional"];

export function looksForMakeupSlots(type: ChangeType): boolean {
  switch (type) {
    case "CANCELLATION":
    case "ABSENCE":
      return true;
    case "RESCHEDULE":
    case "MAKEUP_SCHEDULED":
      return false;
  }
}

export function needsATimeToMoveTo(type: ChangeType): boolean {
  return type === "RESCHEDULE";
}

export function needsAClassItMakesUpFor(type: ChangeType): boolean {
  return type === "MAKEUP_SCHEDULED";
}

export function canNameCover(type: ChangeType): boolean {
  return type === "ABSENCE";
}

export function saidBy(refused: unknown): string {
  if (!(refused instanceof ServerRefused)) {
    return refused instanceof Error ? refused.message : "something went wrong";
  }
  try {
    const body: unknown = JSON.parse(refused.body);
    if (typeof body === "object" && body !== null && "message" in body
      && typeof body.message === "string") {
      return body.message;
    }
  } catch {
    return refused.body;
  }
  return refused.body;
}

export function useAnnounce(sessionId: string): UseMutationResult<
  AnnouncementMade, Error, AnnounceChange> {
  const who = useWhoIsAsking();
  const cache = useQueryClient();
  return useMutation({
    mutationFn: (change: AnnounceChange) => request<AnnouncementMade>(who, "/api/announcements", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(change),
    }),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: cacheKeys.session(sessionId) });
      void cache.invalidateQueries({ queryKey: ["week"] });
    },
  });
}
