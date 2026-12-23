package com.classchange.announcement;

import java.util.UUID;

public class MakeupAlreadyScheduledException extends IllegalStateException {

    public MakeupAlreadyScheduledException(UUID sessionId) {
        super("session " + sessionId + " already has a make-up scheduled"
                + " - cancel or move the make-up first");
    }
}
