package com.classchange.notification;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationStateTest {

    private static final Instant WRITTEN = Instant.parse("2026-03-01T08:00:00Z");
    private static final Instant FIRST_LOOK = Instant.parse("2026-03-02T09:00:00Z");
    private static final Instant DAYS_LATER = Instant.parse("2026-03-05T11:00:00Z");

    private static Notification aNotice() {
        return Notification.forStudent(UUID.randomUUID(), UUID.randomUUID(),
                NotificationKind.CANCELLATION, "{}", WRITTEN);
    }

    @Test
    void theFirstOpeningIsTheOneThatCounts() {
        Notification notice = aNotice();

        notice.markReadAt(FIRST_LOOK);
        notice.markReadAt(DAYS_LATER);

        assertThat(notice.getReadAt()).isEqualTo(FIRST_LOOK);
    }

    @Test
    void theFirstAcknowledgementIsTheOneThatCounts() {
        Notification notice = aNotice();

        notice.acknowledgeAt(FIRST_LOOK);
        notice.acknowledgeAt(DAYS_LATER);

        assertThat(notice.getAcknowledgedAt()).isEqualTo(FIRST_LOOK);
    }
}
