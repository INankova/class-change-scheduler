package com.classchange.web;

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
import com.classchange.notification.AckLink;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBooking;
import com.classchange.scheduling.RoomBookingRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AckEndpointTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private AckLink links;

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
    private RoomBookingRepository bookings;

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
    private UUID series;
    private UUID room;
    private final List<UUID> studentIds = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        studentIds.clear();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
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
    void clickingTheLinkMarksTheNoticeAcknowledgedAndSaysWhatTheChangeWas() throws Exception {
        announce(1);
        UUID notice = noticeFor(studentIds.getFirst());

        String page = mvc.perform(get("/api/ack/{token}", tokenIn(links.forNotices(List.of(notice)))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(page)
                .contains("Thank you")
                .contains("Cancelled: Databases (DB101)")
                .contains("Tue 14 Apr, 10:00")
                .contains("N-101");
        assertThat(acknowledgedAt(notice)).isNotNull();
    }

    @Test
    void clickingTwiceKeepsTheFirstMomentRatherThanMovingIt() throws Exception {
        announce(1);
        UUID notice = noticeFor(studentIds.getFirst());
        String token = tokenIn(links.forNotices(List.of(notice)));

        mvc.perform(get("/api/ack/{token}", token)).andExpect(status().isOk());
        Instant first = acknowledgedAt(notice);

        testClock.advance(Duration.ofHours(3));
        mvc.perform(get("/api/ack/{token}", token)).andExpect(status().isOk());

        assertThat(acknowledgedAt(notice)).isEqualTo(first);
    }

    @Test
    void aDigestLinkAcknowledgesEveryChangeItCovered() throws Exception {
        announce(1);
        UUID first = noticeFor(studentIds.getFirst());
        announceAnother();
        List<UUID> both = noticesFor(studentIds.getFirst());

        assertThat(both).hasSize(2).contains(first);

        String page = mvc.perform(get("/api/ack/{token}", tokenIn(links.forNotices(both))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(both).allSatisfy(notice -> assertThat(acknowledgedAt(notice)).isNotNull());
        assertThat(page).contains("these changes")
                .contains("Tue 14 Apr, 10:00")
                .contains("Tue 21 Apr, 10:00");
    }

    @Test
    void theConfirmationPageForAMoveShowsTheOldTimeStruckThrough() throws Exception {
        UUID session = aSessionWith(1);
        announcements.announce(new AnnounceChange(ChangeType.RESCHEDULE, session, instructor,
                "Illness", "Sorry about this", false, false, null,
                WELL_AHEAD.plus(Duration.ofDays(1)), null, null));
        UUID notice = noticeFor(studentIds.getFirst());

        String page = mvc.perform(get("/api/ack/{token}", tokenIn(links.forNotices(List.of(notice)))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(page).contains("Moved: Databases (DB101)")
                .contains("Wed 15 Apr, 10:00")
                .contains("Was: <s>Tue 14 Apr, 10:00</s>");
    }

    @Test
    void aLinkForAWithdrawnChangeSaysThereIsNothingToConfirm() throws Exception {
        announce(1);
        UUID notice = noticeFor(studentIds.getFirst());
        String token = tokenIn(links.forNotices(List.of(notice)));
        UUID announcementId = jdbc.queryForObject(
                "SELECT announcement_id FROM notification WHERE id = ?", UUID.class, notice);

        announcements.withdraw(announcementId, instructor);

        mvc.perform(get("/api/ack/{token}", token))
                .andExpect(status().isNotFound());
        assertThat(acknowledgedAt(notice)).isNull();
    }

    @Test
    void theConfirmationPageNamesNoOtherStudent() throws Exception {
        announce(2);
        UUID notice = noticeFor(studentIds.getFirst());

        String page = mvc.perform(get("/api/ack/{token}", tokenIn(links.forNotices(List.of(notice)))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(page).contains("Cancelled");
        assertThat(page).doesNotContain("s1@example.edu").doesNotContain("s2@example.edu");
        assertThat(page).doesNotContain(studentIds.getFirst().toString())
                .doesNotContain(studentIds.get(1).toString());
    }

    @Test
    void markupInACourseTitleIsShownAsTextRatherThanRunByTheBrowser() throws Exception {
        announce(1);
        UUID notice = noticeFor(studentIds.getFirst());
        jdbc.update("UPDATE notification SET payload = replace(payload::text, 'Databases',"
                + " '<script>x</script>')::jsonb WHERE id = ?", notice);

        String page = mvc.perform(get("/api/ack/{token}", tokenIn(links.forNotices(List.of(notice)))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(page).contains("&lt;script&gt;x&lt;/script&gt;")
                .doesNotContain("<script>");
    }

    @Test
    void anExpiredLinkIsToldItIsGoneRatherThanBroken() throws Exception {
        announce(1);
        String token = tokenIn(links.forNotices(List.of(noticeFor(studentIds.getFirst()))));

        mvc.perform(get("/api/ack/{token}", token)).andExpect(status().isOk());

        testClock.advance(Duration.ofDays(30).plusSeconds(1));

        mvc.perform(get("/api/ack/{token}", token))
                .andExpect(status().isGone());
    }

    @Test
    void aTamperedLinkIsRefusedAsNotOurs() throws Exception {
        announce(1);
        String token = tokenIn(links.forNotices(List.of(noticeFor(studentIds.getFirst()))));

        mvc.perform(get("/api/ack/{token}", token)).andExpect(status().isOk());

        int dot = token.indexOf('.');
        char first = token.charAt(dot + 1);
        mvc.perform(get("/api/ack/{token}", token.substring(0, dot + 1)
                        + (first == 'A' ? 'B' : 'A') + token.substring(dot + 2)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aLinkForANoticeThatIsGoneSaysThereIsNothingToConfirm() throws Exception {
        announce(1);
        UUID notice = noticeFor(studentIds.getFirst());
        String token = tokenIn(links.forNotices(List.of(notice)));
        jdbc.update("DELETE FROM notification_delivery WHERE notification_id = ?", notice);
        jdbc.update("DELETE FROM notification WHERE id = ?", notice);

        mvc.perform(get("/api/ack/{token}", token))
                .andExpect(status().isNotFound());
    }

    private static String tokenIn(String link) {
        return link.substring(link.lastIndexOf('/') + 1);
    }

    private Instant acknowledgedAt(UUID notificationId) {
        return jdbc.queryForObject("SELECT acknowledged_at FROM notification WHERE id = ?",
                Instant.class, notificationId);
    }

    private UUID noticeFor(UUID studentId) {
        return noticesFor(studentId).getFirst();
    }

    private List<UUID> noticesFor(UUID studentId) {
        return jdbc.queryForList("""
                SELECT id FROM notification WHERE recipient_student_id = ?
                ORDER BY created_at, id
                """, UUID.class, studentId);
    }

    private void announce(int studentCount) {
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(studentCount), instructor, "Illness", "Sorry about this", false,
                false));
    }

    private void announceAnother() {
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aMeetingOfTheSeries(WELL_AHEAD.plus(Duration.ofDays(7))), instructor,
                "Illness", "Sorry about this", false, false));
    }

    private UUID aMeetingOfTheSeries(Instant at) {
        ZonedDateTime start = at.atZone(SOFIA);
        UUID bookingId = bookings.saveAndFlush(new RoomBooking(room, start.toInstant(),
                start.plusMinutes(90).toInstant())).getId();
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), bookingId, SessionStatus.SCHEDULED)).getId();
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
        room = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        series = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        return aMeetingOfTheSeries(WELL_AHEAD);
    }
}
