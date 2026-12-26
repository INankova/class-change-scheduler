import { useQuery } from "@tanstack/react-query";
import type { UseQueryResult } from "@tanstack/react-query";
import { request, useWhoIsAsking } from "../access/access";
import { cacheKeys } from "./keys";
import type { AffectedStudents, WeekSession } from "./contract";

export function useSession(sessionId: string): UseQueryResult<WeekSession> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.session(sessionId),
    queryFn: () => request<WeekSession>(who, `/api/sessions/${sessionId}`),
  });
}

export function useAffected(sessionId: string): UseQueryResult<AffectedStudents> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.affected(sessionId),
    queryFn: () => request<AffectedStudents>(who, `/api/sessions/${sessionId}/affected-students`),
  });
}

export function useAwaitingMakeup(instructorId: string): UseQueryResult<WeekSession[]> {
  const who = useWhoIsAsking();
  return useQuery({
    queryKey: cacheKeys.awaitingMakeup(instructorId),
    queryFn: () => request<WeekSession[]>(who, "/api/instructors/me/awaiting-makeup"),
  });
}

export function whoItReaches(affected: AffectedStudents): string {
  const groups = affected.groups.map((group) => group.code).join(", ");
  const students = affected.distinctCount === 1
    ? "1 student"
    : `${String(affected.distinctCount)} students`;
  if (affected.groups.length === 0) {
    return "This affects nobody: the class has no students.";
  }
  if (affected.groups.length === 1) {
    return `This affects ${students} in ${groups}.`;
  }
  return `This affects ${students} across ${String(affected.groups.length)} groups: ${groups}.`;
}

export function whatGoesOut(affected: AffectedStudents): string {
  if (affected.groups.length === 0) {
    return "";
  }
  const notices = affected.notifications === 1
    ? "1 notification"
    : `${String(affected.notifications)} notifications`;
  return `Announcing it sends ${notices}, counting your own copy.`;
}
