package com.classchange.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AckTokenTest {

    private static final Instant NOW = Instant.parse("2026-04-14T07:00:00Z");
    private static final Duration THIRTY_DAYS = Duration.ofDays(30);
    private static final AckToken TOKENS =
            new AckToken("a-test-secret-long-enough-to-mean-something", THIRTY_DAYS);
    private static final UUID ONE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID TWO = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void aTokenItMadeIsOneItAccepts() {
        String token = TOKENS.of(List.of(ONE), NOW);

        assertThat(TOKENS.noticesIn(token, NOW)).containsExactly(ONE);
    }

    @Test
    void aTokenCoversEveryNoticeInTheEmailNotJustTheFirst() {
        String token = TOKENS.of(List.of(ONE, TWO), NOW);

        assertThat(TOKENS.noticesIn(token, NOW)).containsExactly(ONE, TWO);
    }

    @Test
    void aTokenPointedAtAnotherNoticeIsRefused() {
        String mine = TOKENS.of(List.of(ONE), NOW);
        String somebodyElses = TOKENS.of(List.of(TWO), NOW);
        String spliced = mine.substring(0, mine.indexOf('.') + 1)
                + somebodyElses.substring(somebodyElses.indexOf('.') + 1);

        assertThat(TOKENS.noticesIn(mine, NOW)).containsExactly(ONE);
        assertThat(TOKENS.noticesIn(somebodyElses, NOW)).containsExactly(TWO);
        assertThatThrownBy(() -> TOKENS.noticesIn(spliced, NOW))
                .isInstanceOf(BadAckTokenException.class);
    }

    @Test
    void aTokenWhoseSignatureHasBeenMeddledWithIsRefused() {
        String token = TOKENS.of(List.of(ONE), NOW);

        assertThat(TOKENS.noticesIn(token, NOW)).containsExactly(ONE);
        assertThatThrownBy(() -> TOKENS.noticesIn(meddledSignature(token), NOW))
                .isInstanceOf(BadAckTokenException.class);
    }

    private static String meddledSignature(String token) {
        int dot = token.indexOf('.');
        char first = token.charAt(dot + 1);
        return token.substring(0, dot + 1) + (first == 'A' ? 'B' : 'A') + token.substring(dot + 2);
    }

    @Test
    void aTokenSignedWithAnotherKeyIsRefused() {
        AckToken somebodyElse =
                new AckToken("a-different-secret-also-long-enough-ok", THIRTY_DAYS);
        String token = somebodyElse.of(List.of(ONE), NOW);

        assertThat(somebodyElse.noticesIn(token, NOW)).containsExactly(ONE);
        assertThatThrownBy(() -> TOKENS.noticesIn(token, NOW))
                .isInstanceOf(BadAckTokenException.class);
    }

    @Test
    void aTokenPastItsLifeIsRefusedEvenThoughTheSignatureIsGood() {
        String token = TOKENS.of(List.of(ONE), NOW);

        assertThat(TOKENS.noticesIn(token, NOW.plus(THIRTY_DAYS))).containsExactly(ONE);
        assertThatThrownBy(() -> TOKENS.noticesIn(token, NOW.plus(THIRTY_DAYS).plusSeconds(1)))
                .isInstanceOf(ExpiredAckTokenException.class);
    }

    @Test
    void rubbishIsRefusedRatherThanCrashing() {
        assertThat(TOKENS.noticesIn(TOKENS.of(List.of(ONE), NOW), NOW)).containsExactly(ONE);

        for (String rubbish : List.of("", ".", "not-a-token", "a.b", "....",
                "!!!!.!!!!", "YWJj")) {
            assertThatThrownBy(() -> TOKENS.noticesIn(rubbish, NOW))
                    .as(rubbish)
                    .isInstanceOf(BadAckTokenException.class);
        }
    }

    @Test
    void aKeyTooShortToMeanAnythingIsRefusedAtTheStart() {
        assertThatThrownBy(() -> new AckToken("too-short", THIRTY_DAYS))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AckToken(null, THIRTY_DAYS))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void twoTokensForTheSameNoticeAtTheSameMomentAreTheSameToken() {
        String token = TOKENS.of(List.of(ONE), NOW);

        assertThat(token).isNotBlank().contains(".");
        assertThat(token).isEqualTo(TOKENS.of(List.of(ONE), NOW));
        assertThat(token).isNotEqualTo(TOKENS.of(List.of(TWO), NOW));
    }
}
