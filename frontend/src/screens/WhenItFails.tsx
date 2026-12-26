export default function WhenItFails({ said, onTryAgain }: {
  said: string;
  onTryAgain: () => void;
}) {
  return (
    <div
      role="alert"
      className="mt-6 rounded-md border border-rose-300 p-3 text-sm text-rose-700"
    >
      <p>{said}</p>
      <button
        type="button"
        onClick={onTryAgain}
        className="mt-2 rounded-md border border-rose-700 px-3 py-1 font-medium"
      >
        Try again
      </button>
    </div>
  );
}
