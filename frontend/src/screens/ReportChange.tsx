import { useParams } from "react-router";

export default function ReportChange() {
  const { sessionId } = useParams();

  return (
    <main className="p-8">
      <h1 className="text-2xl font-semibold">Report a change</h1>
      <p className="mt-2 text-sm text-slate-600">For session {sessionId}.</p>
    </main>
  );
}
