import { useQuery } from "@tanstack/react-query";
import type { UseQueryResult } from "@tanstack/react-query";
import { request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import { shortDate, spokenDate } from "./week";
import type { StudentHour, StudentWeekResponse } from "./contract";

export const NOTHING_THIS_WEEK = "No classes this week.";

export function useSchedule(studentId: string,
                            from: string): UseQueryResult<StudentWeekResponse> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.schedule(studentId, from),
    queryFn: () => request<StudentWeekResponse>(who, `/api/students/me/week?from=${from}`),
  });
}

export function whenItRuns(hour: StudentHour): string {
  return `${hour.localStartTime}–${hour.localEndTime}`;
}

export function whereItMovedTo(hour: StudentHour): string | null {
  const moved = hour.movedTo;
  if (moved === null) {
    return null;
  }
  const room = moved.roomCode === null || moved.roomCode === hour.roomCode
    ? ""
    : `, ${moved.roomCode}`;
  return `Now ${shortDate(moved.localDate)}, ${moved.localStartTime}${room}`;
}

export function whatItMakesUpFor(hour: StudentHour): string | null {
  const was = hour.madeUpFor;
  return was === null
    ? null
    : `Makes up for ${was.courseCode} on ${shortDate(was.localDate)}, ${was.localStartTime}`;
}

export function weekSpoken(from: string, to: string): string {
  return `${spokenDate(from)} to ${spokenDate(to)}`;
}
