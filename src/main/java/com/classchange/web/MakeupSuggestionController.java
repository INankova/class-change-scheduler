package com.classchange.web;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.classchange.announcement.AnnouncementService;
import com.classchange.announcement.ChangeAnnouncement;
import com.classchange.announcement.Confirmation;
import com.classchange.announcement.Confirmations;
import com.classchange.announcement.NothingToConfirmException;
import com.classchange.announcement.UnknownAnnouncementException;
import com.classchange.availability.SlotGrid;
import com.classchange.makeup.Blocker;
import com.classchange.makeup.Candidate;
import com.classchange.makeup.Criterion;
import com.classchange.makeup.NearMiss;
import com.classchange.makeup.Obstacle;
import com.classchange.makeup.Outcome;
import com.classchange.makeup.Preset;
import com.classchange.makeup.Relaxation;
import com.classchange.makeup.Sitting;
import com.classchange.makeup.Suggestion;
import com.classchange.makeup.Tier;
import com.classchange.makeup.Why;
import com.classchange.makeup.proposal.AlreadyConfirmedException;
import com.classchange.makeup.proposal.Suggestions;
import com.classchange.makeup.proposal.UnknownCandidateException;
import com.classchange.scheduling.UnknownSessionException;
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
    private final Clock clock;

    MakeupSuggestionController(AnnouncementService announcements, Suggestions suggestions,
                               Confirmations confirmations, Clock clock) {
        this.announcements = announcements;
        this.suggestions = suggestions;
        this.confirmations = confirmations;
        this.clock = clock;
    }

    @GetMapping
    SuggestionsResponse suggest(@RequestHeader("X-Instructor-Id") UUID instructorId,
                                @PathVariable UUID announcementId,
                                @RequestParam(defaultValue = "BALANCED") Preset preset) {
        ChangeAnnouncement mine = announcements.mine(announcementId, instructorId);
        Outcome outcome = suggestions.propose(announcementId, mine.getSessionId(), preset,
                clock.instant());
        return asResponse(outcome);
    }

    private static SuggestionsResponse asResponse(Outcome outcome) {
        return switch (outcome) {
            case Outcome.Found found -> found(found);
            case Outcome.NothingFound nothing -> nothing(nothing);
        };
    }
    @PostMapping("/{candidateId}/confirm")
    ResponseEntity<Object> confirm(@RequestHeader("X-Instructor-Id") UUID instructorId,
                                   @PathVariable UUID announcementId,
                                   @PathVariable UUID candidateId,
                                   @RequestParam(defaultValue = "BALANCED") Preset preset) {
        Confirmation outcome = confirmations.confirm(announcementId, instructorId, candidateId,
                preset, clock.instant());
        return switch (outcome) {
            case Confirmation.Confirmed(UUID makeupSessionId) ->
                    ResponseEntity.ok(new ConfirmedMakeup(makeupSessionId));
            case Confirmation.Stale(List<Obstacle> inTheWay, Outcome refreshed) ->
                    ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(new StaleProposal("the slot you chose no longer stands",
                                    blocking(inTheWay), asResponse(refreshed)));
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

    private static List<BlockingDetail> blocking(List<Obstacle> obstacles) {
        List<BlockingDetail> details = new ArrayList<>();
        for (Obstacle obstacle : obstacles) {
            details.add(new BlockingDetail(obstacle.kind(), obstacle.what()));
        }
        return details;
    }

    record ConfirmedMakeup(UUID makeupSessionId) {
    }

    record StaleProposal(String message, List<BlockingDetail> inTheWay,
                         SuggestionsResponse refreshed) {
    }

    private static SuggestionsResponse found(Outcome.Found found) {
        List<SuggestedSlot> shown = new ArrayList<>();
        for (Suggestion suggestion : found.ranking().shown()) {
            shown.add(slotOf(suggestion));
        }
        List<SuggestedSlot> all = new ArrayList<>();
        for (Suggestion suggestion : found.ranking().all()) {
            all.add(slotOf(suggestion));
        }
        return new SuggestionsResponse(shown, all, found.applied(), null, List.of());
    }

    private static SuggestionsResponse nothing(Outcome.NothingFound nothing) {
        List<WhatBlockedIt> blocked = new ArrayList<>();
        for (NearMiss miss : nothing.nearMisses()) {
            List<BlockingDetail> details = new ArrayList<>();
            for (Obstacle obstacle : miss.blockedBy()) {
                details.add(new BlockingDetail(obstacle.kind(), obstacle.what()));
            }
            blocked.add(new WhatBlockedIt(miss.date(), SlotGrid.timeOf(miss.startSlot()),
                    details));
        }
        return new SuggestionsResponse(List.of(), List.of(), nothing.everythingTried(),
                explain(nothing.why()), blocked);
    }

    private static LimitingFactor explain(Why why) {
        return switch (why) {
            case Why.OneThing(Blocker blocker, int frees) ->
                    new LimitingFactor(Set.of(blocker), frees);
            case Why.SeveralThings(Set<Blocker> each) -> new LimitingFactor(each, 0);
        };
    }

    private static SuggestedSlot slotOf(Suggestion suggestion) {
        List<Half> halves = new ArrayList<>();
        switch (suggestion.sitting()) {
            case Sitting.Once(Candidate only) -> halves.add(halfOf(only));
            case Sitting.Twice(Candidate first, Candidate second) -> {
                halves.add(halfOf(first));
                halves.add(halfOf(second));
            }
        }
        return new SuggestedSlot(halves, suggestion.tier(), suggestion.score().total(),
                suggestion.score().raw(), suggestion.score().policyVersion(),
                suggestion.score().preset(), suggestion.relaxations());
    }

    private static Half halfOf(Candidate candidate) {
        return new Half(candidate.date(), SlotGrid.timeOf(candidate.startSlot()),
                candidate.roomId());
    }

    @ExceptionHandler({ UnknownAnnouncementException.class, UnknownSessionException.class })
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal notFound(IllegalArgumentException e) {
        return new Refusal(e.getMessage());
    }

    record Half(LocalDate date, LocalTime startsAt, UUID roomId) {
    }

    record SuggestedSlot(List<Half> halves, Tier tier, double total,
                         java.util.Map<Criterion, Double> breakdown, int policyVersion,
                         Preset preset, Set<Relaxation> relaxations) {
    }

    record BlockingDetail(Blocker kind, Set<UUID> what) {
    }

    record WhatBlockedIt(LocalDate date, LocalTime startsAt, List<BlockingDetail> blockedBy) {
    }

    record LimitingFactor(Set<Blocker> blockers, int slotsItWouldFree) {
    }

    record SuggestionsResponse(List<SuggestedSlot> shown, List<SuggestedSlot> all,
                               Set<Relaxation> relaxationsApplied, LimitingFactor limitingFactor,
                               List<WhatBlockedIt> nearMisses) {
    }
}
