package com.classchange.web;

import com.classchange.support.TheWebApp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;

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
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import com.classchange.support.CountingDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(LatencyBudgetTest.CountsEveryStatement.class)
class LatencyBudgetTest extends AbstractIntegrationTest {

    private static final Logger MEASURED = LoggerFactory.getLogger(LatencyBudgetTest.class);

    private static final String SECTION = "§7.7";
    private static final int TIMES_THE_BUDGET = 5;
    private static final int ENOUGH_RUNS = 5;

    private record Budget(String path, Duration promised, int queries) {

        Duration ceiling() {
            return promised.multipliedBy(TIMES_THE_BUDGET);
        }
    }

    private static final Budget AFFECTED =
            new Budget("affected students", Duration.ofMillis(150), 12);
    private static final Budget COLD =
            new Budget("suggestions, cold", Duration.ofMillis(500), 60);
    private static final Budget WARM =
            new Budget("suggestions, warm", Duration.ofMillis(150), 60);
    private static final Budget RERANK =
            new Budget("re-rank on another preset", Duration.ofMillis(300), 60);
    private static final Budget CONFIRM =
            new Budget("confirm", Duration.ofMillis(400), 60);

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate TERM_END = LocalDate.of(2026, 6, 5);
    private static final Instant WELL_AHEAD = Instant.parse("2026-03-17T08:00:00Z");
    private static final int GROUPS = 3;
    private static final int STUDENTS_IN_A_GROUP = 20;
    private static final int ROOMS = 8;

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
    private WebApplicationContext context;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private JdbcTemplate jdbc;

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
    private InstructorRepository instructors;

    @Autowired
    private StudentRepository students;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private MockMvc mvc;
    private int courseCodes;
    private UUID instructor;
    private UUID term;
    private UUID theSession;
    private UUID theAnnouncement;

    @BeforeEach
    void aTermThatLooksLikeATerm() {
        mvc = TheWebApp.signedInAsTheRequestSays(context);
        aTermWith(GROUPS);
    }

