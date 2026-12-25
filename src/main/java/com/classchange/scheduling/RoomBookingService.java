package com.classchange.scheduling;

import java.time.Instant;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoomBookingService {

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
            if (OverlapDetection.lostTheRace(e)) {
                throw new RoomUnavailableException(roomId, startsAt, endsAt, e);
            }
            throw e;
        }
    }

    @Transactional
    public void heldFor(UUID bookingId, UUID sessionId) {
        RoomBooking booking = bookings.findById(bookingId)
                .orElseThrow(() -> new IllegalArgumentException("no booking " + bookingId));
        booking.heldFor(sessionId);
        try {
            bookings.saveAndFlush(booking);
        } catch (DataAccessException e) {
            if (OverlapDetection.lostTheRace(e)) {
                throw new RoomUnavailableException(booking.getRoomId(), booking.getStartsAt(),
                        booking.getEndsAt(), e);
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
}
