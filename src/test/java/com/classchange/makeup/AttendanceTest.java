package com.classchange.makeup;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.RoomSlots;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.TravelTimes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttendanceTest {

    private static final ZoneId SOFIA = ZoneId.of("Europe/Sofia");
    private static final LocalDate MONDAY = LocalDate.of(2026, 3, 2);
    private static final UUID CHOIR = UUID.randomUUID();
    private static final UUID STATISTICS = UUID.randomUUID();
    private static final UUID ROOM = UUID.randomUUID();
    private static final UUID BUILDING = UUID.randomUUID();

    @Test
    void aSlotNobodyIsBusyDuringKeepsNobodyAway() {
        Attendance attendance = Attendance.of(aSnapshotWhere(Map.of()), at(10, 0));

        assertThat(attendance.canCome()).isEqualTo(3);
        assertThat(attendance.headcount()).isEqualTo(3);
        assertThat(attendance.keptAwayBy()).isEmpty();
    }

    @Test
    void everyStudentKeptAwayIsNamedAlongsideTheGroupThatKeepsThemAway() {
        UUID singer = UUID.randomUUID();
        AvailabilitySnapshot snapshot = aSnapshotWhere(Map.of(singer, Set.of(CHOIR)));

        Attendance attendance = Attendance.of(snapshot, at(10, 0));

        assertThat(attendance.canCome()).isEqualTo(2);
        assertThat(attendance.keptAwayBy()).containsExactly(Map.entry(singer, Set.of(CHOIR)));
    }

    @Test
    void aStudentTwoOfWhoseGroupsClashIsNamedWithBoth() {
        UUID busiest = UUID.randomUUID();
        AvailabilitySnapshot snapshot = aSnapshotWhere(
                Map.of(busiest, Set.of(CHOIR, STATISTICS)));

        Attendance attendance = Attendance.of(snapshot, at(10, 0));

        assertThat(attendance.keptAwayBy().get(busiest)).containsExactlyInAnyOrder(CHOIR,
                STATISTICS);
    }

    @Test
    void theCountNeverDisagreesWithTheNamesBecauseOneWalkProducesBoth() {
        UUID singer = UUID.randomUUID();
        AvailabilitySnapshot snapshot = aSnapshotWhere(Map.of(singer, Set.of(CHOIR)));

        assertThat(SubScores.whoCanCome(snapshot, candidate(10, 0)))
                .isEqualTo(Attendance.of(snapshot, at(10, 0)).canCome());
    }

    @Test
    void anAttendanceWhoseCountAndNamesDisagreeIsRefused() {
        assertThatThrownBy(() -> new Attendance(3, 3, Map.of(UUID.randomUUID(), Set.of(CHOIR))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("the count and the names disagree");
    }

    private static Sitting at(int hour, int minute) {
        return new Sitting.Once(candidate(hour, minute));
    }

    private static Candidate candidate(int hour, int minute) {
        return new Candidate(MONDAY, SlotGrid.slotOf(LocalTime.of(hour, minute)), ROOM);
    }

    private static AvailabilitySnapshot aSnapshotWhere(Map<UUID, Set<UUID>> elsewhere) {
        Map<UUID, Set<UUID>> memberships = new LinkedHashMap<>(elsewhere);
        while (memberships.size() < 3) {
            memberships.put(UUID.randomUUID(), Set.of());
        }
        Map<UUID, long[]> busy = new LinkedHashMap<>();
        busy.put(CHOIR, allDay());
        busy.put(STATISTICS, allDay());
        return new AvailabilitySnapshot(SOFIA, List.of(MONDAY), Duration.ofMinutes(90),
                memberships.size(), Set.of(), ROOM, MONDAY, LocalTime.of(10, 0),
                free(), free(), halfHours(), Map.of(UUID.randomUUID(), free()),
                Map.of(), memberships, busy, Map.of(), TravelTimes.assuming(10),
                List.of(), List.of(new RoomSlots(ROOM, BUILDING, 40, Set.of(), free())));
    }

    private static long[] free() {
        return new long[] { SlotGrid.between(LocalTime.of(7, 0), LocalTime.of(22, 0)) };
    }

    private static long[] halfHours() {
        return new long[] { SlotGrid.everyHalfHour() };
    }

    private static long[] allDay() {
        return new long[] { SlotGrid.between(LocalTime.of(7, 0), LocalTime.of(22, 0)) };
    }
}
