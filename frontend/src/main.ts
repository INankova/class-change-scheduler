import { howManyCanCome, whenItRuns, whoIsKeptAway, whyThisSlot } from "./api/suggestions";
import type { SuggestedSlot } from "./api/contract";

export function describe(slot: SuggestedSlot): string[] {
  return [
    ...slot.halves.map(whenItRuns),
    howManyCanCome(slot),
    ...whyThisSlot(slot),
    ...whoIsKeptAway(slot),
  ];
}

const root = document.getElementById("root");
if (root) {
  root.textContent = "Class Change Scheduler";
}
