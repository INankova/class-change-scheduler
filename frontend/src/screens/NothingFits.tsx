import { nothingLeftToLoosen, whatBlockedIt, whatWasTried } from "../api/suggestions";
import type { SuggestionsResponse } from "../api/contract";

type Props = {
  readonly answer: SuggestionsResponse;
  readonly onPickAt: (date: string, startTime: string) => void;
  readonly onPickYourOwn: () => void;
};

export default function NothingFits({ answer, onPickAt, onPickYourOwn }: Props) {
  const tried = whatWasTried(answer);

  return (
    <section aria-label="Why nothing fits" className="text-sm">
      <h2 className="text-base font-medium">Nothing fits yet</h2>

      {answer.limitingFactor !== null && (
        <p role="status" className="mt-2 text-slate-800">{answer.limitingFactor.said}</p>
      )}

      {tried.length > 0 && (
        <>
          <p className="mt-3 text-slate-600">To get this far the search {tried.join(", and ")}.</p>
          {nothingLeftToLoosen(answer) && (
            <p className="mt-1 text-slate-600">
              There is nothing left for it to loosen — the hour has to be picked by hand.
            </p>
          )}
        </>
      )}

      {answer.nearMisses.length > 0 && (
        <>
          <h3 className="mt-4 font-medium">The closest it came</h3>
          <ul className="mt-1 flex flex-col items-start gap-1">
            {answer.nearMisses.map((miss) => (
              <li key={`${miss.date}-${miss.startsAt}`}>
                <button
                  type="button"
                  onClick={() => { onPickAt(miss.date, miss.startsAt); }}
                  className="rounded text-left text-slate-700 underline underline-offset-2
                    hover:text-slate-900"
                >
                  {whatBlockedIt(miss)}
                </button>
              </li>
            ))}
          </ul>
          <p className="mt-1 text-slate-600">
            Open one to weigh it yourself, with what it would cost in plain sight.
          </p>
        </>
      )}

      <button
        type="button"
        onClick={onPickYourOwn}
        className="mt-4 rounded-md bg-slate-900 px-4 py-2 text-sm font-medium text-white"
      >
        Pick an hour yourself
      </button>
    </section>
  );
}
