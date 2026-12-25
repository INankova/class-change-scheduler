import { useCallback, useMemo } from "react";
import { useSearchParams } from "react-router";
import type { Preset } from "./contract";

export const PRESETS = [
  "BALANCED",
  "SOONEST_POSSIBLE",
  "BEST_ATTENDANCE",
  "FEWEST_EXTRA_TRIPS",
] as const satisfies readonly Preset[];

export const everyPresetIsListed: [Exclude<Preset, (typeof PRESETS)[number]>] extends [never]
  ? true : never = true;

export type Chosen = {
  readonly candidateId: string | null;
  readonly preset: Preset;
  readonly choose: (candidateId: string) => void;
  readonly choosePreset: (preset: Preset) => void;
};

function presetIn(search: URLSearchParams): Preset {
  const asked = search.get("preset");
  return PRESETS.find((known) => known === asked) ?? "BALANCED";
}

export function useChosen(): Chosen {
  const [search, setSearch] = useSearchParams();

  const choose = useCallback((candidateId: string) => {
    const next = new URLSearchParams(search);
    next.set("candidate", candidateId);
    setSearch(next);
  }, [search, setSearch]);

  const choosePreset = useCallback((preset: Preset) => {
    const next = new URLSearchParams(search);
    next.set("preset", preset);
    next.delete("candidate");
    setSearch(next);
  }, [search, setSearch]);

  return useMemo(() => ({
    candidateId: search.get("candidate"),
    preset: presetIn(search),
    choose,
    choosePreset,
  }), [search, choose, choosePreset]);
}
