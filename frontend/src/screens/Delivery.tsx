import { useState } from "react";
import { Link, useParams } from "react-router";
import {
  howFarItGot, stillWaiting, useDelivery, useRemind, whatTheReminderButtonSays, whyItWasRefused,
} from "../api/delivery";
import type { Heard } from "../api/contract";
import WhenItFails from "./WhenItFails";

const HEADLINE: Record<Heard, string> = {
  NOT_SENT: "bg-slate-100 text-slate-800",
  NOBODY_YET: "bg-amber-50 text-amber-900",
  SOME: "bg-sky-50 text-sky-900",
  EVERYONE: "bg-emerald-50 text-emerald-900",
  TROUBLE: "bg-rose-50 text-rose-900",
};

function Count({ of, is }: { of: string; is: number }) {
  return (
    <div className="rounded-md border border-slate-200 p-3">
      <dt className="text-xs uppercase tracking-wide text-slate-500">{of}</dt>
      <dd className="text-2xl font-semibold tabular-nums">{is}</dd>
    </div>
  );
}

export default function Delivery() {
  const { announcementId = "" } = useParams();
  const [namesShown, showNames] = useState(false);
  const report = useDelivery(announcementId);
  const remind = useRemind(announcementId);

  return (
    <main className="mx-auto max-w-2xl p-6">
      <Link to="/week" className="text-sm text-sky-700 underline">Back to your week</Link>
      <h1 className="mt-2 text-2xl font-semibold">Who has heard</h1>

      {report.isPending && <p className="mt-6 text-sm text-slate-600">Reading the notices…</p>}
      {report.isError && (
        <WhenItFails
          said={`The notices could not be read. ${report.error.message}`}
          onTryAgain={() => { void report.refetch(); }}
        />
      )}

      {report.data !== undefined && (
        <>
          <p className={`mt-4 rounded-md px-3 py-2 text-lg font-medium
            ${HEADLINE[report.data.heard]}`}>
            {report.data.said}
          </p>

          <dl className="mt-4 grid grid-cols-3 gap-3 text-center">
            <Count of="Opened" is={report.data.read} />
            <Count of="Confirmed" is={report.data.acknowledged} />
            <Count of="Not emailed" is={report.data.failed.length} />
          </dl>

          {report.data.failed.length > 0 && (
            <section aria-label="Could not be emailed" className="mt-6">
              <h2 className="font-medium">Could not be emailed</h2>
              <ul className="mt-2 divide-y divide-slate-200 text-sm">
                {report.data.failed.map((who) => (
                  <li key={who.studentId} className="py-2">
                    <span className="font-medium">{who.name}</span>
                    <span className="text-slate-600"> · {who.email}</span>
                    <span className="block text-rose-700">{who.reason}</span>
                  </li>
                ))}
              </ul>
            </section>
          )}

          {report.data.unread.length > 0 && (
            <section aria-label="Not opened yet" className="mt-6">
              <button
                type="button"
                aria-expanded={namesShown}
                onClick={() => { showNames(!namesShown); }}
                className="font-medium text-sky-700 underline"
              >
                {stillWaiting(report.data)}
              </button>
              {namesShown && (
                <ul className="mt-2 divide-y divide-slate-200 text-sm">
                  {report.data.unread.map((who) => (
                    <li key={who.studentId} className="py-2">
                      <span className="font-medium">{who.name}</span>
                      <span className="text-slate-600"> · {who.email}</span>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          )}

          <p className="mt-6 text-xs text-slate-500">{howFarItGot(report.data)}</p>

          <div className="mt-6 border-t border-slate-200 pt-4">
            <button
              type="button"
              disabled={!report.data.canRemind || remind.isPending}
              onClick={() => { remind.mutate(); }}
              className="rounded-md border border-slate-300 px-3 py-2 text-sm
                enabled:border-sky-700 enabled:text-sky-800 enabled:hover:bg-sky-50
                disabled:text-slate-400"
            >
              {remind.isPending ? "Sending…" : whatTheReminderButtonSays(report.data)}
            </button>
            <p className="mt-1 text-xs text-slate-500">{report.data.reminders}</p>
            {remind.isError && (
              <p role="alert" className="mt-1 text-xs text-rose-700">
                {whyItWasRefused(remind.error)}
              </p>
            )}
            {remind.isSuccess && (
              <p role="status" className="mt-1 text-xs text-emerald-700">
                The reminder is on its way.
              </p>
            )}
          </div>
        </>
      )}
    </main>
  );
}
