package com.classchange.scheduling.importer;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import com.classchange.scheduling.BuildingTravel;
import com.classchange.scheduling.BuildingTravelRepository;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.Course;
import com.classchange.scheduling.CourseRepository;
import com.classchange.scheduling.DayKind;
import com.classchange.scheduling.MaterializationConflict;
import com.classchange.scheduling.MaterializationResult;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBookingRepository;
import com.classchange.scheduling.RoomBookingService;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.SessionMaterializationService;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import tools.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
public class TermImporter {

    private final ObjectMapper json;
    private final TermRepository terms;
    private final AcademicCalendarRepository calendar;
    private final BuildingRepository buildings;
    private final BuildingTravelRepository travel;
    private final RoomRepository rooms;
    private final InstructorRepository instructors;
    private final StudentRepository students;
    private final StudentGroupRepository groups;
    private final GroupMembershipRepository memberships;
    private final CourseRepository courses;
    private final ClassSeriesRepository allSeries;
    private final ClassSessionRepository sessions;
    private final RoomBookingService bookings;
    private final RoomBookingRepository roomBookings;
    private final SessionMaterializationService materialization;

    TermImporter(ObjectMapper json, TermRepository terms, AcademicCalendarRepository calendar,
                 BuildingRepository buildings, BuildingTravelRepository travel, RoomRepository rooms,
                 InstructorRepository instructors, StudentRepository students, StudentGroupRepository groups,
                 GroupMembershipRepository memberships, CourseRepository courses,
                 ClassSeriesRepository allSeries, ClassSessionRepository sessions,
                 RoomBookingService bookings, RoomBookingRepository roomBookings,
                 SessionMaterializationService materialization) {
        this.json = json;
        this.terms = terms;
        this.calendar = calendar;
        this.buildings = buildings;
        this.travel = travel;
        this.rooms = rooms;
        this.instructors = instructors;
        this.students = students;
        this.groups = groups;
        this.memberships = memberships;
        this.courses = courses;
        this.allSeries = allSeries;
        this.sessions = sessions;
        this.bookings = bookings;
        this.roomBookings = roomBookings;
        this.materialization = materialization;
    }

    public ImportReport importFrom(String classpathResource) {
        TermFixture fixture = read(classpathResource);
        validate(classpathResource, fixture);

        Term term = term(fixture.term());
        fillCalendar(term, fixture.term());
        Map<String, UUID> buildingIds = buildings(fixture.buildings());
        travel(fixture.travel(), buildingIds);
        Map<String, UUID> roomIds = rooms(fixture.rooms(), buildingIds);
        Map<String, UUID> instructorIds = instructors(fixture.instructors());
        Map<String, StudentGroup> groupsByCode = groups(fixture.groups(), term);
        enrol(fixture, groupsByCode, term);
        Map<String, UUID> courseIds = courses(fixture.courses());
        externalBookings(fixture.externalBookings(), roomIds, term);

        List<MaterializationConflict> conflicts =
                series(fixture.series(), term, courseIds, instructorIds, roomIds, groupsByCode);

        return new ImportReport(term.getId(), buildingIds.size(), roomIds.size(), instructorIds.size(),
                groupsByCode.size(), (int) students.count(), courseIds.size(), fixture.series().size(),
                countSessions(), conflicts);
    }

    private TermFixture read(String classpathResource) {
        try (InputStream in = new ClassPathResource(classpathResource).getInputStream()) {
            return json.readValue(in, TermFixture.class);
        } catch (IOException e) {
            throw new IllegalArgumentException("cannot read fixture " + classpathResource, e);
        }
    }

