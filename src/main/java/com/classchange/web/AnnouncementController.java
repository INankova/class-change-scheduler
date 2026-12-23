package com.classchange.web;

import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.MakeupAlreadyScheduledException;
import com.classchange.announcement.NoRecipientsException;
import com.classchange.announcement.ShortNoticeException;
import com.classchange.scheduling.UnknownSessionException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/announcements")
class AnnouncementController {

    private final AnnouncementService announcements;

    AnnouncementController(AnnouncementService announcements) {
        this.announcements = announcements;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AnnouncementResponse announce(@RequestHeader("X-Instructor-Id") UUID instructorId,
                                  @RequestBody AnnounceChangeRequest body) {
        ChangeAnnouncement announcement = announcements.announce(AnnounceChange.of(body.type(),
                body.sessionId(), instructorId, body.reason(), body.message(), body.requestMakeup(),
                body.overrideShortNotice()));
        return new AnnouncementResponse(announcement.getId(), announcement.getType(),
                announcement.getSessionId(), announcement.getStatus(),
                announcement.getAffectedStudentCount(), announcement.getCreatedAt(),
                announcement.getNotifiedAt(), announcement.getUndoDeadline());
    }

    @ExceptionHandler(UnknownSessionException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal unknownSession(UnknownSessionException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler({ NoRecipientsException.class, MakeupAlreadyScheduledException.class,
            ShortNoticeException.class })
    @ResponseStatus(HttpStatus.CONFLICT)
    Refusal refused(IllegalStateException e) {
        return new Refusal(e.getMessage());
    }
}
