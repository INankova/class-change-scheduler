import type { components } from "./schema";

type Schemas = components["schemas"];

type AlwaysSent<T> = T extends (infer Element)[] ? AlwaysSent<Element>[]
  : T extends object ? { [Key in keyof T]-?: AlwaysSent<T[Key]> }
  : T;

export type AttendanceSummary = AlwaysSent<Schemas["AttendanceSummary"]>;

export type WhoCannotAttend = AlwaysSent<Schemas["WhoCannotAttend"]>;

export type Half = AlwaysSent<Schemas["Half"]>;

export type SuggestedSlot = AlwaysSent<Schemas["SuggestedSlot"]>;

export type RankedSlot = AlwaysSent<Schemas["RankedSlot"]>;

export type SuggestionsResponse = AlwaysSent<Schemas["SuggestionsResponse"]>;

export type Preset = SuggestedSlot["preset"];

export type Tier = SuggestedSlot["tier"];
