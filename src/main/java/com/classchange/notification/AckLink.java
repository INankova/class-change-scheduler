package com.classchange.notification;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AckLink {

    private final AckToken tokens;
    private final String baseUrl;
    private final Clock clock;

    AckLink(AckToken tokens, @Value("${classchange.notification.base-url}") String baseUrl,
            Clock clock) {
        this.tokens = tokens;
        this.baseUrl = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1)
                : baseUrl;
        this.clock = clock;
    }

    public String forNotices(List<UUID> notificationIds) {
        return baseUrl + "/api/ack/" + tokens.of(notificationIds, clock.instant());
    }
}
