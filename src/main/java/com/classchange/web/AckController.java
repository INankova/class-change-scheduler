package com.classchange.web;

import com.classchange.notification.Acknowledgement;
import com.classchange.notification.BadAckTokenException;
import com.classchange.notification.ExpiredAckTokenException;
import com.classchange.notification.UnknownNotificationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ack")
class AckController {

    private final Acknowledgement acknowledgement;

    AckController(Acknowledgement acknowledgement) {
        this.acknowledgement = acknowledgement;
    }

    @GetMapping(value = "/{token}", produces = MediaType.TEXT_HTML_VALUE)
    String acknowledge(@PathVariable String token) {
        return acknowledgement.by(token);
    }

    @ExceptionHandler(BadAckTokenException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String notOurs(BadAckTokenException e) {
        return page("This link is not one we sent", e.getMessage());
    }

    @ExceptionHandler(ExpiredAckTokenException.class)
    @ResponseStatus(HttpStatus.GONE)
    String tooLate(ExpiredAckTokenException e) {
        return page("This link has expired", e.getMessage());
    }

    @ExceptionHandler(UnknownNotificationException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    String gone(UnknownNotificationException e) {
        return page("There is nothing here to confirm", e.getMessage());
    }

    private static String page(String heading, String detail) {
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head><meta charset="utf-8"><title>%s</title></head>
                <body><h1>%s</h1><p>%s</p></body>
                </html>
                """.formatted(heading, heading, detail);
    }
}
