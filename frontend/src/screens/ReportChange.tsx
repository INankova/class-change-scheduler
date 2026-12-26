import { useState } from "react";
import { useNavigate, useParams } from "react-router";
import { useAccess } from "../access/access";
import {
  KINDS, REASONS, canNameCover, looksForMakeupSlots, needsAClassItMakesUpFor,
  needsATimeToMoveTo, saidBy, useAnnounce,
} from "../api/announce";
import {
  useAffected, useAwaitingMakeup, useSession, whatGoesOut, whoItReaches,
} from "../api/session";
import { spokenDate } from "../api/week";
import type { ChangeType } from "../api/contract";

export default function ReportChange() {
  const { sessionId = "" } = useParams();
  const { who } = useAccess();
  const navigate = useNavigate();

  const [type, setType] = useState<ChangeType>("CANCELLATION");
  const [reason, setReason] = useState("");
  const [message, setMessage] = useState("");
  const [findSlots, setFindSlots] = useState<boolean | null>(null);
  const [movingTo, setMovingTo] = useState("");
  const [cover, setCover] = useState("");
  const [makesUpFor, setMakesUpFor] = useState("");

  const session = useSession(sessionId);
  const affected = useAffected(sessionId);
  const waiting = useAwaitingMakeup(who?.id ?? "");
  const announce = useAnnounce(sessionId);

  const wantsSlots = findSlots ?? looksForMakeupSlots(type);

  function pick(another: ChangeType) {
    setType(another);
    setFindSlots(null);
    setMovingTo("");
    setMakesUpFor("");
  }

  function send() {
    announce.mutate({
      type,
      sessionId,
      requestMakeup: wantsSlots,
      overrideShortNotice: false,
      ...(reason === "" ? {} : { reason }),
      ...(message === "" ? {} : { message }),
      ...(cover === "" ? {} : { coverInstructorId: cover }),
      ...(movingTo === "" ? {} : { newStartsAt: new Date(movingTo).toISOString() }),
      ...(makesUpFor === "" ? {} : { originSessionId: makesUpFor }),
    }, {
      onSuccess: (made) => {
        void navigate(wantsSlots && made.status === "AWAITING_MAKEUP"
          ? `/announcements/${made.id}/make-up`
          : "/week");
      },
    });
  }

  if (session.isPending) {
    return <main className="p-8"><p className="text-sm text-slate-600">Reading the class…</p></main>;
  }
  if (session.isError) {
    return (
      <main className="p-8">
        <p role="alert" className="text-sm text-rose-700">
          That class could not be read. {saidBy(session.error)}
        </p>
      </main>
    );
  }

  const shown = session.data;

  return (
    <main className="mx-auto max-w-xl p-6">
      <h1 className="text-2xl font-semibold">Report a change</h1>
      <p className="mt-1 font-medium">{shown.courseTitle}</p>
      <p className="text-sm text-slate-600">
        {spokenDate(shown.localDate)}, {shown.localStartTime}–{shown.localEndTime}
        {shown.roomCode !== null && ` · ${shown.roomCode}`}
      </p>

      <fieldset className="mt-6">
        <legend className="text-sm font-medium">What&rsquo;s happening?</legend>
        <div role="radiogroup" aria-label="What's happening?" className="mt-2 flex flex-wrap gap-2">
          {KINDS.map((kind) => (
            <button
              key={kind.type}
              type="button"
              role="radio"
              aria-checked={type === kind.type}
              onClick={() => { pick(kind.type); }}
              className={`rounded-full border px-4 py-2 text-sm ${type === kind.type
                ? "border-slate-900 bg-slate-900 text-white"
                : "border-slate-300 bg-white text-slate-800"}`}
            >
              {kind.said}
            </button>
          ))}
        </div>
      </fieldset>

      {needsATimeToMoveTo(type) && (
        <div className="mt-4">
          <label htmlFor="movingTo" className="text-sm font-medium">Move it to</label>
          <input
            id="movingTo"
            type="datetime-local"
            value={movingTo}
            onChange={(event) => { setMovingTo(event.target.value); }}
            className="mt-1 block w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
          />
        </div>
      )}

      {canNameCover(type) && (
        <div className="mt-4">
          <label htmlFor="cover" className="text-sm font-medium">
            Covered by (optional)
          </label>
          <input
            id="cover"
            value={cover}
            onChange={(event) => { setCover(event.target.value); }}
            placeholder="A colleague's account id"
            className="mt-1 block w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
          />
        </div>
      )}

      {needsAClassItMakesUpFor(type) && (
        <div className="mt-4">
          <label htmlFor="makesUpFor" className="text-sm font-medium">Makes up for</label>
          <select
            id="makesUpFor"
            value={makesUpFor}
            onChange={(event) => { setMakesUpFor(event.target.value); }}
            className="mt-1 block w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
          >
            <option value="">Choose the cancelled class</option>
            {(waiting.data ?? []).map((cancelled) => (
              <option key={cancelled.id} value={cancelled.id}>
                {cancelled.courseCode} · {spokenDate(cancelled.localDate)},
                {" "}{cancelled.localStartTime}
              </option>
            ))}
          </select>
          {waiting.data !== undefined && waiting.data.length === 0 && (
            <p className="mt-1 text-sm text-slate-600">
              Nothing of yours is waiting for a make-up.
            </p>
          )}
        </div>
      )}

      <div className="mt-6">
        <label htmlFor="reason" className="text-sm font-medium">Reason (optional)</label>
        <p id="reasonIsShared" className="text-sm text-slate-600">
          The reason is shown to your students.
        </p>
        <div className="mt-2 flex flex-wrap gap-2">
          {REASONS.map((known) => (
            <button
              key={known}
              type="button"
              aria-pressed={reason === known}
              onClick={() => { setReason(reason === known ? "" : known); }}
              className={`rounded-full border px-3 py-1 text-sm ${reason === known
                ? "border-slate-900 bg-slate-100" : "border-slate-300"}`}
            >
              {known}
            </button>
          ))}
        </div>
        <input
          id="reason"
          value={reason}
          aria-describedby="reasonIsShared"
          onChange={(event) => { setReason(event.target.value); }}
          placeholder="or type one"
          className="mt-2 block w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
        />
      </div>

      <div className="mt-4">
        <label htmlFor="message" className="text-sm font-medium">
          Anything else for your students (optional)
        </label>
        <textarea
          id="message"
          value={message}
          rows={2}
          onChange={(event) => { setMessage(event.target.value); }}
          className="mt-1 block w-full rounded-md border border-slate-300 px-3 py-2 text-sm"
        />
      </div>

      <label className="mt-5 flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={wantsSlots}
          onChange={(event) => { setFindSlots(event.target.checked); }}
        />
        Find make-up slots for me
      </label>

      <p role="status" className="mt-5 rounded-md bg-slate-100 px-3 py-2 text-sm">
        {affected.isPending && "Counting who this reaches…"}
        {affected.isError && "Who this reaches could not be counted."}
        {affected.data !== undefined && whoItReaches(affected.data)}
        {affected.data !== undefined && affected.data.groups.length > 0 && (
          <span className="mt-1 block text-slate-600">{whatGoesOut(affected.data)}</span>
        )}
      </p>

      {announce.isError && (
        <p role="alert" className="mt-3 text-sm text-rose-700">{saidBy(announce.error)}</p>
      )}

      <div className="mt-6 flex justify-end gap-2">
        <button type="button" onClick={() => { void navigate("/week"); }}
                className="rounded-md border border-slate-300 px-4 py-2 text-sm">
          Cancel
        </button>
        <button
          type="button"
          onClick={send}
          disabled={announce.isPending || (needsATimeToMoveTo(type) && movingTo === "")
            || (needsAClassItMakesUpFor(type) && makesUpFor === "")}
          className="rounded-md bg-slate-900 px-4 py-2 text-sm text-white disabled:opacity-40"
        >
          {announce.isPending ? "Telling them…" : "Continue"}
        </button>
      </div>
    </main>
  );
}
