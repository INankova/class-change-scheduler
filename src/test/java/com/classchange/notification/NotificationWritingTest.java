package com.classchange.notification;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.AnnounceChange;
import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.ChangeType;
import com.classchange.announcement.events.ChangeAnnounced;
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
import com.classchange.support.TestClockConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.event.EventListener;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@Import(NotificationWritingTest.Saboteur.class)
class NotificationWritingTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class Saboteur {

        static boolean armed;

        @EventListener
        void refuseToWriteTheNotice(ChangeAnnounced announced) {
            if (armed) {
                throw new IllegalStateException("the notice could not be written");
            }
        }
    }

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
    private UUID courseId;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        Saboteur.armed = false;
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
    void everyAffectedStudentIsWrittenToAndTheInstructorGetsAReceipt() {
        UUID session = aSessionWith(3);

        ChangeAnnouncement announcement = announcements.announce(cancellation(session, false));

        List<Notification> written = notices.findByAnnouncementIdOrderByCreatedAt(announcement.getId());
        assertThat(written).hasSize(4);
        assertThat(written).filteredOn(n -> n.getRecipientStudentId() != null).hasSize(3);
        assertThat(written).filteredOn(n -> n.getRecipientInstructorId() != null)
                .singleElement()
                .extracting(Notification::getRecipientInstructorId)
                .isEqualTo(instructor);
        assertThat(written).allSatisfy(n -> {
            assertThat(n.getKind()).isEqualTo(NotificationKind.CANCELLATION);
            assertThat(n.getCreatedAt()).isEqualTo(TestClockConfig.START);
            assertThat(n.getReadAt()).isNull();
        });
    }

    @Test
    void aNoticeKeepsSayingWhatItSaidEvenAfterTheCourseIsRenamed() {
        UUID session = aSessionWith(1);
        ChangeAnnouncement announcement = announcements.announce(cancellation(session, false));

        jdbc.update("UPDATE course SET title = ? WHERE id = ?", "Advanced Databases", courseId);

        assertThat(notices.findByAnnouncementIdOrderByCreatedAt(announcement.getId()))
                .allSatisfy(n -> assertThat(n.getPayload())
                        .contains("Databases")
                        .doesNotContain("Advanced Databases")
                        .contains("2026-04-14")
                        .contains("Illness"));
    }

    @Test
    void eachNoticeArrivesInAppAndWaitsToBeEmailed() {
        UUID session = aSessionWith(1);
        ChangeAnnouncement announcement = announcements.announce(cancellation(session, false));

        Notification notice = notices.findByAnnouncementIdOrderByCreatedAt(announcement.getId())
                .getFirst();

        assertThat(deliveries.findByNotificationIdOrderByChannel(notice.getId()))
                .extracting(NotificationDelivery::getChannel, NotificationDelivery::getStatus)
                .containsExactlyInAnyOrder(tuple(DeliveryChannel.IN_APP, DeliveryStatus.SENT),
                        tuple(DeliveryChannel.EMAIL, DeliveryStatus.PENDING));
    }

    @Test
    void aHeldAnnouncementWritesNothingUntilItIsDecided() {
        UUID session = aSessionWith(3);

        ChangeAnnouncement announcement = announcements.announce(cancellation(session, true));

        assertThat(notices.findByAnnouncementIdOrderByCreatedAt(announcement.getId())).isEmpty();
        assertThat(notices.count()).isZero();
    }

    @Test
    void aSecondNoticeForTheSameRecipientIsImpossibleRatherThanUnlikely() {
        UUID session = aSessionWith(1);
        ChangeAnnouncement announcement = announcements.announce(cancellation(session, false));
        Notification existing = notices.findByAnnouncementIdOrderByCreatedAt(announcement.getId())
                .stream()
                .filter(n -> n.getRecipientStudentId() != null)
                .findFirst()
                .orElseThrow();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO notification (id, announcement_id, recipient_student_id, kind,
                                          payload, created_at)
                VALUES (?, ?, ?, 'CANCELLATION', '{}', now())
                """, UUID.randomUUID(), announcement.getId(), existing.getRecipientStudentId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aListenerThatFailsTakesTheAnnouncementDownWithIt() {
        UUID session = aSessionWith(2);
        Saboteur.armed = true;

        assertThatThrownBy(() -> announcements.announce(cancellation(session, false)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("could not be written");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM change_announcement", Integer.class))
                .isZero();
        assertThat(notices.count()).isZero();
    }

    private AnnounceChange cancellation(UUID sessionId, boolean requestMakeup) {
        return AnnounceChange.of(ChangeType.CANCELLATION, sessionId, instructor, "Illness",
                "Sorry about this", requestMakeup, false);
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
        courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
