package com.classchange.availability;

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
import com.classchange.support.CountingDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@Import(SnapshotQueryCountTest.CountsEveryStatement.class)
class SnapshotQueryCountTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final LocalDate FRIDAY = MONDAY.plusDays(4);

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

    @Autowired
    private Snapshots snapshots;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TermRepository terms;

    @Autowired
    private AcademicCalendarRepository calendar;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private ClassSeriesRepository allSeries;

    @Autowired
    private ClassSessionRepository sessions;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private RoomBookingRepository bookings;

    @Autowired
    private StudentRepository students;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID termId;
    private UUID buildingId;
    private UUID courseId;
    private UUID instructor;

    @BeforeEach
    void anEmptyTerm() {
        jdbc.execute("""
                TRUNCATE unavailability, class_session, room_booking, class_series_group,
                    class_series_feature, class_series, course, room, building,
                    academic_calendar, group_membership, student_group, student, term
                    RESTART IDENTITY CASCADE
                """);
        instructor = UUID.randomUUID();
        termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, MONDAY, MONDAY.plusDays(60),
                LocalTime.of(8, 0), LocalTime.of(20, 0))).getId();
        for (LocalDate day = MONDAY; !day.isAfter(FRIDAY); day = day.plusDays(1)) {
            calendar.save(new AcademicCalendar(termId, day, DayKind.TEACHING));
        }
        calendar.flush();
        buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
    }

    @Test
    void theNumberOfQueriesDoesNotGrowWithTheNumberOfGroups() {
        UUID oneGroup = aSessionWith(1, 1);
        List<String> forOne = queriesFor(oneGroup);

        anEmptyTerm();
        UUID fiveGroups = aSessionWith(5, 1);
        List<String> forFive = queriesFor(fiveGroups);

        assertThat(forOne).isNotEmpty();
        assertThat(forFive).as("one group ran:%n%s%nfive groups ran:%n%s", forOne, forFive)
                .hasSameSizeAs(forOne);
    }

    @Test
    void theNumberOfQueriesDoesNotGrowWithTheNumberOfRooms() {
        UUID oneRoom = aSessionWith(1, 1);
        List<String> forOne = queriesFor(oneRoom);

        anEmptyTerm();
        UUID eightRooms = aSessionWith(1, 8);
        List<String> forEight = queriesFor(eightRooms);

        assertThat(forOne).isNotEmpty();
        assertThat(forEight).as("one room ran:%n%s%neight rooms ran:%n%s", forOne, forEight)
                .hasSameSizeAs(forOne);
    }

    @Test
    void theNumberOfQueriesDoesNotGrowWithTheNumberOfDays() {
        UUID session = aSessionWith(2, 2);
        List<String> forTwoDays = queriesFor(session, MONDAY, MONDAY.plusDays(1));
        List<String> forFiveDays = queriesFor(session, MONDAY, FRIDAY);

        assertThat(forTwoDays).isNotEmpty();
        assertThat(forFiveDays).as("two days ran:%n%s%nfive days ran:%n%s", forTwoDays, forFiveDays)
                .hasSameSizeAs(forTwoDays);
    }

    private List<String> queriesFor(UUID session) {
        return queriesFor(session, MONDAY, FRIDAY);
    }

    private List<String> queriesFor(UUID session, LocalDate from, LocalDate to) {
        CountingDataSource counter = (CountingDataSource) dataSource;
        List<String> executed = counter.countWhile(() -> snapshots.forSession(session, from, to));
        return executed;
    }

    private UUID aSessionWith(int groupCount, int roomCount) {
        LinkedHashSet<UUID> groupIds = new LinkedHashSet<>();
        for (int n = 1; n <= groupCount; n++) {
            StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-" + n, termId, 30));
            groupIds.add(group.getId());
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.save(new GroupMembership(student, group, MONDAY, null));
        }
        memberships.flush();

        UUID firstRoom = null;
        for (int n = 1; n <= roomCount; n++) {
            UUID roomId = rooms.saveAndFlush(
                    new Room("N-10" + n, buildingId, 40, Set.of())).getId();
            firstRoom = firstRoom == null ? roomId : firstRoom;
        }

        UUID series = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.MONDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), firstRoom,
                groupIds, Set.of())).getId();

        ZonedDateTime start = ZonedDateTime.of(MONDAY, LocalTime.of(10, 0), SOFIA);
        UUID bookingId = bookings.saveAndFlush(new RoomBooking(firstRoom, start.toInstant(),
                start.plusMinutes(90).toInstant())).getId();
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), bookingId, SessionStatus.SCHEDULED)).getId();
    }
}
