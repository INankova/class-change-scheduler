package com.classchange.availability;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.scheduling.AcademicCalendarService;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.scheduling.UnknownTermException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeachingHours {

    private final TermRepository terms;
    private final AcademicCalendarService calendar;

    TeachingHours(TermRepository terms, AcademicCalendarService calendar) {
        this.terms = terms;
        this.calendar = calendar;
    }

    @Transactional(readOnly = true)
    public OpenDays inWindow(UUID termId, LocalDate from, LocalDate to) {
        return inWindow(termId, from, to, LocalTime.MIN);
    }

    @Transactional(readOnly = true)
    public OpenDays inWindow(UUID termId, LocalDate from, LocalDate to,
                             LocalTime noEarlierEndThan) {
        Term term = terms.findById(termId).orElseThrow(() -> new UnknownTermException(termId));
        List<LocalDate> days = calendar.teachingDays(termId, from, to);

        LocalTime ends = term.getTeachingTo().isAfter(noEarlierEndThan)
                ? term.getTeachingTo() : noEarlierEndThan;
        long open = SlotGrid.between(term.getTeachingFrom(), ends);
        long boundaries = boundariesOf(term.getPeriodStarts());

        long[] calendarOpen = new long[days.size()];
        long[] periodStarts = new long[days.size()];
        for (int day = 0; day < days.size(); day++) {
            calendarOpen[day] = open;
            periodStarts[day] = boundaries;
        }
        return new OpenDays(days, calendarOpen, periodStarts);
    }

    private static long boundariesOf(Set<LocalTime> configured) {
        if (configured.isEmpty()) {
            return SlotGrid.everyHalfHour();
        }
        long boundaries = 0L;
        for (LocalTime start : configured) {
            boundaries |= 1L << SlotGrid.slotOf(start);
        }
        return boundaries;
    }
}
