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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MakeupHoldTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Instant WITHIN_THE_DAY = Instant.parse("2026-03-03T08:59:00Z");
    private static final Duration PAST_THE_HOLD = Duration.ofMinutes(31);

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private MakeupHold hold;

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
    private UUID term;
    private UUID room;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification,
                         announcement_journal, change_announcement, class_session, class_series_group,
                         class_series_feature, class_series, course, room_booking, room_feature,
                         room, building_travel, building, academic_calendar, term,
                         group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void whileTheHoldRunsNobodyIsTold() {
        ChangeAnnouncement announcement = announceAskingForAMakeup(WELL_AHEAD);

        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.AWAITING_MAKEUP);
        assertThat(hold.releaseWhatIsDue()).isEmpty();
        assertThat(noticesSent()).isZero();

        testClock.advance(Duration.ofMinutes(30));
        assertThat(hold.releaseWhatIsDue()).containsExactly(announcement.getId());
    }

    @Test
    void onceTheHoldHasPassedTheCancellationGoesOutAlone() {
        ChangeAnnouncement announcement = announceAskingForAMakeup(WELL_AHEAD);

        testClock.advance(PAST_THE_HOLD);

        assertThat(hold.releaseWhatIsDue()).containsExactly(announcement.getId());
        assertThat(stored.findById(announcement.getId()).orElseThrow().getStatus())
                .isEqualTo(AnnouncementStatus.NOTIFIED);
        assertThat(noticesSent()).isEqualTo(2);
    }

    @Test
    void theHeldNoticeSaysAMakeupWillBeAnnouncedSeparately() {
        announceAskingForAMakeup(WELL_AHEAD);
        testClock.advance(PAST_THE_HOLD);
        hold.releaseWhatIsDue();

        assertThat(jdbc.queryForList("SELECT payload::text FROM notification", String.class))
                .isNotEmpty()
                .allSatisfy(payload -> assertThat(payload).contains("\"makeupToFollow\":true"));
    }

    @Test
    void anOrdinaryCancellationPromisesNoMakeup() {
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(1, WELL_AHEAD), instructor, "Illness", null, false, false));

        assertThat(jdbc.queryForList("SELECT payload::text FROM notification", String.class))
                .isNotEmpty()
                .allSatisfy(payload -> assertThat(payload).contains("\"makeupToFollow\":false"));
    }

    @Test
    void theUndoWindowStartsWhenTheHoldEndsNotWhenTheNoticeWasWritten() {
        ChangeAnnouncement announcement = announceAskingForAMakeup(WELL_AHEAD);
        Instant created = announcement.getCreatedAt();

        testClock.advance(PAST_THE_HOLD);
        hold.releaseWhatIsDue();

        ChangeAnnouncement released = stored.findById(announcement.getId()).orElseThrow();
        assertThat(released.getNotifiedAt()).isAfter(created.plus(PAST_THE_HOLD).minusSeconds(1));
        assertThat(released.getUndoDeadline()).isAfter(testClock.instant());
        announcements.withdraw(announcement.getId(), instructor);
        assertThat(stored.findById(announcement.getId()).orElseThrow().getStatus())
                .isEqualTo(AnnouncementStatus.WITHDRAWN);
    }

    @Test
    void aSecondSweepTellsNobodyTwice() {
        announceAskingForAMakeup(WELL_AHEAD);
        testClock.advance(PAST_THE_HOLD);
        hold.releaseWhatIsDue();
        int afterTheFirst = noticesSent();
        assertThat(afterTheFirst).isPositive();

        assertThat(hold.releaseWhatIsDue()).isEmpty();
        assertThat(noticesSent()).isEqualTo(afterTheFirst);
    }

    @Test
    void shortNoticeIsNeverHeldSoThereIsNothingToRelease() {
        ChangeAnnouncement announcement = announcements.announce(
                AnnounceChange.of(ChangeType.CANCELLATION, aSessionWith(1, WITHIN_THE_DAY),
                        instructor, "Illness", null, true, true));

        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.NOTIFIED);
        assertThat(noticesSent()).isPositive();
        testClock.advance(PAST_THE_HOLD);
        assertThat(hold.releaseWhatIsDue()).isEmpty();
    }

    @Test
    void aHeldAnnouncementStillCannotBeWithdrawn() {
        ChangeAnnouncement announcement = announceAskingForAMakeup(WELL_AHEAD);

        assertThatThrownBy(() -> announcements.withdraw(announcement.getId(), instructor))
                .isInstanceOf(NothingToWithdrawException.class);
    }

    private int noticesSent() {
        return jdbc.queryForObject("SELECT count(*) FROM notification", Integer.class);
    }

    private ChangeAnnouncement announceAskingForAMakeup(Instant startsAt) {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(1, startsAt), instructor, "Illness", null, true, false));
    }

    private UUID aSessionWith(int studentCount, Instant startsAt) {
        if (instructor == null) {
            instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
            term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                    LocalDate.of(2026, 6, 5))).getId();
            UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
            room = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        }
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-" + startsAt.getEpochSecond(),
                term, 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(
                    new Student("s" + startsAt.getEpochSecond() + "-" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        }
        memberships.flush();

        Course course = courses.saveAndFlush(
                new Course("DB" + startsAt.getEpochSecond(), "Databases"));
        UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = startsAt.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
