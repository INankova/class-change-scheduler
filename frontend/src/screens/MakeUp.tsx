import { useEffect, useRef, useState } from "react";
import { useParams } from "react-router";
import { useCalendars, weekAround } from "../api/calendars";
import { PRESETS, useChosen } from "../api/chosen";
import {
  asAFraction, theRestOfTheRanking, theWholeBreakdown, useSuggestions, whatBlockedIt,
  whenTheSlotRuns,
} from "../api/suggestions";
import SlotCard from "./SlotCard";
import WeekOverlay from "./WeekOverlay";

export default function MakeUp() {
  const { announcementId = "" } = useParams();
  const { candidateId, preset, choose, choosePreset } = useChosen();
  const suggestions = useSuggestions(announcementId, preset);
  const [focused, setFocused] = useState(0);
  const [pointedAt, setPointedAt] = useState<string | null>(null);
  const [hidden, setHidden] = useState<ReadonlySet<string>>(new Set());
  const [showingTheRest, setShowingTheRest] = useState(false);
  const list = useRef<HTMLUListElement>(null);

  const shown = suggestions.data?.shown ?? [];
  const chosen = shown.find((slot) => slot.candidateId === candidateId) ?? null;
  const settling = suggestions.isPlaceholderData || suggestions.isFetching;
  const ghost = shown.find((slot) => slot.candidateId === pointedAt) ?? chosen;
  const around = weekAround(ghost?.halves[0]?.date ?? shown[0]?.halves[0]?.date ?? "");
  const calendars = useCalendars(announcementId, around.from, around.to);

  useEffect(() => {
    if (focused >= shown.length && shown.length > 0) {
      setFocused(shown.length - 1);
    }
  }, [focused, shown.length]);

  function moveTo(next: number) {
    const landing = Math.max(0, Math.min(next, shown.length - 1));
    setFocused(landing);
    list.current?.querySelectorAll<HTMLLIElement>("[role=option]")[landing]?.focus();
  }

  function walk(event: React.KeyboardEvent<HTMLUListElement>) {
    const keys: Record<string, number> = {
      ArrowDown: focused + 1, ArrowUp: focused - 1, Home: 0, End: shown.length - 1,
    };
    const landing = keys[event.key];
    if (landing !== undefined) {
      event.preventDefault();
      moveTo(landing);
      return;
    }
    if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      const here = shown[focused];
      if (here !== undefined) {
        choose(here.candidateId);
      }
    }
  }

  return (
    <main className="mx-auto flex max-w-5xl flex-col gap-6 p-6">
      <h1 className="text-2xl font-semibold">Make-up slots</h1>

      <div className="flex flex-wrap gap-2" role="group" aria-label="Ranking">
        {PRESETS.map((each) => (
          <button
            key={each}
            type="button"
            aria-pressed={each === preset}
            className="rounded-full border border-slate-300 px-3 py-1 text-sm
              aria-pressed:border-slate-900 aria-pressed:bg-slate-900 aria-pressed:text-white"
            onClick={() => { choosePreset(each); }}
          >
            {each.toLowerCase().replaceAll("_", " ")}
          </button>
        ))}
      </div>

      {suggestions.isPending && <p className="text-sm text-slate-600">Looking…</p>}
      {suggestions.isError && (
        <p role="alert" className="text-sm text-rose-700">Could not ask the server.</p>
      )}

      {calendars.data !== undefined && (
        <WeekOverlay
          answer={calendars.data}
          showing={new Set(calendars.data.calendars
            .map((calendar) => calendar.id)
            .filter((id) => !hidden.has(id)))}
          onToggle={(calendarId) => {
            setHidden((was) => {
              const next = new Set(was);
              if (next.has(calendarId)) {
                next.delete(calendarId);
              } else {
                next.add(calendarId);
              }
              return next;
            });
          }}
          ghost={ghost}
        />
      )}

      <div className="grid gap-6 md:grid-cols-[2fr_1fr]">
        <div>
          <ul
            ref={list}
            role="listbox"
            aria-label="Suggested slots"
            aria-busy={settling}
            onKeyDown={walk}
            className={`flex flex-col gap-3 transition-opacity duration-200
              ${settling ? "opacity-60" : "opacity-100"}`}
          >
            {shown.map((slot, place) => (
              <SlotCard
                key={slot.candidateId}
                id={`slot-${slot.candidateId}`}
                slot={slot}
                place={place + 1}
                chosen={slot.candidateId === candidateId}
                tabIndex={place === focused ? 0 : -1}
                onFocus={() => { setFocused(place); }}
                onPoint={(pointing) => {
                  setPointedAt(pointing ? slot.candidateId : null);
                }}
                onChoose={() => { choose(slot.candidateId); }}
              />
            ))}
          </ul>

          {suggestions.data !== undefined && shown.length === 0 && (
            <p className="text-sm text-slate-600">Nothing fits yet.</p>
          )}

          <button
            type="button"
            aria-expanded={showingTheRest}
            onClick={() => { setShowingTheRest(!showingTheRest); }}
            className="mt-4 rounded-md border border-slate-900 px-4 py-2 text-sm font-medium"
          >
            None of these work?
          </button>

          {showingTheRest && suggestions.data !== undefined && (
            <section aria-label="What else there is" className="mt-3 text-sm">
              {suggestions.data.relaxationsApplied.length > 0 && (
                <p className="text-slate-600">
                  To get this far the search {suggestions.data.relaxationsApplied
                    .map((relaxed) => relaxed.said).join(", and ")}.
                </p>
              )}
              {suggestions.data.limitingFactor !== null && (
                <p className="mt-2 text-slate-800">{suggestions.data.limitingFactor.said}</p>
              )}
              {suggestions.data.nearMisses.length > 0 && (
                <ul className="mt-2 list-disc pl-5 text-slate-600">
                  {suggestions.data.nearMisses.map((miss) => (
                    <li key={`${miss.date}-${miss.startsAt}`}>{whatBlockedIt(miss)}</li>
                  ))}
                </ul>
              )}
              {theRestOfTheRanking(suggestions.data).length > 0 && (
                <>
                  <p className="mt-3 font-medium">
                    The rest of the ranking
                  </p>
                  <ul className="mt-1 flex flex-col gap-1 text-slate-600">
                    {theRestOfTheRanking(suggestions.data).map((row) => (
                      <li key={row.candidateId} className="tabular-nums">
                        {whenTheSlotRuns(row)} · {asAFraction(row)}
                      </li>
                    ))}
                  </ul>
                </>
              )}
            </section>
          )}
        </div>

        <aside aria-label="Who cannot attend" className="text-sm">
          <h2 className="font-medium">Who can&rsquo;t attend</h2>
          {chosen === null && (
            <p className="mt-1 text-slate-600">Choose a slot to see who it keeps away.</p>
          )}
          {chosen !== null && chosen.whoCannotAttend.length === 0 && (
            <p className="mt-1 text-slate-600">Everyone can attend this one.</p>
          )}
          {chosen !== null && chosen.whoCannotAttend.length > 0 && (
            <ul className="mt-1 flex flex-col gap-1">
              {chosen.whoCannotAttend.map((student) => (
                <li key={student.studentId} className="flex justify-between gap-3">
                  <span>{student.name}</span>
                  <span className="text-slate-600">{student.clashesWith.join(", ")}</span>
                </li>
              ))}
            </ul>
          )}

          {chosen !== null && (
            <details className="mt-4">
              <summary className="cursor-pointer font-medium">Why this ranking</summary>
              <table className="mt-2 w-full">
                <tbody>
                  {theWholeBreakdown(chosen).map(([criterion, weighted]) => (
                    <tr key={criterion}>
                      <th scope="row" className="py-0.5 text-left font-normal">{criterion}</th>
                      <td className="py-0.5 text-right tabular-nums">{weighted.toFixed(2)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <p className="mt-2 text-slate-600">
                Total {chosen.total.toFixed(2)} · policy version {chosen.policyVersion}
              </p>
            </details>
          )}
        </aside>
      </div>
    </main>
  );
}
