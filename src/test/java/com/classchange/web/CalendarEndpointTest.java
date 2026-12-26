package com.classchange.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeType;
import com.classchange.identity.GroupMembership;
import com.classchange.identity.GroupMembershipRepository;
import com.classchange.identity.Instructor;
import com.classchange.identity.InstructorRepository;
import com.classchange.identity.Student;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.identity.StudentRepository;
import com.classchange.scheduling.AcademicCalendar;
import com.classchange.scheduling.AcademicCalendarRepository;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.DayKind;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CalendarEndpointTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate TERM_END = LocalDate.of(2026, 6, 5);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final LocalDate MONDAY = LocalDate.of(2026, 3, 2);
    private static final LocalDate SUNDAY = LocalDate.of(2026, 3, 8);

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
    private AcademicCalendarRepository calendar;

    @Autowired
    private StudentRepository students;

    @Autowired
    private InstructorRepository instructors;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private UUID instructor;
    private UUID term;
    private UUID room;
    private UUID course;
    private UUID theGroup;
    private UUID theOtherGroup;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification,
                         announcement_journal, change_announcement, class_session, class_series_group,
                         class_series_feature, class_series_preferred_feature, class_series,
                         course, room_booking, room_feature,
                         room, building_travel, building, academic_calendar, term,
                         group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
        instructor = null;
    }

    @Test
    void theOverlayCarriesTheInstructorsCalendarAndOneForEveryAffectedGroup() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theInstructorTeachesSomethingElse(LocalDate.of(2026, 3, 4), LocalTime.of(13, 0));
        theGroupSitsInAnotherClass(LocalDate.of(2026, 3, 5), LocalTime.of(9, 0));

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calendars.length()").value(2))
                .andExpect(jsonPath("$.calendars[0].kind").value("INSTRUCTOR"))
                .andExpect(jsonPath("$.calendars[0].name").value("Your classes"))
                .andExpect(jsonPath("$.calendars[1].kind").value("GROUP"))
                .andExpect(jsonPath("$.calendars[1].name").value("CS-2A"))
                .andExpect(jsonPath("$.calendars[1].headcount").value(3));
    }

    @Test
    void aBusyStretchComesBackAsOneRunWithItsStartAndEnd() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theInstructorTeachesSomethingElse(LocalDate.of(2026, 3, 4), LocalTime.of(13, 0));

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calendars[0].busy.length()").value(1))
                .andExpect(jsonPath("$.calendars[0].busy[0].date").value("2026-03-04"))
                .andExpect(jsonPath("$.calendars[0].busy[0].startsAt").value("13:00"))
                .andExpect(jsonPath("$.calendars[0].busy[0].endsAt").value("14:30"));
    }

    @Test
    void theTimeZoneIsSpeltOutRatherThanLeftToTheReaderToGuess() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campusZone").value("Europe/Sofia"))
                .andExpect(jsonPath("$.zoneSaid").value("Europe/Sofia (EET)"));
    }

    @Test
    void aWindowThatCrossesTheClockChangeSaysBothAbbreviations() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get("/api/announcements/" + announcement + "/calendars")
                        .param("from", "2026-03-26").param("to", "2026-04-01")
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zoneSaid").value("Europe/Sofia (EET then EEST)"));
    }

    @Test
    void theTeachingHoursComeBackSoThatClosedTimeIsNotDrawnAsFree() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days.length()").value(5))
                .andExpect(jsonPath("$.days[0]").value("2026-03-02"))
                .andExpect(jsonPath("$.teachingHours.length()").value(5))
                .andExpect(jsonPath("$.teachingHours[0].date").value("2026-03-02"));
    }

    @Test
    void anotherInstructorsAnnouncementIsNotTheirsToOverlay() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        UUID someoneElse = instructors
                .saveAndFlush(new Instructor("other@example.edu", 6)).getId();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", someoneElse))
                .andExpect(status().isNotFound());
    }

    @Test
    void awindowWiderThanAFortnightIsRefusedRatherThanQuietlyLoadingATerm() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get("/api/announcements/" + announcement + "/calendars")
                        .param("from", "2026-03-02").param("to", "2026-04-02")
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("an overlay covers at most 14 days, not 32"));
    }

    private String url(UUID announcement) {
        return "/api/announcements/" + announcement + "/calendars?from=" + MONDAY
                + "&to=" + SUNDAY;
    }

    private UUID anAnnouncementAwaitingAMakeup() {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(3), instructor, "Illness", null, true, false)).getId();
    }

    private void theInstructorTeachesSomethingElse(LocalDate day, LocalTime at) {
        UUID series = allSeries.saveAndFlush(new ClassSeries(course, instructor, term,
                day.getDayOfWeek(), at, Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(theOtherGroup)), Set.of())).getId();
        ZonedDateTime start = day.atTime(at).atZone(SOFIA);
        sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), bookingAt(start), SessionStatus.SCHEDULED));
    }

    private void theGroupSitsInAnotherClass(LocalDate day, LocalTime at) {
        UUID someoneElse = instructors
                .saveAndFlush(new Instructor("colleague@example.edu", 6)).getId();
        UUID series = allSeries.saveAndFlush(new ClassSeries(course, someoneElse, term,
                day.getDayOfWeek(), at, Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(theGroup)), Set.of())).getId();
        ZonedDateTime start = day.atTime(at).atZone(SOFIA);
        sessions.saveAndFlush(new ClassSession(series, someoneElse, start,
                start.plusMinutes(90), bookingAt(start), SessionStatus.SCHEDULED));
    }

    private UUID bookingAt(ZonedDateTime start) {
        return bookings.saveAndFlush(new RoomBooking(room, start.toInstant(),
                start.plusMinutes(90).toInstant())).getId();
    }

    private UUID aSessionWith(int studentCount) {
        if (instructor == null) {
            instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
            term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START, TERM_END)).getId();
            UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
            room = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
            course = courses.saveAndFlush(new Course("DB1", "Databases")).getId();
            theOtherGroup = groups.saveAndFlush(new StudentGroup("CS-3B", term, 20)).getId();
            everyTeachingDayOfTheTerm();
        }
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", term, 30));
        theGroup = group.getId();
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        UUID series = allSeries.saveAndFlush(new ClassSeries(course, instructor, term,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    private void everyTeachingDayOfTheTerm() {
        for (LocalDate day = TERM_START; !day.isAfter(TERM_END); day = day.plusDays(1)) {
            calendar.save(new AcademicCalendar(term, day,
                    day.getDayOfWeek().getValue() <= 5 ? DayKind.TEACHING : DayKind.CLOSURE));
        }
        calendar.flush();
    }
}
