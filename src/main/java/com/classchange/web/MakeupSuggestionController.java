package com.classchange.web;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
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
import com.classchange.makeup.proposal.ManualChoice;
import com.classchange.makeup.proposal.OutOfReachException;
import com.classchange.makeup.proposal.RoomNotFreeException;
import com.classchange.makeup.proposal.Suggestions;
import com.classchange.makeup.proposal.UnknownCandidateException;
import com.classchange.scheduling.UnknownSessionException;
import com.classchange.web.SuggestionView.BlockingDetail;
import com.classchange.web.SuggestionView.SuggestionsResponse;
import com.classchange.web.SuggestionView.WhoWillHear;
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final ManualChoice manual;
    private final SuggestionView view;
    private final Clock clock;

    MakeupSuggestionController(AnnouncementService announcements, Suggestions suggestions,
                               Confirmations confirmations, ManualChoice manual,
                               SuggestionView view, Clock clock) {
        this.announcements = announcements;
        this.suggestions = suggestions;
        this.confirmations = confirmations;
        this.manual = manual;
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
        return view.of(proposed, mine.getSessionId(), whoWillHear(mine));
    }

    @PostMapping("/manual")
    TookItByHand byHand(@RequestHeader("X-Instructor-Id") UUID instructorId,
                        @PathVariable UUID announcementId,
                        @RequestBody ChooseSlot chosen,
                        @RequestParam(defaultValue = "BALANCED") Preset preset) {
        ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
        Proposed proposed = manual.take(announcementId, mine.getSessionId(), chosen.date(),
                chosen.startTime(), chosen.roomId(), preset, clock.instant());
        return new TookItByHand(proposed.candidateIds().values().iterator().next());
    }

    @PostMapping("/{candidateId}/confirm")
    @ApiResponse(responseCode = "200",
            content = @Content(schema = @Schema(implementation = ConfirmedMakeup.class)))
    @ApiResponse(responseCode = "409",
            content = @Content(schema = @Schema(implementation = StaleProposal.class)))
    ResponseEntity<Object> confirm(@RequestHeader("X-Instructor-Id") UUID instructorId,
                                   @PathVariable UUID announcementId,
                                   @PathVariable UUID candidateId,
                                   @RequestParam(defaultValue = "BALANCED") Preset preset) {
        ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
        Confirmation outcome = confirmations.confirm(announcementId, instructorId, candidateId,
                preset, clock.instant());
        return switch (outcome) {
            case Confirmation.Confirmed(UUID makeupSessionId) ->
                    ResponseEntity.ok(new ConfirmedMakeup(makeupSessionId,
                            announcements.mine(announcementId, instructorId).getUndoDeadline()));
            case Confirmation.Stale(List<Obstacle> inTheWay, Proposed refreshed) ->
                    ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(new StaleProposal("the slot you chose no longer stands",
                                    view.named(SuggestionView.blocking(inTheWay)),
                                    view.of(refreshed, mine.getSessionId(), whoWillHear(mine))));
        };
    }

    @ExceptionHandler({ AlreadyConfirmedException.class, NothingToConfirmException.class })
    @ResponseStatus(HttpStatus.CONFLICT)
    Refusal refused(IllegalStateException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler({ RoomNotFreeException.class, OutOfReachException.class })
    @ResponseStatus(HttpStatus.CONFLICT)
    Refusal cannotBeTaken(RuntimeException e) {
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

    private static WhoWillHear whoWillHear(ChangeAnnouncement mine) {
        return new WhoWillHear(mine.getAffectedStudentCount(), mine.getInstructorMessage());
    }

    record ChooseSlot(LocalDate date, @JsonFormat(pattern = "HH:mm") LocalTime startTime,
                      UUID roomId) {
    }

    record TookItByHand(UUID candidateId) {
    }

    record ConfirmedMakeup(UUID makeupSessionId, Instant undoDeadline) {
    }

    record StaleProposal(String message, List<BlockingDetail> inTheWay,
                         SuggestionsResponse refreshed) {
    }
}
