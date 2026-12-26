import type { components } from "./schema";

type Schemas = components["schemas"];

type AlwaysSent<T> = T extends (infer Element)[] ? AlwaysSent<Element>[]
  : T extends object ? { [Key in keyof T]-?: AlwaysSent<T[Key]> }
  : T;

type Instead<T, Parts extends { [Key in keyof Parts]: Key extends keyof T ? unknown : never }> =
  Omit<T, keyof Parts> & Parts;

export type AttendanceSummary = AlwaysSent<Schemas["AttendanceSummary"]>;

export type WhoCannotAttend = AlwaysSent<Schemas["WhoCannotAttend"]>;

export type Half = AlwaysSent<Schemas["Half"]>;

export type SuggestedSlot = AlwaysSent<Schemas["SuggestedSlot"]>;

export type RankedSlot = AlwaysSent<Schemas["RankedSlot"]>;

export type Relaxed = AlwaysSent<Schemas["Relaxed"]>;

export type RelaxationKind = Relaxed["kind"];

export type BlockingDetail = AlwaysSent<Schemas["BlockingDetail"]>;

export type LimitingFactor = AlwaysSent<Schemas["LimitingFactor"]>;

export type WhatBlockedIt = AlwaysSent<Schemas["WhatBlockedIt"]>;

export type WhoWillHear = Instead<AlwaysSent<Schemas["WhoWillHear"]>, {
  yourMessage: string | null;
}>;

export type ConfirmedMakeup = AlwaysSent<Schemas["ConfirmedMakeup"]>;

export type StaleProposal = Instead<AlwaysSent<Schemas["StaleProposal"]>, {
  inTheWay: BlockingDetail[];
  refreshed: SuggestionsResponse;
}>;

export type SuggestionsResponse = Instead<AlwaysSent<Schemas["SuggestionsResponse"]>, {
  limitingFactor: LimitingFactor | null;
  whoWillHear: WhoWillHear;
}>;

export type Preset = SuggestedSlot["preset"];

export type Tier = SuggestedSlot["tier"];

export type Notified = Instead<AlwaysSent<Schemas["Notified"]>, {
  at: string | null;
}>;

export type Heard = Notified["heard"];

export type Change = Instead<AlwaysSent<Schemas["Change"]>, {
  reason: string | null;
  notified: Notified;
}>;

export type ChangeType = Change["type"];

export type WeekSession = Instead<AlwaysSent<Schemas["WeekSession"]>, {
  roomCode: string | null;
  change: Change | null;
}>;

export type SessionStatus = WeekSession["status"];

export type WeekDay = Instead<AlwaysSent<Schemas["WeekDay"]>, {
  sessions: WeekSession[];
}>;

export type WeekResponse = Instead<AlwaysSent<Schemas["WeekResponse"]>, {
  days: WeekDay[];
}>;

export type AffectedGroup = AlwaysSent<Schemas["AffectedGroup"]>;

export type AffectedStudents = Instead<AlwaysSent<Schemas["AffectedStudentsResponse"]>, {
  groups: AffectedGroup[];
}>;

export type AnnouncementMade = AlwaysSent<Schemas["AnnouncementResponse"]>;

export type AnnounceChange = Instead<Schemas["AnnounceChangeRequest"], {
  type: ChangeType;
  sessionId: string;
  requestMakeup: boolean;
  overrideShortNotice: boolean;
}>;

export type Span = AlwaysSent<Schemas["Span"]>;

export type CalendarKind = NonNullable<Schemas["Calendar"]["kind"]>;

export type Calendar = Instead<AlwaysSent<Schemas["Calendar"]>, {
  kind: CalendarKind;
  busy: Span[];
}>;

export type CalendarsResponse = Instead<AlwaysSent<Schemas["CalendarsResponse"]>, {
  teachingHours: Span[];
  calendars: Calendar[];
}>;

export type Unread = AlwaysSent<Schemas["Unread"]>;

export type FailedDelivery = AlwaysSent<Schemas["Failed"]>;

export type DeliveryReport = Instead<AlwaysSent<Schemas["DeliveryResponse"]>, {
  notifiedAt: string | null;
  lastRemindedAt: string | null;
  unread: Unread[];
  failed: FailedDelivery[];
}>;

export type Clash = AlwaysSent<Schemas["Clash"]>;

export type NewTime = Instead<AlwaysSent<Schemas["NewTime"]>, {
  roomCode: string | null;
}>;

export type InboxCard = Instead<AlwaysSent<Schemas["InboxCard"]>, {
  roomCode: string | null;
  reason: string | null;
  instructorMessage: string | null;
  readAt: string | null;
  acknowledgedAt: string | null;
  movedTo: NewTime | null;
  clashesWith: Clash | null;
}>;

export type NoticeKind = InboxCard["kind"];

export type InboxResponse = Instead<AlwaysSent<Schemas["InboxResponse"]>, {
  items: InboxCard[];
}>;

export type MadeUpFor = AlwaysSent<Schemas["MadeUpFor"]>;

export type StudentHour = Instead<AlwaysSent<Schemas["StudentHour"]>, {
  roomCode: string | null;
  said: string | null;
  reason: string | null;
  movedTo: NewTime | null;
  madeUpFor: MadeUpFor | null;
  noticeId: string | null;
  clashesWith: Clash | null;
}>;

export type StudentDay = Instead<AlwaysSent<Schemas["StudentDay"]>, {
  hours: StudentHour[];
}>;

export type StudentWeekResponse = Instead<AlwaysSent<Schemas["StudentWeekResponse"]>, {
  days: StudentDay[];
}>;

export type RoomChoice = AlwaysSent<Schemas["RoomChoice"]>;

export type Feasibility = Instead<AlwaysSent<Schemas["FeasibilityResponse"]>, {
  endTime: string | null;
  zoneId: string | null;
  attendance: AttendanceSummary | null;
  inTheWay: BlockingDetail[];
  whoCannotAttend: WhoCannotAttend[];
  rooms: RoomChoice[];
}>;

export type TookItByHand = AlwaysSent<Schemas["TookItByHand"]>;
