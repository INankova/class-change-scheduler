package com.classchange.announcement;

import java.time.Instant;
import java.util.UUID;

import com.classchange.makeup.Preset;
import com.classchange.makeup.proposal.StaleProposalException;
import com.classchange.makeup.proposal.Suggestions;
import org.springframework.stereotype.Service;

@Service
public class Confirmations {

    private final TakesTheRoom takesTheRoom;
    private final Suggestions suggestions;
    private final AnnouncementService announcements;
    private final ConfirmationMetrics metrics;

    public Confirmations(TakesTheRoom takesTheRoom, Suggestions suggestions,
                         AnnouncementService announcements, ConfirmationMetrics metrics) {
        this.metrics = metrics;
        this.takesTheRoom = takesTheRoom;
        this.suggestions = suggestions;
        this.announcements = announcements;
    }

    public Confirmation confirm(UUID announcementId, UUID instructorId, UUID candidateId,
                                Preset preset, Instant asked) {
        try {
            return new Confirmation.Confirmed(
                    takesTheRoom.take(announcementId, instructorId, candidateId, asked));
        } catch (StaleProposalException lost) {
            metrics.theSlotWasGone();
            ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
            return new Confirmation.Stale(lost.getInTheWay(),
                    suggestions.propose(announcementId, mine.getSessionId(), preset, asked));
        }
    }
}
