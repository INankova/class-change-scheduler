package com.classchange.makeup.policy;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import com.classchange.makeup.Criterion;
import com.classchange.makeup.Preset;
import com.classchange.makeup.SuggestionPolicy;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "suggestion_policy")
public class StoredPolicy {

    @Id
    private UUID id;

    @Column(nullable = false)
    private int version;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Preset preset;

    @Column(name = "attendance_floor", nullable = false)
    private BigDecimal attendanceFloor;

    @Column(name = "comfortable_hours_a_day", nullable = false)
    private BigDecimal comfortableHoursADay;

    @ElementCollection
    @CollectionTable(name = "suggestion_policy_weight",
            joinColumns = @JoinColumn(name = "policy_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "criterion")
    @Column(name = "weight", nullable = false)
    private Map<Criterion, BigDecimal> weights = new EnumMap<>(Criterion.class);

    protected StoredPolicy() {
    }

    public StoredPolicy(int version, Preset preset, Map<Criterion, BigDecimal> weights,
                        BigDecimal attendanceFloor, BigDecimal comfortableHoursADay) {
        this.id = UUID.randomUUID();
        this.version = version;
        this.preset = preset;
        this.weights = new EnumMap<>(weights);
        this.attendanceFloor = attendanceFloor;
        this.comfortableHoursADay = comfortableHoursADay;
    }

    public SuggestionPolicy asPolicy() {
        Map<Criterion, Double> asNumbers = new EnumMap<>(Criterion.class);
        weights.forEach((criterion, weight) -> asNumbers.put(criterion, weight.doubleValue()));
        return new SuggestionPolicy(version, preset, asNumbers, attendanceFloor.doubleValue(),
                comfortableHoursADay.doubleValue());
    }
}
