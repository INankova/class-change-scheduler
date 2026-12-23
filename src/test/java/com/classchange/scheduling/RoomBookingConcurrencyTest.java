package com.classchange.scheduling;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RoomBookingConcurrencyTest extends AbstractIntegrationTest {

    private static final Instant TEN = Instant.parse("2026-03-02T10:00:00Z");
    private static final Instant ELEVEN_THIRTY = Instant.parse("2026-03-02T11:30:00Z");
    private static final Instant ONE = Instant.parse("2026-03-02T13:00:00Z");
    private static final Instant TEN_FORTY_FIVE = Instant.parse("2026-03-02T10:45:00Z");
    private static final Instant NOON = Instant.parse("2026-03-02T12:00:00Z");

    @Autowired
    private RoomBookingService service;

    @Autowired
    private RoomBookingRepository bookings;

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> createdRooms = Collections.synchronizedList(new ArrayList<>());
    private final List<UUID> createdBuildings = Collections.synchronizedList(new ArrayList<>());

    private UUID aRoom() {
        UUID building = buildings.save(new Building("B" + UUID.randomUUID().toString().substring(0, 8))).getId();
        UUID room = rooms.save(new Room("R" + UUID.randomUUID().toString().substring(0, 8), building, 40, Set.of()))
                .getId();
        createdRooms.add(room);
        createdBuildings.add(building);
        return room;
    }

    @AfterEach
    void removeWhatThisTestCreated() {
        for (UUID room : createdRooms) {
            jdbc.update("DELETE FROM room_booking WHERE room_id = ?", room);
            jdbc.update("DELETE FROM room WHERE id = ?", room);
        }
        for (UUID building : createdBuildings) {
            jdbc.update("DELETE FROM building WHERE id = ?", building);
        }
        createdRooms.clear();
        createdBuildings.clear();
    }

    @Test
    void twoOverlappingActiveBookingsCannotBothExist() {
        UUID room = aRoom();
        service.book(room, TEN, ELEVEN_THIRTY);

        assertThatThrownBy(() -> service.book(room, TEN_FORTY_FIVE, NOON))
                .isInstanceOf(RoomUnavailableException.class);
    }

    @Test
    void anOverlapWithAReleasedBookingIsAllowed() {
        UUID room = aRoom();
        RoomBooking first = service.book(room, TEN, ELEVEN_THIRTY);
        service.release(first.getId());

        service.book(room, TEN_FORTY_FIVE, NOON);

        assertThat(bookings.findByRoomIdAndStatus(room, BookingStatus.ACTIVE)).hasSize(1);
    }

    @Test
    void backToBackIntervalsDoNotOverlap() {
        UUID room = aRoom();
        service.book(room, TEN, ELEVEN_THIRTY);

        service.book(room, ELEVEN_THIRTY, ONE);

        assertThat(bookings.findByRoomIdAndStatus(room, BookingStatus.ACTIVE)).hasSize(2);
    }

    @Test
    void theDatabaseRefusesTheOverlapEvenWhenTheServiceIsBypassed() {
        UUID room = aRoom();
        service.book(room, TEN, ELEVEN_THIRTY);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO room_booking (id, room_id, starts_at, ends_at, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                UUID.randomUUID(), room, java.sql.Timestamp.from(TEN_FORTY_FIVE),
                java.sql.Timestamp.from(NOON)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aViolationThatIsNotAnOverlapKeepsItsOwnMeaning() {
        UUID roomThatDoesNotExist = UUID.randomUUID();

        assertThatThrownBy(() -> service.book(roomThatDoesNotExist, TEN, ELEVEN_THIRTY))
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(RoomUnavailableException.class);
    }

    @RepeatedTest(3)
    void exactlyOneOfTwoSimultaneousBookingsSucceeds() throws Exception {
        UUID room = aRoom();
        CyclicBarrier bothReady = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Boolean> attempt = () -> {
            bothReady.await(10, TimeUnit.SECONDS);
            try {
                service.book(room, TEN, ELEVEN_THIRTY);
                return true;
            } catch (RoomUnavailableException expected) {
                return false;
            }
        };

        List<Future<Boolean>> outcomes = pool.invokeAll(List.of(attempt, attempt), 30, TimeUnit.SECONDS);
        pool.shutdown();

        long winners = 0;
        for (Future<Boolean> outcome : outcomes) {
            if (outcome.get()) {
                winners++;
            }
        }

        assertThat(winners).isEqualTo(1);
        assertThat(bookings.findByRoomIdAndStatus(room, BookingStatus.ACTIVE)).hasSize(1);
    }
}
