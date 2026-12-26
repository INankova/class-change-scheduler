package com.classchange.makeup;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.DailyLoad;
import com.classchange.availability.Feature;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SlotFinderTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);
    private static final LocalTime OPENS = LocalTime.of(8, 0);
    private static final LocalTime CLOSES = LocalTime.of(20, 0);
    private static final Duration NINETY_MINUTES = Duration.ofMinutes(90);
    private static final Duration SIX_HOURS = Duration.ofHours(6);
    private static final Instant LONG_AGO = ZonedDateTime.of(MONDAY.minusDays(7), OPENS, SOFIA)
            .toInstant();

    @Test
    void everyBoundaryStartWithRoomForTheWholeSessionIsOffered() {
        List<Candidate> found = SlotFinder.find(aDay().build(), LONG_AGO);

        assertThat(found).isNotEmpty();
        assertThat(found).allSatisfy(candidate -> {
            assertThat(candidate.date()).isEqualTo(MONDAY);
            assertThat(candidate.startSlot() % 2).isZero();
        });
        assertThat(startTimesOf(found)).startsWith(LocalTime.of(8, 0), LocalTime.of(8, 30))
                .endsWith(LocalTime.of(18, 30));
    }

    @Test
    void aStartOffAPeriodBoundaryIsNeverOffered() {
        List<Candidate> found = SlotFinder.find(aDay().build(), LONG_AGO);

        assertThat(startTimesOf(found)).doesNotContain(LocalTime.of(8, 15), LocalTime.of(9, 45));
        assertThat(SlotFinder.find(aDay().build(), LONG_AGO, Set.of(Blocker.PERIOD_BOUNDARY)))
                .extracting(Candidate::startSlot)
                .contains(SlotGrid.slotOf(LocalTime.of(8, 15)));
    }

    @Test
    void aSessionThatWouldRunPastTheCloseOfTeachingIsNotAStart() {
        List<Candidate> found = SlotFinder.find(aDay().build(), LONG_AGO);

        assertThat(startTimesOf(found)).contains(LocalTime.of(18, 30))
                .doesNotContain(LocalTime.of(19, 0), LocalTime.of(19, 30));
    }

    @Test
    void aDayThatIsNotOpenOffersNothing() {
        AvailabilitySnapshot closed = aDay().open(0L).build();

        assertThat(SlotFinder.find(aDay().build(), LONG_AGO)).isNotEmpty();
        assertThat(SlotFinder.find(closed, LONG_AGO)).isEmpty();
    }

    @Test
    void whatTheInstructorIsAlreadyDoingRemovesStarts() {
        AvailabilitySnapshot busy = aDay()
                .instructorBusy(LocalTime.of(10, 0), LocalTime.of(12, 0))
                .build();

        assertThat(startTimesOf(SlotFinder.find(aDay().build(), LONG_AGO)))
                .contains(LocalTime.of(10, 0), LocalTime.of(9, 0));
        assertThat(startTimesOf(SlotFinder.find(busy, LONG_AGO)))
                .doesNotContain(LocalTime.of(9, 0), LocalTime.of(10, 0), LocalTime.of(11, 0))
                .contains(LocalTime.of(8, 0), LocalTime.of(12, 0));
    }

    @Test
    void everyAffectedGroupHasToBeFreeNotJustOne() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        AvailabilitySnapshot clash = aDay()
                .group(first, busyBetween(LocalTime.of(10, 0), LocalTime.of(11, 30)))
                .group(second, busyBetween(LocalTime.of(14, 0), LocalTime.of(15, 30)))
                .build();

        List<LocalTime> starts = startTimesOf(SlotFinder.find(clash, LONG_AGO));

        assertThat(starts).doesNotContain(LocalTime.of(10, 0), LocalTime.of(14, 0))
                .contains(LocalTime.of(8, 0), LocalTime.of(12, 0), LocalTime.of(16, 0));
    }

    @Test
    void aStartWithNoFreeRoomIsNotOffered() {
        AvailabilitySnapshot oneBookedRoom = aDay()
                .room(40, busyBetween(LocalTime.of(10, 0), LocalTime.of(12, 0)))
                .build();

        assertThat(startTimesOf(SlotFinder.find(oneBookedRoom, LONG_AGO)))
                .doesNotContain(LocalTime.of(10, 0), LocalTime.of(11, 0))
                .contains(LocalTime.of(8, 0), LocalTime.of(12, 0));
    }

    @Test
    void withNoEligibleRoomAtAllNothingIsOffered() {
        assertThat(SlotFinder.find(aDay().build(), LONG_AGO)).isNotEmpty();
        assertThat(SlotFinder.find(aDay().noRooms().build(), LONG_AGO)).isEmpty();
    }

    @Test
    void theRoomOfferedIsTheTightestOneThatIsFree() {
        UUID snug = UUID.randomUUID();
        UUID hall = UUID.randomUUID();
        AvailabilitySnapshot two = aDay().noRooms()
                .room(hall, 200, 0L)
                .room(snug, 45, 0L)
                .build();

        assertThat(SlotFinder.find(two, LONG_AGO))
                .extracting(Candidate::roomId)
                .containsOnly(snug);
    }

    @Test
    void theTightestRoomIsFoundWhateverOrderTheRoomsArriveIn() {
        UUID snug = UUID.randomUUID();
        UUID hall = UUID.randomUUID();
        AvailabilitySnapshot tightFirst = aDay().noRooms()
                .room(snug, 45, 0L).room(hall, 200, 0L).build();
        AvailabilitySnapshot tightLast = aDay().noRooms()
                .room(hall, 200, 0L).room(snug, 45, 0L).build();

        assertThat(SlotFinder.find(tightFirst, LONG_AGO)).extracting(Candidate::roomId)
                .containsOnly(snug);
        assertThat(SlotFinder.find(tightLast, LONG_AGO)).extracting(Candidate::roomId)
                .containsOnly(snug);
    }

    @Test
    void theTightestRoomIsChosenPerStartAndNotOncePerDay() {
        UUID snug = UUID.randomUUID();
        UUID hall = UUID.randomUUID();
        AvailabilitySnapshot two = aDay().noRooms()
                .room(snug, 45, busyBetween(LocalTime.of(10, 0), LocalTime.of(12, 0)))
                .room(hall, 200, 0L)
                .build();

        Map<LocalTime, UUID> offered = new LinkedHashMap<>();
        SlotFinder.find(two, LONG_AGO)
                .forEach(candidate -> offered.put(timeOf(candidate), candidate.roomId()));

        assertThat(offered).containsEntry(LocalTime.of(8, 30), snug)
                .containsEntry(LocalTime.of(9, 0), hall)
                .containsEntry(LocalTime.of(12, 0), snug);
    }

    @Test
    void aRoomHasToBeFreeForTheWholeSessionAndNotJustItsFirstSlot() {
        UUID only = UUID.randomUUID();
        AvailabilitySnapshot snapshot = aDay().noRooms()
                .room(only, 45, busyBetween(LocalTime.of(10, 0), LocalTime.of(10, 15)))
                .build();

        assertThat(startTimesOf(SlotFinder.find(snapshot, LONG_AGO)))
                .contains(LocalTime.of(8, 0), LocalTime.of(10, 30))
                .doesNotContain(LocalTime.of(9, 0), LocalTime.of(9, 30), LocalTime.of(10, 0));
    }

    @Test
    void aStartTooSoonToGiveNoticeIsNotOffered() {
        Instant tenOClock = ZonedDateTime.of(MONDAY, LocalTime.of(10, 0), SOFIA).toInstant();

        List<LocalTime> starts = startTimesOf(SlotFinder.find(aDay().build(), tenOClock));

        assertThat(starts).doesNotContain(LocalTime.of(8, 0), LocalTime.of(9, 30))
                .startsWith(LocalTime.of(10, 0));
    }

    @Test
    void aStartIsOfferedAtTheDeadlineItselfButNotASecondEarlier() {
        Instant onTheHour = ZonedDateTime.of(MONDAY, LocalTime.of(10, 0), SOFIA).toInstant();

        assertThat(startTimesOf(SlotFinder.find(aDay().build(), onTheHour)))
                .startsWith(LocalTime.of(10, 0));
        assertThat(startTimesOf(SlotFinder.find(aDay().build(), onTheHour.plusSeconds(1))))
                .startsWith(LocalTime.of(10, 30))
                .doesNotContain(LocalTime.of(10, 0));
    }

    @Test
    void theNoticeDeadlineIsReadInTheCampusZoneAndNotTheMachines() {
        AvailabilitySnapshot elsewhere = aDay().zone(ZoneId.of("America/New_York")).build();
        Instant tenInSofia = ZonedDateTime.of(MONDAY, LocalTime.of(10, 0), SOFIA).toInstant();

        assertThat(startTimesOf(SlotFinder.find(aDay().build(), tenInSofia)))
                .startsWith(LocalTime.of(10, 0));
        assertThat(startTimesOf(SlotFinder.find(elsewhere, tenInSofia)))
                .startsWith(LocalTime.of(8, 0));
    }

    @Test
    void ignoringOneConstraintBringsBackOnlyWhatItWasBlocking() {
        AvailabilitySnapshot busy = aDay()
                .instructorBusy(LocalTime.of(10, 0), LocalTime.of(12, 0))
                .build();

        List<LocalTime> withHim = startTimesOf(SlotFinder.find(busy, LONG_AGO));
        List<LocalTime> withoutHim = startTimesOf(
                SlotFinder.find(busy, LONG_AGO, Set.of(Blocker.INSTRUCTOR)));

        assertThat(withoutHim).containsAll(withHim)
                .contains(LocalTime.of(10, 0), LocalTime.of(11, 0))
                .hasSizeGreaterThan(withHim.size());
        assertThat(startTimesOf(SlotFinder.find(busy, LONG_AGO, Set.of(Blocker.ROOM))))
                .isEqualTo(withHim);
    }

    @Test
    void theSameSnapshotAlwaysGivesTheSameAnswerInTheSameOrder() {
        AvailabilitySnapshot snapshot = aDay()
                .group(UUID.randomUUID(), busyBetween(LocalTime.of(9, 0), LocalTime.of(10, 0)))
                .room(60, 0L)
                .build();

        List<Candidate> once = SlotFinder.find(snapshot, LONG_AGO);
        List<Candidate> twice = SlotFinder.find(snapshot, LONG_AGO);

        assertThat(once).isNotEmpty();
        assertThat(twice).isEqualTo(once);
        assertThat(once).isSortedAccordingTo((left, right) -> {
            int byDate = left.date().compareTo(right.date());
            return byDate != 0 ? byDate : Integer.compare(left.startSlot(), right.startSlot());
        });
    }

    @Test
    void daysComeBackInOrderAndEachOneIsJudgedOnItsOwnMasks() {
        AvailabilitySnapshot week = aWeek()
                .instructorBusyOn(1, LocalTime.of(8, 0), CLOSES)
                .build();

        List<LocalDate> dates = SlotFinder.find(week, LONG_AGO).stream()
                .map(Candidate::date).distinct().toList();

        assertThat(dates).containsExactly(MONDAY, MONDAY.plusDays(2));
    }

    @Test
    void aCandidateCarriesTheTimeItStartsAndNotJustTheSlot() {
        Candidate first = SlotFinder.find(aDay().build(), LONG_AGO).getFirst();

        assertThat(first.startSlot()).isEqualTo(SlotGrid.slotOf(LocalTime.of(8, 0)));
        assertThat(SlotGrid.timeOf(first.startSlot())).isEqualTo(LocalTime.of(8, 0));
    }

    @Test
    void ignoringTheRoomWhenThereIsNoneAtAllStillShowsWhatElseWouldFit() {
        AvailabilitySnapshot noRooms = aDay().noRooms()
                .instructorBusy(LocalTime.of(10, 0), LocalTime.of(12, 0))
                .build();

        assertThat(SlotFinder.find(noRooms, LONG_AGO)).isEmpty();

        List<Candidate> withoutTheRoomRule = SlotFinder.find(noRooms, LONG_AGO,
                Set.of(Blocker.ROOM));

        assertThat(startTimesOf(withoutTheRoomRule))
                .contains(LocalTime.of(8, 0))
                .doesNotContain(LocalTime.of(10, 0));
        assertThat(withoutTheRoomRule).allSatisfy(candidate ->
                assertThat(candidate.roomId()).isNull());
    }

    @Test
    void noRuleIgnoredEverOffersATimeOutsideTheTeachingDay() {
        AvailabilitySnapshot snapshot = aDay().build();
        Set<Blocker> everything = Set.of(Blocker.values());

        List<LocalTime> starts = startTimesOf(SlotFinder.find(snapshot, LONG_AGO, everything));

        assertThat(starts).isNotEmpty()
                .doesNotContain(LocalTime.of(7, 0), LocalTime.of(7, 45), LocalTime.of(19, 0))
                .startsWith(LocalTime.of(8, 0));
    }

    @Test
    void ignoringTheGroupsBringsBackWhatTheyWereBlocking() {
        UUID clashing = UUID.randomUUID();
        AvailabilitySnapshot snapshot = aDay()
                .group(clashing, busyBetween(LocalTime.of(10, 0), LocalTime.of(11, 30)))
                .build();

        assertThat(startTimesOf(SlotFinder.find(snapshot, LONG_AGO)))
                .doesNotContain(LocalTime.of(10, 0));
        assertThat(startTimesOf(SlotFinder.find(snapshot, LONG_AGO, Set.of(Blocker.GROUPS))))
                .contains(LocalTime.of(10, 0));
    }

    @Test
    void ignoringTheNoticeBringsBackTheStartsItHadCutOff() {
        Instant tenOClock = ZonedDateTime.of(MONDAY, LocalTime.of(10, 0), SOFIA).toInstant();

        assertThat(startTimesOf(SlotFinder.find(aDay().build(), tenOClock)))
                .doesNotContain(LocalTime.of(8, 0));
        assertThat(startTimesOf(SlotFinder.find(aDay().build(), tenOClock, Set.of(Blocker.NOTICE))))
                .contains(LocalTime.of(8, 0));
    }

    private static List<LocalTime> startTimesOf(List<Candidate> candidates) {
        return candidates.stream().map(SlotFinderTest::timeOf).distinct().toList();
    }

    private static LocalTime timeOf(Candidate candidate) {
        return SlotGrid.timeOf(candidate.startSlot());
    }

    private static long busyBetween(LocalTime from, LocalTime to) {
        return SlotGrid.between(from, to);
    }

    @Test
    void aDayAlreadyAtTheInstructorsCeilingOffersNothing() {
        AvailabilitySnapshot full = aDay()
                .ceilingOf(SIX_HOURS)
                .alreadyTeaching(0, SIX_HOURS)
                .build();

        assertThat(SlotFinder.find(full, LONG_AGO)).isEmpty();
        assertThat(SlotFinder.find(aDay().build(), LONG_AGO)).isNotEmpty();
    }

    @Test
    void aDayWithExactlyEnoughRoomLeftStillOffersTheHour() {
        AvailabilitySnapshot justEnough = aDay()
                .ceilingOf(SIX_HOURS)
                .alreadyTeaching(0, SIX_HOURS.minus(NINETY_MINUTES))
                .build();
        AvailabilitySnapshot aQuarterTooMuch = aDay()
                .ceilingOf(SIX_HOURS)
                .alreadyTeaching(0, SIX_HOURS.minus(NINETY_MINUTES).plusMinutes(15))
                .build();

        assertThat(SlotFinder.find(justEnough, LONG_AGO)).isNotEmpty();
        assertThat(SlotFinder.find(aQuarterTooMuch, LONG_AGO)).isEmpty();
    }

    @Test
    void onlyTheDayThatIsFullLosesItsHours() {
        AvailabilitySnapshot week = aWeek()
                .ceilingOf(SIX_HOURS)
                .alreadyTeaching(1, SIX_HOURS)
                .build();

        assertThat(SlotFinder.find(week, LONG_AGO))
                .extracting(Candidate::date)
                .contains(MONDAY, MONDAY.plusDays(2))
                .doesNotContain(MONDAY.plusDays(1));
    }

    @Test
    void aFullDayCanBeIgnoredLikeAnyOtherBlocker() {
        AvailabilitySnapshot full = aDay()
                .ceilingOf(SIX_HOURS)
                .alreadyTeaching(0, SIX_HOURS)
                .build();

        assertThat(SlotFinder.find(full, LONG_AGO, Set.of(Blocker.DAY_FULL))).isNotEmpty();
    }

    @Test
    void aTimetableWithNoCeilingIsNeverLimitedByOne() {
        AvailabilitySnapshot noCeiling = aDay()
                .alreadyTeaching(0, Duration.ofHours(12))
                .build();

        assertThat(SlotFinder.find(noCeiling, LONG_AGO)).isNotEmpty();
    }

    private static Fixture aDay() {
        return new Fixture(1);
    }

    private static Fixture aWeek() {
        return new Fixture(3);
    }

    private static final class Fixture {

        private final int dayCount;
        private ZoneId zone = SOFIA;
        private Long openOverride;
        private final Map<Integer, Long> instructorBusy = new LinkedHashMap<>();
        private final Map<UUID, Long> groups = new LinkedHashMap<>();
        private final List<RoomSlots> rooms = new ArrayList<>();
        private final Map<Integer, Duration> taughtOn = new LinkedHashMap<>();
        private Duration ceiling;
        private boolean defaultRoom = true;

        private Fixture(int dayCount) {
            this.dayCount = dayCount;
        }

        Fixture zone(ZoneId other) {
            zone = other;
            return this;
        }

        Fixture open(long mask) {
            openOverride = mask;
            return this;
        }

        Fixture instructorBusy(LocalTime from, LocalTime to) {
            return instructorBusyOn(0, from, to);
        }

        Fixture instructorBusyOn(int day, LocalTime from, LocalTime to) {
            instructorBusy.merge(day, busyBetween(from, to), (a, b) -> a | b);
            return this;
        }

        Fixture ceilingOf(Duration mostInADay) {
            ceiling = mostInADay;
            return this;
        }

        Fixture alreadyTeaching(int day, Duration taught) {
            taughtOn.put(day, taught);
            return this;
        }

        Fixture group(UUID id, long busy) {
            groups.put(id, busy);
            return this;
        }

        Fixture noRooms() {
            defaultRoom = false;
            rooms.clear();
            return this;
        }

        Fixture room(int capacity, long busy) {
            return room(UUID.randomUUID(), capacity, busy);
        }

        Fixture room(UUID id, int capacity, long busy) {
            defaultRoom = false;
            long[] free = new long[dayCount];
            for (int day = 0; day < dayCount; day++) {
                free[day] = openMask() & ~busy;
            }
            rooms.add(new RoomSlots(id, UUID.randomUUID(), capacity, Set.<Feature>of(), free));
            return this;
        }

        private long openMask() {
            return openOverride != null ? openOverride : SlotGrid.between(OPENS, CLOSES);
        }

        AvailabilitySnapshot build() {
            List<LocalDate> days = new ArrayList<>();
            for (int day = 0; day < dayCount; day++) {
                days.add(MONDAY.plusDays(day));
            }
            long[] open = new long[dayCount];
            long[] boundaries = new long[dayCount];
            long[] instructorFree = new long[dayCount];
            for (int day = 0; day < dayCount; day++) {
                open[day] = openMask();
                boundaries[day] = SlotGrid.everyHalfHour();
                instructorFree[day] = open[day] & ~instructorBusy.getOrDefault(day, 0L);
            }
            Map<UUID, long[]> groupFree = new LinkedHashMap<>();
            Map<UUID, Integer> sizes = new LinkedHashMap<>();
            groups.forEach((id, busy) -> {
                long[] free = new long[dayCount];
                for (int day = 0; day < dayCount; day++) {
                    free[day] = open[day] & ~busy;
                }
                groupFree.put(id, free);
                sizes.put(id, 20);
            });
            if (defaultRoom) {
                room(40, 0L);
            }
            int[] taught = new int[dayCount];
            for (int day = 0; day < dayCount; day++) {
                Duration held = taughtOn.getOrDefault(day, Duration.ZERO);
                taught[day] = held.isZero() ? 0 : SlotGrid.slotsFor(held);
            }
            DailyLoad load = ceiling == null ? DailyLoad.noCeiling()
                    : new DailyLoad(taught, SlotGrid.slotsFor(ceiling));
            return new AvailabilitySnapshot(zone, days, NINETY_MINUTES, 20, Set.of(),
                    UUID.randomUUID(), MONDAY.minusDays(7), LocalTime.of(10, 0),
                    instructorFree, open, boundaries, groupFree, sizes, Map.of(), Map.of(),
                    Map.of(), TravelTimes.assuming(20), List.of(), rooms, load);
        }
    }
}
