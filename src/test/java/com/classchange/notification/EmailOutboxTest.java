package com.classchange.notification;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.ChangeType;
import com.classchange.identity.GroupMembership;
import com.classchange.identity.GroupMembershipRepository;
import com.classchange.identity.Student;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.identity.StudentRepository;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(EmailOutboxTest.RecordingTransport.class)
class EmailOutboxTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Duration PAST_THE_GRACE = Duration.ofSeconds(11);

    @TestConfiguration(proxyBeanMethods = false)
    static class RecordingTransport {

        static final List<UUID> sent = new ArrayList<>();
        static boolean refuse;

        @Bean
        @Primary
        EmailSender recordingEmailSender() {
            return notificationId -> {
                if (refuse) {
                    throw new IllegalStateException("the transport is down");
                }
                sent.add(notificationId);
            };
        }
    }

    @Autowired
    private EmailOutbox outbox;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private NotificationRepository notices;

    @Autowired
    private NotificationDeliveryRepository deliveries;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TermRepository terms;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private ClassSeriesRepository allSeries;

    @Autowired
    private ClassSessionRepository sessions;

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private StudentRepository students;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private final UUID instructor = UUID.randomUUID();

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        RecordingTransport.sent.clear();
        RecordingTransport.refuse = false;
        jdbc.execute("""
                TRUNCATE notification_delivery, notification, change_announcement, class_session,
                         class_series_group, class_series_feature, class_series, course,
                         room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group,
                         instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void nothingIsDueWhileTheInstructorCanStillTakeItBack() {
        announce();

        assertThat(outbox.dueNow()).isEmpty();

        outbox.dispatchWhatIsDue();

        assertThat(RecordingTransport.sent).isEmpty();
        assertThat(pendingEmails()).isEqualTo(3);

        testClock.advance(PAST_THE_GRACE);

        assertThat(outbox.dueNow()).hasSize(3);
    }

    @Test
    void onceTheGraceHasPassedEveryWaitingEmailGoesOutExactlyOnce() {
        announce();
        testClock.advance(PAST_THE_GRACE);

        assertThat(outbox.dueNow()).hasSize(3);
        outbox.dispatchWhatIsDue();

        assertThat(RecordingTransport.sent).hasSize(3).doesNotHaveDuplicates();
        assertThat(sentEmails()).isEqualTo(3);

        outbox.dispatchWhatIsDue();

        assertThat(RecordingTransport.sent).hasSize(3);
    }

    @Test
    void aTransportThatFailsKeepsTheEmailWaitingAndRecordsTheAttempt() {
        announce();
        testClock.advance(PAST_THE_GRACE);
        RecordingTransport.refuse = true;

        outbox.dispatchWhatIsDue();

        assertThat(pendingEmails()).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND attempts = 1 AND last_attempt_at IS NOT NULL
                """, Integer.class)).isEqualTo(3);
        assertThat(outbox.dueNow()).hasSize(3);
    }

    @Test
    void aSuppressedDeliveryIsSkippedWhileTheRestGoOut() {
        announce();
        UUID spared = jdbc.queryForObject("""
                SELECT notification_id FROM notification_delivery
                WHERE channel = 'EMAIL' ORDER BY notification_id LIMIT 1
                """, UUID.class);
        jdbc.update("""
                UPDATE notification_delivery SET status = 'SUPPRESSED'
                WHERE channel = 'EMAIL' AND notification_id = ?
                """, spared);

        testClock.advance(PAST_THE_GRACE);
        outbox.dispatchWhatIsDue();

        assertThat(RecordingTransport.sent).hasSize(2).doesNotContain(spared);
        assertThat(sentEmails()).isEqualTo(2);
    }

    @Test
    void dispatchLeavesTheInAppRecordAlone() {
        announce();
        testClock.advance(PAST_THE_GRACE);

        outbox.dispatchWhatIsDue();

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'IN_APP' AND status = 'SENT' AND attempts = 1
                """, Integer.class)).isEqualTo(3);
        assertThat(notices.count()).isEqualTo(3);
        assertThat(sentEmails()).isEqualTo(3);
    }

    @Test
    void theShippedSenderRefusesRatherThanPretending() {
        assertThatThrownBy(() -> new UnconfiguredEmailSender().send(UUID.randomUUID()))
                .isInstanceOf(MailTransportNotConfiguredException.class)
                .hasMessageContaining("no mail transport is configured");
    }

    private int pendingEmails() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND status = 'PENDING'
                """, Integer.class);
    }

    private int sentEmails() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND status = 'SENT'
                """, Integer.class);
    }

    private ChangeAnnouncement announce() {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, aSessionWith(2),
                instructor, "Illness", "Sorry about this", false, false));
    }

    private UUID aSessionWith(int studentCount) {
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        UUID roomId = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
