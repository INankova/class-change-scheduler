import type { SuggestedSlot } from "../api/contract";
import {
  asAFraction, howFullTheBarIs, howManyCanCome, spokenSlot, whenTheSlotRuns, whyThisSlot,
} from "../api/suggestions";

export default function SlotCard({ slot, place, chosen, gone, onChoose, onFocus, onPoint,
                                   tabIndex, id }: {
  slot: SuggestedSlot;
  place: number;
  chosen: boolean;
  gone: boolean;
  onChoose: () => void;
  onFocus: () => void;
  onPoint: (pointing: boolean) => void;
  tabIndex: number;
  id: string;
}) {
  const full = howFullTheBarIs(slot);
  const clashing = slot.whoCannotAttend.length;

  return (
    <li
      id={id}
      role="option"
      aria-selected={chosen}
      aria-disabled={gone}
      tabIndex={tabIndex}
      onClick={() => { if (!gone) { onChoose(); } }}
      onFocus={() => { onFocus(); onPoint(true); }}
      onBlur={() => { onPoint(false); }}
      onMouseEnter={() => { onPoint(true); }}
      onMouseLeave={() => { onPoint(false); }}
      className={`rounded-lg border p-4 transition-colors ${gone
        ? "cursor-not-allowed border-slate-200 bg-slate-50 opacity-50"
        : chosen
          ? "cursor-pointer border-slate-900 bg-white ring-2 ring-slate-900"
          : "cursor-pointer border-slate-300 bg-white hover:border-slate-500"}`}
    >
      <p className="flex items-baseline gap-2">
        <span aria-hidden="true" className="text-sm text-slate-500 tabular-nums">
          {place}
        </span>
        <span aria-hidden="true" className="font-medium">{whenTheSlotRuns(slot)}</span>
        <span className="sr-only">{spokenSlot(slot)}</span>
        {gone && (
          <span className="rounded bg-slate-200 px-1.5 py-0.5 text-xs text-slate-700">
            taken
          </span>
        )}
        {slot.tier === "COMPROMISE" && (
          <span className="rounded bg-amber-100 px-1.5 py-0.5 text-xs text-amber-900">
            compromise
          </span>
        )}
      </p>

      <p className="mt-2 flex items-center gap-2">
        <span aria-hidden="true"
              className="h-2 w-40 overflow-hidden rounded-full bg-slate-200">
          <span className="block h-full bg-slate-700" style={{ width: `${String(full)}%` }} />
        </span>
        <span className="text-sm tabular-nums">{asAFraction(slot)}</span>
        <span className="sr-only">{howManyCanCome(slot)}</span>
      </p>

      <p className="mt-2 text-sm text-slate-600">{whyThisSlot(slot).join(" · ")}</p>

      {clashing > 0 && (
        <p className="mt-1 text-sm text-slate-500">
          {clashing === 1 ? "1 student has a clash" : `${String(clashing)} students have a clash`}
        </p>
      )}
    </li>
  );
}
