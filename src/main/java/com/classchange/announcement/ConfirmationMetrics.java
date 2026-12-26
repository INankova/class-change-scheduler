package com.classchange.announcement;

import com.classchange.makeup.proposal.ChosenSlot;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
class ConfirmationMetrics {

    static final String RANK_CHOSEN = "confirm.rank_chosen";
    static final String OVERRIDE_RATE = "manual_override_rate";
    static final String OUTCOME = "confirm.outcome";
    static final String CONFLICT_RATE = "confirm.conflict_rate";
    static final String FROM_THE_RANKING = "from-the-ranking";
    static final String BY_HAND = "by-hand";
    static final int OUTSIDE_THE_RANKING = 0;

    private final DistributionSummary ranked;
    private final DistributionSummary byHand;
    private final Counter confirmed;
    private final Counter lost;

    ConfirmationMetrics(MeterRegistry meters) {
        this.ranked = places(meters, FROM_THE_RANKING);
        this.byHand = places(meters, BY_HAND);
        this.confirmed = meters.counter(OUTCOME, "outcome", "confirmed");
        this.lost = meters.counter(OUTCOME, "outcome", "stale");

        Gauge.builder(OVERRIDE_RATE, this, ConfirmationMetrics::overrideRate)
                .description("share of confirmed slots that the instructor picked by hand "
                        + "instead of taking one the ranking offered")
                .register(meters);
        Gauge.builder(CONFLICT_RATE, this, ConfirmationMetrics::conflictRate)
                .description("share of confirmations that found the slot already gone")
                .register(meters);
    }

    private static DistributionSummary places(MeterRegistry meters, String chosen) {
        return DistributionSummary.builder(RANK_CHOSEN)
                .description("which place in the ranking the confirmed slot held, "
                        + "and zero for a slot picked by hand")
                .tag("chosen", chosen)
                .publishPercentileHistogram()
                .register(meters);
    }

    void theyTook(ChosenSlot chosen) {
        if (chosen.pickedByHand()) {
            byHand.record(OUTSIDE_THE_RANKING);
        } else {
            ranked.record(chosen.place());
        }
        confirmed.increment();
    }

    void theSlotWasGone() {
        lost.increment();
    }

    double overrideRate() {
        double all = byHand.count() + ranked.count();
        return all == 0 ? 0 : byHand.count() / all;
    }

    double conflictRate() {
        double all = lost.count() + confirmed.count();
        return all == 0 ? 0 : lost.count() / all;
    }
}
