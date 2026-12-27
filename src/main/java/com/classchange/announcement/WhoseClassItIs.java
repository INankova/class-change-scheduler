package com.classchange.announcement;

import java.util.UUID;

import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.UnknownSessionException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WhoseClassItIs {

    private final ClassSessionRepository sessions;
    private final ChangeAnnouncementRepository announcements;

    WhoseClassItIs(ClassSessionRepository sessions, ChangeAnnouncementRepository announcements) {
        this.sessions = sessions;
        this.announcements = announcements;
    }

    @Transactional(readOnly = true)
    public void onlyTheirsToChange(UUID sessionId, UUID instructorId) {
        if (!teaches(sessionId, instructorId)) {
            throw new NotTheirClassException();
        }
    }

    @Transactional(readOnly = true)
    public void theirsToSee(UUID sessionId, UUID instructorId) {
        if (!teaches(sessionId, instructorId) && !covers(sessionId, instructorId)) {
            throw new UnknownSessionException(sessionId);
        }
    }

    private boolean teaches(UUID sessionId, UUID instructorId) {
        return sessions.findById(sessionId)
                .map(ClassSession::getInstructorId)
                .map(instructorId::equals)
                .orElseThrow(() -> new UnknownSessionException(sessionId));
    }

    private boolean covers(UUID sessionId, UUID instructorId) {
        return announcements.existsBySessionIdAndCoverInstructorIdAndStatusNot(
                sessionId, instructorId, AnnouncementStatus.WITHDRAWN);
    }
}
