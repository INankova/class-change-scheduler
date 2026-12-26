package com.classchange.makeup.proposal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.SearchTerms;
import com.classchange.availability.Snapshots;
import com.classchange.makeup.Attempt;
import com.classchange.makeup.Criterion;
import com.classchange.makeup.Ladder;
import com.classchange.makeup.Outcome;
import com.classchange.makeup.Preset;
import com.classchange.makeup.Relaxation;
import io.micrometer.core.instrument.Timer;
import com.classchange.makeup.SuggestionPolicy;
import com.classchange.makeup.policy.Policies;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Suggestions {

    private static final int NORMAL_WINDOW = 15;
    private static final int LONGER_WINDOW = 30;
    private static final int CALENDAR_DAYS_PER_TEACHING_DAY = 2;
    private static final double RELAXED_FLOOR = 0.60;

    private final Snapshots snapshots;
    private final Policies policies;
    private final Proposals proposals;
    private final SuggestionMetrics metrics;

    public Suggestions(Snapshots snapshots, Policies policies, Proposals proposals,
                       SuggestionMetrics metrics) {
        this.metrics = metrics;
        this.snapshots = snapshots;
        this.policies = policies;
        this.proposals = proposals;
    }

    @Transactional
    public Proposed propose(UUID announcementId, UUID sessionId, Preset preset, Instant asked) {
        SuggestionPolicy asTimetabled = policies.current(preset);

        Timer.Sample watching = metrics.started();
        Outcome outcome = Ladder.climb(
                loosened -> attemptWith(sessionId, asTimetabled, loosened, asked), asked);
        metrics.whatItCameBackWith(watching, outcome);

        if (outcome instanceof Outcome.Found found) {
            return Proposed.of(outcome, proposals.record(announcementId, found, asked));
        }
        return new Proposed(outcome, Map.of());
    }

    private Attempt attemptWith(UUID sessionId, SuggestionPolicy asTimetabled,
                                Set<Relaxation> loosened, Instant asked) {
        int teachingDays = loosened.contains(Relaxation.LONGER_WINDOW)
                ? LONGER_WINDOW : NORMAL_WINDOW;
        LocalDate opens = LocalDate.ofInstant(asked, snapshots.campusZoneOf(sessionId))
                .plusDays(1);
        SearchTerms searching = new SearchTerms(opens,
                opens.plusDays((long) teachingDays * CALENDAR_DAYS_PER_TEACHING_DAY),
                teachingDays,
                loosened.contains(Relaxation.LATER_TEACHING_HOURS),
                loosened.contains(Relaxation.TWO_HALF_SESSIONS),
                loosened.contains(Relaxation.CAPACITY_FOR_THOSE_WHO_CAN_COME),
                loosened.contains(Relaxation.ONLY_REQUIRED_FEATURES));

        AvailabilitySnapshot snapshot = snapshots.forSession(sessionId, searching);
        return new Attempt(snapshot, loosened.contains(Relaxation.LOWER_ATTENDANCE_FLOOR)
                ? withALowerFloor(asTimetabled) : asTimetabled);
    }

    private static SuggestionPolicy withALowerFloor(SuggestionPolicy asTimetabled) {
        Map<Criterion, Double> weights = new EnumMap<>(asTimetabled.weights());
        return new SuggestionPolicy(asTimetabled.version(), asTimetabled.preset(), weights,
                RELAXED_FLOOR, asTimetabled.comfortableHoursADay());
    }
}
