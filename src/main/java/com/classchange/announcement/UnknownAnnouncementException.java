package com.classchange.announcement;

import java.util.UUID;

public class UnknownAnnouncementException extends IllegalArgumentException {

    public UnknownAnnouncementException(UUID announcementId) {
        super("no announcement " + announcementId + " for this instructor");
    }
}
