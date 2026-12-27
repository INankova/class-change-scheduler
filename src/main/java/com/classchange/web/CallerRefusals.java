package com.classchange.web;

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
}
