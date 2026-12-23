package com.classchange.scheduling;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional
class AcademicCalendarTest extends AbstractIntegrationTest {

    private static final ZoneId CAMPUS = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 3, 2);
    private static final LocalDate FRIDAY = LocalDate.of(2026, 3, 6);

    @Autowired
    private TermRepository terms;

    @Autowired
    private AcademicCalendarRepository calendar;

    @Autowired
    private AcademicCalendarService service;

    private Term springTerm() {
        return terms.saveAndFlush(new Term("Spring 2026", CAMPUS, MONDAY, FRIDAY));
    }

    private void fill(UUID termId, LocalDate from, LocalDate to, DayKind kind) {
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            calendar.save(new AcademicCalendar(termId, d, kind));
        }
        calendar.flush();
    }

    @Test
    void aDayWithNoRowIsARefusalNotAnAssumedTeachingDay() {
        Term term = springTerm();
        fill(term.getId(), MONDAY, LocalDate.of(2026, 3, 4), DayKind.TEACHING);

        assertThatThrownBy(() -> service.teachingDays(term.getId(), MONDAY, FRIDAY))
                .isInstanceOf(IncompleteCalendarException.class);
    }

    @Test
    void theRefusalNamesEveryDayItCouldNotAccountFor() {
        Term term = springTerm();
        fill(term.getId(), MONDAY, LocalDate.of(2026, 3, 4), DayKind.TEACHING);

        assertThatThrownBy(() -> service.assertFullCoverage(term.getId(), MONDAY, FRIDAY))
                .isInstanceOf(IncompleteCalendarException.class)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories
                        .type(IncompleteCalendarException.class))
                .extracting(IncompleteCalendarException::getMissingDates)
                .isEqualTo(List.of(LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 6)));
    }

    @Test
    void aHolidayIsCoveredButIsNotATeachingDay() {
        Term term = springTerm();
        LocalDate liberationDay = LocalDate.of(2026, 3, 3);
        fill(term.getId(), MONDAY, MONDAY, DayKind.TEACHING);
        fill(term.getId(), liberationDay, liberationDay, DayKind.HOLIDAY);
        fill(term.getId(), LocalDate.of(2026, 3, 4), FRIDAY, DayKind.TEACHING);

        List<LocalDate> teaching = service.teachingDays(term.getId(), MONDAY, FRIDAY);

        assertThat(teaching).containsExactly(
                MONDAY,
                LocalDate.of(2026, 3, 4),
                LocalDate.of(2026, 3, 5),
                FRIDAY);
    }

    @Test
    void aLateEveningInstantIsAlreadyTomorrowOnCampus() {
        Term term = new Term("Spring 2026", CAMPUS, MONDAY, FRIDAY);

        assertThat(term.localDateOf(Instant.parse("2026-03-02T22:30:00Z")))
                .isEqualTo(LocalDate.of(2026, 3, 3));
    }

    @Test
    void anEveningInstantIsStillTodayOnCampusWhereverTheBuildRuns() {
        Term term = new Term("Spring 2026", CAMPUS, MONDAY, FRIDAY);

        assertThat(term.localDateOf(Instant.parse("2026-03-02T20:00:00Z")))
                .isEqualTo(MONDAY);
    }

    @Test
    void theCampusZoneIsStoredAsAnIanaNameNotAnOffset() {
        Term term = terms.save(new Term("Spring 2026", CAMPUS, MONDAY, FRIDAY));

        assertThat(terms.findById(term.getId()).orElseThrow().getCampusZone())
                .isEqualTo(CAMPUS);
    }
}
