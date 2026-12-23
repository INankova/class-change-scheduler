package com.classchange.announcement;

import java.util.UUID;

public class NoRecipientsException extends IllegalStateException {

    public NoRecipientsException(UUID sessionId) {
        super("session " + sessionId + " has no student groups with members on its date"
                + " - contact your administrator");
    }
}
