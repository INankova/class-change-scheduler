package com.classchange.announcement;

import java.lang.reflect.Method;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.events.ChangeAnnounced;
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
import com.classchange.support.TestClockConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@TestPropertySource(properties = { "classchange.announcement.announcements-an-hour=3",
        "classchange.announcement.notifications-an-hour=10" })
class JournalTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final String THE_REASON_THAT_BREAKS = "Boom";

    @TestConfiguration(proxyBeanMethods = false)
    static class SomethingAfterwardsFails {

        @Bean
        ThrowsOnOneReason throwsOnOneReason() {
            return new ThrowsOnOneReason();
        }
    }

    static class ThrowsOnOneReason {

        @EventListener
        void on(ChangeAnnounced announced) {
            if (THE_REASON_THAT_BREAKS.equals(announced.reason())) {
                throw new IllegalStateException("whatever happens after the journal is written");
            }
        }
    }

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private Journal journal;

    @Autowired
    private ChangeAnnouncementRepository stored;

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
    private UUID termId;
    private UUID roomId;
    private int nth;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE announcement_journal, change_announcement, class_session,
                         class_series_group, class_series_feature, class_series, course,
                         suppressed_address, notification_delivery, notification,
                         room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group,
                         instructor
                RESTART IDENTITY CASCADE
                """);
        instructor = null;
        termId = null;
        nth = 0;
    }

    @Test
    void everyAnnouncementLeavesARecordOfWhoItReached() {
        UUID session = aSessionWith(2);

        ChangeAnnouncement made = announcements.announce(cancellationOf(session));

        assertThat(journal.of(made.getId())).singleElement().satisfies(entry -> {
            assertThat(entry.getActorInstructorId()).isEqualTo(instructor);
            assertThat(entry.getSessionId()).isEqualTo(session);
            assertThat(entry.getChangeType()).isEqualTo(ChangeType.CANCELLATION);
            assertThat(entry.getRecordedAt()).isEqualTo(TestClockConfig.START);
            assertThat(entry.getStudentCount()).isEqualTo(2);
            assertThat(entry.getGroupCount()).isEqualTo(1);
            assertThat(entry.getNotificationCount()).isEqualTo(3);
            assertThat(entry.whoItReached())
                    .containsExactlyInAnyOrderElementsOf(theStudentsOf(session));
        });
    }

    @Test
    void anAnnouncementThatIsRefusedLeavesNoRecord() {
        UUID nobodysSession = aSessionWith(0);

        assertThatThrownBy(() -> announcements.announce(cancellationOf(nobodysSession)))
                .isInstanceOf(NoRecipientsException.class);

        assertThat(howManyRecords()).isZero();
    }

    @Test
    void aChangeHeldForAMakeupIsRecordedWithWhatItWillSend() {
        UUID session = aSessionWith(2);

        ChangeAnnouncement made = announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                session, instructor, "Illness", null, true, false));

        assertThat(made.getStatus()).isEqualTo(AnnouncementStatus.AWAITING_MAKEUP);
        assertThat(journal.of(made.getId())).singleElement()
                .satisfies(entry -> assertThat(entry.getNotificationCount()).isEqualTo(3));
    }

    @Test
    void theRecordGoesDownWithTheAnnouncementOrNotAtAll() {
        UUID session = aSessionWith(2);

        assertThatThrownBy(() -> announcements.announce(AnnounceChange.of(
                ChangeType.CANCELLATION, session, instructor, THE_REASON_THAT_BREAKS, null,
                false, false)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(howManyRecords()).isZero();
        assertThat(stored.count()).isZero();
    }

    @Test
    void theJournalRefusesToBeChangedOrErased() {
        announcements.announce(cancellationOf(aSessionWith(2)));

        assertThatThrownBy(() -> jdbc.update("UPDATE announcement_journal SET student_count = 0"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM announcement_journal"))
                .hasMessageContaining("append-only");

        assertThat(howManyRecords()).isOne();
    }

    @Test
    void theRepositoryOffersNoWayToChangeOrEraseARecord() {
        List<String> offered = Arrays.stream(JournalRepository.class.getMethods())
                .map(Method::getName)
                .toList();

        assertThat(offered).containsExactlyInAnyOrder("save",
                "findByActorInstructorIdAndRecordedAtAfterOrderByRecordedAt",
                "findByAnnouncementIdOrderByRecordedAt");
    }

    @Test
    void oneAnnouncementTooManyInAnHourIsRefusedUntilTheOldestFallsOut() {
        for (int each = 0; each < 3; each++) {
            announcements.announce(cancellationOf(aSessionWith(1)));
            testClock.advance(Duration.ofMinutes(10));
        }
        UUID oneTooMany = aSessionWith(1);

        assertThatThrownBy(() -> announcements.announce(cancellationOf(oneTooMany)))
                .isInstanceOfSatisfying(TooMuchAtOnceException.class, refusal -> {
                    assertThat(refusal.getPlainly())
                            .isEqualTo("You have announced 3 changes in the last hour, "
                                    + "which is as many as this hour allows.");
                    assertThat(refusal.getRoomAgainAt())
                            .isEqualTo(TestClockConfig.START.plus(Duration.ofHours(1)));
                });

        testClock.moveTo(TestClockConfig.START.plus(Duration.ofMinutes(61)));

        announcements.announce(cancellationOf(oneTooMany));
        assertThat(howManyRecords()).isEqualTo(4);
    }

    @Test
    void theNotificationCeilingStopsItEvenWithAnnouncementsToSpare() {
        announcements.announce(cancellationOf(aSessionWith(4)));
        announcements.announce(cancellationOf(aSessionWith(3)));
        UUID oneTooMany = aSessionWith(1);

        assertThatThrownBy(() -> announcements.announce(cancellationOf(oneTooMany)))
                .isInstanceOfSatisfying(TooMuchAtOnceException.class, refusal -> {
                    assertThat(refusal.getPlainly()).isEqualTo("This would send 2 notifications "
                            + "and you have 1 left this hour.");
                    assertThat(refusal.getRoomAgainAt()).isNotNull();
                });

        assertThat(howManyRecords()).isEqualTo(2);
    }

    @Test
    void anAnnouncementTooBigForAnyHourSaysSoInsteadOfNamingOne() {
        UUID wholeCohort = aSessionWith(12);

        assertThatThrownBy(() -> announcements.announce(cancellationOf(wholeCohort)))
                .isInstanceOfSatisfying(TooMuchAtOnceException.class, refusal -> {
                    assertThat(refusal.getPlainly()).isEqualTo("This would send 13 notifications, "
                            + "and no announcement may send more than 10 in an hour. Split it, "
                            + "or ask an administrator.");
                    assertThat(refusal.getRoomAgainAt()).isNull();
                });
    }

    @Test
    void theCeilingIsPerInstructorAndNotPerInstitution() {
        for (int each = 0; each < 3; each++) {
            announcements.announce(cancellationOf(aSessionWith(1)));
            testClock.advance(Duration.ofMinutes(5));
        }
        UUID mine = aSessionWith(1);
        assertThatThrownBy(() -> announcements.announce(cancellationOf(mine)))
                .isInstanceOf(TooMuchAtOnceException.class);

        instructor = null;
        UUID somebodyElses = aSessionWith(1);

        announcements.announce(cancellationOf(somebodyElses));

        assertThat(howManyRecords()).isEqualTo(4);
        assertThat(journal.roomLeftFor(instructor))
                .isEqualTo(new Journal.Room(2, 8));
    }

    private int howManyRecords() {
        Integer found = jdbc.queryForObject("SELECT count(*) FROM announcement_journal",
                Integer.class);
        return found == null ? 0 : found;
    }

    private List<UUID> theStudentsOf(UUID sessionId) {
        return jdbc.queryForList("""
                SELECT m.student_id FROM group_membership m
                JOIN class_series_group g ON g.group_id = m.group_id
                JOIN class_session s ON s.series_id = g.series_id
                WHERE s.id = ?
                """, UUID.class, sessionId);
    }

    private AnnounceChange cancellationOf(UUID sessionId) {
        return AnnounceChange.of(ChangeType.CANCELLATION, sessionId, instructor, "Illness", null,
                false, false);
    }

    private UUID aSessionWith(int studentCount) {
        nth++;
        if (instructor == null) {
            instructor = instructors.saveAndFlush(
                    new Instructor("teacher" + UUID.randomUUID() + "@example.edu", 6)).getId();
        }
        if (termId == null) {
            termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                    LocalDate.of(2026, 6, 5))).getId();
            UUID building = buildings.saveAndFlush(new Building("NORTH")).getId();
            roomId = rooms.saveAndFlush(new Room("N-101", building, 40, Set.of())).getId();
        }

        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-" + nth, termId, 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(
                    new Student("s" + nth + "-" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        Course course = courses.saveAndFlush(new Course("DB" + nth, "Databases"));
        UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();
        ZonedDateTime start = WELL_AHEAD.plus(Duration.ofHours(2L * nth)).atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
