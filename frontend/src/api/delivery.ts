import { useQuery } from "@tanstack/react-query";
import type { UseQueryResult } from "@tanstack/react-query";
import { request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import type { DeliveryReport } from "./contract";

export const REMINDERS_COME_LATER =
  "Reminders are not switched on yet. They arrive with the automatic one, a day before the class.";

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
