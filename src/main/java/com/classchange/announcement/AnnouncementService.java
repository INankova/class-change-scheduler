package com.classchange.announcement;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import com.classchange.scheduling.AffectedAudience;
import com.classchange.scheduling.AffectedStudentsService;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.UnknownSessionException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnnouncementService {

    private static final Duration SHORT_NOTICE = Duration.ofHours(24);
    private static final Duration UNDO_WINDOW = Duration.ofSeconds(10);
    private static final Set<SessionStatus> A_LIVE_MAKEUP =
            Set.of(SessionStatus.SCHEDULED, SessionStatus.MAKEUP);

    private final AffectedStudentsService affected;
    private final ClassSessionRepository sessions;
    private final ChangeAnnouncementRepository announcements;
    private final Clock clock;

    AnnouncementService(AffectedStudentsService affected, ClassSessionRepository sessions,
                        ChangeAnnouncementRepository announcements, Clock clock) {
        this.affected = affected;
        this.sessions = sessions;
        this.announcements = announcements;
        this.clock = clock;
    }

    @Transactional
    public ChangeAnnouncement announce(AnnounceChange change) {
        requireItsOwnPayload(change);

        ClassSession session = sessions.findById(change.sessionId())
                .orElseThrow(() -> new UnknownSessionException(change.sessionId()));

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

        ChangeAnnouncement announcement =
                new ChangeAnnouncement(change, audience.distinctCount(), now);
        if (change.requestMakeup() && !shortNotice) {
            announcement.awaitMakeup();
        } else {
            announcement.notified(now, now.plus(UNDO_WINDOW));
        }
        return announcements.saveAndFlush(announcement);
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
