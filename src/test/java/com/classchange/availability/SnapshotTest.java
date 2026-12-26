package com.classchange.availability;

import java.time.DayOfWeek;
import java.time.DayOfWeek;
import java.time.Duration;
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
import com.classchange.scheduling.AcademicCalendar;
import com.classchange.scheduling.AcademicCalendarRepository;
import com.classchange.scheduling.Building;
import com.classchange.scheduling.BuildingRepository;
import com.classchange.scheduling.BuildingTravel;
import com.classchange.scheduling.BuildingTravelRepository;
import com.classchange.scheduling.InstructorPreference;
import com.classchange.scheduling.InstructorPreferenceRepository;
import com.classchange.scheduling.PreferenceKind;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.DayKind;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBooking;
import com.classchange.scheduling.RoomBookingRepository;
import com.classchange.scheduling.RoomFeature;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionStatus;
import com.classchange.scheduling.SubjectType;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.scheduling.Unavailability;
import com.classchange.scheduling.UnavailabilityRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class SnapshotTest extends AbstractIntegrationTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final LocalDate FRIDAY = MONDAY.plusDays(4);
    private static final LocalTime CLASS_STARTS = LocalTime.of(10, 0);

    @Autowired
    private Snapshots snapshots;

    @Autowired
    private TermRepository terms;

    @Autowired
    private AcademicCalendarRepository calendar;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private ClassSeriesRepository allSeries;

    @Autowired
    private ClassSessionRepository sessions;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private RoomBookingRepository bookings;

    @Autowired
    private UnavailabilityRepository blackouts;

    @Autowired
    private BuildingTravelRepository travelTimes;

    @Autowired
    private InstructorPreferenceRepository leanings;

    @Autowired
    private StudentRepository students;

    @Autowired
    private StudentGroupRepository groups;

    @Autowired
    private GroupMembershipRepository memberships;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID termId;
    private UUID instructor;
    private UUID group;
    private UUID room;
    private UUID series;
    private UUID session;

    @BeforeEach
    void aSeriesOfTwentyStudentsInOneRoom() {
        jdbc.execute("""
                TRUNCATE unavailability, class_session, room_booking, class_series_group,
                    class_series_feature, class_series, course, room, building,
                    academic_calendar, group_membership, student_group, student,
                    building_travel, instructor_preference, term
                    RESTART IDENTITY CASCADE
                """);
        instructor = UUID.randomUUID();
        termId = terms.saveAndFlush(new Term("Spring 2026", SOFIA, MONDAY, MONDAY.plusDays(60),
                LocalTime.of(8, 0), LocalTime.of(20, 0))).getId();
        for (LocalDate day = MONDAY; !day.isAfter(FRIDAY); day = day.plusDays(1)) {
            calendar.save(new AcademicCalendar(termId, day, DayKind.TEACHING));
        }
        calendar.flush();

        StudentGroup theGroup = groups.saveAndFlush(new StudentGroup("CS-2A", termId, 30));
        group = theGroup.getId();
        for (int n = 1; n <= 20; n++) {
            Student student = students.saveAndFlush(new Student("s" + n + "@example.edu"));
            memberships.save(new GroupMembership(student, theGroup, MONDAY, null));
        }
        memberships.flush();

        UUID buildingId = buildings.saveAndFlush(new Building("NORTH")).getId();
        room = rooms.saveAndFlush(new Room("N-101", buildingId, 40, Set.of())).getId();
        UUID courseId = courses.saveAndFlush(new Course("DB101", "Databases")).getId();
        series = allSeries.saveAndFlush(new ClassSeries(courseId, instructor, termId,
                DayOfWeek.MONDAY, CLASS_STARTS, Duration.ofMinutes(90), room,
                new LinkedHashSet<>(Set.of(group)), Set.of())).getId();
        session = aMeetingAt(MONDAY, CLASS_STARTS, SessionStatus.SCHEDULED);
    }

    @Test
    void theDailyLoadCountsWhatTheInstructorTeachesAgainstTheirOwnCeiling() {
        anInstructorAllowed(6);
        aMeetingAt(MONDAY.plusDays(1), LocalTime.of(14, 0), SessionStatus.SCHEDULED);

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.dailyLoad().ceilingSlots()).isEqualTo(24);
        assertThat(snapshot.dailyLoad().taughtSlots()[0]).isEqualTo(6);
        assertThat(snapshot.dailyLoad().taughtSlots()[1]).isEqualTo(6);
        assertThat(snapshot.dailyLoad().taughtSlots()[2]).isZero();
    }

    @Test
    void aClassThatIsNoLongerHappeningIsNotATeachingHourEither() {
        anInstructorAllowed(6);
        aMeetingAt(MONDAY.plusDays(1), LocalTime.of(14, 0), SessionStatus.CANCELLED);

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.dailyLoad().taughtSlots()[1]).isZero();
    }

    @Test
    void anInstructorWithNoRowOfTheirOwnIsLimitedByNothing() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.dailyLoad().ceilingSlots()).isZero();
        assertThat(snapshot.dailyLoad().roomFor(0, SlotGrid.SLOTS_PER_DAY)).isTrue();
    }

    @Test
    void timeBlockedOutIsNotATeachingHourAndDoesNotEatTheCeiling() {
        anInstructorAllowed(6);
        blackout(SubjectType.INSTRUCTOR, instructor, MONDAY.plusDays(1), LocalTime.of(8, 0),
                LocalTime.of(14, 0));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.instructorFree()[1])
                .isNotEqualTo(SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0)));
        assertThat(snapshot.dailyLoad().taughtSlots()[1]).isZero();
    }

    @Test
    void theSnapshotCarriesTheTeachingDaysInOrder() {
        jdbc.update("UPDATE academic_calendar SET kind = 'HOLIDAY' WHERE calendar_date = ?",
                MONDAY.plusDays(2));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.days()).containsExactly(MONDAY, MONDAY.plusDays(1), MONDAY.plusDays(3),
                FRIDAY);
        assertThat(snapshot.campusZone()).isEqualTo(SOFIA);
    }

    @Test
    void theSnapshotRemembersWhereAndWhenTheSessionWas() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.originalRoomId()).isEqualTo(room);
        assertThat(snapshot.originalDate()).isEqualTo(MONDAY);
        assertThat(snapshot.originalStartTime()).isEqualTo(CLASS_STARTS);
        assertThat(snapshot.sessionDuration()).isEqualTo(Duration.ofMinutes(90));
    }

    @Test
    void theHeadcountIsTheDistinctStudentsAndNotTheGroupsNominalSize() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.distinctHeadcount()).isEqualTo(20);
        assertThat(snapshot.groupSizes()).containsEntry(group, 20);
    }

    @Test
    void theInstructorIsFreeWhereTheDayIsOpenAndNothingBlocksHim() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        long openOnMonday = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        long theClass = SlotGrid.between(CLASS_STARTS, LocalTime.of(11, 30));

        assertThat(snapshot.instructorFree()[0]).isEqualTo(openOnMonday & ~theClass);
        assertThat(snapshot.instructorFree()[1]).isEqualTo(openOnMonday);
    }

    @Test
    void aGroupIsFreeWhereTheDayIsOpenAndNothingBlocksIt() {
        blackout(SubjectType.GROUP, group, MONDAY.plusDays(1), LocalTime.of(13, 0),
                LocalTime.of(14, 0));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        assertThat(snapshot.groupFree().get(group)[1])
                .isEqualTo(open & ~SlotGrid.between(LocalTime.of(13, 0), LocalTime.of(14, 0)));
    }

    @Test
    void aRoomIsFreeWhereTheDayIsOpenAndNothingIsBookedInIt() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        long open = SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0));
        RoomSlots only = snapshot.eligibleRooms().getFirst();

        assertThat(only.roomId()).isEqualTo(room);
        assertThat(only.free()[0])
                .isEqualTo(open & ~SlotGrid.between(CLASS_STARTS, LocalTime.of(11, 30)));
        assertThat(only.free()[1]).isEqualTo(open);
    }

    @Test
    void beingBusyOutsideTheTeachingHoursChangesNothing() {
        blackout(SubjectType.INSTRUCTOR, instructor, MONDAY.plusDays(1), LocalTime.of(7, 0),
                LocalTime.of(8, 0));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.instructorFree()[1])
                .isEqualTo(SlotGrid.between(LocalTime.of(8, 0), LocalTime.of(20, 0)));
    }

    @Test
    void onlyRoomsThatFitAndCarryTheRequiredFeaturesAreEligible() {
        UUID buildingId = buildings.findAll().getFirst().getId();
        UUID tooSmall = rooms.saveAndFlush(
                new Room("N-002", buildingId, 10, Set.of(RoomFeature.LAB))).getId();
        UUID withoutTheLab = rooms.saveAndFlush(
                new Room("N-003", buildingId, 50, Set.of())).getId();
        UUID fits = rooms.saveAndFlush(
                new Room("N-004", buildingId, 50, Set.of(RoomFeature.LAB))).getId();
        jdbc.update("INSERT INTO class_series_feature (series_id, feature) VALUES (?, 'LAB')",
                series);

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.eligibleRooms()).extracting(RoomSlots::roomId)
                .containsExactly(fits)
                .doesNotContain(tooSmall, withoutTheLab, room);
        assertThat(snapshot.eligibleRooms().getFirst().features()).containsExactly(Feature.LAB);
        assertThat(snapshot.requiredFeatures()).containsExactly(Feature.LAB);
    }

    @Test
    void anEligibleRoomCarriesWhatTheScorerNeedsToJudgeIt() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);
        RoomSlots only = snapshot.eligibleRooms().getFirst();

        assertThat(only.capacity()).isEqualTo(40);
        assertThat(only.features()).isEmpty();
        assertThat(only.buildingId()).isEqualTo(buildings.findAll().getFirst().getId());
        assertThat(only.free()).hasSize(snapshot.days().size());
    }

    @Test
    void theMasksAllRunOverTheSameDaysInTheSameOrder() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);
        int days = snapshot.days().size();

        assertThat(snapshot.instructorFree()).hasSize(days);
        assertThat(snapshot.calendarOpen()).hasSize(days);
        assertThat(snapshot.periodStarts()).hasSize(days);
        assertThat(snapshot.groupFree().get(group)).hasSize(days);
    }

    @Test
    void anUnknownSessionIsRefusedRatherThanGivingAnEmptySnapshot() {
        assertThat(snapshots.forSession(session, MONDAY, FRIDAY).days()).isNotEmpty();
        assertThatThrownBy(() -> snapshots.forSession(UUID.randomUUID(), MONDAY, FRIDAY))
                .isInstanceOf(com.classchange.scheduling.UnknownSessionException.class);
    }

    @Test
    void whatIsHandedOutCannotBeChangedByWhoeverHoldsIt() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThatThrownBy(() -> snapshot.days().add(MONDAY))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.groupFree().put(UUID.randomUUID(), new long[1]))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.eligibleRooms().add(null))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.requiredFeatures().add(Feature.LAB))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void theOtherGroupsAnAffectedStudentBelongsToComeThrough() {
        Student student = students.findAll().getFirst();
        UUID elsewhere = alsoEnrolled(student, "CS-9A", MONDAY.plusDays(1), LocalTime.of(14, 0));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.studentMemberships())
                .containsEntry(student.getId(), Set.of(elsewhere));
        assertThat(snapshot.otherGroupBusy()).containsKey(elsewhere);
    }

    @Test
    void theGroupBeingMovedIsNeverOneOfTheOtherGroups() {
        Student student = students.findAll().getFirst();
        alsoEnrolled(student, "CS-9B", MONDAY.plusDays(1), LocalTime.of(14, 0));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.studentMemberships().values())
                .isNotEmpty()
                .allSatisfy(elsewhere -> assertThat(elsewhere).doesNotContain(group));
        assertThat(snapshot.otherGroupBusy()).doesNotContainKey(group);
    }

    @Test
    void theOtherGroupsOwnTimetableComesThroughAsTimeTaken() {
        Student student = students.findAll().getFirst();
        UUID elsewhere = alsoEnrolled(student, "CS-9C", MONDAY.plusDays(1), LocalTime.of(14, 0));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        long onTuesday = snapshot.otherGroupBusy().get(elsewhere)[1];
        assertThat(onTuesday)
                .isEqualTo(SlotGrid.between(LocalTime.of(14, 0), LocalTime.of(15, 0)));
        assertThat(snapshot.otherGroupBusy().get(elsewhere)[0]).isZero();
    }

    @Test
    void aMembershipThatRanOutBeforeTheWindowIsNotCarried() {
        Student student = students.findAll().getFirst();
        UUID elsewhere = alsoEnrolled(student, "CS-9D", MONDAY.plusDays(1), LocalTime.of(14, 0));
        jdbc.update("UPDATE group_membership SET valid_from = ?, valid_to = ? WHERE group_id = ?",
                MONDAY.minusDays(30), MONDAY.minusDays(1), elsewhere);

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.studentMemberships()).doesNotContainKey(student.getId());
        assertThat(snapshot.otherGroupBusy()).doesNotContainKey(elsewhere);
    }

    @Test
    void whatTheSnapshotHandsOutAboutOtherGroupsCannotBeChanged() {
        Student student = students.findAll().getFirst();
        alsoEnrolled(student, "CS-9E", MONDAY.plusDays(1), LocalTime.of(14, 0));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThatThrownBy(() -> snapshot.studentMemberships().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.studentMemberships().values().iterator().next()
                .add(UUID.randomUUID()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.otherGroupBusy().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void theSnapshotCarriesWhereEachGroupIsAlreadyExpectedToBe() {
        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        UUID theBuilding = rooms.findById(room).orElseThrow().getBuildingId();
        assertThat(snapshot.groupSessions().get(group))
                .containsExactly(new GroupSession(0, SlotGrid.slotOf(CLASS_STARTS),
                        SlotGrid.slotOf(CLASS_STARTS.plusMinutes(90)), theBuilding));
    }

    @Test
    void aMeetingWithNoRoomBookedIsNowhereToWalkToOrFrom() {
        ZonedDateTime starts = ZonedDateTime.of(MONDAY.plusDays(1), LocalTime.of(14, 0), SOFIA);
        sessions.saveAndFlush(new ClassSession(series, instructor, starts,
                starts.plusMinutes(60), null, SessionStatus.SCHEDULED));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.groupSessions().get(group)).hasSize(1).allSatisfy(held -> {
            assertThat(held.day()).isZero();
            assertThat(held.buildingId()).isNotNull();
        });
        long onTuesday = snapshot.calendarOpen()[1] & ~snapshot.groupFree().get(group)[1];
        assertThat(onTuesday).isNotZero();
    }

    @Test
    void theSnapshotKnowsHowLongTheWalkBetweenTwoBuildingsTakes() {
        UUID north = rooms.findById(room).orElseThrow().getBuildingId();
        UUID south = buildings.saveAndFlush(new Building("FAR-SOUTH")).getId();
        rooms.saveAndFlush(new Room("S-101", south, 40, Set.of()));
        travelTimes.saveAndFlush(new BuildingTravel(north, south, 25));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.travelTimes().between(north, south)).isEqualTo(25);
        assertThat(snapshot.travelTimes().between(north, north)).isZero();
    }

    @Test
    void aRouteNobodyHasMeasuredFallsBackToTheConfiguredGuess() {
        UUID north = rooms.findById(room).orElseThrow().getBuildingId();
        UUID south = buildings.saveAndFlush(new Building("UNMEASURED")).getId();
        rooms.saveAndFlush(new Room("U-101", south, 40, Set.of()));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.travelTimes().between(north, south))
                .isEqualTo(snapshot.travelTimes().unknownRouteMinutes())
                .isPositive();
    }

    @Test
    void theWindowsTheInstructorDeclaredComeThroughAsSlots() {
        leanings.saveAndFlush(new InstructorPreference(instructor, DayOfWeek.MONDAY,
                LocalTime.of(9, 0), LocalTime.of(12, 0), PreferenceKind.PREFERRED));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.instructorPreferences()).containsExactly(new Preference(0,
                SlotGrid.slotOf(LocalTime.of(9, 0)), SlotGrid.slotOf(LocalTime.of(12, 0)),
                Leaning.PREFERRED));
    }

    @Test
    void aWeeklyWindowLandsOnTheDayOfTheWindowAndNoOther() {
        leanings.saveAndFlush(new InstructorPreference(instructor, DayOfWeek.WEDNESDAY,
                LocalTime.of(16, 0), LocalTime.of(20, 0), PreferenceKind.AVOID));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.instructorPreferences())
                .extracting(Preference::day, Preference::leaning)
                .containsExactly(tuple(2, Leaning.AVOID));
    }

    @Test
    void anotherInstructorsWindowsAreNoneOfThisSnapshotsBusiness() {
        leanings.saveAndFlush(new InstructorPreference(UUID.randomUUID(), DayOfWeek.MONDAY,
                LocalTime.of(9, 0), LocalTime.of(12, 0), PreferenceKind.AVOID));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThat(snapshot.instructorPreferences()).isEmpty();
    }

    @Test
    void whatTheSnapshotHandsOutAboutPreferencesCannotBeChanged() {
        leanings.saveAndFlush(new InstructorPreference(instructor, DayOfWeek.MONDAY,
                LocalTime.of(9, 0), LocalTime.of(12, 0), PreferenceKind.PREFERRED));

        AvailabilitySnapshot snapshot = snapshots.forSession(session, MONDAY, FRIDAY);

        assertThatThrownBy(() -> snapshot.instructorPreferences().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private UUID alsoEnrolled(Student student, String code, LocalDate day, LocalTime time) {
        StudentGroup other = groups.saveAndFlush(new StudentGroup(code, termId, 10));
        memberships.saveAndFlush(new GroupMembership(student, other, MONDAY, null));
        UUID elsewhereRoom = rooms.saveAndFlush(new Room(code + "-R",
                buildings.saveAndFlush(new Building("SOUTH-" + code)).getId(), 40, Set.of()))
                .getId();
        UUID courseId = courses.saveAndFlush(new Course(code + "-C", "Elsewhere")).getId();
        UUID elsewhereSeries = allSeries.saveAndFlush(new ClassSeries(courseId, UUID.randomUUID(),
                termId, day.getDayOfWeek(), time, Duration.ofMinutes(60), elsewhereRoom,
                new LinkedHashSet<>(Set.of(other.getId())), Set.of())).getId();
        ZonedDateTime starts = ZonedDateTime.of(day, time, SOFIA);
        UUID booking = bookings.saveAndFlush(new RoomBooking(elsewhereRoom, starts.toInstant(),
                starts.plusMinutes(60).toInstant())).getId();
        sessions.saveAndFlush(new ClassSession(elsewhereSeries, UUID.randomUUID(), starts,
                starts.plusMinutes(60), booking, SessionStatus.SCHEDULED));
        return other.getId();
    }

    private UUID aMeetingAt(LocalDate day, LocalTime time, SessionStatus status) {
        ZonedDateTime start = ZonedDateTime.of(day, time, SOFIA);
        UUID bookingId = bookings.saveAndFlush(new RoomBooking(room, start.toInstant(),
                start.plusMinutes(90).toInstant())).getId();
        return sessions.saveAndFlush(new ClassSession(series, instructor, start,
                start.plusMinutes(90), bookingId, status)).getId();
    }

    private void anInstructorAllowed(int hours) {
        jdbc.update("INSERT INTO instructor (id, email, max_daily_contact_hours) "
                + "VALUES (?, ?, ?)", instructor, instructor + "@example.edu", hours);
    }

    private void blackout(SubjectType type, UUID subject, LocalDate day, LocalTime from,
                          LocalTime to) {
        blackouts.saveAndFlush(new Unavailability(type, subject,
                ZonedDateTime.of(day, from, SOFIA).toInstant(),
                ZonedDateTime.of(day, to, SOFIA).toInstant(), "away"));
    }
}
