import { theNoticeTheyGet, whatConfirmingDoes } from "../api/confirm";
import type { WhoWillHear } from "../api/contract";

type Props = {
  readonly when: string;
  readonly whoWillHear: WhoWillHear;
  readonly busy: boolean;
  readonly held: string | null;
  readonly onConfirm: () => void;
};

export default function ConfirmBar({ when, whoWillHear, busy, held, onConfirm }: Props) {
  return (
    <section
      aria-label="What confirming does"
      className="mt-4 rounded-md border border-slate-300 p-4"
    >
      <h2 className="text-sm font-medium">What they will be told</h2>
      <blockquote className="mt-2 border-l-2 border-slate-300 pl-3 text-sm text-slate-700">
        {theNoticeTheyGet(when, whoWillHear).map((line) => (
          <p key={line} className="mt-1 first:mt-0">{line}</p>
        ))}
      </blockquote>
      <button
        type="button"
        disabled={busy || held !== null}
        onClick={onConfirm}
        className="mt-4 rounded-md bg-slate-900 px-4 py-2 text-sm font-medium text-white
          disabled:opacity-60"
      >
        {whatConfirmingDoes(whoWillHear)}
      </button>
      {held !== null && <p className="mt-2 text-sm text-slate-600">{held}</p>}
    </section>
  );
}
