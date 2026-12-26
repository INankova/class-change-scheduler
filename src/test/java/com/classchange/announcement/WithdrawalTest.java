package com.classchange.announcement;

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

import com.classchange.identity.GroupMembership;
import com.classchange.identity.GroupMembershipRepository;
import com.classchange.identity.Student;
import com.classchange.identity.StudentGroup;
import com.classchange.identity.StudentGroupRepository;
import com.classchange.identity.StudentRepository;
import com.classchange.notification.StudentInbox;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WithdrawalTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Duration PAST_THE_GRACE = Duration.ofSeconds(11);

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private ChangeAnnouncementRepository stored;

    @Autowired
    private StudentInbox inbox;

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
    private final List<UUID> enrolled = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        enrolled.clear();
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
    void withdrawingInsideTheGraceWindowTakesItBack() {
        ChangeAnnouncement announcement = announce(2, false);

        announcements.withdraw(announcement.getId(), instructor);

        assertThat(stored.findById(announcement.getId()).orElseThrow().getStatus())
                .isEqualTo(AnnouncementStatus.WITHDRAWN);
    }

    @Test
    void theEmailThatHasNotGoneOutIsSuppressedWhileTheInAppRecordStays() {
        ChangeAnnouncement announcement = announce(2, false);

        announcements.withdraw(announcement.getId(), instructor);

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND status = 'SUPPRESSED'
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'IN_APP' AND status = 'SENT'
                """, Integer.class)).isEqualTo(3);
    }

    @Test
    void aWithdrawnNoticeLeavesTheInboxButNotTheDatabase() {
        ChangeAnnouncement announcement = announce(2, false);
        UUID student = enrolled.getFirst();
        assertThat(inbox.of(student, false, PageRequest.of(0, 20))).hasSize(1);

        announcements.withdraw(announcement.getId(), instructor);

        assertThat(inbox.of(student, false, PageRequest.of(0, 20))).isEmpty();
        assertThat(inbox.unreadCount(student)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification", Integer.class))
                .isEqualTo(3);
    }

    @Test
    void withdrawingAfterTheGraceWindowIsRefusedAndSaysWhatToDoInstead() {
        ChangeAnnouncement announcement = announce(2, false);

        testClock.advance(PAST_THE_GRACE);

        assertThatThrownBy(() -> announcements.withdraw(announcement.getId(), instructor))
                .isInstanceOf(WithdrawalTooLateException.class)
                .hasMessageContaining("announce a correction instead");
        assertThat(stored.findById(announcement.getId()).orElseThrow().getStatus())
                .isEqualTo(AnnouncementStatus.NOTIFIED);
    }

    @Test
    void anotherInstructorCannotTakeBackSomebodyElsesAnnouncement() {
        ChangeAnnouncement announcement = announce(2, false);

        assertThatThrownBy(() -> announcements.withdraw(announcement.getId(), UUID.randomUUID()))
                .isInstanceOf(UnknownAnnouncementException.class);
        assertThat(stored.findById(announcement.getId()).orElseThrow().getStatus())
                .isEqualTo(AnnouncementStatus.NOTIFIED);
    }

    @Test
    void aHeldAnnouncementHasNothingToWithdrawBecauseNobodyWasTold() {
        ChangeAnnouncement announcement = announce(2, true);
        assertThat(announcement.getStatus()).isEqualTo(AnnouncementStatus.AWAITING_MAKEUP);

        assertThatThrownBy(() -> announcements.withdraw(announcement.getId(), instructor))
                .isInstanceOf(NothingToWithdrawException.class);
    }

    @Test
    void withdrawingTwiceIsRefused() {
        ChangeAnnouncement announcement = announce(2, false);
        announcements.withdraw(announcement.getId(), instructor);

        assertThatThrownBy(() -> announcements.withdraw(announcement.getId(), instructor))
                .isInstanceOf(NothingToWithdrawException.class);
    }

    private ChangeAnnouncement announce(int studentCount, boolean requestMakeup) {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(studentCount), instructor, "Illness", "Sorry about this",
                requestMakeup, false));
    }

    private UUID aSessionWith(int studentCount) {
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
            enrolled.add(student.getId());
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
