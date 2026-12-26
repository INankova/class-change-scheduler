package com.classchange.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeType;
import com.classchange.identity.GroupMembership;
import com.classchange.identity.GroupMembershipRepository;
import com.classchange.identity.Student;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.identity.StudentRepository;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBooking;
import com.classchange.scheduling.RoomBookingRepository;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StudentWeekEndpointTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate THAT_MONDAY = LocalDate.of(2026, 4, 13);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final UUID INSTRUCTOR = UUID.randomUUID();
    private static final UUID ANOTHER_INSTRUCTOR = UUID.randomUUID();

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TermRepository terms;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private ClassSeriesRepository allSeries;

    @Autowired
    private ClassSessionRepository sessions;

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private RoomBookingRepository bookings;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private StudentRepository students;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private final List<UUID> enrolled = new ArrayList<>();
    private final List<String> emails = new ArrayList<>();

    private UUID attending;
    private UUID teaching;
    private UUID termId;
    private UUID buildingId;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        enrolled.clear();
        emails.clear();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification,
                         announcement_journal, change_announcement, class_session, class_series_group,
                         class_series_feature, class_series, course, room_booking, room_feature,
                         room, building_travel, building, academic_calendar, term,
                         group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void theWeekHasSevenDaysAndStopsAtTheSeventh() throws Exception {
        aSessionWith(1);

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY.minusWeeks(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-04-06"))
                .andExpect(jsonPath("$.to").value("2026-04-12"))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[*].hours[*]").isEmpty());

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY.plusWeeks(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[*].hours[*]").isEmpty());
    }

    @Test
    void aCancelledClassStaysOnTheTimetableStruckThrough() throws Exception {
        UUID session = aSessionWith(1);
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session, INSTRUCTOR,
                "Illness", "Sorry about this", false, false));

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].date").value("2026-04-14"))
                .andExpect(jsonPath("$.days[1].hours.length()").value(1))
                .andExpect(jsonPath("$.days[1].hours[0].courseCode").value("DB101"))
                .andExpect(jsonPath("$.days[1].hours[0].localStartTime").value("10:00"))
                .andExpect(jsonPath("$.days[1].hours[0].said").value("Cancelled"))
                .andExpect(jsonPath("$.days[1].hours[0].reason").value("Illness"))
                .andExpect(jsonPath("$.days[1].hours[0].struckThrough").value(true))
                .andExpect(jsonPath("$.days[1].hours[0].noticeId").exists());
    }

    @Test
    void anUntouchedClassIsJustAnHourOnTheTimetable() throws Exception {
        aSessionWith(1);

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].hours[0].said").doesNotExist())
                .andExpect(jsonPath("$.days[1].hours[0].struckThrough").value(false))
                .andExpect(jsonPath("$.days[1].hours[0].noticeId").doesNotExist())
                .andExpect(jsonPath("$.days[1].hours[0].roomCode").value("N-101"));
    }

    @Test
    void aMovedClassIsStruckThroughWhereItWasAndSaysWhereItWent() throws Exception {
        UUID session = aSessionWith(1);
        Instant landsOn = ZonedDateTime.of(LocalDate.of(2026, 4, 16), LocalTime.of(14, 0), SOFIA)
                .toInstant();
        announcements.announce(new AnnounceChange(ChangeType.RESCHEDULE, session, INSTRUCTOR,
                "Room flooded", null, false, false, null, landsOn, null, null));

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].hours[0].said").value("Moved"))
                .andExpect(jsonPath("$.days[1].hours[0].struckThrough").value(true))
                .andExpect(jsonPath("$.days[1].hours[0].movedTo.localDate").value("2026-04-16"))
                .andExpect(jsonPath("$.days[1].hours[0].movedTo.localStartTime").value("14:00"));
    }

    @Test
    void aMakeUpClassCarriesTheHourItMakesUpFor() throws Exception {
        UUID cancelled = aSessionWith(1);
        ZonedDateTime when = ZonedDateTime.of(LocalDate.of(2026, 4, 17), LocalTime.of(14, 0),
                SOFIA);
        UUID makeup = sessions.saveAndFlush(ClassSession.makeupOf(cancelled, teaching, INSTRUCTOR,
                when, when.plusMinutes(90), null)).getId();
        announcements.announce(new AnnounceChange(ChangeType.MAKEUP_SCHEDULED, makeup, INSTRUCTOR,
                "Making up the cancelled hour", null, false, false, null, null, null, cancelled));

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[4].date").value("2026-04-17"))
                .andExpect(jsonPath("$.days[4].hours[0].said").value("Make-up class"))
                .andExpect(jsonPath("$.days[4].hours[0].struckThrough").value(false))
                .andExpect(jsonPath("$.days[4].hours[0].madeUpFor.sessionId")
                        .value(cancelled.toString()))
                .andExpect(jsonPath("$.days[4].hours[0].madeUpFor.courseCode").value("DB101"))
                .andExpect(jsonPath("$.days[4].hours[0].madeUpFor.localDate").value("2026-04-14"));
    }

    @Test
    void twoClassesOfTheirsAtTheSameHourEachNameTheOther() throws Exception {
        aSessionWith(1);
        alsoAttending("MATH201", "Calculus",
                ZonedDateTime.of(LocalDate.of(2026, 4, 14), LocalTime.of(10, 30), SOFIA));

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].hours.length()").value(2))
                .andExpect(jsonPath("$.days[1].hours[0].clashesWith.courseCode").value("MATH201"))
                .andExpect(jsonPath("$.days[1].hours[0].clashesWith.said")
                        .value("Clashes with MATH201"))
                .andExpect(jsonPath("$.days[1].hours[1].clashesWith.courseCode").value("DB101"));
    }

    @Test
    void aCancelledClassIsNoLongerInTheWayOfAnything() throws Exception {
        UUID session = aSessionWith(1);
        alsoAttending("MATH201", "Calculus",
                ZonedDateTime.of(LocalDate.of(2026, 4, 14), LocalTime.of(10, 30), SOFIA));
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session, INSTRUCTOR,
                "Illness", null, false, false));

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].hours[0].struckThrough").value(true))
                .andExpect(jsonPath("$.days[1].hours[0].clashesWith").doesNotExist())
                .andExpect(jsonPath("$.days[1].hours[1].courseCode").value("MATH201"))
                .andExpect(jsonPath("$.days[1].hours[1].clashesWith").doesNotExist());
    }

    @Test
    void aChangeTheStudentHasNotBeenToldAboutIsNotOnTheirWeekYet() throws Exception {
        UUID session = aSessionWith(1);
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session, INSTRUCTOR,
                "Illness", null, true, false));

        mvc.perform(week(enrolled.getFirst(), THAT_MONDAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].hours.length()").value(1))
                .andExpect(jsonPath("$.days[1].hours[0].said").doesNotExist())
                .andExpect(jsonPath("$.days[1].hours[0].struckThrough").value(false));
    }

    @Test
    void theWeekNeverSaysWhoElseWasToldOrHowManyHaveRead() throws Exception {
        UUID session = aSessionWith(2);
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session, INSTRUCTOR,
                "Illness", null, false, false));

        String body = mvc.perform(week(enrolled.getFirst(), THAT_MONDAY))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("Cancelled");
        assertThat(body).doesNotContain(emails.get(1));
        assertThat(body).doesNotContain(enrolled.get(1).toString());
        assertThat(body).doesNotContain(INSTRUCTOR.toString());
        assertThat(body).doesNotContain("told", "read", "unreachable", "heard");
    }

    @Test
    void theNoticeOnTheRowIsTheStudentsOwn() throws Exception {
        UUID session = aSessionWith(2);
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session, INSTRUCTOR,
                "Illness", null, false, false));

        for (UUID studentId : enrolled) {
            mvc.perform(week(studentId, THAT_MONDAY))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.days[1].hours[0].noticeId").value(theirFirstNotice(studentId)));
        }
    }

    @Test
    void anotherStudentsWeekIsTheirOwn() throws Exception {
        aSessionWith(1);
        UUID stranger = students.saveAndFlush(new Student("stranger@example.edu")).getId();

        mvc.perform(week(stranger, THAT_MONDAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].hours.length()").value(0));
    }

    private String theirFirstNotice(UUID studentId) throws Exception {
        String inbox = mvc.perform(get("/api/notifications").header("X-Student-Id", studentId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(inbox, "$.items[0].id");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder week(
            UUID studentId, LocalDate from) {
        return get("/api/students/me/week")
                .header("X-Student-Id", studentId)
                .param("from", from.toString());
    }

    private void alsoAttending(String code, String title, ZonedDateTime start) {
        UUID roomId = rooms.saveAndFlush(new Room(code + "-room", buildingId, 40, Set.of()))
                .getId();
        UUID courseId = courses.saveAndFlush(new Course(code, title)).getId();
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, ANOTHER_INSTRUCTOR,
                termId, start.getDayOfWeek(), start.toLocalTime(), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(attending)), Set.of())).getId();
        sessions.saveAndFlush(new ClassSession(seriesId, ANOTHER_INSTRUCTOR, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED));
    }

    private UUID aSessionWith(int studentCount) {
        termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        attending = group.getId();
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
            enrolled.add(student.getId());
            emails.add(student.getEmail());
        }
        memberships.flush();

        buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        UUID roomId = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        teaching = allSeries.saveAndFlush(new ClassSeries(courseId, INSTRUCTOR, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        UUID bookingId = bookings.saveAndFlush(new RoomBooking(roomId, start.toInstant(),
                start.plusMinutes(90).toInstant())).getId();
        return sessions.saveAndFlush(new ClassSession(teaching, INSTRUCTOR, start,
                start.plusMinutes(90), bookingId, SessionStatus.SCHEDULED)).getId();
    }
}
