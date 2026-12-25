import { useSearchParams } from "react-router";

export default function InstructorWeek() {
  const [search] = useSearchParams();
  const from = search.get("from") ?? "this week";

  return (
    <main className="p-8">
      <h1 className="text-2xl font-semibold">Your week</h1>
      <p className="mt-2 text-sm text-slate-600">Showing {from}.</p>
    </main>
  );
}
