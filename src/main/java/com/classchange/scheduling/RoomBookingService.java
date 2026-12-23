package com.classchange.scheduling;

import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoomBookingService {

    private static final String EXCLUSION_VIOLATION = "23P01";
    private static final String DEADLOCK_DETECTED = "40P01";

    private final RoomBookingRepository bookings;

    RoomBookingService(RoomBookingRepository bookings) {
        this.bookings = bookings;
    }

    @Transactional
    public RoomBooking book(UUID roomId, Instant startsAt, Instant endsAt) {
        RoomBooking booking = new RoomBooking(roomId, startsAt, endsAt);
        try {
            return bookings.saveAndFlush(booking);
        } catch (DataAccessException e) {
            if (lostTheRace(e)) {
                throw new RoomUnavailableException(roomId, startsAt, endsAt, e);
            }
            throw e;
        }
    }

    @Transactional
    public void release(UUID bookingId) {
        RoomBooking booking = bookings.findById(bookingId)
                .orElseThrow(() -> new IllegalArgumentException("no booking " + bookingId));
        booking.release();
        bookings.saveAndFlush(booking);
    }

    private static boolean lostTheRace(DataAccessException e) {
        if (!(e.getMostSpecificCause() instanceof SQLException sql)) {
            return false;
        }
        String state = sql.getSQLState();
        return EXCLUSION_VIOLATION.equals(state) || DEADLOCK_DETECTED.equals(state);
    }
}
