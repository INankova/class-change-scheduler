import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { UseMutationResult, UseQueryResult } from "@tanstack/react-query";
import { fileFrom, request, streamOf, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import { shortDate, spokenDate } from "./week";
import type { InboxCard, InboxResponse } from "./contract";

export const ONCE_A_MINUTE = 60_000;

export const NOTHING_HAS_CHANGED = "No changes to your classes. You will hear here first.";

export type HowNoticesArrive = "live" | "polling";

export type ADayOfNotices = {
  readonly date: string;
  readonly zoneId: string;
  readonly notices: InboxCard[];
};

export function useInbox(studentId: string,
                         arriving: HowNoticesArrive): UseQueryResult<InboxResponse> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.inbox(studentId, 0),
    queryFn: () => request<InboxResponse>(who, "/api/notifications"),
    refetchInterval: arriving === "polling" ? ONCE_A_MINUTE : false,
  });
}

export function useNoticesArriving(): HowNoticesArrive {
  const who = useWhoIsAsking();
  const cache = useQueryClient();
  const [arriving, setArriving] = useState<HowNoticesArrive>("live");

  useEffect(() => {
    if (typeof globalThis.EventSource === "undefined") {
      setArriving("polling");
      return;
    }
    let opened: EventSource | null = null;
    let wanted = true;
    void streamOf(who, "/api/notifications/stream")
      .then((stream) => {
        if (!wanted) {
          stream.close();
          return;
        }
        opened = stream;
        stream.onopen = () => {
          void cache.invalidateQueries({ queryKey: ["inbox"] });
        };
        stream.onmessage = () => {
          void cache.invalidateQueries({ queryKey: ["inbox"] });
        };
        stream.onerror = () => {
          stream.close();
          setArriving("polling");
        };
      })
      .catch(() => {
        if (wanted) {
          setArriving("polling");
        }
      });
    return () => {
      wanted = false;
      opened?.close();
    };
  }, [who, cache]);

  return arriving;
}

export function useOpening(): UseMutationResult<InboxCard, Error, string> {
  return useChanging("read");
}

export function useAcknowledging(): UseMutationResult<InboxCard, Error, string> {
  return useChanging("acknowledge");
}

function useChanging(step: "read" | "acknowledge"): UseMutationResult<InboxCard, Error, string> {
  const who = useWhoIsAsking();
  const cache = useQueryClient();
  return useMutation({
    mutationFn: (notificationId: string) => request<InboxCard>(who,
      `/api/notifications/${notificationId}/${step}`, { method: "POST" }),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ["inbox"] });
    },
  });
}

export function byDay(notices: InboxCard[]): ADayOfNotices[] {
  const days = new Map<string, InboxCard[]>();
  for (const notice of notices) {
    const sameDay = days.get(notice.arrivedOn) ?? [];
    sameDay.push(notice);
    days.set(notice.arrivedOn, sameDay);
  }
  return [...days.entries()]
    .map(([date, sameDay]) => ({
      date,
      zoneId: sameDay[0]?.zoneId ?? "UTC",
      notices: sameDay,
    }))
    .sort((earlier, later) => later.date.localeCompare(earlier.date));
}

export function whenItWas(notice: InboxCard): string {
  return `${shortDate(notice.localDate)}, ${notice.localStartTime}–${notice.localEndTime}`;
}

export function whenItIsNow(notice: InboxCard): string | null {
  const moved = notice.movedTo;
  return moved === null
    ? null
    : `${shortDate(moved.localDate)}, ${moved.localStartTime}–${moved.localEndTime}`;
}

export function whereItIsNow(notice: InboxCard): string | null {
  const moved = notice.movedTo;
  if (moved === null || moved.roomCode === null || moved.roomCode === notice.roomCode) {
    return null;
  }
  return moved.roomCode;
}

export function todayWhereTheyAre(zoneId: string, now: Date): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: zoneId }).format(now);
}

export function dayHeading(date: string, today: string): string {
  return date === today ? "Today" : spokenDate(date);
}

export function unreadBadge(unread: number): string | null {
  if (unread === 0) {
    return null;
  }
  return unread === 1 ? "1 unread" : `${String(unread)} unread`;
}

export function useCalendarFile(): UseMutationResult<void, Error, InboxCard> {
  const who = useWhoIsAsking();
  return useMutation({
    mutationFn: async (notice: InboxCard) => {
      const file = await fileFrom(who, `/api/notifications/${notice.id}/calendar`);
      const held = URL.createObjectURL(file);
      const link = document.createElement("a");
      link.href = held;
      link.download = `${notice.courseCode}-${notice.localDate}.ics`;
      link.click();
      URL.revokeObjectURL(held);
    },
  });
}
