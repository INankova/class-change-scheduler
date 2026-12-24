package com.classchange.availability;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.classchange.scheduling.RoomFeature;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SnapshotVocabularyTest {

    @Test
    void everyRoomFeatureOfTheScheduleHasAWordInTheSnapshotsOwnVocabulary() {
        Set<String> scheduled = Arrays.stream(RoomFeature.values()).map(Enum::name)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> spoken = Arrays.stream(Feature.values()).map(Enum::name)
                .collect(java.util.stream.Collectors.toSet());

        assertThat(spoken).isEqualTo(scheduled);
    }

    @Test
    void nothingTheSnapshotHandsOutComesFromTheScheduleModule() {
        List<String> borrowed = Stream.of(AvailabilitySnapshot.class, RoomSlots.class, OpenDays.class)
                .flatMap(record -> Arrays.stream(record.getRecordComponents()))
                .filter(component -> namesAScheduleType(component))
                .map(component -> component.getDeclaringRecord().getSimpleName() + "."
                        + component.getName() + " is a " + component.getGenericType())
                .toList();

        assertThat(borrowed).isEmpty();
    }

    private static boolean namesAScheduleType(RecordComponent component) {
        return component.getGenericType().getTypeName().contains("com.classchange.scheduling");
    }
}
