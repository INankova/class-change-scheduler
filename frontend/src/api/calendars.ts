import { useQuery } from "@tanstack/react-query";
import type { UseQueryResult } from "@tanstack/react-query";
import { request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import type { Calendar, CalendarsResponse, Half, Span } from "./contract";

export function useCalendars(announcementId: string, from: string,
                             to: string): UseQueryResult<CalendarsResponse> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.calendars(announcementId, from),
    queryFn: () => request<CalendarsResponse>(who,
      `/api/announcements/${announcementId}/calendars?from=${from}&to=${to}`),
    enabled: from !== "",
    placeholderData: (kept) => kept,
  });
}

export function minutesInto(time: string): number {
  const [hours = "0", minutes = "0"] = time.split(":");
  return Number(hours) * 60 + Number(minutes);
}

export interface Envelope {
  opensAt: number;
  closesAt: number;
}

export function envelopeOf(teachingHours: Span[]): Envelope {
  if (teachingHours.length === 0) {
    return { opensAt: minutesInto("08:00"), closesAt: minutesInto("20:00") };
  }
  return {
    opensAt: Math.min(...teachingHours.map((span) => minutesInto(span.startsAt))),
    closesAt: Math.max(...teachingHours.map((span) => minutesInto(span.endsAt))),
  };
}

export function placeOf(span: Span, envelope: Envelope): { top: string; height: string } {
  const across = envelope.closesAt - envelope.opensAt;
  const from = minutesInto(span.startsAt) - envelope.opensAt;
  const until = minutesInto(span.endsAt) - envelope.opensAt;
  return {
    top: `${String((from / across) * 100)}%`,
    height: `${String(((until - from) / across) * 100)}%`,
  };
}

export function spansOn(spans: Span[], date: string): Span[] {
  return spans.filter((span) => span.date === date);
}

export function spokenBusy(calendar: Calendar, span: Span): string {
  return `${calendar.name} busy ${span.startsAt}–${span.endsAt}`;
}

export function spokenGhost(half: Half): string {
  const when = `this slot ${half.startsAt}–${half.endsAt}`;
  return half.roomCode === "" ? when : `${when} in ${half.roomCode}`;
}

export function hoursDownTheSide(envelope: Envelope): string[] {
  const marks: string[] = [];
  const firstHour = Math.ceil(envelope.opensAt / 60);
  for (let hour = firstHour; hour * 60 <= envelope.closesAt; hour++) {
    marks.push(`${String(hour).padStart(2, "0")}:00`);
  }
  return marks;
}

export function closedOn(teachingHours: Span[], date: string,
                         envelope: Envelope): Span[] {
  const open = spansOn(teachingHours, date)
    .slice()
    .sort((left, right) => minutesInto(left.startsAt) - minutesInto(right.startsAt));
  const closed: Span[] = [];
  let edge = envelope.opensAt;
  for (const span of open) {
    const opens = minutesInto(span.startsAt);
    if (opens > edge) {
      closed.push({ date, startsAt: asTime(edge), endsAt: span.startsAt });
    }
    edge = Math.max(edge, minutesInto(span.endsAt));
  }
  if (edge < envelope.closesAt) {
    closed.push({ date, startsAt: asTime(edge), endsAt: asTime(envelope.closesAt) });
  }
  return closed;
}

export function asTime(minutes: number): string {
  const hours = Math.floor(minutes / 60);
  return `${String(hours).padStart(2, "0")}:${String(minutes % 60).padStart(2, "0")}`;
}

export function weekAround(date: string): { from: string; to: string } {
  if (date === "") {
    return { from: "", to: "" };
  }
  const monday = new Date(`${date}T00:00:00Z`);
  monday.setUTCDate(monday.getUTCDate() - ((monday.getUTCDay() + 6) % 7));
  const sunday = new Date(monday);
  sunday.setUTCDate(sunday.getUTCDate() + 6);
  return {
    from: monday.toISOString().slice(0, 10),
    to: sunday.toISOString().slice(0, 10),
  };
}
