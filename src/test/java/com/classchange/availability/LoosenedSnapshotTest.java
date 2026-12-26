package com.classchange.availability;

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
import com.classchange.scheduling.AcademicCalendar;
import com.classchange.scheduling.AcademicCalendarRepository;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.DayKind;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomFeature;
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

class LoosenedSnapshotTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate TERM_START = LocalDate.of(2026, 2, 16);
    private static final LocalDate TERM_END = LocalDate.of(2026, 6, 5);
    private static final Instant WELL_AHEAD = Instant.parse("2026-04-14T07:00:00Z");
    private static final LocalDate FROM = LocalDate.of(2026, 4, 20);

    @Autowired
    private Snapshots snapshots;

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
    private AcademicCalendarRepository calendar;

    @Autowired
    private StudentRepository students;

    @Autowired
    private InstructorRepository instructors;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    private UUID term;
    private UUID bigRoom;
    private UUID smallRoom;

    @BeforeEach
    @AfterEach
    void emptyTheSchema() {
        jdbc.execute("""
                TRUNCATE suppressed_address, notification_delivery, notification,
                         announcement_journal, change_announcement, class_session, class_series_group,
                         class_series_feature, class_series_preferred_feature, class_series,
                         course, room_booking, room_feature,
                         room, building_travel, building, academic_calendar, term,
                         group_membership, student, student_group, instructor
                RESTART IDENTITY CASCADE
                """);
    }

    @Test
    void theEveningOpensOnlyWhenTheTeachingHoursAreStretched() {
        UUID session = aSession(30);

        AvailabilitySnapshot asTimetabled = snapshots.forSession(session, asTimetabled());
        AvailabilitySnapshot intoTheEvening = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(14), 5, true, false, false, false));

        assertThat(lastOpenSlotOf(asTimetabled))
                .isEqualTo(SlotGrid.slotOf(LocalTime.of(20, 0)) - 1);
        assertThat(lastOpenSlotOf(intoTheEvening))
                .isEqualTo(SlotGrid.slotOf(LocalTime.of(21, 30)) - 1);
    }

    @Test
    void stretchingTheEveningLeavesTheMorningWhereItWas() {
        UUID session = aSession(30);

        AvailabilitySnapshot intoTheEvening = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(14), 5, true, false, false, false));

        assertThat(Long.numberOfTrailingZeros(intoTheEvening.calendarOpen()[0]))
                .isEqualTo(SlotGrid.slotOf(LocalTime.of(8, 0)));
    }

    @Test
    void halfLengthHalvesTheSessionAndNothingElse() {
        UUID session = aSession(30);

        AvailabilitySnapshot whole = snapshots.forSession(session, asTimetabled());
        AvailabilitySnapshot halved = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(14), 5, false, true, false, false));

        assertThat(whole.sessionDuration()).isEqualTo(Duration.ofMinutes(90));
        assertThat(halved.sessionDuration()).isEqualTo(Duration.ofMinutes(45));
        assertThat(halved.days()).isEqualTo(whole.days());
    }

    @Test
    void aRoomTooSmallForEveryoneQualifiesOnlyOnceThoseWhoCannotComeAreDiscounted() {
        UUID session = aSessionWhereTenCannotCome();

        AvailabilitySnapshot asTimetabled = snapshots.forSession(session, asTimetabled());
        AvailabilitySnapshot forThoseWhoCanCome = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(14), 5, false, false, true, false));

        assertThat(roomIdsOf(asTimetabled)).containsExactly(bigRoom);
        assertThat(roomIdsOf(forThoseWhoCanCome)).contains(bigRoom, smallRoom);
    }

    @Test
    void theWindowIsCappedToTheNumberOfTeachingDaysAskedFor() {
        UUID session = aSession(30);

        AvailabilitySnapshot three = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(28), 3, false, false, false, false));
        AvailabilitySnapshot ten = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(28), 10, false, false, false, false));

        assertThat(three.days()).hasSize(3);
        assertThat(ten.days()).hasSize(10);
        assertThat(three.days()).isEqualTo(ten.days().subList(0, 3));
    }

    @Test
    void askingForMoreTeachingDaysThanTheWindowHoldsGivesWhatThereIs() {
        UUID session = aSession(30);

        AvailabilitySnapshot asked = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(6), 30, false, false, false, false));

        assertThat(asked.days()).hasSize(5).allSatisfy(day ->
                assertThat(day.getDayOfWeek()).isNotIn(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY));
    }

    @Test
    void aRoomWithoutAPreferredFittingQualifiesOnlyWhenThePreferredOnesAreDropped() {
        UUID session = aSession(20, 0, Set.of(RoomFeature.PROJECTOR), Set.of(),
                Set.of(RoomFeature.PROJECTOR));

        AvailabilitySnapshot asTimetabled = snapshots.forSession(session, asTimetabled());
        AvailabilitySnapshot onlyRequired = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(14), 5, false, false, false, true));

        assertThat(roomIdsOf(asTimetabled)).containsExactly(bigRoom);
        assertThat(roomIdsOf(onlyRequired)).contains(bigRoom, smallRoom);
    }

    @Test
    void aRequiredFittingOutlivesTheRungThatDropsThePreferredOnes() {
        UUID session = aSession(20, 0, Set.of(RoomFeature.LAB), Set.of(RoomFeature.LAB),
                Set.of());

        AvailabilitySnapshot onlyRequired = snapshots.forSession(session,
                new SearchTerms(FROM, FROM.plusDays(14), 5, false, false, false, true));

        assertThat(roomIdsOf(onlyRequired)).containsExactly(bigRoom);
        assertThat(onlyRequired.requiredFeatures()).containsExactly(Feature.LAB);
    }

    private static SearchTerms asTimetabled() {
        return SearchTerms.asTimetabled(FROM, FROM.plusDays(14), 5);
    }

    private static int lastOpenSlotOf(AvailabilitySnapshot snapshot) {
        return 63 - Long.numberOfLeadingZeros(snapshot.calendarOpen()[0]);
    }

    private static Set<UUID> roomIdsOf(AvailabilitySnapshot snapshot) {
        Set<UUID> ids = new LinkedHashSet<>();
        snapshot.eligibleRooms().forEach(room -> ids.add(room.roomId()));
        return ids;
    }

    private UUID aSession(int headcount) {
        return aSession(headcount, 0);
    }

    private UUID aSessionWhereTenCannotCome() {
        return aSession(30, 10);
    }

    private UUID aSession(int headcount, int alsoElsewhere) {
        return aSession(headcount, alsoElsewhere, Set.of(), Set.of(), Set.of());
    }

    private UUID aSession(int headcount, int alsoElsewhere, Set<RoomFeature> inTheBigRoom,
                          Set<RoomFeature> required, Set<RoomFeature> preferred) {
        UUID instructor = instructors
                .saveAndFlush(new Instructor("teacher@example.edu", 6)).getId();
        term = terms.saveAndFlush(new Term("Spring 2026", SOFIA, TERM_START, TERM_END)).getId();
        UUID building = buildings.saveAndFlush(new Building("NORTH")).getId();
        bigRoom = rooms.saveAndFlush(new Room("N-101", building, 40, inTheBigRoom)).getId();
        smallRoom = rooms.saveAndFlush(new Room("N-102", building, 25, Set.of())).getId();
        for (LocalDate day = TERM_START; !day.isAfter(TERM_END); day = day.plusDays(1)) {
            calendar.save(new AcademicCalendar(term, day,
                    day.getDayOfWeek().getValue() <= 5 ? DayKind.TEACHING : DayKind.CLOSURE));
        }
        calendar.flush();

        StudentGroup group = groups.saveAndFlush(new StudentGroup("CS-2A", term, headcount));
        StudentGroup society = alsoElsewhere == 0 ? null
                : groups.saveAndFlush(new StudentGroup("CHOIR", term, alsoElsewhere));
        for (int n = 1; n <= headcount; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.saveAndFlush(new GroupMembership(student, group, TERM_START, null));
            if (n <= alsoElsewhere) {
                memberships.saveAndFlush(new GroupMembership(student, society, TERM_START, null));
            }
        }
        memberships.flush();

        Course course = courses.saveAndFlush(new Course("DB1", "Databases"));
        ClassSeries taught = new ClassSeries(course.getId(), instructor, term,
                DayOfWeek.TUESDAY, LocalTime.of(10, 0), Duration.ofMinutes(90), bigRoom,
                new LinkedHashSet<>(Set.of(group.getId())), required);
        taught.prefers(preferred);
        UUID series = allSeries.saveAndFlush(taught).getId();
        ZonedDateTime start = WELL_AHEAD.atZone(SOFIA);
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), null, SessionStatus.SCHEDULED)).getId();
    }
}
