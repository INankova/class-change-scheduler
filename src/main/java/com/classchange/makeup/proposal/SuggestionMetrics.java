package com.classchange.makeup.proposal;

import java.util.Set;

import com.classchange.makeup.Outcome;
import com.classchange.makeup.Relaxation;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

@Component
class SuggestionMetrics {

    static final String LATENCY = "suggestion.latency";
    static final String CANDIDATES = "suggestion.candidate_count";
    static final String RUNG = "suggestion.relaxation_rung";
    static final String NO_RUNG = "none";

    private final MeterRegistry meters;
    private final DistributionSummary candidates;

    SuggestionMetrics(MeterRegistry meters) {
        this.meters = meters;
        this.candidates = DistributionSummary.builder(CANDIDATES)
                .description("how many slots the ladder came back with")
                .publishPercentileHistogram()
                .register(meters);
    }

    Timer.Sample started() {
        return Timer.start(meters);
    }

    void whatItCameBackWith(Timer.Sample asked, Outcome outcome) {
        asked.stop(Timer.builder(LATENCY)
                .tag("outcome", outcome instanceof Outcome.Found ? "found" : "nothing-fits")
                .publishPercentiles(0.5, 0.99)
                .register(meters));

        candidates.record(switch (outcome) {
            case Outcome.Found found -> found.ranking().all().size();
            case Outcome.NothingFound ignored -> 0;
        });

        meters.counter(RUNG, "rung", theRungItReached(switch (outcome) {
            case Outcome.Found found -> found.applied();
            case Outcome.NothingFound nothing -> nothing.everythingTried();
        })).increment();
    }

    private static String theRungItReached(Set<Relaxation> applied) {
        String rung = NO_RUNG;
        for (Relaxation step : Relaxation.values()) {
            if (applied.contains(step)) {
                rung = step.name();
            }
        }
        return rung;
    }
}
