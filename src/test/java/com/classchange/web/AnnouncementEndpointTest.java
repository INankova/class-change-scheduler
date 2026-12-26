package com.classchange.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AnnouncementEndpointTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final UUID INSTRUCTOR = UUID.randomUUID();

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
    void announcingACancellationReportsWhoItReaches() throws Exception {
        UUID session = aSessionWith(3);

        mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"CANCELLATION","sessionId":"%s","reason":"Illness",
                                 "message":"Sorry about this","requestMakeup":false,
                                 "overrideShortNotice":false}
                                """.formatted(session)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.type").value("CANCELLATION"))
                .andExpect(jsonPath("$.status").value("NOTIFIED"))
                .andExpect(jsonPath("$.affectedStudentCount").value(3))
                .andExpect(jsonPath("$.notifiedAt").value("2026-03-02T09:00:00Z"))
                .andExpect(jsonPath("$.undoDeadline").value("2026-03-02T09:00:10Z"));
    }

    @Test
    void theAnnouncingInstructorSeesWhoWasToldAndWhoHasNotRead() throws Exception {
        String announcementId = announce(aSessionWith(2));

        mvc.perform(get("/api/announcements/{id}/delivery", announcementId)
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notifiedAt").value("2026-03-02T09:00:00Z"))
                .andExpect(jsonPath("$.heard").value("NOBODY_YET"))
                .andExpect(jsonPath("$.said").value("None of the 2 have opened it yet"))
                .andExpect(jsonPath("$.notified").value(2))
                .andExpect(jsonPath("$.read").value(0))
                .andExpect(jsonPath("$.acknowledged").value(0))
                .andExpect(jsonPath("$.failed").isEmpty())
                .andExpect(jsonPath("$.unread.length()").value(2))
                .andExpect(jsonPath("$.unread[0].name").value("s1"))
                .andExpect(jsonPath("$.unread[0].email").value("s1@example.edu"));
    }

    @Test
    void anEmailThatCouldNotBeDeliveredLeadsTheReportWithItsReason() throws Exception {
        String announcementId = announce(aSessionWith(2));
        couldNotBeEmailed(announcementId, "s1@example.edu", "550 no such user");

        mvc.perform(get("/api/announcements/{id}/delivery", announcementId)
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.heard").value("TROUBLE"))
                .andExpect(jsonPath("$.said").value("1 student could not be emailed"))
                .andExpect(jsonPath("$.failed.length()").value(1))
                .andExpect(jsonPath("$.failed[0].name").value("s1"))
                .andExpect(jsonPath("$.failed[0].email").value("s1@example.edu"))
                .andExpect(jsonPath("$.failed[0].reason").value("550 no such user"))
                .andExpect(jsonPath("$.unread.length()").value(2));
    }

    @Test
    void thePanelSaysNoReminderHasGoneOutYet() throws Exception {
        String announcementId = announce(aSessionWith(2));

        mvc.perform(get("/api/announcements/{id}/delivery", announcementId)
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastRemindedAt").doesNotExist())
                .andExpect(jsonPath("$.canRemind").value(true))
                .andExpect(jsonPath("$.reminders")
                        .value("No reminder has gone out yet."
                                + " The automatic one goes a day before the class."));
    }

    @Test
    void aReminderIsSentAndThenShowsOnThePanel() throws Exception {
        String announcementId = announce(aSessionWith(2));

        mvc.perform(post("/api/announcements/{id}/reminders", announcementId)
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/announcements/{id}/delivery", announcementId)
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastRemindedAt").value("2026-03-02T09:00:00Z"))
                .andExpect(jsonPath("$.canRemind").value(false))
                .andExpect(jsonPath("$.reminders").value("Last reminder just now."
                        + " That reminder went out recently. You can send another in 12 hours."));
    }

    @Test
    void aSecondReminderTooSoonIsRefusedWithTheWaitInWords() throws Exception {
        String announcementId = announce(aSessionWith(2));
        mvc.perform(post("/api/announcements/{id}/reminders", announcementId)
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/announcements/{id}/reminders", announcementId)
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("That reminder went out recently."
                        + " You can send another in 12 hours."));
    }

    @Test
    void nobodyElseCanRemindAboutSomebodyElsesClass() throws Exception {
        String announcementId = announce(aSessionWith(2));

        mvc.perform(post("/api/announcements/{id}/reminders", announcementId)
                        .header("X-Instructor-Id", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    private void couldNotBeEmailed(String announcementId, String email, String reason) {
        jdbc.update("""
                UPDATE notification_delivery SET status = 'BOUNCED', failure_reason = ?
                WHERE channel = 'EMAIL' AND notification_id = (
                    SELECT n.id FROM notification n
                      JOIN student s ON s.id = n.recipient_student_id
                    WHERE n.announcement_id = ?::uuid AND s.email = ?)
                """, reason, announcementId, email);
    }

    @Test
    void anotherInstructorCannotTellTheAnnouncementFromOneThatDoesNotExist() throws Exception {
        String announcementId = announce(aSessionWith(2));

        String somebodyElses = mvc.perform(get("/api/announcements/{id}/delivery", announcementId)
                        .header("X-Instructor-Id", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String neverExisted = mvc.perform(get("/api/announcements/{id}/delivery",
                        UUID.randomUUID()).header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(somebodyElses.replace(announcementId, "<id>"))
                .isEqualTo(neverExisted.replaceAll("[0-9a-f-]{36}", "<id>"));
    }

    @Test
    void aClassThatReachesNobodyAnswersConflictAndSaysWhatToDo() throws Exception {
        UUID session = aSessionWith(0);

        mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"CANCELLATION","sessionId":"%s","reason":"Illness",
                                 "requestMakeup":false,"overrideShortNotice":false}
                                """.formatted(session)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("contact your administrator")));
    }

    @Test
    void anUnknownSessionAnswersNotFound() throws Exception {
        mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"CANCELLATION","sessionId":"%s","reason":"Illness",
                                 "requestMakeup":false,"overrideShortNotice":false}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    void takingAnAnnouncementBackInsideTheGraceWindowAnswersNoContent() throws Exception {
        String created = mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cancellationOf(aSessionWith(2))))
                .andReturn().getResponse().getContentAsString();
        UUID announcement = UUID.fromString(created.split("\"id\":\"")[1].split("\"")[0]);

        mvc.perform(post("/api/announcements/" + announcement + "/withdraw")
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isNoContent());

        mvc.perform(post("/api/announcements/" + announcement + "/withdraw")
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isConflict());
    }

    @Test
    void takingItBackTooLateAnswersConflictAndSaysWhatToDoInstead() throws Exception {
        String created = mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cancellationOf(aSessionWith(2))))
                .andReturn().getResponse().getContentAsString();
        UUID announcement = UUID.fromString(created.split("\"id\":\"")[1].split("\"")[0]);

        testClock.advance(Duration.ofSeconds(11));

        mvc.perform(post("/api/announcements/" + announcement + "/withdraw")
                        .header("X-Instructor-Id", INSTRUCTOR))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("announce a correction instead")));
    }

    private static String cancellationOf(UUID sessionId) {
        return """
                { "type": "CANCELLATION", "sessionId": "%s", "reason": "Illness",
                  "message": "Sorry about this", "requestMakeup": false,
                  "overrideShortNotice": false }
                """.formatted(sessionId);
    }

    @Test
    void aMoveCarriesTheTimeItMovesTo() throws Exception {
        UUID session = aSessionWith(2);

        mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"RESCHEDULE","sessionId":"%s","reason":"Travel",
                                 "newStartsAt":"2026-04-16T07:00:00Z","requestMakeup":false,
                                 "overrideShortNotice":false}
                                """.formatted(session)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("RESCHEDULE"))
                .andExpect(jsonPath("$.status").value("NOTIFIED"));
    }

    @Test
    void aMoveWithNowhereToMoveToIsRefusedWithTheReasonInWords() throws Exception {
        UUID session = aSessionWith(2);

        mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"RESCHEDULE","sessionId":"%s","reason":"Travel",
                                 "requestMakeup":false,"overrideShortNotice":false}
                                """.formatted(session)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("a reschedule needs a new time to move to"));
    }

    @Test
    void anAbsenceCanNameTheColleagueTakingTheClass() throws Exception {
        UUID session = aSessionWith(2);
        UUID cover = UUID.randomUUID();

        String announcement = mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"ABSENCE","sessionId":"%s","reason":"Illness",
                                 "coverInstructorId":"%s","requestMakeup":false,
                                 "overrideShortNotice":false}
                                """.formatted(session, cover)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("ABSENCE"))
                .andReturn().getResponse().getContentAsString();

        String id = com.jayway.jsonpath.JsonPath.read(announcement, "$.id");
        assertThat(jdbc.queryForObject("""
                SELECT cover_instructor_id FROM change_announcement WHERE id = ?::uuid
                """, UUID.class, id)).isEqualTo(cover);
    }

    @Test
    void aSessionThatIsNotThereIsStillNotFoundRatherThanABadRequest() throws Exception {
        mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"CANCELLATION","sessionId":"%s","reason":"Illness",
                                 "requestMakeup":false,"overrideShortNotice":false}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    private String announce(UUID session) throws Exception {
        String body = mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", INSTRUCTOR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"CANCELLATION","sessionId":"%s","reason":"Illness",
                                 "message":"Sorry about this","requestMakeup":false,
                                 "overrideShortNotice":false}
                                """.formatted(session)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.id");
    }

    private UUID aSessionWith(int studentCount) {
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        UUID roomId = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, INSTRUCTOR, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, INSTRUCTOR, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
