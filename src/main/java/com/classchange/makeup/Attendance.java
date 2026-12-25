package com.classchange.makeup;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;

public record Attendance(int canCome, int headcount, Map<UUID, Set<UUID>> keptAwayBy) {

    public Attendance {
        Map<UUID, Set<UUID>> each = new LinkedHashMap<>();
        keptAwayBy.forEach((student, groups) -> each.put(student, Set.copyOf(groups)));
        keptAwayBy = Map.copyOf(each);
        if (canCome < 0) {
            throw new IllegalArgumentException("more students are kept away than there are: "
                    + keptAwayBy.size() + " of " + headcount);
        }
        if (canCome + keptAwayBy.size() != headcount) {
            throw new IllegalArgumentException("the count and the names disagree: " + canCome
                    + " of " + headcount + " can come, but " + keptAwayBy.size()
                    + " are named as kept away");
        }
    }

    public static Attendance of(AvailabilitySnapshot snapshot, Sitting sitting) {
        Candidate[] halves = switch (sitting) {
            case Sitting.Once(Candidate only) -> new Candidate[] { only };
            case Sitting.Twice(Candidate first, Candidate second) ->
                    new Candidate[] { first, second };
        };
        Map<UUID, Set<UUID>> keptAwayBy = SubScores.keptAwayBy(snapshot, halves);
        return new Attendance(snapshot.distinctHeadcount() - keptAwayBy.size(),
                snapshot.distinctHeadcount(), keptAwayBy);
    }
}
