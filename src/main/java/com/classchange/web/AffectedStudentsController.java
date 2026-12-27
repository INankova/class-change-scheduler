package com.classchange.web;

import java.util.UUID;

import com.classchange.announcement.HowManyNotices;
import com.classchange.scheduling.AffectedAudience;
import com.classchange.announcement.WhoseClassItIs;
import com.classchange.scheduling.AffectedStudentsService;
import com.classchange.scheduling.UnknownSessionException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AffectedStudentsController {

    private final AffectedStudentsService affected;
    private final WhoseClassItIs whose;

    AffectedStudentsController(AffectedStudentsService affected, WhoseClassItIs whose) {
        this.affected = affected;
        this.whose = whose;
    }

    @GetMapping("/api/sessions/{sessionId}/affected-students")
    AffectedStudentsResponse ofSession(@PathVariable UUID sessionId, Caller.Instructor who) {
        whose.theirsToSee(sessionId, who.id());
        AffectedAudience audience = affected.forSession(sessionId);
        return new AffectedStudentsResponse(audience.sessionId(), audience.on(), audience.groups(),
                audience.distinctCount(),
                HowManyNotices.forOneAnnouncement(audience.distinctCount(), null));
    }

    @ExceptionHandler(UnknownSessionException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void unknownSession() {
    }
}
