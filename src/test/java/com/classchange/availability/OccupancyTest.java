package com.classchange.availability;

import java.time.Duration;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
import com.classchange.scheduling.RoomBooking;
import com.classchange.scheduling.RoomBookingRepository;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.SubjectType;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.scheduling.Unavailability;
import com.classchange.scheduling.UnavailabilityRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class OccupancyTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final List<LocalDate> THE_WEEK = List.of(MONDAY, MONDAY.plusDays(1));

    @Autowired
    private Occupancy occupancy;

    @Autowired
    private TermRepository terms;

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
    private UnavailabilityRepository blackouts;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID instructor;
    private UUID group;
    private UUID room;
    private UUID series;

    @BeforeEach
    void aScheduleWithOneSeries() {
        emptyTheSchema();
        instructor = UUID.randomUUID();
        group = UUID.randomUUID();
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, MONDAY,
                MONDAY.plusDays(60))).getId();
        UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        room = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        series = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.MONDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group)), Set.of())).getId();
    }

    @AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE unavailability, class_session, room_booking, class_series_group,
                    class_series_feature, class_series, course, room, building,
                    academic_calendar, term RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void aSessionBlocksItsInstructor() {
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.SCHEDULED);

        long busy = occupancy.instructorsBusy(Set.of(instructor), THE_WEEK, SOFIA)
                .get(instructor)[0];

        assertThat(slotsIn(busy)).containsExactly(12, 13, 14, 15, 16, 17);
    }

    @Test
    void aCancelledSessionBlocksNobody() {
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.CANCELLED);

        assertThat(occupancy.instructorsBusy(Set.of(instructor), THE_WEEK, SOFIA)
                .get(instructor)[0]).isZero();
        assertThat(occupancy.groupsBusy(Set.of(group), THE_WEEK, SOFIA).get(group)[0]).isZero();
    }

    @Test
    void aMakeupSessionBlocksLikeAnyOther() {
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.MAKEUP);

        assertThat(occupancy.instructorsBusy(Set.of(instructor), THE_WEEK, SOFIA)
                .get(instructor)[0]).isNotZero();
    }

    @Test
    void aSessionBlocksEveryGroupOfItsSeries() {
        UUID second = UUID.randomUUID();
        jdbc.update("INSERT INTO class_series_group (series_id, group_id) VALUES (?, ?)",
                series, second);
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.SCHEDULED);

        Map<UUID, long[]> busy = occupancy.groupsBusy(Set.of(group, second), THE_WEEK, SOFIA);

        assertThat(slotsIn(busy.get(group)[0])).containsExactly(12, 13, 14, 15, 16, 17);
        assertThat(busy.get(second)[0]).isEqualTo(busy.get(group)[0]);
    }

    @Test
    void anActiveBookingBlocksItsRoom() {
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.SCHEDULED);

        assertThat(slotsIn(occupancy.roomsBusy(Set.of(room), THE_WEEK, SOFIA).get(room)[0]))
                .containsExactly(12, 13, 14, 15, 16, 17);
    }

    @Test
    void aReleasedBookingBlocksNothing() {
        UUID bookingId = aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.SCHEDULED);
        jdbc.update("UPDATE room_booking SET status = 'RELEASED' WHERE id = ?", bookingId);

        assertThat(occupancy.roomsBusy(Set.of(room), THE_WEEK, SOFIA).get(room)[0]).isZero();
    }

    @Test
    void aBlackoutBlocksItsOwnSubjectAndNobodyElse() {
        UUID alsoThisId = instructor;
        blackout(SubjectType.INSTRUCTOR, instructor, MONDAY, LocalTime.of(13, 0),
                LocalTime.of(14, 0));

        assertThat(slotsIn(occupancy.instructorsBusy(Set.of(alsoThisId), THE_WEEK, SOFIA)
                .get(alsoThisId)[0])).containsExactly(24, 25, 26, 27);
        assertThat(occupancy.roomsBusy(Set.of(room), THE_WEEK, SOFIA).get(room)[0]).isZero();
        assertThat(occupancy.groupsBusy(Set.of(group), THE_WEEK, SOFIA).get(group)[0]).isZero();
    }

    @Test
    void aBlackoutOnAGroupBlocksTheGroupAndARoomBlackoutTheRoom() {
        blackout(SubjectType.GROUP, group, MONDAY, LocalTime.of(13, 0), LocalTime.of(14, 0));
        blackout(SubjectType.ROOM, room, MONDAY.plusDays(1), LocalTime.of(9, 0),
                LocalTime.of(10, 0));

        assertThat(slotsIn(occupancy.groupsBusy(Set.of(group), THE_WEEK, SOFIA).get(group)[0]))
                .containsExactly(24, 25, 26, 27);
        assertThat(slotsIn(occupancy.roomsBusy(Set.of(room), THE_WEEK, SOFIA).get(room)[1]))
                .containsExactly(8, 9, 10, 11);
    }

    @Test
    void aBlackoutAndASessionAddUpRatherThanReplacingEachOther() {
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.SCHEDULED);
        blackout(SubjectType.INSTRUCTOR, instructor, MONDAY, LocalTime.of(13, 0),
                LocalTime.of(14, 0));

        assertThat(slotsIn(occupancy.instructorsBusy(Set.of(instructor), THE_WEEK, SOFIA)
                .get(instructor)[0]))
                .containsExactly(12, 13, 14, 15, 16, 17, 24, 25, 26, 27);
    }

    @Test
    void aBlackoutThatStopsOnASlotBoundaryLeavesTheNextSlotFree() {
        blackout(SubjectType.INSTRUCTOR, instructor, MONDAY, LocalTime.of(10, 0),
                LocalTime.of(11, 30));

        assertThat(slotsIn(occupancy.instructorsBusy(Set.of(instructor), THE_WEEK, SOFIA)
                .get(instructor)[0]))
                .containsExactly(12, 13, 14, 15, 16, 17)
                .doesNotContain(18);
    }

    @Test
    void anotherSubjectsCommitmentsDoNotBlockThisOne() {
        UUID somebodyElse = UUID.randomUUID();
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.SCHEDULED);
        blackout(SubjectType.INSTRUCTOR, somebodyElse, MONDAY, LocalTime.of(13, 0),
                LocalTime.of(14, 0));

        Map<UUID, long[]> busy = occupancy.instructorsBusy(Set.of(instructor, somebodyElse),
                THE_WEEK, SOFIA);

        assertThat(slotsIn(busy.get(instructor)[0])).containsExactly(12, 13, 14, 15, 16, 17);
        assertThat(slotsIn(busy.get(somebodyElse)[0])).containsExactly(24, 25, 26, 27);
    }

    @Test
    void aCommitmentOutsideTheWindowBlocksNothingInIt() {
        aMeetingAt(MONDAY.plusDays(5), LocalTime.of(10, 0), SessionStatus.SCHEDULED);
        blackout(SubjectType.INSTRUCTOR, instructor, MONDAY.plusDays(5), LocalTime.of(13, 0),
                LocalTime.of(14, 0));

        long[] busy = occupancy.instructorsBusy(Set.of(instructor), THE_WEEK, SOFIA)
                .get(instructor);

        assertThat(busy).containsExactly(0L, 0L);
    }

    @Test
    void everySubjectAskedAboutComesBackEvenWhenNothingBlocksIt() {
        UUID idle = UUID.randomUUID();

        Map<UUID, long[]> busy = occupancy.instructorsBusy(Set.of(instructor, idle), THE_WEEK,
                SOFIA);

        assertThat(busy).containsOnlyKeys(instructor, idle);
        assertThat(busy.get(idle)).hasSize(THE_WEEK.size()).containsExactly(0L, 0L);
    }

    @Test
    void askingAboutNobodyReturnsNothingRatherThanEverybody() {
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.SCHEDULED);

        assertThat(occupancy.instructorsBusy(Set.of(instructor), THE_WEEK, SOFIA)).isNotEmpty();
        assertThat(occupancy.instructorsBusy(Set.of(), THE_WEEK, SOFIA)).isEmpty();
        assertThat(occupancy.groupsBusy(Set.of(), THE_WEEK, SOFIA)).isEmpty();
        assertThat(occupancy.roomsBusy(Set.of(), THE_WEEK, SOFIA)).isEmpty();
    }

    @Test
    void aWindowOfNoDaysAsksTheDatabaseNothing() {
        aMeetingAt(MONDAY, LocalTime.of(10, 0), SessionStatus.SCHEDULED);

        assertThat(occupancy.instructorsBusy(Set.of(instructor), List.of(), SOFIA)
                .get(instructor)).isEmpty();
    }

    private UUID aMeetingAt(LocalDate day, LocalTime time, SessionStatus status) {
        ZonedDateTime start = ZonedDateTime.of(day, time, SOFIA);
        UUID bookingId = bookings.saveAndFlush(new RoomBooking(room, start.toInstant(),
                start.plusMinutes(90).toInstant())).getId();
        sessions.saveAndFlush(new ClassSession(series, instructor, start, start.plusMinutes(90),
                bookingId, status));
        return bookingId;
    }

    private void blackout(SubjectType type, UUID subject, LocalDate day, LocalTime from,
                          LocalTime to) {
        blackouts.saveAndFlush(new Unavailability(type, subject,
                instantAt(day, from), instantAt(day, to), "away"));
    }

    private static Instant instantAt(LocalDate day, LocalTime time) {
        return ZonedDateTime.of(day, time, SOFIA).toInstant();
    }

    private static List<Integer> slotsIn(long mask) {
        List<Integer> slots = new ArrayList<>();
        for (long bits = mask; bits != 0; bits &= bits - 1) {
            slots.add(Long.numberOfTrailingZeros(bits));
        }
        return slots;
    }
}
