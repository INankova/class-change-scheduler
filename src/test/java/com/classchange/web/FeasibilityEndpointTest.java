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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FeasibilityEndpointTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate TERM_END = LocalDate.of(2026, 6, 5);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final LocalDate A_FREE_WEDNESDAY = LocalDate.of(2026, 3, 4);
    private static final LocalTime THE_HOUR = LocalTime.of(14, 0);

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
    private UUID building;
    private UUID room;
    private UUID theGroup;
    private UUID theSession;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        instructor = null;
        term = null;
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
    }

    @Test
    void anHourWithNothingInTheWayComesBackWithTheRoomsThatAreFree() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-03-04"))
                .andExpect(jsonPath("$.startTime").value("14:00"))
                .andExpect(jsonPath("$.endTime").value("15:30"))
                .andExpect(jsonPath("$.zoneId").value("Europe/Sofia"))
                .andExpect(jsonPath("$.canBeTaken").value(true))
                .andExpect(jsonPath("$.said")
                        .value("Nothing is in the way and everyone can attend."))
                .andExpect(jsonPath("$.inTheWay.length()").value(0))
                .andExpect(jsonPath("$.attendance.canAttend").value(3))
                .andExpect(jsonPath("$.attendance.total").value(3))
                .andExpect(jsonPath("$.rooms[0].code").value("N-101"))
                .andExpect(jsonPath("$.rooms[0].free").value(true))
                .andExpect(jsonPath("$.rooms[0].said").value("40 seats"));
    }

    @Test
    void aDayWithNoTeachingHoursLeftIsAWarningTheInstructorMayOverrule() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theInstructorTeachesAllMorning(A_FREE_WEDNESDAY);

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(true))
                .andExpect(jsonPath("$.said").value("You can still take this hour, "
                        + "but your teaching day is already full — everyone can attend."))
                .andExpect(jsonPath("$.inTheWay[0].kind").value("DAY_FULL"))
                .andExpect(jsonPath("$.inTheWay[0].said")
                        .value("your teaching day is already full"));
    }

    @Test
    void theGroupBeingInAnotherClassIsAWarningTheInstructorMayOverrule() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theGroupSitsInAnotherClass(A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(true))
                .andExpect(jsonPath("$.said")
                        .value("You can still take this hour, but the groups are in another"
                                + " class — everyone can attend."))
                .andExpect(jsonPath("$.inTheWay[0].kind").value("GROUPS"))
                .andExpect(jsonPath("$.inTheWay[0].names[0]").value("CS-2A"));
    }

    @Test
    void theStudentsWhoCannotComeArriveNamedWithTheClassThatKeepsThemAway() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        oneOfThemSingsInTheChoir(A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(true))
                .andExpect(jsonPath("$.attendance.canAttend").value(2))
                .andExpect(jsonPath("$.attendance.total").value(3))
                .andExpect(jsonPath("$.whoCannotAttend.length()").value(1))
                .andExpect(jsonPath("$.whoCannotAttend[0].clashesWith[0]").value("CHOIR"))
                .andExpect(jsonPath("$.said")
                        .value("Nothing is in the way and 2 of 3 students can attend."));
    }

    @Test
    void anHourWhereNoRoomIsFreeCannotBeTaken() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        someoneElseTakes(room, A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(false))
                .andExpect(jsonPath("$.said").value("No room is free then."))
                .andExpect(jsonPath("$.rooms[0].free").value(false))
                .andExpect(jsonPath("$.rooms[0].said").value("taken then"));
    }

    @Test
    void namingARoomThatIsTakenNamesThatRoomRatherThanAllOfThem() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        UUID second = rooms.saveAndFlush(new Room("N-102", building, 40, Set.of())).getId();
        someoneElseTakes(second, A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR))
                .andExpect(jsonPath("$.canBeTaken").value(true));

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR)
                        .param("roomId", second.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(false))
                .andExpect(jsonPath("$.said").value("That room is taken then."))
                .andExpect(jsonPath("$.inTheWay[0].kind").value("ROOM"))
                .andExpect(jsonPath("$.inTheWay[0].names[0]").value("N-102"));
    }

    @Test
    void anHourTheInstructorIsAlreadyTeachingIsARefusalTheDatabaseWouldMakeAnyway()
            throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theInstructorTeachesElsewhere(A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(false))
                .andExpect(jsonPath("$.said").value("You are teaching something else then."));
    }

    @Test
    void anHourBeyondTheWindowIsRefusedWithTheWindowItWouldHaveToBeIn() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(weighing(announcement, LocalDate.of(2026, 5, 20), THE_HOUR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(false))
                .andExpect(jsonPath("$.said")
                        .value("make-up classes are booked between 2026-03-03 and 2026-04-02"))
                .andExpect(jsonPath("$.rooms.length()").value(0))
                .andExpect(jsonPath("$.attendance").doesNotExist());
    }

    @Test
    void aDayTheTermDoesNotTeachIsRefusedWithAReason() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(weighing(announcement, LocalDate.of(2026, 3, 7), THE_HOUR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(false))
                .andExpect(jsonPath("$.said").value("the term does not teach that day"));
    }

    @Test
    void anHourThatWouldRunPastTheTeachingDayIsRefused() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, LocalTime.of(21, 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(false))
                .andExpect(jsonPath("$.said")
                        .value("the class would run past the hours this term teaches"));
    }

    @Test
    void anHourThatWouldSpillPastTheEveningCeilingIsRefused() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, LocalTime.of(20, 15)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(false))
                .andExpect(jsonPath("$.said")
                        .value("the class would run past the hours this term teaches"));
    }

    @Test
    void anEveningHourTheLadderWouldHaveHadToReachForIsStillOfferedByHand() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, LocalTime.of(20, 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(true))
                .andExpect(jsonPath("$.endTime").value("21:30"));
    }

    @Test
    void aTimeThatIsNotTheStartOfASlotIsRefusedWithoutAnError() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, LocalTime.of(14, 17)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canBeTaken").value(false))
                .andExpect(jsonPath("$.said")
                        .value("classes start on the quarter hour between 07:00 and 22:00"));
    }

    @Test
    void weighingAnHourWritesNothingDown() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(weighing(announcement, A_FREE_WEDNESDAY, THE_HOUR))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM makeup_proposal", Integer.class))
                .isZero();
    }

    @Test
    void anotherInstructorsAnnouncementLooksLikeOneThatIsNotThere() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get("/api/announcements/{id}/feasibility", announcement)
                        .header("X-Instructor-Id", UUID.randomUUID())
                        .param("date", A_FREE_WEDNESDAY.toString())
                        .param("startTime", "14:00"))
                .andExpect(status().isNotFound());
    }

    @Test
    void takingAnHourByHandLeavesOneProposalWithTheOneCandidateInIt() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(takingByHand(announcement, A_FREE_WEDNESDAY, THE_HOUR, room))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidateId").exists());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM makeup_proposal", Integer.class))
                .isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM proposal_candidate", Integer.class))
                .isOne();
        assertThat(jdbc.queryForObject(
                "SELECT chosen_by_hand FROM makeup_proposal", Boolean.class)).isTrue();
    }

    @Test
    void anHourTheGroupCannotMakeIsStillConfirmedWhenTheInstructorPickedItKnowingly()
            throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theGroupSitsInAnotherClass(A_FREE_WEDNESDAY, THE_HOUR);

        String taken = mvc.perform(takingByHand(announcement, A_FREE_WEDNESDAY, THE_HOUR, room))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        mvc.perform(post("/api/announcements/{id}/makeup-suggestions/{candidate}/confirm",
                        announcement, com.jayway.jsonpath.JsonPath.read(taken, "$.candidateId"))
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.makeupSessionId").exists());
    }

    @Test
    void aGeneratedCandidateIsStillRefusedWhenTheGroupCannotMakeIt() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        String taken = mvc.perform(takingByHand(announcement, A_FREE_WEDNESDAY, THE_HOUR, room))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        jdbc.update("UPDATE makeup_proposal SET chosen_by_hand = false");
        theGroupSitsInAnotherClass(A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(post("/api/announcements/{id}/makeup-suggestions/{candidate}/confirm",
                        announcement, com.jayway.jsonpath.JsonPath.read(taken, "$.candidateId"))
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.inTheWay[0].kind").value("GROUPS"));
    }

    @Test
    void takingAnHourTheInstructorIsAlreadyTeachingIsRefused() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theInstructorTeachesElsewhere(A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(takingByHand(announcement, A_FREE_WEDNESDAY, THE_HOUR, room))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("you are teaching something else then"));
    }

    @Test
    void anInstructorWhoTookAnotherClassSinceIsAConflictRatherThanADatabaseError()
            throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        String taken = mvc.perform(takingByHand(announcement, A_FREE_WEDNESDAY, THE_HOUR, room))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        theInstructorTeachesElsewhere(A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(post("/api/announcements/{id}/makeup-suggestions/{candidate}/confirm",
                        announcement, com.jayway.jsonpath.JsonPath.read(taken, "$.candidateId"))
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.inTheWay[0].kind").value("INSTRUCTOR"));
    }

    @Test
    void anEveningHourTakenByHandIsStillTheHourAtConfirmation() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        String taken = mvc.perform(takingByHand(announcement, A_FREE_WEDNESDAY,
                        LocalTime.of(20, 0), room))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        mvc.perform(post("/api/announcements/{id}/makeup-suggestions/{candidate}/confirm",
                        announcement, com.jayway.jsonpath.JsonPath.read(taken, "$.candidateId"))
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
                "SELECT local_start_time FROM class_session WHERE status = 'MAKEUP'",
                LocalTime.class)).isEqualTo(LocalTime.of(20, 0));
    }

    @Test
    void takingAnHourWhoseRoomIsAlreadyBookedIsRefused() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        someoneElseTakes(room, A_FREE_WEDNESDAY, THE_HOUR);

        mvc.perform(takingByHand(announcement, A_FREE_WEDNESDAY, THE_HOUR, room))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        "room " + room + " cannot be booked for that hour"));
    }

    @Test
    void takingAnHourOutsideTheWindowIsRefused() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(takingByHand(announcement, LocalDate.of(2026, 5, 20), THE_HOUR, room))
                .andExpect(status().isConflict());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM makeup_proposal", Integer.class))
                .isZero();
    }

    private MockHttpServletRequestBuilder weighing(UUID announcement, LocalDate date,
                                                   LocalTime startTime) {
        return get("/api/announcements/{id}/feasibility", announcement)
                .header("X-Instructor-Id", instructor)
                .param("date", date.toString())
                .param("startTime", startTime.toString());
    }

    private MockHttpServletRequestBuilder takingByHand(UUID announcement, LocalDate date,
                                                       LocalTime startTime, UUID roomId) {
        return post("/api/announcements/{id}/makeup-suggestions/manual", announcement)
                .header("X-Instructor-Id", instructor)
                .contentType(APPLICATION_JSON)
                .content("""
                        {"date":"%s","startTime":"%s","roomId":"%s"}
                        """.formatted(date, startTime, roomId));
    }

    private UUID anAnnouncementAwaitingAMakeup() {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, aSessionWith(3),
                instructor, "Illness", null, true, false)).getId();
    }

    private void someoneElseTakes(UUID takenRoom, LocalDate day, LocalTime hour) {
        ZonedDateTime from = day.atTime(hour).atZone(SOFIA);
        bookings.saveAndFlush(new RoomBooking(takenRoom, from.toInstant(),
                from.plusMinutes(90).toInstant()));
    }

    private void theGroupSitsInAnotherClass(LocalDate day, LocalTime hour) {
        UUID another = instructors.saveAndFlush(new Instructor("other@example.edu", 6)).getId();
        UUID elsewhere = rooms.saveAndFlush(new Room("S-200", building, 40, Set.of())).getId();
        UUID course = courses.saveAndFlush(new Course("OS1", "Operating Systems")).getId();
        UUID series = allSeries.saveAndFlush(new ClassSeries(course, another, term,
                day.getDayOfWeek(), hour, Duration.ofMinutes(90), elsewhere,
                new LinkedHashSet<>(Set.of(theGroup)), Set.of())).getId();
        ZonedDateTime from = day.atTime(hour).atZone(SOFIA);
        sessions.saveAndFlush(new ClassSession(series, another, from, from.plusMinutes(90),
                null, SessionStatus.SCHEDULED));
    }

    private void oneOfThemSingsInTheChoir(LocalDate day, LocalTime hour) {
        StudentGroup choir = groups.saveAndFlush(new StudentGroup("CHOIR", term, 1));
        UUID singer = jdbc.queryForObject("SELECT student_id FROM group_membership "
                + "WHERE group_id = ? ORDER BY student_id LIMIT 1", UUID.class, theGroup);
        memberships.saveAndFlush(new GroupMembership(
                students.findById(singer).orElseThrow(), choir, TERM_START, null));
        memberships.flush();

        UUID conductor = instructors
                .saveAndFlush(new Instructor("conductor@example.edu", 12)).getId();
        UUID chapel = rooms.saveAndFlush(new Room("CHAPEL", building, 10, Set.of())).getId();
        UUID music = courses.saveAndFlush(new Course("MUS1", "Choir")).getId();
        UUID rehearsals = allSeries.saveAndFlush(new ClassSeries(music, conductor, term,
                day.getDayOfWeek(), hour, Duration.ofMinutes(90), chapel,
                new LinkedHashSet<>(Set.of(choir.getId())), Set.of())).getId();
        ZonedDateTime from = day.atTime(hour).atZone(SOFIA);
        sessions.saveAndFlush(new ClassSession(rehearsals, conductor, from, from.plusMinutes(90),
                null, SessionStatus.SCHEDULED));
    }

    private void theInstructorTeachesAllMorning(LocalDate day) {
        UUID others = groups.saveAndFlush(new StudentGroup("CS-4C", term, 10)).getId();
        UUID elsewhere = rooms.saveAndFlush(new Room("S-400", building, 40, Set.of())).getId();
        UUID course = courses.saveAndFlush(new Course("ALG1", "Algorithms")).getId();
        UUID series = allSeries.saveAndFlush(new ClassSeries(course, instructor, term,
                day.getDayOfWeek(), LocalTime.of(8, 0), Duration.ofMinutes(90), elsewhere,
                new LinkedHashSet<>(Set.of(others)), Set.of())).getId();
        for (LocalTime hour : List.of(LocalTime.of(8, 0), LocalTime.of(9, 30),
                LocalTime.of(11, 0), LocalTime.of(12, 30))) {
            ZonedDateTime from = day.atTime(hour).atZone(SOFIA);
            sessions.saveAndFlush(new ClassSession(series, instructor, from,
                    from.plusMinutes(90), null, SessionStatus.SCHEDULED));
        }
    }

    private void theInstructorTeachesElsewhere(LocalDate day, LocalTime hour) {
        UUID other = groups.saveAndFlush(new StudentGroup("CS-3B", term, 10)).getId();
        UUID elsewhere = rooms.saveAndFlush(new Room("S-300", building, 40, Set.of())).getId();
        UUID course = courses.saveAndFlush(new Course("NET1", "Networks")).getId();
        UUID series = allSeries.saveAndFlush(new ClassSeries(course, instructor, term,
                day.getDayOfWeek(), hour, Duration.ofMinutes(90), elsewhere,
                new LinkedHashSet<>(Set.of(other)), Set.of())).getId();
        ZonedDateTime from = day.atTime(hour).atZone(SOFIA);
        sessions.saveAndFlush(new ClassSession(series, instructor, from, from.plusMinutes(90),
                null, SessionStatus.SCHEDULED));
    }

    private UUID aSessionWith(int studentCount) {
        instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
        term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START, TERM_END)).getId();
        building = buildings.saveAndFlush(new Building("NORTH")).getId();
        room = rooms.saveAndFlush(new Room("N-101", building, 40, Set.of())).getId();
        for (LocalDate day = TERM_START; !day.isAfter(TERM_END); day = day.plusDays(1)) {
            calendar.save(new AcademicCalendar(term, day,
                    day.getDayOfWeek().getValue() <= 5 ? DayKind.TEACHING : DayKind.CLOSURE));
        }
        calendar.flush();

        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", term, 30));
        theGroup = group.getId();
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        UUID course = courses.saveAndFlush(new Course("DB1", "Databases")).getId();
        UUID series = allSeries.saveAndFlush(new ClassSeries(course, instructor, term,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();
        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        theSession = sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
        return theSession;
    }
}
