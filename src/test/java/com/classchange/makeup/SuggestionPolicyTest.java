package com.classchange.makeup;

import java.util.EnumMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class SuggestionPolicyTest {

    @Test
    void aWeightingThatAddsUpToOneIsAccepted() {
        assertThatCode(() -> policyWith(balanced())).doesNotThrowAnyException();
        assertThat(policyWith(balanced()).weights().values().stream()
                .mapToDouble(Double::doubleValue).sum()).isCloseTo(1.0, within(1e-9));
    }

    @Test
    void aWeightingThatDoesNotAddUpToOneIsRefusedRatherThanNormalised() {
        Map<Criterion, Double> halved = balanced();
        halved.replaceAll((criterion, weight) -> weight / 2);

        assertThatThrownBy(() -> policyWith(halved))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("0.5");
    }

    @Test
    void aWeightingThatIsOneTypoOverIsRefusedToo() {
        Map<Criterion, Double> slightlyOff = balanced();
        slightlyOff.put(Criterion.TRAVEL, 0.05);

        assertThatThrownBy(() -> policyWith(slightlyOff))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRoundingErrorTooSmallToMatterIsTolerated() {
        Map<Criterion, Double> rounded = balanced();
        rounded.put(Criterion.TRAVEL, 0.04 + 1e-12);

        assertThatCode(() -> policyWith(rounded)).doesNotThrowAnyException();
    }

    @Test
    void aWeightingThatForgetsACriterionIsRefused() {
        Map<Criterion, Double> incomplete = balanced();
        incomplete.remove(Criterion.TRAVEL);
        incomplete.put(Criterion.ATTENDANCE, 0.36);

        assertThatThrownBy(() -> policyWith(incomplete))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("TRAVEL");
    }

    @Test
    void aWeightOutsideTheUnitRangeIsRefused() {
        Map<Criterion, Double> negative = balanced();
        negative.put(Criterion.TRAVEL, -0.04);
        negative.put(Criterion.ATTENDANCE, 0.40);

        assertThatThrownBy(() -> policyWith(negative))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("TRAVEL");
    }

    @Test
    void anAttendanceFloorOutsideTheUnitRangeIsRefused() {
        assertThatThrownBy(() -> new SuggestionPolicy(1, Preset.BALANCED, balanced(), 1.5, 6.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1.5");
    }

    @Test
    void aDayWithNoComfortableHoursAtAllIsRefused() {
        assertThatThrownBy(() -> new SuggestionPolicy(1, Preset.BALANCED, balanced(), 0.85, 0.0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aPolicyWithoutAVersionIsRefusedBecauseItCouldNeverBeExplainedLater() {
        assertThatThrownBy(() -> new SuggestionPolicy(0, Preset.BALANCED, balanced(), 0.85, 6.0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whatThePolicyHandsOutCannotBeChanged() {
        SuggestionPolicy policy = policyWith(balanced());

        assertThatThrownBy(() -> policy.weights().put(Criterion.TRAVEL, 0.0))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static SuggestionPolicy policyWith(Map<Criterion, Double> weights) {
        return new SuggestionPolicy(1, Preset.BALANCED, weights, 0.85, 6.0);
    }

    private static Map<Criterion, Double> balanced() {
        Map<Criterion, Double> weights = new EnumMap<>(Criterion.class);
        weights.put(Criterion.ATTENDANCE, 0.32);
        weights.put(Criterion.RECENCY, 0.18);
        weights.put(Criterion.ADJACENCY, 0.14);
        weights.put(Criterion.TIME_OF_DAY, 0.10);
        weights.put(Criterion.ROOM_FIT, 0.08);
        weights.put(Criterion.INSTRUCTOR_PREFERENCE, 0.08);
        weights.put(Criterion.LOAD_BALANCE, 0.06);
        weights.put(Criterion.TRAVEL, 0.04);
        return weights;
    }
}
