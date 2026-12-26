import type { Preset } from "./contract";

export const cacheKeys = {
  week: (instructorId: string, from: string) =>
    ["week", instructorId, from] as const,

  suggestions: (announcementId: string, preset: Preset) =>
    ["announcement", announcementId, "suggestions", preset] as const,

  delivery: (announcementId: string) =>
    ["announcement", announcementId, "delivery"] as const,

  session: (sessionId: string) =>
    ["session", sessionId] as const,

  affected: (sessionId: string) =>
    ["session", sessionId, "affected"] as const,

  calendars: (announcementId: string, from: string) =>
    ["announcement", announcementId, "calendars", from] as const,

  awaitingMakeup: (instructorId: string) =>
    ["awaiting-makeup", instructorId] as const,

  inbox: (studentId: string, page: number) =>
    ["inbox", studentId, page] as const,

  schedule: (studentId: string, from: string) =>
    ["schedule", studentId, from] as const,

  feasibility: (announcementId: string, date: string, startTime: string, roomId: string) =>
    ["announcement", announcementId, "feasibility", date, startTime, roomId] as const,
};
