import type { Clash, InboxCard, InboxResponse, NewTime } from "../api/contract";

export const CANCELLED: InboxCard = {
  id: "66666666-0000-0000-0000-000000000001",
  kind: "CANCELLATION",
  said: "This class is cancelled",
  courseCode: "DB101",
  courseTitle: "Databases",
  localDate: "2026-04-14",
  localStartTime: "10:00",
  localEndTime: "11:30",
  zoneId: "Europe/Sofia",
  roomCode: "N-101",
  reason: "Illness",
  instructorMessage: "Sorry about this",
  arrivedOn: "2026-04-11",
  createdAt: "2026-04-11T08:00:00Z",
  readAt: null,
  acknowledgedAt: null,
  movedTo: null,
  struckThrough: true,
  calendar: true,
  clashesWith: null,
};

export const LANDS_ON: NewTime = {
  localDate: "2026-04-16",
  localStartTime: "14:00",
  localEndTime: "15:30",
  roomCode: "A-110",
};

export const ALREADY_BUSY: Clash = {
  courseCode: "MATH201",
  said: "You already have MATH201 then",
};

export function aNotice(more: Partial<InboxCard> = {}): InboxCard {
  return { ...CANCELLED, ...more };
}

export function aMove(more: Partial<InboxCard> = {}): InboxCard {
  return aNotice({
    id: "66666666-0000-0000-0000-000000000002",
    kind: "RESCHEDULE",
    said: "This class has moved",
    movedTo: LANDS_ON,
    ...more,
  });
}

export function anInbox(items: InboxCard[]): InboxResponse {
  return {
    items,
    page: 0,
    size: 20,
    total: items.length,
    unread: items.filter((notice) => notice.readAt === null).length,
  };
}

export const A_TICKET = "a-ticket-the-server-handed-out";

export function answering(inbox: InboxResponse) {
  return (to: RequestInfo | URL, init?: RequestInit) => {
    const path = typeof to === "string" ? to : to instanceof URL ? to.href : to.url;
    if (path.endsWith("/stream-ticket")) {
      return Promise.resolve(new Response(
        JSON.stringify({ ticket: A_TICKET, secondsValid: 30 }),
        { status: 200, headers: { "Content-Type": "application/json" } }));
    }
    if (init?.method === "POST") {
      const changed = path.endsWith("/read")
        ? { ...inbox.items[0], readAt: "2026-04-11T09:00:00Z" }
        : { ...inbox.items[0], acknowledgedAt: "2026-04-11T09:00:00Z" };
      return Promise.resolve(new Response(JSON.stringify(changed), {
        status: 200, headers: { "Content-Type": "application/json" },
      }));
    }
    if (path.endsWith("/calendar")) {
      return Promise.resolve(new Response("BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n", {
        status: 200, headers: { "Content-Type": "text/calendar" },
      }));
    }
    return Promise.resolve(new Response(JSON.stringify(inbox), {
      status: 200, headers: { "Content-Type": "application/json" },
    }));
  };
}
