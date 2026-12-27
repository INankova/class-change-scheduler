package com.classchange.web;

import com.classchange.announcement.NotTheirClassException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class CallerRefusals {

    @ExceptionHandler(CallerRefusedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    Refusal notYou(CallerRefusedException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler(NotTheirClassException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    Refusal notTheirClass(NotTheirClassException e) {
        return new Refusal(e.getMessage());
    }

    @ExceptionHandler(NoTicketForThisStreamException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    Refusal noTicket(NoTicketForThisStreamException e) {
        return new Refusal(e.getMessage());
    }
}
