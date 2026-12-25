package com.classchange.scheduling;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.classchange.identity.Instructor;
import com.classchange.identity.InstructorRepository;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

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

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private InstructorRepository instructors;

    @Autowired
    private TermRepository terms;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private ClassSeriesRepository allSeries;

    @Autowired
    private ClassSessionRepository sessions;

    private final List<UUID> createdSessions = Collections.synchronizedList(new ArrayList<>());
    private final List<UUID> createdSeries = Collections.synchronizedList(new ArrayList<>());
    private final List<UUID> createdCourses = Collections.synchronizedList(new ArrayList<>());
    private final List<UUID> createdGroups = Collections.synchronizedList(new ArrayList<>());
    private final List<UUID> createdTerms = Collections.synchronizedList(new ArrayList<>());
    private final List<UUID> createdInstructors = Collections.synchronizedList(new ArrayList<>());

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
        for (UUID session : createdSessions) {
            jdbc.update("DELETE FROM class_session WHERE id = ?", session);
        }
        for (UUID series : createdSeries) {
            jdbc.update("DELETE FROM class_session WHERE series_id = ?", series);
            jdbc.update("DELETE FROM class_series_group WHERE series_id = ?", series);
            jdbc.update("DELETE FROM class_series_feature WHERE series_id = ?", series);
            jdbc.update("DELETE FROM class_series WHERE id = ?", series);
        }
        for (UUID room : createdRooms) {
            jdbc.update("DELETE FROM room_booking WHERE room_id = ?", room);
            jdbc.update("DELETE FROM room WHERE id = ?", room);
        }
        for (UUID building : createdBuildings) {
            jdbc.update("DELETE FROM building WHERE id = ?", building);
        }
        for (UUID course : createdCourses) {
            jdbc.update("DELETE FROM course WHERE id = ?", course);
        }
        for (UUID group : createdGroups) {
            jdbc.update("DELETE FROM student_group WHERE id = ?", group);
        }
        for (UUID term : createdTerms) {
            jdbc.update("DELETE FROM term WHERE id = ?", term);
        }
        for (UUID instructor : createdInstructors) {
            jdbc.update("DELETE FROM instructor WHERE id = ?", instructor);
        }
        createdSessions.clear();
        createdSeries.clear();
        createdRooms.clear();
        createdBuildings.clear();
        createdCourses.clear();
        createdGroups.clear();
        createdTerms.clear();
        createdInstructors.clear();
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

    @Test
    void holdingABookingWhileARivalWaitsForTheRoomIsStillJustALostRace() throws Exception {
        UUID room = aRoom();
        UUID session = aSessionWaitingForARoom(room);
        CountDownLatch booked = new CountDownLatch(1);
        CountDownLatch rivalIsStuck = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Future<?> holder = pool.submit(() -> transactions.execute(status -> {
            RoomBooking booking = bookings.saveAndFlush(new RoomBooking(room, TEN, ELEVEN_THIRTY));
            booked.countDown();
            await(rivalIsStuck);
            service.heldFor(booking.getId(), session);
            return null;
        }));

        Future<?> rival = pool.submit(() -> {
            await(booked);
            try (Connection own = dataSource.getConnection()) {
                own.setAutoCommit(false);
                try (Statement patience = own.createStatement()) {
                    patience.execute("SET deadlock_timeout = '60s'");
                }
                try (PreparedStatement insert = own.prepareStatement(
                        "INSERT INTO room_booking (id, room_id, starts_at, ends_at, status) "
                                + "VALUES (?, ?, ?, ?, 'ACTIVE')")) {
                    insert.setObject(1, UUID.randomUUID());
                    insert.setObject(2, room);
                    insert.setTimestamp(3, Timestamp.from(TEN_FORTY_FIVE));
                    insert.setTimestamp(4, Timestamp.from(NOON));
                    insert.executeUpdate();
                }
                own.rollback();
            }
            return null;
        });

        waitUntilSomeoneIsBlocked();
        rivalIsStuck.countDown();

        assertThatThrownBy(() -> holder.get(60, TimeUnit.SECONDS))
                .hasCauseInstanceOf(RoomUnavailableException.class);
        rival.get(60, TimeUnit.SECONDS);
        pool.shutdown();
        assertThat(bookings.findByRoomIdAndStatus(room, BookingStatus.ACTIVE)).isEmpty();
    }

    private void waitUntilSomeoneIsBlocked() throws InterruptedException {
        for (int tries = 0; tries < 600; tries++) {
            Integer waiting = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                    + "WHERE wait_event_type = 'Lock' AND state = 'active'", Integer.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("the rival never queued for the room");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(60, TimeUnit.SECONDS)) {
                throw new IllegalStateException("gave up waiting");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private UUID aSessionWaitingForARoom(UUID room) {
        UUID instructor = instructors.saveAndFlush(
                new Instructor(UUID.randomUUID() + "@example.edu", 6)).getId();
        UUID term = terms.saveAndFlush(new Term("Term " + UUID.randomUUID(),
                ZoneId.of("Europe/Sofia"), LocalDate.of(2026, 2, 16),
                LocalDate.of(2026, 6, 5))).getId();
        UUID group = groups.saveAndFlush(
                new StudentGroup("G" + UUID.randomUUID().toString().substring(0, 6), term, 10))
                .getId();
        UUID course = courses.saveAndFlush(
                new Course("C" + UUID.randomUUID().toString().substring(0, 6), "Anything")).getId();
        UUID series = allSeries.saveAndFlush(new ClassSeries(course, instructor, term,
                DayOfWeek.MONDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                Set.of(group), Set.of())).getId();
        UUID session = sessions.saveAndFlush(new ClassSession(series, instructor,
                TEN.atZone(ZoneId.of("Europe/Sofia")), ELEVEN_THIRTY.atZone(ZoneId.of("Europe/Sofia")),
                null, SessionStatus.SCHEDULED)).getId();
        createdSessions.add(session);
        createdSeries.add(series);
        createdCourses.add(course);
        createdGroups.add(group);
        createdTerms.add(term);
        createdInstructors.add(instructor);
        return session;
    }
}
