package com.classchange.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;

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
import com.classchange.support.CountingDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(WeekQueryCountTest.CountsEveryStatement.class)
class WeekQueryCountTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final String WEEK = "/api/instructors/me/week";

    @TestConfiguration(proxyBeanMethods = false)
    static class CountsEveryStatement {

        @Bean
        static BeanPostProcessor watchTheDataSource() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    return bean instanceof DataSource source
                            && !(bean instanceof CountingDataSource)
                            ? new CountingDataSource(source)
                            : bean;
                }
            };
        }
    }

    private final UUID instructor = UUID.randomUUID();

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private DataSource dataSource;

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

    private MockMvc mvc;
    private UUID seriesId;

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
    void oneMoreAnnouncedHourDoesNotCostOneMoreRoundTrip() throws Exception {
        givenACourseWithTwoStudents();
        UUID tuesday = scheduledOn(MONDAY.plusDays(1));
        UUID thursday = scheduledOn(MONDAY.plusDays(3));
        UUID friday = scheduledOn(MONDAY.plusDays(4));
        announce(tuesday);

        List<String> oneAnnounced = queriesForTheWeek();
        announce(thursday);
        announce(friday);
        List<String> threeAnnounced = queriesForTheWeek();

        assertThat(oneAnnounced).isNotEmpty();
        assertThat(threeAnnounced)
                .as("one announced hour ran:%n%s%nthree announced hours ran:%n%s",
                        String.join("\n", oneAnnounced), String.join("\n", threeAnnounced))
                .hasSameSizeAs(oneAnnounced);
    }

    private List<String> queriesForTheWeek() {
        CountingDataSource counter = (CountingDataSource) dataSource;
        return counter.countWhile(() -> {
            try {
                mvc.perform(get(WEEK).param("from", MONDAY.toString())
                                .header("X-Instructor-Id", instructor))
                        .andExpect(status().isOk());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private void announce(UUID session) throws Exception {
        mvc.perform(post("/api/announcements")
                        .header("X-Instructor-Id", instructor)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"CANCELLATION","sessionId":"%s","reason":"Illness",
                                 "requestMakeup":false,"overrideShortNotice":false}
                                """.formatted(session)))
                .andExpect(status().isCreated());
    }

    private void givenACourseWithTwoStudents() {
        Term term = terms.saveAndFlush(new Term("Spring 2026", SOFIA,
                LocalDate.of(2026, 2, 16), LocalDate.of(2026, 6, 5)));
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", term.getId(), 30));
        for (int n = 1; n <= 2; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.save(new GroupMembership(student, group, LocalDate.of(2026, 2, 16), null));
        }
        memberships.flush();

        Building building = buildings.saveAndFlush(new Building("NORTH"));
        UUID roomId = rooms.saveAndFlush(new Room("N-101", building.getId(), 40, Set.of())).getId();
        Course course = courses.saveAndFlush(new Course("DB101", "Databases"));
        seriesId = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term.getId(),
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();
    }

    private UUID scheduledOn(LocalDate date) {
        ZonedDateTime start = ZonedDateTime.of(date, LocalTime.of(10, 0), SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
