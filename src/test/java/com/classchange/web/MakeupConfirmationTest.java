package com.classchange.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeType;
import com.classchange.announcement.Confirmation;
import com.classchange.announcement.Confirmations;
import com.classchange.announcement.WithdrawalTooLateException;
import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import com.classchange.identity.GroupMembership;
import com.classchange.identity.GroupMembershipRepository;
import com.classchange.identity.Instructor;
import com.classchange.identity.InstructorRepository;
import com.classchange.identity.Student;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.identity.StudentRepository;
import com.classchange.makeup.Blocker;
import com.classchange.makeup.Candidate;
import com.classchange.makeup.Criterion;
import com.classchange.makeup.Outcome;
import com.classchange.makeup.Preset;
import com.classchange.makeup.Ranking;
import com.classchange.makeup.Sitting;
import com.classchange.makeup.SuggestionPolicy;
import com.classchange.makeup.proposal.AlreadyConfirmedException;
import com.classchange.makeup.proposal.Proposals;
import com.classchange.makeup.proposal.StoredCandidate;
import com.classchange.scheduling.AcademicCalendar;
import com.classchange.scheduling.AcademicCalendarRepository;
import com.classchange.scheduling.BookingStatus;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.DayKind;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBooking;
import com.classchange.scheduling.RoomBookingRepository;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MakeupConfirmationTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate TERM_END = LocalDate.of(2026, 6, 5);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final LocalDate THE_DAY = LocalDate.of(2026, 3, 10);
    private static final LocalTime THE_HOUR = LocalTime.of(14, 0);

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @Autowired
    private Confirmations confirmations;

    @Autowired
    private Proposals proposals;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TermRepository terms;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private ClassSeriesRepository allSeries;

    @Autowired
    private ClassSessionRepository sessions;

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private RoomBookingRepository bookings;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private AcademicCalendarRepository calendar;

    @Autowired
    private StudentRepository students;

    @Autowired
    private InstructorRepository instructors;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private UUID term;
    private UUID building;
    private UUID room;
    private int nth;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        jdbc.execute("""
                TRUNCATE proposal_candidate_score, proposal_candidate,
                         makeup_proposal_relaxation, makeup_proposal,
                         suppressed_address, notification_delivery, notification,
                         announcement_journal, change_announcement, class_session, class_series_group,
                         class_series_feature, class_series, course, room_booking, room_feature,
                         room, building_travel, building, academic_calendar, term,
                         group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
        term = null;
        nth = 0;
    }

    @Test
    void undoingWithinTheWindowCancelsTheMakeupAndGivesTheRoomBack() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        UUID makeup = confirmedSessionOf(confirmations.confirm(waiting.announcement(),
                waiting.instructor(), waiting.candidate(), Preset.BALANCED,
                testClock.instant()));
        UUID booking = sessions.findById(makeup).orElseThrow().getRoomBookingId();

        testClock.advance(Duration.ofSeconds(5));
        announcements.withdraw(waiting.announcement(), waiting.instructor());

        assertThat(sessions.findById(makeup).orElseThrow().getStatus())
                .isEqualTo(SessionStatus.CANCELLED);
        assertThat(bookings.findById(booking).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.RELEASED);
    }

    @Test
    void theRoomTheUndoGaveBackCanBeTakenByTheNextInstructor() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        confirmations.confirm(waiting.announcement(), waiting.instructor(), waiting.candidate(),
                Preset.BALANCED, testClock.instant());

        testClock.advance(Duration.ofSeconds(5));
        announcements.withdraw(waiting.announcement(), waiting.instructor());

        assertThatCode(() -> someoneElseTakes(room, THE_DAY, THE_HOUR))
                .doesNotThrowAnyException();
    }

    @Test
    void onceTheWindowHasClosedTheMakeupStandsAndSoDoesItsBooking() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        UUID makeup = confirmedSessionOf(confirmations.confirm(waiting.announcement(),
                waiting.instructor(), waiting.candidate(), Preset.BALANCED,
                testClock.instant()));
        UUID booking = sessions.findById(makeup).orElseThrow().getRoomBookingId();

        testClock.advance(Duration.ofSeconds(11));

        assertThatThrownBy(() -> announcements.withdraw(waiting.announcement(),
                waiting.instructor()))
                .isInstanceOf(WithdrawalTooLateException.class);
        assertThat(sessions.findById(makeup).orElseThrow().getStatus())
                .isEqualTo(SessionStatus.MAKEUP);
        assertThat(bookings.findById(booking).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.ACTIVE);
    }

    @Test
    void confirmingCreatesTheSessionTheBookingAndTheLinkToItsOrigin() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);

        Confirmation outcome = confirmations.confirm(waiting.announcement(), waiting.instructor(),
                waiting.candidate(), Preset.BALANCED, testClock.instant());

        UUID makeup = confirmedSessionOf(outcome);
        ClassSession session = sessions.findById(makeup).orElseThrow();
        assertThat(session.getStatus()).isEqualTo(SessionStatus.MAKEUP);
        assertThat(session.getOriginSessionId()).isEqualTo(waiting.session());
        assertThat(session.getStart()).isEqualTo(THE_DAY.atTime(THE_HOUR).atZone(SOFIA));
        assertThat(session.getEnd()).isEqualTo(THE_DAY.atTime(THE_HOUR).plusMinutes(90)
                .atZone(SOFIA));

        RoomBooking held = bookings.findById(session.getRoomBookingId()).orElseThrow();
        assertThat(held.getRoomId()).isEqualTo(room);
        assertThat(jdbc.queryForObject("SELECT session_id FROM room_booking WHERE id = ?",
                UUID.class, held.getId())).isEqualTo(makeup);
    }

    @Test
    void theProposalRemembersWhichCandidateWasTakenAndWhichSessionCameOfIt() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);

        UUID makeup = confirmedSessionOf(confirmations.confirm(waiting.announcement(),
                waiting.instructor(), waiting.candidate(), Preset.BALANCED,
                testClock.instant()));

        Map<String, Object> stored = jdbc.queryForMap("SELECT confirmed_candidate_id, "
                + "makeup_session_id, confirmed_at FROM makeup_proposal WHERE announcement_id = ?",
                waiting.announcement());
        assertThat(stored.get("confirmed_candidate_id")).isEqualTo(waiting.candidate());
        assertThat(stored.get("makeup_session_id")).isEqualTo(makeup);
        assertThat(stored.get("confirmed_at")).isNotNull();
    }

    @Test
    void theAnnouncementLeavesTheHoldAndOneMessageCarriesBothFacts() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);

        confirmations.confirm(waiting.announcement(), waiting.instructor(), waiting.candidate(),
                Preset.BALANCED, testClock.instant());

        assertThat(jdbc.queryForObject("SELECT status FROM change_announcement WHERE id = ?",
                String.class, waiting.announcement())).isEqualTo("NOTIFIED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification WHERE "
                + "announcement_id = ? AND recipient_student_id IS NOT NULL", Integer.class,
                waiting.announcement())).isEqualTo(3);
        for (String payload : jdbc.queryForList("SELECT payload FROM notification WHERE "
                + "announcement_id = ? AND recipient_student_id IS NOT NULL", String.class,
                waiting.announcement())) {
            assertThat(payload).contains("\"madeUpAt\"").contains("2026-03-10")
                    .contains("14:00").doesNotContain("\"madeUpAt\":null");
        }
    }

    @Test
    void aSlotTakenSinceTheProposalComesBackAsAConflictWithARefreshedList() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        someoneElseTakes(room, THE_DAY, THE_HOUR);

        Confirmation outcome = confirmations.confirm(waiting.announcement(), waiting.instructor(),
                waiting.candidate(), Preset.BALANCED, testClock.instant());

        assertThat(outcome).isInstanceOfSatisfying(Confirmation.Stale.class, stale -> {
            assertThat(stale.inTheWay()).isNotEmpty();
            assertThat(stale.refreshed()).isNotNull();
        });
    }

    @Test
    void aConflictLeavesNoMakeupSessionAndNoBookingOfItsOwnBehind() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        someoneElseTakes(room, THE_DAY, THE_HOUR);

        confirmations.confirm(waiting.announcement(), waiting.instructor(), waiting.candidate(),
                Preset.BALANCED, testClock.instant());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_session WHERE status = "
                + "'MAKEUP'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM room_booking WHERE room_id = ? "
                + "AND status = 'ACTIVE'", Integer.class, room)).isOne();
        assertThat(jdbc.queryForObject("SELECT status FROM change_announcement WHERE id = ?",
                String.class, waiting.announcement())).isEqualTo("AWAITING_MAKEUP");
    }

    @RepeatedTest(5)
    void twoInstructorsConfirmingOneRoomGiveOneSuccessAndOneConflict() throws Exception {
        Waiting first = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        Waiting second = anotherInstructorWantingTheSameSlot(THE_DAY, THE_HOUR);
        CyclicBarrier bothReady = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        List<Future<Confirmation>> outcomes = pool.invokeAll(
                List.of(racing(bothReady, first), racing(bothReady, second)),
                60, TimeUnit.SECONDS);
        pool.shutdown();

        long won = 0;
        long lost = 0;
        for (Future<Confirmation> outcome : outcomes) {
            if (outcome.get() instanceof Confirmation.Confirmed) {
                won++;
            } else {
                lost++;
            }
        }

        assertThat(won).isEqualTo(1);
        assertThat(lost).isEqualTo(1);
        for (Future<Confirmation> outcome : outcomes) {
            if (outcome.get() instanceof Confirmation.Stale stale) {
                assertThat(stale.inTheWay()).isNotEmpty();
                assertThat(stale.refreshed()).isNotNull();
            }
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM room_booking WHERE room_id = ? "
                + "AND status = 'ACTIVE'", Integer.class, room)).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_session WHERE status = "
                + "'MAKEUP'", Integer.class)).isOne();
    }

    @Test
    void confirmingTheSameProposalTwiceIsRefused() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        confirmations.confirm(waiting.announcement(), waiting.instructor(), waiting.candidate(),
                Preset.BALANCED, testClock.instant());

        Confirmation again = confirmations.confirm(waiting.announcement(), waiting.instructor(),
                waiting.candidate(), Preset.BALANCED, testClock.instant());

        assertThat(again).isInstanceOf(Confirmation.Stale.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_session WHERE status = "
                + "'MAKEUP'", Integer.class)).isOne();
    }
    @Test
    void theEndpointHandsBackTheSessionItCreated() throws Exception {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);

        mvc.perform(post(confirmUrl(waiting))
                        .header("X-Instructor-Id", waiting.instructor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.makeupSessionId").exists())
                .andExpect(jsonPath("$.undoDeadline").exists());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_session WHERE status = "
                + "'MAKEUP'", Integer.class)).isOne();
    }

    @Test
    void aSlotThatNoLongerStandsIsAConflictCarryingTheRefreshedList() throws Exception {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        someoneElseTakes(room, THE_DAY, THE_HOUR);

        mvc.perform(post(confirmUrl(waiting))
                        .header("X-Instructor-Id", waiting.instructor()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.inTheWay[0].kind").value("ROOM"))
                .andExpect(jsonPath("$.inTheWay[0].what[0]").value(room.toString()))
                .andExpect(jsonPath("$.inTheWay[0].names[0]").value("N-101"))
                .andExpect(jsonPath("$.refreshed").exists())
                .andExpect(jsonPath("$.refreshed.shown").isArray())
                .andExpect(jsonPath("$.refreshed.whoWillHear.students").isNumber());
    }

    @Test
    void confirmingAnotherInstructorsCandidateIsNotFoundRatherThanForbidden() throws Exception {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        Waiting stranger = anAnnouncementWithAProposalFor(THE_DAY, LocalTime.of(16, 0));

        mvc.perform(post(confirmUrl(waiting))
                        .header("X-Instructor-Id", stranger.instructor()))
                .andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_session WHERE status = "
                + "'MAKEUP'", Integer.class)).isZero();
    }

    @Test
    void aCandidateThatBelongsToNoProposalIsNotFound() throws Exception {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);

        mvc.perform(post("/api/announcements/" + waiting.announcement()
                        + "/makeup-suggestions/" + UUID.randomUUID() + "/confirm")
                        .header("X-Instructor-Id", waiting.instructor()))
                .andExpect(status().isNotFound());
    }

    private static String confirmUrl(Waiting waiting) {
        return "/api/announcements/" + waiting.announcement() + "/makeup-suggestions/"
                + waiting.candidate() + "/confirm";
    }

    @Test
    void anInstructorWhoHasTakenAnotherClassSinceCannotBeInTwoPlacesAtOnce() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        theInstructorIsNowTeachingElsewhere(waiting.instructor(), THE_DAY, THE_HOUR);

        Confirmation outcome = confirmations.confirm(waiting.announcement(), waiting.instructor(),
                waiting.candidate(), Preset.BALANCED, testClock.instant());

        assertThat(outcome).isInstanceOfSatisfying(Confirmation.Stale.class, stale ->
                assertThat(stale.inTheWay()).anySatisfy(obstacle ->
                        assertThat(obstacle.kind()).isEqualTo(Blocker.INSTRUCTOR)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_session WHERE status = "
                + "'MAKEUP'", Integer.class)).isZero();
    }

    @Test
    void aDayThatHasSinceLeftTheTeachingCalendarNoLongerStands() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);
        jdbc.update("UPDATE academic_calendar SET kind = 'CLOSURE' WHERE term_id = ? "
                + "AND calendar_date = ?", term, THE_DAY);

        Confirmation outcome = confirmations.confirm(waiting.announcement(), waiting.instructor(),
                waiting.candidate(), Preset.BALANCED, testClock.instant());

        assertThat(outcome).isInstanceOfSatisfying(Confirmation.Stale.class, stale ->
                assertThat(stale.inTheWay()).anySatisfy(obstacle ->
                        assertThat(obstacle.kind()).isEqualTo(Blocker.PERIOD_BOUNDARY)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM room_booking WHERE room_id = ?",
                Integer.class, room)).isZero();
    }

    @Test
    void aSlotThatHasGoneByWhileTheProposalSatThereNoLongerStands() {
        Waiting waiting = anAnnouncementWithAProposalFor(THE_DAY, THE_HOUR);

        Confirmation outcome = confirmations.confirm(waiting.announcement(), waiting.instructor(),
                waiting.candidate(), Preset.BALANCED,
                THE_DAY.atTime(THE_HOUR).atZone(SOFIA).toInstant().plusSeconds(3600));

        assertThat(outcome).isInstanceOfSatisfying(Confirmation.Stale.class, stale ->
                assertThat(stale.inTheWay()).anySatisfy(obstacle ->
                        assertThat(obstacle.kind()).isEqualTo(Blocker.NOTICE)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_session WHERE status = "
                + "'MAKEUP'", Integer.class)).isZero();
    }

    private void theInstructorIsNowTeachingElsewhere(UUID instructor, LocalDate day,
                                                     LocalTime hour) {
        UUID elsewhere = rooms.saveAndFlush(new Room("N-9" + nth, building, 40, Set.of())).getId();
        StudentGroup other = groups.saveAndFlush(new StudentGroup("OTH-" + nth, term, 3));
        Course course = courses.saveAndFlush(new Course("EL" + nth, "Elsewhere"));
        UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term,
                day.getDayOfWeek(), hour, Duration.ofMinutes(90), elsewhere,
                new LinkedHashSet<>(Set.of(other.getId())), Set.of())).getId();
        ZonedDateTime from = day.atTime(hour).atZone(SOFIA);
        sessions.saveAndFlush(new ClassSession(series, instructor, from, from.plusMinutes(90),
                null, SessionStatus.SCHEDULED));
    }

    @Test
    void takingASecondCandidateFromAProposalAlreadyActedOnIsRefused() {
        Waiting waiting = anAnnouncementWithTwoCandidates(THE_DAY, THE_HOUR, LocalTime.of(17, 0));
        confirmations.confirm(waiting.announcement(), waiting.instructor(), waiting.candidate(),
                Preset.BALANCED, testClock.instant());

        assertThatThrownBy(() -> confirmations.confirm(waiting.announcement(),
                waiting.instructor(), waiting.second(), Preset.BALANCED, testClock.instant()))
                .isInstanceOf(AlreadyConfirmedException.class)
                .hasMessageContaining(waiting.candidate().toString());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_session WHERE status = "
                + "'MAKEUP'", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM room_booking WHERE status = "
                + "'ACTIVE'", Integer.class)).isOne();
    }


    private Callable<Confirmation> racing(CyclicBarrier bothReady, Waiting waiting) {
        return () -> {
            bothReady.await(30, TimeUnit.SECONDS);
            return confirmations.confirm(waiting.announcement(), waiting.instructor(),
                    waiting.candidate(), Preset.BALANCED, testClock.instant());
        };
    }

    private static UUID confirmedSessionOf(Confirmation outcome) {
        assertThat(outcome).isInstanceOf(Confirmation.Confirmed.class);
        return ((Confirmation.Confirmed) outcome).makeupSessionId();
    }

    private void someoneElseTakes(UUID takenRoom, LocalDate day, LocalTime hour) {
        ZonedDateTime from = day.atTime(hour).atZone(SOFIA);
        bookings.saveAndFlush(new RoomBooking(takenRoom, from.toInstant(),
                from.plusMinutes(90).toInstant()));
    }

    private Waiting anotherInstructorWantingTheSameSlot(LocalDate day, LocalTime hour) {
        return anAnnouncementWithAProposalFor(day, hour);
    }

    private Waiting anAnnouncementWithAProposalFor(LocalDate day, LocalTime... hours) {
        nth++;
        UUID instructor = instructors.saveAndFlush(
                new Instructor("teacher" + nth + "@example.edu", 6)).getId();
        if (term == null) {
            term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START, TERM_END))
                    .getId();
            building = buildings.saveAndFlush(new Building("NORTH")).getId();
            room = rooms.saveAndFlush(new Room("N-101", building, 40, Set.of())).getId();
            for (LocalDate each = TERM_START; !each.isAfter(TERM_END); each = each.plusDays(1)) {
                calendar.save(new AcademicCalendar(term, each,
                        each.getDayOfWeek().getValue() <= 5 ? DayKind.TEACHING : DayKind.CLOSURE));
            }
            calendar.flush();
        }

        StudentGroup group = groups.saveAndFlush(
                new StudentGroup("CS-" + nth, term, 3));
        for (int n = 1; n <= 3; n++) {
            Student student = students.saveAndFlush(
                    new Student("s" + nth + "-" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        Course course = courses.saveAndFlush(new Course("DB" + nth, "Databases"));
        UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();
        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        UUID session = sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();

        UUID announcement = announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                session, instructor, "Illness", null, true, false)).getId();
        List<StoredCandidate> kept = proposals.record(announcement, aProposalFor(day, hours),
                testClock.instant()).candidates();
        UUID candidate = kept.getFirst().getId();
        UUID second = kept.size() > 1 ? kept.get(1).getId() : null;
        return new Waiting(announcement, instructor, session, candidate, second);
    }

    private Waiting anAnnouncementWithTwoCandidates(LocalDate day, LocalTime first,
                                                    LocalTime second) {
        Waiting one = anAnnouncementWithAProposalFor(day, first, second);
        return one;
    }

    private Outcome.Found aProposalFor(LocalDate day, LocalTime... hours) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        AvailabilitySnapshot snapshot = new AvailabilitySnapshot(SOFIA, List.of(day),
                Duration.ofMinutes(90), 3, Set.of(), room, day.minusDays(7), LocalTime.of(10, 0),
                new long[] { open }, new long[] { open },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), TravelTimes.assuming(20), List.of(),
                List.of(new RoomSlots(room, building, 40, Set.of(), new long[] { open })));
        List<Sitting> sittings = new java.util.ArrayList<>();
        for (LocalTime hour : hours) {
            sittings.add(new Sitting.Once(new Candidate(day, SlotGrid.slotOf(hour), room)));
        }
        Ranking ranking = Ranking.of(snapshot, sittings, balanced(), Set.of());
        return new Outcome.Found(ranking, Set.of());
    }

    private static SuggestionPolicy balanced() {
        Map<Criterion, Double> weights = new java.util.EnumMap<>(Criterion.class);
        weights.put(Criterion.ATTENDANCE, 0.32);
        weights.put(Criterion.RECENCY, 0.18);
        weights.put(Criterion.ADJACENCY, 0.14);
        weights.put(Criterion.TIME_OF_DAY, 0.10);
        weights.put(Criterion.ROOM_FIT, 0.08);
        weights.put(Criterion.INSTRUCTOR_PREFERENCE, 0.08);
        weights.put(Criterion.LOAD_BALANCE, 0.06);
        weights.put(Criterion.TRAVEL, 0.04);
        return new SuggestionPolicy(3, Preset.BALANCED, weights, 0.85, 6.0);
    }

    private record Waiting(UUID announcement, UUID instructor, UUID session, UUID candidate,
                           UUID second) {
    }
}
