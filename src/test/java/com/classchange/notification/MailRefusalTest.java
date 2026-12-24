package com.classchange.notification;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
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
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;

@Import(MailRefusalTest.RefusingTransport.class)
class MailRefusalTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Duration PAST_THE_WINDOW = Duration.ofMinutes(6);

    @TestConfiguration(proxyBeanMethods = false)
    static class RefusingTransport {

        static boolean rejectForGood;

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
                    throw rejectForGood
                            ? new MailSendException("delivery refused", rejection())
                            : new MailSendException("the SMTP host is unreachable");
                }
            };
        }

        private static SendFailedException rejection() {
            InternetAddress gone = new InternetAddress();
            gone.setAddress("s1@example.edu");
            return new SendFailedException("550 no such user", new RuntimeException(),
                    new Address[0], new Address[0], new Address[] { gone });
        }
    }

    @Autowired
    private EmailOutbox outbox;

    @Autowired
    private AnnouncementService announcements;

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

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        RefusingTransport.rejectForGood = false;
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
    void anAddressTheServerRejectsForGoodStopsWhileAHostThatIsDownDoesNot() {
        announce();
        testClock.advance(PAST_THE_WINDOW);

        outbox.dispatchWhatIsDue();

        assertThat(statusCounts("PENDING")).isEqualTo(2);
        assertThat(statusCounts("BOUNCED")).isZero();

        RefusingTransport.rejectForGood = true;
        testClock.advance(Duration.ofMinutes(1));
        outbox.dispatchWhatIsDue();

        assertThat(statusCounts("BOUNCED")).isEqualTo(2);
        assertThat(outbox.dueNow()).isEmpty();
    }

    private int statusCounts(String status) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND status = ?
                """, Integer.class, status);
    }

    private void announce() {
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, aSessionWith(1),
                instructor, "Illness", "Sorry about this", false, false));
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

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
