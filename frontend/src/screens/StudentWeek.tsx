import { Link, useSearchParams } from "react-router";
import { useWhoIsAsking } from "../access/access";
import {
  NOTHING_THIS_WEEK, useSchedule, weekSpoken, whatItMakesUpFor, whenItRuns, whereItMovedTo,
} from "../api/schedule";
import { mondayOf, shortDate, spokenDate, weekAfter } from "../api/week";
import type { StudentHour } from "../api/contract";
import WhenItFails from "./WhenItFails";

function Hour({ hour }: { readonly hour: StudentHour }) {
  const movedTo = whereItMovedTo(hour);
  const makesUpFor = whatItMakesUpFor(hour);

  return (
    <li className={`rounded-lg border p-3 ${hour.struckThrough
      ? "border-slate-200 bg-slate-50" : "border-slate-200"}`}>
      <p className="flex items-baseline justify-between gap-2">
        <span className={`font-semibold ${hour.struckThrough ? "text-slate-500 line-through" : ""}`}>
          {hour.courseCode}
        </span>
        <span className={`text-sm tabular-nums ${hour.struckThrough
          ? "text-slate-500 line-through" : "text-slate-700"}`}>
          {whenItRuns(hour)}
        </span>
      </p>
      <p className="text-sm text-slate-600">
        {hour.courseTitle}
        {hour.roomCode !== null && ` · ${hour.roomCode}`}
      </p>

      {hour.said !== null && (
        <p className="mt-2 text-sm">
          <span className={`rounded px-1.5 py-0.5 text-xs font-medium ${hour.struckThrough
            ? "bg-rose-100 text-rose-900" : "bg-sky-100 text-sky-900"}`}>
            {hour.said}
          </span>
          {hour.reason !== null && <span className="text-slate-600"> · {hour.reason}</span>}
        </p>
      )}
      {movedTo !== null && <p className="text-sm text-emerald-800">{movedTo}</p>}
      {makesUpFor !== null && hour.madeUpFor !== null && (
        <p className="text-sm">
          <Link
            to={`/schedule?from=${mondayOf(new Date(`${hour.madeUpFor.localDate}T00:00:00Z`))}`}
            className="text-sky-700 underline"
          >
            {makesUpFor}
          </Link>
        </p>
      )}
      {hour.clashesWith !== null && (
        <p className="mt-2 rounded-md bg-amber-50 px-2 py-1 text-sm text-amber-900">
          {hour.clashesWith.said}
        </p>
      )}
      {hour.noticeId !== null && (
        <p className="mt-2 text-sm">
          <Link to="/inbox" className="text-sky-700 underline">Read the notice</Link>
        </p>
      )}
    </li>
  );
}

export default function StudentWeek() {
  const who = useWhoIsAsking();
  const [search, setSearch] = useSearchParams();
  const from = search.get("from") ?? mondayOf(new Date());
  const week = useSchedule(who.id, from);

  function show(another: string) {
    const next = new URLSearchParams(search);
    next.set("from", another);
    setSearch(next);
  }

  return (
    <main className="mx-auto max-w-md p-4 pb-16">
      <header className="flex items-baseline justify-between gap-2">
        <h1 className="text-2xl font-semibold">Your week</h1>
        <Link to="/inbox" className="text-sm text-sky-700 underline">What changed</Link>
      </header>

      <div className="mt-3 flex items-center justify-between gap-2">
        <button type="button" onClick={() => { show(weekAfter(from, -1)); }}
                className="rounded-md border border-slate-300 px-3 py-1 text-sm">
          Previous
        </button>
        <button type="button" onClick={() => { show(mondayOf(new Date())); }}
                className="rounded-md border border-slate-300 px-3 py-1 text-sm">
          This week
        </button>
        <button type="button" onClick={() => { show(weekAfter(from, 1)); }}
                className="rounded-md border border-slate-300 px-3 py-1 text-sm">
          Next
        </button>
      </div>

      {week.isPending && <p className="mt-6 text-sm text-slate-600">Reading your timetable…</p>}
      {week.isError && (
        <WhenItFails
          said={`Your timetable could not be read. ${week.error.message}`}
          onTryAgain={() => { void week.refetch(); }}
        />
      )}

      {week.data !== undefined && (
        <>
          <p className="mt-4 text-xs uppercase tracking-wide text-slate-500">
            {weekSpoken(week.data.from, week.data.to)}
          </p>
          {week.data.days.every((day) => day.hours.length === 0) && (
            <p className="mt-6 text-sm text-slate-600">{NOTHING_THIS_WEEK}</p>
          )}
          {week.data.days.filter((day) => day.hours.length > 0).map((day) => (
            <section key={day.date} aria-label={spokenDate(day.date)} className="mt-5">
              <h2 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                <span aria-hidden="true">{shortDate(day.date)}</span>
                <span className="sr-only">{spokenDate(day.date)}</span>
              </h2>
              <ul className="mt-2 space-y-2">
                {day.hours.map((hour) => <Hour key={hour.sessionId} hour={hour} />)}
              </ul>
            </section>
          ))}
        </>
      )}
    </main>
  );
}
