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
import com.classchange.scheduling.RoomFeature;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MakeupSuggestionEndpointTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final LocalDate FIRST_SEARCHABLE_DAY = LocalDate.of(2026, 3, 3);
    private static final LocalDate LAST_OF_THE_NEARER_WEEKS = LocalDate.of(2026, 3, 23);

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
    private UUID tightRoom;
    private UUID plainRoom;
    private UUID theGroup;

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
    void theRankedSlotsComeBackWithTheirBreakdownAndThePolicyThatScoredThem() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown.length()").value(5))
                .andExpect(jsonPath("$.all.length()").value(org.hamcrest.Matchers
                        .greaterThanOrEqualTo(5)))
                .andExpect(jsonPath("$.shown[0].halves.length()").value(1))
                .andExpect(jsonPath("$.shown[0].tier").value("RECOMMENDED"))
                .andExpect(jsonPath("$.shown[0].policyVersion").value(1))
                .andExpect(jsonPath("$.shown[0].preset").value("BALANCED"))
                .andExpect(jsonPath("$.shown[0].breakdown.ATTENDANCE").exists())
                .andExpect(jsonPath("$.shown[0].breakdown.TRAVEL").exists())
                .andExpect(jsonPath("$.limitingFactor").doesNotExist());
    }

    @Test
    void theFiveShownSpreadAcrossDaysRatherThanCrowdingOneMorning() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        String body = mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(distinctDatesIn(body)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void theProposalIsKeptSoTheConfirmationCanFindItLater() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM makeup_proposal WHERE "
                + "announcement_id = ?", Integer.class, announcement)).isOne();
        assertThat(jdbc.queryForObject("SELECT policy_version FROM makeup_proposal WHERE "
                + "announcement_id = ?", Integer.class, announcement)).isOne();
    }

    @Test
    void anotherInstructorsAnnouncementLooksExactlyLikeOneThatDoesNotExist() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        UUID somebodyElse = instructors
                .saveAndFlush(new Instructor("other@example.edu", 6)).getId();

        String forAStranger = mvc.perform(get(url(announcement))
                        .header("X-Instructor-Id", somebodyElse))
                .andExpect(status().isNotFound()).andReturn().getResponse()
                .getContentAsString();
        String forOneThatNeverWas = mvc.perform(get(url(UUID.randomUUID()))
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isNotFound()).andReturn().getResponse()
                .getContentAsString();

        assertThat(withoutTheId(forAStranger))
                .isEqualTo(withoutTheId(forOneThatNeverWas));
    }

    @Test
    void readingSomebodyElsesAnnouncementLeavesNoProposalBehind() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        UUID somebodyElse = instructors
                .saveAndFlush(new Instructor("nosy@example.edu", 6)).getId();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", somebodyElse))
                .andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM makeup_proposal", Integer.class))
                .isZero();
    }

    @Test
    void whenNothingFitsTheReplySaysWhatIsInTheWayInsteadOfAnEmptyList() throws Exception {
        UUID announcement = anAnnouncementWithEveryRoomBookedSolid();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown.length()").value(0))
                .andExpect(jsonPath("$.limitingFactor").exists())
                .andExpect(jsonPath("$.limitingFactor.blockers[0]").value("ROOM"))
                .andExpect(jsonPath("$.nearMisses.length()")
                        .value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.limitingFactor.said")
                        .value(org.hamcrest.Matchers.containsString(
                                "no room of the right size is free")))
                .andExpect(jsonPath("$.nearMisses[0].blockedBy[0].kind").value("ROOM"))
                .andExpect(jsonPath("$.nearMisses[0].blockedBy[0].said")
                        .value("no room of the right size is free"))
                .andExpect(jsonPath("$.nearMisses[0].blockedBy[0].names[0]").value("N-101"))
                .andExpect(jsonPath("$.nearMisses[0].blockedBy[0].what[0]").exists())
                .andExpect(jsonPath("$.relaxationsApplied.length()")
                        .value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.relaxationsApplied[0].said").isString());
    }

    @Test
    void aFruitlessSearchLeavesNoProposalToConfirm() throws Exception {
        UUID announcement = anAnnouncementWithEveryRoomBookedSolid();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM makeup_proposal", Integer.class))
                .isZero();
    }

    @Test
    void thePresetAskedForIsThePresetThatScores() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get(url(announcement) + "?preset=BEST_ATTENDANCE")
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown[0].preset").value("BEST_ATTENDANCE"));
        assertThat(jdbc.queryForObject("SELECT preset FROM makeup_proposal WHERE "
                + "announcement_id = ?", String.class, announcement))
                .isEqualTo("BEST_ATTENDANCE");
    }

    @Test
    void aSecondAskReplacesNothingAndLeavesBothProposalsOnRecord() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor));
        testClock.advance(Duration.ofMinutes(5));
        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM makeup_proposal WHERE "
                + "announcement_id = ?", Integer.class, announcement)).isEqualTo(2);
    }

    @Test
    void aLongerWindowIsClimbedToOnlyWhenTheNearerWeeksAreFull() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theRoomIsTakenFrom(FIRST_SEARCHABLE_DAY, LAST_OF_THE_NEARER_WEEKS,
                LocalTime.of(7, 0), LocalTime.of(22, 0));

        String rescued = mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown.length()")
                        .value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.relaxationsApplied.length()").value(1))
                .andExpect(jsonPath("$.relaxationsApplied[0].kind").value("LONGER_WINDOW"))
                .andExpect(jsonPath("$.relaxationsApplied[0].said")
                        .value("looked further ahead than usual"))
                .andReturn().getResponse().getContentAsString();

        assertThat(datesIn(rescued)).isNotEmpty().allSatisfy(day ->
                assertThat(LocalDate.parse(day)).isAfter(LAST_OF_THE_NEARER_WEEKS));
    }

    @Test
    void theEveningIsReachedForOnlyWhenTheTeachingDayIsFull() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theRoomIsTakenFrom(TERM_START, TERM_START.plusDays(70),
                LocalTime.of(7, 0), LocalTime.of(20, 0));

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown.length()")
                        .value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.relaxationsApplied.length()").value(2))
                .andExpect(jsonPath("$.relaxationsApplied[*].kind")
                        .value(org.hamcrest.Matchers.containsInAnyOrder(
                                "LONGER_WINDOW", "LATER_TEACHING_HOURS")))
                .andExpect(jsonPath("$.shown[0].halves[0].startsAt").value("20:00"));
    }

    @Test
    void theOnlyRoomBeingTooSmallForEveryoneIsWhatR4IsFor() throws Exception {
        UUID announcement = anAnnouncementWhereTenOfThirtyAreAlwaysElsewhere();

        String rescued = mvc.perform(get(url(announcement))
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown.length()")
                        .value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.relaxationsApplied[*].kind")
                        .value(org.hamcrest.Matchers.hasItem(
                                "CAPACITY_FOR_THOSE_WHO_CAN_COME")))
                .andReturn().getResponse().getContentAsString();

        assertThat(roomsIn(rescued)).containsExactly(tightRoom);
    }

    @Test
    void theOnlyRoomWithThePreferredFittingBeingBookedIsWhatR5IsFor() throws Exception {
        UUID announcement = anAnnouncementWhoseOnlyEquippedRoomIsBookedSolid();

        String rescued = mvc.perform(get(url(announcement))
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown.length()")
                        .value(org.hamcrest.Matchers.greaterThan(0)))
                .andExpect(jsonPath("$.relaxationsApplied[*].kind")
                        .value(org.hamcrest.Matchers.hasItem("ONLY_REQUIRED_FEATURES")))
                .andReturn().getResponse().getContentAsString();

        assertThat(roomsIn(rescued)).containsExactly(plainRoom);
    }

    @Test
    void aCardCarriesEverythingTheScreenShowsWithoutAskingAgain() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        String body = mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown[0].halves[0].roomCode").value("N-101"))
                .andExpect(jsonPath("$.shown[0].attendance.canAttend").value(3))
                .andExpect(jsonPath("$.shown[0].attendance.total").value(3))
                .andExpect(jsonPath("$.shown[0].reasons.length()").value(2))
                .andExpect(jsonPath("$.shown[0].whoCannotAttend.length()").value(0))
                .andReturn().getResponse().getContentAsString();

        assertThat(halfLengthsIn(body)).isNotEmpty().allMatch(Duration.ofMinutes(90)::equals);
        assertThat(anchorsIn(body)).isNotEmpty().allSatisfy(anchor -> assertThat(anchor.said())
                .isEqualTo(saidOf(WELL_AHEAD.atZone(SOFIA).toLocalDate(), anchor.date())));
    }

    @Test
    void theStudentsWhoCannotComeArriveNamedWithTheClassThatKeepsThemAway() throws Exception {
        UUID announcement = anAnnouncementWhereTenOfThirtyAreAlwaysElsewhere();
        jdbc.update("""
                UPDATE student SET display_name = 'Novak, J.' WHERE id IN
                    (SELECT student_id FROM group_membership WHERE group_id =
                        (SELECT id FROM student_group WHERE code = 'CHOIR'))
                """);

        mvc.perform(get(url(announcement)).header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown[0].attendance.canAttend").value(20))
                .andExpect(jsonPath("$.shown[0].attendance.total").value(30))
                .andExpect(jsonPath("$.shown[0].whoCannotAttend.length()").value(10))
                .andExpect(jsonPath("$.shown[0].whoCannotAttend[0].name").value("Novak, J."))
                .andExpect(jsonPath("$.shown[0].whoCannotAttend[0].clashesWith[0]")
                        .value("CHOIR"))
                .andExpect(jsonPath("$.all[0].whoCannotAttend").doesNotExist());
    }

    private record Anchor(LocalDate date, String said) {
    }

    private static List<Duration> halfLengthsIn(String body) {
        List<Duration> lengths = new java.util.ArrayList<>();
        java.util.regex.Matcher halves = java.util.regex.Pattern
                .compile("\"startsAt\":\"(\\d\\d:\\d\\d(:\\d\\d)?)\",\"endsAt\":\"(\\d\\d:\\d\\d(:\\d\\d)?)\"")
                .matcher(body);
        while (halves.find()) {
            lengths.add(Duration.between(LocalTime.parse(halves.group(1)),
                    LocalTime.parse(halves.group(3))));
        }
        return lengths;
    }

    private static List<Anchor> anchorsIn(String body) {
        List<Anchor> anchors = new java.util.ArrayList<>();
        java.util.regex.Matcher said = java.util.regex.Pattern
                .compile("\"date\":\"(\\d{4}-\\d\\d-\\d\\d)\".*?\"relativeToOriginal\":\"([^\"]+)\"")
                .matcher(body);
        while (said.find()) {
            anchors.add(new Anchor(LocalDate.parse(said.group(1)), said.group(2)));
        }
        return anchors;
    }

    private static String saidOf(LocalDate original, LocalDate candidate) {
        long days = java.time.temporal.ChronoUnit.DAYS.between(original, candidate);
        if (days == 0) {
            return "the same day";
        }
        if (Math.abs(days) == 1) {
            return days > 0 ? "1 day later" : "1 day earlier";
        }
        return days > 0 ? days + " days later" : -days + " days earlier";
    }

    @Test
    void theIdOnACardIsTheOneConfirmAccepts() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();

        String offered = mvc.perform(get(url(announcement))
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shown[0].candidateId").exists())
                .andExpect(jsonPath("$.all[0].candidateId").exists())
                .andReturn().getResponse().getContentAsString();

        mvc.perform(post(url(announcement) + "/" + candidateOn(offered) + "/confirm")
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.makeupSessionId").exists());
    }

    private static String candidateOn(String body) {
        java.util.regex.Matcher first = java.util.regex.Pattern
                .compile("\"candidateId\":\"([0-9a-f-]{36})\"").matcher(body);
        assertThat(first.find()).isTrue();
        return first.group(1);
    }

    private static String url(UUID announcement) {
        return "/api/announcements/" + announcement + "/makeup-suggestions";
    }

    private static String withoutTheId(String body) {
        return body.replaceAll("[0-9a-f-]{36}", "ID");
    }

    private static int distinctDatesIn(String body) {
        return datesIn(body).size();
    }

    private static Set<String> datesIn(String body) {
        Set<String> dates = new LinkedHashSet<>();
        java.util.regex.Matcher found = java.util.regex.Pattern
                .compile("\"date\":\"(\\d{4}-\\d{2}-\\d{2})\"").matcher(body);
        while (found.find()) {
            dates.add(found.group(1));
        }
        return dates;
    }

    private UUID anAnnouncementAwaitingAMakeup() {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(3), instructor, "Illness", null, true, false)).getId();
    }

    private UUID anAnnouncementWithEveryRoomBookedSolid() {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theRoomIsTakenFrom(TERM_START, TERM_START.plusDays(70),
                LocalTime.of(7, 0), LocalTime.of(22, 0));
        return announcement;
    }

    private void theRoomIsTakenFrom(LocalDate from, LocalDate until,
                                    LocalTime opens, LocalTime closes) {
        for (LocalDate day = from; !day.isAfter(until); day = day.plusDays(1)) {
            ZonedDateTime taken = day.atTime(opens).atZone(SOFIA);
            bookings.saveAndFlush(new RoomBooking(room, taken.toInstant(),
                    day.atTime(closes).atZone(SOFIA).toInstant()));
        }
        bookings.flush();
    }

    private void everyTeachingDayOfTheTerm() {
        for (LocalDate day = TERM_START; !day.isAfter(LocalDate.of(2026, 6, 5));
                day = day.plusDays(1)) {
            calendar.save(new AcademicCalendar(term, day,
                    day.getDayOfWeek().getValue() <= 5 ? DayKind.TEACHING : DayKind.CLOSURE));
        }
        calendar.flush();
    }

    private UUID anAnnouncementWhereTenOfThirtyAreAlwaysElsewhere() {
        UUID session = aSessionWith(30);
        jdbc.update("UPDATE room SET capacity = 25 WHERE id = ?", room);
        tightRoom = room;
        theChoirRehearsesEveryDay(10);
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                session, instructor, "Illness", null, true, false)).getId();
    }

    private UUID anAnnouncementWhoseOnlyEquippedRoomIsBookedSolid() {
        UUID session = aSessionWith(3);
        plainRoom = rooms.saveAndFlush(new Room("N-102", jdbc.queryForObject(
                "SELECT id FROM building LIMIT 1", UUID.class), 40, Set.of())).getId();
        jdbc.update("INSERT INTO room_feature (room_id, feature) VALUES (?, 'PROJECTOR')", room);
        ClassSeries taught = allSeries.findById(sessions.findById(session).orElseThrow()
                .getSeriesId()).orElseThrow();
        taught.prefers(Set.of(RoomFeature.PROJECTOR));
        allSeries.saveAndFlush(taught);
        theRoomIsTakenFrom(TERM_START, TERM_START.plusDays(70),
                LocalTime.of(7, 0), LocalTime.of(22, 0));
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                session, instructor, "Illness", null, true, false)).getId();
    }

    private void theChoirRehearsesEveryDay(int howMany) {
        StudentGroup choir = groups.saveAndFlush(new StudentGroup("CHOIR", term, howMany));
        for (UUID student : jdbc.queryForList("SELECT student_id FROM group_membership "
                + "WHERE group_id = ? ORDER BY student_id LIMIT ?", UUID.class,
                theGroup, howMany)) {
            memberships.saveAndFlush(new GroupMembership(
                    students.findById(student).orElseThrow(), choir, TERM_START, null));
        }
        memberships.flush();

        UUID chapel = rooms.saveAndFlush(new Room("CHAPEL", jdbc.queryForObject(
                "SELECT id FROM building LIMIT 1", UUID.class), 10, Set.of())).getId();
        UUID conductor = instructors
                .saveAndFlush(new Instructor("conductor@example.edu", 12)).getId();
        UUID music = courses.saveAndFlush(new Course("MUS1", "Choir")).getId();
        UUID rehearsals = allSeries.saveAndFlush(new ClassSeries(music, conductor, term,
                DayOfWeek.MONDAY, LocalTime.of(7, 0), Duration.ofMinutes(900), chapel,
                new LinkedHashSet<>(Set.of(choir.getId())), Set.of())).getId();
        for (LocalDate day = TERM_START; !day.isAfter(TERM_START.plusDays(70));
                day = day.plusDays(1)) {
            ZonedDateTime from = day.atTime(7, 0).atZone(SOFIA);
            sessions.save(new ClassSession(rehearsals, conductor, from,
                    day.atTime(22, 0).atZone(SOFIA), null, SessionStatus.SCHEDULED));
        }
        sessions.flush();
    }

    private Set<UUID> roomsIn(String body) {
        Set<UUID> found = new LinkedHashSet<>();
        java.util.regex.Matcher rooms = java.util.regex.Pattern
                .compile("\"roomId\":\"([0-9a-f-]{36})\"").matcher(body);
        while (rooms.find()) {
            found.add(UUID.fromString(rooms.group(1)));
        }
        return found;
    }

    private UUID aSessionWith(int studentCount) {
        if (instructor == null) {
            instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
            term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                    LocalDate.of(2026, 6, 5))).getId();
            UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
            room = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
            everyTeachingDayOfTheTerm();
        }
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", term, 30));
        theGroup = group.getId();
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        Course course = courses.saveAndFlush(new Course("DB1", "Databases"));
        UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
