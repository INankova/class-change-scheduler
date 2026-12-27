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
import com.classchange.support.TheWebApp;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WhoseClassItIsTest extends AbstractIntegrationTest {

    private static final String HEADER = "X-Instructor-Id";
    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final UUID WHOSE_CLASS = UUID.randomUUID();
    private static final UUID SOMEBODY_ELSE = UUID.randomUUID();
    private static final UUID THE_COVER = UUID.randomUUID();

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TermRepository terms;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private ClassSeriesRepository allSeries;

    @Autowired
    private ClassSessionRepository sessions;

    @Autowired
    private StudentRepository students;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private MockMvc mvc;

    @BeforeEach
    void mockMvc() {
        mvc = TheWebApp.signedInAsTheRequestSays(context);
    }

    @AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification,
                         announcement_journal, change_announcement, class_session,
                         class_series_group, class_series_feature, class_series, course,
                         room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group,
                         instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void nobodyAnnouncesAChangeToAClassSomebodyElseTeaches() throws Exception {
        UUID session = aClassTaughtBy(WHOSE_CLASS, 3);

        mvc.perform(post("/api/announcements")
                        .header(HEADER, SOMEBODY_ELSE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(aCancellationOf(session)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message")
                        .value("this class is somebody else's to change, not yours"));
    }

    @Test
    void nobodyCountsTheStudentsOfAClassTheyNeitherTeachNorCover() throws Exception {
        UUID session = aClassTaughtBy(WHOSE_CLASS, 3);

        mvc.perform(get("/api/sessions/{id}/affected-students", session)
                        .header(HEADER, SOMEBODY_ELSE))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/sessions/{id}", session).header(HEADER, SOMEBODY_ELSE))
                .andExpect(status().isNotFound());
    }

    @Test
    void theColleagueNamedAsCoverSeesTheClassTheyAgreedToCover() throws Exception {
        UUID session = aClassTaughtBy(WHOSE_CLASS, 3);
        announceAnAbsenceCoveredBy(session, THE_COVER);

        mvc.perform(get("/api/sessions/{id}", session).header(HEADER, THE_COVER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(session.toString()));

        mvc.perform(get("/api/sessions/{id}/affected-students", session)
                        .header(HEADER, THE_COVER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.distinctCount").value(3));
    }

    @Test
    void theCoverStillDoesNotGetToAnnounceAnythingAboutIt() throws Exception {
        UUID session = aClassTaughtBy(WHOSE_CLASS, 3);
        String announcement = announceAnAbsenceCoveredBy(session, THE_COVER);

        mvc.perform(post("/api/announcements")
                        .header(HEADER, THE_COVER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(aCancellationOf(session)))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/announcements/{id}/withdraw", announcement)
                        .header(HEADER, THE_COVER))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/announcements/{id}/reminders", announcement)
                        .header(HEADER, THE_COVER))
                .andExpect(status().isNotFound());
    }

    @Test
    void withdrawTheChangeAndTheCoverIsNoLongerCoveringAnything() throws Exception {
        UUID session = aClassTaughtBy(WHOSE_CLASS, 3);
        String announcement = announceAnAbsenceCoveredBy(session, THE_COVER);

        mvc.perform(post("/api/announcements/{id}/withdraw", announcement)
                        .header(HEADER, WHOSE_CLASS))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/sessions/{id}", session).header(HEADER, THE_COVER))
                .andExpect(status().isNotFound());
    }

    @Test
    void theAnnouncementBelongsToWhoeverAskedForItAndNobodyElse() throws Exception {
        UUID session = aClassTaughtBy(WHOSE_CLASS, 3);
        String announcement = announceAnAbsenceCoveredBy(session, THE_COVER);

        mvc.perform(get("/api/announcements/{id}/delivery", announcement)
                        .header(HEADER, WHOSE_CLASS))
                .andExpect(status().isOk());

        mvc.perform(get("/api/announcements/{id}/delivery", announcement)
                        .header(HEADER, SOMEBODY_ELSE))
                .andExpect(status().isNotFound());
    }

    private String announceAnAbsenceCoveredBy(UUID session, UUID cover) throws Exception {
        String created = mvc.perform(post("/api/announcements")
                        .header(HEADER, WHOSE_CLASS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"ABSENCE","sessionId":"%s","reason":"Conference",
                                 "message":"A colleague will take this hour",
                                 "requestMakeup":false,"overrideShortNotice":false,
                                 "coverInstructorId":"%s"}
                                """.formatted(session, cover)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private static String aCancellationOf(UUID session) {
        return """
                {"type":"CANCELLATION","sessionId":"%s","reason":"Illness",
                 "message":"Sorry about this","requestMakeup":false,
                 "overrideShortNotice":false}
                """.formatted(session);
    }

    private UUID aClassTaughtBy(UUID instructor, int studentCount) {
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
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
