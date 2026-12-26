import { useState } from "react";
import { useSearchParams } from "react-router";
import { useAccess } from "../access/access";
import {
  SLOTS_A_DAY, hoursDown, mondayOf, shortDate, spokenDate, useWeek, weekAfter,
} from "../api/week";
import WeekHour from "./WeekHour";
import WhenItFails from "./WhenItFails";

export default function InstructorWeek() {
  const { who } = useAccess();
  const [search, setSearch] = useSearchParams();
  const [openHour, setOpenHour] = useState<string | null>(null);

  const from = search.get("from") ?? mondayOf(new Date());
  const week = useWeek(who?.id ?? "", from);

  function show(another: string) {
    const next = new URLSearchParams(search);
    next.set("from", another);
    setSearch(next);
    setOpenHour(null);
  }

  return (
    <main className="p-6" onKeyDown={(event) => {
      if (event.key === "Escape") {
        setOpenHour(null);
      }
    }}>
      <div className="flex items-baseline justify-between">
        <h1 className="text-2xl font-semibold">Your week</h1>
        <div className="flex gap-2">
          <button type="button" onClick={() => { show(weekAfter(from, -1)); }}
                  className="rounded-md border border-slate-300 px-3 py-1 text-sm">
            Previous week
          </button>
          <button type="button" onClick={() => { show(mondayOf(new Date())); }}
                  className="rounded-md border border-slate-300 px-3 py-1 text-sm">
            This week
          </button>
          <button type="button" onClick={() => { show(weekAfter(from, 1)); }}
                  className="rounded-md border border-slate-300 px-3 py-1 text-sm">
            Next week
          </button>
        </div>
      </div>

      {week.isPending && <p className="mt-6 text-sm text-slate-600">Reading your schedule…</p>}
      {week.isError && (
        <WhenItFails
          said={`Your schedule could not be read. ${week.error.message}`}
          onTryAgain={() => { void week.refetch(); }}
        />
      )}

      {week.data !== undefined && (
        <div className="mt-6 grid grid-cols-[4rem_repeat(7,minmax(7rem,1fr))] gap-px">
          <div />
          {week.data.days.map((day) => (
            <div key={day.date} className="pb-2 text-sm font-medium">
              <span aria-hidden="true">{shortDate(day.date)}</span>
              <span className="sr-only">{spokenDate(day.date)}</span>
            </div>
          ))}

          <div className="grid" style={{ gridTemplateRows: `repeat(${String(SLOTS_A_DAY)}, 1rem)` }}>
            {hoursDown().map((hour, index) => (
              <div key={hour} className="pr-2 text-right text-xs tabular-nums text-slate-500"
                   style={{ gridRow: `${String(index * 4 + 1)} / span 4` }}>
                {hour}
              </div>
            ))}
          </div>

          {week.data.days.map((day) => (
            <div
              key={day.date}
              className="grid border-l border-slate-200"
              style={{ gridTemplateRows: `repeat(${String(SLOTS_A_DAY)}, 1rem)` }}
            >
              {hoursDown().map((hour, index) => (
                <div key={hour} aria-hidden="true" className="border-t border-slate-100"
                     style={{ gridRow: `${String(index * 4 + 1)} / span 4` }} />
              ))}
              {day.sessions.map((session) => (
                <WeekHour
                  key={session.id}
                  session={session}
                  column={0}
                  open={openHour === session.id}
                  onOpen={() => { setOpenHour(session.id); }}
                  onClose={() => { setOpenHour(null); }}
                />
              ))}
            </div>
          ))}
        </div>
      )}

      {week.data !== undefined && week.data.days.every((day) => day.sessions.length === 0) && (
        <p className="mt-4 text-sm text-slate-600">Nothing scheduled this week.</p>
      )}
    </main>
  );
}
