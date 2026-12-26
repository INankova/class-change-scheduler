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
import com.classchange.announcement.ChangeType;
import com.classchange.identity.GroupMembership;
import com.classchange.identity.GroupMembershipRepository;
import com.classchange.identity.Instructor;
import com.classchange.identity.InstructorRepository;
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
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class AnnouncementDeliveryTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");

    @Autowired
    private AnnouncementDelivery delivery;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private StudentInbox inbox;

    @Autowired
    private NotificationRepository notices;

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
    private InstructorRepository instructors;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private UUID instructor;
    private final List<UUID> studentIds = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        studentIds.clear();
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification,
                         announcement_journal, change_announcement, class_session,
                         class_series_group, class_series_feature, class_series, course,
                         room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group,
                         instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void theReportCountsTheStudentsToldAndNotTheInstructorsOwnReceipt() {
        UUID announcementId = announce(2);

        assertThat(notices.count()).isEqualTo(3);
        assertThat(delivery.of(announcementId).notified()).isEqualTo(2);
    }

    @Test
    void openingAnItemMovesAStudentFromUnreadToRead() {
        UUID announcementId = announce(2);

        assertThat(delivery.of(announcementId).read()).isZero();
        assertThat(delivery.of(announcementId).unread()).hasSize(2);

        inbox.open(studentIds.getFirst(), noticeFor(studentIds.getFirst()));

        DeliveryReport report = delivery.of(announcementId);
        assertThat(report.read()).isEqualTo(1);
        assertThat(report.unread()).hasSize(1);
    }

    @Test
    void theUnreadListNamesTheStudentsSoTheInstructorKnowsWhoToChase() {
        UUID announcementId = announce(2);
        inbox.open(studentIds.getFirst(), noticeFor(studentIds.getFirst()));

        assertThat(delivery.of(announcementId).unread())
                .extracting(Unread::studentId, Unread::name, Unread::email)
                .containsExactly(tuple(studentIds.get(1), "s2", "s2@example.edu"));
    }

    @Test
    void aFailedEmailIsListedWithTheAddressAndTheReasonItFailed() {
        UUID announcementId = announce(2);
        setEmailStatus(studentIds.getFirst(), "BOUNCED", "550 no such user");
        setEmailStatus(studentIds.get(1), "SUPPRESSED", "bounced too often");

        assertThat(delivery.of(announcementId).failed())
                .extracting(Failed::name, Failed::email, Failed::reason)
                .containsExactly(tuple("s1", "s1@example.edu", "550 no such user"),
                        tuple("s2", "s2@example.edu", "bounced too often"));
    }

    @Test
    void anEmailStillOnItsWayIsNotListedAsAFailure() {
        UUID announcementId = announce(2);
        setEmailStatus(studentIds.getFirst(), "SENT", null);
        setEmailStatus(studentIds.get(1), "SUPPRESSED", null);

        assertThat(delivery.of(announcementId).failed()).isEmpty();
    }

    @Test
    void aFailureWithNoReasonRecordedStillSaysSomething() {
        UUID announcementId = announce(2);
        setEmailStatus(studentIds.getFirst(), "FAILED", null);

        assertThat(delivery.of(announcementId).failed())
                .extracting(Failed::reason)
                .containsExactly("the email could not be delivered");
    }

    @Test
    void acknowledgingIsCountedApartFromReading() {
        UUID announcementId = announce(2);
        inbox.acknowledge(studentIds.getFirst(), noticeFor(studentIds.getFirst()));

        DeliveryReport report = delivery.of(announcementId);
        assertThat(report.acknowledged()).isEqualTo(1);
        assertThat(report.read()).isZero();
    }

    @Test
    void anEmailThatFailedForGoodIsCountedAsAFailure() {
        UUID announcementId = announce(2);
        setEmailStatus(studentIds.getFirst(), "FAILED", "the transport is down");
        setEmailStatus(studentIds.get(1), "BOUNCED", "550 no such user");

        DeliveryReport report = delivery.of(announcementId);
        assertThat(report.emailFailed()).isEqualTo(2);
        assertThat(report.emailNotSent()).isZero();
    }

    @Test
    void anAddressKnownToBeDeadIsCountedApartFromAFailure() {
        UUID announcementId = announce(2);
        setEmailStatus(studentIds.getFirst(), "SUPPRESSED", "550 no such user");

        DeliveryReport report = delivery.of(announcementId);
        assertThat(report.emailNotSent()).isEqualTo(1);
        assertThat(report.emailFailed()).isZero();
    }

    @Test
    void aNoticeSuppressedWithoutAReasonIsNotADeadAddress() {
        UUID announcementId = announce(2);
        setEmailStatus(studentIds.getFirst(), "SUPPRESSED", "550 no such user");
        setEmailStatus(studentIds.get(1), "SUPPRESSED", null);

        DeliveryReport report = delivery.of(announcementId);
        assertThat(report.emailNotSent()).isEqualTo(1);
        assertThat(report.emailFailed()).isZero();
    }

    @Test
    void aWithdrawnNoticeLeavesNobodyToChaseAndCountsNoFailure() {
        UUID announcementId = announce(2);

        assertThat(delivery.of(announcementId).notified()).isEqualTo(2);

        announcements.withdraw(announcementId, instructor);

        DeliveryReport report = delivery.of(announcementId);
        assertThat(report.notified()).isZero();
        assertThat(report.unread()).isEmpty();
        assertThat(report.emailNotSent()).isZero();
        assertThat(report.emailFailed()).isZero();
        assertThat(report.failed()).isEmpty();
    }

    private UUID noticeFor(UUID studentId) {
        return notices.findAll().stream()
                .filter(notice -> studentId.equals(notice.getRecipientStudentId()))
                .findFirst()
                .orElseThrow()
                .getId();
    }

    private void setEmailStatus(UUID studentId, String status, String reason) {
        jdbc.update("""
                UPDATE notification_delivery SET status = ?, failure_reason = ?
                WHERE channel = 'EMAIL' AND notification_id = ?
                """, status, reason, noticeFor(studentId));
    }

    private UUID announce(int studentCount) {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(studentCount), instructor, "Illness", "Sorry about this", false,
                false)).getId();
    }

    private UUID aSessionWith(int studentCount) {
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            studentIds.add(student.getId());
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
