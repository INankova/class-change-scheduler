import { useState } from "react";
import {
  useAcknowledging, useCalendarFile, useOpening, whenItIsNow, whenItWas, whereItIsNow,
} from "../api/inbox";
import type { InboxCard } from "../api/contract";

export default function NoticeRow({ notice }: { readonly notice: InboxCard }) {
  const [shown, show] = useState(false);
  const opening = useOpening();
  const acknowledging = useAcknowledging();
  const calendar = useCalendarFile();
  const movedTo = whenItIsNow(notice);
  const roomNow = whereItIsNow(notice);

  function tap() {
    if (!shown && notice.readAt === null && opening.isIdle) {
      opening.mutate(notice.id);
    }
    show(!shown);
  }

  return (
    <li className={`rounded-lg border p-4 ${notice.readAt === null
      ? "border-sky-300 bg-sky-50/50" : "border-slate-200"}`}>
      <button type="button" onClick={tap} aria-expanded={shown}
              className="flex w-full flex-col items-start gap-1 text-left">
        <span className="flex w-full items-baseline justify-between gap-2">
          <span className="font-semibold">{notice.courseCode}</span>
          {notice.readAt === null && (
            <span className="rounded-full bg-sky-600 px-2 py-0.5 text-xs text-white">New</span>
          )}
        </span>
        <span className="text-sm font-medium text-slate-800">{notice.said}</span>
        <span className="text-sm">
          <span className={notice.struckThrough ? "text-slate-500 line-through" : "text-slate-700"}>
            {whenItWas(notice)}
          </span>
          {movedTo !== null && (
            <span className="font-medium text-emerald-800"> → {movedTo}</span>
          )}
        </span>
      </button>

      {notice.clashesWith !== null && (
        <p className="mt-2 rounded-md bg-amber-50 px-2 py-1 text-sm text-amber-900">
          {notice.clashesWith.said}
        </p>
      )}

      {shown && (
        <div className="mt-3 space-y-2 border-t border-slate-200 pt-3 text-sm">
          <p className="text-slate-700">
            {notice.courseTitle}
            {notice.roomCode !== null && ` · ${notice.roomCode}`}
          </p>
          {roomNow !== null && <p className="text-slate-700">Now in {roomNow}</p>}
          {notice.reason !== null && <p className="text-slate-700">Reason: {notice.reason}</p>}
          {notice.instructorMessage !== null && (
            <p className="italic text-slate-700">{notice.instructorMessage}</p>
          )}
          <div className="flex flex-wrap gap-2 pt-1">
            {notice.acknowledgedAt === null ? (
              <button type="button" disabled={acknowledging.isPending}
                      onClick={() => { acknowledging.mutate(notice.id); }}
                      className="rounded-md bg-slate-900 px-3 py-2 font-medium text-white
                        disabled:opacity-60">
                Got it
              </button>
            ) : (
              <span className="rounded-md bg-emerald-50 px-3 py-2 text-emerald-900">
                You told them you know
              </span>
            )}
            {notice.calendar && (
              <button type="button" disabled={calendar.isPending}
                      onClick={() => { calendar.mutate(notice); }}
                      className="rounded-md border border-slate-300 px-3 py-2 font-medium
                        disabled:opacity-60">
                Add to calendar
              </button>
            )}
          </div>
          {acknowledging.isError && (
            <p role="alert" className="text-rose-700">
              That could not be sent. {acknowledging.error.message}
            </p>
          )}
          {calendar.isError && (
            <p role="alert" className="text-rose-700">
              The calendar file could not be fetched. {calendar.error.message}
            </p>
          )}
        </div>
      )}
    </li>
  );
}
