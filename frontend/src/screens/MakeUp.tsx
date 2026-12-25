import { useParams } from "react-router";
import { useChosen, PRESETS } from "../api/chosen";
import {
  howManyCanCome, useSuggestions, whenItRuns, whoIsKeptAway, whyThisSlot,
} from "../api/suggestions";

export default function MakeUp() {
  const { announcementId = "" } = useParams();
  const { candidateId, preset, choose, choosePreset } = useChosen();
  const suggestions = useSuggestions(announcementId, preset);

  return (
    <main className="flex flex-col gap-6 p-8">
      <h1 className="text-2xl font-semibold">Make-up slots</h1>

      <div className="flex gap-2" role="group" aria-label="Ranking">
        {PRESETS.map((each) => (
          <button
            key={each}
            type="button"
            aria-pressed={each === preset}
            className="rounded border border-slate-300 px-3 py-1 text-sm aria-pressed:bg-slate-900 aria-pressed:text-white"
            onClick={() => { choosePreset(each); }}
          >
            {each.toLowerCase().replaceAll("_", " ")}
          </button>
        ))}
      </div>

      {suggestions.isPending && <p className="text-sm text-slate-600">Looking…</p>}
      {suggestions.isError && <p className="text-sm text-red-700">Could not ask the server.</p>}

      <ul className="flex flex-col gap-3">
        {(suggestions.data?.shown ?? []).map((slot) => (
          <li key={slot.candidateId}>
            <button
              type="button"
              aria-current={slot.candidateId === candidateId ? "true" : undefined}
              className="w-full rounded border border-slate-300 p-4 text-left aria-current:border-slate-900 aria-current:ring-2"
              onClick={() => { choose(slot.candidateId); }}
            >
              <span className="block font-medium">{slot.halves.map(whenItRuns).join(" + ")}</span>
              <span className="block text-sm text-slate-600">{howManyCanCome(slot)}</span>
              <span className="block text-sm text-slate-600">{whyThisSlot(slot).join(" · ")}</span>
              {whoIsKeptAway(slot).length > 0 && (
                <span className="block text-sm text-slate-500">
                  Cannot attend: {whoIsKeptAway(slot).join("; ")}
                </span>
              )}
            </button>
          </li>
        ))}
      </ul>
    </main>
  );
}
