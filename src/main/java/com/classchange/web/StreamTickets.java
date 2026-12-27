package com.classchange.web;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
class StreamTickets {

    static final Duration GOOD_FOR = Duration.ofSeconds(30);

    private final Map<String, Ticket> issued = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    StreamTickets(Clock clock) {
        this.clock = clock;
    }

    String issueTo(UUID studentId) {
        forgetTheExpired();
        byte[] enough = new byte[32];
        random.nextBytes(enough);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(enough);
        issued.put(ticket, new Ticket(studentId, clock.instant().plus(GOOD_FOR)));
        return ticket;
    }

    UUID whoeverHolds(String ticket) {
        Ticket held = ticket == null ? null : issued.remove(ticket);
        if (held == null || !held.expiresAt().isAfter(clock.instant())) {
            throw new NoTicketForThisStreamException();
        }
        return held.studentId();
    }

    private void forgetTheExpired() {
        Instant now = clock.instant();
        issued.values().removeIf(each -> !each.expiresAt().isAfter(now));
    }

    private record Ticket(UUID studentId, Instant expiresAt) { }
}
