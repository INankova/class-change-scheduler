package com.classchange.web;

import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.MakeupAlreadyScheduledException;
import com.classchange.announcement.NoRecipientsException;
import com.classchange.announcement.NothingToRemindAboutException;
import com.classchange.announcement.NothingToWithdrawException;
import com.classchange.announcement.RemindedTooRecentlyException;
import com.classchange.announcement.ShortNoticeException;
import com.classchange.announcement.TooMuchAtOnceException;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/announcements")
class AnnouncementController {

    private final AnnouncementService announcements;
    private final AnnouncementDelivery delivery;
    private final DeliveryView view;

    AnnouncementController(AnnouncementService announcements, AnnouncementDelivery delivery,
                           DeliveryView view) {
        this.announcements = announcements;
        this.delivery = delivery;
        this.view = view;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AnnouncementResponse announce(Caller.Instructor who,
                                  @RequestBody AnnounceChangeRequest body) {
        ChangeAnnouncement announcement = announcements.announce(new AnnounceChange(body.type(),
                body.sessionId(), who.id(), body.reason(), body.message(),
                body.requestMakeup(), body.overrideShortNotice(), body.coverInstructorId(),
                body.newStartsAt(), body.newRoomId(), body.originSessionId()));
        return new AnnouncementResponse(announcement.getId(), announcement.getType(),
                announcement.getSessionId(), announcement.getStatus(),
                announcement.getAffectedStudentCount(), announcement.getCreatedAt(),
                announcement.getNotifiedAt(), announcement.getUndoDeadline());
    }

    @PostMapping("/{announcementId}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdraw(Caller.Instructor who,
                  @PathVariable UUID announcementId) {
        announcements.withdraw(announcementId, who.id());
    }

    @PostMapping("/{announcementId}/reminders")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remind(Caller.Instructor who,
                @PathVariable UUID announcementId) {
        announcements.remind(announcementId, who.id());
    }

    @GetMapping("/{announcementId}/delivery")
    DeliveryResponse delivery(Caller.Instructor who,
                              @PathVariable UUID announcementId) {
        ChangeAnnouncement announcement = announcements.mine(announcementId, who.id());
        DeliveryReport report = delivery.of(announcement.getId());
        return view.of(announcement, report);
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
            NothingToWithdrawException.class, NothingToRemindAboutException.class })
    @ResponseStatus(HttpStatus.CONFLICT)
    Refusal refused(IllegalStateException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler(RemindedTooRecentlyException.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    Refusal tooSoon(RemindedTooRecentlyException e) {
        return new Refusal(view.notAgainUntil(e.getCanRemindFrom()));
    }

    @ExceptionHandler(TooMuchAtOnceException.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    Refusal tooMuch(TooMuchAtOnceException e) {
        return new Refusal(view.roomAgainIn(e.getPlainly(), e.getRoomAgainAt()));
    }
}
