import { useState } from "react";
import { useLocation, useNavigate } from "react-router";
import { developmentSession, useAccess } from "./access";
import type { Role } from "./access";
import { anIssuerIsConfigured, whereToSignIn } from "./oidc";

function whereTheyWere(state: unknown): string {
  if (typeof state === "object" && state !== null && "wanted" in state
      && typeof state.wanted === "string") {
    return state.wanted;
  }
  return "/";
}

export default function SignIn() {
  const { signIn } = useAccess();
  const navigate = useNavigate();
  const where = useLocation();
  const wanted = whereTheyWere(where.state);
  const [role, setRole] = useState<Role>("instructor");
  const [id, setId] = useState("");

  if (anIssuerIsConfigured()) {
    return (
      <main className="mx-auto flex max-w-md flex-col gap-6 p-8">
        <h1 className="text-2xl font-semibold">Sign in</h1>
        <p className="text-sm text-slate-600">
          Your timetable and the changes to it are only yours to see, so this asks the
          university who you are.
        </p>
        <button
          className="rounded bg-slate-900 p-2 text-sm font-medium text-white"
          type="button"
          onClick={() => {
            void whereToSignIn(wanted).then((there) => { globalThis.location.assign(there); });
          }}
        >
          Continue with your university account
        </button>
      </main>
    );
  }

  return (
    <main className="mx-auto flex max-w-md flex-col gap-6 p-8">
      <h1 className="text-2xl font-semibold">Development sign-in</h1>
      <p className="text-sm text-slate-600">
        No identity provider is configured for this build, so this stands in for one. It works
        only against a server running with the <code>dev</code> profile, which takes your word
        for who you are.
      </p>
      <form
        className="flex flex-col gap-4"
        onSubmit={(event) => {
          event.preventDefault();
          signIn(developmentSession(role, id));
          void navigate(wanted === "/" ? (role === "instructor" ? "/week" : "/inbox") : wanted,
            { replace: true });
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
