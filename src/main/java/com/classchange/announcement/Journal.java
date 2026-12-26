package com.classchange.announcement;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.ToIntFunction;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Journal {

    private static final Duration AN_HOUR = Duration.ofHours(1);

    private final JournalRepository entries;
    private final Clock clock;
    private final int announcementsAnHour;
    private final int notificationsAnHour;

    Journal(JournalRepository entries, Clock clock,
            @Value("${classchange.announcement.announcements-an-hour}") int announcementsAnHour,
            @Value("${classchange.announcement.notifications-an-hour}") int notificationsAnHour) {
        this.entries = entries;
        this.clock = clock;
        this.announcementsAnHour = announcementsAnHour;
        this.notificationsAnHour = notificationsAnHour;
    }

    void checkThereIsRoomFor(UUID instructorId, int notifications, Instant now) {
        if (notifications > notificationsAnHour) {
            throw TooMuchAtOnceException.inOneGo(notifications, notificationsAnHour);
        }
        List<JournalEntry> lastHour = withinTheHourBefore(instructorId, now);

        if (lastHour.size() >= announcementsAnHour) {
            throw TooMuchAtOnceException.tooManyAnnouncements(lastHour.size(), announcementsAnHour,
                    whenEnoughHasFallenOut(lastHour, entry -> 1,
                            lastHour.size() - announcementsAnHour + 1));
        }

        int alreadySent = lastHour.stream().mapToInt(JournalEntry::getNotificationCount).sum();
        if (alreadySent + notifications > notificationsAnHour) {
            throw TooMuchAtOnceException.tooManyNotifications(notifications, alreadySent,
                    notificationsAnHour,
                    whenEnoughHasFallenOut(lastHour, JournalEntry::getNotificationCount,
                            alreadySent + notifications - notificationsAnHour));
        }
    }

    JournalEntry record(ChangeAnnouncement announcement, List<UUID> studentIds, int groupCount,
                        int notifications, Instant now) {
        return entries.save(new JournalEntry(announcement, studentIds, groupCount, notifications,
                now));
    }

    @Transactional(readOnly = true)
    public List<JournalEntry> of(UUID announcementId) {
        return entries.findByAnnouncementIdOrderByRecordedAt(announcementId);
    }

    @Transactional(readOnly = true)
    public Room roomLeftFor(UUID instructorId) {
        Instant now = clock.instant();
        List<JournalEntry> lastHour = withinTheHourBefore(instructorId, now);
        int sent = lastHour.stream().mapToInt(JournalEntry::getNotificationCount).sum();
        return new Room(Math.max(0, announcementsAnHour - lastHour.size()),
                Math.max(0, notificationsAnHour - sent));
    }

    public record Room(int announcements, int notifications) {
    }

    private List<JournalEntry> withinTheHourBefore(UUID instructorId, Instant now) {
        return entries.findByActorInstructorIdAndRecordedAtAfterOrderByRecordedAt(instructorId,
                now.minus(AN_HOUR));
    }

    private static Instant whenEnoughHasFallenOut(List<JournalEntry> oldestFirst,
                                                  ToIntFunction<JournalEntry> what,
                                                  int needed) {
        int freed = 0;
        for (JournalEntry entry : oldestFirst) {
            freed += what.applyAsInt(entry);
            if (freed >= needed) {
                return entry.getRecordedAt().plus(AN_HOUR);
            }
        }
        return oldestFirst.getLast().getRecordedAt().plus(AN_HOUR);
    }
}
