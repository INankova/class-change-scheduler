import { Navigate, Outlet, useLocation } from "react-router";
import SignedInAs from "./SignedInAs";
import { useAccess } from "./access";
import type { WhoIsAsking } from "./access";

export default function RequiresAccess({ role }: { readonly role: WhoIsAsking["role"] }) {
  const { who } = useAccess();
  const where = useLocation();

  if (who === null) {
    return <Navigate to="/sign-in" replace state={{ wanted: where.pathname + where.search }} />;
  }
  if (who.role !== role) {
    return <Navigate to={who.role === "instructor" ? "/week" : "/inbox"} replace />;
  }
  return (
    <>
      <SignedInAs />
      <Outlet />
    </>
  );
}
