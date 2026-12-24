package com.classchange.notification;

public class ExpiredAckTokenException extends IllegalStateException {

    public ExpiredAckTokenException() {
        super("this acknowledgement link has expired");
    }
}
