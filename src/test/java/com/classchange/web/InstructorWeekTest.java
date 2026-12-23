package com.classchange.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;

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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

    private UUID seriesId;
    private UUID roomId;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        jdbc.execute("""
                TRUNCATE class_session, class_series_group, class_series_feature, class_series,
                         course, room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term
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
