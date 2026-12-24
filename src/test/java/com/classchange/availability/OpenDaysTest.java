package com.classchange.availability;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.scheduling.AcademicCalendarRepository;
import com.classchange.scheduling.DayKind;
import com.classchange.scheduling.IncompleteCalendarException;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.UnknownTermException;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenDaysTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final LocalDate FRIDAY = MONDAY.plusDays(4);

    @Autowired
    private TeachingHours hours;

    @Autowired
    private TermRepository terms;

    @Autowired
    private AcademicCalendarRepository calendar;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE term_period_start, academic_calendar, term RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void onlyTeachingDaysAreOpen() {
        UUID term = aTermTeaching(LocalTime.of(8, 0), LocalTime.of(20, 0));
        markEveryDay(term, DayKind.TEACHING);
        replaceKind(term, MONDAY.plusDays(2), DayKind.HOLIDAY);

        OpenDays open = hours.inWindow(term, MONDAY, FRIDAY);

        assertThat(open.days()).containsExactly(MONDAY, MONDAY.plusDays(1), MONDAY.plusDays(3),
                FRIDAY);
        assertThat(open.calendarOpen()).hasSize(4);
    }

    @Test
    void aDayIsOpenOnlyInsideTheTermsTeachingHours() {
        UUID term = aTermTeaching(LocalTime.of(9, 0), LocalTime.of(17, 0));
        markEveryDay(term, DayKind.TEACHING);

        OpenDays open = hours.inWindow(term, MONDAY, MONDAY);

        assertThat(open.calendarOpen()[0])
                .isEqualTo(SlotGrid.between(LocalTime.of(9, 0), LocalTime.of(17, 0)));
        assertThat(isOpenAt(open, 0, LocalTime.of(8, 45))).isFalse();
        assertThat(isOpenAt(open, 0, LocalTime.of(9, 0))).isTrue();
        assertThat(isOpenAt(open, 0, LocalTime.of(16, 45))).isTrue();
        assertThat(isOpenAt(open, 0, LocalTime.of(17, 0))).isFalse();
    }

    @Test
    void withNoPeriodsConfiguredEveryHalfHourIsABoundary() {
        UUID term = aTermTeaching(LocalTime.of(8, 0), LocalTime.of(20, 0));
        markEveryDay(term, DayKind.TEACHING);

        OpenDays open = hours.inWindow(term, MONDAY, MONDAY);

        assertThat(open.periodStarts()[0]).isEqualTo(SlotGrid.everyHalfHour());
    }

    @Test
    void configuredPeriodsReplaceTheHalfHourDefault() {
        UUID term = aTermTeaching(LocalTime.of(8, 0), LocalTime.of(20, 0));
        schedulePeriods(term, Set.of(LocalTime.of(8, 0), LocalTime.of(9, 45), LocalTime.of(11, 30)));
        markEveryDay(term, DayKind.TEACHING);

        OpenDays open = hours.inWindow(term, MONDAY, MONDAY);

        assertThat(startsIn(open.periodStarts()[0])).containsExactly(
                SlotGrid.slotOf(LocalTime.of(8, 0)),
                SlotGrid.slotOf(LocalTime.of(9, 45)),
                SlotGrid.slotOf(LocalTime.of(11, 30)));
        assertThat(open.periodStarts()[0]).isNotEqualTo(SlotGrid.everyHalfHour());
    }

    @Test
    void aPeriodOutsideTheTeachingHoursNeverSurvivesTheIntersection() {
        UUID term = aTermTeaching(LocalTime.of(9, 0), LocalTime.of(17, 0));
        schedulePeriods(term, Set.of(LocalTime.of(7, 30), LocalTime.of(9, 0)));
        markEveryDay(term, DayKind.TEACHING);

        OpenDays open = hours.inWindow(term, MONDAY, MONDAY);

        assertThat(startsIn(open.periodStarts()[0] & open.calendarOpen()[0]))
                .containsExactly(SlotGrid.slotOf(LocalTime.of(9, 0)));
    }

    @Test
    void aWindowWithNoTeachingDaysComesBackEmptyRatherThanNull() {
        UUID term = aTermTeaching(LocalTime.of(8, 0), LocalTime.of(20, 0));
        markEveryDay(term, DayKind.TEACHING);
        assertThat(hours.inWindow(term, MONDAY, FRIDAY).days()).isNotEmpty();
        markEveryDay(term, DayKind.HOLIDAY);

        OpenDays open = hours.inWindow(term, MONDAY, FRIDAY);

        assertThat(open.days()).isEmpty();
        assertThat(open.calendarOpen()).isEmpty();
        assertThat(open.periodStarts()).isEmpty();
    }

    @Test
    void aWindowTheCalendarDoesNotCoverIsRefusedRatherThanSilentlyShorter() {
        UUID term = aTermTeaching(LocalTime.of(8, 0), LocalTime.of(20, 0));
        markEveryDay(term, DayKind.TEACHING);

        assertThat(hours.inWindow(term, MONDAY, FRIDAY).days()).hasSize(5);
        assertThatThrownBy(() -> hours.inWindow(term, MONDAY, FRIDAY.plusDays(1)))
                .isInstanceOf(IncompleteCalendarException.class);
    }

    @Test
    void anUnknownTermIsRefusedRatherThanLookingLikeAClosedOne() {
        UUID term = aTermTeaching(LocalTime.of(8, 0), LocalTime.of(20, 0));
        markEveryDay(term, DayKind.TEACHING);

        assertThat(hours.inWindow(term, MONDAY, MONDAY).days()).hasSize(1);
        assertThatThrownBy(() -> hours.inWindow(UUID.randomUUID(), MONDAY, MONDAY))
                .isInstanceOf(UnknownTermException.class);
    }

    @Test
    void aTermWhoseHoursRunBackwardsIsRefusedByTheDatabase() {
        assertThatThrownBy(() -> aTermTeaching(LocalTime.of(20, 0), LocalTime.of(8, 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void teachingHoursOffTheGridAreRefusedByTheDatabase() {
        assertThatThrownBy(() -> aTermTeaching(LocalTime.of(8, 7), LocalTime.of(20, 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void teachingHoursOutsideTheGriddedDayAreRefusedByTheDatabase() {
        assertThatThrownBy(() -> aTermTeaching(LocalTime.of(6, 0), LocalTime.of(20, 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> aTermTeaching(LocalTime.of(8, 0), LocalTime.of(22, 15)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aPeriodStartOffTheGridIsRefusedByTheDatabase() {
        UUID term = aTermTeaching(LocalTime.of(8, 0), LocalTime.of(20, 0));

        assertThatThrownBy(() -> schedulePeriods(term, Set.of(LocalTime.of(9, 7))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static boolean isOpenAt(OpenDays open, int day, LocalTime time) {
        return (open.calendarOpen()[day] & (1L << SlotGrid.slotOf(time))) != 0;
    }

    private static List<Integer> startsIn(long mask) {
        List<Integer> starts = new java.util.ArrayList<>();
        for (long bits = mask; bits != 0; bits &= bits - 1) {
            starts.add(Long.numberOfTrailingZeros(bits));
        }
        return starts;
    }

    private UUID aTermTeaching(LocalTime from, LocalTime to) {
        return terms.saveAndFlush(new Term("Spring 2026", SOFIA, MONDAY, FRIDAY.plusDays(30),
                from, to)).getId();
    }

    private void schedulePeriods(UUID termId, Set<LocalTime> starts) {
        Term term = terms.findById(termId).orElseThrow();
        term.schedulePeriodsAt(starts);
        terms.saveAndFlush(term);
    }

    private void markEveryDay(UUID termId, DayKind kind) {
        jdbc.update("DELETE FROM academic_calendar WHERE term_id = ?", termId);
        for (LocalDate day = MONDAY; !day.isAfter(FRIDAY); day = day.plusDays(1)) {
            calendar.save(new com.classchange.scheduling.AcademicCalendar(termId, day, kind));
        }
        calendar.flush();
    }

    private void replaceKind(UUID termId, LocalDate date, DayKind kind) {
        jdbc.update("UPDATE academic_calendar SET kind = ? WHERE term_id = ? AND calendar_date = ?",
                kind.name(), termId, date);
    }
}
