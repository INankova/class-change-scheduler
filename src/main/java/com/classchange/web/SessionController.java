package com.classchange.web;

import java.util.List;
import java.util.UUID;

import com.classchange.announcement.WhoseClassItIs;
import com.classchange.scheduling.ClassSessionRepository;
import com.classchange.scheduling.ScheduledHour;
import com.classchange.scheduling.UnknownSessionException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SessionController {

    private final ClassSessionRepository sessions;
    private final WhoseClassItIs whose;
    private final WeekView view;

    SessionController(ClassSessionRepository sessions, WhoseClassItIs whose, WeekView view) {
        this.sessions = sessions;
        this.whose = whose;
        this.view = view;
    }

    @GetMapping("/api/sessions/{sessionId}")
    WeekSession one(Caller.Instructor who,
                    @PathVariable UUID sessionId) {
        whose.theirsToSee(sessionId, who.id());
        ScheduledHour hour = sessions.describe(sessionId)
                .orElseThrow(() -> new UnknownSessionException(sessionId));
        List<WeekSession> shown = view.of(List.of(hour));
        return shown.getFirst();
    }

    @ExceptionHandler(UnknownSessionException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    Refusal unknownSession(UnknownSessionException e) {
        return new Refusal(e.getMessage());
    }
}
