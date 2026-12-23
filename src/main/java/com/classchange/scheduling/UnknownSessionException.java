package com.classchange.scheduling;

import java.util.UUID;

public class UnknownSessionException extends IllegalArgumentException {

    public UnknownSessionException(UUID sessionId) {
        super("no session with id " + sessionId);
    }
}
