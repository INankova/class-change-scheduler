package com.classchange.web;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.ScheduledHour;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/instructors/me")
class InstructorWeekController {

    private static final int DAYS_IN_A_WEEK = 7;

    private final ClassSessionRepository sessions;

    InstructorWeekController(ClassSessionRepository sessions) {
        this.sessions = sessions;
    }

    @GetMapping("/week")
    WeekResponse week(@RequestHeader("X-Instructor-Id") UUID instructorId,
                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from) {
        LocalDate to = from.plusDays(DAYS_IN_A_WEEK - 1L);
        Map<LocalDate, List<WeekSession>> byDate = sessions.findWeekOf(instructorId, from, to).stream()
                .map(InstructorWeekController::present)
                .collect(Collectors.groupingBy(WeekSession::localDate));

        List<WeekDay> days = new ArrayList<>(DAYS_IN_A_WEEK);
        for (int offset = 0; offset < DAYS_IN_A_WEEK; offset++) {
            LocalDate date = from.plusDays(offset);
            days.add(new WeekDay(date, byDate.getOrDefault(date, List.of())));
        }
        return new WeekResponse(from, to, days);
    }

    private static WeekSession present(ScheduledHour hour) {
        ZoneId zone = ZoneId.of(hour.zoneId());
        return new WeekSession(hour.sessionId(), hour.courseCode(), hour.courseTitle(),
                hour.startsAt(), hour.endsAt(), hour.localDate(), hour.localStartTime(),
                hour.endsAt().atZone(zone).toLocalTime(), hour.zoneId(), hour.status(),
                hour.roomCode());
    }
}
