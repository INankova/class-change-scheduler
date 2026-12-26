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

@Import(EmailOutboxTest.RecordingTransport.class)
class EmailOutboxTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Duration PAST_THE_GRACE = Duration.ofSeconds(11);
    private static final Duration PAST_THE_WINDOW = Duration.ofMinutes(6);
    private static final List<Duration> SCHEDULE = List.of(Duration.ofMinutes(1),
            Duration.ofMinutes(5), Duration.ofMinutes(25), Duration.ofHours(2),
            Duration.ofHours(6));

    @TestConfiguration(proxyBeanMethods = false)
    static class RecordingTransport {

        static final List<UUID> sent = new ArrayList<>();
        static final List<List<UUID>> batches = new ArrayList<>();
        static boolean refuse;
        static int refuseCall = -1;
        static int refuseForeverCall = -1;
        static int calls;

        @Bean
        @Primary
        EmailSender recordingEmailSender() {
            return (notificationIds, asReminder) -> {
                int call = calls++;
                if (call == refuseForeverCall) {
                    throw new EmailRefusedForeverException("s1@example.edu", "550 no such user");
                }
                if (refuse || call == refuseCall) {
                    throw new IllegalStateException("the transport is down");
                }
                batches.add(List.copyOf(notificationIds));
                sent.addAll(notificationIds);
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
    private UUID series;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        RecordingTransport.sent.clear();
        RecordingTransport.batches.clear();
        RecordingTransport.refuseCall = -1;
        RecordingTransport.refuseForeverCall = -1;
        RecordingTransport.calls = 0;
        RecordingTransport.refuse = false;
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification, announcement_journal, change_announcement, class_session,
                         class_series_group, class_series_feature, class_series, course,
                         room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group,
                         instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void twoChangesToTheSameStudentBecomeOneEmailRatherThanTwo() {
        announce();
        announceAnother();

        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        assertThat(RecordingTransport.sent).hasSize(6);
        assertThat(RecordingTransport.batches).hasSize(3)
                .allSatisfy(batch -> assertThat(batch).hasSize(2));
    }

    @Test
    void noEmailEverCarriesTwoPeoplesNotices() {
        announce();
        announceAnother();

        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        assertThat(RecordingTransport.batches).isNotEmpty().allSatisfy(batch ->
                assertThat(recipientsOf(batch)).hasSize(1));
    }

    @Test
    void aTransportThatRefusesOneRecipientStillServesTheOthers() {
        announce();
        announceAnother();
        testClock.advance(PAST_THE_WINDOW);

        RecordingTransport.refuseCall = 0;
        outbox.dispatchWhatIsDue();

        assertThat(sentEmails()).isEqualTo(4);
        assertThat(pendingEmails()).isEqualTo(2);
    }

    @Test
    void theGraceIsNoLongerWhatHoldsTheEmailBackTheCoalescingWindowIs() {
        announce();

        assertThat(outbox.dueNow()).isEmpty();

        outbox.dispatchWhatIsDue();

        assertThat(RecordingTransport.sent).isEmpty();
        assertThat(pendingEmails()).isEqualTo(3);

        testClock.advance(PAST_THE_GRACE);

        assertThat(outbox.dueNow()).isEmpty();

        testClock.advance(PAST_THE_WINDOW);

        assertThat(outbox.dueNow()).hasSize(3);
    }

    @Test
    void onceTheWindowHasClosedEveryWaitingEmailGoesOutExactlyOnce() {
        announce();
        testClock.advance(PAST_THE_WINDOW);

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
        testClock.advance(PAST_THE_WINDOW);
        RecordingTransport.refuse = true;

        outbox.dispatchWhatIsDue();

        assertThat(pendingEmails()).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND attempts = 1 AND last_attempt_at IS NOT NULL
                """, Integer.class)).isEqualTo(3);
    }

    @Test
    void aRefusedEmailComesBackForAnotherAttemptButNotAtOnce() {
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RecordingTransport.refuse = true;
        outbox.dispatchWhatIsDue();

        assertThat(outbox.dueNow()).isEmpty();

        testClock.advance(Duration.ofSeconds(59));

        assertThat(outbox.dueNow()).isEmpty();

        testClock.advance(Duration.ofSeconds(1));

        assertThat(outbox.dueNow()).hasSize(3);
    }

    @Test
    void anEmailThatKeepsBeingRefusedIsGivenUpOnInTheEndRatherThanForever() {
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RecordingTransport.refuse = true;

        for (Duration wait : SCHEDULE) {
            outbox.dispatchWhatIsDue();

            assertThat(pendingEmails()).isEqualTo(3);
            testClock.advance(wait);
        }
        outbox.dispatchWhatIsDue();

        assertThat(countOf("status = 'FAILED' AND attempts = 6")).isEqualTo(3);
        assertThat(pendingEmails()).isZero();
        assertThat(outbox.dueNow()).isEmpty();
    }

    @Test
    void anAddressThatWillNeverWorkIsNotTriedAgainWhileOneThatMightIs() {
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RecordingTransport.refuseForeverCall = 0;
        RecordingTransport.refuseCall = 1;

        outbox.dispatchWhatIsDue();

        assertThat(countOf("status = 'BOUNCED' AND attempts = 1 AND next_attempt_at IS NULL"))
                .isEqualTo(1);
        assertThat(countOf("status = 'PENDING' AND attempts = 1 AND next_attempt_at IS NOT NULL"))
                .isEqualTo(1);
        assertThat(sentEmails()).isEqualTo(1);

        testClock.advance(Duration.ofMinutes(1));

        assertThat(outbox.dueNow()).hasSize(1);
    }

    @Test
    void aFailureSaysWhyAndNotMerelyThatItFailed() {
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RecordingTransport.refuse = true;

        outbox.dispatchWhatIsDue();

        assertThat(jdbc.queryForList("""
                SELECT failure_reason FROM notification_delivery WHERE channel = 'EMAIL'
                """, String.class))
                .hasSize(3)
                .allSatisfy(reason -> assertThat(reason).contains("the transport is down"));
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

        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        assertThat(RecordingTransport.sent).hasSize(2).doesNotContain(spared);
        assertThat(sentEmails()).isEqualTo(2);
    }

    @Test
    void dispatchLeavesTheInAppRecordAlone() {
        announce();
        testClock.advance(PAST_THE_WINDOW);

        outbox.dispatchWhatIsDue();

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'IN_APP' AND status = 'SENT' AND attempts = 1
                """, Integer.class)).isEqualTo(3);
        assertThat(notices.count()).isEqualTo(3);
        assertThat(sentEmails()).isEqualTo(3);
    }

    private Set<UUID> recipientsOf(List<UUID> notificationIds) {
        return notices.findAllById(notificationIds).stream()
                .map(Notification::recipient)
                .collect(java.util.stream.Collectors.toSet());
    }

    private int countOf(String where) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification_delivery WHERE channel = 'EMAIL' AND " + where,
                Integer.class);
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

    private UUID aMeetingOfTheSeries(Instant at) {
        ZonedDateTime start = at.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    private ChangeAnnouncement announceAnother() {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aMeetingOfTheSeries(WELL_AHEAD.plus(Duration.ofDays(7))), instructor,
                "Illness", "Sorry about this", false, false));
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

        series = seriesId;
        return aMeetingOfTheSeries(WELL_AHEAD);
    }
}
