package com.classchange.makeup;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;

public record Ranking(List<Suggestion> shown, List<Suggestion> all) {

    private static final int SHOWN = 5;
    private static final int ENOUGH_RECOMMENDED = 3;
    private static final int MIDDAY = SlotGrid.slotOf(LocalTime.of(12, 0));

    public Ranking {
        shown = List.copyOf(shown);
        all = List.copyOf(all);
    }

    public static Ranking of(AvailabilitySnapshot snapshot, List<Sitting> sittings,
                             SuggestionPolicy policy, Set<Relaxation> relaxations) {
        List<Suggestion> all = new ArrayList<>();
        for (Sitting sitting : sittings) {
            ScoreBreakdown score = ScoreBreakdown.of(snapshot, sitting, policy);
            all.add(new Suggestion(sitting, score, tierOf(score, policy), relaxations,
                    Attendance.of(snapshot, sitting), snapshot.sessionDuration()));
        }
        all.sort(bestFirst(snapshot));
        return new Ranking(whatToShow(all), all);
    }

    private static Tier tierOf(ScoreBreakdown score, SuggestionPolicy policy) {
        return score.raw().get(Criterion.ATTENDANCE) < policy.attendanceFloor()
                ? Tier.COMPROMISE : Tier.RECOMMENDED;
    }

    private static Comparator<Suggestion> bestFirst(AvailabilitySnapshot snapshot) {
        return Comparator.comparingInt((Suggestion offer) -> offer.tier().ordinal())
                .thenComparing(Comparator.comparingDouble(
                        (Suggestion offer) -> offer.score().total()).reversed())
                .thenComparing(offer -> leading(offer).date())
                .thenComparingInt(offer -> leading(offer).startSlot())
                .thenComparingInt(offer -> capacityOf(snapshot, leading(offer).roomId()))
                .thenComparing(offer -> leading(offer).roomId());
    }

    private static List<Suggestion> whatToShow(List<Suggestion> all) {
        List<Suggestion> recommended = all.stream()
                .filter(offer -> offer.tier() == Tier.RECOMMENDED).toList();
        List<Suggestion> shown = new ArrayList<>(oneFromEachHalfDay(recommended));
        backfill(shown, recommended);
        if (recommended.size() < ENOUGH_RECOMMENDED) {
            List<Suggestion> compromise = all.stream()
                    .filter(offer -> offer.tier() == Tier.COMPROMISE).toList();
            shown.addAll(oneFromEachHalfDay(compromise).stream()
                    .limit(SHOWN - (long) shown.size()).toList());
            backfill(shown, compromise);
        }
        return shown;
    }

    private static List<Suggestion> oneFromEachHalfDay(List<Suggestion> ranked) {
        Set<String> alreadyCovered = new LinkedHashSet<>();
        List<Suggestion> spread = new ArrayList<>();
        for (Suggestion offer : ranked) {
            if (spread.size() == SHOWN) {
                break;
            }
            if (alreadyCovered.add(halfDayOf(offer))) {
                spread.add(offer);
            }
        }
        return spread;
    }

    private static void backfill(List<Suggestion> shown, List<Suggestion> from) {
        for (Suggestion offer : from) {
            if (shown.size() == SHOWN) {
                return;
            }
            if (!shown.contains(offer)) {
                shown.add(offer);
            }
        }
    }

    private static String halfDayOf(Suggestion offer) {
        return leading(offer).date()
                + (leading(offer).startSlot() < MIDDAY ? " morning" : " afternoon");
    }

    private static Candidate leading(Suggestion offer) {
        return switch (offer.sitting()) {
            case Sitting.Once(Candidate only) -> only;
            case Sitting.Twice(Candidate first, _) -> first;
        };
    }

    private static int capacityOf(AvailabilitySnapshot snapshot, UUID roomId) {
        for (RoomSlots room : snapshot.eligibleRooms()) {
            if (room.roomId().equals(roomId)) {
                return room.capacity();
            }
        }
        throw new IllegalArgumentException("room " + roomId + " is not one the snapshot offers");
    }
}
