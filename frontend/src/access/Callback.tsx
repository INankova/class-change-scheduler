import { useEffect, useState } from "react";
import { useNavigate, useSearchParams } from "react-router";
import { sessionFrom, useAccess } from "./access";
import { SignInFailed, theSignInIsOver, tokenFor, whatWasInFlight } from "./oidc";

export default function Callback() {
  const { signIn } = useAccess();
  const navigate = useNavigate();
  const [asked] = useSearchParams();
  const [failed, setFailed] = useState<string | null>(null);

  useEffect(() => {
    const code = asked.get("code");
    const state = asked.get("state");
    const refused = asked.get("error");
    const wanted = whatWasInFlight()?.wanted ?? "/";
    if (refused !== null) {
      theSignInIsOver();
      setFailed("the university's sign-in turned this away");
      return;
    }
    if (code === null || state === null) {
      setFailed("this address carries no answer from the sign-in");
      return;
    }
    tokenFor(code, state)
      .then((token) => {
        theSignInIsOver();
        signIn(sessionFrom(token));
        void navigate(wanted, { replace: true });
      })
      .catch((e: unknown) => {
        theSignInIsOver();
        setFailed(e instanceof SignInFailed ? e.why : "this sign-in could not be finished");
      });
  }, [asked, navigate, signIn]);

  return (
    <main className="mx-auto flex max-w-md flex-col gap-4 p-8">
      <h1 className="text-2xl font-semibold">Signing you in</h1>
      {failed === null
        ? <p className="text-sm text-slate-600">One moment.</p>
        : (
          <>
            <p className="text-sm text-rose-700">{failed}</p>
            <button
              className="self-start rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white"
              type="button"
              onClick={() => { void navigate("/sign-in", { replace: true }); }}
            >
              Try again
            </button>
          </>
        )}
    </main>
  );
}
