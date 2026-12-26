package com.classchange.announcement;

import java.time.Instant;
import java.util.UUID;

public class RemindedTooRecentlyException extends IllegalStateException {

    private final transient Instant canRemindFrom;

    RemindedTooRecentlyException(UUID announcementId, Instant canRemindFrom) {
        super("announcement " + announcementId + " was reminded about too recently");
        this.canRemindFrom = canRemindFrom;
    }

    public Instant getCanRemindFrom() {
        return canRemindFrom;
    }
}
