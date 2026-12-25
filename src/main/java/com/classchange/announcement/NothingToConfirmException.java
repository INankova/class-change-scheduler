package com.classchange.announcement;

import java.util.UUID;

public class NothingToConfirmException extends IllegalStateException {

    private final UUID announcementId;

    NothingToConfirmException(UUID announcementId, AnnouncementStatus status) {
        super("announcement " + announcementId + " is " + status
                + " and is no longer waiting for a make-up");
        this.announcementId = announcementId;
    }

    public UUID getAnnouncementId() {
        return announcementId;
    }
}
