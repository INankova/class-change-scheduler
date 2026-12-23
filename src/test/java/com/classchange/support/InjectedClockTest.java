package com.classchange.support;

import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class InjectedClockTest extends AbstractIntegrationTest {

    @Autowired
    private Clock clock;

    @Test
    void integrationTestsStartAtAKnownNow() {
        assertThat(clock.instant()).isEqualTo(TestClockConfig.START);
        assertThat(clock.instant()).isEqualTo(clock.instant());
    }

    @Test
    void movingTheTestClockIsVisibleToEveryInjectedClock() {
        testClock.advance(Duration.ofMinutes(5));

        assertThat(clock.instant()).isEqualTo(TestClockConfig.START.plusSeconds(300));
    }
}
