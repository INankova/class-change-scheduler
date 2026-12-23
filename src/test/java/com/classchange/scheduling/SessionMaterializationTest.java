package com.classchange.scheduling;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class SessionMaterializationTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalTime TEN = LocalTime.of(10, 0);
    private static final Duration NINETY_MINUTES = Duration.ofMinutes(90);

    @Autowired
    private SessionMaterializationService materialization;

    @Autowired
    private TermRepository terms;

    @Autowired
    private AcademicCalendarRepository calendar;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private ClassSeriesRepository allSeries;

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private RoomBookingService bookings;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> termIds = new ArrayList<>();
    private final List<UUID> seriesIds = new ArrayList<>();
    private final List<UUID> roomIds = new ArrayList<>();
    private final List<UUID> courseIds = new ArrayList<>();

    private record Fixture(UUID termId, UUID seriesId, UUID roomId) {
    }

    private Fixture fixture(LocalDate from, LocalDate to, DayOfWeek day, LocalTime at, Duration length,
                            boolean withRoom) {
        Term term = terms.saveAndFlush(new Term("Fixture", SOFIA, from, to));
        termIds.add(term.getId());

        List<AcademicCalendar> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            days.add(new AcademicCalendar(term.getId(), d, DayKind.TEACHING));
        }
        calendar.saveAllAndFlush(days);

        UUID roomId = null;
        if (withRoom) {
            UUID building = buildings.saveAndFlush(
                    new Building("B" + UUID.randomUUID().toString().substring(0, 8))).getId();
            roomId = rooms.saveAndFlush(new Room("R" + UUID.randomUUID().toString().substring(0, 8),
                    building, 40, Set.of())).getId();
            roomIds.add(roomId);
        }

        UUID courseId = courses.saveAndFlush(new Course("C" + UUID.randomUUID().toString().substring(0, 6),
                "Databases")).getId();
        courseIds.add(courseId);

        ClassSeries series = allSeries.saveAndFlush(new ClassSeries(courseId, UUID.randomUUID(), term.getId(),
                day, at, length, roomId, Set.of(UUID.randomUUID()), Set.of()));
        seriesIds.add(series.getId());

        return new Fixture(term.getId(), series.getId(), roomId);
    }

    @AfterEach
    void removeWhatThisTestCreated() {
        for (UUID series : seriesIds) {
            jdbc.update("DELETE FROM class_session WHERE series_id = ?", series);
        }
        for (UUID room : roomIds) {
            jdbc.update("DELETE FROM room_booking WHERE room_id = ?", room);
        }
        for (UUID series : seriesIds) {
            jdbc.update("DELETE FROM class_series_group WHERE series_id = ?", series);
            jdbc.update("DELETE FROM class_series_feature WHERE series_id = ?", series);
            jdbc.update("DELETE FROM class_series WHERE id = ?", series);
        }
        for (UUID course : courseIds) {
            jdbc.update("DELETE FROM course WHERE id = ?", course);
        }
        for (UUID room : roomIds) {
            UUID building = jdbc.queryForObject("SELECT building_id FROM room WHERE id = ?", UUID.class, room);
            jdbc.update("DELETE FROM room WHERE id = ?", room);
            jdbc.update("DELETE FROM building WHERE id = ?", building);
        }
        for (UUID term : termIds) {
            jdbc.update("DELETE FROM academic_calendar WHERE term_id = ?", term);
            jdbc.update("DELETE FROM term WHERE id = ?", term);
        }
        seriesIds.clear();
        roomIds.clear();
        courseIds.clear();
        termIds.clear();
    }

    @Test
    void aSeriesWithFifteenTuesdaysProducesFifteenSessions() {
        Fixture f = fixture(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 4, 14),
                DayOfWeek.TUESDAY, TEN, NINETY_MINUTES, true);

        MaterializationResult result = materialization.materialize(f.seriesId());

        assertThat(result.published()).hasSize(15);
        assertThat(result.isComplete()).isTrue();
    }

    @Test
    void aTuesdayThatIsAHolidayIsSkipped() {
        Fixture f = fixture(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 4, 14),
                DayOfWeek.TUESDAY, TEN, NINETY_MINUTES, true);
        jdbc.update("UPDATE academic_calendar SET kind = 'HOLIDAY' WHERE term_id = ? AND calendar_date = ?",
                f.termId(), LocalDate.of(2026, 2, 3));

        MaterializationResult result = materialization.materialize(f.seriesId());

        assertThat(result.published()).hasSize(14);
        assertThat(result.published()).extracting(ClassSession::getLocalDate)
                .doesNotContain(LocalDate.of(2026, 2, 3));
    }

    @Test
    void everySessionHoldsItsRoom() {
        Fixture f = fixture(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 2, 3),
                DayOfWeek.TUESDAY, TEN, NINETY_MINUTES, true);

        MaterializationResult result = materialization.materialize(f.seriesId());

        assertThat(result.published()).isNotEmpty();
        assertThat(result.published()).allSatisfy(s -> assertThat(s.getRoomBookingId()).isNotNull());
    }

    @Test
    void aRoomAlreadyTakenIsReportedAndTheRestOfTheSeriesStillPublishes() {
        Fixture f = fixture(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 2, 3),
                DayOfWeek.TUESDAY, TEN, NINETY_MINUTES, true);
        bookings.book(f.roomId(),
                Instant.parse("2026-01-13T08:00:00Z"), Instant.parse("2026-01-13T09:30:00Z"));

        MaterializationResult result = materialization.materialize(f.seriesId());

        assertThat(result.conflicts()).singleElement().satisfies(c -> {
            assertThat(c.date()).isEqualTo(LocalDate.of(2026, 1, 13));
            assertThat(c.reason()).isEqualTo(MaterializationConflict.Reason.ROOM_TAKEN);
        });
        assertThat(result.published()).hasSize(4);
        assertThat(result.isComplete()).isFalse();
    }

    @Test
    void localTimeStaysTheSameOnBothSidesOfTheSpringTransition() {
        Fixture f = fixture(LocalDate.of(2026, 3, 16), LocalDate.of(2026, 4, 13),
                DayOfWeek.TUESDAY, TEN, NINETY_MINUTES, true);

        MaterializationResult result = materialization.materialize(f.seriesId());

        assertThat(result.published()).extracting(ClassSession::getLocalStartTime)
                .containsOnly(TEN);
        assertThat(result.published()).extracting(ClassSession::getStartsAt).containsExactly(
                Instant.parse("2026-03-17T08:00:00Z"),
                Instant.parse("2026-03-24T08:00:00Z"),
                Instant.parse("2026-03-31T07:00:00Z"),
                Instant.parse("2026-04-07T07:00:00Z"));
    }

    @Test
    void anHourThatNeverHappensIsReportedRatherThanShifted() {
        Fixture f = fixture(LocalDate.of(2026, 3, 23), LocalDate.of(2026, 3, 29),
                DayOfWeek.SUNDAY, LocalTime.of(3, 30), Duration.ofMinutes(60), false);

        MaterializationResult result = materialization.materialize(f.seriesId());

        assertThat(result.published()).isEmpty();
        assertThat(result.conflicts()).singleElement().satisfies(c -> {
            assertThat(c.date()).isEqualTo(LocalDate.of(2026, 3, 29));
            assertThat(c.reason()).isEqualTo(MaterializationConflict.Reason.CLOCK_HAS_NO_SUCH_TIME);
        });
    }

    @Test
    void anHourThatHappensTwiceResolvesToTheEarlierOne() {
        Fixture f = fixture(LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 25),
                DayOfWeek.SUNDAY, LocalTime.of(3, 30), Duration.ofMinutes(60), false);

        MaterializationResult result = materialization.materialize(f.seriesId());

        assertThat(result.published()).singleElement().satisfies(s -> {
            assertThat(s.getLocalStartTime()).isEqualTo(LocalTime.of(3, 30));
            assertThat(s.getStartsAt()).isEqualTo(Instant.parse("2026-10-25T00:30:00Z"));
        });
    }
}
