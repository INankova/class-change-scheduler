import { useQuery } from "@tanstack/react-query";
import type { UseQueryResult } from "@tanstack/react-query";
import { request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import type { WeekResponse, WeekSession } from "./contract";

export const DAY_OPENS = 7;
export const DAY_CLOSES = 22;
const SLOTS_PER_HOUR = 4;
const MINUTES_PER_SLOT = 60 / SLOTS_PER_HOUR;

export const SLOTS_A_DAY = (DAY_CLOSES - DAY_OPENS) * SLOTS_PER_HOUR;

export function useWeek(instructorId: string, from: string): UseQueryResult<WeekResponse> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.week(instructorId, from),
    queryFn: () => request<WeekResponse>(who, `/api/instructors/me/week?from=${from}`),
  });
}

export function mondayOf(day: Date): string {
  const monday = new Date(Date.UTC(day.getFullYear(), day.getMonth(), day.getDate()));
  monday.setUTCDate(monday.getUTCDate() - ((monday.getUTCDay() + 6) % 7));
  return monday.toISOString().slice(0, 10);
}

export function weekAfter(from: string, weeks: number): string {
  const moved = new Date(`${from}T00:00:00Z`);
  moved.setUTCDate(moved.getUTCDate() + weeks * 7);
  return moved.toISOString().slice(0, 10);
}

export function slotOf(time: string): number {
  const [hours, minutes] = time.split(":");
  return (Number(hours) - DAY_OPENS) * SLOTS_PER_HOUR
    + Math.floor(Number(minutes) / MINUTES_PER_SLOT);
}

export function slotsLong(session: WeekSession): number {
  return Math.max(1, slotOf(session.localEndTime) - slotOf(session.localStartTime));
}

export function hoursDown(): string[] {
  const hours: string[] = [];
  for (let hour = DAY_OPENS; hour < DAY_CLOSES; hour++) {
    hours.push(`${String(hour).padStart(2, "0")}:00`);
  }
  return hours;
}

export function isStruckThrough(session: WeekSession): boolean {
  if (session.status === "CANCELLED" || session.status === "RESCHEDULED") {
    return true;
  }
  const change = session.change;
  return change !== null && (change.type === "CANCELLATION" || change.type === "RESCHEDULE");
}

const DAYS = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August",
  "September", "October", "November", "December"];

function named(date: string): { day: string; month: string; dayOfMonth: string } {
  const on = new Date(`${date}T00:00:00Z`);
  return {
    day: DAYS[on.getUTCDay()] ?? date,
    month: MONTHS[on.getUTCMonth()] ?? date,
    dayOfMonth: String(on.getUTCDate()),
  };
}

export function spokenDate(date: string): string {
  const { day, month, dayOfMonth } = named(date);
  return `${day}, ${dayOfMonth} ${month}`;
}

export function shortDate(date: string): string {
  const { day, dayOfMonth } = named(date);
  return `${day.slice(0, 3)} ${dayOfMonth}`;
}

export function spokenSession(session: WeekSession): string {
  const parts = [
    session.courseCode,
    `${spokenDate(session.localDate)}, ${session.localStartTime} to ${session.localEndTime}`,
    session.roomCode === null ? "no room yet" : `room ${session.roomCode}`,
  ];
  if (isStruckThrough(session)) {
    parts.push(session.status === "CANCELLED" ? "cancelled" : "moved");
  }
  if (session.change !== null) {
    parts.push(session.change.notified.said);
  }
  return `${parts.join(". ")}.`;
}