    private static void validate(String resource, TermFixture fixture) {
        List<String> problems = new ArrayList<>();
        Set<String> buildingCodes = Set.copyOf(fixture.buildings());
        Set<String> roomCodes = new HashSet<>();
        Set<String> groupCodes = new HashSet<>();

        for (TermFixture.RoomSpec room : fixture.rooms()) {
            roomCodes.add(room.code());
            if (!buildingCodes.contains(room.building())) {
                problems.add("room " + room.code() + " sits in unknown building " + room.building());
            }
        }
        for (TermFixture.GroupSpec group : fixture.groups()) {
            groupCodes.add(group.code());
        }
        for (TermFixture.TravelSpec leg : fixture.travel()) {
            if (!buildingCodes.contains(leg.from()) || !buildingCodes.contains(leg.to())) {
                problems.add("travel leg " + leg.from() + " to " + leg.to() + " names an unknown building");
            }
        }
        Set<String> courseCodes = new HashSet<>();
        for (TermFixture.CourseSpec course : fixture.courses()) {
            courseCodes.add(course.code());
        }
        Set<String> instructorEmails = new HashSet<>();
        for (TermFixture.InstructorSpec instructor : fixture.instructors()) {
            instructorEmails.add(instructor.email());
        }
        for (TermFixture.SeriesSpec series : fixture.series()) {
            if (!courseCodes.contains(series.course())) {
                problems.add("series names unknown course " + series.course());
            }
            if (!instructorEmails.contains(series.instructor())) {
                problems.add("series names unknown instructor " + series.instructor());
            }
            if (series.room() != null && !roomCodes.contains(series.room())) {
                problems.add("series names unknown room " + series.room());
            }
            for (String group : series.groups()) {
                if (!groupCodes.contains(group)) {
                    problems.add("series names unknown group " + group);
                }
            }
        }
        for (TermFixture.ExternalBookingSpec booking : fixture.externalBookings()) {
            if (!roomCodes.contains(booking.room())) {
                problems.add("external booking names unknown room " + booking.room());
            }
        }
        for (TermFixture.SharedSpec shared : fixture.shared()) {
            for (String group : shared.groups()) {
                if (!groupCodes.contains(group)) {
                    problems.add("shared cohort names unknown group " + group);
                }
            }
        }
        for (LocalDate holiday : fixture.term().holidays()) {
            if (holiday.isBefore(fixture.term().startDate()) || holiday.isAfter(fixture.term().endDate())) {
                problems.add("holiday " + holiday + " falls outside the term");
            }
        }
        if (!problems.isEmpty()) {
            throw new ImportValidationException(resource, problems);
        }
    }

    private Term term(TermFixture.TermSpec spec) {
        return terms.findByName(spec.name()).orElseGet(() -> terms.saveAndFlush(
                new Term(spec.name(), ZoneId.of(spec.zoneId()), spec.startDate(), spec.endDate())));
    }

    private void fillCalendar(Term term, TermFixture.TermSpec spec) {
        if (calendar.existsByTermId(term.getId())) {
            return;
        }
        Set<LocalDate> holidays = Set.copyOf(spec.holidays());
        List<AcademicCalendar> days = new ArrayList<>();
        for (LocalDate date = term.getStartDate(); !date.isAfter(term.getEndDate()); date = date.plusDays(1)) {
            DayKind kind;
            if (holidays.contains(date)) {
                kind = DayKind.HOLIDAY;
            } else if (date.getDayOfWeek().getValue() >= 6) {
                kind = DayKind.CLOSURE;
            } else {
                kind = DayKind.TEACHING;
            }
            days.add(new AcademicCalendar(term.getId(), date, kind));
        }
        calendar.saveAllAndFlush(days);
    }

    private Map<String, UUID> buildings(List<String> codes) {
        Map<String, UUID> byCode = new LinkedHashMap<>();
        for (String code : codes) {
            byCode.put(code, buildings.findByCode(code)
                    .orElseGet(() -> buildings.saveAndFlush(new Building(code))).getId());
        }
        return byCode;
    }

    private void travel(List<TermFixture.TravelSpec> legs, Map<String, UUID> buildingIds) {
        for (TermFixture.TravelSpec leg : legs) {
            UUID from = buildingIds.get(leg.from());
            UUID to = buildingIds.get(leg.to());
            if (travel.findByFromBuildingIdAndToBuildingId(from, to).isEmpty()) {
                travel.saveAndFlush(new BuildingTravel(from, to, leg.minutes()));
            }
        }
    }

    private Map<String, UUID> rooms(List<TermFixture.RoomSpec> specs, Map<String, UUID> buildingIds) {
        Map<String, UUID> byCode = new LinkedHashMap<>();
        for (TermFixture.RoomSpec spec : specs) {
            UUID building = buildingIds.get(spec.building());
            byCode.put(spec.code(), rooms.findByBuildingIdAndCode(building, spec.code())
                    .orElseGet(() -> rooms.saveAndFlush(
                            new Room(spec.code(), building, spec.capacity(), spec.features())))
                    .getId());
        }
        return byCode;
    }

    private Map<String, UUID> instructors(List<TermFixture.InstructorSpec> specs) {
        Map<String, UUID> byEmail = new LinkedHashMap<>();
        for (TermFixture.InstructorSpec spec : specs) {
            byEmail.put(spec.email(), instructors.findByEmail(spec.email())
                    .orElseGet(() -> instructors.saveAndFlush(
                            new Instructor(spec.email(), spec.maxDailyContactHours())))
                    .getId());
        }
        return byEmail;
    }

