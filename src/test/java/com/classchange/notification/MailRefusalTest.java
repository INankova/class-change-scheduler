package com.classchange.notification;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeType;
import com.classchange.identity.GroupMembership;
import com.classchange.identity.Instructor;
import com.classchange.identity.InstructorRepository;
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
import jakarta.mail.Address;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@Import(MailRefusalTest.RefusingTransport.class)
class MailRefusalTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Duration PAST_THE_WINDOW = Duration.ofMinutes(6);

    @TestConfiguration(proxyBeanMethods = false)
    static class RefusingTransport {

        static final List<String> accepted = new ArrayList<>();
        static String rejectForGood;
        static boolean hostIsDown;

        @Bean
        @Primary
        JavaMailSender refusingMailSender() {
            JavaMailSenderImpl real = new JavaMailSenderImpl();
            return new JavaMailSenderImpl() {
                @Override
                public MimeMessage createMimeMessage() {
                    return real.createMimeMessage();
                }

                @Override
                public void send(MimeMessage message) {
                    if (hostIsDown) {
                        throw new MailSendException("the SMTP host is unreachable");
                    }
                    String to = onlyRecipientOf(message);
                    if (to.equalsIgnoreCase(rejectForGood)) {
                        throw new MailSendException("delivery refused", rejection(to));
                    }
                    accepted.add(to);
                }
            };
        }

        private static String onlyRecipientOf(MimeMessage message) {
            try {
                Address[] to = message.getAllRecipients();
                if (to == null || to.length != 1) {
                    throw new IllegalStateException(
                            "a notice must go to exactly one address, not " + Arrays.toString(to));
                }
                return to[0].toString();
            } catch (jakarta.mail.MessagingException e) {
                throw new IllegalStateException("the message has no readable recipient", e);
            }
        }

        private static SendFailedException rejection(String address) {
            InternetAddress gone = new InternetAddress();
            gone.setAddress(address);
            return new SendFailedException("550 no such user", new RuntimeException(),
                    new Address[0], new Address[0], new Address[] { gone });
        }
    }

    @Autowired
    private EmailOutbox outbox;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private MeterRegistry meters;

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

    @Autowired
    private InstructorRepository instructors;

    private UUID instructor;
    private UUID series;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        RefusingTransport.accepted.clear();
        RefusingTransport.rejectForGood = null;
        RefusingTransport.hostIsDown = false;
        jdbc.execute("""
                TRUNCATE suppressed_address,
                         notification_delivery, notification, announcement_journal, change_announcement, class_session,
                         class_series_group, class_series_feature, class_series, course,
                         room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group,
                         instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void anAddressTheServerRejectsForGoodStopsWhileAHostThatIsDownDoesNot() {
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RefusingTransport.hostIsDown = true;

        outbox.dispatchWhatIsDue();

        assertThat(statusCounts("PENDING")).isEqualTo(3);
        assertThat(statusCounts("BOUNCED")).isZero();

        RefusingTransport.hostIsDown = false;
        RefusingTransport.rejectForGood = "s1@example.edu";
        testClock.advance(Duration.ofMinutes(1));
        outbox.dispatchWhatIsDue();

        assertThat(statusCounts("BOUNCED")).isEqualTo(1);
        assertThat(statusCounts("SENT")).isEqualTo(2);
        assertThat(outbox.dueNow()).isEmpty();
    }

    @Test
    void anAddressRefusedForGoodIsSkippedWhenTheNextAnnouncementGoesOut() {
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RefusingTransport.rejectForGood = "s1@example.edu";
        outbox.dispatchWhatIsDue();

        announceAnother();

        assertThat(suppressedFor("s1@example.edu")).isEqualTo(1);
        assertThat(suppressedFor("s2@example.edu")).isZero();
        assertThat(pendingFor("s2@example.edu")).isEqualTo(1);
    }

    @Test
    void theNoticeItselfStillReachesSomebodyWhoseAddressIsDead() {
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RefusingTransport.rejectForGood = "s1@example.edu";
        outbox.dispatchWhatIsDue();

        announceAnother();

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery d
                JOIN notification n ON n.id = d.notification_id
                JOIN student s ON s.id = n.recipient_student_id
                WHERE s.email = 's1@example.edu' AND d.channel = 'IN_APP' AND d.status = 'SENT'
                """, Integer.class)).isEqualTo(2);
    }

    @Test
    void aSecondRefusalFromTheSameAddressDoesNotTripOverTheFirst() {
        announce();
        testClock.advance(Duration.ofMinutes(4));
        announceAnother();
        RefusingTransport.rejectForGood = "s1@example.edu";

        testClock.advance(Duration.ofMinutes(2));
        outbox.dispatchWhatIsDue();
        Instant firstRefusal = since("s1@example.edu");

        testClock.advance(Duration.ofMinutes(4));
        outbox.dispatchWhatIsDue();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM suppressed_address", Integer.class))
                .isEqualTo(1);
        assertThat(since("s1@example.edu")).isEqualTo(firstRefusal);
        assertThat(statusCounts("BOUNCED")).isEqualTo(2);
    }

    private Instant since(String address) {
        return jdbc.queryForObject("SELECT since FROM suppressed_address WHERE address = ?",
                Instant.class, address);
    }

    @Test
    void aSuppressedEmailIsNeverDue() {
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RefusingTransport.rejectForGood = "s1@example.edu";
        outbox.dispatchWhatIsDue();

        announceAnother();
        testClock.advance(PAST_THE_WINDOW);

        assertThat(RefusingTransport.accepted).doesNotContain("s1@example.edu");
        assertThat(outbox.dueNow()).hasSize(2);
    }

    @Test
    void whatBecameOfEachEmailedNoticeIsCounted() {
        double sentBefore = counted("sent");
        double bouncedBefore = counted("bounced");
        double failedBefore = counted("failed");
        announce();
        testClock.advance(PAST_THE_WINDOW);
        RefusingTransport.hostIsDown = true;

        outbox.dispatchWhatIsDue();

        assertThat(counted("failed")).isEqualTo(failedBefore + 3);
        assertThat(counted("sent")).isEqualTo(sentBefore);

        RefusingTransport.hostIsDown = false;
        RefusingTransport.rejectForGood = "s1@example.edu";
        testClock.advance(Duration.ofMinutes(1));

        outbox.dispatchWhatIsDue();

        assertThat(counted("bounced")).isEqualTo(bouncedBefore + 1);
        assertThat(counted("sent")).isEqualTo(sentBefore + 2);
        assertThat(gauge("email.bounce_rate"))
                .isEqualTo(counted("bounced") / everyAttempt(), within(1e-9));
        assertThat(gauge("email.failure_rate"))
                .isEqualTo((counted("bounced") + counted("failed") + counted("given-up"))
                        / everyAttempt(), within(1e-9));
    }

    private double counted(String outcome) {
        Search found = meters.find("email.delivery").tag("outcome", outcome);
        return found.counter() == null ? 0 : found.counter().count();
    }

    private double everyAttempt() {
        return counted("sent") + counted("bounced") + counted("failed") + counted("given-up");
    }

    private double gauge(String name) {
        return meters.get(name).gauge().value();
    }

    private int suppressedFor(String email) {
        return countFor(email, "SUPPRESSED");
    }

    private int pendingFor(String email) {
        return countFor(email, "PENDING");
    }

    private int countFor(String email, String status) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery d
                JOIN notification n ON n.id = d.notification_id
                JOIN student s ON s.id = n.recipient_student_id
                WHERE s.email = ? AND d.channel = 'EMAIL' AND d.status = ?
                """, Integer.class, email, status);
    }

    private int statusCounts(String status) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND status = ?
                """, Integer.class, status);
    }

    private void announce() {
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, aSessionWith(2),
                instructor, "Illness", "Sorry about this", false, false));
    }

    private void announceAnother() {
        ZonedDateTime start = WELL_AHEAD.plus(Duration.ofDays(7)).atZone(SOFIA);
        UUID next = sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, next, instructor,
                "Illness", "Sorry about this", false, false));
    }

    private UUID aSessionWith(int studentCount) {
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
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
        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
