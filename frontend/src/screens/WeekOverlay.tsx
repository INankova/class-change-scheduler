import {
  closedOn, envelopeOf, hoursDownTheSide, placeOf, spansOn, spokenBusy, spokenGhost,
} from "../api/calendars";
import { everyHalfHour, isPicked, spokenPick, untilTheNext } from "../api/feasibility";
import type { Pick } from "../api/feasibility";
import { shortDate, spokenDate } from "../api/week";
import type { CalendarsResponse, Half } from "../api/contract";

export default function WeekOverlay({ answer, showing, onToggle, ghost, picking, picked,
                                      onPick }: {
  answer: CalendarsResponse;
  showing: Set<string>;
  onToggle: (calendarId: string) => void;
  ghost: Half[];
  picking: boolean;
  picked: Pick | null;
  onPick: (date: string, startsAt: string) => void;
}) {
  const envelope = envelopeOf(answer.teachingHours);
  const shown = answer.calendars.filter((calendar) => showing.has(calendar.id));

  return (
    <section aria-label="The week around these slots" className="text-sm">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="font-medium">The week around these slots</h2>
        <p className="text-slate-600">All times are {answer.zoneSaid}</p>
      </div>

      <div role="group" aria-label="Calendars shown" className="mt-2 flex flex-wrap gap-4">
        {answer.calendars.map((calendar) => (
          <label key={calendar.id} className="flex items-center gap-1.5">
            <input
              type="checkbox"
              checked={showing.has(calendar.id)}
              onChange={() => { onToggle(calendar.id); }}
            />
            <span>
              {calendar.kind === "GROUP"
                ? `${calendar.name} (${String(calendar.headcount)})`
                : calendar.name}
            </span>
          </label>
        ))}
      </div>

      <div className="mt-3 grid gap-px"
           style={{ gridTemplateColumns: `3.5rem repeat(${String(answer.days.length)}, 1fr)` }}>
        <div />
        {answer.days.map((day) => (
          <p key={day} aria-hidden="true"
             className="pb-1 text-center text-xs text-slate-600">{shortDate(day)}</p>
        ))}

        <div className="relative h-64">
          {hoursDownTheSide(envelope).map((mark) => (
            <span
              key={mark}
              className="absolute right-1 -translate-y-1/2 text-xs text-slate-500 tabular-nums"
              style={placeOf({ date: "", startsAt: mark, endsAt: mark }, envelope)}
            >
              {mark}
            </span>
          ))}
        </div>

        {answer.days.map((day) => (
          <div key={day} role="group" aria-label={spokenDate(day)}
               className="relative h-64 border border-slate-200 bg-white">
            {closedOn(answer.teachingHours, day, envelope).map((span) => (
              <div
                key={`closed-${span.startsAt}`}
                role="img"
                aria-label={`outside teaching hours ${span.startsAt}–${span.endsAt}`}
                className="absolute inset-x-0 bg-[repeating-linear-gradient(45deg,transparent,transparent_3px,rgb(203,213,225)_3px,rgb(203,213,225)_4px)]"
                style={placeOf(span, envelope)}
              />
            ))}

            {shown.map((calendar, depth) => spansOn(calendar.busy, day).map((span) => (
              <div
                key={`${calendar.id}-${span.startsAt}`}
                role="img"
                aria-label={spokenBusy(calendar, span)}
                title={spokenBusy(calendar, span)}
                className={`absolute rounded-sm border border-slate-700 text-[0.6rem]
                  leading-none ${calendar.kind === "INSTRUCTOR"
                    ? "bg-slate-700 text-white"
                    : "bg-white bg-[repeating-linear-gradient(135deg,transparent,transparent_2px,rgb(51,65,85)_2px,rgb(51,65,85)_3px)]"}`}
                style={{
                  ...placeOf(span, envelope),
                  left: `${String(depth * 14 + 2)}%`,
                  width: "12%",
                }}
              />
            )))}

            {picking && everyHalfHour(envelope).map((startsAt) => (
              <button
                key={`pick-${startsAt}`}
                type="button"
                aria-pressed={isPicked(picked, day, startsAt)}
                aria-label={spokenPick(day, startsAt)}
                onClick={() => { onPick(day, startsAt); }}
                className="absolute inset-x-0 z-10 border-t border-dotted border-slate-200
                  hover:bg-slate-900/10 aria-pressed:bg-slate-900/20"
                style={placeOf({ date: day, startsAt, endsAt: untilTheNext(startsAt) },
                  envelope)}
              />
            ))}

            {ghost.filter((half) => half.date === day).map((half) => (
              <div
                key={`ghost-${half.startsAt}`}
                role="img"
                aria-label={spokenGhost(half)}
                className="pointer-events-none absolute inset-x-0 z-20 flex items-center
                  justify-center rounded border-2 border-dashed border-slate-900 bg-white/80
                  text-[0.65rem] font-medium"
                style={placeOf({ date: half.date, startsAt: half.startsAt, endsAt: half.endsAt },
                  envelope)}
              >
                this slot
              </div>
            ))}
          </div>
        ))}
      </div>
    </section>
  );
}
