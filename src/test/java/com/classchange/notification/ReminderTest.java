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
import com.classchange.announcement.NothingToRemindAboutException;
import com.classchange.announcement.RemindedTooRecentlyException;
import com.classchange.announcement.Reminders;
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
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.search.Search;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReminderTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Duration TWELVE_HOURS = Duration.ofHours(12);

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private Reminders reminders;

    @Autowired
    private AnnouncementDelivery delivery;

    @Autowired
    private StudentInbox inbox;

    @Autowired
    private NotificationRepository notices;

    @Autowired
    private NotificationDeliveryRepository deliveries;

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
    private InstructorRepository instructors;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private UUID instructor;
    private UUID group;
    private UUID session;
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
    void theReminderGoesToTheStudentsWhoHaveNotOpenedItAndToNobodyElse() {
        UUID announcementId = announceTo(3);
        everyEmailHasGoneOut();
        inbox.open(studentIds.getFirst(), noticeFor(studentIds.getFirst()));

        announcements.remind(announcementId, instructor);

        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("SENT");
        assertThat(emailStateOf(studentIds.get(1))).isEqualTo("PENDING");
        assertThat(emailStateOf(studentIds.get(2))).isEqualTo("PENDING");
        assertThat(remindersQueuedFor(studentIds.getFirst())).isZero();
        assertThat(remindersQueuedFor(studentIds.get(1))).isEqualTo(1);
    }

    @Test
    void aReminderAddsNoSecondNoticeForSomebodyWhoAlreadyHasOne() {
        UUID announcementId = announceTo(2);
        everyEmailHasGoneOut();

        announcements.remind(announcementId, instructor);

        assertThat(notices.count()).isEqualTo(3);
        DeliveryReport report = delivery.of(announcementId);
        assertThat(report.notified()).isEqualTo(2);
        assertThat(report.unread()).hasSize(2);
    }

    @Test
    void anEmailStillOnItsWayIsNotTurnedIntoAReminder() {
        UUID announcementId = announceTo(1);

        announcements.remind(announcementId, instructor);

        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("PENDING");
        assertThat(remindersQueuedFor(studentIds.getFirst())).isZero();
    }

    @Test
    void anAddressKnownToBeDeadIsLeftWhereItIs() {
        UUID announcementId = announceTo(2);
        everyEmailHasGoneOut();
        setEmailState(studentIds.getFirst(), "BOUNCED");

        announcements.remind(announcementId, instructor);

        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("BOUNCED");
        assertThat(emailStateOf(studentIds.get(1))).isEqualTo("PENDING");
    }

    @Test
    void anEmailThatWasGivenUpOnIsTriedOnceMore() {
        UUID announcementId = announceTo(1);
        everyEmailHasGoneOut();
        setEmailState(studentIds.getFirst(), "FAILED");

        announcements.remind(announcementId, instructor);

        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("PENDING");
        assertThat(remindersQueuedFor(studentIds.getFirst())).isEqualTo(1);
    }

    @Test
    void aSecondReminderWithinTheDayIsRefusedAndSaysWhenItCanGoAgain() {
        UUID announcementId = announceTo(2);
        everyEmailHasGoneOut();
        announcements.remind(announcementId, instructor);
        Instant firstOne = TestClockConfig.START;

        testClock.advance(Duration.ofHours(2));

        assertThatThrownBy(() -> announcements.remind(announcementId, instructor))
                .isInstanceOf(RemindedTooRecentlyException.class)
                .extracting(refusal -> ((RemindedTooRecentlyException) refusal).getCanRemindFrom())
                .isEqualTo(firstOne.plus(TWELVE_HOURS));
    }

    @Test
    void aReminderIsAllowedAgainOnceTheTwelveHoursHavePassed() {
        UUID announcementId = announceTo(2);
        everyEmailHasGoneOut();
        announcements.remind(announcementId, instructor);
        everyEmailHasGoneOut();

        testClock.advance(TWELVE_HOURS);
        announcements.remind(announcementId, instructor);

        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("PENDING");
    }

    @Test
    void aWithdrawnChangeIsNotRemindedAbout() {
        UUID announcementId = announceTo(2);
        announcements.withdraw(announcementId, instructor);

        assertThatThrownBy(() -> announcements.remind(announcementId, instructor))
                .isInstanceOf(NothingToRemindAboutException.class)
                .hasMessageContaining("it has not gone out to anyone");
    }

    @Test
    void anHourThatHasAlreadyStartedIsNotRemindedAbout() {
        UUID announcementId = announceTo(2);
        everyEmailHasGoneOut();

        testClock.moveTo(WELL_AHEAD.plus(Duration.ofMinutes(1)));

        assertThatThrownBy(() -> announcements.remind(announcementId, instructor))
                .isInstanceOf(NothingToRemindAboutException.class)
                .hasMessageContaining("has already started");
    }

    @Test
    void theSweepTakesUpOnlyTheChangesWhoseHourIsWithinTheDay() {
        UUID announcementId = announceTo(2);

        assertThat(reminders.whatIsDue()).isEmpty();

        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(23)));

        assertThat(reminders.whatIsDue()).containsExactly(announcementId);
    }

    @Test
    void theSweepRunTwiceRemindsOnce() {
        UUID announcementId = announceTo(2);
        everyEmailHasGoneOut();
        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(23)));

        reminders.remindAboutWhatIsAboutToHappen();
        everyEmailHasGoneOut();
        reminders.remindAboutWhatIsAboutToHappen();

        assertThat(reminders.whatIsDue()).isEmpty();
        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("SENT");
        assertThat(delivery.of(announcementId).notified()).isEqualTo(2);
    }

    @Test
    void whoeverEnrolledSinceIsToldForTheFirstTimeAndNotReminded() {
        UUID announcementId = announceTo(2);
        everyEmailHasGoneOut();
        UUID latecomer = enrolAnotherStudent();
        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(23)));

        reminders.remindAboutWhatIsAboutToHappen();

        assertThat(delivery.of(announcementId).notified()).isEqualTo(3);
        assertThat(emailStateOf(latecomer)).isEqualTo("PENDING");
        assertThat(remindersQueuedFor(latecomer)).isZero();
        assertThat(remindersQueuedFor(studentIds.getFirst())).isEqualTo(1);
    }

    @Test
    void whatTheLatecomerIsToldIsWhatEverybodyElseWasTold() {
        UUID announcementId = announceTo(1);
        everyEmailHasGoneOut();
        UUID latecomer = enrolAnotherStudent();
        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(23)));

        reminders.remindAboutWhatIsAboutToHappen();

        assertThat(payloadOf(latecomer)).isEqualTo(payloadOf(studentIds.getFirst()));
        assertThat(delivery.of(announcementId).unread()).hasSize(2);
    }

    @Test
    void aLatecomerIsStillToldWhenTheUnreadWereNudgedOnlyHoursAgo() {
        UUID announcementId = announceTo(1);
        everyEmailHasGoneOut();
        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(23)));
        announcements.remind(announcementId, instructor);
        everyEmailHasGoneOut();
        UUID latecomer = enrolAnotherStudent();

        testClock.advance(Duration.ofHours(2));
        reminders.remindAboutWhatIsAboutToHappen();

        assertThat(delivery.of(announcementId).notified()).isEqualTo(2);
        assertThat(emailStateOf(latecomer)).isEqualTo("PENDING");
        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("SENT");
    }

    @Test
    void aStudentWhoLeftTheGroupKeepsTheirNoticeAndIsNotReminded() {
        UUID announcementId = announceTo(2);
        everyEmailHasGoneOut();
        theSecondStudentLeavesTheGroup();
        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(23)));

        reminders.remindAboutWhatIsAboutToHappen();

        assertThat(delivery.of(announcementId).notified()).isEqualTo(2);
        assertThat(emailStateOf(studentIds.get(1))).isEqualTo("SENT");
        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("PENDING");
    }

    @Test
    void anHourThatHasPassedIsSkippedByTheSweepWithoutStoppingIt() {
        announceTo(2);
        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(23)));
        jdbc.update("UPDATE class_session SET starts_at = ?, ends_at = ? WHERE id = ?",
                java.sql.Timestamp.from(testClock.instant().minus(Duration.ofHours(1))),
                java.sql.Timestamp.from(testClock.instant().minus(Duration.ofMinutes(10))),
                session);

        assertThat(reminders.whatIsDue()).isEmpty();

        reminders.remindAboutWhatIsAboutToHappen();

        assertThat(emailStateOf(studentIds.getFirst())).isEqualTo("PENDING");
        assertThat(remindersQueuedFor(studentIds.getFirst())).isZero();
    }

    @Test
    void howManyHadReadItByTheDayBeforeIsRecordedWhenTheRemindersGoOut() {
        announceTo(4);
        everyEmailHasGoneOut();
        inbox.open(studentIds.getFirst(), noticeFor(studentIds.getFirst()));
        double readBefore = readRateTotal();
        double timesBefore = readRateCount();
        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(23)));

        reminders.remindAboutWhatIsAboutToHappen();

        assertThat(readRateCount()).isEqualTo(timesBefore + 1);
        assertThat(readRateTotal() - readBefore).isEqualTo(0.25);
    }

    @Test
    void aReminderTheInstructorAsksForHimselfIsNotTheDayBeforeAndIsNotRecorded() {
        UUID announcementId = announceTo(4);
        everyEmailHasGoneOut();
        double timesBefore = readRateCount();

        announcements.remind(announcementId, instructor);

        assertThat(readRateCount()).isEqualTo(timesBefore);
    }

    private double readRateCount() {
        Search found = meters.find("read_rate_at_T24h");
        return found.summary() == null ? 0 : found.summary().count();
    }

    private double readRateTotal() {
        Search found = meters.find("read_rate_at_T24h");
        return found.summary() == null ? 0 : found.summary().totalAmount();
    }

    private UUID announceTo(int studentCount) {
        session = aSessionWith(studentCount);
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session,
                instructor, "Illness", "Sorry about this", false, false)).getId();
    }

    private UUID enrolAnotherStudent() {
        Student student = students.saveAndFlush(
                new Student("late" + (studentIds.size() + 1) + "@example.edu"));
        memberships.saveAndFlush(new GroupMembership(student,
                groups.findById(group).orElseThrow(), TERM_START, null));
        memberships.flush();
        return student.getId();
    }

    private void theSecondStudentLeavesTheGroup() {
        jdbc.update("UPDATE group_membership SET valid_to = ? WHERE student_id = ?",
                TERM_START.plusDays(1), studentIds.get(1));
    }

    private void everyEmailHasGoneOut() {
        jdbc.update("""
                UPDATE notification_delivery SET status = 'SENT', last_attempt_at = now()
                WHERE channel = 'EMAIL' AND status = 'PENDING'
                """);
    }

    private UUID noticeFor(UUID studentId) {
        return notices.findAll().stream()
                .filter(notice -> studentId.equals(notice.getRecipientStudentId()))
                .findFirst()
                .orElseThrow()
                .getId();
    }

    private String payloadOf(UUID studentId) {
        return notices.findById(noticeFor(studentId)).orElseThrow().getPayload();
    }

    private String emailStateOf(UUID studentId) {
        return deliveries.findByNotificationIdOrderByChannel(noticeFor(studentId)).stream()
                .filter(sending -> sending.getChannel() == DeliveryChannel.EMAIL)
                .findFirst()
                .orElseThrow()
                .getStatus()
                .name();
    }

    private int remindersQueuedFor(UUID studentId) {
        return (int) deliveries.findByNotificationIdOrderByChannel(noticeFor(studentId)).stream()
                .filter(sending -> sending.getChannel() == DeliveryChannel.EMAIL)
                .filter(NotificationDelivery::isReminder)
                .count();
    }

    private void setEmailState(UUID studentId, String status) {
        jdbc.update("""
                UPDATE notification_delivery SET status = ?
                WHERE channel = 'EMAIL' AND notification_id = ?
                """, status, noticeFor(studentId));
    }

    private UUID aSessionWith(int studentCount) {
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
        StudentGroup theGroup = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        group = theGroup.getId();
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            studentIds.add(student.getId());
            memberships.saveAndFlush(new GroupMembership(student, theGroup, TERM_START, null));
        }
        memberships.flush();

        UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        UUID roomId = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group)), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
