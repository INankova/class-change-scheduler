package com.classchange.makeup.proposal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.classchange.makeup.Candidate;
import com.classchange.makeup.Criterion;
import com.classchange.makeup.ScoreBreakdown;
import com.classchange.makeup.Sitting;
import com.classchange.makeup.Suggestion;
import com.classchange.makeup.Tier;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "proposal_candidate")
public class StoredCandidate {

    @Embeddable
    public record StoredScore(@Column(name = "raw", nullable = false) BigDecimal raw,
                              @Column(name = "weighted", nullable = false) BigDecimal weighted) {

        protected StoredScore() {
            this(BigDecimal.ZERO, BigDecimal.ZERO);
        }
    }

    @Id
    private UUID id;

    public UUID getId() {
        return id;
    }

    @Column(nullable = false)
    private int place;

    @Column(nullable = false)
    private boolean shown;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Tier tier;

    @Column(name = "on_date", nullable = false)
    private LocalDate onDate;

    @Column(name = "start_slot", nullable = false)
    private int startSlot;

    @Column(name = "room_id")
    private UUID roomId;

    @Column(name = "second_date")
    private LocalDate secondDate;

    @Column(name = "second_start_slot")
    private Integer secondStartSlot;

    @Column(name = "second_room_id")
    private UUID secondRoomId;

    @Column(nullable = false)
    private BigDecimal total;

    @ElementCollection
    @CollectionTable(name = "proposal_candidate_score",
            joinColumns = @JoinColumn(name = "candidate_id"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "criterion")
    private Map<Criterion, StoredScore> scores = new EnumMap<>(Criterion.class);

    protected StoredCandidate() {
    }

    StoredCandidate(int place, boolean shown, Suggestion suggestion) {
        this.id = UUID.randomUUID();
        this.place = place;
        this.shown = shown;
        this.tier = suggestion.tier();
        this.total = asStored(suggestion.score().total());
        switch (suggestion.sitting()) {
            case Sitting.Once(Candidate only) -> firstHalfIs(only);
            case Sitting.Twice(Candidate first, Candidate second) -> {
                firstHalfIs(first);
                this.secondDate = second.date();
                this.secondStartSlot = second.startSlot();
                this.secondRoomId = second.roomId();
            }
        }
        ScoreBreakdown breakdown = suggestion.score();
        for (Criterion criterion : Criterion.values()) {
            scores.put(criterion, new StoredScore(asStored(breakdown.raw().get(criterion)),
                    asStored(breakdown.weighted().get(criterion))));
        }
    }

    private void firstHalfIs(Candidate candidate) {
        this.onDate = candidate.date();
        this.startSlot = candidate.startSlot();
        this.roomId = candidate.roomId();
    }

    private static BigDecimal asStored(double score) {
        return BigDecimal.valueOf(score).setScale(6, java.math.RoundingMode.HALF_UP);
    }

    public int place() {
        return place;
    }

    public boolean shown() {
        return shown;
    }

    public Tier tier() {
        return tier;
    }

    public Sitting sitting() {
        Candidate first = new Candidate(onDate, startSlot, roomId);
        return secondDate == null ? new Sitting.Once(first)
                : new Sitting.Twice(first, new Candidate(secondDate, secondStartSlot,
                        secondRoomId));
    }

    public BigDecimal total() {
        return total;
    }

    public Optional<StoredScore> scoreFor(Criterion criterion) {
        return Optional.ofNullable(scores.get(criterion));
    }
}
