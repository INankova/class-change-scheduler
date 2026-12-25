package com.classchange.makeup;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.Feature;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import com.classchange.identity.Instructor;
import com.classchange.identity.InstructorRepository;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.makeup.proposal.Proposals;
import com.classchange.makeup.proposal.StoredCandidate;
import com.classchange.makeup.proposal.StoredProposal;
import com.classchange.makeup.proposal.UnknownCandidateException;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional
class ProposalTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final Instant NOW = Instant.parse("2026-04-06T09:00:00Z");

    private UUID theRoom;

    @Autowired
    private Proposals proposals;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private InstructorRepository instructors;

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
    private BuildingRepository buildings;

    @Autowired
    private StudentGroupRepository groups;

    @Test
    void everyCandidateIsKeptInTheOrderItWasRanked() {
        UUID announcement = anAnnouncement();

        StoredProposal proposal = proposals.record(announcement, threeSlots(), NOW);

        assertThat(proposal.candidates()).hasSize(3)
                .extracting(StoredCandidate::place).containsExactly(1, 2, 3);
        assertThat(proposal.candidates())
                .extracting(candidate -> candidate.total().doubleValue())
                .isSortedAccordingTo((first, second) -> Double.compare(second, first));
    }

    @Test
    void theBreakdownOfEveryCandidateSurvivesToSixDecimals() {
        UUID announcement = anAnnouncement();
        Outcome.Found found = threeSlots();
        Suggestion best = found.ranking().all().getFirst();

        StoredProposal proposal = proposals.record(announcement, found, NOW);

        StoredCandidate first = proposal.candidates().getFirst();
        for (Criterion criterion : Criterion.values()) {
            StoredCandidate.StoredScore score = first.scoreFor(criterion).orElseThrow();
            assertThat(score.raw()).as("%s raw", criterion)
                    .isEqualByComparingTo(rounded(best.score().raw().get(criterion)));
            assertThat(score.weighted()).as("%s weighted", criterion)
                    .isEqualByComparingTo(rounded(best.score().weighted().get(criterion)));
        }
    }

    @Test
    void thePolicyVersionAndPresetAreRecordedOnTheProposal() {
        StoredProposal proposal = proposals.record(anAnnouncement(), threeSlots(), NOW);

        assertThat(proposal.policyVersion()).isEqualTo(3);
        assertThat(proposal.preset()).isEqualTo(Preset.BALANCED);
    }

    @Test
    void theProposalItselfRefusesACandidateItDoesNotHold() {
        StoredProposal proposal = proposals.record(anAnnouncement(), threeSlots(), NOW);
        UUID stranger = UUID.randomUUID();

        assertThatThrownBy(() -> proposal.confirm(stranger, UUID.randomUUID(), NOW))
                .isInstanceOf(UnknownCandidateException.class)
                .hasMessageContaining(stranger.toString());
    }

    @Test
    void whatWasShownIsMarkedApartFromWhatWaitedBehindShowAllOptions() {
        UUID announcement = anAnnouncement();
        Outcome.Found found = sixSlots();

        StoredProposal proposal = proposals.record(announcement, found, NOW);

        assertThat(proposal.candidates()).hasSize(6);
        assertThat(proposal.candidates()).filteredOn(StoredCandidate::shown).hasSize(5);
    }

    @Test
    void aSplitSuggestionKeepsBothOfItsHalves() {
        UUID announcement = anAnnouncement();
        Outcome.Found split = oneSplitAcrossTwoDays();

        StoredProposal proposal = proposals.record(announcement, split, NOW);

        assertThat(proposal.candidates()).singleElement()
                .extracting(StoredCandidate::sitting)
                .isInstanceOfSatisfying(Sitting.Twice.class, pair -> {
                    assertThat(pair.first().date()).isEqualTo(MONDAY);
                    assertThat(pair.second().date()).isEqualTo(MONDAY.plusDays(1));
                });
    }

    @Test
    void everyRelaxationThatWasAppliedIsKeptOnTheProposal() {
        UUID announcement = anAnnouncement();
        Outcome.Found afterTheLadder = new Outcome.Found(threeSlots().ranking(),
                Set.of(Relaxation.LONGER_WINDOW, Relaxation.LOWER_ATTENDANCE_FLOOR));

        StoredProposal proposal = proposals.record(announcement, afterTheLadder, NOW);

        assertThat(proposal.relaxations()).containsExactlyInAnyOrder(
                Relaxation.LONGER_WINDOW, Relaxation.LOWER_ATTENDANCE_FLOOR);
    }

    @Test
    void aProposalWithNothingRelaxedKeepsAnEmptySetRatherThanANull() {
        StoredProposal proposal = proposals.record(anAnnouncement(), threeSlots(), NOW);

        assertThat(proposal.relaxations()).isEmpty();
    }

    @Test
    void theMostRecentProposalIsTheOneThatComesBack() {
        UUID announcement = anAnnouncement();
        proposals.record(announcement, threeSlots(), NOW);
        StoredProposal later = proposals.record(announcement, sixSlots(),
                NOW.plus(Duration.ofMinutes(5)));

        assertThat(proposals.mostRecentFor(announcement)).get()
                .extracting(StoredProposal::id).isEqualTo(later.id());
    }

    @Test
    void anAnnouncementThatWasNeverGivenASuggestionHasNoProposal() {
        assertThat(proposals.mostRecentFor(anAnnouncement())).isEmpty();
    }

    @Test
    void theDatabaseRefusesTwoHalvesOnTheSameDay() {
        UUID proposal = proposals.record(anAnnouncement(), threeSlots(), NOW).id();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO proposal_candidate (id, proposal_id, place, shown, tier, on_date,
                        start_slot, room_id, second_date, second_start_slot, total)
                VALUES (?, ?, 9, false, 'RECOMMENDED', ?, 40, NULL, ?, 44, 0.5)
                """, UUID.randomUUID(), proposal, MONDAY, MONDAY))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("halves_fall_on_different_days");
    }

    @Test
    void theDatabaseRefusesHalfOfASecondHalf() {
        UUID proposal = proposals.record(anAnnouncement(), threeSlots(), NOW).id();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO proposal_candidate (id, proposal_id, place, shown, tier, on_date,
                        start_slot, second_date, total)
                VALUES (?, ?, 9, false, 'RECOMMENDED', ?, 40, ?, 0.5)
                """, UUID.randomUUID(), proposal, MONDAY, MONDAY.plusDays(1)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("second_half_is_whole_or_absent");
    }

    @Test
    void theDatabaseRefusesTwoCandidatesInTheSamePlace() {
        StoredProposal proposal = proposals.record(anAnnouncement(), threeSlots(), NOW);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO proposal_candidate (id, proposal_id, place, shown, tier, on_date,
                        start_slot, total)
                VALUES (?, ?, 1, false, 'RECOMMENDED', ?, 40, 0.5)
                """, UUID.randomUUID(), proposal.id(), MONDAY))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("place_is_unique");
    }

    @Test
    void theDatabaseRefusesAProposalWithoutAPolicyVersion() {
        UUID announcement = anAnnouncement();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO makeup_proposal (id, announcement_id, policy_version, preset,
                        generated_at)
                VALUES (?, ?, 0, 'BALANCED', now())
                """, UUID.randomUUID(), announcement))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("policy_is_versioned");
    }

    @Test
    void deletingTheAnnouncementTakesItsProposalsWithIt() {
        UUID announcement = anAnnouncement();
        proposals.record(announcement, threeSlots(), NOW);

        jdbc.update("DELETE FROM change_announcement WHERE id = ?", announcement);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM makeup_proposal WHERE "
                + "announcement_id = ?", Integer.class, announcement)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM proposal_candidate_score",
                Integer.class)).isZero();
    }

    private static BigDecimal rounded(double score) {
        return BigDecimal.valueOf(score).setScale(6, java.math.RoundingMode.HALF_UP);
    }

    private UUID anAnnouncement() {
        UUID instructor = instructors
                .saveAndFlush(new Instructor(UUID.randomUUID() + "@example.edu", 6)).getId();
        UUID term = terms.saveAndFlush(new Term("Spring " + UUID.randomUUID(), SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        UUID building = buildings.saveAndFlush(new Building("B" + shortId())).getId();
        UUID room = rooms.saveAndFlush(new Room("R-" + shortId(), building, 40, Set.of())).getId();
        this.theRoom = room;
        StudentGroup group = groups.saveAndFlush(new StudentGroup("G-" + shortId(), term, 30));
        Course course = courses.saveAndFlush(new Course("C" + shortId(), "Databases"));
        UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term,
                java.time.DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();
        ZonedDateTime start = MONDAY.atTime(10, 0).atZone(SOFIA);
        ClassSession session = sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED));

        UUID announcement = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO change_announcement (id, type, session_id, actor_instructor_id,
                        reason, created_at, status, affected_student_count, makeup_hold_until)
                VALUES (?, 'CANCELLATION', ?, ?, 'Illness', now(), 'AWAITING_MAKEUP', 30,
                        now() + interval '30 minutes')
                """, announcement, session.getId(), instructor);
        return announcement;
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private Outcome.Found threeSlots() {
        return rankingOf(List.of(at(0, LocalTime.of(10, 0)), at(1, LocalTime.of(14, 0)),
                at(2, LocalTime.of(9, 0))), 3);
    }

    private Outcome.Found sixSlots() {
        return rankingOf(List.of(at(0, LocalTime.of(10, 0)), at(0, LocalTime.of(15, 0)),
                at(1, LocalTime.of(9, 0)), at(1, LocalTime.of(16, 0)),
                at(2, LocalTime.of(11, 0)), at(2, LocalTime.of(17, 0))), 3);
    }

    private Outcome.Found oneSplitAcrossTwoDays() {
        AvailabilitySnapshot snapshot = snapshot(2);
        Ranking ranking = Ranking.of(snapshot, List.of(new Sitting.Twice(
                at(0, LocalTime.of(10, 0)), at(1, LocalTime.of(14, 0)))), balanced(), Set.of());
        return new Outcome.Found(ranking, Set.of(Relaxation.TWO_HALF_SESSIONS));
    }

    private Outcome.Found rankingOf(List<Candidate> candidates, int days) {
        return new Outcome.Found(Ranking.of(snapshot(days), Sitting.each(candidates),
                balanced(), Set.of()), Set.of());
    }

    private Candidate at(int day, LocalTime time) {
        return new Candidate(MONDAY.plusDays(day), SlotGrid.slotOf(time), theRoom);
    }

    private AvailabilitySnapshot snapshot(int days) {
        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        long[] everyDay = new long[days];
        long[] starts = new long[days];
        java.util.Arrays.fill(everyDay, open);
        java.util.Arrays.fill(starts, SlotGrid.everyHalfHour());
        List<LocalDate> dates = new java.util.ArrayList<>();
        for (int day = 0; day < days; day++) {
            dates.add(MONDAY.plusDays(day));
        }
        return new AvailabilitySnapshot(SOFIA, dates, Duration.ofMinutes(90), 30, Set.of(),
                theRoom, MONDAY.minusDays(7), LocalTime.of(10, 0), everyDay, everyDay, starts,
                Map.of(), Map.of(), noClashes(), Map.of(), Map.of(), TravelTimes.assuming(20),
                List.of(), List.of(new RoomSlots(theRoom, UUID.randomUUID(), 40,
                        Set.<Feature>of(), everyDay.clone())));
    }

    private static Map<UUID, Set<UUID>> noClashes() {
        Map<UUID, Set<UUID>> who = new LinkedHashMap<>();
        for (int student = 0; student < 30; student++) {
            who.put(UUID.randomUUID(), Set.<UUID>of());
        }
        return who;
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
}
