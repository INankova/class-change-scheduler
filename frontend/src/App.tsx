import { Navigate, Route, Routes } from "react-router";
import Callback from "./access/Callback";
import RequiresAccess from "./access/RequiresAccess";
import SignIn from "./access/SignIn";
import Delivery from "./screens/Delivery";
import InstructorWeek from "./screens/InstructorWeek";
import MakeUp from "./screens/MakeUp";
import ReportChange from "./screens/ReportChange";
import StudentInbox from "./screens/StudentInbox";
import StudentWeek from "./screens/StudentWeek";
import { useAccess } from "./access/access";

function Start() {
  const { who } = useAccess();
  if (who === null) {
    return <Navigate to="/sign-in" replace />;
  }
  return <Navigate to={who.role === "instructor" ? "/week" : "/inbox"} replace />;
}

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<Start />} />
      <Route path="/sign-in" element={<SignIn />} />
      <Route path="/callback" element={<Callback />} />
      <Route element={<RequiresAccess role="instructor" />}>
        <Route path="/week" element={<InstructorWeek />} />
        <Route path="/sessions/:sessionId/report" element={<ReportChange />} />
        <Route path="/announcements/:announcementId/make-up" element={<MakeUp />} />
        <Route path="/announcements/:announcementId/delivery" element={<Delivery />} />
      </Route>
      <Route element={<RequiresAccess role="student" />}>
        <Route path="/inbox" element={<StudentInbox />} />
        <Route path="/schedule" element={<StudentWeek />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
