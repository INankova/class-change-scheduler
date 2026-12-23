package com.classchange.scheduling;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional
class RoomEligibilityTest extends AbstractIntegrationTest {

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID north() {
        return buildings.saveAndFlush(new Building("N" + UUID.randomUUID().toString().substring(0, 6))).getId();
    }

    @Test
    void aRoomThatSeatsNobodyIsRefusedBeforeItReachesTheDatabase() {
        assertThatThrownBy(() -> new Room("B-204", north(), 0, Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theDatabaseAlsoRefusesItWhenSomethingBypassesTheConstructor() {
        UUID building = north();

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO room (id, code, building_id, capacity) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), "B-000", building, 0))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void requiringTwoFeaturesExcludesARoomThatHasOnlyOne() {
        UUID building = north();
        rooms.saveAndFlush(new Room("LAB-1", building, 60, Set.of(RoomFeature.LAB, RoomFeature.PROJECTOR)));
        rooms.saveAndFlush(new Room("LAB-2", building, 60, Set.of(RoomFeature.LAB)));

        List<Room> eligible = rooms.findEligible(56, Set.of(RoomFeature.LAB, RoomFeature.PROJECTOR));

        assertThat(eligible).extracting(Room::getCode).containsExactly("LAB-1");
    }

    @Test
    void aRoomWithMoreFeaturesThanAskedForStillQualifies() {
        UUID building = north();
        rooms.saveAndFlush(new Room("RICH", building, 60,
                Set.of(RoomFeature.LAB, RoomFeature.PROJECTOR, RoomFeature.ACCESSIBLE)));

        assertThat(rooms.findEligible(56, Set.of(RoomFeature.LAB, RoomFeature.PROJECTOR)))
                .extracting(Room::getCode)
                .containsExactly("RICH");
    }

    @Test
    void aRoomTooSmallIsExcludedEvenWithEveryFeature() {
        UUID building = north();
        rooms.saveAndFlush(new Room("SMALL", building, 20, Set.of(RoomFeature.LAB, RoomFeature.PROJECTOR)));

        assertThat(rooms.findEligible(56, Set.of(RoomFeature.LAB))).isEmpty();
    }

    @Test
    void requiringNothingStillReturnsRoomsThatHaveNoFeaturesAtAll() {
        UUID building = north();
        rooms.saveAndFlush(new Room("PLAIN", building, 80, Set.of()));

        assertThat(rooms.findEligible(56, Set.of())).extracting(Room::getCode).contains("PLAIN");
    }

    @Test
    void theTightestFitComesFirst() {
        UUID building = north();
        rooms.saveAndFlush(new Room("HALL", building, 200, Set.of(RoomFeature.PROJECTOR)));
        rooms.saveAndFlush(new Room("SNUG", building, 60, Set.of(RoomFeature.PROJECTOR)));

        assertThat(rooms.findEligible(56, Set.of(RoomFeature.PROJECTOR)))
                .extracting(Room::getCode)
                .containsExactly("SNUG", "HALL");
    }
}
