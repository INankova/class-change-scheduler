import type { DeliveryReport, FailedDelivery, Unread } from "../api/contract";

export const MIRA: Unread = {
  studentId: "55555555-0000-0000-0000-000000000001",
  name: "Mira Petrova",
  email: "mira.petrova@uni.edu",
};

export const IVAN: Unread = {
  studentId: "55555555-0000-0000-0000-000000000002",
  name: "Ivan Kolev",
  email: "ivan.kolev@uni.edu",
};

export const DANA: Unread = {
  studentId: "55555555-0000-0000-0000-000000000003",
  name: "Dana Ilieva",
  email: "dana.ilieva@uni.edu",
};

export function couldNotBeEmailed(who: Unread, reason: string): FailedDelivery {
  return { ...who, reason };
}

export function aReport(more: Partial<DeliveryReport> = {}): DeliveryReport {
  return {
    notifiedAt: "2026-04-10T09:00:00Z",
    heard: "NOBODY_YET",
    said: "None of the 3 have opened it yet",
    notified: 3,
    read: 0,
    acknowledged: 0,
    unread: [MIRA, IVAN, DANA],
    failed: [],
    lastRemindedAt: null,
    canRemind: true,
    reminders: "No reminder has gone out yet."
      + " The automatic one goes a day before the class.",
    ...more,
  };
}

export function answering(report: DeliveryReport) {
  return () => Promise.resolve(new Response(JSON.stringify(report), {
    status: 200, headers: { "Content-Type": "application/json" },
  }));
}

export function answeringAndRefusingToRemind(report: DeliveryReport, said: string) {
  return (_asked: unknown, how?: RequestInit) => Promise.resolve(how?.method === "POST"
    ? new Response(JSON.stringify({ message: said }), { status: 429 })
    : new Response(JSON.stringify(report), {
      status: 200, headers: { "Content-Type": "application/json" },
    }));
}
