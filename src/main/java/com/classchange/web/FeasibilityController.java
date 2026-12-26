package com.classchange.web;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.UnknownAnnouncementException;
import com.classchange.makeup.proposal.ManualChoice;
import com.classchange.scheduling.UnknownSessionException;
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
@RequestMapping("/api/announcements/{announcementId}/feasibility")
class FeasibilityController {

    private final AnnouncementService announcements;
    private final ManualChoice manual;
    private final FeasibilityView view;
    private final Clock clock;

    FeasibilityController(AnnouncementService announcements, ManualChoice manual,
                          FeasibilityView view, Clock clock) {
        this.announcements = announcements;
        this.manual = manual;
        this.view = view;
        this.clock = clock;
    }

    @GetMapping
    FeasibilityResponse weigh(@RequestHeader("X-Instructor-Id") UUID instructorId,
                              @PathVariable UUID announcementId,
                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                              LocalDate date,
                              @RequestParam @DateTimeFormat(pattern = "HH:mm")
                              LocalTime startTime,
                              @RequestParam(required = false) UUID roomId) {
        ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
        return view.of(manual.weigh(mine.getSessionId(), date, startTime, roomId, clock.instant()),
                roomId);
    }

    @ExceptionHandler({ UnknownAnnouncementException.class, UnknownSessionException.class })
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal notFound(IllegalArgumentException e) {
        return new Refusal(e.getMessage());
    }
}
