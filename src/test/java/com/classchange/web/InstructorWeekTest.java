package com.classchange.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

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
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InstructorWeekTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final String WEEK = "/api/instructors/me/week";
    private static final String INSTRUCTOR_HEADER = "X-Instructor-Id";

    private final UUID instructor = UUID.randomUUID();
    private final UUID anotherInstructor = UUID.randomUUID();

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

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
    private BuildingRepository buildings;

    @Autowired
    private StudentRepository students;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private UUID seriesId;
    private UUID roomId;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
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
    void anEmptyWeekStillHasSevenDays() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-16").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-03-16"))
                .andExpect(jsonPath("$.to").value("2026-03-22"))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[0].date").value("2026-03-16"))
                .andExpect(jsonPath("$.days[6].date").value("2026-03-22"))
                .andExpect(jsonPath("$.days[*].sessions[*]").isEmpty());
    }

    @Test
    void everySessionCarriesTheInstantTheLocalTimeAndTheZone() throws Exception {
        givenACourseAndSeries();
        scheduledAt(LocalDate.of(2026, 3, 17), LocalTime.of(10, 0));

        mvc.perform(get(WEEK).param("from", "2026-03-16").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].sessions.length()").value(1))
                .andExpect(jsonPath("$.days[1].sessions[0].startsAt").value("2026-03-17T08:00:00Z"))
                .andExpect(jsonPath("$.days[1].sessions[0].endsAt").value("2026-03-17T09:30:00Z"))
                .andExpect(jsonPath("$.days[1].sessions[0].localDate").value("2026-03-17"))
                .andExpect(jsonPath("$.days[1].sessions[0].localStartTime").value("10:00"))
                .andExpect(jsonPath("$.days[1].sessions[0].localEndTime").value("11:30"))
                .andExpect(jsonPath("$.days[1].sessions[0].zoneId").value("Europe/Sofia"))
                .andExpect(jsonPath("$.days[1].sessions[0].courseCode").value("DB101"))
                .andExpect(jsonPath("$.days[1].sessions[0].courseTitle").value("Databases"))
                .andExpect(jsonPath("$.days[1].sessions[0].status").value("SCHEDULED"));
    }

    @Test
    void localTimeHoldsStillAcrossTheSpringTransitionWhileTheInstantMoves() throws Exception {
        givenACourseAndSeries();
        scheduledAt(LocalDate.of(2026, 3, 24), LocalTime.of(10, 0));
        scheduledAt(LocalDate.of(2026, 3, 31), LocalTime.of(10, 0));

        mvc.perform(get(WEEK).param("from", "2026-03-23").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].localStartTime").value("10:00"))
                .andExpect(jsonPath("$.days[1].sessions[0].startsAt").value("2026-03-24T08:00:00Z"));

        mvc.perform(get(WEEK).param("from", "2026-03-30").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].localStartTime").value("10:00"))
                .andExpect(jsonPath("$.days[1].sessions[0].startsAt").value("2026-03-31T07:00:00Z"));
    }

    @Test
    void aCancelledSessionIsStillPartOfTheWeek() throws Exception {
        givenACourseAndSeries();
        scheduledAt(LocalDate.of(2026, 3, 17), LocalTime.of(10, 0));
        cancelledAt(LocalDate.of(2026, 3, 19), LocalTime.of(14, 0));

        mvc.perform(get(WEEK).param("from", "2026-03-16").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$.days[3].sessions.length()").value(1))
                .andExpect(jsonPath("$.days[3].sessions[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.days[3].sessions[0].localStartTime").value("14:00"));
    }

    @Test
    void theEighthDayBelongsToTheNextWeek() throws Exception {
        givenACourseAndSeries();
        scheduledAt(LocalDate.of(2026, 3, 22), LocalTime.of(10, 0));
        scheduledAt(LocalDate.of(2026, 3, 23), LocalTime.of(10, 0));

        mvc.perform(get(WEEK).param("from", "2026-03-16").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[6].sessions.length()").value(1))
                .andExpect(jsonPath("$.days[*].sessions.length()", org.hamcrest.Matchers.hasItem(1)))
                .andExpect(jsonPath("$.to").value("2026-03-22"));
    }

    @Test
    void oneInstructorNeverSeesAnotherSchedule() throws Exception {
        givenACourseAndSeries();
        scheduledAt(LocalDate.of(2026, 3, 17), LocalTime.of(10, 0));

        mvc.perform(get(WEEK).param("from", "2026-03-16").header(INSTRUCTOR_HEADER, anotherInstructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[*].sessions[*]").isEmpty());
    }

    @Test
    void theRoomShowsUpWhenTheSessionHasOne() throws Exception {
        givenACourseAndSeries();
        ZonedDateTime start = ZonedDateTime.of(LocalDate.of(2026, 3, 17), LocalTime.of(10, 0), SOFIA);
        UUID bookingId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO room_booking (id, room_id, starts_at, ends_at, status)
                VALUES (?, ?, ?, ?, 'ACTIVE')
                """, bookingId, roomId, java.sql.Timestamp.from(start.toInstant()),
                java.sql.Timestamp.from(start.plusMinutes(90).toInstant()));
        sessions.saveAndFlush(new ClassSession(seriesId, instructor, start, start.plusMinutes(90),
                bookingId, SessionStatus.SCHEDULED));

        mvc.perform(get(WEEK).param("from", "2026-03-16").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].roomCode").value("N-101"));
    }

    @Test
    void aRequestWithoutAnInstructorIsRefused() throws Exception {
        mvc.perform(get(WEEK).param("from", "2026-03-16"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theOpenApiSchemaDescribesTheWeekEndpoint() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.paths['/api/instructors/me/week']").exists());
    }

    @Test
    void aSessionNobodyAnnouncedAnythingAboutCarriesNoBadge() throws Exception {
        givenACourseAndSeries();
        scheduledAt(LocalDate.of(2026, 3, 17), LocalTime.of(10, 0));

        mvc.perform(get(WEEK).param("from", "2026-03-16").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].change").doesNotExist());
    }

    @Test
    void anAnnouncedClassSaysWhatHappenedAndHowFarTheWordHasGot() throws Exception {
        UUID session = aSessionWithStudents(2);
        announce(session);

        mvc.perform(get(WEEK).param("from", "2026-04-13").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[1].sessions[0].change.said").value("Cancelled"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.type").value("CANCELLATION"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.reason").value("Illness"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.awaitingMakeup").value(false))
                .andExpect(jsonPath("$.days[1].sessions[0].change.announcementId").exists())
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.heard")
                        .value("NOBODY_YET"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.said")
                        .value("Nobody has opened it yet"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.told").value(2))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.read").value(0));
    }

    @Test
    void theBadgeCountsHowManyHaveOpenedItAndSaysSoInWords() throws Exception {
        UUID session = aSessionWithStudents(3);
        String announcement = announce(session);

        oneHasOpenedIt(announcement);
        mvc.perform(get(WEEK).param("from", "2026-04-13").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.heard").value("SOME"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.said")
                        .value("1 of 3 have opened it"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.read").value(1));

        everyoneHasOpenedIt(announcement);
        mvc.perform(get(WEEK).param("from", "2026-04-13").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.heard")
                        .value("EVERYONE"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.said")
                        .value("All 3 have opened it"));
    }

    @Test
    void mailThatCouldNotBeDeliveredOutranksTheReadingCount() throws Exception {
        UUID session = aSessionWithStudents(2);
        String announcement = announce(session);
        everyoneHasOpenedIt(announcement);

        oneLetterCameBack(announcement);

        mvc.perform(get(WEEK).param("from", "2026-04-13").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.heard").value("TROUBLE"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.said")
                        .value("1 of 2 could not be emailed"))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.unreachable").value(1))
                .andExpect(jsonPath("$.days[1].sessions[0].change.notified.read").value(2));
    }

    @Test
    void aWithdrawnAnnouncementLeavesTheHourWithoutABadge() throws Exception {
        UUID session = aSessionWithStudents(2);
        String announcement = announce(session);

        mvc.perform(post("/api/announcements/{id}/withdraw", announcement)
                        .header(INSTRUCTOR_HEADER, instructor))
                .andExpect(status().isNoContent());

        mvc.perform(get(WEEK).param("from", "2026-04-13").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].change").doesNotExist());
    }

    @Test
    void aClassWaitingForAMakeupSaysSoOnTheHourItReplaces() throws Exception {
        UUID session = aSessionWithStudents(2);
        announceAskingForAMakeup(session);

        mvc.perform(get(WEEK).param("from", "2026-04-13").header(INSTRUCTOR_HEADER, instructor))
                .andExpect(jsonPath("$.days[1].sessions[0].change.awaitingMakeup").value(true));
    }

    @Test
    void oneSessionCanBeReadOnItsOwnSoTheFormOpensFromItsAddress() throws Exception {
        UUID session = aSessionWithStudents(2);

        mvc.perform(get("/api/sessions/{id}", session).header(INSTRUCTOR_HEADER, instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(session.toString()))
                .andExpect(jsonPath("$.courseCode").value("DB101"))
                .andExpect(jsonPath("$.courseTitle").value("Databases"))
                .andExpect(jsonPath("$.localDate").value("2026-04-14"))
                .andExpect(jsonPath("$.localStartTime").value("10:00"))
                .andExpect(jsonPath("$.localEndTime").value("11:30"))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.change").doesNotExist());
    }

    @Test
    void oneSessionReadsTheSameWhetherItComesAloneOrInTheWeek() throws Exception {
        UUID session = aSessionWithStudents(2);
        announce(session);

        String alone = mvc.perform(get("/api/sessions/{id}", session)
                        .header(INSTRUCTOR_HEADER, instructor))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String inTheWeek = com.jayway.jsonpath.JsonPath.parse(
                        mvc.perform(get(WEEK).param("from", "2026-04-13")
                                        .header(INSTRUCTOR_HEADER, instructor))
                                .andReturn().getResponse().getContentAsString())
                .read("$.days[1].sessions[0]").toString();

        assertThat(com.jayway.jsonpath.JsonPath.parse(alone).json().toString())
                .isEqualTo(inTheWeek);
    }

    @Test
    void anotherInstructorsSessionIsNotThereToRead() throws Exception {
        UUID session = aSessionWithStudents(2);

        mvc.perform(get("/api/sessions/{id}", session)
                        .header(INSTRUCTOR_HEADER, anotherInstructor))
                .andExpect(status().isNotFound());
    }

    @Test
    void theCancellationsStillWaitingForAMakeupAreListedOnTheirOwn() throws Exception {
        UUID waiting = aSessionWithStudents(2);
        announceAskingForAMakeup(waiting);
        UUID settled = scheduledOn(LocalDate.of(2026, 4, 21));
        announce(settled);

        mvc.perform(get("/api/instructors/me/awaiting-makeup")
                        .header(INSTRUCTOR_HEADER, instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(waiting.toString()))
                .andExpect(jsonPath("$[0].change.awaitingMakeup").value(true));
    }

    @Test
    void nothingWaitingAnswersAnEmptyListRatherThanNothing() throws Exception {
        mvc.perform(get("/api/instructors/me/awaiting-makeup")
                        .header(INSTRUCTOR_HEADER, instructor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private UUID aSessionWithStudents(int studentCount) {
        Term term = terms.saveAndFlush(new Term("Spring 2026", SOFIA,
                LocalDate.of(2026, 2, 16), LocalDate.of(2026, 6, 5)));
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", term.getId(), 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group,
                    LocalDate.of(2026, 2, 16), null));
        }
        memberships.flush();

        Building building = buildings.saveAndFlush(new Building("NORTH"));
        roomId = rooms.saveAndFlush(new Room("N-101", building.getId(), 40, Set.of())).getId();
        Course course = courses.saveAndFlush(new Course("DB101", "Databases"));
        seriesId = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term.getId(),
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = ZonedDateTime.of(LocalDate.of(2026, 4, 14), LocalTime.of(10, 0),
                SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    private String announce(UUID session) throws Exception {
        return announce(session, false);
    }

    private String announceAskingForAMakeup(UUID session) throws Exception {
        return announce(session, true);
    }

    private String announce(UUID session, boolean withAMakeup) throws Exception {
        String body = mvc.perform(post("/api/announcements")
                        .header(INSTRUCTOR_HEADER, instructor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"CANCELLATION","sessionId":"%s","reason":"Illness",
                                 "message":"Sorry about this","requestMakeup":%s,
                                 "overrideShortNotice":false}
                                """.formatted(session, withAMakeup)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.id");
    }

    private void oneHasOpenedIt(String announcementId) {
        jdbc.update("""
                UPDATE notification SET read_at = now()
                WHERE id = (SELECT id FROM notification WHERE announcement_id = ?::uuid
                            AND recipient_student_id IS NOT NULL ORDER BY id LIMIT 1)
                """, announcementId);
    }

    private void everyoneHasOpenedIt(String announcementId) {
        jdbc.update("""
                UPDATE notification SET read_at = now()
                WHERE announcement_id = ?::uuid AND recipient_student_id IS NOT NULL
                """, announcementId);
    }

    private void oneLetterCameBack(String announcementId) {
        jdbc.update("""
                UPDATE notification_delivery SET status = 'BOUNCED', failure_reason = 'no mailbox'
                WHERE id = (SELECT d.id FROM notification_delivery d
                            JOIN notification n ON n.id = d.notification_id
                            WHERE n.announcement_id = ?::uuid AND d.channel = 'EMAIL'
                            AND n.recipient_student_id IS NOT NULL ORDER BY d.id LIMIT 1)
                """, announcementId);
    }

    private void givenACourseAndSeries() {
        Term term = terms.saveAndFlush(new Term("Spring 2026", SOFIA,
                LocalDate.of(2026, 2, 16), LocalDate.of(2026, 6, 5)));
        Building building = buildings.saveAndFlush(new Building("NORTH"));
        roomId = rooms.saveAndFlush(new Room("N-101", building.getId(), 40, Set.of())).getId();
        Course course = courses.saveAndFlush(new Course("DB101", "Databases"));
        seriesId = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term.getId(),
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                Set.of(UUID.randomUUID()), Set.of())).getId();
    }

    private UUID scheduledOn(LocalDate date) {
        ZonedDateTime start = ZonedDateTime.of(date, LocalTime.of(10, 0), SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    private void scheduledAt(LocalDate date, LocalTime time) {
        save(date, time, SessionStatus.SCHEDULED);
    }

    private void cancelledAt(LocalDate date, LocalTime time) {
        save(date, time, SessionStatus.CANCELLED);
    }

    private void save(LocalDate date, LocalTime time, SessionStatus status) {
        ZonedDateTime start = ZonedDateTime.of(date, time, SOFIA);
        sessions.saveAndFlush(new ClassSession(seriesId, instructor, start, start.plusMinutes(90),
                null, status));
    }
}
