package com.classchange.web;

import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.MakeupAlreadyScheduledException;
import com.classchange.announcement.NoRecipientsException;
import com.classchange.announcement.NothingToWithdrawException;
import com.classchange.announcement.ShortNoticeException;
import com.classchange.announcement.UnknownAnnouncementException;
import com.classchange.announcement.WithdrawalTooLateException;
import com.classchange.notification.AnnouncementDelivery;
import com.classchange.notification.DeliveryReport;
import com.classchange.scheduling.UnknownSessionException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
    private final AnnouncementDelivery delivery;

    AnnouncementController(AnnouncementService announcements, AnnouncementDelivery delivery) {
        this.announcements = announcements;
        this.delivery = delivery;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AnnouncementResponse announce(@RequestHeader("X-Instructor-Id") UUID instructorId,
                                  @RequestBody AnnounceChangeRequest body) {
        ChangeAnnouncement announcement = announcements.announce(new AnnounceChange(body.type(),
                body.sessionId(), instructorId, body.reason(), body.message(),
                body.requestMakeup(), body.overrideShortNotice(), body.coverInstructorId(),
                body.newStartsAt(), body.newRoomId(), body.originSessionId()));
        return new AnnouncementResponse(announcement.getId(), announcement.getType(),
                announcement.getSessionId(), announcement.getStatus(),
                announcement.getAffectedStudentCount(), announcement.getCreatedAt(),
                announcement.getNotifiedAt(), announcement.getUndoDeadline());
    }

    @PostMapping("/{announcementId}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdraw(@RequestHeader("X-Instructor-Id") UUID instructorId,
                  @PathVariable UUID announcementId) {
        announcements.withdraw(announcementId, instructorId);
    }

    @GetMapping("/{announcementId}/delivery")
    DeliveryResponse delivery(@RequestHeader("X-Instructor-Id") UUID instructorId,
                              @PathVariable UUID announcementId) {
        ChangeAnnouncement announcement = announcements.mine(announcementId, instructorId);
        DeliveryReport report = delivery.of(announcement.getId());
        return new DeliveryResponse(announcement.getNotifiedAt(), report.notified(), report.read(),
                report.acknowledged(), report.emailFailed(), report.emailNotSent(),
                report.unread());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Refusal incomplete(IllegalArgumentException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler({ UnknownSessionException.class, UnknownAnnouncementException.class })
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal notFound(IllegalArgumentException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler({ NoRecipientsException.class, MakeupAlreadyScheduledException.class,
            ShortNoticeException.class, WithdrawalTooLateException.class,
            NothingToWithdrawException.class })
    @ResponseStatus(HttpStatus.CONFLICT)
    Refusal refused(IllegalStateException e) {
        return new Refusal(e.getMessage());
    }
}
