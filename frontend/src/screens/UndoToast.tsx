import { useEffect, useState } from "react";
import { secondsLeft } from "../api/confirm";

type Props = {
  readonly deadline: string;
  readonly undone: boolean;
  readonly onUndo: () => void;
  readonly onExpire: () => void;
};

export default function UndoToast({ deadline, undone, onUndo, onExpire }: Props) {
  const [left, setLeft] = useState(() => secondsLeft(deadline, Date.now()));

  useEffect(() => {
    if (undone) {
      return;
    }
    const tick = setInterval(() => {
      const now = secondsLeft(deadline, Date.now());
      setLeft(now);
      if (now === 0) {
        clearInterval(tick);
        onExpire();
      }
    }, 250);
    return () => { clearInterval(tick); };
  }, [deadline, undone, onExpire]);

  if (undone) {
    return (
      <div role="status" className="rounded-md border border-slate-300 bg-white p-3 text-sm">
        Undone. Nobody was told, and the room is free again.
      </div>
    );
  }

  return (
    <div
      role="status"
      className="flex items-center gap-4 rounded-md border border-slate-900 bg-white p-3 text-sm"
    >
      <span>
        {left === 0
          ? "Sent. The students have been told."
          : `Telling the students in ${String(left)} s`}
      </span>
      {left > 0 && (
        <button
          type="button"
          onClick={onUndo}
          className="rounded-md border border-slate-900 px-3 py-1 font-medium"
        >
          Undo
        </button>
      )}
    </div>
  );
}