    private void aTermWith(int groupCount) {
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification,
                         proposal_candidate_score, proposal_candidate,
                         makeup_proposal_relaxation, makeup_proposal, announcement_journal, change_announcement,
                         unavailability, class_session, class_series_group,
                         class_series_feature, class_series_preferred_feature, class_series,
                         course, room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term_period_start, term, group_membership, student,
                         student_group, instructor, instructor_preference
                    RESTART IDENTITY CASCADE
                """);
        theTermIsFullOfClasses(groupCount);
        theAnnouncement = announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                theSession, instructor, "Illness", null, true, false)).getId();
    }

    @Test
    void theAffectedCountStaysInsideItsBudget() {
        Duration measured = theMedianOf(AFFECTED, () -> walk(get(
                "/api/sessions/" + theSession + "/affected-students")
                .header("X-Instructor-Id", instructor)));

        assertThat(measured).isLessThan(AFFECTED.ceiling());
    }

    @Test
    void thefirstSuggestionsStayInsideTheColdBudget() {
        Duration measured = timeOf(() -> walk(get(suggestions())
                .header("X-Instructor-Id", instructor)));

        report(COLD, measured, 1);
        assertThat(measured).isLessThan(COLD.ceiling());
    }

    @Test
    void theSuggestionsAskedForAgainStayInsideTheWarmBudget() {
        walk(get(suggestions()).header("X-Instructor-Id", instructor));

        Duration measured = theMedianOf(WARM, () -> walk(get(suggestions())
                .header("X-Instructor-Id", instructor)));

        assertThat(measured).isLessThan(WARM.ceiling());
    }

    @Test
    void anotherPresetIsRankedAgainInsideItsBudget() {
        walk(get(suggestions()).param("preset", "BALANCED")
                .header("X-Instructor-Id", instructor));

        Duration measured = theMedianOf(RERANK, () -> walk(get(suggestions())
                .param("preset", "SOONEST_POSSIBLE").header("X-Instructor-Id", instructor)));

        assertThat(measured).isLessThan(RERANK.ceiling());
    }

    @Test
    void confirmingTheChosenSlotStaysInsideItsBudget() {
        List<Duration> runs = new ArrayList<>();
        for (int run = 0; run < 3; run++) {
            if (run > 0) {
                aTermWith(GROUPS);
            }
            String offered = walk(get(suggestions()).header("X-Instructor-Id", instructor));
            String candidate = theFirstCandidateIn(offered);
            runs.add(timeOf(() -> walk(post(suggestions() + "/" + candidate + "/confirm")
                    .header("X-Instructor-Id", instructor))));
        }

        Duration measured = theMiddleOf(runs);
        report(CONFIRM, measured, runs.size());
        assertThat(measured).isLessThan(CONFIRM.ceiling());
    }

    @Test
    void noPathRunsMoreQueriesThanItsCeiling() {
        countingTheQueriesOf(AFFECTED, () -> walk(get(
                "/api/sessions/" + theSession + "/affected-students")
                .header("X-Instructor-Id", instructor)));
        countingTheQueriesOf(COLD, () -> walk(get(suggestions())
                .header("X-Instructor-Id", instructor)));
        aMomentLater();
        countingTheQueriesOf(WARM, () -> walk(get(suggestions())
                .header("X-Instructor-Id", instructor)));
        aMomentLater();
        countingTheQueriesOf(RERANK, () -> walk(get(suggestions())
                .param("preset", "SOONEST_POSSIBLE").header("X-Instructor-Id", instructor)));
        aMomentLater();

        String offered = walk(get(suggestions()).header("X-Instructor-Id", instructor));
        String candidate = theFirstCandidateIn(offered);
        countingTheQueriesOf(CONFIRM, () -> walk(post(
                suggestions() + "/" + candidate + "/confirm")
                .header("X-Instructor-Id", instructor)));
    }

    private void aMomentLater() {
        testClock.advance(Duration.ofSeconds(5));
    }

    private void countingTheQueriesOf(Budget budget, Supplier<String> path) {
        List<String> ran = queriesOf(path);

        MEASURED.info("{} {}: {} queries, ceiling {}",
                SECTION, budget.path(), ran.size(), budget.queries());
        assertThat(ran.size())
                .as("%s %s ran %d queries, over its ceiling of %d:%n%s", SECTION, budget.path(),
                        ran.size(), budget.queries(), whatRan(ran))
                .isLessThanOrEqualTo(budget.queries());
    }

    private static String whatRan(List<String> ran) {
        Map<String, Long> byStatement = new LinkedHashMap<>();
        for (String sql : ran) {
            byStatement.merge(sql, 1L, Long::sum);
        }
        return byStatement.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(12)
                .map(one -> one.getValue() + "x " + one.getKey())
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private List<String> queriesOf(Supplier<String> path) {
        CountingDataSource counter = (CountingDataSource) dataSource;
        return counter.countWhile(path::get);
    }

    private Duration theMedianOf(Budget budget, Supplier<String> path) {
        List<Duration> runs = new ArrayList<>();
        for (int run = 0; run < ENOUGH_RUNS; run++) {
            runs.add(timeOf(path));
            aMomentLater();
        }
        Duration middle = theMiddleOf(runs);
        report(budget, middle, runs.size());
        return middle;
    }

    private static Duration timeOf(Supplier<String> path) {
        long before = System.nanoTime();
        path.get();
        return Duration.ofNanos(System.nanoTime() - before);
    }

    private static Duration theMiddleOf(List<Duration> runs) {
        List<Duration> sorted = new ArrayList<>(runs);
        sorted.sort(Duration::compareTo);
        return sorted.get(sorted.size() / 2);
    }

    private static void report(Budget budget, Duration measured, int runs) {
        MEASURED.info("{} {}: {} ms over {} run(s), budget {} ms, ceiling {} ms",
                SECTION, budget.path(), measured.toMillis(), runs,
                budget.promised().toMillis(), budget.ceiling().toMillis());
    }

    private String suggestions() {
        return "/api/announcements/" + theAnnouncement + "/makeup-suggestions";
    }

    private String walk(org.springframework.test.web.servlet.RequestBuilder request) {
        try {
            return mvc.perform(request).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String theFirstCandidateIn(String body) {
        java.util.regex.Matcher first = java.util.regex.Pattern
                .compile("\"candidateId\":\"([0-9a-f-]{36})\"").matcher(body);
        assertThat(first.find()).as("no candidate was offered to confirm").isTrue();
        return first.group(1);
    }

    private void theTermIsFullOfClasses(int groupCount) {
        instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
        term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START, TERM_END,
                LocalTime.of(8, 0), LocalTime.of(20, 0))).getId();
        for (LocalDate day = TERM_START; !day.isAfter(TERM_END); day = day.plusDays(1)) {
            calendar.save(new AcademicCalendar(term, day,
                    day.getDayOfWeek().getValue() <= 5 ? DayKind.TEACHING : DayKind.CLOSURE));
        }
        calendar.flush();

        UUID building = buildings.saveAndFlush(new Building("NORTH")).getId();
        for (int n = 1; n <= ROOMS; n++) {
            rooms.save(new Room("N-10" + n, building, 60, Set.of()));
        }
        rooms.flush();

        LinkedHashSet<UUID> sitting = new LinkedHashSet<>();
        for (int n = 1; n <= groupCount; n++) {
            sitting.add(aGroupOf(n));
        }
        theSession = aSessionOf(DayOfWeek.TUESDAY, LocalTime.of(10, 0), WELL_AHEAD, sitting);
        theRestOfTheirWeek(sitting);
    }

    private UUID aGroupOf(int number) {
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-" + number, term, 30));
        for (int n = 1; n <= STUDENTS_IN_A_GROUP; n++) {
            Student student = students.saveAndFlush(
                    new Student("s" + number + "-" + n + "@example.edu"));
            memberships.save(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();
        return group.getId();
    }

    private UUID aSessionOf(DayOfWeek day, LocalTime at, Instant on, LinkedHashSet<UUID> sitting) {
        Course course = courses.saveAndFlush(new Course("DB" + ++courseCodes, "Databases"));
        UUID room = jdbc.queryForObject("SELECT id FROM room ORDER BY code LIMIT 1", UUID.class);
        UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term,
                day, at, Duration.ofMinutes(90), room, sitting, Set.of())).getId();
        ZonedDateTime start = on.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    private void theRestOfTheirWeek(LinkedHashSet<UUID> sitting) {
        List<UUID> free = jdbc.queryForList("SELECT id FROM room ORDER BY code OFFSET 1",
                UUID.class);
        int roomNumber = 0;
        for (DayOfWeek day : List.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY)) {
            for (LocalTime at : List.of(LocalTime.of(9, 0), LocalTime.of(14, 0))) {
                UUID room = free.get(roomNumber++ % free.size());
                Course course = courses.saveAndFlush(
                        new Course("C" + ++courseCodes, "Another course"));
                UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor,
                        term, day, at, Duration.ofMinutes(90), room, sitting, Set.of())).getId();
                everyWeekOfTheTerm(series, day, at);
            }
        }
        sessions.flush();
    }

    private void everyWeekOfTheTerm(UUID series, DayOfWeek day, LocalTime at) {
        for (LocalDate on = TERM_START; !on.isAfter(TERM_END); on = on.plusDays(1)) {
            if (on.getDayOfWeek() == day) {
                ZonedDateTime start = on.atTime(at).atZone(SOFIA);
                sessions.save(new ClassSession(series, instructor, start,
                        start.plusMinutes(90), null, SessionStatus.SCHEDULED));
            }
        }
    }
}
