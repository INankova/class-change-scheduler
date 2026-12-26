import { useEffect, useRef } from "react";
import { Link } from "react-router";
import type { Heard, WeekSession } from "../api/contract";
import { isStruckThrough, slotOf, slotsLong, spokenDate, spokenSession } from "../api/week";

const BADGE: Record<Heard, string> = {
  NOT_SENT: "bg-slate-200 text-slate-700",
  NOBODY_YET: "bg-amber-100 text-amber-900",
  SOME: "bg-sky-100 text-sky-900",
  EVERYONE: "bg-emerald-100 text-emerald-900",
  TROUBLE: "bg-rose-100 text-rose-900",
};

export default function WeekHour({ session, column, open, onOpen, onClose }: {
  session: WeekSession;
  column: number;
  open: boolean;
  onOpen: () => void;
  onClose: () => void;
}) {
  const popover = useRef<HTMLDivElement>(null);
  const hour = useRef<HTMLButtonElement>(null);
  const wasOpen = useRef(false);

  useEffect(() => {
    if (open) {
      popover.current?.querySelector("a")?.focus();
    } else if (wasOpen.current) {
      hour.current?.focus();
    }
    wasOpen.current = open;
  }, [open]);

  const struck = isStruckThrough(session);
  const change = session.change;

  return (
    <div
      className="relative p-0.5"
      style={{
        gridColumn: column + 1,
        gridRow: `${String(slotOf(session.localStartTime) + 1)} / span ${String(slotsLong(session))}`,
      }}
      onKeyDown={(event) => {
        if (event.key === "Escape" && open) {
          event.stopPropagation();
          onClose();
        }
      }}
    >
      <button
        ref={hour}
        type="button"
        aria-expanded={open}
        aria-label={spokenSession(session)}
        onClick={() => { if (open) { onClose(); } else { onOpen(); } }}
        className={`h-full w-full rounded-md border px-2 py-1 text-left text-xs
          ${struck ? "border-slate-300 bg-slate-50 text-slate-500"
            : "border-sky-200 bg-sky-50 text-slate-800 hover:border-sky-400"}`}
      >
        <span className={`block font-semibold ${struck ? "line-through" : ""}`}>
          {session.courseCode}
        </span>
        <span aria-hidden="true" className="block tabular-nums">
          {session.localStartTime}–{session.localEndTime}
        </span>
        {session.roomCode !== null && (
          <span aria-hidden="true" className="block text-slate-500">{session.roomCode}</span>
        )}
        {change !== null && (
          <span
            aria-hidden="true"
            className={`mt-1 inline-block rounded px-1 py-0.5 text-[10px]
              ${BADGE[change.notified.heard]}`}
          >
            {change.notified.said}
          </span>
        )}
      </button>

      {open && (
        <div
          ref={popover}
          role="dialog"
          aria-label={`${session.courseCode} on ${spokenDate(session.localDate)}`}
          className="absolute left-0 top-full z-10 mt-1 w-56 rounded-lg border border-slate-300
            bg-white p-3 text-sm shadow-lg"
        >
          <p className="font-semibold">{session.courseTitle}</p>
          <p className="text-slate-600">
            {session.localStartTime}–{session.localEndTime}
            {session.roomCode !== null && ` · ${session.roomCode}`}
          </p>
          {change === null ? (
            <Link
              to={`/sessions/${session.id}/report`}
              className="mt-3 block rounded-md bg-slate-900 px-3 py-2 text-center text-white"
            >
              Report a change
            </Link>
          ) : (
            <>
              <p className="mt-2">{change.said}{change.reason !== null && `: ${change.reason}`}</p>
              <Link
                to={`/announcements/${change.announcementId}/delivery`}
                className="text-sky-700 underline"
              >
                {change.notified.said}
                <span className="sr-only">: see who has heard</span>
              </Link>
              {change.awaitingMakeup && (
                <Link
                  to={`/announcements/${change.announcementId}/make-up`}
                  className="mt-3 block rounded-md bg-slate-900 px-3 py-2 text-center text-white"
                >
                  Pick a make-up time
                </Link>
              )}
            </>
          )}
        </div>
      )}
    </div>
  );
}
