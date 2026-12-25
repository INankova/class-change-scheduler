package com.classchange.web;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.UnknownAnnouncementException;
import com.classchange.scheduling.UnknownSessionException;
import com.classchange.web.CalendarView.CalendarsResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/announcements/{announcementId}/calendars")
class CalendarController {

    private static final int AT_MOST_DAYS = 14;

    private final AnnouncementService announcements;
    private final CalendarView view;

    CalendarController(AnnouncementService announcements, CalendarView view) {
        this.announcements = announcements;
        this.view = view;
    }

    @GetMapping
    CalendarsResponse calendars(@RequestHeader("X-Instructor-Id") UUID instructorId,
                                @PathVariable UUID announcementId,
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                LocalDate from,
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("the window ends before it starts: "
                    + from + " to " + to);
        }
        if (ChronoUnit.DAYS.between(from, to) >= AT_MOST_DAYS) {
            throw new IllegalArgumentException("an overlay covers at most " + AT_MOST_DAYS
                    + " days, not " + (ChronoUnit.DAYS.between(from, to) + 1));
        }
        ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
        return view.of(mine.getSessionId(), instructorId, from, to);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Refusal tooWide(IllegalArgumentException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler({ UnknownAnnouncementException.class, UnknownSessionException.class })
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal notFound(IllegalArgumentException e) {
        return new Refusal(e.getMessage());
    }
}
