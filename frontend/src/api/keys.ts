import type { Preset } from "./contract";

export const cacheKeys = {
  week: (instructorId: string, from: string) =>
    ["week", instructorId, from] as const,

  suggestions: (announcementId: string, preset: Preset) =>
    ["announcement", announcementId, "suggestions", preset] as const,

  delivery: (announcementId: string) =>
    ["announcement", announcementId, "delivery"] as const,

  inbox: (studentId: string, page: number) =>
    ["inbox", studentId, page] as const,
};
