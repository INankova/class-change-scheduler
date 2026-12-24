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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationInboxEndpointTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final UUID INSTRUCTOR = UUID.randomUUID();

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @Autowired
    private AnnouncementService announcements;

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
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private final List<UUID> enrolled = new ArrayList<>();
    private final List<String> emails = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        enrolled.clear();
        emails.clear();
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification, change_announcement, class_session,
                         class_series_group, class_series_feature, class_series, course,
                         room_booking, room_feature, room, building_travel, building,
                         academic_calendar, term, group_membership, student, student_group,
                         instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void theInboxCarriesTheFactsAndAnUnreadCount() throws Exception {
        announceTo(1);

        mvc.perform(get("/api/notifications").header("X-Student-Id", enrolled.getFirst()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.unread").value(1))
                .andExpect(jsonPath("$.items[0].kind").value("CANCELLATION"))
                .andExpect(jsonPath("$.items[0].courseTitle").value("Databases"))
                .andExpect(jsonPath("$.items[0].localStartTime").value("10:00"))
                .andExpect(jsonPath("$.items[0].roomCode").value("N-101"))
                .andExpect(jsonPath("$.items[0].readAt").doesNotExist());
    }

    @Test
    void openingOverHttpMarksItReadWhileListingNeverDoes() throws Exception {
        announceTo(1);
        UUID student = enrolled.getFirst();

        mvc.perform(get("/api/notifications").header("X-Student-Id", student));
        mvc.perform(get("/api/notifications").header("X-Student-Id", student))
                .andExpect(jsonPath("$.unread").value(1));

        String body = mvc.perform(get("/api/notifications").header("X-Student-Id", student))
                .andReturn().getResponse().getContentAsString();
        UUID notice = UUID.fromString(body.split("\"id\":\"")[1].split("\"")[0]);

        mvc.perform(post("/api/notifications/" + notice + "/read")
                        .header("X-Student-Id", student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").exists());

        mvc.perform(get("/api/notifications").header("X-Student-Id", student))
                .andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void someoneElsesNoticeAnswersNotFoundRatherThanForbidden() throws Exception {
        announceTo(2);
        UUID mine = enrolled.getFirst();
        String theirs = mvc.perform(get("/api/notifications")
                        .header("X-Student-Id", enrolled.get(1)))
                .andReturn().getResponse().getContentAsString();
        UUID theirNotice = UUID.fromString(theirs.split("\"id\":\"")[1].split("\"")[0]);

        mvc.perform(post("/api/notifications/" + theirNotice + "/read")
                        .header("X-Student-Id", mine))
                .andExpect(status().isNotFound());
    }

    @Test
    void theInboxNeverMentionsAnotherStudent() throws Exception {
        announceTo(2);

        String body = mvc.perform(get("/api/notifications")
                        .header("X-Student-Id", enrolled.getFirst()))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("Databases");
        assertThat(body).doesNotContain(emails.get(1));
        assertThat(body).doesNotContain(enrolled.get(1).toString());
        assertThat(body).doesNotContain(INSTRUCTOR.toString());
    }

    private void announceTo(int studentCount) {
        announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION, aSessionWith(studentCount),
                INSTRUCTOR, "Illness", "Sorry about this", false, false));
    }

    private UUID aSessionWith(int studentCount) {
        UUID termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                LocalDate.of(2026, 6, 5))).getId();
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        for (int n = 1; n <= studentCount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
            enrolled.add(student.getId());
            emails.add(student.getEmail());
        }
        memberships.flush();

        UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        UUID roomId = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        UUID seriesId = allSeries.saveAndFlush(new ClassSeries(courseId, INSTRUCTOR, termId,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), roomId,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        UUID bookingId = bookings.saveAndFlush(new RoomBooking(roomId, start.toInstant(),
                start.plusMinutes(90).toInstant())).getId();
        return sessions.saveAndFlush(new ClassSession(seriesId, INSTRUCTOR, start,
                start.plusMinutes(90), bookingId, SessionStatus.SCHEDULED)).getId();
    }
}
