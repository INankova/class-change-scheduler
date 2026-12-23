package com.classchange.scheduling;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class SessionMaterializationService {

    private final ClassSeriesRepository allSeries;
    private final TermRepository terms;
    private final AcademicCalendarService calendar;
    private final SessionPublisher publisher;

    SessionMaterializationService(ClassSeriesRepository allSeries, TermRepository terms,
                                  AcademicCalendarService calendar, SessionPublisher publisher) {
        this.allSeries = allSeries;
        this.terms = terms;
        this.calendar = calendar;
        this.publisher = publisher;
    }

    public MaterializationResult materialize(UUID seriesId) {
        ClassSeries series = allSeries.findById(seriesId)
                .orElseThrow(() -> new IllegalArgumentException("no series " + seriesId));
        Term term = terms.findById(series.getTermId())
                .orElseThrow(() -> new IllegalArgumentException("no term " + series.getTermId()));

        Set<LocalDate> teachingDays = Set.copyOf(
                calendar.teachingDays(term.getId(), term.getStartDate(), term.getEndDate()));
        ZoneId campus = term.getCampusZone();

        List<ClassSession> published = new ArrayList<>();
        List<MaterializationConflict> conflicts = new ArrayList<>();

        for (LocalDate date = term.getStartDate(); !date.isAfter(term.getEndDate()); date = date.plusDays(1)) {
            if (date.getDayOfWeek() != series.getDayOfWeek() || !teachingDays.contains(date)) {
                continue;
            }

            LocalDateTime localStart = LocalDateTime.of(date, series.getLocalStartTime());
            List<ZoneOffset> validOffsets = campus.getRules().getValidOffsets(localStart);
            if (validOffsets.isEmpty()) {
                conflicts.add(new MaterializationConflict(date, MaterializationConflict.Reason.CLOCK_HAS_NO_SUCH_TIME,
                        localStart + " never happens in " + campus));
                continue;
            }

            ZonedDateTime start = ZonedDateTime.ofLocal(localStart, campus, validOffsets.getFirst());
            ZonedDateTime end = start.plus(series.getDuration());

            try {
                published.add(publisher.publish(series, start, end));
            } catch (RoomUnavailableException e) {
                conflicts.add(new MaterializationConflict(date, MaterializationConflict.Reason.ROOM_TAKEN,
                        e.getMessage()));
            } catch (InstructorUnavailableException e) {
                conflicts.add(new MaterializationConflict(date, MaterializationConflict.Reason.INSTRUCTOR_BUSY,
                        e.getMessage()));
            }
        }

        return new MaterializationResult(List.copyOf(published), List.copyOf(conflicts));
    }
}
