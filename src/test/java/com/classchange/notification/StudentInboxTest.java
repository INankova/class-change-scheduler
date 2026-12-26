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
import com.classchange.support.TestClockConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StudentInboxTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");

    @Autowired
    private StudentInbox inbox;

    @Autowired
    private AnnouncementService announcements;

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
    void readingTheInboxMarksNothingRead() {
        announceTo(2);
        UUID student = enrolled.getFirst();

        assertThat(inbox.of(student, false, PageRequest.of(0, 20)))
                .singleElement()
                .satisfies(item -> assertThat(item.isUnread()).isTrue());

        assertThat(inbox.of(student, false, PageRequest.of(0, 20)))
                .singleElement()
                .satisfies(item -> assertThat(item.readAt()).isNull());
    }

    @Test
    void openingAnItemMarksItReadOnceAndTheTimeDoesNotMoveAfterwards() {
        announceTo(1);
        UUID student = enrolled.getFirst();
        UUID notice = inbox.of(student, false, PageRequest.of(0, 20)).getContent().getFirst().id();

        InboxItem first = inbox.open(student, notice);
        assertThat(first.readAt()).isEqualTo(TestClockConfig.START);

        InboxItem again = inbox.open(student, notice);
        assertThat(again.readAt()).isEqualTo(first.readAt());
    }

    @Test
    void acknowledgingDoesNotClaimTheItemWasOpened() {
        announceTo(1);
        UUID student = enrolled.getFirst();
        UUID notice = inbox.of(student, false, PageRequest.of(0, 20)).getContent().getFirst().id();

        InboxItem acknowledged = inbox.acknowledge(student, notice);

        assertThat(acknowledged.acknowledgedAt()).isEqualTo(TestClockConfig.START);
        assertThat(acknowledged.readAt()).isNull();
    }

    @Test
    void aStudentCannotOpenAnotherStudentsNotice() {
        announceTo(2);
        UUID mine = enrolled.getFirst();
        UUID theirs = enrolled.get(1);
        UUID theirNotice = inbox.of(theirs, false, PageRequest.of(0, 20))
                .getContent().getFirst().id();

        assertThatThrownBy(() -> inbox.open(mine, theirNotice))
                .isInstanceOf(UnknownNotificationException.class);
        assertThatThrownBy(() -> inbox.acknowledge(mine, theirNotice))
                .isInstanceOf(UnknownNotificationException.class);

        assertThat(notices.findById(theirNotice).orElseThrow().getReadAt()).isNull();
    }

    @Test
    void theUnreadFilterShowsOnlyWhatHasNotBeenOpened() {
        announceTo(1);
        UUID student = enrolled.getFirst();
        UUID notice = inbox.of(student, false, PageRequest.of(0, 20)).getContent().getFirst().id();

        assertThat(inbox.of(student, true, PageRequest.of(0, 20))).hasSize(1);

        inbox.open(student, notice);

        assertThat(inbox.of(student, true, PageRequest.of(0, 20))).isEmpty();
        assertThat(inbox.of(student, false, PageRequest.of(0, 20))).hasSize(1);
    }

    @Test
    void anInstructorsReceiptIsNotInAnyStudentsInbox() {
        announceTo(1);

        assertThat(inbox.of(enrolled.getFirst(), false, PageRequest.of(0, 20))).hasSize(1);
        assertThat(inbox.of(instructor, false, PageRequest.of(0, 20))).isEmpty();
        assertThat(notices.count()).isEqualTo(2);
    }

    private void announceTo(int studentCount) {
        UUID session = aSessionWith(studentCount);
        ChangeAnnouncement announcement = announcements.announce(
                AnnounceChange.of(ChangeType.CANCELLATION, session, instructor, "Illness",
                        "Sorry about this", false, false));
        assertThat(announcement.getId()).isNotNull();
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
