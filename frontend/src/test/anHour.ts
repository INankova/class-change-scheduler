import type { Change, Heard, WeekResponse, WeekSession } from "../api/contract";

export const MONDAY = "2026-04-13";

export function anHour(on: string, at: string, more: Partial<WeekSession> = {}): WeekSession {
  const [hours] = at.split(":");
  return {
    id: `aaaaaaaa-0000-0000-0000-0000000000${hours ?? "07"}`,
    courseCode: "DB101",
    courseTitle: "Databases",
    startsAt: `${on}T07:00:00Z`,
    endsAt: `${on}T08:30:00Z`,
    localDate: on,
    localStartTime: at,
    localEndTime: `${String(Number(hours) + 1).padStart(2, "0")}:30`,
    zoneId: "Europe/Sofia",
    status: "SCHEDULED",
    roomCode: "N-101",
    change: null,
    ...more,
  };
}

export function announcedAs(heard: Heard, said: string, more: Partial<Change> = {}): Change {
  return {
    announcementId: "bbbbbbbb-0000-0000-0000-000000000001",
    type: "CANCELLATION",
    said: "Cancelled",
    reason: "Illness",
    awaitingMakeup: false,
    notified: { heard, said, at: "2026-04-10T09:00:00Z", told: 3, read: 1, unreachable: 0 },
    ...more,
  };
}

export function aWeekOf(...sessions: WeekSession[]): WeekResponse {
  const days = Array.from({ length: 7 }, (_unused, offset) => {
    const date = new Date(`${MONDAY}T00:00:00Z`);
    date.setUTCDate(date.getUTCDate() + offset);
    const on = date.toISOString().slice(0, 10);
    return { date: on, sessions: sessions.filter((session) => session.localDate === on) };
  });
  return { from: MONDAY, to: days[6]?.date ?? MONDAY, days };
}

export function anAudience(distinctCount: number, ...codes: string[]) {
  return {
    sessionId: "aaaaaaaa-0000-0000-0000-000000000010",
    on: "2026-04-14",
    groups: codes.map((code, n) => ({
      groupId: `cccccccc-0000-0000-0000-00000000000${String(n)}`,
      code,
      memberCount: distinctCount,
    })),
    distinctCount,
    notifications: distinctCount + 1,
  };
}
