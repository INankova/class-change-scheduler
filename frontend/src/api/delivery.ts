import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { UseMutationResult, UseQueryResult } from "@tanstack/react-query";
import { request, send, ServerRefused, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import type { DeliveryReport } from "./contract";

export function useDelivery(announcementId: string): UseQueryResult<DeliveryReport> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.delivery(announcementId),
    queryFn: () => request<DeliveryReport>(who,
      `/api/announcements/${announcementId}/delivery`),
  });
}

export function stillWaiting(report: DeliveryReport): string {
  const waiting = report.unread.length;
  return waiting === 1
    ? "1 student has not opened it yet"
    : `${String(waiting)} students have not opened it yet`;
}

export function howFarItGot(report: DeliveryReport): string {
  if (report.notified === 0) {
    return "There was nobody to tell.";
  }
  const share = Math.floor((report.read / report.notified) * 100);
  return `${String(report.read)} of ${String(report.notified)} opened it`
    + ` · ${String(share)}% of the class`;
}

export function whatTheReminderButtonSays(report: DeliveryReport): string {
  const waiting = report.unread.length;
  if (waiting === 0) {
    return "Nobody left to remind";
  }
  return waiting === 1 ? "Remind the 1 who has not opened it"
    : `Remind the ${String(waiting)} who have not opened it`;
}

export function whyItWasRefused(refused: unknown): string {
  if (!(refused instanceof ServerRefused)) {
    return refused instanceof Error ? refused.message : "The reminder did not go out.";
  }
  try {
    const said = JSON.parse(refused.body) as { message?: string };
    return said.message ?? "The reminder did not go out.";
  } catch {
    return "The reminder did not go out.";
  }
}

export function useRemind(announcementId: string): UseMutationResult<void, Error, void> {
  const who = useWhoIsAsking();
  const cache = useQueryClient();
  return useMutation({
    mutationFn: () => send(who, `/api/announcements/${announcementId}/reminders`,
      { method: "POST" }),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: cacheKeys.delivery(announcementId) });
    },
  });
}
