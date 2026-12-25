import { useState } from "react";
import { useNavigate } from "react-router";
import { useAccess } from "./access";
import type { WhoIsAsking } from "./access";

export default function SignIn() {
  const { signIn } = useAccess();
  const navigate = useNavigate();
  const [role, setRole] = useState<WhoIsAsking["role"]>("instructor");
  const [id, setId] = useState("");

  return (
    <main className="mx-auto flex max-w-md flex-col gap-6 p-8">
      <h1 className="text-2xl font-semibold">Who are you?</h1>
      <p className="text-sm text-slate-600">
        Until the university&rsquo;s sign-in is wired up, say which account to act as.
      </p>
      <form
        className="flex flex-col gap-4"
        onSubmit={(event) => {
          event.preventDefault();
          signIn({ role, id });
          void navigate(role === "instructor" ? "/week" : "/inbox", { replace: true });
        }}
      >
        <fieldset className="flex gap-4">
          <legend className="mb-2 text-sm font-medium">Acting as</legend>
          {(["instructor", "student"] as const).map((each) => (
            <label key={each} className="flex items-center gap-2 text-sm">
              <input
                type="radio"
                name="role"
                value={each}
                checked={role === each}
                onChange={() => { setRole(each); }}
              />
              {each}
            </label>
          ))}
        </fieldset>
        <label className="flex flex-col gap-1 text-sm font-medium">
          Account id
          <input
            className="rounded border border-slate-300 p-2 font-mono text-sm"
            value={id}
            onChange={(event) => { setId(event.target.value); }}
            placeholder="00000000-0000-0000-0000-000000000000"
            required
          />
        </label>
        <button
          className="rounded bg-slate-900 p-2 text-sm font-medium text-white disabled:opacity-40"
          type="submit"
          disabled={id.trim() === ""}
        >
          Continue
        </button>
      </form>
    </main>
  );
}
