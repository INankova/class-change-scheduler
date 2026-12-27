package com.classchange.web;

import com.classchange.support.TheWebApp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeType;
import com.classchange.announcement.Confirmation;
import com.classchange.announcement.Confirmations;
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
import com.classchange.makeup.Candidate;
import com.classchange.makeup.Criterion;
import com.classchange.makeup.Outcome;
import com.classchange.makeup.Preset;
import com.classchange.makeup.Ranking;
import com.classchange.makeup.Sitting;
import com.classchange.makeup.SuggestionPolicy;
import com.classchange.makeup.proposal.Proposals;
import com.classchange.makeup.proposal.StoredCandidate;
import com.classchange.scheduling.AcademicCalendar;
import com.classchange.scheduling.AcademicCalendarRepository;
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
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MetricsTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate TERM_END = LocalDate.of(2026, 6, 5);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final LocalDate FIRST_SEARCHABLE_DAY = LocalDate.of(2026, 3, 3);
    private static final LocalDate LAST_OF_THE_NEARER_WEEKS = LocalDate.of(2026, 3, 23);
    private static final LocalDate THE_DAY = LocalDate.of(2026, 3, 10);
    private static final LocalTime THE_HOUR = LocalTime.of(14, 0);
    private static final LocalTime LATER_THAT_DAY = LocalTime.of(17, 0);

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private Confirmations confirmations;

    @Autowired
    private Proposals proposals;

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

    private UUID instructor;
    private UUID term;
    private UUID room;
    private int nth;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        mvc = TheWebApp.signedInAsTheRequestSays(context);
        jdbc.execute("""
                TRUNCATE proposal_candidate_score, proposal_candidate,
                         makeup_proposal_relaxation, makeup_proposal,
                         suppressed_address, notification_delivery, notification,
                         announcement_journal, change_announcement, class_session, class_series_group,
                         class_series_feature, class_series_preferred_feature, class_series,
                         course, room_booking, room_feature,
                         room, building_travel, building, academic_calendar, term,
                         group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
        instructor = null;
        term = null;
        nth = 0;
    }

    @Test
    void oneLookAtTheSuggestionsIsTimedAndItsSlotsAreCounted() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        double timedBefore = timerCount("suggestion.latency", "outcome", "found");
        double countedBefore = summaryCount("suggestion.candidate_count");
        double slotsBefore = summaryTotal("suggestion.candidate_count");

        theSuggestionsFor(announcement);

        assertThat(timerCount("suggestion.latency", "outcome", "found"))
                .isEqualTo(timedBefore + 1);
        assertThat(summaryCount("suggestion.candidate_count")).isEqualTo(countedBefore + 1);
        assertThat(summaryTotal("suggestion.candidate_count")).isGreaterThan(slotsBefore);
    }

    @Test
    void aSearchThatFindsNothingIsTimedUnderNothingFitsAndCountsNoSlots() throws Exception {
        UUID announcement = anAnnouncementAwaitingAMakeup();
        theOnlyRoomIsTakenFrom(TERM_START, TERM_START.plusDays(70));
        double timedBefore = timerCount("suggestion.latency", "outcome", "nothing-fits");
        double slotsBefore = summaryTotal("suggestion.candidate_count");
        double countedBefore = summaryCount("suggestion.candidate_count");

        theSuggestionsFor(announcement);

        assertThat(timerCount("suggestion.latency", "outcome", "nothing-fits"))
                .isEqualTo(timedBefore + 1);
        assertThat(summaryCount("suggestion.candidate_count")).isEqualTo(countedBefore + 1);
        assertThat(summaryTotal("suggestion.candidate_count")).isEqualTo(slotsBefore);
    }

    @Test
    void theRungTheLadderStoppedAtIsNamedWhetherItClimbedOrNot() throws Exception {
        UUID straightforward = anAnnouncementAwaitingAMakeup();
        double unrelaxedBefore = counterCount("suggestion.relaxation_rung", "rung", "none");

        theSuggestionsFor(straightforward);

        assertThat(counterCount("suggestion.relaxation_rung", "rung", "none"))
                .isEqualTo(unrelaxedBefore + 1);

        UUID crowded = anAnnouncementAwaitingAMakeup();
        theOnlyRoomIsTakenFrom(FIRST_SEARCHABLE_DAY, LAST_OF_THE_NEARER_WEEKS);
        double climbedBefore = counterCount("suggestion.relaxation_rung", "rung",
                "LONGER_WINDOW");

        theSuggestionsFor(crowded);

        assertThat(counterCount("suggestion.relaxation_rung", "rung", "LONGER_WINDOW"))
                .isEqualTo(climbedBefore + 1);
    }

    @Test
    void theSlotTheyTookIsRecordedByTheNumberItHadOnTheScreen() {
        Waiting first = aProposalOffering(THE_DAY, THE_HOUR);
        double placesBefore = summaryTotal("confirm.rank_chosen", "chosen", "from-the-ranking");
        double takenBefore = summaryCount("confirm.rank_chosen", "chosen", "from-the-ranking");

        itIsConfirmed(first, first.candidate());

        assertThat(summaryTotal("confirm.rank_chosen", "chosen", "from-the-ranking"))
                .isEqualTo(placesBefore + 1);
        assertThat(summaryCount("confirm.rank_chosen", "chosen", "from-the-ranking"))
                .isEqualTo(takenBefore + 1);

        Waiting second = aProposalOffering(THE_DAY, THE_HOUR, LATER_THAT_DAY);

        itIsConfirmed(second, second.second());

        assertThat(summaryTotal("confirm.rank_chosen", "chosen", "from-the-ranking"))
                .isEqualTo(placesBefore + 3);
        assertThat(summaryCount("confirm.rank_chosen", "chosen", "from-the-ranking"))
                .isEqualTo(takenBefore + 2);
    }

    @Test
    void anHourPickedByHandIsCountedOutsideTheRankingAndShowsInTheOverrideRate() {
        Waiting byHand = aProposalPickedByHand(THE_DAY, THE_HOUR);
        double outsideBefore = summaryCount("confirm.rank_chosen", "chosen", "by-hand");
        double placesBefore = summaryTotal("confirm.rank_chosen", "chosen", "by-hand");
        double rateBefore = gauge("manual_override_rate");

        itIsConfirmed(byHand, byHand.candidate());

        assertThat(summaryCount("confirm.rank_chosen", "chosen", "by-hand"))
                .isEqualTo(outsideBefore + 1);
        assertThat(summaryTotal("confirm.rank_chosen", "chosen", "by-hand"))
                .isEqualTo(placesBefore);
        assertThat(gauge("manual_override_rate")).isGreaterThan(rateBefore);

        double afterTheOverride = gauge("manual_override_rate");
        Waiting fromTheList = aProposalOffering(THE_DAY, LATER_THAT_DAY);
        itIsConfirmed(fromTheList, fromTheList.candidate());

        assertThat(gauge("manual_override_rate")).isLessThan(afterTheOverride);
    }

    @Test
    void aSlotGoneBeforeTheConfirmationArrivesMovesTheConflictRate() {
        Waiting waiting = aProposalOffering(THE_DAY, THE_HOUR);
        somebodyElseTakes(THE_DAY, THE_HOUR);
        double lostBefore = counterCount("confirm.outcome", "outcome", "stale");
        double tookBefore = counterCount("confirm.outcome", "outcome", "confirmed");
        double rateBefore = gauge("confirm.conflict_rate");

        Confirmation outcome = confirmations.confirm(waiting.announcement(), waiting.instructor(),
                waiting.candidate(), Preset.BALANCED, testClock.instant());

        assertThat(outcome).isInstanceOf(Confirmation.Stale.class);
        assertThat(counterCount("confirm.outcome", "outcome", "stale")).isEqualTo(lostBefore + 1);
        assertThat(gauge("confirm.conflict_rate")).isGreaterThan(rateBefore);

        double afterTheConflict = gauge("confirm.conflict_rate");
        Waiting next = aProposalOffering(THE_DAY, LATER_THAT_DAY);
        itIsConfirmed(next, next.candidate());

        assertThat(counterCount("confirm.outcome", "outcome", "confirmed"))
                .isEqualTo(tookBefore + 1);
        assertThat(gauge("confirm.conflict_rate")).isLessThan(afterTheConflict);
    }

    @Test
    void everyMetricTheDesignNamesIsThereToBeRead() throws Exception {
        theSuggestionsFor(anAnnouncementAwaitingAMakeup());

        String names = mvc.perform(get("/actuator/metrics").with(jwt()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(names).contains("suggestion.latency", "suggestion.candidate_count",
                "suggestion.relaxation_rung", "confirm.conflict_rate", "confirm.rank_chosen",
                "manual_override_rate", "email.failure_rate", "email.bounce_rate",
                "read_rate_at_T24h");
    }

    private void theSuggestionsFor(UUID announcement) throws Exception {
        mvc.perform(get("/api/announcements/" + announcement + "/makeup-suggestions")
                        .header("X-Instructor-Id", instructor))
                .andExpect(status().isOk());
    }

    private void itIsConfirmed(Waiting waiting, UUID candidate) {
        assertThat(confirmations.confirm(waiting.announcement(), waiting.instructor(), candidate,
                Preset.BALANCED, testClock.instant()))
                .isInstanceOf(Confirmation.Confirmed.class);
    }

    private double timerCount(String name, String tag, String value) {
        Search found = meters.find(name).tag(tag, value);
        return found.timer() == null ? 0 : found.timer().count();
    }

    private double counterCount(String name, String tag, String value) {
        Search found = meters.find(name).tag(tag, value);
        return found.counter() == null ? 0 : found.counter().count();
    }

    private double summaryCount(String name, String... tag) {
        Search found = tag.length == 0 ? meters.find(name) : meters.find(name).tag(tag[0], tag[1]);
        return found.summary() == null ? 0 : found.summary().count();
    }

    private double summaryTotal(String name, String... tag) {
        Search found = tag.length == 0 ? meters.find(name) : meters.find(name).tag(tag[0], tag[1]);
        return found.summary() == null ? 0 : found.summary().totalAmount();
    }

    private double gauge(String name) {
        return meters.get(name).gauge().value();
    }

    private UUID anAnnouncementAwaitingAMakeup() {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, aSession(),
                instructor, "Illness", null, true, false)).getId();
    }

    private Waiting aProposalOffering(LocalDate day, LocalTime... hours) {
        return aProposalFor(day, false, hours);
    }

    private Waiting aProposalPickedByHand(LocalDate day, LocalTime... hours) {
        return aProposalFor(day, true, hours);
    }

    private Waiting aProposalFor(LocalDate day, boolean byHand, LocalTime... hours) {
        UUID session = aSession();
        UUID announcement = announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                session, instructor, "Illness", null, true, false)).getId();
        Outcome.Found found = aRankingOf(day, hours);
        List<StoredCandidate> kept = byHand
                ? proposals.recordByHand(announcement, found, testClock.instant()).candidates()
                : proposals.record(announcement, found, testClock.instant()).candidates();
        return new Waiting(announcement, instructor, kept.getFirst().getId(),
                kept.size() > 1 ? kept.get(1).getId() : null);
    }

    private void somebodyElseTakes(LocalDate day, LocalTime hour) {
        ZonedDateTime from = day.atTime(hour).atZone(SOFIA);
        bookings.saveAndFlush(new RoomBooking(room, from.toInstant(),
                from.plusMinutes(90).toInstant()));
    }

    private void theOnlyRoomIsTakenFrom(LocalDate from, LocalDate until) {
        for (LocalDate day = from; !day.isAfter(until); day = day.plusDays(1)) {
            bookings.save(new RoomBooking(room, day.atTime(7, 0).atZone(SOFIA).toInstant(),
                    day.atTime(22, 0).atZone(SOFIA).toInstant()));
        }
        bookings.flush();
    }

    private UUID aSession() {
        nth++;
        instructor = instructors.saveAndFlush(
                new Instructor("teacher" + nth + "@example.edu", 6)).getId();
        if (term == null) {
            term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START, TERM_END))
                    .getId();
            UUID building = buildings.saveAndFlush(new Building("NORTH")).getId();
            room = rooms.saveAndFlush(new Room("N-101", building, 40, Set.of())).getId();
            for (LocalDate day = TERM_START; !day.isAfter(TERM_END); day = day.plusDays(1)) {
                calendar.save(new AcademicCalendar(term, day,
                        day.getDayOfWeek().getValue() <= 5 ? DayKind.TEACHING : DayKind.CLOSURE));
            }
            calendar.flush();
        }

        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-" + nth, term, 3));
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
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    private Outcome.Found aRankingOf(LocalDate day, LocalTime... hours) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        UUID building = jdbc.queryForObject("SELECT id FROM building LIMIT 1", UUID.class);
        AvailabilitySnapshot snapshot = new AvailabilitySnapshot(SOFIA, List.of(day),
                Duration.ofMinutes(90), 3, Set.of(), room, day.minusDays(7), LocalTime.of(10, 0),
                new long[] { open }, new long[] { open },
                new long[] { SlotGrid.everyHalfHour() }, Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of(), TravelTimes.assuming(20), List.of(),
                List.of(new RoomSlots(room, building, 40, Set.of(), new long[] { open })));
        List<Sitting> sittings = new ArrayList<>();
        for (LocalTime hour : hours) {
            sittings.add(new Sitting.Once(new Candidate(day, SlotGrid.slotOf(hour), room)));
        }
        return new Outcome.Found(Ranking.of(snapshot, sittings, balanced(), Set.of()), Set.of());
    }

    private static SuggestionPolicy balanced() {
        Map<Criterion, Double> weights = new EnumMap<>(Criterion.class);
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

    private record Waiting(UUID announcement, UUID instructor, UUID candidate, UUID second) {
    }
}
