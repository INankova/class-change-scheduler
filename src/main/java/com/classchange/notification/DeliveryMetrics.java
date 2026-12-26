package com.classchange.notification;

import java.util.List;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
class DeliveryMetrics {

    static final String DELIVERY = "email.delivery";
    static final String FAILURE_RATE = "email.failure_rate";
    static final String BOUNCE_RATE = "email.bounce_rate";
    static final String READ_RATE = "read_rate_at_T24h";

    private final Counter sent;
    private final Counter bounced;
    private final Counter failed;
    private final Counter givenUp;
    private final DistributionSummary readByThen;

    DeliveryMetrics(MeterRegistry meters) {
        this.sent = meters.counter(DELIVERY, "outcome", "sent");
        this.bounced = meters.counter(DELIVERY, "outcome", "bounced");
        this.failed = meters.counter(DELIVERY, "outcome", "failed");
        this.givenUp = meters.counter(DELIVERY, "outcome", "given-up");
        this.readByThen = DistributionSummary.builder(READ_RATE)
                .description("share of a change's notices that had been read by the time "
                        + "the reminder went out, a day before the class")
                .publishPercentileHistogram()
                .register(meters);

        Gauge.builder(FAILURE_RATE, this, DeliveryMetrics::failureRate)
                .description("share of emailed notices that did not reach the address")
                .register(meters);
        Gauge.builder(BOUNCE_RATE, this, DeliveryMetrics::bounceRate)
                .description("share of emailed notices refused for good")
                .register(meters);
    }

    void wentOut(int notices) {
        sent.increment(notices);
    }

    void cameBackForGood(int notices) {
        bounced.increment(notices);
    }

    void willBeTriedAgain() {
        failed.increment();
    }

    void givenUpOn() {
        givenUp.increment();
    }

    void readByTheReminder(List<Notification> standing) {
        if (standing.isEmpty()) {
            return;
        }
        long read = standing.stream().filter(notice -> notice.getReadAt() != null).count();
        readByThen.record((double) read / standing.size());
    }

    double failureRate() {
        double all = everyAttempt();
        return all == 0 ? 0 : (bounced.count() + givenUp.count() + failed.count()) / all;
    }

    double bounceRate() {
        double all = everyAttempt();
        return all == 0 ? 0 : bounced.count() / all;
    }

    private double everyAttempt() {
        return sent.count() + bounced.count() + givenUp.count() + failed.count();
    }
}
