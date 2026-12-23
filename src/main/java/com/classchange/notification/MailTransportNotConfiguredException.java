package com.classchange.notification;

public class MailTransportNotConfiguredException extends IllegalStateException {

    public MailTransportNotConfiguredException() {
        super("no mail transport is configured, so the email cannot go out yet");
    }
}
