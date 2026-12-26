package com.classchange.announcement;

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
import com.classchange.scheduling.UnknownSessionException;
import com.classchange.support.AbstractIntegrationTest;
import com.classchange.support.TestClockConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnnouncementTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Instant JUST_INSIDE_THE_DAY = Instant.parse("2026-03-03T08:59:00Z");
    private static final Instant EXACTLY_A_DAY_AHEAD = Instant.parse("2026-03-03T09:00:00Z");

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private ChangeAnnouncementRepository stored;

    @Autowired
    private Journal journal;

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
    private UUID termId;
    private UUID roomId;
    private UUID seriesId;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE announcement_journal, change_announcement, class_session, class_series_group,
                         class_series_feature, class_series, course, room_booking, room_feature,
                         room, building_travel, building, academic_calendar, term,
                         group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void anAnnouncementSnapshotsHowManyStudentsItReaches() {
        UUID session = aSessionWith(2, WELL_AHEAD);

        ChangeAnnouncement announcement = announcements.announce(cancellation(session, false, false));

        assertThat(announcement.getAffectedStudentCount()).isEqualTo(2);
        assertThat(announcement.getCreatedAt()).isEqualTo(TestClockConfig.START);
        assertThat(stored.findBySessionIdOrderByCreatedAt(session)).hasSize(1);
    }

    @Test
    void theShippedCeilingIsTheOneTheDesignNames() {
        assertThat(journal.roomLeftFor(UUID.randomUUID()))
                .isEqualTo(new Journal.Room(20, 500));
    }

    @Test
    void anAnnouncementThatWouldReachNobodyIsRefused() {
        UUID session = aSessionWith(0, WELL_AHEAD);

        assertThatThrownBy(() -> announcements.announce(cancellation(session, false, false)))
                .isInstanceOf(NoRecipientsException.class)
                .hasMessageContaining("contact your administrator");

        assertThat(stored.count()).isZero();
    }

    @Test
    void cancellingASessionThatAlreadyHasAMakeupIsRefused() {
        UUID session = aSessionWith(2, WELL_AHEAD);
        aMakeupFor(session, SessionStatus.MAKEUP);

        assertThatThrownBy(() -> announcements.announce(cancellation(session, false, false)))
                .isInstanceOf(MakeupAlreadyScheduledException.class)
                .hasMessageContaining("cancel or move the make-up first");
    }

    @Test
    void cancellingASessionWhoseMakeupWasItselfCancelledIsAllowedAgain() {
        UUID session = aSessionWith(2, WELL_AHEAD);
        aMakeupFor(session, SessionStatus.CANCELLED);

        ChangeAnnouncement announcement = announcements.announce(cancellation(session, false, false));

        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.NOTIFIED);
    }

    @Test
    void anAbsenceIsNotBlockedByAnExistingMakeup() {
        UUID session = aSessionWith(2, WELL_AHEAD);
        aMakeupFor(session, SessionStatus.MAKEUP);

        ChangeAnnouncement announcement = announcements.announce(
                AnnounceChange.of(ChangeType.ABSENCE, session, instructor, "Illness", null, false, false));

        assertThat(announcement.getType()).isEqualTo(ChangeType.ABSENCE);
        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.NOTIFIED);
        assertThat(stored.count()).isEqualTo(1);
    }

    @Test
    void shortNoticeIsRefusedUntilTheInstructorConfirmsIt() {
        UUID session = aSessionWith(2, JUST_INSIDE_THE_DAY);

        assertThatThrownBy(() -> announcements.announce(cancellation(session, false, false)))
                .isInstanceOf(ShortNoticeException.class)
                .hasMessageContaining("short notice");

        ChangeAnnouncement confirmed = announcements.announce(cancellation(session, false, true));

        assertThat(confirmed.getStatus()).isEqualTo(AnnouncementStatus.NOTIFIED);
    }

    @Test
    void aFullDayOfNoticeIsNotShortNotice() {
        UUID session = aSessionWith(2, EXACTLY_A_DAY_AHEAD);

        ChangeAnnouncement announcement = announcements.announce(cancellation(session, false, false));

        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.NOTIFIED);
    }

    @Test
    void aSessionThatHasAlreadyStartedSaysSoRatherThanCountingBackwards() {
        UUID session = aSessionWith(2, Instant.parse("2026-03-02T06:00:00Z"));

        assertThatThrownBy(() -> announcements.announce(cancellation(session, false, false)))
                .isInstanceOf(ShortNoticeException.class)
                .hasMessageContaining("has already started");
    }

    @Test
    void askingForAMakeupHoldsTheNoticeUntilItIsDecided() {
        UUID session = aSessionWith(2, WELL_AHEAD);

        ChangeAnnouncement announcement = announcements.announce(cancellation(session, true, false));

        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.AWAITING_MAKEUP);
        assertThat(announcement.getNotifiedAt()).isNull();
        assertThat(announcement.getUndoDeadline()).isNull();
    }

    @Test
    void shortNoticeSkipsTheHoldBecauseStudentsNeedToKnowNow() {
        UUID session = aSessionWith(2, JUST_INSIDE_THE_DAY);

        ChangeAnnouncement announcement = announcements.announce(cancellation(session, true, true));

        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.NOTIFIED);
        assertThat(announcement.getNotifiedAt()).isEqualTo(TestClockConfig.START);
    }

    @Test
    void aNoticeThatGoesOutAtOnceCarriesAnUndoWindow() {
        UUID session = aSessionWith(2, WELL_AHEAD);

        ChangeAnnouncement announcement = announcements.announce(cancellation(session, false, false));

        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.NOTIFIED);
        assertThat(announcement.getNotifiedAt()).isEqualTo(TestClockConfig.START);
        assertThat(announcement.getUndoDeadline())
                .isEqualTo(TestClockConfig.START.plusSeconds(10));
    }

    @Test
    void anUnknownSessionIsRefused() {
        UUID nothing = UUID.randomUUID();

        assertThatThrownBy(() -> announcements.announce(cancellation(nothing, false, false)))
                .isInstanceOf(UnknownSessionException.class);
    }

    @Test
    void aRescheduleWithoutANewTimeIsRefusedBeforeItReachesTheDatabase() {
        UUID session = aSessionWith(2, WELL_AHEAD);

        assertThatThrownBy(() -> announcements.announce(new AnnounceChange(ChangeType.RESCHEDULE,
                session, instructor, "Room flooded", null, false, false, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("new time");
    }

    private AnnounceChange cancellation(UUID sessionId, boolean requestMakeup, boolean override) {
        return AnnounceChange.of(ChangeType.CANCELLATION, sessionId, instructor, "Illness",
                "Sorry about this", requestMakeup, override);
    }

    private UUID aSessionWith(int studentCount, Instant startsAt) {
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", termId(), 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        Set<UUID> groupIds = new LinkedHashSet<>(Set.of(group.getId()));
        Course course = courses.saveAndFlush(new Course("DB101", "Databases"));
        seriesId = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, termId(),
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId(),
                groupIds, Set.of())).getId();

        ZonedDateTime start = startsAt.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    private void aMakeupFor(UUID originSessionId, SessionStatus status) {
        ZonedDateTime start = Instant.parse("2026-04-21T07:00:00Z").atZone(SOFIA);
        jdbc.update("""
                INSERT INTO class_session (id, series_id, instructor_id, starts_at, ends_at,
                                           local_date, local_start_time, zone_id, status,
                                           origin_session_id, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
                """, UUID.randomUUID(), seriesId, instructor,
                java.sql.Timestamp.from(start.toInstant()),
                java.sql.Timestamp.from(start.plusMinutes(90).toInstant()),
                java.sql.Date.valueOf(start.toLocalDate()),
                java.sql.Time.valueOf(start.toLocalTime()), SOFIA.getId(), status.name(),
                originSessionId);
    }

    private UUID termId() {
        if (termId == null) {
            termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                    LocalDate.of(2026, 6, 5))).getId();
        }
        return termId;
    }

    private UUID roomId() {
        if (roomId == null) {
            roomId = rooms.saveAndFlush(new Room("N-101",
                    buildings.saveAndFlush(new Building("NORTH")).getId(), 40, Set.of())).getId();
        }
        return roomId;
    }
}
