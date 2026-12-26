import type {
  CalendarsResponse, Feasibility, RoomChoice, SuggestedSlot, SuggestionsResponse, WhatBlockedIt,
  WhoCannotAttend,
} from "../api/contract";

export function aSlot(candidateId: string, date: string, canAttend = 3): SuggestedSlot {
  return {
    candidateId,
    halves: [{
      date,
      startsAt: "10:00",
      endsAt: "11:30",
      roomId: "44444444-4444-4444-4444-444444444444",
      roomCode: "N-101",
    }],
    tier: "RECOMMENDED",
    relativeToOriginal: "2 days later",
    attendance: { canAttend, total: 3 },
    reasons: ["Everyone can attend", "The room they usually have"],
    whoCannotAttend: [],
    total: 0.91,
    breakdown: { ATTENDANCE: 1 },
    policyVersion: 1,
    preset: "BALANCED",
    relaxations: [],
  };
}

export function aSplitSlot(candidateId: string): SuggestedSlot {
  return {
    ...aSlot(candidateId, "2026-03-03"),
    halves: [
      {
        date: "2026-03-03",
        startsAt: "10:00",
        endsAt: "10:45",
        roomId: THE_ROOM,
        roomCode: "N-101",
      },
      {
        date: "2026-03-05",
        startsAt: "10:00",
        endsAt: "10:45",
        roomId: THE_ROOM,
        roomCode: "N-101",
      },
    ],
    relaxations: [{ kind: "TWO_HALF_SESSIONS", said: "split the class into two halves" }],
  };
}

export function anAnswerWith(...shown: SuggestedSlot[]): SuggestionsResponse {
  return {
    shown,
    all: shown.map(({ whoCannotAttend: _ignored, ...row }) => row),
    relaxationsApplied: [],
    limitingFactor: null,
    nearMisses: [],
    whoWillHear: { students: 58, yourMessage: "Sorry about the short notice." },
  };
}

export function keptAway(...students: [string, string][]): WhoCannotAttend[] {
  return students.map(([name, clash], n) => ({
    studentId: `eeeeeeee-0000-0000-0000-00000000000${String(n)}`,
    name,
    clashesWith: [clash],
  }));
}

export function nothingFits(said: string, ...near: WhatBlockedIt[]): SuggestionsResponse {
  return {
    shown: [],
    all: [],
    relaxationsApplied: [
      { kind: "LONGER_WINDOW", said: "looked further ahead than usual" },
      { kind: "TWO_HALF_SESSIONS", said: "split the class into two halves" },
    ],
    limitingFactor: { blockers: ["ROOM"], said, slotsItWouldFree: 12 },
    nearMisses: near,
    whoWillHear: { students: 58, yourMessage: null },
  };
}

export function afterTheWholeLadder(answer: SuggestionsResponse): SuggestionsResponse {
  return {
    ...answer,
    relaxationsApplied: [
      { kind: "LONGER_WINDOW", said: "looked further ahead than usual" },
      { kind: "LATER_TEACHING_HOURS", said: "taught later into the evening" },
      { kind: "LOWER_ATTENDANCE_FLOOR", said: "settled for fewer students" },
      { kind: "CAPACITY_FOR_THOSE_WHO_CAN_COME", said: "sized the room for those who can come" },
      { kind: "ONLY_REQUIRED_FEATURES", said: "asked only for what the class needs" },
      { kind: "TWO_HALF_SESSIONS", said: "split the class into two halves" },
    ],
  };
}

export function aNearMiss(date: string, startsAt: string, said: string,
                          ...names: string[]): WhatBlockedIt {
  return {
    date,
    startsAt,
    blockedBy: [{ kind: "GROUPS", said, names, what: ["ffffffff-0000-0000-0000-000000000001"] }],
  };
}

export function aCalendarWeek(): CalendarsResponse {
  return {
    campusZone: "Europe/Sofia",
    zoneSaid: "Europe/Sofia (EET)",
    days: ["2026-03-02", "2026-03-03", "2026-03-04", "2026-03-05", "2026-03-06"],
    teachingHours: ["2026-03-02", "2026-03-03", "2026-03-04", "2026-03-05", "2026-03-06"]
      .flatMap((date) => [
        { date, startsAt: "08:00", endsAt: "13:00" },
        { date, startsAt: "14:00", endsAt: "20:00" },
      ]),
    calendars: [
      {
        id: "dddddddd-0000-0000-0000-000000000001",
        name: "Your classes",
        kind: "INSTRUCTOR",
        headcount: 0,
        busy: [{ date: "2026-03-04", startsAt: "13:00", endsAt: "14:30" }],
      },
      {
        id: "dddddddd-0000-0000-0000-000000000002",
        name: "CS-2A",
        kind: "GROUP",
        headcount: 30,
        busy: [{ date: "2026-03-05", startsAt: "09:00", endsAt: "10:30" }],
      },
    ],
  };
}

export function answeringBoth(slots: SuggestionsResponse, week = aCalendarWeek()) {
  return (to: RequestInfo | URL) => {
    const url = typeof to === "string" ? to : to instanceof URL ? to.href : to.url;
    const body = url.includes("/calendars") ? week : slots;
    return Promise.resolve(new Response(JSON.stringify(body), {
      status: 200, headers: { "Content-Type": "application/json" },
    }));
  };
}

