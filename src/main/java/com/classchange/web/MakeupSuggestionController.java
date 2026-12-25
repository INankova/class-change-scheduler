package com.classchange.web;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.Confirmation;
import com.classchange.announcement.Confirmations;
import com.classchange.announcement.NothingToConfirmException;
import com.classchange.announcement.UnknownAnnouncementException;
import com.classchange.makeup.Obstacle;
import com.classchange.makeup.proposal.Proposed;
import com.classchange.makeup.Preset;
import com.classchange.makeup.proposal.AlreadyConfirmedException;
import com.classchange.makeup.proposal.Suggestions;
import com.classchange.makeup.proposal.UnknownCandidateException;
import com.classchange.scheduling.UnknownSessionException;
import com.classchange.web.SuggestionView.BlockingDetail;
import com.classchange.web.SuggestionView.SuggestionsResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/announcements/{announcementId}/makeup-suggestions")
class MakeupSuggestionController {

    private final AnnouncementService announcements;
    private final Suggestions suggestions;
    private final Confirmations confirmations;
    private final SuggestionView view;
    private final Clock clock;

    MakeupSuggestionController(AnnouncementService announcements, Suggestions suggestions,
                               Confirmations confirmations, SuggestionView view, Clock clock) {
        this.announcements = announcements;
        this.suggestions = suggestions;
        this.confirmations = confirmations;
        this.view = view;
        this.clock = clock;
    }

    @GetMapping
    SuggestionsResponse suggest(@RequestHeader("X-Instructor-Id") UUID instructorId,
                                @PathVariable UUID announcementId,
                                @RequestParam(defaultValue = "BALANCED") Preset preset) {
        ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
        Proposed proposed = suggestions.propose(announcementId, mine.getSessionId(), preset,
                clock.instant());
        return view.of(proposed, mine.getSessionId());
    }

    @PostMapping("/{candidateId}/confirm")
    ResponseEntity<Object> confirm(@RequestHeader("X-Instructor-Id") UUID instructorId,
                                   @PathVariable UUID announcementId,
                                   @PathVariable UUID candidateId,
                                   @RequestParam(defaultValue = "BALANCED") Preset preset) {
        ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
        Confirmation outcome = confirmations.confirm(announcementId, instructorId, candidateId,
                preset, clock.instant());
        return switch (outcome) {
            case Confirmation.Confirmed(UUID makeupSessionId) ->
                    ResponseEntity.ok(new ConfirmedMakeup(makeupSessionId));
            case Confirmation.Stale(List<Obstacle> inTheWay, Proposed refreshed) ->
                    ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(new StaleProposal("the slot you chose no longer stands",
                                    SuggestionView.blocking(inTheWay),
                                    view.of(refreshed, mine.getSessionId())));
        };
    }

    @ExceptionHandler({ AlreadyConfirmedException.class, NothingToConfirmException.class })
    @ResponseStatus(HttpStatus.CONFLICT)
    Refusal refused(IllegalStateException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler(UnknownCandidateException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal noSuchCandidate(UnknownCandidateException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler({ UnknownAnnouncementException.class, UnknownSessionException.class })
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal notFound(IllegalArgumentException e) {
        return new Refusal(e.getMessage());
    }

    record ConfirmedMakeup(UUID makeupSessionId) {
    }

    record StaleProposal(String message, List<BlockingDetail> inTheWay,
                         SuggestionsResponse refreshed) {
    }
}
