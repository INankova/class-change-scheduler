package com.classchange.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.classchange.identity.GroupMembershipRepository;
import com.classchange.notification.InboxItem;
import com.classchange.notification.NewTime;
import com.classchange.notification.NotificationKind;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.ScheduledHour;
import com.classchange.scheduling.SessionStatus;
import org.springframework.stereotype.Component;

@Component
class InboxView {

    private static final List<SessionStatus> STILL_ON = List.of(SessionStatus.SCHEDULED,
            SessionStatus.RESCHEDULED, SessionStatus.MAKEUP);

    private final GroupMembershipRepository memberships;
    private final ClassSessionRepository sessions;

    InboxView(GroupMembershipRepository memberships, ClassSessionRepository sessions) {
        this.memberships = memberships;
        this.sessions = sessions;
    }

    List<InboxCard> of(UUID studentId, List<InboxItem> items) {
        Map<UUID, Window> whenEach = new HashMap<>();
        items.forEach(item -> {
            Window when = whenItLands(item);
            if (when != null) {
                whenEach.put(item.id(), when);
            }
        });
        Map<UUID, Clash> clashes = clashesAmong(studentId, items, whenEach);

        return items.stream().map(item -> card(item, clashes.get(item.id()))).toList();
    }

    private Map<UUID, Clash> clashesAmong(UUID studentId, List<InboxItem> items,
                                          Map<UUID, Window> whenEach) {
        if (whenEach.isEmpty()) {
            return Map.of();
        }
        Instant earliest = whenEach.values().stream().map(Window::from).min(Instant::compareTo)
                .orElseThrow();
        Instant latest = whenEach.values().stream().map(Window::until).max(Instant::compareTo)
                .orElseThrow();
        List<UUID> groupIds = memberships.findGroupIdsOf(studentId,
                LocalDate.ofInstant(earliest, ZoneId.of("UTC")).minusDays(1),
                LocalDate.ofInstant(latest, ZoneId.of("UTC")).plusDays(1));
        if (groupIds.isEmpty()) {
            return Map.of();
        }
        List<ScheduledHour> theirs = sessions.findHoursOfGroupsBetween(groupIds, STILL_ON,
                earliest, latest);

        Map<UUID, Clash> clashes = new HashMap<>();
        for (InboxItem item : items) {
            Window when = whenEach.get(item.id());
            if (when == null) {
                continue;
            }
            theirs.stream()
                    .filter(hour -> !hour.sessionId().equals(item.sessionId()))
                    .filter(hour -> hour.startsAt().isBefore(when.until())
                            && hour.endsAt().isAfter(when.from()))
                    .findFirst()
                    .ifPresent(hour -> clashes.put(item.id(),
                            new Clash(hour.courseCode(),
                                    "You already have " + hour.courseCode() + " then")));
        }
        return clashes;
    }

    private static InboxCard card(InboxItem item, Clash clash) {
        return new InboxCard(item.id(), item.kind(), said(item.kind()), item.courseCode(),
                item.courseTitle(), item.localDate(), item.localStartTime(), item.localEndTime(),
                item.zoneId(), item.roomCode(), item.reason(), item.instructorMessage(),
                arrivedOn(item), item.createdAt(), item.readAt(), item.acknowledgedAt(),
                item.movedTo(), struckThrough(item.kind()), item.calendar(), clash);
    }

    private static String said(NotificationKind kind) {
        return switch (kind) {
            case ABSENCE -> "Your instructor will be away";
            case CANCELLATION -> "This class is cancelled";
            case RESCHEDULE -> "This class has moved";
            case MAKEUP_SCHEDULED -> "A make-up class has been added";
        };
    }

    private static boolean struckThrough(NotificationKind kind) {
        return kind == NotificationKind.CANCELLATION || kind == NotificationKind.RESCHEDULE;
    }

    private static String arrivedOn(InboxItem item) {
        return LocalDate.ofInstant(item.createdAt(), ZoneId.of(item.zoneId())).toString();
    }

    private static Window whenItLands(InboxItem item) {
        NewTime moved = item.movedTo();
        if (moved != null) {
            return window(moved.localDate(), moved.localStartTime(), moved.localEndTime(),
                    item.zoneId());
        }
        if (item.kind() == NotificationKind.MAKEUP_SCHEDULED) {
            return window(item.localDate(), item.localStartTime(), item.localEndTime(),
                    item.zoneId());
        }
        return null;
    }

    private static Window window(String date, String startsAt, String endsAt, String zoneId) {
        if (date == null || startsAt == null || endsAt == null) {
            return null;
        }
        ZoneId zone = ZoneId.of(zoneId);
        LocalDate day = LocalDate.parse(date);
        return new Window(day.atTime(LocalTime.parse(startsAt)).atZone(zone).toInstant(),
                day.atTime(LocalTime.parse(endsAt)).atZone(zone).toInstant());
    }

    private record Window(Instant from, Instant until) {
    }
}
