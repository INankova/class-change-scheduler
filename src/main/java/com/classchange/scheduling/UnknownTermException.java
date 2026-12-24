package com.classchange.scheduling;

import java.util.UUID;

public class UnknownTermException extends IllegalArgumentException {

    public UnknownTermException(UUID termId) {
        super("no term with id " + termId);
    }
}
