package com.classchange.scheduling;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BuildingTravelMatrixTest {

    private static final int PESSIMISTIC = 20;
    private static final UUID NORTH = UUID.randomUUID();
    private static final UUID SOUTH = UUID.randomUUID();
    private static final UUID ANNEXE = UUID.randomUUID();

    @Test
    void anUnknownPairCostsThePessimisticDefaultRatherThanNothing() {
        BuildingTravelMatrix matrix = BuildingTravelMatrix.of(List.of(), PESSIMISTIC);

        assertThat(matrix.minutesBetween(NORTH, SOUTH)).isEqualTo(PESSIMISTIC);
    }

    @Test
    void aKnownPairCostsWhatTheMatrixSays() {
        BuildingTravelMatrix matrix = BuildingTravelMatrix.of(
                List.of(new BuildingTravel(NORTH, SOUTH, 7)), PESSIMISTIC);

        assertThat(matrix.minutesBetween(NORTH, SOUTH)).isEqualTo(7);
    }

    @Test
    void aMissingReturnLegIsStillUnknownEvenWhenTheOutboundLegIsKnown() {
        BuildingTravelMatrix matrix = BuildingTravelMatrix.of(
                List.of(new BuildingTravel(NORTH, SOUTH, 7)), PESSIMISTIC);

        assertThat(matrix.minutesBetween(SOUTH, NORTH)).isEqualTo(PESSIMISTIC);
    }

    @Test
    void stayingInTheSameBuildingIsFreeRatherThanPessimistic() {
        BuildingTravelMatrix matrix = BuildingTravelMatrix.of(List.of(), PESSIMISTIC);

        assertThat(matrix.minutesBetween(ANNEXE, ANNEXE)).isZero();
    }

    @Test
    void aBuildingLargeEnoughToNeedWalkingTimeCanSaySo() {
        BuildingTravelMatrix matrix = BuildingTravelMatrix.of(
                List.of(new BuildingTravel(ANNEXE, ANNEXE, 5)), PESSIMISTIC);

        assertThat(matrix.minutesBetween(ANNEXE, ANNEXE)).isEqualTo(5);
    }

    @Test
    void aDefaultOfZeroIsRefusedBecauseItWouldMeanTeleportation() {
        assertThatThrownBy(() -> BuildingTravelMatrix.of(List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
