package com.classchange.notification;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

record Noticed(NotificationKind kind, NoticePayload facts) {

    LocalDateTime when() {
        NewTime moved = kind == NotificationKind.RESCHEDULE ? facts.movedTo() : null;
        return moved == null
                ? LocalDateTime.of(LocalDate.parse(facts.localDate()),
                        LocalTime.parse(facts.localStartTime()))
                : LocalDateTime.of(LocalDate.parse(moved.localDate()),
                        LocalTime.parse(moved.localStartTime()));
    }
}
