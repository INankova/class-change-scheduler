package com.classchange.notification;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

class AckToken {

    private static final int SHORTEST_KEY_WORTH_HAVING = 32;
    private static final String ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final byte[] secret;
    private final Duration life;

    AckToken(String secret, Duration life) {
        if (secret == null || secret.length() < SHORTEST_KEY_WORTH_HAVING) {
            throw new IllegalArgumentException("the acknowledgement key must be at least "
                    + SHORTEST_KEY_WORTH_HAVING + " characters, and this one is "
                    + (secret == null ? "missing" : secret.length()));
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.life = life;
    }

    String of(List<UUID> notificationIds, Instant now) {
        String payload = now.plus(life).getEpochSecond() + ":" + String.join(",",
                notificationIds.stream().map(UUID::toString).toList());
        byte[] raw = payload.getBytes(StandardCharsets.UTF_8);
        return ENCODER.encodeToString(raw) + "." + ENCODER.encodeToString(sign(raw));
    }

    List<UUID> noticesIn(String token, Instant now) {
        int dot = token.indexOf('.');
        if (dot < 1 || dot != token.lastIndexOf('.')) {
            throw new BadAckTokenException();
        }
        byte[] raw = decode(token.substring(0, dot));
        if (!MessageDigest.isEqual(sign(raw), decode(token.substring(dot + 1)))) {
            throw new BadAckTokenException();
        }
        String payload = new String(raw, StandardCharsets.UTF_8);
        int colon = payload.indexOf(':');
        if (colon < 1) {
            throw new BadAckTokenException();
        }
        if (now.getEpochSecond() > expiryIn(payload.substring(0, colon))) {
            throw new ExpiredAckTokenException();
        }
        return idsIn(payload.substring(colon + 1));
    }

    private static long expiryIn(String seconds) {
        try {
            return Long.parseLong(seconds);
        } catch (NumberFormatException e) {
            throw new BadAckTokenException();
        }
    }

    private static List<UUID> idsIn(String joined) {
        if (joined.isEmpty()) {
            throw new BadAckTokenException();
        }
        List<UUID> ids = new ArrayList<>();
        for (String one : joined.split(",", -1)) {
            try {
                ids.add(UUID.fromString(one));
            } catch (IllegalArgumentException e) {
                throw new BadAckTokenException();
            }
        }
        return List.copyOf(ids);
    }

    private static byte[] decode(String part) {
        try {
            return DECODER.decode(part);
        } catch (IllegalArgumentException e) {
            throw new BadAckTokenException();
        }
    }

    private byte[] sign(byte[] raw) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret, ALGORITHM));
            return mac.doFinal(raw);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("the acknowledgement key cannot be used to sign", e);
        }
    }
}
