package com.classchange.announcement;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.events.ChangeAnnounced;
import com.classchange.announcement.events.ChangeReminded;
import com.classchange.announcement.events.ChangeFacts;
import com.classchange.announcement.events.MovedTo;
import com.classchange.announcement.events.ChangeWithdrawn;
import com.classchange.makeup.proposal.Proposals;
import com.classchange.scheduling.AffectedAudience;
import com.classchange.scheduling.AffectedStudent;
import com.classchange.scheduling.AffectedStudentsService;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBookingService;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.ScheduledHour;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.UnknownSessionException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnnouncementService {

    private static final Duration SHORT_NOTICE = Duration.ofHours(24);
    private static final Duration UNDO_WINDOW = Duration.ofSeconds(10);
    private final Duration makeupHold;
    private final Duration remindAgainAfter;
    private static final Set<SessionStatus> A_LIVE_MAKEUP =
            Set.of(SessionStatus.SCHEDULED, SessionStatus.MAKEUP);

    private final AffectedStudentsService affected;
    private final ClassSessionRepository sessions;
    private final ChangeAnnouncementRepository announcements;
    private final ApplicationEventPublisher events;
    private final RoomRepository rooms;
    private final RoomBookingService bookings;
    private final Proposals proposals;
    private final Journal journal;
    private final WhoseClassItIs whose;
    private final Clock clock;

    AnnouncementService(AffectedStudentsService affected, ClassSessionRepository sessions,
                        ChangeAnnouncementRepository announcements,
                        ApplicationEventPublisher events, RoomRepository rooms,
                        RoomBookingService bookings, Proposals proposals, Journal journal,
                        WhoseClassItIs whose, Clock clock,
                        @Value("${classchange.notification.makeup-hold}") Duration makeupHold,
                        @Value("${classchange.notification.reminder-min-interval}")
                        Duration remindAgainAfter) {
        this.makeupHold = makeupHold;
        this.remindAgainAfter = remindAgainAfter;
        this.affected = affected;
        this.sessions = sessions;
        this.announcements = announcements;
        this.events = events;
        this.rooms = rooms;
        this.bookings = bookings;
        this.proposals = proposals;
        this.journal = journal;
        this.whose = whose;
        this.clock = clock;
    }

    @Transactional
    public ChangeAnnouncement announce(AnnounceChange change) {
        requireItsOwnPayload(change);

        ClassSession session = sessions.findById(change.sessionId())
                .orElseThrow(() -> new UnknownSessionException(change.sessionId()));
        whose.onlyTheirsToChange(session.getId(), change.actorInstructorId());

        if (change.type() == ChangeType.CANCELLATION
                && sessions.existsByOriginSessionIdAndStatusIn(session.getId(), A_LIVE_MAKEUP)) {
            throw new MakeupAlreadyScheduledException(session.getId());
        }

        AffectedAudience audience = affected.forSession(session.getId());
        if (audience.distinctCount() == 0) {
            throw new NoRecipientsException(session.getId());
        }

        Instant now = clock.instant();
        Duration until = Duration.between(now, session.getStartsAt());
        boolean shortNotice = until.compareTo(SHORT_NOTICE) < 0;
        if (shortNotice && !change.overrideShortNotice()) {
            throw new ShortNoticeException(session.getId(), until);
        }

        int notices = HowManyNotices.forOneAnnouncement(audience.distinctCount(),
                change.coverInstructorId());
        journal.checkThereIsRoomFor(change.actorInstructorId(), notices, now);

        ChangeAnnouncement announcement =
                new ChangeAnnouncement(change, audience.distinctCount(), now);
        if (change.requestMakeup() && !shortNotice) {
            announcement.awaitMakeup(now.plus(makeupHold));
        } else {
            announcement.notified(now, now.plus(UNDO_WINDOW));
        }
        ChangeAnnouncement saved = announcements.saveAndFlush(announcement);
        journal.record(saved, audience.students().stream().map(AffectedStudent::studentId).toList(),
                audience.groups().size(), notices, now);
        if (saved.getStatus() == AnnouncementStatus.NOTIFIED) {
            events.publishEvent(describe(saved, audience, false));
        }
        return saved;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void releaseHeld(UUID announcementId) {
        ChangeAnnouncement waiting = announcements.findById(announcementId)
                .orElseThrow(() -> new UnknownAnnouncementException(announcementId));
        if (waiting.getStatus() != AnnouncementStatus.AWAITING_MAKEUP) {
            return;
        }
        AffectedAudience audience = affected.forSession(waiting.getSessionId());
        Instant now = clock.instant();
        waiting.notified(now, now.plus(UNDO_WINDOW));
        events.publishEvent(describe(announcements.saveAndFlush(waiting), audience, true));
    }

    @Transactional
    public void makeupConfirmed(UUID announcementId, MovedTo madeUpAt) {
        ChangeAnnouncement waiting = announcements.findById(announcementId)
                .orElseThrow(() -> new UnknownAnnouncementException(announcementId));
        if (waiting.getStatus() != AnnouncementStatus.AWAITING_MAKEUP) {
            throw new NothingToConfirmException(announcementId, waiting.getStatus());
        }
        AffectedAudience audience = affected.forSession(waiting.getSessionId());
        Instant now = clock.instant();
        waiting.notified(now, now.plus(UNDO_WINDOW));
        events.publishEvent(describe(announcements.saveAndFlush(waiting), audience, false,
                madeUpAt));
    }

    @Transactional
    public void remind(UUID announcementId, UUID instructorId) {
        ChangeAnnouncement announcement = announcements
                .findByIdAndActorInstructorId(announcementId, instructorId)
                .orElseThrow(() -> new UnknownAnnouncementException(announcementId));
        Instant now = clock.instant();
        Instant last = announcement.getLastRemindedAt();
        if (last != null && Duration.between(last, now).compareTo(remindAgainAfter) < 0) {
            throw new RemindedTooRecentlyException(announcementId, last.plus(remindAgainAfter));
        }
        remindAbout(announcement, now, false, true);
    }

    @Transactional
    public void remindAutomatically(UUID announcementId) {
        ChangeAnnouncement announcement = announcements.findById(announcementId)
                .orElseThrow(() -> new UnknownAnnouncementException(announcementId));
        Instant now = clock.instant();
        Instant last = announcement.getLastRemindedAt();
        boolean nudge = last == null
                || Duration.between(last, now).compareTo(remindAgainAfter) >= 0;
        remindAbout(announcement, now, true, nudge);
    }

    private void remindAbout(ChangeAnnouncement announcement, Instant now, boolean automatic,
                             boolean nudgeTheUnread) {
        if (announcement.getStatus() != AnnouncementStatus.NOTIFIED) {
            throw new NothingToRemindAboutException(announcement.getId(),
                    "it has not gone out to anyone");
        }
        ScheduledHour hour = sessions.describe(announcement.getSessionId())
                .orElseThrow(() -> new UnknownSessionException(announcement.getSessionId()));
        if (!hour.startsAt().isAfter(now)) {
            throw new NothingToRemindAboutException(announcement.getId(),
                    "the class it is about has already started");
        }
        AffectedAudience audience = affected.forSession(announcement.getSessionId());
        announcement.remindedAt(now, automatic);
        events.publishEvent(new ChangeReminded(
                describe(announcements.saveAndFlush(announcement), audience, false),
                nudgeTheUnread, automatic));
    }

    @Transactional(readOnly = true)
    public ChangeAnnouncement mine(UUID announcementId, UUID instructorId) {
        return announcements.findByIdAndActorInstructorId(announcementId, instructorId)
                .orElseThrow(() -> new UnknownAnnouncementException(announcementId));
    }

    @Transactional
    public void withdraw(UUID announcementId, UUID instructorId) {
        ChangeAnnouncement announcement = announcements
                .findByIdAndActorInstructorId(announcementId, instructorId)
                .orElseThrow(() -> new UnknownAnnouncementException(announcementId));
        if (announcement.getStatus() != AnnouncementStatus.NOTIFIED) {
            throw new NothingToWithdrawException(announcementId, announcement.getStatus());
        }
        if (clock.instant().isAfter(announcement.getUndoDeadline())) {
            throw new WithdrawalTooLateException(announcementId);
        }
        announcement.withdrawn();
        announcements.saveAndFlush(announcement);
        giveBackWhatTheMakeupTook(announcementId);
        events.publishEvent(new ChangeWithdrawn(announcementId, instructorId));
    }

    private void giveBackWhatTheMakeupTook(UUID announcementId) {
        UUID madeUp = proposals.makeupSessionOf(announcementId).orElse(null);
        if (madeUp == null) {
            return;
        }
        ClassSession session = sessions.findById(madeUp)
                .orElseThrow(() -> new UnknownSessionException(madeUp));
        if (session.getStatus() == SessionStatus.CANCELLED) {
            return;
        }
        session.cancelled();
        sessions.saveAndFlush(session);
        bookings.release(session.getRoomBookingId());
    }

    private MovedTo movedTo(ChangeAnnouncement announcement, ScheduledHour hour, ZoneId zone) {
        if (announcement.getType() != ChangeType.RESCHEDULE) {
            return null;
        }
        Duration length = Duration.between(hour.startsAt(), hour.endsAt());
        ZonedDateTime start = announcement.getNewStartsAt().atZone(zone);
        return new MovedTo(start.toLocalDate(), start.toLocalTime(),
                start.plus(length).toLocalTime(), roomFor(announcement, hour),
                announcement.getNewStartsAt());
    }

    private String roomFor(ChangeAnnouncement announcement, ScheduledHour hour) {
        return announcement.getNewRoomId() == null
                ? hour.roomCode()
                : rooms.findById(announcement.getNewRoomId())
                        .map(Room::getCode)
                        .orElse(hour.roomCode());
    }

    private ChangeAnnounced describe(ChangeAnnouncement announcement, AffectedAudience audience,
                                     boolean makeupToFollow) {
        return describe(announcement, audience, makeupToFollow, null);
    }

    private ChangeAnnounced describe(ChangeAnnouncement announcement, AffectedAudience audience,
                                     boolean makeupToFollow, MovedTo madeUpAt) {
        ScheduledHour hour = sessions.describe(announcement.getSessionId())
                .orElseThrow(() -> new UnknownSessionException(announcement.getSessionId()));
        ZoneId zone = ZoneId.of(hour.zoneId());
        ChangeFacts facts = new ChangeFacts(hour.courseCode(), hour.courseTitle(), hour.localDate(),
                hour.localStartTime(), hour.endsAt().atZone(zone).toLocalTime(), hour.zoneId(),
                hour.roomCode(), hour.startsAt());
        return new ChangeAnnounced(announcement.getId(), announcement.getSessionId(),
                announcement.getType().name(), announcement.getReason(),
                announcement.getInstructorMessage(), announcement.getActorInstructorId(),
                announcement.getCoverInstructorId(),
                audience.students().stream().map(AffectedStudent::studentId).toList(), facts,
                announcement.getUndoDeadline(),
                announcements.findBySessionIdOrderByCreatedAt(announcement.getSessionId()).size(),
                movedTo(announcement, hour, zone), makeupToFollow, madeUpAt);
    }

    private static void requireItsOwnPayload(AnnounceChange change) {
        if (change.type() == ChangeType.RESCHEDULE && change.newStartsAt() == null) {
            throw new IllegalArgumentException("a reschedule needs a new time to move to");
        }
        if (change.type() == ChangeType.MAKEUP_SCHEDULED && change.originSessionId() == null) {
            throw new IllegalArgumentException("a make-up needs the session it makes up for");
        }
    }
}
