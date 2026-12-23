package com.classchange.scheduling;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomBookingRepository extends JpaRepository<RoomBooking, UUID> {

    List<RoomBooking> findByRoomIdAndStatus(UUID roomId, BookingStatus status);

    java.util.Optional<RoomBooking> findByRoomIdAndStartsAt(UUID roomId, java.time.Instant startsAt);
}
