package com.classchange.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class Acknowledgement {

    private final NotificationRepository notices;
    private final AckToken tokens;
    private final ObjectMapper json;
    private final Clock clock;

    Acknowledgement(NotificationRepository notices, AckToken tokens, ObjectMapper json,
                    Clock clock) {
        this.notices = notices;
        this.tokens = tokens;
        this.json = json;
        this.clock = clock;
    }

    public String tokenFor(List<UUID> notificationIds) {
        return tokens.of(notificationIds, clock.instant());
    }

    @Transactional
    public String by(String token) {
        Instant now = clock.instant();
        List<UUID> covered = tokens.noticesIn(token, now);
        List<Notification> found = notices.findAllById(covered).stream()
                .filter(notice -> notice.getWithdrawnAt() == null)
                .toList();
        if (found.size() != covered.size()) {
            throw new UnknownNotificationException(covered.getFirst());
        }
        found.forEach(notice -> notice.acknowledgeAt(now));

        return AckPage.of(notices.saveAllAndFlush(found).stream()
                .map(notice -> new Noticed(notice.getKind(),
                        json.readValue(notice.getPayload(), NoticePayload.class)))
                .sorted(Comparator.comparing(Noticed::when))
                .toList());
    }
}
