import { Link } from "react-router";
import {
  NOTHING_HAS_CHANGED, byDay, dayHeading, todayWhereTheyAre, unreadBadge, useInbox,
  useNoticesArriving,
} from "../api/inbox";
import { useWhoIsAsking } from "../access/access";
import NoticeRow from "./NoticeRow";
import WhenItFails from "./WhenItFails";

export default function StudentInbox() {
  const who = useWhoIsAsking();
  const arriving = useNoticesArriving();
  const inbox = useInbox(who.id, arriving);
  const days = inbox.data === undefined ? [] : byDay(inbox.data.items);
  const badge = inbox.data === undefined ? null : unreadBadge(inbox.data.unread);

  return (
    <main className="mx-auto max-w-md p-4 pb-16">
      <header className="flex items-baseline justify-between gap-2">
        <h1 className="text-2xl font-semibold">Your classes</h1>
        <Link to="/schedule" className="text-sm text-sky-700 underline">Your week</Link>
      </header>

      {badge !== null && (
        <p className="mt-1">
          <span className="rounded-full bg-sky-700 px-2 py-0.5 text-xs font-medium text-white">
            {badge}
          </span>
        </p>
      )}

      {arriving === "polling" && (
        <p className="mt-1 text-xs text-slate-500">
          Live updates are off. This page looks for changes once a minute.
        </p>
      )}

      {inbox.isPending && <p className="mt-6 text-sm text-slate-600">Reading your inbox…</p>}
      {inbox.isError && (
        <WhenItFails
          said={`Your inbox could not be read. ${inbox.error.message}`}
          onTryAgain={() => { void inbox.refetch(); }}
        />
      )}
      {inbox.data !== undefined && days.length === 0 && (
        <p className="mt-6 text-sm text-slate-600">{NOTHING_HAS_CHANGED}</p>
      )}

      {days.map((day) => {
        const heading = dayHeading(day.date, todayWhereTheyAre(day.zoneId, new Date()));
        return (
          <section key={day.date} aria-label={heading} className="mt-6">
            <h2 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
              {heading}
            </h2>
            <ul className="mt-2 space-y-3">
              {day.notices.map((notice) => <NoticeRow key={notice.id} notice={notice} />)}
            </ul>
          </section>
        );
      })}
    </main>
  );
}
