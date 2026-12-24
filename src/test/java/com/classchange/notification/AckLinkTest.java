package com.classchange.notification;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AckLinkTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-04-14T07:00:00Z"), ZoneOffset.UTC);
    private static final AckToken TOKENS =
            new AckToken("a-test-secret-long-enough-to-mean-something", Duration.ofDays(30));
    private static final UUID ONE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TWO = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void aLinkPointsAtTheEndpointThatAnswersIt() {
        assertThat(linkFrom("https://classes.example.edu").forNotices(List.of(ONE)))
                .startsWith("https://classes.example.edu/api/ack/");
    }

    @Test
    void aTrailingSlashInTheBaseAddressDoesNotDoubleUp() {
        assertThat(linkFrom("https://classes.example.edu/").forNotices(List.of(ONE)))
                .isEqualTo(linkFrom("https://classes.example.edu").forNotices(List.of(ONE)))
                .doesNotContain("//api");
    }

    @Test
    void theLinkCarriesATokenTheVerifierAccepts() {
        String link = linkFrom("https://h").forNotices(List.of(ONE, TWO));

        assertThat(TOKENS.noticesIn(link.substring(link.lastIndexOf('/') + 1), CLOCK.instant()))
                .containsExactly(ONE, TWO);
    }

    private static AckLink linkFrom(String baseUrl) {
        return new AckLink(TOKENS, baseUrl, CLOCK);
    }
}
