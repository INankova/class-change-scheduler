package com.classchange.support;

import java.time.Clock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class InjectedClockTest extends AbstractIntegrationTest {

    @Autowired
    private Clock clock;

    @Test
    void integrationTestsSeeAFixedNow() {
        assertThat(clock.instant()).isEqualTo(FixedClockConfig.FIXED_NOW);
        assertThat(clock.instant()).isEqualTo(clock.instant());
    }
}