export function anotherWeek(): CalendarsResponse {
  const week = aCalendarWeek();
  const moved = (date: string) => {
    const on = new Date(`${date}T00:00:00Z`);
    on.setUTCDate(on.getUTCDate() + 7);
    return on.toISOString().slice(0, 10);
  };
  return {
    ...week,
    days: week.days.map(moved),
    teachingHours: week.teachingHours.map((span) => ({ ...span, date: moved(span.date) })),
    calendars: week.calendars.map((calendar) => ({
      ...calendar,
      busy: calendar.busy.map((span) => ({ ...span, date: moved(span.date) })),
    })),
  };
}

export function answeringEachWeek(slots: SuggestionsResponse) {
  return (to: RequestInfo | URL) => {
    const url = typeof to === "string" ? to : to instanceof URL ? to.href : to.url;
    const body = url.includes("/calendars")
      ? (url.includes("from=2026-03-09") ? anotherWeek() : aCalendarWeek())
      : slots;
    return Promise.resolve(new Response(JSON.stringify(body), {
      status: 200, headers: { "Content-Type": "application/json" },
    }));
  };
}

export const THE_DEADLINE = "2026-03-01T10:00:10Z";

export function confirmedAt(undoDeadline = THE_DEADLINE) {
  return { makeupSessionId: "99999999-0000-0000-0000-000000000001", undoDeadline };
}

export function takenBy(refreshed: SuggestionsResponse, said: string, ...names: string[]) {
  return {
    message: "the slot you chose no longer stands",
    inTheWay: [{ kind: "ROOM", said, names, what: [] }],
    refreshed,
  };
}

export function answeringEverything(slots: SuggestionsResponse, answers: {
  confirm?: { status: number; body: unknown };
  withdraw?: { status: number };
  week?: CalendarsResponse;
} = {}) {
  const week = answers.week ?? aCalendarWeek();
  return (to: RequestInfo | URL) => {
    const url = typeof to === "string" ? to : to instanceof URL ? to.href : to.url;
    if (url.includes("/confirm")) {
      const answer = answers.confirm ?? { status: 200, body: confirmedAt() };
      return Promise.resolve(new Response(JSON.stringify(answer.body), {
        status: answer.status, headers: { "Content-Type": "application/json" },
      }));
    }
    if (url.includes("/withdraw")) {
      return Promise.resolve(new Response(null, { status: answers.withdraw?.status ?? 204 }));
    }
    const body = url.includes("/calendars") ? week : slots;
    return Promise.resolve(new Response(JSON.stringify(body), {
      status: 200, headers: { "Content-Type": "application/json" },
    }));
  };
}

export const THE_ROOM = "44444444-4444-4444-4444-444444444444";
export const ANOTHER_ROOM = "44444444-4444-4444-4444-444444444445";

export function aFreeRoom(roomId = THE_ROOM, code = "N-101"): RoomChoice {
  return { roomId, code, capacity: 40, free: true, tight: false, said: "40 seats" };
}

export function aTakenRoom(roomId = THE_ROOM, code = "N-101"): RoomChoice {
  return { roomId, code, capacity: 40, free: false, tight: false, said: "taken then" };
}

export function anHourWeighed(partly: Partial<Feasibility> = {}): Feasibility {
  return {
    date: "2026-03-04",
    startTime: "14:00",
    endTime: "15:30",
    zoneId: "Europe/Sofia",
    canBeTaken: true,
    said: "Nothing is in the way and everyone can attend.",
    inTheWay: [],
    attendance: { canAttend: 3, total: 3 },
    whoCannotAttend: [],
    rooms: [aFreeRoom()],
    ...partly,
  };
}

export function anHourOutOfReach(said: string): Feasibility {
  return {
    date: "2026-05-20",
    startTime: "14:00",
    endTime: null,
    zoneId: null,
    canBeTaken: false,
    said,
    inTheWay: [],
    attendance: null,
    whoCannotAttend: [],
    rooms: [],
  };
}

export function answeringAPick(slots: SuggestionsResponse, answers: {
  weighed?: Feasibility | ((url: string) => Feasibility);
  manual?: { status: number; body: unknown };
  confirm?: { status: number; body: unknown };
  week?: CalendarsResponse;
} = {}) {
  return (to: RequestInfo | URL) => {
    const url = typeof to === "string" ? to : to instanceof URL ? to.href : to.url;
    const asJson = (status: number, body: unknown) =>
      Promise.resolve(new Response(JSON.stringify(body), {
        status, headers: { "Content-Type": "application/json" },
      }));
    if (url.includes("/feasibility")) {
      const weighed = answers.weighed ?? anHourWeighed();
      return asJson(200, typeof weighed === "function" ? weighed(url) : weighed);
    }
    if (url.includes("/manual")) {
      const answer = answers.manual
        ?? { status: 200, body: { candidateId: TOOK_IT_BY_HAND } };
      return asJson(answer.status, answer.body);
    }
    if (url.includes("/confirm")) {
      const answer = answers.confirm ?? { status: 200, body: confirmedAt() };
      return asJson(answer.status, answer.body);
    }
    if (url.includes("/calendars")) {
      return asJson(200, answers.week ?? (url.includes("from=2026-03-09")
        ? anotherWeek()
        : aCalendarWeek()));
    }
    return asJson(200, slots);
  };
}

export const TOOK_IT_BY_HAND = "bbbbbbbb-0000-0000-0000-000000000001";
