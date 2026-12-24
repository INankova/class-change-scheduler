package com.classchange.makeup.proposal;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.makeup.Outcome;
import com.classchange.makeup.Preset;
import com.classchange.makeup.Relaxation;
import com.classchange.makeup.Suggestion;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

@Entity
@Table(name = "makeup_proposal")
public class StoredProposal {

    @Id
    private UUID id;

    @Column(name = "announcement_id", nullable = false)
    private UUID announcementId;

    @Column(name = "policy_version", nullable = false)
    private int policyVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Preset preset;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt;

    @ElementCollection
    @CollectionTable(name = "makeup_proposal_relaxation",
            joinColumns = @JoinColumn(name = "proposal_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "relaxation", nullable = false)
    private Set<Relaxation> relaxations = EnumSet.noneOf(Relaxation.class);

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "proposal_id", nullable = false)
    @OrderBy("place")
    private List<StoredCandidate> candidates = new ArrayList<>();

    protected StoredProposal() {
    }

    public StoredProposal(UUID announcementId, Outcome.Found found, Instant generatedAt) {
        this.id = UUID.randomUUID();
        this.announcementId = announcementId;
        this.generatedAt = generatedAt;
        this.relaxations = found.applied().isEmpty() ? EnumSet.noneOf(Relaxation.class)
                : EnumSet.copyOf(found.applied());

        Suggestion best = found.ranking().all().getFirst();
        this.policyVersion = best.score().policyVersion();
        this.preset = best.score().preset();

        int place = 1;
        for (Suggestion suggestion : found.ranking().all()) {
            candidates.add(new StoredCandidate(place++,
                    found.ranking().shown().contains(suggestion), suggestion));
        }
    }

    public UUID id() {
        return id;
    }

    public UUID announcementId() {
        return announcementId;
    }

    public int policyVersion() {
        return policyVersion;
    }

    public Preset preset() {
        return preset;
    }

    public Instant generatedAt() {
        return generatedAt;
    }

    public Set<Relaxation> relaxations() {
        return Set.copyOf(relaxations);
    }

    public List<StoredCandidate> candidates() {
        return List.copyOf(candidates);
    }
}
