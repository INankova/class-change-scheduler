package com.classchange.scheduling.importer;

import java.util.List;
import java.util.Map;

import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class TermImporterTest extends AbstractIntegrationTest {

    private static final String FIXTURE = "fixtures/demo-term.json";

    @Autowired
    private TermImporter importer;

    @Autowired
    private JdbcTemplate jdbc;

    @org.junit.jupiter.api.BeforeEach
    @org.junit.jupiter.api.AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE class_session, room_booking, class_series_group, class_series_feature,
                         class_series_preferred_feature,
                         class_series, course, group_membership, student, student_group, instructor,
                         room_feature, room, building_travel, building, academic_calendar, term
                RESTART IDENTITY CASCADE
                """);
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    private long studentsInBoth(String firstGroup, String secondGroup) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM (
                    SELECT gm.student_id
                    FROM group_membership gm
                    JOIN student_group g ON g.id = gm.group_id
                    WHERE g.code IN (?, ?)
                    GROUP BY gm.student_id
                    HAVING COUNT(DISTINCT g.id) = 2) AS shared
                """, Long.class, firstGroup, secondGroup);
    }

    private long membersOf(String group) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM group_membership gm
                JOIN student_group g ON g.id = gm.group_id
                WHERE g.code = ?
                """, Long.class, group);
    }

    @Test
    void theFixtureLoadsAWholeTerm() {
        ImportReport report = importer.importFrom(FIXTURE);

        assertThat(report.rooms()).isEqualTo(20);
        assertThat(report.groups()).isEqualTo(8);
        assertThat(report.courses()).isEqualTo(6);
        assertThat(report.series()).isEqualTo(8);
        assertThat(report.sessionsPublished()).isGreaterThan(100);
    }

    @Test
    void atLeastTwelveStudentsSitInTwoAffectedGroupsAtOnce() {
        importer.importFrom(FIXTURE);

        assertThat(studentsInBoth("CS-2A", "CS-2B")).isGreaterThanOrEqualTo(12);
    }

    @Test
    void theElectiveOverlapsItsCohortOnlyInPart() {
        importer.importFrom(FIXTURE);

        long shared = studentsInBoth("CS-3A", "EL-STAT");
        long wholeGroup = membersOf("CS-3A");

        assertThat(shared).isPositive();
        assertThat(shared).isLessThan(wholeGroup);
    }


    @Test
    void aLectureOnlyPrefersAProjectorWhileALabClassGenuinelyNeedsItsLab() {
        importer.importFrom(FIXTURE);

        assertThat(count("class_series_preferred_feature")).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM class_series_preferred_feature "
                + "WHERE feature = 'PROJECTOR'", Long.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM class_series_feature "
                + "WHERE feature = 'PROJECTOR'", Long.class)).isZero();
    }
    @Test
    void labCapacityIsGenuinelyScarce() {
        importer.importFrom(FIXTURE);

        long labRooms = jdbc.queryForObject(
                "SELECT COUNT(*) FROM room_feature WHERE feature = 'LAB'", Long.class);
        long seriesNeedingLab = jdbc.queryForObject(
                "SELECT COUNT(*) FROM class_series_feature WHERE feature = 'LAB'", Long.class);

        assertThat(labRooms).isEqualTo(3);
        assertThat(seriesNeedingLab).isGreaterThanOrEqualTo(2);
    }

    @Test
    void someRoomTimeIsHeldBySomethingThatIsNotAClass() {
        importer.importFrom(FIXTURE);

        long external = jdbc.queryForObject("""
                SELECT COUNT(*) FROM room_booking b
                WHERE b.status = 'ACTIVE'
                  AND NOT EXISTS (SELECT 1 FROM class_session s WHERE s.room_booking_id = b.id)
                """, Long.class);

        assertThat(external).isPositive();
    }

    @Test
    void aHolidayFallsInsideTheTermRatherThanAtItsEdge() {
        ImportReport report = importer.importFrom(FIXTURE);

        Map<String, Object> term = jdbc.queryForMap(
                "SELECT start_date, end_date FROM term WHERE id = ?", report.termId());
        long midTermHolidays = jdbc.queryForObject("""
                SELECT COUNT(*) FROM academic_calendar
                WHERE term_id = ? AND kind = 'HOLIDAY'
                  AND calendar_date > ? AND calendar_date < ?
                """, Long.class, report.termId(), term.get("start_date"), term.get("end_date"));

        assertThat(midTermHolidays).isPositive();
    }

    @Test
    void theExternalBookingsShowUpAsRealConflictsRatherThanTidyData() {
        ImportReport report = importer.importFrom(FIXTURE);

        assertThat(report.conflicts()).isNotEmpty();
        assertThat(report.conflicts()).extracting(c -> c.reason().name())
                .contains("ROOM_TAKEN");
    }

    @Test
    void anUnknownRoomStopsTheImportBeforeAnythingIsWritten() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> importer.importFrom("fixtures/broken-term.json"))
                .isInstanceOf(ImportValidationException.class)
                .hasMessageContaining("N-999");

        assertThat(count("term")).isZero();
    }

    @Test
    void everyImportedStudentArrivesWithSomethingTheScreenCanShow() {
        importer.importFrom(FIXTURE);

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM student WHERE display_name IS NULL OR display_name = ''",
                Integer.class)).isZero();
        assertThat(jdbc.queryForList("SELECT display_name FROM student WHERE email = ?",
                String.class, "cs-2a-1@example.edu")).containsExactly("CS-2A 1");
        assertThat(jdbc.queryForList("SELECT display_name FROM student WHERE email = ?",
                String.class, "sh1-1@example.edu")).containsExactly("CS-3A/EL-STAT 1");
    }

    @Test
    void importingTwiceLeavesTheSameDatabase() {
        importer.importFrom(FIXTURE);
        List<String> tables = List.of("term", "academic_calendar", "building", "room", "room_feature",
                "building_travel", "instructor", "student", "student_group", "group_membership",
                "course", "class_series", "class_series_group", "class_session", "room_booking");
        List<Long> afterFirst = tables.stream().map(this::count).toList();

        importer.importFrom(FIXTURE);

        assertThat(tables.stream().map(this::count).toList()).isEqualTo(afterFirst);
    }
}
