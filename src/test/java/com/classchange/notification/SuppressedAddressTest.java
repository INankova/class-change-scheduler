package com.classchange.notification;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SuppressedAddressTest {

    private static final Instant NOW = Instant.parse("2026-04-14T07:00:00Z");

    @Test
    void anAddressIsRememberedUnderTheSameNameItWasRefusedBy() {
        SuppressedAddress remembered = SuppressedAddress.refused("s1@example.edu",
                "550 no such user", NOW);

        assertThat(remembered.getAddress()).isEqualTo("s1@example.edu");
        assertThat(remembered.getSince()).isEqualTo(NOW);
    }

    @Test
    void theCaseOfAnAddressDoesNotMakeItADifferentAddress() {
        assertThat(SuppressedAddress.refused("S1@Example.EDU", "550", NOW).getAddress())
                .isEqualTo("s1@example.edu");
    }

    @Test
    void spaceAroundAnAddressDoesNotMakeItADifferentAddress() {
        assertThat(SuppressedAddress.refused("  s1@example.edu  ", "550", NOW).getAddress())
                .isEqualTo("s1@example.edu");
    }

    @Test
    void anAddressIsLookedUpTheSameWayItIsStored() {
        assertThat(SuppressedAddress.asKey(" S1@Example.EDU "))
                .isEqualTo(SuppressedAddress.refused("s1@example.edu", "550", NOW).getAddress());
    }
}
