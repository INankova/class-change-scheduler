package com.classchange.availability;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.scheduling.AffectedAudience;
import com.classchange.scheduling.AffectedGroup;
import com.classchange.scheduling.AffectedStudent;
import com.classchange.scheduling.AffectedStudentsService;
import com.classchange.scheduling.BuildingTravelMatrix;
import com.classchange.scheduling.BuildingTravelService;
import com.classchange.scheduling.ClassSeries;
import com.classchange.scheduling.ClassSeriesRepository;
import com.classchange.scheduling.ClassSession;
import com.classchange.scheduling.InstructorPreference;
import com.classchange.scheduling.InstructorPreferenceRepository;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.ContactHours;
import com.classchange.scheduling.Room;
import com.classchange.scheduling.RoomBooking;
import com.classchange.scheduling.RoomBookingRepository;
import com.classchange.scheduling.RoomFeature;
import com.classchange.scheduling.RoomRepository;
import com.classchange.scheduling.Term;
import com.classchange.scheduling.TermRepository;
import com.classchange.scheduling.UnknownSessionException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Snapshots {

    private static final LocalTime INTO_THE_EVENING = LocalTime.of(21, 30);

    private final ClassSessionRepository sessions;
    private final ClassSeriesRepository allSeries;
    private final TermRepository terms;
    private final RoomRepository rooms;
    private final RoomBookingRepository bookings;
    private final AffectedStudentsService affected;
    private final TeachingHours hours;
    private final Occupancy occupancy;
    private final BuildingTravelService travel;
    private final InstructorPreferenceRepository preferences;
    private final ContactHours contactHours;

    Snapshots(ClassSessionRepository sessions, ClassSeriesRepository allSeries,
              TermRepository terms, RoomRepository rooms, RoomBookingRepository bookings,
              AffectedStudentsService affected, TeachingHours hours, Occupancy occupancy,
              BuildingTravelService travel, InstructorPreferenceRepository preferences,
              ContactHours contactHours) {
        this.sessions = sessions;
        this.allSeries = allSeries;
        this.terms = terms;
        this.rooms = rooms;
        this.bookings = bookings;
        this.affected = affected;
        this.hours = hours;
        this.occupancy = occupancy;
        this.travel = travel;
        this.preferences = preferences;
        this.contactHours = contactHours;
    }

    @Transactional(readOnly = true)
    public ZoneId campusZoneOf(UUID sessionId) {
        ClassSession session = sessions.findById(sessionId)
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        ClassSeries series = allSeries.findById(session.getSeriesId())
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        return terms.findById(series.getTermId())
                .orElseThrow(() -> new UnknownSessionException(sessionId)).getCampusZone();
    }

    @Transactional(readOnly = true)
    public AvailabilitySnapshot forSession(UUID sessionId, LocalDate from, LocalDate to) {
        return forSession(sessionId, SearchTerms.asTimetabled(from, to, Integer.MAX_VALUE));
    }

    @Transactional(readOnly = true)
    public AvailabilitySnapshot forSession(UUID sessionId, SearchTerms searching) {
        ClassSession session = sessions.findById(sessionId)
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        ClassSeries series = allSeries.findById(session.getSeriesId())
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        Term term = terms.findById(series.getTermId())
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        ZoneId zone = term.getCampusZone();

        AffectedAudience audience = affected.forSession(sessionId);
        OpenDays open = onlyTheFirst(hours.inWindow(series.getTermId(), searching.from(),
                searching.to(), searching.intoTheEvening() ? INTO_THE_EVENING : LocalTime.MIN),
                searching.atMostTeachingDays());
        List<LocalDate> days = open.days();

        Set<UUID> groupIds = new LinkedHashSet<>();
        Map<UUID, Integer> groupSizes = new LinkedHashMap<>();
        for (AffectedGroup affectedGroup : audience.groups()) {
            groupIds.add(affectedGroup.groupId());
            groupSizes.put(affectedGroup.groupId(), affectedGroup.memberCount());
        }

        Map<UUID, Set<UUID>> elsewhere = days.isEmpty() ? Map.of()
                : affected.secondaryGroupsOf(
                        audience.students().stream().map(AffectedStudent::studentId).toList(),
                        groupIds, days.getFirst(), days.getLast());

        Duration duration = searching.halfLength()
                ? series.getDuration().dividedBy(2) : series.getDuration();
        Set<Feature> required = featuresOf(series.getRequiredFeatures());
        List<Room> eligible = rooms.findEligible(
                searching.onlyThoseWhoCanCome() ? whoCouldStillCome(audience, elsewhere)
                        : audience.distinctCount(),
                whatTheRoomsMustHave(series, searching));

        long[] instructorBusy = occupancy
                .instructorsBusy(Set.of(session.getInstructorId()), days, zone)
                .get(session.getInstructorId());
        long[] instructorTeaching = occupancy
                .instructorsTeaching(Set.of(session.getInstructorId()), days, zone)
                .get(session.getInstructorId());
        Map<UUID, long[]> groupBusy = occupancy.groupsBusy(groupIds, days, zone);
        Map<UUID, long[]> roomBusy = occupancy.roomsBusy(
                eligible.stream().map(Room::getId).toList(), days, zone);

        Map<UUID, long[]> groupFree = new LinkedHashMap<>();
        groupBusy.forEach((id, busy) -> groupFree.put(id, freeWithin(open.calendarOpen(), busy)));

        Set<UUID> otherGroupIds = new LinkedHashSet<>();
        elsewhere.values().forEach(otherGroupIds::addAll);
        Map<UUID, long[]> otherGroupBusy = occupancy.groupsBusy(otherGroupIds, days, zone);
        Map<UUID, List<GroupSession>> groupSessions =
                occupancy.groupMeetings(groupIds, days, zone);
        TravelTimes travelTimes = travelTimesOf(eligible, groupSessions);
        List<Preference> leanings = preferencesOf(session.getInstructorId(), days);

        List<RoomSlots> eligibleRooms = new ArrayList<>();
        for (Room candidate : eligible) {
            eligibleRooms.add(new RoomSlots(candidate.getId(), candidate.getBuildingId(),
                    candidate.getCapacity(), featuresOf(candidate.getFeatures()),
                    freeWithin(open.calendarOpen(), roomBusy.get(candidate.getId()))));
        }

        return new AvailabilitySnapshot(zone, days, duration,
                audience.distinctCount(), required, roomOf(session), session.getLocalDate(),
                session.getLocalStartTime(), freeWithin(open.calendarOpen(), instructorBusy),
                open.calendarOpen(), open.periodStarts(), groupFree, groupSizes,
                elsewhere, otherGroupBusy, groupSessions, travelTimes, leanings, eligibleRooms,
                dayLoadOf(instructorTeaching,
                        contactHours.mostInADayFor(session.getInstructorId())));
    }

    private static DailyLoad dayLoadOf(long[] teaching, Duration mostInADay) {
        if (mostInADay.isZero()) {
            return DailyLoad.noCeiling();
        }
        int[] taught = new int[teaching.length];
        for (int day = 0; day < teaching.length; day++) {
            taught[day] = Long.bitCount(teaching[day]);
        }
        return new DailyLoad(taught, SlotGrid.slotsFor(mostInADay));
    }

    private static Set<RoomFeature> whatTheRoomsMustHave(ClassSeries series,
                                                         SearchTerms searching) {
        if (searching.onlyRequiredFeatures()) {
            return series.getRequiredFeatures();
        }
        Set<RoomFeature> wanted = new LinkedHashSet<>(series.getRequiredFeatures());
        wanted.addAll(series.getPreferredFeatures());
        return wanted;
    }

    private static int whoCouldStillCome(AffectedAudience audience,
                                         Map<UUID, Set<UUID>> elsewhere) {
        int couldClash = 0;
        for (Set<UUID> secondary : elsewhere.values()) {
            if (!secondary.isEmpty()) {
                couldClash++;
            }
        }
        return Math.max(1, audience.distinctCount() - couldClash);
    }

    private static OpenDays onlyTheFirst(OpenDays open, int atMost) {
        if (open.days().size() <= atMost) {
            return open;
        }
        return new OpenDays(open.days().subList(0, atMost),
                Arrays.copyOf(open.calendarOpen(), atMost),
                Arrays.copyOf(open.periodStarts(), atMost));
    }

    private List<Preference> preferencesOf(UUID instructorId, List<LocalDate> days) {
        List<InstructorPreference> declared = preferences.findByInstructorId(instructorId);
        List<Preference> leanings = new ArrayList<>();
        for (int day = 0; day < days.size(); day++) {
            for (InstructorPreference window : declared) {
                if (window.getDayOfWeek() != days.get(day).getDayOfWeek()) {
                    continue;
                }
                leanings.add(new Preference(day,
                        SlotGrid.slotOf(window.getFromLocalTime()),
                        SlotGrid.slotOf(window.getToLocalTime()),
                        Leaning.valueOf(window.getKind().name())));
            }
        }
        return leanings;
    }

    private TravelTimes travelTimesOf(List<Room> eligible,
                                      Map<UUID, List<GroupSession>> groupSessions) {
        Set<UUID> involved = new LinkedHashSet<>();
        eligible.forEach(candidate -> involved.add(candidate.getBuildingId()));
        groupSessions.values().forEach(held ->
                held.forEach(meeting -> involved.add(meeting.buildingId())));

        BuildingTravelMatrix matrix = travel.load();
        Map<UUID, Map<UUID, Integer>> minutes = new LinkedHashMap<>();
        for (UUID from : involved) {
            Map<UUID, Integer> leg = new LinkedHashMap<>();
            for (UUID to : involved) {
                leg.put(to, matrix.minutesBetween(from, to));
            }
            minutes.put(from, leg);
        }
        return new TravelTimes(minutes, matrix.getUnknownRouteMinutes());
    }

    private UUID roomOf(ClassSession session) {
        return session.getRoomBookingId() == null
                ? null
                : bookings.findById(session.getRoomBookingId())
                        .map(RoomBooking::getRoomId)
                        .orElse(null);
    }

    private static long[] freeWithin(long[] calendarOpen, long[] busy) {
        long[] free = new long[calendarOpen.length];
        for (int day = 0; day < free.length; day++) {
            free[day] = calendarOpen[day] & ~busy[day];
        }
        return free;
    }

    private static Set<Feature> featuresOf(Set<RoomFeature> scheduled) {
        Set<Feature> translated = new LinkedHashSet<>();
        for (RoomFeature feature : scheduled) {
            translated.add(Feature.valueOf(feature.name()));
        }
        return translated;
    }
}
