package com.classchange.notification;

public class BadAckTokenException extends IllegalArgumentException {

    public BadAckTokenException() {
        super("this acknowledgement link is not one we issued");
    }
}
