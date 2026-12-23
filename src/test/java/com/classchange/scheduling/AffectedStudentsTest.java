package com.classchange.scheduling;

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

import com.classchange.identity.GroupMembership;
import com.classchange.identity.GroupMembershipRepository;
import com.classchange.identity.Student;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.identity.StudentRepository;
import com.classchange.scheduling.importer.ImportReport;
import com.classchange.scheduling.importer.TermImporter;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class AffectedStudentsTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate SESSION_DATE = LocalDate.of(2026, 4, 14);

    @Autowired
    private AffectedStudentsService affected;

    @Autowired
    private TermImporter importer;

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

    private UUID termId;
    private UUID roomId;
    private final UUID instructor = UUID.randomUUID();

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE class_session, class_series_group, class_series_feature, class_series,
                         course, room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void aStudentInTwoAffectedGroupsIsOneRecipient() {
        StudentGroup cs2a = group("CS-2A", 30);
        StudentGroup cs2b = group("CS-2B", 25);
        enrol("grace@example.edu", TERM_START, null, cs2a, cs2b);
        enrol("ada@example.edu", TERM_START, null, cs2a);
        UUID session = sessionFor(cs2a, cs2b);

        AffectedAudience audience = affected.forSession(session);

        assertThat(audience.students()).extracting(AffectedStudent::email)
                .containsExactlyInAnyOrder("grace@example.edu", "ada@example.edu");
        assertThat(audience.distinctCount()).isEqualTo(2);
    }

    @Test
    void theRosterIsTheOneOnTheSessionDateNotTodays() {
        StudentGroup cs2a = group("CS-2A", 30);
        enrol("leaver@example.edu", TERM_START, LocalDate.of(2026, 3, 10), cs2a);
        enrol("latecomer@example.edu", LocalDate.of(2026, 4, 1), null, cs2a);
        UUID session = sessionFor(cs2a);

        AffectedAudience audience = affected.forSession(session);

        assertThat(audience.on()).isEqualTo(SESSION_DATE);
        assertThat(audience.students()).extracting(AffectedStudent::email)
                .containsExactly("latecomer@example.edu");
    }

    @Test
    void theLastDayOfMembershipStillReceivesTheNotice() {
        StudentGroup cs2a = group("CS-2A", 30);
        enrol("exactly@example.edu", TERM_START, SESSION_DATE, cs2a);
        UUID session = sessionFor(cs2a);

        assertThat(affected.forSession(session).students()).extracting(AffectedStudent::email)
                .containsExactly("exactly@example.edu");
    }

    @Test
    void theAudienceComesFromTheSeriesSoAMakeupInheritsIt() {
        StudentGroup cs2a = group("CS-2A", 30);
        enrol("ada@example.edu", TERM_START, null, cs2a);
        UUID seriesId = series(cs2a);
        UUID original = save(seriesId, SESSION_DATE, SessionStatus.CANCELLED);
        UUID makeup = save(seriesId, LocalDate.of(2026, 4, 21), SessionStatus.MAKEUP);

        assertThat(affected.forSession(makeup).students())
                .isEqualTo(affected.forSession(original).students());
        assertThat(affected.forSession(makeup).students()).extracting(AffectedStudent::email)
                .containsExactly("ada@example.edu");
    }

    @Test
    void everyAffectedGroupIsReportedWithItsMemberCount() {
        StudentGroup cs2a = group("CS-2A", 30);
        StudentGroup cs2b = group("CS-2B", 25);
        enrol("grace@example.edu", TERM_START, null, cs2a, cs2b);
        enrol("ada@example.edu", TERM_START, null, cs2a);
        enrol("linus@example.edu", TERM_START, null, cs2b);
        UUID session = sessionFor(cs2a, cs2b);

        assertThat(affected.forSession(session).groups())
                .extracting(AffectedGroup::code, AffectedGroup::memberCount)
                .containsExactly(tuple("CS-2A", 2), tuple("CS-2B", 2));
    }

    @Test
    void aGroupWithNoMembersIsReportedWithZeroRatherThanVanishing() {
        StudentGroup cs2a = group("CS-2A", 30);
        UUID session = sessionFor(cs2a);

        AffectedAudience audience = affected.forSession(session);

        assertThat(audience.groups()).extracting(AffectedGroup::code, AffectedGroup::memberCount)
                .containsExactly(tuple("CS-2A", 0));
        assertThat(audience.students()).isEmpty();
        assertThat(audience.distinctCount()).isZero();
    }

    @Test
    void anUnknownSessionIsRefusedRatherThanAnsweredWithNobody() {
        UUID nothing = UUID.randomUUID();

        assertThatThrownBy(() -> affected.forSession(nothing))
                .isInstanceOf(UnknownSessionException.class)
                .hasMessageContaining(nothing.toString());
    }

    @Test
    void theSharedCohortOfTheDemoTermIsCountedOnce() {
        ImportReport report = importer.importFrom("fixtures/demo-term.json");
        assertThat(report.sessionsPublished()).isPositive();

        UUID shared = jdbc.queryForObject("""
                SELECT s.id FROM class_session s
                JOIN class_series_group a ON a.series_id = s.series_id
                JOIN class_series_group b ON b.series_id = s.series_id
                JOIN student_group ga ON ga.id = a.group_id AND ga.code = 'CS-2A'
                JOIN student_group gb ON gb.id = b.group_id AND gb.code = 'CS-2B'
                ORDER BY s.starts_at
                LIMIT 1
                """, UUID.class);

        AffectedAudience audience = affected.forSession(shared);

        assertThat(audience.groups()).extracting(AffectedGroup::code)
                .containsExactlyInAnyOrder("CS-2A", "CS-2B");
        assertThat(audience.groups()).extracting(AffectedGroup::memberCount)
                .containsExactlyInAnyOrder(32, 28);
        assertThat(audience.distinctCount()).isEqualTo(48);
        assertThat(audience.students()).extracting(AffectedStudent::email).doesNotHaveDuplicates();
    }

    private StudentGroup group(String code, int size) {
        return groups.saveAndFlush(new StudentGroup(code, termId(), size));
    }

    private void enrol(String email, LocalDate from, LocalDate lastDay, StudentGroup... into) {
        Student student = students.saveAndFlush(new Student(email));
        for (StudentGroup group : into) {
            memberships.saveAndFlush(new GroupMembership(student, group, from, lastDay));
        }
        memberships.flush();
    }

    private UUID sessionFor(StudentGroup... inGroups) {
        return save(series(inGroups), SESSION_DATE, SessionStatus.SCHEDULED);
    }

    private UUID series(StudentGroup... inGroups) {
        Set<UUID> groupIds = new LinkedHashSet<>();
        for (StudentGroup group : inGroups) {
            groupIds.add(group.getId());
        }
        Course course = courses.saveAndFlush(new Course("DB101", "Databases"));
        return allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, termId(),
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId(),
                groupIds, Set.of())).getId();
    }

    private UUID save(UUID seriesId, LocalDate date, SessionStatus status) {
        ZonedDateTime start = ZonedDateTime.of(date, LocalTime.of(10, 0), SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, status)).getId();
    }

    private UUID termId() {
        if (termId == null) {
            termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                    LocalDate.of(2026, 6, 5))).getId();
        }
        return termId;
    }

    private UUID roomId() {
        if (roomId == null) {
            roomId = rooms.saveAndFlush(new Room("N-101",
                    buildings.saveAndFlush(new Building("NORTH")).getId(), 40, Set.of())).getId();
        }
        return roomId;
    }
}
