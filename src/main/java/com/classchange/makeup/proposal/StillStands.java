package com.classchange.makeup.proposal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.availability.AvailabilitySnapshot;
import com.classchange.availability.SearchTerms;
import com.classchange.availability.SlotGrid;
import com.classchange.availability.Snapshots;
import com.classchange.makeup.Blocker;
import com.classchange.makeup.Candidate;
import com.classchange.makeup.Obstacle;
import com.classchange.makeup.Obstacles;
import com.classchange.makeup.Relaxation;
import com.classchange.makeup.Sitting;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StillStands {

    private final StoredProposalRepository proposals;
    private final Snapshots snapshots;

    StillStands(StoredProposalRepository proposals, Snapshots snapshots) {
        this.proposals = proposals;
        this.snapshots = snapshots;
    }

    @Transactional(readOnly = true)
    public ChosenSlot asItStandsNow(UUID announcementId, UUID sessionId, UUID candidateId,
                                    Instant asked) {
        StoredProposal proposal = proposals
                .findFirstByAnnouncementIdOrderByGeneratedAtDesc(announcementId)
                .orElseThrow(() -> new UnknownCandidateException(announcementId, candidateId));
        StoredCandidate chosen = proposal.candidates().stream()
                .filter(candidate -> candidate.getId().equals(candidateId))
                .findFirst()
                .orElseThrow(() -> new UnknownCandidateException(proposal.getId(), candidateId));

        Candidate only = onlyHalfOf(chosen);
        AvailabilitySnapshot asItStandsNow = snapshots.forSession(sessionId,
                windowAround(only, proposal.relaxations()));
        List<Obstacle> inTheWay = whatStandsInTheWayOf(only, asItStandsNow, asked,
                proposal.chosenByHand());
        if (!inTheWay.isEmpty()) {
            throw new StaleProposalException(announcementId, candidateId, inTheWay);
        }
        return new ChosenSlot(proposal.getId(), candidateId, only.date(),
                SlotGrid.timeOf(only.startSlot()), only.roomId(), asItStandsNow.campusZone(),
                chosen.place(), proposal.chosenByHand());
    }

    private static List<Obstacle> whatStandsInTheWayOf(Candidate only,
                                                       AvailabilitySnapshot asItStandsNow,
                                                       Instant asked, boolean chosenByHand) {
        if (!asItStandsNow.days().contains(only.date())) {
            return List.of(new Obstacle(Blocker.PERIOD_BOUNDARY, Set.of()));
        }
        if (asItStandsNow.eligibleRooms().stream()
                .noneMatch(room -> room.roomId().equals(only.roomId()))) {
            return List.of(new Obstacle(Blocker.ROOM, Set.of(only.roomId())));
        }
        List<Obstacle> inTheWay = Obstacles.inTheWayOf(asItStandsNow, only, asked);
        return chosenByHand
                ? inTheWay.stream().filter(StillStands::theDatabaseWouldRefuseIt).toList()
                : inTheWay;
    }

    private static boolean theDatabaseWouldRefuseIt(Obstacle obstacle) {
        return obstacle.kind() == Blocker.ROOM || obstacle.kind() == Blocker.INSTRUCTOR;
    }

    private static Candidate onlyHalfOf(StoredCandidate chosen) {
        return switch (chosen.sitting()) {
            case Sitting.Once(Candidate only) -> only;
            case Sitting.Twice(Candidate first, Candidate ignored) -> first;
        };
    }

    private static SearchTerms windowAround(Candidate only, Set<Relaxation> asItWasFound) {
        LocalDate day = only.date();
        return new SearchTerms(day, day, 1,
                asItWasFound.contains(Relaxation.LATER_TEACHING_HOURS),
                asItWasFound.contains(Relaxation.TWO_HALF_SESSIONS),
                asItWasFound.contains(Relaxation.CAPACITY_FOR_THOSE_WHO_CAN_COME),
                asItWasFound.contains(Relaxation.ONLY_REQUIRED_FEATURES));
    }
}
