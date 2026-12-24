package com.classchange.makeup;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;

import com.classchange.makeup.policy.Policies;
import com.classchange.makeup.policy.StoredPolicy;
import com.classchange.makeup.policy.StoredPolicyRepository;
import com.classchange.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

@Transactional
class PolicyTest extends AbstractIntegrationTest {

    private static final double PRECISELY = 1e-9;

    @Autowired
    private Policies policies;

    @Autowired
    private StoredPolicyRepository stored;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void allFourPresetsAreSeededAndEachAddsUpToOne() {
        for (Preset preset : Preset.values()) {
            SuggestionPolicy policy = policies.current(preset);

            assertThat(policy.preset()).isEqualTo(preset);
            assertThat(policy.version()).isOne();
            assertThat(policy.weights().values().stream().mapToDouble(Double::doubleValue).sum())
                    .as("%s", preset).isCloseTo(1.0, within(PRECISELY));
        }
    }

    @Test
    void theBalancedPresetIsTheOneTheDesignDocumentSpellsOut() {
        Map<Criterion, Double> weights = policies.current(Preset.BALANCED).weights();

        assertThat(weights).containsExactlyInAnyOrderEntriesOf(Map.of(
                Criterion.ATTENDANCE, 0.32, Criterion.RECENCY, 0.18,
                Criterion.ADJACENCY, 0.14, Criterion.TIME_OF_DAY, 0.10,
                Criterion.ROOM_FIT, 0.08, Criterion.INSTRUCTOR_PREFERENCE, 0.08,
                Criterion.LOAD_BALANCE, 0.06, Criterion.TRAVEL, 0.04));
    }

    @Test
    void theAttendancePresetRaisesTheFloorAndTheRestLeaveItWhereItWas() {
        assertThat(policies.current(Preset.BEST_ATTENDANCE).attendanceFloor())
                .isCloseTo(0.95, within(PRECISELY));
        assertThat(policies.current(Preset.BALANCED).attendanceFloor())
                .isCloseTo(0.85, within(PRECISELY));
    }

    @Test
    void howManyHoursAreComfortableComesFromThePolicyAndNotFromTheCode() {
        assertThat(policies.current(Preset.BALANCED).comfortableHoursADay())
                .isCloseTo(6.0, within(PRECISELY));
    }

    @Test
    void theNewestVersionOfAPresetIsTheOneInForce() {
        Map<Criterion, BigDecimal> everythingOnAttendance = new EnumMap<>(Criterion.class);
        for (Criterion criterion : Criterion.values()) {
            everythingOnAttendance.put(criterion, criterion == Criterion.ATTENDANCE
                    ? new BigDecimal("1.000000") : new BigDecimal("0.000000"));
        }
        stored.saveAndFlush(new StoredPolicy(2, Preset.BALANCED, everythingOnAttendance,
                new BigDecimal("0.900"), new BigDecimal("7.00")));

        SuggestionPolicy inForce = policies.current(Preset.BALANCED);

        assertThat(inForce.version()).isEqualTo(2);
        assertThat(inForce.weights().get(Criterion.ATTENDANCE)).isCloseTo(1.0, within(PRECISELY));
        assertThat(inForce.comfortableHoursADay()).isCloseTo(7.0, within(PRECISELY));
    }

    @Test
    void aStoredWeightingThatDoesNotAddUpToOneIsRefusedWhenItIsRead() {
        Map<Criterion, BigDecimal> nineTenths = new EnumMap<>(Criterion.class);
        for (Criterion criterion : Criterion.values()) {
            nineTenths.put(criterion, new BigDecimal("0.112500"));
        }
        stored.saveAndFlush(new StoredPolicy(2, Preset.BALANCED, nineTenths,
                new BigDecimal("0.850"), new BigDecimal("6.00")));

        assertThatThrownBy(() -> policies.current(Preset.BALANCED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("0.900000");
    }

    @Test
    void aPresetThatWasNeverWrittenIsRefusedLoudlyRatherThanGuessedAt() {
        jdbc.execute("DELETE FROM suggestion_policy WHERE preset = 'SOONEST_POSSIBLE'");

        assertThatThrownBy(() -> policies.current(Preset.SOONEST_POSSIBLE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SOONEST_POSSIBLE");
    }
}
