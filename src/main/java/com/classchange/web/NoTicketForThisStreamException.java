package com.classchange.web;

class NoTicketForThisStreamException extends RuntimeException {

    NoTicketForThisStreamException() {
        super("this stream needs a ticket, and this one is missing, spent or long past");
    }
}
