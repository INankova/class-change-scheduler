package com.classchange.web;

import com.classchange.support.TheWebApp;
import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LiveNoticeStreamTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final UUID INSTRUCTOR = UUID.randomUUID();
    private static final Duration LONG_ENOUGH = Duration.ofSeconds(15);

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @Autowired
    private AnnouncementService announcements;

    @Autowired
    private PostgresNotices notices;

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

    private final List<UUID> enrolled = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        enrolled.clear();
        mvc = TheWebApp.signedInAsTheRequestSays(context);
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
    void aNoticeWrittenForAStudentReachesTheStreamTheirPhoneHasOpen() throws Exception {
        UUID session = aSessionWith(1);
        UUID student = enrolled.getFirst();
        MvcResult listening = streamFor(student);

        announce(session);

        assertThat(whatArrivedOn(listening))
                .contains("data:")
                .contains("\"studentId\":\"" + student + "\"")
                .contains("\"notificationId\":\"");
    }

    @Test
    void theStreamCarriesNothingButTheTwoIdentifiers() throws Exception {
        UUID session = aSessionWith(1);
        UUID student = enrolled.getFirst();
        MvcResult listening = streamFor(student);

        announce(session);

        String heard = whatArrivedOn(listening);
        assertThat(heard).contains(student.toString());
        assertThat(heard).doesNotContain("Databases", "DB101", "Illness", "s1@example.edu");
    }

    @Test
    void anotherStudentsNoticeNeverReachesThisStream() throws Exception {
        UUID session = aSessionWith(2);
        UUID mine = enrolled.getFirst();
        UUID theirs = enrolled.get(1);
        MvcResult myStream = streamFor(mine);
        MvcResult theirStream = streamFor(theirs);

        announce(session);
        assertThat(whatArrivedOn(theirStream)).contains(theirs.toString());

        assertThat(myStream.getResponse().getContentAsString())
                .doesNotContain(theirs.toString());
    }

    private MvcResult streamFor(UUID studentId) throws Exception {
        MvcResult listening = mvc.perform(get("/api/notifications/stream")
                        .param("ticket", aTicketFor(studentId)))
                .andExpect(request().asyncStarted())
                .andReturn();
        Instant giveUpAt = Instant.now().plus(LONG_ENOUGH);
        while (!notices.onTheChannel() && Instant.now().isBefore(giveUpAt)) {
            Thread.sleep(50);
        }
        assertThat(notices.onTheChannel()).isTrue();
        return listening;
    }

    private String aTicketFor(UUID studentId) throws Exception {
        String given = mvc.perform(post("/api/notifications/stream-ticket")
                        .header("X-Student-Id", studentId.toString()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(given, "$.ticket");
    }

    private String whatArrivedOn(MvcResult listening) throws Exception {
        Instant giveUpAt = Instant.now().plus(LONG_ENOUGH);
        while (Instant.now().isBefore(giveUpAt)) {
            String heard = listening.getResponse().getContentAsString();
            if (!heard.isBlank()) {
                return heard;
            }
            Thread.sleep(100);
        }
        return listening.getResponse().getContentAsString();
    }

    private void announce(UUID session) {
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, session, INSTRUCTOR,
                "Illness", "Sorry about this", false, false));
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
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, INSTRUCTOR, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(seriesId, INSTRUCTOR, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
