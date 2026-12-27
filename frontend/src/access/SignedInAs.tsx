import { useNavigate } from "react-router";
import { useAccess } from "./access";

export default function SignedInAs() {
  const { who, signOut } = useAccess();
  const navigate = useNavigate();

  if (who === null) {
    return null;
  }

  return (
    <div className="flex items-center justify-end gap-3 border-b border-slate-200 px-6 py-2
                    text-sm text-slate-600">
      <span>Signed in as {who.role}</span>
      <button
        className="rounded-md border border-slate-300 px-3 py-1 font-medium text-slate-900"
        type="button"
        onClick={() => {
          signOut();
          void navigate("/sign-in", { replace: true });
        }}
      >
        Sign out
      </button>
    </div>
  );
}
