import { urlOf } from "./fetching";
import type { MadeUpFor, StudentHour, StudentWeekResponse } from "../api/contract";

export const MONDAY = "2026-04-13";

export const AN_HOUR: StudentHour = {
  sessionId: "77777777-0000-0000-0000-000000000001",
  courseCode: "DB101",
  courseTitle: "Databases",
  localDate: "2026-04-14",
  localStartTime: "10:00",
  localEndTime: "11:30",
  zoneId: "Europe/Sofia",
  roomCode: "N-101",
  said: null,
  reason: null,
  struckThrough: false,
  movedTo: null,
  madeUpFor: null,
  noticeId: null,
  clashesWith: null,
};

export const MADE_UP_FOR: MadeUpFor = {
  sessionId: "77777777-0000-0000-0000-000000000009",
  courseCode: "DB101",
  localDate: "2026-04-14",
  localStartTime: "10:00",
};

export function anHourOf(more: Partial<StudentHour> = {}): StudentHour {
  return { ...AN_HOUR, ...more };
}

export function cancelled(more: Partial<StudentHour> = {}): StudentHour {
  return anHourOf({
    said: "Cancelled",
    reason: "Illness",
    struckThrough: true,
    noticeId: "88888888-0000-0000-0000-000000000001",
    ...more,
  });
}

export function aTimetableFrom(from: string, hours: StudentHour[]): StudentWeekResponse {
  const days = Array.from({ length: 7 }, (_unused, offset) => {
    const date = new Date(`${from}T00:00:00Z`);
    date.setUTCDate(date.getUTCDate() + offset);
    const on = date.toISOString().slice(0, 10);
    return { date: on, hours: hours.filter((hour) => hour.localDate === on) };
  });
  return { from, to: days[6]?.date ?? from, days };
}

export function answeringEachWeek(...hours: StudentHour[]) {
  return (asked: RequestInfo | URL) => {
    const from = new URL(urlOf(asked), "http://localhost").searchParams.get("from") ?? MONDAY;
    return Promise.resolve(new Response(JSON.stringify(aTimetableFrom(from, hours)), {
      status: 200, headers: { "Content-Type": "application/json" },
    }));
  };
}
