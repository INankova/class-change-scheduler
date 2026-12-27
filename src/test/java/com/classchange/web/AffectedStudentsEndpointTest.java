package com.classchange.web;

import com.classchange.support.TheWebApp;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AffectedStudentsEndpointTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate SESSION_DATE = LocalDate.of(2026, 4, 14);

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
        mvc = TheWebApp.signedInAsTheRequestSays(context);
        jdbc.execute("""
                TRUNCATE class_session, class_series_group, class_series_feature, class_series,
                         course, room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void theCounterReportsEveryGroupAndADistinctTotal() throws Exception {
        UUID session = aSessionWithTwoGroupsAndThreeStudents();

        mvc.perform(get("/api/sessions/{id}/affected-students", session)
                        .header("X-Instructor-Id", UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(session.toString()))
                .andExpect(jsonPath("$.on").value("2026-04-14"))
                .andExpect(jsonPath("$.distinctCount").value(3))
                .andExpect(jsonPath("$.groups.length()").value(2))
                .andExpect(jsonPath("$.groups[0].code").value("CS-2A"))
                .andExpect(jsonPath("$.groups[0].memberCount").value(2))
                .andExpect(jsonPath("$.groups[1].code").value("CS-2B"))
                .andExpect(jsonPath("$.groups[1].memberCount").value(2));
    }

    @Test
    void theCounterNeverShipsStudentEmails() throws Exception {
        UUID session = aSessionWithTwoGroupsAndThreeStudents();

        mvc.perform(get("/api/sessions/{id}/affected-students", session)
                        .header("X-Instructor-Id", UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("@example.edu"))))
                .andExpect(jsonPath("$.students").doesNotExist());
    }

    @Test
    void anUnknownSessionAnswersNotFound() throws Exception {
        mvc.perform(get("/api/sessions/{id}/affected-students", UUID.randomUUID())
                        .header("X-Instructor-Id", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    private UUID aSessionWithTwoGroupsAndThreeStudents() {
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        StudentGroup cs2a = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        StudentGroup cs2b = groups.saveAndFlush(new StudentGroup("CS-2B", termId, 25));
        enrol("grace@example.edu", cs2a, cs2b);
        enrol("ada@example.edu", cs2a);
        enrol("linus@example.edu", cs2b);

        UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        UUID roomId = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        UUID instructor = UUID.randomUUID();

        Set<UUID> groupIds = new LinkedHashSet<>(Set.of(cs2a.getId(), cs2b.getId()));
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                groupIds, Set.of())).getId();

        ZonedDateTime start = ZonedDateTime.of(SESSION_DATE, LocalTime.of(10, 0), SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    private void enrol(String email, StudentGroup... into) {
        Student student = students.saveAndFlush(new Student(email));
        for (StudentGroup group : into) {
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();
    }
}
