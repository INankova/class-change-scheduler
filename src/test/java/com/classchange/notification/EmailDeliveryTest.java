package com.classchange.notification;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import com.classchange.scheduling.RoomBooking;
import com.classchange.scheduling.RoomBookingRepository;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = { "spring.mail.host=127.0.0.1", "spring.mail.port=3025" })
class EmailDeliveryTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final Duration PAST_THE_GRACE = Duration.ofSeconds(11);
    private static final Duration PAST_THE_WINDOW = Duration.ofMinutes(6);

    @RegisterExtension
    static final GreenMailExtension MAIL = new GreenMailExtension(ServerSetupTest.SMTP);

    @Autowired
    private EmailOutbox outbox;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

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

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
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
    void everybodyToldInAppIsAlsoEmailedOnceTheGraceHasPassed() throws Exception {
        announceAndDispatch();

        MimeMessage[] arrived = MAIL.getReceivedMessages();
        assertThat(arrived).hasSize(2);
        assertThat(recipientsOf(arrived)).containsExactlyInAnyOrder("s1@example.edu",
                "teacher@example.edu");
        assertThat(arrived[0].getSubject())
                .isEqualTo("Cancelled: Databases — Tue 14 Apr, 10:00");
    }

    @Test
    void oneEmailCarriesACalendarFileForEachChangeInIt() throws Exception {
        UUID first = aSessionWith(1);
        UUID second = aMeetingOfTheSeries(WELL_AHEAD.plus(Duration.ofDays(7)));
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, first, instructor,
                "Illness", null, false, false));
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, second, instructor,
                "Illness", null, false, false));

        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        MimeMessage[] arrived = MAIL.getReceivedMessages();
        assertThat(arrived).hasSize(2);
        Map<String, String> parts = new LinkedHashMap<>();
        collectLeaves(arrived[0], parts);

        assertThat(parts.keySet()).filteredOn(type -> type.startsWith("text/calendar")).hasSize(2);
        assertThat(arrived[0].getSubject()).isEqualTo("2 changes to your classes");
        assertThat(parts.values()).anySatisfy(body -> assertThat(body).contains("UID:" + first));
        assertThat(parts.values()).anySatisfy(body -> assertThat(body).contains("UID:" + second));
    }

    @Test
    void aMovedClassTellsTheStudentBothTimesAndMovesTheCalendarEntry() throws Exception {
        UUID session = aSessionWith(1);
        Instant newStart = ZonedDateTime.of(LocalDate.of(2026, 4, 16), LocalTime.of(14, 0), SOFIA)
                .toInstant();
        announcements.announce(new AnnounceChange(ChangeType.RESCHEDULE, session, instructor,
                "Room flooded", null, false, false, null, newStart, null, null));
        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        MimeMessage[] arrived = MAIL.getReceivedMessages();
        Map<String, String> parts = new LinkedHashMap<>();
        collectLeaves(arrived[0], parts);

        assertThat(arrived[0].getSubject()).contains("14:00");
        assertThat(parts.values()).anySatisfy(body -> assertThat(body).contains("10:00")
                .contains("14:00"));
        assertThat(parts.entrySet().stream()
                .filter(part -> part.getKey().startsWith("text/calendar"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no calendar part in " + parts.keySet())))
                .contains("UID:" + session + "@example.edu")
                .contains("DTSTART;TZID=Europe/Sofia:20260416T140000")
                .contains("LOCATION:N-101");
    }

    @Test
    void aMoveToAnotherRoomNamesThatRoomAndNotTheOldOne() throws Exception {
        UUID session = aSessionWith(1);
        UUID elsewhere = rooms.saveAndFlush(new Room("A-110",
                buildings.saveAndFlush(new Building("ANNEX")).getId(), 40, Set.of())).getId();
        Instant newStart = ZonedDateTime.of(LocalDate.of(2026, 4, 16), LocalTime.of(14, 0), SOFIA)
                .toInstant();
        announcements.announce(new AnnounceChange(ChangeType.RESCHEDULE, session, instructor,
                "Room flooded", null, false, false, null, newStart, elsewhere, null));
        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        Map<String, String> parts = new LinkedHashMap<>();
        collectLeaves(MAIL.getReceivedMessages()[0], parts);

        assertThat(parts.values()).anySatisfy(body -> assertThat(body).contains("A-110"));
        assertThat(parts.entrySet().stream()
                .filter(part -> part.getKey().startsWith("text/calendar"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no calendar part in " + parts.keySet())))
                .contains("LOCATION:A-110")
                .doesNotContain("N-101");
    }

    @Test
    void aClassAboutToHappenIsNotHeldForTheWindowNorForTheNight() throws Exception {
        UUID session = aSessionWith(1);
        testClock.moveTo(WELL_AHEAD.minus(Duration.ofHours(6)));
        announcements.announce(new AnnounceChange(ChangeType.CANCELLATION, session, instructor,
                "Illness", null, false, true, null, null, null, null));

        testClock.advance(PAST_THE_GRACE);
        outbox.dispatchWhatIsDue();

        assertThat(MAIL.getReceivedMessages()).hasSize(2);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND status = 'SENT'
                """, Integer.class)).isEqualTo(2);
    }

    @Test
    void aClassPulledForwardIntoTomorrowIsUrgentEvenThoughItsOldSlotIsNot() throws Exception {
        UUID session = aSessionWith(1);
        testClock.moveTo(Instant.parse("2026-04-12T12:00:00Z"));
        announcements.announce(new AnnounceChange(ChangeType.RESCHEDULE, session, instructor,
                "Room flooded", null, false, true, null,
                Instant.parse("2026-04-13T06:00:00Z"), null, null));

        testClock.advance(PAST_THE_GRACE);
        outbox.dispatchWhatIsDue();

        assertThat(MAIL.getReceivedMessages()).hasSize(2);
    }

    @Test
    void aCancelledClassCarriesACalendarFileThatNamesTheSession() throws Exception {
        UUID session = announceAndDispatch();

        MimeMessage[] arrived = MAIL.getReceivedMessages();
        Map<String, String> parts = new LinkedHashMap<>();
        collectLeaves(arrived[0], parts);
        String calendar = parts.entrySet().stream()
                .filter(part -> part.getKey().startsWith("text/calendar"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no calendar part in " + parts.keySet()));

        assertThat(calendar)
                .contains("UID:" + session + "@example.edu")
                .contains("METHOD:CANCEL")
                .contains("STATUS:CANCELLED")
                .contains("TZID:Europe/Sofia");
    }

    @Test
    void theMessageCarriesATextPartAndAnHtmlPart() throws Exception {
        announceAndDispatch();

        MimeMessage message = MAIL.getReceivedMessages()[0];
        Map<String, String> parts = new LinkedHashMap<>();
        collectLeaves(message, parts);

        assertThat(parts.keySet()).anyMatch(type -> type.startsWith("text/plain"));
        assertThat(parts.keySet()).anyMatch(type -> type.startsWith("text/html"));
        assertThat(parts.entrySet())
                .filteredOn(part -> part.getKey().startsWith("text/plain"))
                .allSatisfy(part -> assertThat(part.getValue()).contains("Databases", "N-101")
                        .doesNotContain("<p", "<html"));
        assertThat(parts.entrySet())
                .filteredOn(part -> part.getKey().startsWith("text/html"))
                .allSatisfy(part -> assertThat(part.getValue()).contains("Databases", "N-101"));
    }

    @Test
    void anUnreachableTransportLeavesTheEmailWaitingWithTheAttemptRecorded() {
        UUID session = aSessionWith(1);
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session, instructor,
                "Illness", "Sorry about this", false, false));
        testClock.advance(PAST_THE_WINDOW);
        MAIL.stop();

        outbox.dispatchWhatIsDue();

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery
                WHERE channel = 'EMAIL' AND status = 'PENDING' AND attempts = 1
                """, Integer.class)).isEqualTo(2);
    }

    private static void collectLeaves(Part part, Map<String, String> found) throws Exception {
        Object content = part.getContent();
        if (content instanceof Multipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                collectLeaves(multipart.getBodyPart(i), found);
            }
            return;
        }
        found.put(part.getContentType(), content instanceof java.io.InputStream stream
                ? new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                : content.toString());
    }

    @Test
    void addingItToTheCalendarHandsBackTheFileTheEmailCarried() throws Exception {
        announceAndDispatch();
        MimeMessage sent = Arrays.stream(MAIL.getReceivedMessages())
                .filter(message -> addressOf(message).equals("s1@example.edu"))
                .findFirst()
                .orElseThrow();
        Map<String, String> parts = new LinkedHashMap<>();
        collectLeaves(sent, parts);
        String emailed = parts.entrySet().stream()
                .filter(part -> part.getKey().startsWith("text/calendar"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no calendar part in " + parts.keySet()));

        UUID student = students.findAll().getFirst().getId();
        String inbox = mvc.perform(get("/api/notifications").header("X-Student-Id", student))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String notice = inbox.split("\"id\":\"")[1].split("\"")[0];

        String served = mvc.perform(get("/api/notifications/" + notice + "/calendar")
                        .header("X-Student-Id", student))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(served.replace("\r\n", "\n")).isEqualTo(emailed.replace("\r\n", "\n"));
    }

    @Test
    void aReminderArrivesAsASecondEmailThatSaysItIsOne() throws Exception {
        UUID announcementId = announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(1), instructor, "Illness", "Sorry about this", false, false)).getId();
        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        announcements.remind(announcementId, instructor);
        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        assertThat(subjectsSentTo("s1@example.edu")).containsExactly("Cancelled: Databases — Tue 14 Apr, 10:00",
                "Reminder: Cancelled: Databases — Tue 14 Apr, 10:00");
    }

    @Test
    void aReminderIsPostedApartFromANoticeGoingOutAtTheSameMoment() throws Exception {
        UUID first = aSessionWith(1);
        UUID second = aMeetingOfTheSeries(WELL_AHEAD.plus(Duration.ofDays(7)));
        UUID announcementId = announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                first, instructor, "Illness", null, false, false)).getId();
        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();
        MAIL.purgeEmailFromAllMailboxes();

        announcements.remind(announcementId, instructor);
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, second, instructor,
                "Illness", null, false, false));
        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();

        assertThat(subjectsSentTo("s1@example.edu")).containsExactlyInAnyOrder(
                "Reminder: Cancelled: Databases — Tue 14 Apr, 10:00",
                "Cancelled: Databases — Tue 21 Apr, 10:00");
    }

    private List<String> subjectsSentTo(String address) {
        return Arrays.stream(MAIL.getReceivedMessages())
                .filter(message -> addressOf(message).equals(address))
                .map(message -> {
                    try {
                        return message.getSubject();
                    } catch (jakarta.mail.MessagingException e) {
                        throw new AssertionError(e);
                    }
                })
                .toList();
    }

    private UUID announceAndDispatch() {
        UUID session = aSessionWith(1);
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session, instructor,
                "Illness", "Sorry about this", false, false));
        testClock.advance(PAST_THE_WINDOW);
        outbox.dispatchWhatIsDue();
        return session;
    }

    @Test
    void theLinkInTheEmailIsOneTheEndpointAccepts() throws Exception {
        announceAndDispatch();

        MimeMessage student = Arrays.stream(MAIL.getReceivedMessages())
                .filter(message -> addressOf(message).equals("s1@example.edu"))
                .findFirst()
                .orElseThrow();
        String link = ackLinkIn(student);

        mvc.perform(get(java.net.URI.create(link).getPath()))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification
                WHERE recipient_student_id IS NOT NULL AND acknowledged_at IS NOT NULL
                """, Integer.class)).isOne();
    }

    @Test
    void theInstructorsOwnReceiptCarriesNothingToConfirm() throws Exception {
        announceAndDispatch();

        MimeMessage receipt = Arrays.stream(MAIL.getReceivedMessages())
                .filter(message -> addressOf(message).equals("teacher@example.edu"))
                .findFirst()
                .orElseThrow();

        assertThat(ackLinkIn(Arrays.stream(MAIL.getReceivedMessages())
                .filter(message -> addressOf(message).equals("s1@example.edu"))
                .findFirst()
                .orElseThrow())).isNotNull();
        Map<String, String> parts = new LinkedHashMap<>();
        collectLeaves(receipt, parts);
        assertThat(parts.values()).noneSatisfy(body -> assertThat(body).contains("/api/ack/"));
    }

    private static String ackLinkIn(MimeMessage message) throws Exception {
        Map<String, String> parts = new LinkedHashMap<>();
        collectLeaves(message, parts);
        Matcher found = Pattern.compile("https?://\\S+/api/ack/[A-Za-z0-9_.-]+")
                .matcher(String.join("\n", parts.values()));
        assertThat(found.find()).as("no acknowledgement link in the email").isTrue();
        return found.group();
    }

    private static String addressOf(MimeMessage message) {
        try {
            return message.getAllRecipients()[0].toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Set<String> recipientsOf(MimeMessage[] messages) throws Exception {
        Set<String> addresses = new LinkedHashSet<>();
        for (MimeMessage message : messages) {
            addresses.add(message.getAllRecipients()[0].toString());
        }
        return addresses;
    }

    private UUID aMeetingOfTheSeries(Instant at) {
        ZonedDateTime start = at.atZone(SOFIA);
        UUID bookingId = bookings.saveAndFlush(new RoomBooking(room, start.toInstant(),
                start.plusMinutes(90).toInstant())).getId();
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), bookingId, SessionStatus.SCHEDULED)).getId();
    }

    private UUID aSessionWith(int studentCount) {
        instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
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
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        series = seriesId;
        room = roomId;
        return aMeetingOfTheSeries(WELL_AHEAD);
    }
}
