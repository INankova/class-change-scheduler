package com.classchange.web;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.classchange.announcement.AnnouncementStatus;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.ChangeAnnouncementRepository;
import com.classchange.scheduling.ClassSessionRepository;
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
    private final ChangeAnnouncementRepository announcements;
    private final WeekView view;

    InstructorWeekController(ClassSessionRepository sessions,
                             ChangeAnnouncementRepository announcements, WeekView view) {
        this.sessions = sessions;
        this.announcements = announcements;
        this.view = view;
    }

    @GetMapping("/awaiting-makeup")
    List<WeekSession> awaitingMakeup(@RequestHeader("X-Instructor-Id") UUID instructorId) {
        List<UUID> cancelled = announcements
                .findByActorInstructorIdAndStatusOrderByCreatedAt(instructorId,
                        AnnouncementStatus.AWAITING_MAKEUP)
                .stream()
                .map(ChangeAnnouncement::getSessionId)
                .toList();
        return cancelled.isEmpty() ? List.of() : view.of(sessions.describeAll(cancelled));
    }

    @GetMapping("/week")
    WeekResponse week(@RequestHeader("X-Instructor-Id") UUID instructorId,
                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from) {
        LocalDate to = from.plusDays(DAYS_IN_A_WEEK - 1L);
        Map<LocalDate, List<WeekSession>> byDate = view
                .of(sessions.findWeekOf(instructorId, from, to)).stream()
                .collect(Collectors.groupingBy(WeekSession::localDate));

        List<WeekDay> days = new ArrayList<>(DAYS_IN_A_WEEK);
        for (int offset = 0; offset < DAYS_IN_A_WEEK; offset++) {
            LocalDate date = from.plusDays(offset);
            days.add(new WeekDay(date, byDate.getOrDefault(date, List.of())));
        }
        return new WeekResponse(from, to, days);
    }
}
