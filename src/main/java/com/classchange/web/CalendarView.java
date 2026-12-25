package com.classchange.web;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.Snapshots;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.stereotype.Component;

@Component
class CalendarView {

    private static final DateTimeFormatter ABBREVIATION = DateTimeFormatter.ofPattern("zzz");

    private final Snapshots snapshots;
    private final StudentGroupRepository groups;

    CalendarView(Snapshots snapshots, StudentGroupRepository groups) {
        this.snapshots = snapshots;
        this.groups = groups;
    }

    CalendarsResponse of(UUID sessionId, UUID instructorId, LocalDate from, LocalDate to) {
        AvailabilitySnapshot snapshot = snapshots.forSession(sessionId, from, to);
        List<LocalDate> days = snapshot.days();

        List<Span> teachingHours = new ArrayList<>();
        for (int day = 0; day < days.size(); day++) {
            teachingHours.addAll(runs(days.get(day), snapshot.calendarOpen()[day]));
        }

        List<Calendar> calendars = new ArrayList<>();
        calendars.add(new Calendar(instructorId, "Your classes", CalendarKind.INSTRUCTOR, 0,
                busyIn(days, snapshot.calendarOpen(), snapshot.instructorFree())));

        Map<UUID, String> codes = new LinkedHashMap<>();
        for (StudentGroup group : groups.findAllById(snapshot.groupFree().keySet())) {
            codes.put(group.getId(), group.getCode());
        }
        snapshot.groupFree().forEach((groupId, free) -> calendars.add(new Calendar(groupId,
                codes.getOrDefault(groupId, "a group"), CalendarKind.GROUP,
                snapshot.groupSizes().getOrDefault(groupId, 0),
                busyIn(days, snapshot.calendarOpen(), free))));

        return new CalendarsResponse(snapshot.campusZone().getId(),
                said(snapshot.campusZone(), days), days, teachingHours, calendars);
    }

    private static List<Span> busyIn(List<LocalDate> days, long[] open, long[] free) {
        List<Span> busy = new ArrayList<>();
        for (int day = 0; day < days.size(); day++) {
            busy.addAll(runs(days.get(day), open[day] & ~free[day]));
        }
        return busy;
    }

    private static List<Span> runs(LocalDate day, long slots) {
        List<Span> spans = new ArrayList<>();
        int slot = 0;
        while (slot < SlotGrid.SLOTS_PER_DAY) {
            if ((slots & (1L << slot)) == 0) {
                slot++;
                continue;
            }
            int from = slot;
            while (slot < SlotGrid.SLOTS_PER_DAY && (slots & (1L << slot)) != 0) {
                slot++;
            }
            spans.add(new Span(day, SlotGrid.timeOf(from), endOf(slot)));
        }
        return spans;
    }

    private static LocalTime endOf(int afterLast) {
        return afterLast == SlotGrid.SLOTS_PER_DAY
                ? SlotGrid.timeOf(afterLast - 1).plusMinutes(15)
                : SlotGrid.timeOf(afterLast);
    }

    private static String said(ZoneId zone, List<LocalDate> days) {
        List<String> abbreviations = new ArrayList<>();
        for (LocalDate day : days) {
            String abbreviation = ZonedDateTime.of(day, LocalTime.NOON, zone).format(ABBREVIATION);
            if (!abbreviations.contains(abbreviation)) {
                abbreviations.add(abbreviation);
            }
        }
        return abbreviations.isEmpty() ? zone.getId()
                : zone.getId() + " (" + String.join(" then ", abbreviations) + ")";
    }

    record Span(LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startsAt,
                @JsonFormat(pattern = "HH:mm") LocalTime endsAt) {
    }

    record Calendar(UUID id, String name, CalendarKind kind, int headcount, List<Span> busy) {
    }

    record CalendarsResponse(String campusZone, String zoneSaid, List<LocalDate> days,
                             List<Span> teachingHours, List<Calendar> calendars) {
    }
}
