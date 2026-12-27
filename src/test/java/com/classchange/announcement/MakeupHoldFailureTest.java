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
import java.time.Clock;
import com.classchange.makeup.proposal.Proposals;
import com.classchange.scheduling.AffectedStudentsService;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBookingService;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@Import(MakeupHoldFailureTest.OneSessionNobodyCanResolve.class)
class MakeupHoldFailureTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");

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
        OneSessionNobodyCanResolve.broken = null;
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
    void oneAnnouncementThatCannotBeReleasedDoesNotHoldBackTheRest() {
        ChangeAnnouncement doomed = heldAnnouncementFor(WELL_AHEAD);
        ChangeAnnouncement healthy = heldAnnouncementFor(WELL_AHEAD.plus(Duration.ofDays(7)));
        OneSessionNobodyCanResolve.broken = doomed.getId();

        testClock.advance(Duration.ofMinutes(31));

        assertThat(hold.releaseWhatIsDue()).containsExactly(healthy.getId());
        assertThat(stored.findById(healthy.getId()).orElseThrow().getStatus())
                .isEqualTo(AnnouncementStatus.NOTIFIED);
        assertThat(stored.findById(doomed.getId()).orElseThrow().getStatus())
                .isEqualTo(AnnouncementStatus.AWAITING_MAKEUP);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification WHERE announcement_id = ?",
                Integer.class, doomed.getId())).isZero();
    }

    @Test
    void theNextSweepPicksUpWhatFailedBefore() {
        ChangeAnnouncement doomed = heldAnnouncementFor(WELL_AHEAD);
        OneSessionNobodyCanResolve.broken = doomed.getId();
        testClock.advance(Duration.ofMinutes(31));
        assertThat(hold.releaseWhatIsDue()).isEmpty();

        OneSessionNobodyCanResolve.broken = null;

        assertThat(hold.releaseWhatIsDue()).containsExactly(doomed.getId());
    }

    private ChangeAnnouncement heldAnnouncementFor(Instant startsAt) {
        return announcements.announce(AnnounceChange.of(ChangeType.CANCELLATION,
                aSessionWith(startsAt), instructor, "Illness", null, true, false));
    }

    private UUID aSessionWith(Instant startsAt) {
        if (instructor == null) {
            instructor = instructors.saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
            term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START,
                    LocalDate.of(2026, 6, 5))).getId();
            UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
            room = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        }
        long tag = startsAt.getEpochSecond();
        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-" + tag, term, 30));
        Student student = students.saveAndFlush(new Student("s" + tag + "@example.edu"));
        memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
        memberships.flush();

        Course course = courses.saveAndFlush(new Course("DB" + tag, "Databases"));
        UUID series = allSeries.saveAndFlush(new ClassSeries(course.getId(), instructor, term,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group.getId())), Set.of())).getId();

        ZonedDateTime start = startsAt.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }

    static class FailsAfterWriting extends AnnouncementService {

        FailsAfterWriting(AffectedStudentsService affected, ClassSessionRepository sessions,
                          ChangeAnnouncementRepository announcements,
                          ApplicationEventPublisher events, RoomRepository rooms,
                          RoomBookingService bookings, Proposals proposals, Journal journal,
                          WhoseClassItIs whose, Clock clock, Duration makeupHold,
                          Duration remindAgainAfter) {
            super(affected, sessions, announcements, events, rooms, bookings, proposals, journal,
                    whose, clock, makeupHold, remindAgainAfter);
        }

        @Override
        void releaseHeld(UUID announcementId) {
            super.releaseHeld(announcementId);
            if (announcementId.equals(OneSessionNobodyCanResolve.broken)) {
                throw new IllegalStateException("something went wrong after the write");
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class OneSessionNobodyCanResolve {

        static UUID broken;

        @Bean
        @Primary
        AnnouncementService unreliableRelease(AffectedStudentsService affected,
                ClassSessionRepository sessions, ChangeAnnouncementRepository announcements,
                ApplicationEventPublisher events, RoomRepository rooms,
                RoomBookingService bookings, Proposals proposals, Journal journal,
                WhoseClassItIs whose, Clock clock,
                @Value("${classchange.notification.makeup-hold}") Duration makeupHold,
                @Value("${classchange.notification.reminder-min-interval}")
                Duration remindAgainAfter) {
            return new FailsAfterWriting(affected, sessions, announcements, events, rooms,
                    bookings, proposals, journal, whose, clock, makeupHold, remindAgainAfter);
        }
    }
}
