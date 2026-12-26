import { useQueryClient } from "@tanstack/react-query";
import { useCallback, useEffect, useRef, useState } from "react";
import { useParams } from "react-router";
import { useCalendars, weekAround } from "../api/calendars";
import { PRESETS, useChosen } from "../api/chosen";
import { aboutToSend, useConfirm, useUndo, whyItWasTaken } from "../api/confirm";
import type { ConfirmedMakeup } from "../api/contract";
import {
  theHourPicked, theRoomToUse, useFeasibility, useTakeByHand, whyItWasRefused,
} from "../api/feasibility";
import type { Pick } from "../api/feasibility";
import {
  asAFraction, howManyCanCome, spokenSlot, theRestOfTheRanking, theWholeBreakdown, useSuggestions,
  whatBlockedIt, whatWasTried, whenTheSlotRuns,
} from "../api/suggestions";
import { weekSpoken } from "../api/schedule";
import { mondayOf, weekAfter } from "../api/week";
import ConfirmBar from "./ConfirmBar";
import PickedHour from "./PickedHour";
import NothingFits from "./NothingFits";
import SlotCard from "./SlotCard";
import UndoToast from "./UndoToast";
import WeekOverlay from "./WeekOverlay";
import WhenItFails from "./WhenItFails";

export default function MakeUp() {
  const { announcementId = "" } = useParams();
  const { candidateId, preset, choose, choosePreset } = useChosen();
  const suggestions = useSuggestions(announcementId, preset);
  const [focused, setFocused] = useState(0);
  const [pointedAt, setPointedAt] = useState<string | null>(null);
  const [hidden, setHidden] = useState<ReadonlySet<string>>(new Set());
  const [showingTheRest, setShowingTheRest] = useState(false);
  const [sent, setSent] = useState<ConfirmedMakeup | null>(null);
  const [taken, setTaken] = useState<string | null>(null);
  const [lost, setLost] = useState<ReadonlySet<string>>(new Set());
  const [picking, setPicking] = useState(false);
  const [pick, setPick] = useState<Pick | null>(null);
  const [chosenRoom, setChosenRoom] = useState<string | null>(null);
  const [refused, setRefused] = useState<string | null>(null);
  const [stepped, setStepped] = useState<string | null>(null);
  const list = useRef<HTMLUListElement>(null);
  const cache = useQueryClient();
  const confirming = useConfirm(announcementId, preset);
  const undoing = useUndo(announcementId);
  const taking = useTakeByHand(announcementId);
  const weighed = useFeasibility(announcementId, picking ? pick : null, chosenRoom);

  const shown = suggestions.data?.shown ?? [];
  const chosen = shown.find((slot) => slot.candidateId === candidateId) ?? null;
  const settling = suggestions.isPlaceholderData || suggestions.isFetching;
  const stillOnOffer = chosen !== null && !lost.has(chosen.candidateId) ? chosen : null;
  const ghostSlot = shown.find((slot) => slot.candidateId === pointedAt) ?? chosen;
  const answer = weighed.data;
  const room = answer === undefined ? null : theRoomToUse(answer, chosenRoom);
  const roomId = room?.roomId ?? null;
  const ghost = picking && answer !== undefined
    ? theHourPicked(answer, room)
    : ghostSlot?.halves ?? [];
  const around = weekAround(stepped
    ?? ghostSlot?.halves[0]?.date ?? shown[0]?.halves[0]?.date ?? "");
  const calendars = useCalendars(announcementId, around.from, around.to);

  useEffect(() => {
    if (focused >= shown.length && shown.length > 0) {
      setFocused(shown.length - 1);
    }
  }, [focused, shown.length]);

  const windowClosed = useCallback(() => {
    void cache.invalidateQueries({ queryKey: ["announcement", announcementId] });
    void cache.invalidateQueries({ queryKey: ["week"] });
  }, [cache, announcementId]);

  function confirm(candidate: string) {
    setTaken(null);
    setSent(aboutToSend());
    confirming.mutate(candidate, {
      onSuccess: (settled) => {
        if (settled.kind === "confirmed") {
          setSent(settled.confirmed);
          return;
        }
        setSent(null);
        setLost((was) => new Set(was).add(candidate));
        setTaken(whyItWasTaken(settled.stale.inTheWay));
      },
      onError: () => { setSent(null); },
    });
  }

  function takeByHand() {
    if (pick === null || roomId === null) {
      return;
    }
    setRefused(null);
    taking.mutate({ ...pick, roomId }, {
      onSuccess: (took) => { confirm(took.candidateId); },
      onError: (refusal) => {
        setRefused(whyItWasRefused(refusal) ?? "The server would not take that hour.");
        void weighed.refetch();
      },
    });
  }

  function pickTheHour(date: string, startTime: string) {
    setRefused(null);
    setPick({ date, startTime });
  }

  function pickAt(date: string, startTime: string) {
    setRefused(null);
    setPick({ date, startTime });
    setStepped(mondayOf(new Date(`${date}T00:00:00Z`)));
    setPicking(true);
  }

  function pickYourOwnHour() {
    const next = !picking;
    setPicking(next);
    if (next && around.from === "") {
      setStepped(mondayOf(new Date()));
    }
  }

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
      if (here !== undefined && !lost.has(here.candidateId)) {
        choose(here.candidateId);
      }
    }
  }

  return (
    <main className="mx-auto flex max-w-5xl flex-col gap-6 p-6">
      <h1 className="text-2xl font-semibold">Make-up slots</h1>

      <div className="flex flex-wrap items-center gap-2">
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

        <button
          type="button"
          aria-pressed={picking}
          onClick={pickYourOwnHour}
          className="ml-auto rounded-md border border-slate-900 px-3 py-1 text-sm font-medium
            aria-pressed:bg-slate-900 aria-pressed:text-white"
        >
          Pick an hour yourself
        </button>
      </div>

      {suggestions.isPending && <p className="text-sm text-slate-600">Looking…</p>}
      {suggestions.isError && (
        <WhenItFails
          said="Could not ask the server for the slots."
          onTryAgain={() => { void suggestions.refetch(); }}
        />
      )}

      {taken !== null && (
        <div
          role="alert"
          className="rounded-md border border-amber-600 bg-amber-50 p-3 text-sm text-amber-900"
        >
          Someone took that slot while you were deciding — {taken}. The list below is the
          fresh one; nothing else you picked has been lost.
        </div>
      )}

      {sent !== null && (
        <UndoToast
          deadline={sent.undoDeadline}
          undone={undoing.isSuccess}
          onUndo={() => { undoing.mutate(); }}
          onExpire={windowClosed}
        />
      )}

      {picking && (
        <div className="flex flex-wrap items-center gap-2 text-sm" role="group"
             aria-label="Which week">
          <button type="button" onClick={() => { setStepped(weekAfter(around.from, -1)); }}
                  className="rounded-md border border-slate-300 px-3 py-1">
            Previous week
          </button>
          <button type="button" onClick={() => { setStepped(weekAfter(around.from, 1)); }}
                  className="rounded-md border border-slate-300 px-3 py-1">
            Next week
          </button>
          {around.from !== "" && (
            <p className="text-slate-600">{weekSpoken(around.from, around.to)}</p>
          )}
        </div>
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
          picking={picking}
          picked={pick}
          onPick={pickTheHour}
        />
      )}

      <div className="grid gap-6 md:grid-cols-[2fr_1fr]">
        <div>
          {picking
            ? (
                <section aria-label="The hour you choose yourself">
                  {pick === null && (
                    <p className="text-sm text-slate-600">
                      Click an hour in the week above to see what it would cost.
                    </p>
                  )}
                  {weighed.isPending && pick !== null && (
                    <p className="text-sm text-slate-600">Weighing that hour…</p>
                  )}
                  {weighed.isError && (
                    <p role="alert" className="text-sm text-rose-700">
                      That hour could not be weighed.
                    </p>
                  )}
                  {answer !== undefined && suggestions.data !== undefined && sent === null && (
                    <PickedHour
                      answer={answer}
                      roomId={roomId}
                      onRoom={setChosenRoom}
                      whoWillHear={suggestions.data.whoWillHear}
                      busy={taking.isPending || confirming.isPending}
                      refused={refused}
                      onTake={takeByHand}
                    />
                  )}
                  <button
                    type="button"
                    onClick={pickYourOwnHour}
                    className="mt-4 rounded-md border border-slate-900 px-4 py-2 text-sm
                      font-medium"
                  >
                    Back to the suggestions
                  </button>
                </section>
              )
            : (
                <>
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
                        gone={lost.has(slot.candidateId)}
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
                    <NothingFits
                      answer={suggestions.data}
                      onPickAt={pickAt}
                      onPickYourOwn={pickYourOwnHour}
                    />
                  )}

                  {stillOnOffer !== null && suggestions.data !== undefined && sent === null && (
                    <ConfirmBar
                      when={whenTheSlotRuns(stillOnOffer)}
                      whoWillHear={suggestions.data.whoWillHear}
                      busy={confirming.isPending}
                      held={null}
                      onConfirm={() => { confirm(stillOnOffer.candidateId); }}
                    />
                  )}

                  {shown.length > 0 && (
                    <button
                      type="button"
                      aria-expanded={showingTheRest}
                      onClick={() => { setShowingTheRest(!showingTheRest); }}
                      className="mt-4 rounded-md border border-slate-900 px-4 py-2 text-sm
                        font-medium"
                    >
                      None of these work?
                    </button>
                  )}

                  {showingTheRest && suggestions.data !== undefined && (
                    <section aria-label="What else there is" className="mt-3 text-sm">
                      {whatWasTried(suggestions.data).length > 0 && (
                        <p className="text-slate-600">
                          To get this far the search
                          {" "}{whatWasTried(suggestions.data).join(", and ")}.
                        </p>
                      )}
                      {suggestions.data.limitingFactor !== null && (
                        <p className="mt-2 text-slate-800">
                          {suggestions.data.limitingFactor.said}
                        </p>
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
                                <span aria-hidden="true">
                                  {whenTheSlotRuns(row)} · {asAFraction(row)}
                                </span>
                                <span className="sr-only">
                                  {spokenSlot(row)} {howManyCanCome(row)}
                                </span>
                              </li>
                            ))}
                          </ul>
                        </>
                      )}
                    </section>
                  )}
                </>
              )}
        </div>

        {!picking && (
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
        )}
      </div>
    </main>
  );
}
