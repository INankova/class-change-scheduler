package com.classchange.web;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.notification.InboxItem;
import com.classchange.notification.NotificationKind;
import com.classchange.notification.StudentInbox;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.MakeupOrigin;
import com.classchange.scheduling.ScheduledHour;
import org.springframework.stereotype.Component;

@Component
class StudentWeekView {

    private final StandingChanges standing;
    private final StudentInbox inbox;
    private final ClassSessionRepository sessions;

    StudentWeekView(StandingChanges standing, StudentInbox inbox,
                    ClassSessionRepository sessions) {
        this.standing = standing;
        this.inbox = inbox;
        this.sessions = sessions;
    }

    List<StudentHour> of(UUID studentId, List<ScheduledHour> hours) {
        List<UUID> sessionIds = hours.stream().map(ScheduledHour::sessionId).toList();
        Map<UUID, ChangeAnnouncement> changes = standing.onSessions(sessionIds);
        Map<UUID, InboxItem> told = inbox.whatTheyWereTold(studentId,
                changes.values().stream().map(ChangeAnnouncement::getId).toList());
        Map<UUID, MadeUpFor> replacing = whatEachMakesUpFor(sessionIds);

        List<StudentHour> week = new ArrayList<>(hours.size());
        for (ScheduledHour hour : hours) {
            ChangeAnnouncement change = changes.get(hour.sessionId());
            week.add(present(hour, change == null ? null : told.get(change.getId()),
                    replacing.get(hour.sessionId())));
        }
        return markClashes(week);
    }

    private Map<UUID, MadeUpFor> whatEachMakesUpFor(List<UUID> sessionIds) {
        if (sessionIds.isEmpty()) {
            return Map.of();
        }
        List<MakeupOrigin> origins = sessions.findOriginsOf(sessionIds);
        if (origins.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ScheduledHour> described = new HashMap<>();
        for (ScheduledHour hour : sessions.describeAll(origins.stream()
                .map(MakeupOrigin::originSessionId).toList())) {
            described.put(hour.sessionId(), hour);
        }

        Map<UUID, MadeUpFor> replacing = new HashMap<>();
        for (MakeupOrigin origin : origins) {
            ScheduledHour was = described.get(origin.originSessionId());
            if (was != null) {
                replacing.put(origin.sessionId(), new MadeUpFor(was.sessionId(), was.courseCode(),
                        was.localDate(), was.localStartTime()));
            }
        }
        return replacing;
    }

    private static StudentHour present(ScheduledHour hour, InboxItem told, MadeUpFor replacing) {
        ZoneId zone = ZoneId.of(hour.zoneId());
        NotificationKind kind = told == null ? null : told.kind();
        return new StudentHour(hour.sessionId(), hour.courseCode(), hour.courseTitle(),
                hour.localDate(), hour.localStartTime(),
                hour.endsAt().atZone(zone).toLocalTime(), hour.zoneId(), hour.roomCode(),
                said(kind, replacing), told == null ? null : told.reason(), struckThrough(kind),
                told == null ? null : told.movedTo(), replacing,
                told == null ? null : told.id(), null);
    }

    private static String said(NotificationKind kind, MadeUpFor replacing) {
        if (kind == null) {
            return replacing == null ? null : "Make-up class";
        }
        return switch (kind) {
            case ABSENCE -> "Your instructor will be away";
            case CANCELLATION -> "Cancelled";
            case RESCHEDULE -> "Moved";
            case MAKEUP_SCHEDULED -> "Make-up class";
        };
    }

    private static boolean struckThrough(NotificationKind kind) {
        return kind == NotificationKind.CANCELLATION || kind == NotificationKind.RESCHEDULE;
    }

    private static List<StudentHour> markClashes(List<StudentHour> week) {
        List<StudentHour> marked = new ArrayList<>(week.size());
        for (StudentHour hour : week) {
            marked.add(hour.struckThrough() ? hour : withClash(hour, week));
        }
        return marked;
    }

    private static StudentHour withClash(StudentHour hour, List<StudentHour> week) {
        for (StudentHour other : week) {
            if (other.sessionId().equals(hour.sessionId()) || other.struckThrough()
                    || !other.localDate().equals(hour.localDate())
                    || !overlap(hour, other)) {
                continue;
            }
            return new StudentHour(hour.sessionId(), hour.courseCode(), hour.courseTitle(),
                    hour.localDate(), hour.localStartTime(), hour.localEndTime(), hour.zoneId(),
                    hour.roomCode(), hour.said(), hour.reason(), hour.struckThrough(),
                    hour.movedTo(), hour.madeUpFor(), hour.noticeId(),
                    new Clash(other.courseCode(), "Clashes with " + other.courseCode()));
        }
        return hour;
    }

    private static boolean overlap(StudentHour hour, StudentHour other) {
        return other.localStartTime().isBefore(hour.localEndTime())
                && other.localEndTime().isAfter(hour.localStartTime());
    }
}
