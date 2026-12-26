package com.classchange.web;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.classchange.notification.LiveNotice;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
class NotificationStream {

    private static final Duration BEFORE_RECONNECTING = Duration.ofMinutes(30);

    private final Map<UUID, Set<SseEmitter>> listening = new ConcurrentHashMap<>();

    private volatile Runnable told = () -> { };

    void tellWhenSomeoneArrives(Runnable told) {
        this.told = told;
    }

    SseEmitter open(UUID studentId) {
        SseEmitter phone = new SseEmitter(BEFORE_RECONNECTING.toMillis());
        listening.computeIfAbsent(studentId, whose -> ConcurrentHashMap.newKeySet()).add(phone);
        phone.onCompletion(() -> hangUp(studentId, phone));
        phone.onTimeout(() -> hangUp(studentId, phone));
        phone.onError(broken -> hangUp(studentId, phone));
        told.run();
        return phone;
    }

    boolean anyoneListening() {
        return !listening.isEmpty();
    }

    void deliver(LiveNotice notice) {
        for (SseEmitter phone : listening.getOrDefault(notice.studentId(), Set.of())) {
            try {
                phone.send(SseEmitter.event().data(notice));
            } catch (IOException | IllegalStateException gone) {
                hangUp(notice.studentId(), phone);
            }
        }
    }

    private void hangUp(UUID studentId, SseEmitter phone) {
        listening.computeIfPresent(studentId, (whose, phones) -> {
            phones.remove(phone);
            return phones.isEmpty() ? null : phones;
        });
    }
}
