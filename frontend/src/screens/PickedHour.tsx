import {
  canBeTaken, roomsToPickFrom, spokenPick, theHourPicked, theRoomItWouldBe, whatItCosts,
} from "../api/feasibility";
import { whenItRuns } from "../api/suggestions";
import type { Feasibility, WhoWillHear } from "../api/contract";
import ConfirmBar from "./ConfirmBar";

type Props = {
  readonly answer: Feasibility;
  readonly roomId: string | null;
  readonly onRoom: (roomId: string) => void;
  readonly whoWillHear: WhoWillHear;
  readonly busy: boolean;
  readonly refused: string | null;
  readonly onTake: () => void;
};

export default function PickedHour({ answer, roomId, onRoom, whoWillHear, busy, refused,
                                     onTake }: Props) {
  const room = theRoomItWouldBe(answer, roomId);
  const [half] = theHourPicked(answer, room);
  const rooms = roomsToPickFrom(answer);
  const costs = whatItCosts(answer);

  return (
    <section aria-label="The hour you picked" className="mt-4 text-sm">
      <h2 className="font-medium">
        {spokenPick(answer.date, answer.startTime)}
        {answer.endTime !== null && `–${answer.endTime}`}
      </h2>

      <p role="status" className="mt-1 text-slate-800">{answer.said}</p>

      {costs.length > 0 && (
        <ul className="mt-2 list-disc pl-5 text-slate-600">
          {costs.map((cost) => <li key={cost}>{cost}</li>)}
        </ul>
      )}

      {answer.whoCannotAttend.length > 0 && (
        <>
          <h3 className="mt-3 font-medium">Who can&rsquo;t attend</h3>
          <ul className="mt-1 flex flex-col gap-1">
            {answer.whoCannotAttend.map((student) => (
              <li key={student.studentId} className="flex justify-between gap-3">
                <span>{student.name}</span>
                <span className="text-slate-600">{student.clashesWith.join(", ")}</span>
              </li>
            ))}
          </ul>
        </>
      )}

      {rooms.length > 0 && (
        <fieldset className="mt-3">
          <legend className="font-medium">Room</legend>
          <div className="mt-1 flex flex-col gap-1">
            {rooms.map((each) => (
              <label key={each.roomId} className="flex items-center gap-2">
                <input
                  type="radio"
                  name="room"
                  value={each.roomId}
                  disabled={!each.free}
                  checked={each.roomId === roomId}
                  onChange={() => { onRoom(each.roomId); }}
                />
                <span className={each.free ? "" : "text-slate-500"}>
                  {each.code} · {each.said}
                </span>
              </label>
            ))}
          </div>
        </fieldset>
      )}

      {canBeTaken(answer, roomId) && half !== undefined
        ? (
            <ConfirmBar
              when={whenItRuns(half)}
              whoWillHear={whoWillHear}
              busy={busy}
              held={refused}
              onConfirm={onTake}
            />
          )
        : (
            <p role="alert" className="mt-3 text-slate-700">
              {refused ?? "You cannot take this hour."}
            </p>
          )}
    </section>
  );
}
