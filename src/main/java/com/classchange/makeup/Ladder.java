package com.classchange.makeup;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.RoomSlots;

public final class Ladder {

    private Ladder() {
    }

    public static Outcome climb(Function<Set<Relaxation>, Attempt> attempts,
                                Instant notBefore) {
        Set<Relaxation> loosened = new LinkedHashSet<>();
        Attempt strict = attempts.apply(Set.of());
        Attempt latest = strict;
        Ranking reached = rank(strict, strict, Set.of(), notBefore);
        if (anythingRecommended(reached)) {
            return new Outcome.Found(reached, Set.of());
        }
        Ranking onlyCompromise = reached;
        Set<Relaxation> compromiseAt = Set.of();
        for (Relaxation rung : Relaxation.values()) {
            loosened.add(rung);
            Set<Relaxation> applied = Set.copyOf(loosened);
            latest = attempts.apply(applied);
            reached = rank(strict, latest, applied, notBefore);
            if (anythingRecommended(reached)) {
                return new Outcome.Found(reached, applied);
            }
            if (onlyCompromise.all().isEmpty() && !reached.all().isEmpty()) {
                onlyCompromise = reached;
                compromiseAt = applied;
            }
        }
        if (!onlyCompromise.all().isEmpty()) {
            return new Outcome.Found(onlyCompromise, compromiseAt);
        }
        return new Outcome.NothingFound(
                Obstacles.limitingFactor(latest.snapshot(), notBefore),
                Obstacles.nearMisses(latest.snapshot(), notBefore), Set.copyOf(loosened));
    }

    private static boolean anythingRecommended(Ranking reached) {
        return reached.all().stream().anyMatch(offer -> offer.tier() == Tier.RECOMMENDED);
    }

    private static Ranking rank(Attempt strict, Attempt attempt, Set<Relaxation> applied,
                                Instant notBefore) {
        List<Candidate> found = SlotFinder.find(attempt.snapshot(), notBefore);
        List<Sitting> sittings = applied.contains(Relaxation.TWO_HALF_SESSIONS)
                ? pairsAcrossDays(attempt, found) : Sitting.each(found);
        refuseWhatIsNeverRelaxed(strict.snapshot(), attempt.snapshot(), sittings, applied);
        return Ranking.of(attempt.snapshot(),
                onlyWhereTheRoomHoldsThem(attempt.snapshot(), sittings),
                attempt.policy(), applied);
    }

    private static List<Sitting> pairsAcrossDays(Attempt attempt, List<Candidate> found) {
        Map<LocalDate, Candidate> bestOfEachDay = new LinkedHashMap<>();
        for (Candidate candidate : found) {
            bestOfEachDay.merge(candidate.date(), candidate,
                    (standing, rival) -> betterOf(attempt, standing, rival));
        }
        List<Candidate> halves = new ArrayList<>(bestOfEachDay.values());
        halves.sort(Comparator.comparing(Candidate::date));

        List<Sitting> pairs = new ArrayList<>();
        for (int first = 0; first < halves.size(); first++) {
            for (int second = first + 1; second < halves.size(); second++) {
                pairs.add(new Sitting.Twice(halves.get(first), halves.get(second)));
            }
        }
        return pairs;
    }

    private static Candidate betterOf(Attempt attempt, Candidate standing, Candidate rival) {
        double standingScore = ScoreBreakdown
                .of(attempt.snapshot(), standing, attempt.policy()).total();
        double rivalScore = ScoreBreakdown
                .of(attempt.snapshot(), rival, attempt.policy()).total();
        if (standingScore != rivalScore) {
            return standingScore > rivalScore ? standing : rival;
        }
        if (standing.startSlot() != rival.startSlot()) {
            return standing.startSlot() < rival.startSlot() ? standing : rival;
        }
        return standing.roomId().compareTo(rival.roomId()) <= 0 ? standing : rival;
    }

    private static void refuseWhatIsNeverRelaxed(AvailabilitySnapshot strict,
                                                 AvailabilitySnapshot relaxed,
                                                 List<Sitting> sittings,
                                                 Set<Relaxation> applied) {
        if (applied.contains(Relaxation.TWO_HALF_SESSIONS)) {
            Duration both = relaxed.sessionDuration().multipliedBy(2);
            if (both.compareTo(strict.sessionDuration()) > 0) {
                throw new IllegalStateException("two halves of " + relaxed.sessionDuration()
                        + " run longer than the " + strict.sessionDuration()
                        + " they replace, which is never relaxed");
            }
        }
        for (Sitting sitting : sittings) {
            for (Candidate candidate : everyHalfOf(sitting)) {
                holdTheRoomTo(strict, relaxed, sitting, candidate);
            }
        }
    }

    private static void holdTheRoomTo(AvailabilitySnapshot strict, AvailabilitySnapshot relaxed,
                                      Sitting sitting, Candidate candidate) {
        RoomSlots room = roomOf(relaxed, candidate.roomId());
        if (!room.features().containsAll(strict.requiredFeatures())) {
            throw new IllegalStateException("room " + room.roomId() + " does not have "
                    + strict.requiredFeatures() + ", which is never relaxed");
        }
    }

    private static List<Sitting> onlyWhereTheRoomHoldsThem(AvailabilitySnapshot snapshot,
                                                           List<Sitting> sittings) {
        List<Sitting> roomy = new ArrayList<>();
        for (Sitting sitting : sittings) {
            Candidate[] halves = everyHalfOf(sitting).toArray(new Candidate[0]);
            int whoCanCome = SubScores.whoCanCome(snapshot, halves);
            boolean holdsThem = true;
            for (Candidate half : halves) {
                if (roomOf(snapshot, half.roomId()).capacity() < whoCanCome) {
                    holdsThem = false;
                }
            }
            if (holdsThem) {
                roomy.add(sitting);
            }
        }
        return roomy;
    }

    private static List<Candidate> everyHalfOf(Sitting sitting) {
        return switch (sitting) {
            case Sitting.Once(Candidate only) -> List.of(only);
            case Sitting.Twice(Candidate first, Candidate second) -> List.of(first, second);
        };
    }

    private static RoomSlots roomOf(AvailabilitySnapshot snapshot, UUID roomId) {
        for (RoomSlots room : snapshot.eligibleRooms()) {
            if (room.roomId().equals(roomId)) {
                return room;
            }
        }
        throw new IllegalStateException("room " + roomId + " is not one the snapshot offers");
    }
}
