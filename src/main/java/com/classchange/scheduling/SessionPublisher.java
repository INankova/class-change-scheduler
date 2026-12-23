package com.classchange.scheduling;

import java.time.ZonedDateTime;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class SessionPublisher {

    private final ClassSessionRepository sessions;
    private final RoomBookingService bookings;

    SessionPublisher(ClassSessionRepository sessions, RoomBookingService bookings) {
        this.sessions = sessions;
        this.bookings = bookings;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    ClassSession publish(ClassSeries series, ZonedDateTime start, ZonedDateTime end) {
        UUID bookingId = null;
        if (series.getDefaultRoomId() != null) {
            bookingId = bookings.book(series.getDefaultRoomId(), start.toInstant(), end.toInstant()).getId();
        }
        try {
            return sessions.saveAndFlush(new ClassSession(series.getId(), series.getInstructorId(),
                    start, end, bookingId, SessionStatus.SCHEDULED));
        } catch (DataAccessException e) {
            if (OverlapDetection.lostTheRace(e)) {
                throw new InstructorUnavailableException(series.getInstructorId(),
                        start.toInstant(), end.toInstant(), e);
            }
            throw e;
        }
    }
}