    private Map<String, StudentGroup> groups(List<TermFixture.GroupSpec> specs, Term term) {
        Map<String, StudentGroup> byCode = new LinkedHashMap<>();
        for (TermFixture.GroupSpec spec : specs) {
            byCode.put(spec.code(), groups.findByTermIdAndCode(term.getId(), spec.code())
                    .orElseGet(() -> groups.saveAndFlush(
                            new StudentGroup(spec.code(), term.getId(), spec.size()))));
        }
        return byCode;
    }

    private void enrol(TermFixture fixture, Map<String, StudentGroup> groupsByCode, Term term) {
        Map<String, Integer> sharedPerGroup = new HashMap<>();
        for (int i = 0; i < fixture.shared().size(); i++) {
            TermFixture.SharedSpec shared = fixture.shared().get(i);
            for (int n = 1; n <= shared.count(); n++) {
                Student student = student("sh" + i + "-" + n + "@example.edu",
                        String.join("/", shared.groups()) + " " + n);
                for (String code : shared.groups()) {
                    join(student, groupsByCode.get(code), term);
                }
            }
            for (String code : shared.groups()) {
                sharedPerGroup.merge(code, shared.count(), Integer::sum);
            }
        }
        for (TermFixture.GroupSpec spec : fixture.groups()) {
            int exclusive = spec.size() - sharedPerGroup.getOrDefault(spec.code(), 0);
            for (int n = 1; n <= exclusive; n++) {
                Student student = student(spec.code().toLowerCase() + "-" + n + "@example.edu",
                        spec.code() + " " + n);
                join(student, groupsByCode.get(spec.code()), term);
            }
        }
    }

    private Student student(String email, String displayName) {
        return students.findByEmail(email)
                .orElseGet(() -> students.saveAndFlush(new Student(email, displayName)));
    }

    private void join(Student student, StudentGroup group, Term term) {
        if (!memberships.existsByStudent_IdAndGroup_Id(student.getId(), group.getId())) {
            memberships.saveAndFlush(new GroupMembership(student, group, term.getStartDate(), null));
        }
    }

    private Map<String, UUID> courses(List<TermFixture.CourseSpec> specs) {
        Map<String, UUID> byCode = new LinkedHashMap<>();
        for (TermFixture.CourseSpec spec : specs) {
            byCode.put(spec.code(), courses.findByCode(spec.code())
                    .orElseGet(() -> courses.saveAndFlush(new Course(spec.code(), spec.title())))
                    .getId());
        }
        return byCode;
    }

    private void externalBookings(List<TermFixture.ExternalBookingSpec> specs, Map<String, UUID> roomIds,
                                  Term term) {
        for (TermFixture.ExternalBookingSpec spec : specs) {
            UUID room = roomIds.get(spec.room());
            ZonedDateTime start = LocalDateTime.of(spec.date(), spec.startTime()).atZone(term.getCampusZone());
            if (roomBookings.findByRoomIdAndStartsAt(room, start.toInstant()).isPresent()) {
                continue;
            }
            bookings.book(room, start.toInstant(), start.plusMinutes(spec.durationMinutes()).toInstant());
        }
    }

    private List<MaterializationConflict> series(List<TermFixture.SeriesSpec> specs, Term term,
                                                 Map<String, UUID> courseIds, Map<String, UUID> instructorIds,
                                                 Map<String, UUID> roomIds,
                                                 Map<String, StudentGroup> groupsByCode) {
        List<MaterializationConflict> conflicts = new ArrayList<>();
        for (TermFixture.SeriesSpec spec : specs) {
            UUID courseId = courseIds.get(spec.course());
            if (allSeries.findByTermIdAndCourseIdAndDayOfWeekAndLocalStartTime(
                    term.getId(), courseId, spec.dayOfWeek(), spec.startTime()).isPresent()) {
                continue;
            }
            Set<UUID> groupIds = new HashSet<>();
            for (String code : spec.groups()) {
                groupIds.add(groupsByCode.get(code).getId());
            }
            ClassSeries series = new ClassSeries(courseId,
                    instructorIds.get(spec.instructor()), term.getId(), spec.dayOfWeek(), spec.startTime(),
                    Duration.ofMinutes(spec.durationMinutes()), roomIds.get(spec.room()), groupIds,
                    spec.requiredFeatures());
            series.prefers(spec.preferredFeatures());
            ClassSeries created = allSeries.saveAndFlush(series);
            MaterializationResult result = materialization.materialize(created.getId());
            conflicts.addAll(result.conflicts());
        }
        return conflicts;
    }

    private int countSessions() {
        return (int) sessions.count();
    }
}
