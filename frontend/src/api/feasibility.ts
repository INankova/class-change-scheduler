import { useEffect, useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import type { UseMutationResult, UseQueryResult } from "@tanstack/react-query";
import { request, ServerRefused, useWhoIsAsking } from "../access/access";
import { asTime, minutesInto } from "./calendars";
import type { Envelope } from "./calendars";
import { cacheKeys } from "./keys";
import { shortDate } from "./week";
import type { Feasibility, Half, RoomChoice, TookItByHand } from "./contract";

export const SETTLE_MS = 200;

const EVERY_MINUTES = 30;

export type Pick = {
  readonly date: string;
  readonly startTime: string;
};

export type Taking = Pick & { readonly roomId: string };

export function useSettled<T>(value: T, after = SETTLE_MS): T {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const waiting = setTimeout(() => { setSettled(value); }, after);
    return () => { clearTimeout(waiting); };
  }, [value, after]);
  return settled;
}

export function useFeasibility(announcementId: string, pick: Pick | null,
                               roomId: string | null): UseQueryResult<Feasibility> {
  const who = useWhoIsAsking();
  const settled = useSettled(pick);
  const asking = settled === null ? "" : askingAbout(announcementId, settled, roomId);
  return useQuery({
    queryKey: cacheKeys.feasibility(announcementId, settled?.date ?? "",
      settled?.startTime ?? "", roomId ?? ""),
    queryFn: ({ signal }) => request<Feasibility>(who, asking, { signal }),
    enabled: asking !== "",
  });
}

function askingAbout(announcementId: string, pick: Pick, roomId: string | null): string {
  const inARoom = roomId === null ? "" : `&roomId=${roomId}`;
  return `/api/announcements/${announcementId}/feasibility`
    + `?date=${pick.date}&startTime=${encodeURIComponent(pick.startTime)}${inARoom}`;
}

export function useTakeByHand(announcementId: string):
UseMutationResult<TookItByHand, Error, Taking> {
  const who = useWhoIsAsking();
  return useMutation({
    mutationFn: (taking: Taking) => request<TookItByHand>(who,
      `/api/announcements/${announcementId}/makeup-suggestions/manual`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(taking),
      }),
  });
}

export function whyItWasRefused(refused: unknown): string | null {
  if (!(refused instanceof ServerRefused) || refused.status !== 409) {
    return null;
  }
  let body: { message?: string };
  try {
    body = JSON.parse(refused.body) as { message?: string };
  } catch {
    return null;
  }
  return body.message ?? null;
}

export function everyHalfHour(envelope: Envelope): string[] {
  const starts: string[] = [];
  const first = Math.ceil(envelope.opensAt / EVERY_MINUTES) * EVERY_MINUTES;
  for (let at = first; at + EVERY_MINUTES <= envelope.closesAt; at += EVERY_MINUTES) {
    starts.push(asTime(at));
  }
  return starts;
}

export function untilTheNext(startsAt: string): string {
  return asTime(minutesInto(startsAt) + EVERY_MINUTES);
}

export function spokenPick(date: string, startsAt: string): string {
  return `${shortDate(date)}, ${startsAt}`;
}

export function isPicked(pick: Pick | null, date: string, startsAt: string): boolean {
  return pick !== null && pick.date === date && pick.startTime === startsAt;
}

export function theHourPicked(answer: Feasibility, room: RoomChoice | null): Half[] {
  if (answer.endTime === null) {
    return [];
  }
  return [{
    date: answer.date,
    startsAt: answer.startTime,
    endsAt: answer.endTime,
    roomId: room?.roomId ?? "",
    roomCode: room?.code ?? "",
  }];
}

export function roomsToPickFrom(answer: Feasibility): RoomChoice[] {
  return answer.rooms.slice()
    .sort((left, right) => Number(right.free) - Number(left.free)
      || left.code.localeCompare(right.code));
}

export function theRoomItWouldBe(answer: Feasibility, roomId: string | null): RoomChoice | null {
  return answer.rooms.find((room) => room.roomId === roomId) ?? null;
}

export function theFirstFreeRoom(answer: Feasibility): RoomChoice | null {
  return roomsToPickFrom(answer).find((room) => room.free) ?? null;
}

export function theRoomToUse(answer: Feasibility, chosen: string | null): RoomChoice | null {
  const asked = theRoomItWouldBe(answer, chosen);
  return asked?.free === true ? asked : theFirstFreeRoom(answer);
}

export function canBeTaken(answer: Feasibility, roomId: string | null): boolean {
  return answer.canBeTaken && roomId !== null;
}

export function whoItKeepsAway(answer: Feasibility): string[] {
  return answer.whoCannotAttend.map((student) =>
    `${student.name} · ${student.clashesWith.join(", ")}`);
}

export function whatItCosts(answer: Feasibility): string[] {
  return answer.inTheWay
    .filter((detail) => detail.names.length > 0)
    .map((detail) => `${detail.said}: ${detail.names.join(", ")}`);
}
